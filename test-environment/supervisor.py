#!/usr/bin/env python3
"""QueuePilot Test supervisor.

This is the always-on part of the environment. It serves the browser page,
starts the Android TV emulator when the page asks for it, carries remote input
to the emulator console, stops the emulator after an idle period, and keeps the
owner's session intact while an automated test borrows the emulator.

It has no Docker socket and no TrueNAS access. It controls only its own child
processes: Xvfb, x11vnc, ADB and the emulator.
"""

import asyncio
import contextlib
import hashlib
import json
import os
import signal
import time
from pathlib import Path

import qptest
from aiohttp import ClientSession, ClientTimeout, WSMsgType, web
from emulator import IDLE_SECONDS, VNC_PORT, Environment

WEB_ROOT = Path(os.environ.get("QPT_WEB_ROOT", Path(__file__).with_name("web")))
NOVNC_ROOT = Path(os.environ.get("QPT_NOVNC_ROOT", "/opt/novnc"))
PORT = int(os.environ.get("QPT_PORT", "8080"))
AUTHZ_URL = os.environ.get("QPT_AUTHZ_URL", "")
PUBLIC_URL = os.environ.get("QPT_PUBLIC_URL", "").rstrip("/")

environment = None


# ----- authorization ------------------------------------------------------
authorization_cache = {}


async def is_authorized(request):
    """Ask the household SSO whether this browser session may open the host."""
    if not AUTHZ_URL:
        return True, None
    cookie = request.headers.get("Cookie", "")
    key = hashlib.sha256(cookie.encode()).hexdigest()
    cached = authorization_cache.get(key)
    if cached and cached[0] > time.monotonic():
        return cached[1], cached[2]
    headers = {
        "X-Original-Method": request.method,
        "X-Original-URL": f"{PUBLIC_URL}{request.path_qs}",
        "X-Forwarded-For": request.headers.get("X-Forwarded-For", request.remote or ""),
        "Cookie": cookie,
    }
    try:
        async with (
            ClientSession(timeout=ClientTimeout(total=5)) as session,
            session.get(AUTHZ_URL, headers=headers, allow_redirects=False) as response,
        ):
            allowed = response.status == 200
            location = response.headers.get("Location")
    except Exception as error:  # fail closed
        print(f"authorization check failed: {error}", flush=True)
        return False, None
    authorization_cache[key] = (time.monotonic() + (60 if allowed else 5), allowed, location)
    if len(authorization_cache) > 500:
        authorization_cache.clear()
    return allowed, location


@web.middleware
async def authorization(request, handler):
    allowed, location = await is_authorized(request)
    if allowed:
        return await handler(request)
    if request.method == "GET" and location and "text/html" in request.headers.get("Accept", ""):
        raise web.HTTPFound(location)
    raise web.HTTPUnauthorized(text="Sign in through the household sign-in page.")


@web.middleware
async def security_headers(request, handler):
    response = await handler(request)
    response.headers.setdefault("Cache-Control", "no-store")
    response.headers.setdefault("X-Content-Type-Options", "nosniff")
    response.headers.setdefault("Referrer-Policy", "same-origin")
    response.headers.setdefault("X-Frame-Options", "DENY")
    return response


# ----- public routes ------------------------------------------------------
async def index(request):
    return web.FileResponse(WEB_ROOT / "index.html")


async def api_status(request):
    return web.json_response(environment.status())


async def control_socket(request):
    socket = web.WebSocketResponse(heartbeat=20)
    await socket.prepare(request)
    environment.clients.add(socket)
    await socket.send_str(json.dumps(environment.status()))
    try:
        async for message in socket:
            if message.type != WSMsgType.TEXT:
                continue
            try:
                data = json.loads(message.data)
                await handle_control(socket, data)
            except Exception as error:  # reported to the page
                await socket.send_str(
                    json.dumps({"type": "notice", "level": "error", "text": str(error)[:300]})
                )
    finally:
        environment.clients.discard(socket)
    return socket


async def handle_control(socket, data):
    kind = data.get("type")
    if kind == "start":
        environment.request_start()
        return
    if kind == "keepRunning":
        environment.touch()
        await environment.broadcast()
        return
    if environment.test:
        await socket.send_str(
            json.dumps(
                {
                    "type": "notice",
                    "level": "warning",
                    "text": "An automated test is using the emulator. Input is blocked until it finishes.",
                }
            )
        )
        return
    if kind == "stop":
        environment.touch()
        asyncio.get_event_loop().create_task(environment.stop("stopped from the page"))
        return
    if environment.state != "running":
        await socket.send_str(
            json.dumps({"type": "notice", "level": "info", "text": "Android is not ready yet."})
        )
        return
    if kind == "key":
        environment.touch()
        await environment.press(data.get("key"))
    elif kind == "text":
        environment.touch()
        await environment.type_text(str(data.get("text", "")))


async def vnc_socket(request):
    if environment.state not in ("starting", "running") or not environment.is_display_ready:
        raise web.HTTPServiceUnavailable(text="The display is not running")
    socket = web.WebSocketResponse(protocols=("binary",), max_msg_size=0)
    await socket.prepare(request)
    try:
        reader, writer = await asyncio.wait_for(asyncio.open_connection("127.0.0.1", VNC_PORT), 5)
    except Exception:
        await socket.close()
        return socket

    async def upstream():
        async for message in socket:
            if message.type == WSMsgType.BINARY:
                writer.write(message.data)
                await writer.drain()
        writer.close()

    async def downstream():
        while True:
            chunk = await reader.read(65536)
            if not chunk:
                break
            await socket.send_bytes(chunk)
        await socket.close()

    tasks = [asyncio.ensure_future(upstream()), asyncio.ensure_future(downstream())]
    await asyncio.wait(tasks, return_when=asyncio.FIRST_COMPLETED)
    for task in tasks:
        task.cancel()
    writer.close()
    return socket


# ----- internal routes (Unix socket, used by the command-line tool) -------
async def internal_status(request):
    return web.json_response(environment.status())


async def internal_start(request):
    task = environment.request_start()
    if task is not None:
        await asyncio.shield(task)
    return web.json_response(environment.status())


async def internal_stop(request):
    if environment.test:
        raise web.HTTPConflict(text="A test is active")
    await environment.stop((await request.json()).get("reason", "stopped by command"))
    return web.json_response(environment.status())


async def internal_begin(request):
    body = await request.json()
    await environment.begin_test(str(body.get("label", "automated test")))
    return web.json_response(environment.status())


async def internal_end(request):
    async with environment.lifecycle:
        try:
            await environment.end_test()
        except Exception as error:  # reported to the command-line tool
            print(f"restore failed: {error}", flush=True)
            raise web.HTTPInternalServerError(
                text=f"The session restore failed: {error}"
            ) from error
    return web.json_response(environment.status())


async def internal_ensure_app(request):
    await environment.ensure_app()
    await environment.broadcast()
    return web.json_response(environment.status())


async def internal_idle(request):
    body = await request.json()
    minutes = float(body.get("minutes", IDLE_SECONDS / 60))
    environment.idle_seconds = max(60, int(minutes * 60))
    environment.touch()
    await environment.broadcast()
    return web.json_response(environment.status())


async def main():
    global environment
    qptest.prepare_directories()
    environment = Environment()
    public = web.Application(middlewares=[security_headers, authorization])
    public.add_routes(
        [
            web.get("/", index),
            web.get("/api/status", api_status),
            web.get("/control", control_socket),
            web.get("/vnc", vnc_socket),
            web.static("/static", WEB_ROOT),
            web.static("/novnc/core", NOVNC_ROOT / "core"),
            web.static("/novnc/vendor", NOVNC_ROOT / "vendor"),
        ]
    )
    internal = web.Application()
    internal.add_routes(
        [
            web.get("/status", internal_status),
            web.post("/start", internal_start),
            web.post("/stop", internal_stop),
            web.post("/test/begin", internal_begin),
            web.post("/test/end", internal_end),
            web.post("/app/ensure", internal_ensure_app),
            web.post("/idle", internal_idle),
        ]
    )
    public_runner = web.AppRunner(public, access_log=None)
    internal_runner = web.AppRunner(internal, access_log=None)
    await public_runner.setup()
    await internal_runner.setup()
    with contextlib.suppress(FileNotFoundError):
        qptest.SOCKET_PATH.unlink()
    await web.TCPSite(public_runner, "0.0.0.0", PORT).start()
    await web.UnixSite(internal_runner, str(qptest.SOCKET_PATH)).start()
    print(
        f"QueuePilot Test listening on {PORT}; idle stop after {IDLE_SECONDS // 60} min", flush=True
    )
    monitor = asyncio.get_event_loop().create_task(environment.monitor())
    stop_event = asyncio.Event()
    for signal_number in (signal.SIGTERM, signal.SIGINT):
        asyncio.get_event_loop().add_signal_handler(signal_number, stop_event.set)
    await stop_event.wait()
    monitor.cancel()
    if environment.test:
        # Leave the session file so the next start restores the owner's state.
        print("shutting down during a test; the next start restores the saved session", flush=True)
    await environment.stop("container stopped")
    await public_runner.cleanup()
    await internal_runner.cleanup()


if __name__ == "__main__":
    asyncio.run(main())

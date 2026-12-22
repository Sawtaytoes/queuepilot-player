#!/usr/bin/env python3
"""A queue start that the server's closed connection dropped is sent again; emulator only.

A server closes a kept-alive connection after an idle time (Node's default is 5 seconds). A
request the TV sends at that moment reaches a closed socket, and Android's HTTP client reports
"unexpected end of stream". The client sends a request again on another connection when a
recycled connection dropped it, but only when the client holds the request's body itself, not
when the app streams it. Here the fixture keeps its connections open while Home loads, then
closes the connection that carries the next queue start, with no answer (fixture_connections.py).
The start must still play, once, with its ticket, and the screen must show no error.

Run it after remote_start_smoke.py, with the fixture QueuePilot connected and a profile chosen.
"""

import atexit
import json
import time
import urllib.request
import uuid

import smoke as s
from fixture_guide import SLOW_SECONDS

FIXTURE = "http://127.0.0.1:9010"
assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")


def get(path):
    return json.load(urllib.request.urlopen(FIXTURE + path, timeout=5))


def texts():
    return [n.get("text", "") for n in s.screen().iter("node")]


def wait(check, what, tries=60):
    for _ in range(tries):
        found = check()
        if found:
            return found
        time.sleep(0.5)
    raise AssertionError(
        "Timed out waiting for " + what + "\n" + "\n".join(t for t in texts() if t)
    )


def starts():
    return [c for c in get("/_native_calls") if c["path"] == "/api/native/sessions"]


def restore():
    """A failure still leaves the fixture answering normally for the next check."""
    try:
        s.post("_online")
        s.post("_native_reset")
    except Exception as error:
        print("Fixture restore failed:", error, flush=True)


atexit.register(restore)


def start_queue():
    """The server's start command (as remote_start_smoke.py sends it), from a cold start. Returns
    its ticket and the connection the server closed, or None when the start came on a new one."""
    s.post("_online")
    s.post("_native_reset")
    s.adb("shell", "am", "force-stop", s.PACKAGE)
    # Home's requests leave kept connections in the app's connection pool.
    s.post("_close_kept_session")
    s.launch()
    s.home()
    # Until the guide's slow row is answered, it holds one of them.
    time.sleep(SLOW_SECONDS + 2)
    assert not get("/_kept_drops"), ("Nothing is dropped before the start", get("/_kept_drops"))
    ticket = str(uuid.uuid4())
    out = s.adb(
        "shell",
        "am",
        "start",
        "-a",
        "dev.queuepilot.player.action.START_QUEUE",
        "-c",
        "android.intent.category.DEFAULT",
        "-c",
        "dev.queuepilot.player.category.START_TICKET",
        "-n",
        s.PACKAGE + "/dev.queuepilot.player.TicketedRemoteStart",
        "--es",
        "dev.queuepilot.player.extra.QUEUE_ID",
        "ada-watch",
        "--es",
        "dev.queuepilot.player.extra.START_TICKET",
        ticket,
        "--activity-clear-top",
        "--activity-single-top",
    ).decode(errors="replace")
    print("Remote start:", " ".join(out.split())[:160], flush=True)
    wait(lambda: get("/_kept_drops") or starts(), "the start to reach the server")
    return ticket, get("/_kept_drops")


# The start also brings Home back, which loads its queues again at the same moment. When those
# requests take every kept connection, the start goes on a new one, and the server has none to
# close: that run shows nothing about this case, so it is done again.
for _attempt in range(6):
    ticket, drop = start_queue()
    if drop:
        break
    print("The start came on a new connection; again", flush=True)
assert drop, "Six starts in a row came on a new connection"
print("Closed with no answer:", drop, flush=True)
assert (
    len(drop) == 1
    and drop[0]["path"] == "/api/native/remote-starts"
    and drop[0]["answeredOnConnection"] >= 1
), drop
session = wait(
    lambda: [c for c in starts() if c.get("sessionId")] or None,
    "the start sent again on another connection",
)
assert (
    len(starts()) == 1
    and session[0]["setId"] == "ada-watch"
    and session[0]["remoteStart"] == ticket
), ("The same start, once", starts())
wait(
    lambda: any(
        e["sessionId"] == session[0]["sessionId"] and e["state"] == "playing"
        for e in get("/_native_events")
    )
    or None,
    "the start playing",
)
shown = s.text()
assert "unexpected end of stream" not in shown, shown
s.shot("kept-connection-start")
s.adb("shell", "input", "keyevent", "127")
time.sleep(1)
for _ in range(4):
    if s.is_home():
        break
    s.back()
    time.sleep(1)
s.home()
print("PASS: kept connection", flush=True)

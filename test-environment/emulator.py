"""Starts, watches, and stops the Android TV emulator and its display."""

import asyncio
import contextlib
import json
import os
import signal
import time
from pathlib import Path

import qptest
from guest_setup import EMULATOR_CORES, EMULATOR_GPU, EMULATOR_MEMORY, GuestSetup
from owner_session import OwnerSession, lock_is_held, now
from qptest import Console, adb, read_json, write_json
from remote_input import DISPLAY, RemoteInput

IDLE_SECONDS = int(float(os.environ.get("QPT_IDLE_MINUTES", "30")) * 60)
IDLE_WARNING_SECONDS = min(300, IDLE_SECONDS // 3)
BOOT_TIMEOUT_SECONDS = int(os.environ.get("QPT_BOOT_TIMEOUT", "600"))
# A snapshot that loads attaches to ADB in seconds; one that has not after this never does.
RESTORE_ADB_SECONDS = 120
DISPLAY_SIZE = os.environ.get("QPT_DISPLAY_SIZE", "1920x1080")
VNC_PORT = 5900


class Environment(GuestSetup, OwnerSession):
    """The emulator, its display, and who is using it."""

    def __init__(self):
        self.state = "stopped"
        self.phase = ""
        self.error = None
        self.started_at = None
        self.ready_at = None
        self.last_activity = now()
        self.last_stop = read_json(qptest.STATE / "last-stop.json")
        self.test = None
        self.app = {}
        self.processes = {}
        self.lifecycle = asyncio.Lock()
        self.console = Console()
        self.remote = RemoteInput()
        self.clients = set()
        self.start_task = None
        self.idle_seconds = IDLE_SECONDS
        self.is_display_ready = False
        self.stop_after_test = False

    # ----- status -------------------------------------------------------
    def status(self):
        idle_stop_at = None
        if self.state == "running" and not self.test:
            idle_stop_at = self.last_activity + self.idle_seconds
        return {
            "type": "status",
            "state": self.state,
            "phase": self.phase,
            "error": self.error,
            "startedAt": self.started_at,
            "readyAt": self.ready_at,
            "idleStopAt": idle_stop_at,
            "idleWarningSeconds": IDLE_WARNING_SECONDS,
            "idleMinutes": self.idle_seconds / 60,
            "serverTime": now(),
            "isDisplayReady": self.is_display_ready,
            "test": self.test,
            "app": self.app,
            "lastStop": self.last_stop,
        }

    async def broadcast(self, message=None):
        payload = json.dumps(message or self.status())
        for client in list(self.clients):
            with contextlib.suppress(Exception):
                await client.send_str(payload)

    def set_phase(self, state, phase):
        self.state = state
        self.phase = phase
        print(f"[{state}] {phase}", flush=True)
        asyncio.get_event_loop().create_task(self.broadcast())

    def touch(self):
        self.last_activity = now()

    # ----- lifecycle ----------------------------------------------------
    def request_start(self):
        self.touch()
        if self.state in ("running", "starting"):
            return self.start_task
        if self.start_task is None or self.start_task.done():
            self.start_task = asyncio.get_event_loop().create_task(self.start())
        return self.start_task

    async def start(self):
        async with self.lifecycle:
            if self.state == "running":
                return
            self.error = None
            self.started_at = now()
            self.ready_at = None
            try:
                await self._start()
            except Exception as error:  # reported to the page
                self.error = str(error)
                print(f"start failed: {error}", flush=True)
                await self._teardown()
                self.set_phase("error", "Start failed")
                raise

    async def _start(self, is_restoring=None):
        """Start the display and the emulator.

        `is_restoring` boots from the saved owner session. By default that happens when a
        session file is left over and no test holds the lock; the end of a test whose emulator
        exited or whose in-place load never attached asks for it, as the test holds the lock.
        """
        qptest.prepare_directories()
        self.set_phase("starting", "Preparing the Android TV device")
        await self._ensure_avd()
        self.set_phase("starting", "Starting the display")
        await self._spawn(
            "xvfb",
            [
                "Xvfb",
                DISPLAY,
                "-screen",
                "0",
                f"{DISPLAY_SIZE}x24",
                "-nolisten",
                "tcp",
                "-nocursor",
            ],
        )
        for _ in range(100):
            if Path("/tmp/.X11-unix/X0").exists():
                break
            await asyncio.sleep(0.1)
        await self._spawn(
            "x11vnc",
            [
                "x11vnc",
                "-display",
                DISPLAY,
                "-rfbport",
                str(VNC_PORT),
                "-localhost",
                "-forever",
                "-shared",
                "-nopw",
                "-viewonly",
                "-noxrecord",
                "-noxfixes",
                "-nowf",
                "-nocursor",
                "-wait",
                "10",
                "-defer",
                "10",
                "-quiet",
            ],
        )
        for _ in range(100):
            with contextlib.suppress(OSError):
                _, writer = await asyncio.open_connection("127.0.0.1", VNC_PORT)
                writer.close()
                self.is_display_ready = True
                break
            await asyncio.sleep(0.1)
        await qptest.run("adb", "start-server", timeout=30)
        arguments = [
            "emulator",
            "-avd",
            qptest.AVD_NAME,
            "-port",
            str(qptest.CONSOLE_PORT),
            "-gpu",
            EMULATOR_GPU,
            "-memory",
            EMULATOR_MEMORY,
            "-cores",
            EMULATOR_CORES,
            "-no-boot-anim",
            "-no-metrics",
            "-no-audio",
            "-skin",
            "1920x1080",
            "-fixed-scale",
        ]
        session = read_json(qptest.SESSION_PATH)
        restoring_phase = "Restoring your session from its snapshot"
        if is_restoring is None:
            restoring_phase = "Restoring your session after an interrupted test"
            is_restoring = bool(session) and not lock_is_held()
        is_restoring = is_restoring and bool(session)
        if is_restoring:
            # A test ended without restoring the owner's session (for example, the
            # container restarted). Boot from the saved session instead.
            arguments += ["-snapshot", qptest.TEST_SNAPSHOT, "-no-snapshot-save"]
            self.set_phase("starting", restoring_phase)
        else:
            arguments += ["-no-snapshot"]
            self.set_phase("starting", "Starting Android")
        await self._spawn("emulator", arguments)
        deadline = time.monotonic() + BOOT_TIMEOUT_SECONDS
        try:
            restore_deadline = time.monotonic() + RESTORE_ADB_SECONDS
            await self._wait_for_adb(min(deadline, restore_deadline) if is_restoring else deadline)
        except RuntimeError as error:
            if not is_restoring or "did not attach to ADB" not in str(error):
                raise
            # A session whose guest never answers ADB fails on every load: set it aside, boot fresh.
            await self._teardown()
            kept = qptest.keep_unrestorable_session()
            print(f"the saved session never attached to ADB; kept it in {kept}", flush=True)
            return await self._start(is_restoring=False)
        self.set_phase("starting", "Android is booting")
        await self._wait_for_boot(deadline)
        if is_restoring:
            await qptest.finish_owner_restore(self.console)
        self.set_phase("starting", "Installing QueuePilot")
        await self.ensure_app()
        await adb(
            "shell",
            "am",
            "start",
            "-n",
            f"{qptest.PACKAGE}/{qptest.ACTIVITY}",
            timeout=30,
            check=False,
        )
        self.ready_at = now()
        self.touch()
        print(f"ready in {self.ready_at - self.started_at:.1f} s", flush=True)
        self.set_phase("running", "Ready")
        asyncio.get_event_loop().create_task(self._watch_emulator())

    async def _spawn(self, name, command):
        environment = {**qptest.ENVIRONMENT, "DISPLAY": DISPLAY}
        if name == "emulator":
            # The emulator allocates with tcmalloc, which by default keeps freed memory.
            # A snapshot load frees the renderer's state for the whole guest (over 1 GiB
            # after a test); decommit returns it to the system instead of holding it.
            environment.setdefault("TCMALLOC_AGGRESSIVE_DECOMMIT", "true")
        with open(qptest.LOGS / f"{name}.log", "ab") as log:
            log.write(f"\n--- {time.strftime('%Y-%m-%dT%H:%M:%S')} {' '.join(command)}\n".encode())
            log.flush()
            process = await asyncio.create_subprocess_exec(
                *command, stdout=log, stderr=log, env=environment, start_new_session=True
            )
        self.processes[name] = process
        return process

    async def _wait_for_adb(self, deadline):
        await qptest.wait_for_adb(deadline, lambda: self._check_alive("emulator"))

    async def _wait_for_boot(self, deadline):
        while True:
            self._check_alive("emulator")
            booted = await adb("shell", "getprop", "sys.boot_completed", timeout=15, check=False)
            if booted.strip() == "1":
                return
            if time.monotonic() > deadline:
                raise RuntimeError("Android did not finish booting")
            await asyncio.sleep(2)

    def _is_alive(self, name):
        process = self.processes.get(name)
        return process is not None and process.returncode is None

    def _check_alive(self, name):
        process = self.processes.get(name)
        if process is None or process.returncode is not None:
            tail = (qptest.LOGS / f"{name}.log").read_text(errors="replace")[-600:]
            raise RuntimeError(f"{name} exited: {tail.strip()}")

    async def _watch_emulator(self):
        process = self.processes.get("emulator")
        if process is None:
            return
        await process.wait()
        # Wait for the lock instead of skipping when it is held: a test's end request
        # can arrive while the emulator dies, and the state must not stay `running`.
        async with self.lifecycle:
            if self.processes.get("emulator") is not process or self.state != "running":
                return
            print(f"the emulator exited unexpectedly ({process.returncode})", flush=True)
            self.error = "The emulator exited unexpectedly"
            await self._teardown()
            self._record_stop("emulator exited")
            self.set_phase("stopped", "Stopped")

    async def stop(self, reason):
        async with self.lifecycle:
            if self.state == "stopped":
                return
            self.set_phase("stopping", "Stopping Android")
            await self._teardown()
            self._record_stop(reason)
            self.set_phase("stopped", "Stopped")

    def _record_stop(self, reason):
        self.last_stop = {"reason": reason, "at": now()}
        write_json(qptest.STATE / "last-stop.json", self.last_stop)

    async def _teardown(self):
        emulator = self.processes.get("emulator")
        if emulator and emulator.returncode is None:
            with contextlib.suppress(Exception):
                await self.console.command("kill", timeout=5)
            with contextlib.suppress(asyncio.TimeoutError):
                await asyncio.wait_for(emulator.wait(), 30)
        self.console.close()
        self.remote.close()
        self.is_display_ready = False
        for name in ("emulator", "x11vnc", "xvfb"):
            process = self.processes.pop(name, None)
            if process and process.returncode is None:
                with contextlib.suppress(ProcessLookupError):
                    os.killpg(process.pid, signal.SIGTERM)
                try:
                    await asyncio.wait_for(process.wait(), 10)
                except asyncio.TimeoutError:  # noqa: UP041 - its own class in the container's Python 3.10
                    with contextlib.suppress(ProcessLookupError):
                        os.killpg(process.pid, signal.SIGKILL)
                    await process.wait()
        await qptest.run("adb", "kill-server", timeout=15, check=False)

    # ----- input --------------------------------------------------------
    async def press(self, key):
        await self.remote.press(key)

    async def type_text(self, text):
        await self.remote.type_text(text)

    # ----- background ---------------------------------------------------
    async def monitor(self):
        while True:
            await asyncio.sleep(5)
            try:
                if self.test and self.test.get("status") == "running" and not lock_is_held():
                    print("test lock released without an end request; restoring", flush=True)
                    async with self.lifecycle:
                        await self.end_test()
                if (
                    self.state == "running"
                    and not self.test
                    and not self.lifecycle.locked()
                    and now() >= self.last_activity + self.idle_seconds
                ):
                    await self.stop("idle")
                await self.broadcast()
            except Exception as error:  # keep monitoring
                print(f"monitor: {error}", flush=True)

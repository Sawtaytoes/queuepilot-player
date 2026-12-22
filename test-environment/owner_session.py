"""Keeps the owner's session intact while an automated test borrows the emulator."""

import asyncio
import contextlib
import fcntl
import time

import qptest
from aiohttp import web
from qptest import write_json


def now():
    return time.time()


def lock_is_held():
    """True while a test command holds the shared lock file."""
    qptest.LOCK_PATH.touch(exist_ok=True)
    with open(qptest.LOCK_PATH, "a") as handle:
        try:
            fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            return True
        fcntl.flock(handle, fcntl.LOCK_UN)
        return False


class OwnerSession:
    """The part of the environment that saves the session before a test and restores it after."""

    async def begin_test(self, label):
        if not lock_is_held():
            raise web.HTTPConflict(text="Hold the test lock before beginning a test")
        if self.test:
            raise web.HTTPConflict(text="A test is already active")
        # A new snapshot would overwrite the owner's pending recovery snapshot.
        if qptest.SESSION_PATH.exists():
            raise web.HTTPConflict(text="The previous test session still needs to be restored")
        self.test = {"label": label[:120], "startedAt": now(), "status": "starting"}
        # A test that had to start the emulator stops it again when it finishes.
        self.stop_after_test = self.state != "running"
        await self.broadcast()
        try:
            task = self.request_start()
            if task is not None:
                await task
            if self.state != "running":
                raise RuntimeError(self.error or "The emulator is not running")
            self.test["status"] = "saving"
            await self.broadcast()
            write_json(
                qptest.SESSION_PATH,
                {
                    "label": self.test["label"],
                    "startedAt": self.test["startedAt"],
                    "snapshot": qptest.TEST_SNAPSHOT,
                },
            )
            began = time.monotonic()
            await self.console.command(f"avd snapshot save {qptest.TEST_SNAPSHOT}", timeout=900)
            print(
                f'saved the session for "{self.test["label"]}" in {time.monotonic() - began:.1f} s',
                flush=True,
            )
            self.test["status"] = "running"
            await self.broadcast()
        except Exception:
            self.test = None
            with contextlib.suppress(FileNotFoundError):
                qptest.SESSION_PATH.unlink()
            await self.broadcast()
            raise

    async def end_test(self):
        if not self.test and not qptest.SESSION_PATH.exists():
            return
        if self.test:
            self.test["status"] = "restoring"
        await self.broadcast()
        try:
            is_restored = False
            if self.state == "running" and self._is_alive("emulator"):
                try:
                    await self._restore_in_place()
                    is_restored = True
                except Exception as error:  # recovered below: boot from the snapshot
                    # A guest that never answers ADB after the load is stopped and booted, too.
                    if self._is_alive("emulator") and "did not attach to ADB" not in str(error):
                        raise
                    print(f"the restore failed: {error}", flush=True)
            if not is_restored and qptest.SESSION_PATH.exists():
                # The emulator exited during the test (for example, the kernel's OOM killer), or
                # its guest never answered ADB after the load. The snapshot is on disk: boot from it.
                await self._teardown()
                if self.stop_after_test:
                    # The next start boots from the saved session.
                    self._record_stop("your session comes back at the next start")
                    self.set_phase("stopped", "Stopped")
                else:
                    self.error = None
                    self.started_at = now()
                    self.ready_at = None
                    self.set_phase("starting", "Restoring your session from its snapshot")
                    try:
                        await self._start(is_restoring=True)
                    except Exception as error:
                        self.error = str(error)
                        await self._teardown()
                        self.set_phase("error", "Restore failed")
                        raise
        finally:
            self.test = None
            self.touch()
            await self.broadcast()
            if self.stop_after_test:
                self.stop_after_test = False
                asyncio.get_event_loop().create_task(self.stop("the automated test finished"))

    async def _restore_in_place(self):
        began = time.monotonic()
        await self.console.command(f"avd snapshot load {qptest.TEST_SNAPSHOT}", timeout=900)
        print(f"restored the session in {time.monotonic() - began:.1f} s", flush=True)
        self.remote.close()
        deadline = time.monotonic() + 120
        await self._wait_for_adb(deadline)
        await self._wait_for_boot(deadline)
        await qptest.finish_owner_restore(self.console)
        await self.ensure_app()

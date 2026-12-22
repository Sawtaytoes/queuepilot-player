"""Owner snapshot recovery tests. All emulator, display, and ADB calls are faked."""

import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import AsyncMock, Mock, patch

import qptest


class HTTPConflict(Exception):
    def __init__(self, *, text):
        super().__init__(text)


# The code that borrows the session answers with HTTP errors.
# Provide the import-time decorator so these tests need only the standard library.
with patch.dict(
    "sys.modules",
    {
        "aiohttp": SimpleNamespace(
            ClientSession=None,
            ClientTimeout=None,
            WSMsgType=None,
            web=SimpleNamespace(middleware=lambda handler: handler, HTTPConflict=HTTPConflict),
        )
    },
):
    import emulator
    import owner_session
    import supervisor


LOAD = f"avd snapshot load {qptest.TEST_SNAPSHOT}"
DELETE = f"avd snapshot delete {qptest.TEST_SNAPSHOT}"
SET_TIME = ("adb", "-s", qptest.SERIAL, "shell", "cmd", "alarm", "set-time", "1700000000123")


class OwnerRestoreTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.session = Path(self.enterContext(tempfile.TemporaryDirectory())) / "test-session.json"
        self.enterContext(patch.object(qptest, "STATE", self.session.parent))
        self.enterContext(patch.object(qptest, "SESSION_PATH", self.session))
        self.enterContext(
            patch.object(qptest.time, "time_ns", return_value=1_700_000_000_123_456_789)
        )
        self.enterContext(patch.object(qptest, "prepare_directories"))
        self.enterContext(patch.object(qptest, "run", side_effect=self.command))
        self.enterContext(patch.object(emulator, "adb", new=AsyncMock()))
        self.enterContext(
            patch.object(emulator, "Path", return_value=SimpleNamespace(exists=lambda: True))
        )
        self.enterContext(
            patch.object(emulator.asyncio, "open_connection", return_value=(None, Mock()))
        )
        self.lock_is_held = Mock(return_value=False)
        self.enterContext(patch.object(owner_session, "lock_is_held", self.lock_is_held))
        self.enterContext(patch.object(emulator, "lock_is_held", self.lock_is_held))
        self.env = emulator.Environment()
        self.env.started_at = emulator.now()
        self.env.set_phase = Mock()
        self.env.console.command = AsyncMock(side_effect=self.console_command)
        self.env._ensure_avd = AsyncMock()
        self.env._spawn = AsyncMock()
        self.env._wait_for_adb = AsyncMock(
            side_effect=lambda deadline: self.steps.append("ADB ready")
        )
        self.env._wait_for_boot = AsyncMock(
            side_effect=lambda deadline: self.steps.append("Android ready")
        )
        self.env.ensure_app = AsyncMock(side_effect=lambda: self.steps.append("ensure app"))
        self.steps = []
        self.snapshot_exists = True
        self.clock_error = None
        qptest.write_json(self.session, {"label": "owner", "snapshot": qptest.TEST_SNAPSHOT})

    async def command(self, *arguments, **options):
        if arguments == ("adb", "start-server"):
            return ""
        self.assertEqual(arguments, SET_TIME)
        self.assertTrue(options["check"])
        self.assertTrue(self.session.is_file())
        self.assertTrue(self.snapshot_exists)
        self.steps.append("set-time")
        if self.clock_error:
            raise self.clock_error
        return ""

    async def console_command(self, line, **options):
        self.steps.append(line)
        if line == DELETE:
            self.assertTrue(self.session.is_file())
            self.snapshot_exists = False

    def assert_session_preserved(self):
        self.assertTrue(self.snapshot_exists)
        self.assertEqual(
            qptest.read_json(self.session), {"label": "owner", "snapshot": qptest.TEST_SNAPSHOT}
        )

    async def test_in_place_restore_syncs_before_deleting_markers(self):
        await self.env._restore_in_place()
        self.assertEqual(
            self.steps, [LOAD, "ADB ready", "Android ready", "set-time", DELETE, "ensure app"]
        )
        self.assertFalse(self.snapshot_exists)
        self.assertFalse(self.session.exists())

    async def test_boot_restore_syncs_before_deleting_markers(self):
        await self.env._start()
        self.assertEqual(
            self.env._spawn.await_args.args[1][-3:],
            ["-snapshot", qptest.TEST_SNAPSHOT, "-no-snapshot-save"],
        )
        self.assertEqual(
            self.steps, ["ADB ready", "Android ready", "set-time", DELETE, "ensure app"]
        )
        self.assertFalse(self.snapshot_exists)
        self.assertFalse(self.session.exists())

    async def test_cold_boot_does_not_sync_or_delete(self):
        self.session.unlink()
        await self.env._start()
        self.assertEqual(self.env._spawn.await_args.args[1][-1], "-no-snapshot")
        self.assertEqual(self.steps, ["ADB ready", "Android ready", "ensure app"])

    async def test_failed_in_place_load_preserves_markers(self):
        self.env.console.command.side_effect = RuntimeError("snapshot load failed")
        with self.assertRaisesRegex(RuntimeError, "snapshot load failed"):
            await self.env._restore_in_place()
        self.env.console.command.assert_awaited_once_with(LOAD, timeout=900)
        self.assertEqual(self.steps, [])
        self.assert_session_preserved()

    async def test_failed_boot_readiness_preserves_markers(self):
        self.env._wait_for_boot.side_effect = RuntimeError("Android did not finish booting")
        with self.assertRaisesRegex(RuntimeError, "Android did not finish booting"):
            await self.env._start(is_restoring=True)
        self.assertEqual(self.steps, ["ADB ready"])
        self.assert_session_preserved()

    async def test_clock_failure_preserves_markers_on_both_paths(self):
        self.clock_error = RuntimeError("alarm set-time failed")
        for restore in (self.env._restore_in_place, self.env._start):
            with self.subTest(restore=restore.__name__):
                self.steps.clear()
                with self.assertRaisesRegex(RuntimeError, "alarm set-time failed"):
                    await restore()
                self.assertEqual(self.steps[-3:], ["ADB ready", "Android ready", "set-time"])
                self.assert_session_preserved()

    def snapshot_on_disk(self):
        """A saved session on disk, a recorded teardown, and a recorded move of the session."""
        snapshot = self.session.parent / "avd" / "snapshots" / qptest.TEST_SNAPSHOT
        snapshot.mkdir(parents=True)
        (snapshot / "ram.bin").write_text("owner")
        self.enterContext(patch.object(qptest, "SNAPSHOTS", snapshot.parent))
        self.enterContext(patch.object(qptest, "KEPT_SNAPSHOTS", self.session.parent / "kept"))
        self.env._teardown = AsyncMock(side_effect=lambda: self.steps.append("teardown"))
        keep = qptest.keep_unrestorable_session

        def recorded_keep():
            self.steps.append("keep")
            return keep()

        self.enterContext(
            patch.object(qptest, "keep_unrestorable_session", side_effect=recorded_keep)
        )
        return snapshot

    def assert_kept(self, snapshot):
        self.assertFalse(snapshot.exists())
        self.assertFalse(self.session.exists())
        [kept] = (self.session.parent / "kept").iterdir()
        self.assertEqual((kept / "snapshot" / "ram.bin").read_text(), "owner")
        self.assertEqual(qptest.read_json(kept / "test-session.json")["label"], "owner")

    def emulator_boots(self):
        return [
            call.args[1] for call in self.env._spawn.await_args_list if call.args[0] == "emulator"
        ]

    async def test_restore_that_never_attaches_keeps_the_session_and_boots_fresh(self):
        snapshot = self.snapshot_on_disk()
        attach = [RuntimeError("the emulator did not attach to ADB"), None]

        async def wait_for_adb(deadline):
            # The saved session gets a short wait; the fresh boot gets the whole boot timeout.
            wait = deadline - emulator.time.monotonic()
            if len(attach) == 2:
                self.assertLessEqual(wait, emulator.RESTORE_ADB_SECONDS)
            else:
                self.assertGreater(wait, emulator.RESTORE_ADB_SECONDS)
            error = attach.pop(0)
            if error:
                raise error
            self.steps.append("ADB ready")

        self.env._wait_for_adb = AsyncMock(side_effect=wait_for_adb)
        await self.env._start()
        boots = self.emulator_boots()
        self.assertEqual(boots[0][-3:], ["-snapshot", qptest.TEST_SNAPSHOT, "-no-snapshot-save"])
        self.assertEqual(boots[1][-1], "-no-snapshot")
        # The emulator is stopped before its snapshot moves.
        self.assertEqual(
            self.steps, ["teardown", "keep", "ADB ready", "Android ready", "ensure app"]
        )
        self.assert_kept(snapshot)

    async def test_restore_whose_emulator_exits_keeps_the_session_in_place(self):
        snapshot = self.snapshot_on_disk()
        self.env._wait_for_adb.side_effect = RuntimeError("emulator exited: out of memory")
        with self.assertRaisesRegex(RuntimeError, "emulator exited"):
            await self.env._start()
        self.assertEqual(len(self.emulator_boots()), 1)
        self.assertEqual(self.steps, [])
        self.assertTrue((snapshot / "ram.bin").exists())
        self.assert_session_preserved()

    async def test_other_in_place_error_with_a_live_emulator_still_fails(self):
        snapshot = self.snapshot_on_disk()
        self.env.test = {"label": "a test", "status": "running"}
        self.env.state = "running"
        self.env._is_alive = Mock(return_value=True)
        self.env.broadcast = AsyncMock()
        self.env.console.command.side_effect = RuntimeError("snapshot load failed")
        with self.assertRaisesRegex(RuntimeError, "snapshot load failed"):
            await self.env.end_test()
        self.assertEqual(self.emulator_boots(), [])
        self.assertEqual(self.steps, [])
        self.assertTrue((snapshot / "ram.bin").exists())
        self.assert_session_preserved()
        self.assertIsNone(self.env.test)

    async def test_other_in_place_error_with_a_dead_emulator_boots_from_the_snapshot(self):
        self.snapshot_on_disk()
        self.env.test = {"label": "a test", "status": "running"}
        self.env.state = "running"
        # Alive when the restore begins, dead when its load fails.
        self.env._is_alive = Mock(side_effect=[True, False])
        self.env.broadcast = AsyncMock()
        self.env.remote = Mock()
        load_error = RuntimeError("the console closed the connection")

        async def console_command(line, **options):
            if line == LOAD:
                self.steps.append(line)
                raise load_error
            await self.console_command(line, **options)

        self.env.console.command.side_effect = console_command
        await self.env.end_test()
        boots = self.emulator_boots()
        self.assertEqual(len(boots), 1)
        self.assertEqual(boots[0][-3:], ["-snapshot", qptest.TEST_SNAPSHOT, "-no-snapshot-save"])
        self.assertEqual(self.steps[:4], [LOAD, "teardown", "ADB ready", "Android ready"])
        phases = [call.args[1] for call in self.env.set_phase.call_args_list]
        self.assertIn("Restoring your session from its snapshot", phases)
        self.assertNotIn("Restoring your session after an interrupted test", phases)
        self.assertIsNone(self.env.test)

    async def test_in_place_restore_that_never_attaches_boots_fresh_after_the_test(self):
        snapshot = self.snapshot_on_disk()
        self.env.test = {"label": "a test", "status": "running"}
        self.env.state = "running"
        self.env._is_alive = Mock(return_value=True)
        self.env.broadcast = AsyncMock()
        self.env.remote = Mock()
        never = RuntimeError("the emulator did not attach to ADB")
        attach = [never, never, None]

        async def wait_for_adb(deadline):
            error = attach.pop(0)
            if error:
                raise error
            self.steps.append("ADB ready")

        self.env._wait_for_adb = AsyncMock(side_effect=wait_for_adb)
        await self.env.end_test()
        boots = self.emulator_boots()
        self.assertEqual(boots[0][-3:], ["-snapshot", qptest.TEST_SNAPSHOT, "-no-snapshot-save"])
        self.assertEqual(boots[1][-1], "-no-snapshot")
        self.assertEqual(
            self.steps,
            [LOAD, "teardown", "teardown", "keep", "ADB ready", "Android ready", "ensure app"],
        )
        self.assert_kept(snapshot)
        self.assertIsNone(self.env.test)

    async def test_cold_boot_that_never_attaches_still_fails(self):
        self.session.unlink()
        self.env._wait_for_adb.side_effect = RuntimeError("the emulator did not attach to ADB")
        with self.assertRaisesRegex(RuntimeError, "did not attach"):
            await self.env._start()
        self.assertEqual([c.args[0] for c in self.env._spawn.await_args_list].count("emulator"), 1)

    async def test_later_test_cannot_overwrite_pending_recovery(self):
        self.lock_is_held.return_value = True
        with self.assertRaisesRegex(HTTPConflict, "still needs to be restored"):
            await self.env.begin_test("next test")
        self.assertEqual(self.steps, [])
        self.assertIsNone(self.env.test)
        self.assert_session_preserved()


class SupervisorTest(unittest.TestCase):
    def test_the_server_runs_the_environment_that_these_tests_cover(self):
        self.assertIs(supervisor.Environment, emulator.Environment)


if __name__ == "__main__":
    unittest.main()

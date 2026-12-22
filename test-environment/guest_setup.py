"""What the emulator needs before it is useful: its virtual device, and the app on it."""

import os
from pathlib import Path

import qptest
from qptest import read_json

EMULATOR_MEMORY = os.environ.get("QPT_EMULATOR_MEMORY", "4096")
EMULATOR_CORES = os.environ.get("QPT_EMULATOR_CORES", "4")
# ANGLE on SwiftShader. `swiftshader_indirect` (discontinued in emulator 36.4.9, still
# accepted) held about 1 GiB more host memory through the same checks and grew faster.
EMULATOR_GPU = os.environ.get("QPT_EMULATOR_GPU", "swangle")


class GuestSetup:
    """The part of the environment that makes the virtual device and installs the app."""

    async def _ensure_avd(self):
        avd = qptest.AVD_HOME / f"{qptest.AVD_NAME}.avd"
        if not (qptest.AVD_HOME / f"{qptest.AVD_NAME}.ini").exists():
            await qptest.run(
                "bash",
                "-c",
                f"printf 'no\\n' | avdmanager create avd --name {qptest.AVD_NAME} "
                f"--package '{qptest.SYSTEM_IMAGE}' --device tv_1080p --force",
                timeout=300,
            )
        config = avd / "config.ini"
        values = dict(line.split("=", 1) for line in config.read_text().splitlines() if "=" in line)
        values.update(
            {
                "hw.lcd.width": "1920",
                "hw.lcd.height": "1080",
                "hw.lcd.density": "240",
                "hw.initialOrientation": "landscape",
                "skin.name": "1920x1080",
                "skin.path": "1920x1080",
                "hw.keyboard": "yes",
                "hw.ramSize": EMULATOR_MEMORY,
                "hw.cpu.ncore": EMULATOR_CORES,
                "hw.gpu.enabled": "yes",
                "hw.gpu.mode": EMULATOR_GPU,
                "disk.dataPartition.size": "6G",
                "hw.audioInput": "no",
            }
        )
        config.write_text("".join(f"{key}={value}\n" for key, value in values.items()))
        # Without a window manager the emulator window keeps its saved position.
        # Pin it to the origin so the 1:1 window fills the virtual display.
        user = avd / "emulator-user.ini"
        settings = (
            dict(line.split(" = ", 1) for line in user.read_text().splitlines() if " = " in line)
            if user.exists()
            else {}
        )
        settings.update({"window.x": "0", "window.y": "0"})
        user.write_text("".join(f"{key} = {value}\n" for key, value in settings.items()))

    async def ensure_app(self):
        """Install the pinned build, or else the latest release, when it differs."""
        pin = read_json(qptest.PIN_PATH)
        target = None
        if pin and Path(pin.get("path", "")).is_file():
            target = {
                "path": pin["path"],
                "version": pin.get("label", "pinned build"),
                "source": "pinned",
            }
        else:
            release = qptest.latest_release()
            if release:
                target = {**release, "source": "release"}
        if target is None:
            self.app = {"warning": "No release APK is available"}
            return
        wanted = qptest.file_sha256(target["path"])
        installed = await qptest.installed_apk_sha256()
        warning = None
        if installed != wanted:
            if self.state == "starting":
                self.set_phase("starting", f"Installing QueuePilot {target['version']}")
            try:
                await qptest.install_apk(target["path"])
            except RuntimeError as error:
                # Keep the installed app and its data; report instead of failing the start.
                warning = f"QueuePilot {target['version']} was not installed: {error}"
                print(warning, flush=True)
        self.app = {
            "source": target["source"] if warning is None else "installed",
            "version": target["version"],
            "versionName": await qptest.installed_version_name(),
            "sha256": wanted,
            "warning": warning,
        }

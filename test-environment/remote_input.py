"""Remote buttons and typed text for the emulator, from the browser page."""

import asyncio
import contextlib

import qptest

DISPLAY = ":0"

# Remote buttons reach the guest the way a desktop keyboard does: XTEST key events
# (xdotool) into the emulator window, which forwards them to the guest's virtual
# keyboard. The emulator's own shortcuts supply Back (Ctrl+Backspace) and Menu
# (Ctrl+M). This system image refuses `sendevent` from the shell user, and the
# console's `event send` does not reach it. Media keys have no X equivalent the
# emulator forwards, so they use `input keyevent` on a persistent ADB shell.
X_KEYS = {
    "up": "Up",
    "down": "Down",
    "left": "Left",
    "right": "Right",
    "ok": "Return",
    "back": "ctrl+BackSpace",
    "home": "Home",
    "menu": "ctrl+m",
    "delete": "BackSpace",
}
ANDROID_KEYS = {
    "playPause": "KEYCODE_MEDIA_PLAY_PAUSE",
    "rewind": "KEYCODE_MEDIA_REWIND",
    "fastForward": "KEYCODE_MEDIA_FAST_FORWARD",
}


def shell_quote(text):
    return "'" + text.replace("'", "'\\''") + "'"


class RemoteInput:
    """Carries remote presses and typed text to the emulator."""

    def __init__(self):
        self.shell = None
        self.is_focused = False
        self.lock = asyncio.Lock()

    async def _xdotool(self, *arguments):
        process = await asyncio.create_subprocess_exec(
            "xdotool",
            *arguments,
            env={**qptest.ENVIRONMENT, "DISPLAY": DISPLAY},
            stdout=asyncio.subprocess.DEVNULL,
            stderr=asyncio.subprocess.PIPE,
        )
        _, error = await process.communicate()
        if process.returncode != 0:
            raise RuntimeError(f"xdotool failed: {error.decode(errors='replace').strip()[-200:]}")

    async def focus(self):
        # No window manager runs, so keyboard focus follows the pointer.
        await self._xdotool("mousemove", "960", "540")
        self.is_focused = True

    async def _shell(self, line):
        if self.shell is None or self.shell.returncode is not None:
            self.shell = await asyncio.create_subprocess_exec(
                "adb",
                "-s",
                qptest.SERIAL,
                "shell",
                stdin=asyncio.subprocess.PIPE,
                stdout=asyncio.subprocess.DEVNULL,
                stderr=asyncio.subprocess.DEVNULL,
                env=qptest.ENVIRONMENT,
            )
        self.shell.stdin.write(line.encode() + b"\n")
        await self.shell.stdin.drain()

    async def press(self, key):
        async with self.lock:
            if key in X_KEYS:
                if not self.is_focused:
                    await self.focus()
                await self._xdotool("key", "--clearmodifiers", X_KEYS[key])
            elif key in ANDROID_KEYS:
                await self._shell(f"input keyevent {ANDROID_KEYS[key]}")
            else:
                raise ValueError("unknown key")

    async def type_text(self, text):
        # `input text` covers punctuation that the emulator window does not
        # translate from X key events (a colon, for example).
        text = "".join(character for character in text if 32 <= ord(character) < 127)[:200]
        if not text:
            return
        async with self.lock:
            await self._shell("input text " + shell_quote(text.replace(" ", "%s")))

    def close(self):
        if self.shell is not None and self.shell.returncode is None:
            with contextlib.suppress(ProcessLookupError):
                self.shell.kill()
        self.shell = None
        self.is_focused = False

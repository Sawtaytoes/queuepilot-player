#!/usr/bin/env python3
"""Photographs every main screen with the invented fixtures, for looking at a design; emulator only.

It checks nothing. Run it through `queuepilot-test run`, as tools/tv-checks.sh is; the pictures
go to /fixtures/look-<label>/. It takes about a minute, where the whole suite takes an hour:

  queuepilot-test run --source /source/.worktrees/<branch> --label '<branch> look' -- \\
    python3 -u /source/.worktrees/<branch>/tools/look.py <label>
"""

import os
import subprocess
import sys
import time

import perf_probe
import smoke as s

KEYS = {"up": 19, "down": 20, "left": 21, "right": 22, "ok": 23, "back": 4}
folder = "/fixtures/look-" + (sys.argv[1] if len(sys.argv) > 1 else "candidate")


def keys(*names, pause=0.35):
    for name in names:
        s.adb("shell", "input", "keyevent", str(KEYS[name]))
        time.sleep(pause)


def shot(name, settle=1.2):
    time.sleep(settle)
    with open(f"{folder}/{name}.png", "wb") as out:
        out.write(s.adb("exec-out", "screencap", "-p"))
    print("shot", name, flush=True)


def page(name, label, then=()):
    """Opens a rail page by its name and photographs it, without failing the other pages."""
    try:
        s.click(label)
        time.sleep(1)
        keys(*then)
        shot(name)
    except Exception as error:  # a missing page must not lose the other pictures
        print("SKIPPED", name, type(error).__name__, flush=True)


def main():
    hardware = s.adb("shell", "getprop", "ro.hardware").decode().strip()
    assert hardware in ("ranchu", "goldfish"), "Emulator only"
    os.makedirs(folder, exist_ok=True)
    s.adb("shell", "wm", "size", "reset")
    s.adb("shell", "wm", "density", "320")  # what the Shields draw at
    s.ensure_inspector()
    s.adb("shell", "pm", "clear", s.PACKAGE)
    s.adb("shell", "am", "start", "-n", s.PACKAGE + "/dev.queuepilot.player.MainActivity")
    shot("01-welcome", 2)
    perf_probe.sign_in()
    s.adb("shell", "am", "force-stop", s.PACKAGE)
    perf_probe.start()
    shot("02-who", 3)
    s.launch()
    shot("03-home", 4)
    keys("right", "right")
    shot("04-home-later")
    keys(*["down"] * 8)
    shot("04b-continue")
    s.launch()
    keys("left", "left")
    shot("05-rail", 2)
    page("06-watching", "Watching", ("right",))
    page("07-history", "History", ("right",))
    page("08-movies", "Movies", ("right",))
    try:
        s.open_library("Archive")
        shot("09-library", 3)
        keys("down", "right", "right")
        shot("10-library-focus")
        keys("ok")
        shot("11-title", 3)
        keys("back")
    except Exception as error:
        print("SKIPPED library", type(error).__name__, flush=True)
    page("12-search", "Search")
    page("13-settings", "Settings", ("right",))
    subprocess.run(["chmod", "-R", "a+rX", folder], check=False)


if __name__ == "__main__":
    main()

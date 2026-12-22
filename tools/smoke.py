#!/usr/bin/env python3
"""Exercise the real TV UI against invented Plex authorization and media fixtures."""

import re
import subprocess
import sys
import time
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

import smoke_main
import smoke_page
import smoke_ui

SERIAL = "emulator-5554"
PACKAGE = "dev.queuepilot.player.prototype"


def activity_records(dump, package=PACKAGE):
    return smoke_ui.activity_records(dump, package)


record_state = smoke_ui.record_state


def adb(*args):
    return subprocess.check_output(
        ["adb", "-s", SERIAL, *args], stderr=subprocess.STDOUT, timeout=30
    )


def app_file(name):
    """A file in the app's data directory, or None for a release build. run-as reads only a
    debuggable build, and the lab's emulator image does not allow adb root. Checks of a release
    build skip what they would read here and keep what they see on screen."""
    try:
        return adb("shell", "run-as", PACKAGE, "cat", name).decode()
    except subprocess.CalledProcessError:
        if is_debuggable():
            raise
        print("SKIP: a release build does not let the checks read " + name, flush=True)
        return None


def is_debuggable():
    return (
        "DEBUGGABLE"
        in adb("shell", "dumpsys", "package", PACKAGE).decode().split("pkgFlags=")[1].split("\n")[0]
    )


def dump():
    """The active window's UI hierarchy, from the emulator-only inspector."""
    hardware = adb("shell", "getprop", "ro.hardware").decode().strip()
    assert hardware in ("ranchu", "goldfish"), "Inspector must never target a physical TV"
    result = adb("shell", "am", "instrument", "-w", "-r", "dev.queuepilot.inspector/.Dump").decode()
    match = re.search(r"INSTRUMENTATION_RESULT: xml=(.*)", result)
    if not match:
        raise AssertionError("UI hierarchy unavailable: " + result)
    return smoke_page.raise_descriptions(ET.fromstring(match.group(1)))


def ensure_inspector():
    """Install the emulator-only UI inspector, as tv-checks.sh does, when it is missing. A check run
    by itself through `queuepilot-test run` has no inspector until this installs it."""
    if b"dev.queuepilot.inspector" in adb(
        "shell", "pm", "list", "packages", "dev.queuepilot.inspector"
    ):
        return
    import os

    source = os.environ["QUEUEPILOT_TEST_SOURCE"]
    fixtures = os.environ["FIXTURE_ROOT"]
    subprocess.check_call(
        ["bash", source + "/tools/ui-inspector/build.sh", fixtures + "/inspector-build"]
    )
    adb("install", "-r", "--force-queryable", fixtures + "/inspector-build/inspector.apk")


def screen(recovered=0):
    """The app's screen. When the TV launcher has come to the front, see return_from_launcher."""
    root = dump()
    if not window_package(root).startswith(LAUNCHER_PREFIXES):
        return root
    # Every attempt counts, including one skipped because the app came back on its own.
    if recovered >= 3:
        raise AssertionError(
            "The TV launcher was in front of the app on three recovery attempts.\n" + shown(root)
        )
    return_from_launcher(root)
    return screen(recovered + 1)


# The Android TV launcher can come to the front over the running app after it is stopped and
# started: a one-time promotion ("Free live TV channels", "Buy and rent movies on your TV"), or
# its own home screen with notice cards. Its tabs share names with the app's controls ("Home"),
# so a check must never tap it, and a check knows the launcher by its window's package, never by
# a label. Recovery happens only while the app's own screen and process still exist beneath the
# launcher, and must bring back that same screen and process. Anything else means the app
# stopped, and the check fails, so a crash is never hidden.
PROMOTION_BUTTONS = ("Continue", "Dismiss", "Not now", "No thanks")
LAUNCHER_PREFIXES = ("com.google.android.tv", "com.google.android.apps.tv")


def window_package(root):
    node = next(root.iter("node"), None)
    return node.get("package", "") if node is not None else ""


def shown(root):
    return "\n".join(n.get("text", "") for n in root.iter("node") if n.get("text", "").strip())


def focused_package():
    found = re.search(
        r"mCurrentFocus=Window\{\S+ \S+ ([^/\s}]+)",
        adb("shell", "dumpsys window | grep -m1 mCurrentFocus; true").decode(),
    )
    return found.group(1) if found else ""


def focused_window():
    """The focused window as dumpsys names it, best effort: a diagnostic must never stop recovery."""
    try:
        return adb("shell", "dumpsys window | grep -m1 mCurrentFocus; true").decode().strip()
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
        return f"unavailable ({type(error).__name__})"


def app_process():
    """The app's process id, or '' when it is not running."""
    return adb("shell", "pidof " + PACKAGE + "; true").decode().strip()


def app_activity():
    """The identity of the app's live screen in the activity manager, or '' when it has none."""
    found = re.search(
        r"ActivityRecord\{(\w+) u0 " + re.escape(PACKAGE) + r"/\S*MainActivity",
        adb("shell", "dumpsys activity activities").decode(),
    )
    return found.group(1) if found else ""


def return_from_launcher(root):
    for _ in range(6):
        # The launcher can hold focus for a moment while the app comes forward.
        if not focused_package().startswith(LAUNCHER_PREFIXES):
            return
        time.sleep(0.5)
    root = dump()
    # Act only on a launcher window that is still in front: the app may have just come back,
    # and its own buttons share names with the promotion's ("Continue").
    if not window_package(root).startswith(LAUNCHER_PREFIXES) or not focused_package().startswith(
        LAUNCHER_PREFIXES
    ):
        return
    before, process = app_activity(), app_process()
    if not before or not process:
        raise AssertionError(
            "The TV launcher is in front and the app screen or its process is gone; the app stopped.\n"
            + shown(root)
        )
    button = next((n for n in root.iter("node") if n.get("text") in PROMOTION_BUTTONS), None)
    first = next((n.get("text") for n in root.iter("node") if n.get("text", "").strip()), "")
    print(
        "Launcher window:", focused_window(), flush=True
    )  # a diagnostic sample; see docs/testing.md
    if button is None:
        print("The TV launcher came to the front:", first, flush=True)
    elif not focused_package().startswith(LAUNCHER_PREFIXES):
        # The app came back before the tap: skip it, but the checks below still prove it is the
        # same screen and process.
        print("The app came back before the launcher promotion was answered:", first, flush=True)
    else:
        print("Dismiss the TV launcher promotion:", first, "·", button.get("text"), flush=True)
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", button.get("bounds")))
        adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
        time.sleep(1)
    if focused_package() != PACKAGE:
        launch()  # the same intent brings the existing task forward
    for _ in range(6):
        if focused_package() == PACKAGE:
            break
        time.sleep(0.5)
    else:
        raise AssertionError(
            "The app did not return after the TV launcher came to the front.\n" + shown(dump())
        )
    # Android keeps a stopped screen's record after its process dies and restarts the process
    # under it, so the record alone cannot prove the app survived: the process must be the same.
    if app_activity() != before or app_process() != process:
        raise AssertionError(
            "The app was recreated after the TV launcher came to the front; the original had stopped."
        )


HOME_HEADING = "What are we watching?"


def is_home(root=None):
    """Home is in front: its heading without QueuePilot (the demo, or Plex alone), or the guide's
    Watching control with QueuePilot connected. Compose keeps the control's name on a child node."""
    nodes = (root if root is not None else screen()).iter("node")
    return any(
        n.get("text") == HOME_HEADING
        or (
            n.get("content-desc", "").startswith("Watching, ")
            and n.get("content-desc", "").endswith(". Change people")
        )
        for n in nodes
    )


def home(tries=10):
    for _ in range(tries):
        if is_home():
            return
        time.sleep(0.6)
    raise AssertionError("Home is not in front\n" + text())


def choose_people(*names):
    return smoke_ui.choose_people(sys.modules[__name__], *names)


def tap_desc(part):
    """Taps the first node whose spoken name contains part, as the guide's blocks name themselves
    with their times, which a check cannot know in advance. Returns that name."""
    for _ in range(10):
        node = next((n for n in screen().iter("node") if part in n.get("content-desc", "")), None)
        if node is not None:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
            time.sleep(0.5)
            return node.get("content-desc")
        time.sleep(0.6)
    raise AssertionError("Missing control containing: " + part + "\n" + text())


def has_desc(value):
    return any(n.get("content-desc") == value for n in screen().iter("node"))


def text():
    return "\n".join(n.get("text", "") for n in screen().iter("node"))


def choose_display_size(percent):
    return smoke_ui.choose_display_size(sys.modules[__name__], percent)


def contains(value):
    for _ in range(10):
        if value in text():
            return
        time.sleep(0.6)
    raise AssertionError("Missing text: " + value + "\n" + text())


def click(label):
    return smoke_ui.click(sys.modules[__name__], label)


def open_library(name):
    return smoke_ui.open_library(sys.modules[__name__], name)


def cast_photos(*names):
    return smoke_ui.cast_photos(sys.modules[__name__], *names)


pixels = smoke_ui.pixels
ink = smoke_ui.ink


def shot(name):
    Path("/fixtures/" + name + ".png").write_bytes(adb("exec-out", "screencap", "-p"))


def post(path):
    urllib.request.urlopen(
        urllib.request.Request("http://127.0.0.1:9010/" + path, method="POST"), timeout=5
    ).read()


def launch(is_asked=False):
    """Start the activity and wait for its first frame (am start -W); print the start time. A cold
    start with QueuePilot connected asks Who's watching first; unless is_asked, Back answers it,
    which keeps the stored choice and opens Home (who_watching_smoke.py checks the screen)."""
    out = adb(
        "shell",
        "am",
        "start",
        "-W",
        "-n",
        PACKAGE + "/dev.queuepilot.player.MainActivity",
        "--ez",
        "fixture",
        "true",
    ).decode()
    print(
        "Launch:", " ".join(re.findall(r"(?:LaunchState|TotalTime|WaitTime): \S+", out)), flush=True
    )
    time.sleep(1)
    if not is_asked and is_whos_watching():
        print("Who's watching: Back keeps the stored choice", flush=True)
        back()
        time.sleep(0.7)


def is_whos_watching():
    """Who's watching (QueuePilot's people) is in front: its title and its Everyone choice. It reads
    the window once, without launcher recovery, because return_from_launcher calls launch()."""
    found = list(dump().iter("node"))
    return any(n.get("text") == "Who's watching?" for n in found) and any(
        n.get("content-desc") == "Everyone" for n in found
    )


def back():
    adb("shell", "input", "keyevent", "4")
    time.sleep(0.3)


def answer_resume(label):
    """A title with a saved position asks before it plays; wait for the question, then answer."""
    contains(label)
    click(label)


def enter_pin(value):
    return smoke_ui.enter_pin(sys.modules[__name__], value)


# Media3 freezes the position it reports at a pause at the playback thread's last update, a moment
# before the player really stops; the resume reports where it stopped. So a measured step back on
# resume is the rewind minus that pause delay, which is never negative: up to 659 ms on the busy
# emulator, for 0.5.9 and 0.6.2 alike (2026-11-18; Docket task_cqi9gl0fmwlt3mgg).
PAUSE_DELAY_MS = 1000


def is_rewind(step_back_ms, seconds):
    """Whether a measured step back on resume is a rewind of `seconds`: short of it by less than
    PAUSE_DELAY_MS, and past it by at most 150 ms of rounding."""
    want = seconds * 1000
    return want - PAUSE_DELAY_MS < step_back_ms <= want + 150


RESUMED_LINE = smoke_ui.RESUMED_LINE


def resumed_activities(dump=None):
    return smoke_ui.resumed_activities(sys.modules[__name__], dump)


def is_in_front(lines):
    return smoke_ui.is_in_front(PACKAGE, lines)


def wait_backgrounded(seconds=15):
    return smoke_ui.wait_backgrounded(sys.modules[__name__], seconds)


def wait_stopped(seconds=20):
    return smoke_ui.wait_stopped(sys.modules[__name__], seconds)


def main():
    smoke_main.run(sys.modules[__name__])


if __name__ == "__main__":
    main()

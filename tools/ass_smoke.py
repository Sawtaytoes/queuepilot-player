#!/usr/bin/env python3
"""Exercise real ASS playback; compare generated screenshots with the libass reference on host."""

import re
import time

import smoke as s


def key(value):
    s.adb("shell", "input", "keyevent", str(value))
    time.sleep(0.3)


def open_subtitles():
    if not any(
        (n.get("content-desc") or "").startswith("Subtitles, ") for n in s.screen().iter("node")
    ):
        key(23)
    node = next(
        n
        for n in s.screen().iter("node")
        if (n.get("content-desc") or "").startswith("Subtitles, ")
    )
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    s.adb("shell", "input", "tap", str((x + right) // 2), str((y + bottom) // 2))
    time.sleep(0.4)


def hide_controls():
    if any(
        (n.get("content-desc") or "").startswith("Subtitles, ") for n in s.screen().iter("node")
    ):
        key(4)
        time.sleep(0.3)


def choose(fragment):
    node = next(
        n
        for n in s.screen().iter("node")
        if fragment in (n.get("content-desc", "") or n.get("text", ""))
    )
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    s.adb("shell", "input", "tap", str((x + right) // 2), str((y + bottom) // 2))
    time.sleep(0.4)


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
s.post("_ass")
s.adb("shell", "pm", "clear", s.PACKAGE)
s.adb("logcat", "-c")
s.launch()
if "Sign in with Plex" in s.text():
    s.click("Sign in with Plex")
    s.contains("ABCD")
    s.post("_claim")
    s.contains("Choose a Plex profile")
    s.click("Ada")
    s.home()
s.click("Home")
s.click("Series")
s.open_library("Series")
s.click("Orbit Nine")
s.click("Season 1")
s.click("Orbit Nine, S1 · E9 · The signal")
s.click("Play")
s.answer_resume("Resume from 1:00")
time.sleep(6)
s.shot("ass-authored")
time.sleep(2)
s.shot("ass-moving")
logs = s.adb("logcat", "-d", "-s", "QueuePilotLibass").decode()
assert "ABeeZee" in logs, logs
assert "fontselect" in logs, logs
assert re.search(r"Restored overlapping cues=5 at=", logs), logs
key(127)
open_subtitles()
choose("Authored ASS")
key(126)
time.sleep(4)
s.shot("ass-selected")
open_subtitles()
choose("Off")
time.sleep(4)
s.shot("ass-off")
key(127)
open_subtitles()
choose("Plain text")
time.sleep(1)
open_subtitles()
choose("Authored ASS")
time.sleep(4)
hide_controls()
s.shot("ass-reenabled-paused")
key(89)
time.sleep(4)
hide_controls()
s.shot("ass-seek-paused")
key(126)
time.sleep(4)
s.shot("ass-after-seek")


# Move beyond the long cues' end + the native 60-second retention window,
# then seek backward while paused. Both overlaps must be rehydrated from the file.
def seek_to(seconds):
    if not any(
        (n.get("content-desc") or "").startswith("Timeline, ") for n in s.screen().iter("node")
    ):
        key(19)
    node = next(
        n for n in s.screen().iter("node") if (n.get("content-desc") or "").startswith("Timeline, ")
    )
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    s.adb(
        "shell",
        "input",
        "tap",
        str(round(left + (right - left) * seconds / 240)),
        str((top + bottom) // 2),
    )
    time.sleep(4)
    hide_controls()


key(127)
seek_to(220)
s.shot("ass-expired")
seek_to(60)
s.shot("ass-restored-long")
open_subtitles()
choose("Off")
open_subtitles()
choose("Authored ASS")
time.sleep(4)
hide_controls()
s.shot("ass-long-reenabled")
assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
s.back()
s.post("_online")
print(
    "PASS: embedded font selected, authored ASS track, subtitle Off, SRT/ASS switching, backward seek; pixel comparison required on host"
)

#!/usr/bin/env python3
"""Play after a video stopped: the reason in the middle of the screen, and Play that opens the file
again or asks for a new conversion, from the remote and from another device; emulator only.

Run after conversion_smoke.py, whose fixtures and signed-in state it uses."""

import json
import time
import urllib.request

import smoke as s

FIXTURE = "http://127.0.0.1:9010/"
CONVERSION = "/video/:/transcode/universal/"
CANNOT_PLAY = "When a file can't play directly · "
MEDIA_PLAY_PAUSE, MEDIA_PLAY = "85", "126"


def calls(name):
    with urllib.request.urlopen(FIXTURE + "_requests") as answer:
        return [r for r in json.load(answer) if r["path"] == CONVERSION + name]


def session(request):
    return request["query"]["session"][0]


def wait_for(find, label, limit=40):
    end = time.monotonic() + limit
    while time.monotonic() < end:
        found = find()
        if found:
            return found
        time.sleep(0.25)
    s.shot("play-again-failed")
    raise AssertionError("Timed out waiting for " + label)


def ready(kind):
    """The app logs each time that the player has video to show."""
    log = s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(errors="replace")
    return f"Player ready, playing, {kind}" in log


def key(code):
    s.adb("logcat", "-c")
    s.adb("shell", "input", "keyevent", code)


def wait_text(value, label):
    wait_for(lambda: value in s.text(), label)


def set_cannot_play(label):
    s.click("Settings")
    s.click("Playback")
    rows = [n.get("content-desc", "") for n in s.screen().iter("node")]
    s.click(next(row for row in rows if row.startswith(CANNOT_PLAY)))
    s.click(label)
    s.contains(CANNOT_PLAY + label)
    s.back()
    s.back()


def leave(marker):
    """Back out of the player, whose first Back may only hide its controls."""
    for _ in range(3):
        s.back()
        time.sleep(1)
        if marker in s.text():
            return
    s.contains(marker)


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.launch()
s.home()

# 1. The server refuses the file. The wait names the server, then the failure says so.
s.click("Movies")
s.open_library("Films")
s.click("Paper Moons")
s.post("_refuse_video")
s.click("Play")
wait_text("The media server stopped sending this video. Trying again…", "the refusal's note")
wait_text("This file couldn't be played.", "the first failure")
s.contains("Press Play to try again.")
s.shot("play-again-failure")

# 2. Play while the server still refuses fails again, and says so again.
key(MEDIA_PLAY)
wait_for(lambda: "This file couldn't be played." not in s.text(), "the message to clear")
wait_text("This file couldn't be played.", "the second failure")

# 3. The server recovers. Another device's Play, through the media session, opens the file again.
s.post("_serve_video")
s.adb("logcat", "-c")
s.adb("shell", "cmd", "media_session", "dispatch", "play")
wait_for(lambda: ready("direct"), "the file to play after the media session's Play")
assert "This file couldn't be played." not in s.text(), "The message stayed over the video"
leave("Paper Moons")

# 4. A conversion that fails ends its session on the server; Play asks for a new one.
set_cannot_play("Convert on the server")
s.post("_unplayable")
s.click("Series")
s.open_library("Series")
for name in ("Orbit Nine", "Season 1", "Orbit Nine, S1 · E9 · The signal"):
    s.click(name)
s.post("_refuse_video")
s.click("Play")
s.answer_resume("Start from the beginning")
wait_text("The server's conversion stopped. Press Play to try again.", "the conversion's failure")
first = session(calls("start.m3u8")[-1])
wait_for(lambda: first in [session(r) for r in calls("stop")], "the failed session's stop")
s.post("_serve_video")
key(MEDIA_PLAY_PAUSE)
wait_for(lambda: ready("converted"), "a new conversion to play")
second = session(calls("start.m3u8")[-1])
assert second != first, "Play opened the ended conversion again"
leave("Watch with Ada")
wait_for(lambda: second in [session(r) for r in calls("stop")], "the new session's stop")

# Restore the defaults for the checks that follow.
s.post("_online")
set_cannot_play("Ask")
assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
print(
    "PASS: a video that stops says why, a second failure says so again, and Play from the remote "
    "or from another device opens the file again or asks for a new conversion",
    flush=True,
)

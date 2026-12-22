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
CANNOT = "This file couldn't be played."
MEDIA_PLAY = "126"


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


def wait_failure(label):
    """The reason stands in the middle and beside the title; the second shows that it is new."""
    wait_for(lambda: s.text().count(CANNOT) == 2, label)


def play_from_another_device():
    """As a phone or a voice assistant does it: through the media session, not as a key."""
    s.adb("logcat", "-c")
    command = ("am", "instrument", "-w", "-r", "-e", "session", "play")
    result = s.adb("shell", *command, "dev.queuepilot.inspector/.Dump").decode()
    assert "INSTRUMENTATION_RESULT: sessions=1" in result, result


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
    """Back out of the player, whose first Back may only hide its controls. The player names the
    title too, so its page is known by the line that names the profile."""
    for _ in range(3):
        s.back()
        time.sleep(1)
        if marker in s.text():
            return
    s.contains(marker)


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
listener = "'dev.queuepilot.inspector/dev.queuepilot.inspector.Dump$Listener'"
s.adb("shell", "cmd", "notification", "allow_listener", listener)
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
wait_failure("the first failure")
s.contains("Press Play to try again.")
s.shot("play-again-failure")

# 2. Play while the server still refuses fails again, and says so again.
key(MEDIA_PLAY)
wait_for(lambda: CANNOT not in s.text(), "the message to clear")
wait_failure("the second failure")

# 3. The server recovers. Another device's Play opens the file again, and the controls that came
# with the failure hide by themselves.
s.post("_serve_video")
play_from_another_device()
wait_for(lambda: ready("direct"), "the file to play after another device's Play")
wait_for(lambda: not s.has_desc("Back to title"), "the controls to hide")
assert CANNOT not in s.text(), "The message stayed over the video"
leave("Watch with Ada")

# 4. A conversion that fails ends its session on the server. Another device's Play asks for a new
# one, never for the ended one's address.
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
sessions = [session(r) for r in calls("start.m3u8")]
wait_for(lambda: sessions[-1] in [session(r) for r in calls("stop")], "the ended session's stop")
s.post("_serve_video")
s.post("_conversion_refused")
play_from_another_device()
s.contains("Conversion is turned off on this server.")
assert len(calls("start.m3u8")) == len(sessions), "Play opened the ended conversion again"

# 5. Play on the remote, with that panel still open, asks once more and plays.
s.post("_conversion_allowed")
key(MEDIA_PLAY)
wait_for(lambda: ready("converted"), "a new conversion to play")
second = session(calls("start.m3u8")[-1])
assert second not in sessions, "Play opened the ended conversion again"
assert "Conversion is turned off" not in s.text(), "The panel stayed over the video"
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

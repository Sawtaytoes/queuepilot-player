#!/usr/bin/env python3
"""Plex's audio and subtitle choices, the resume question, chapters row, skip amounts, frame-rate
matching and playback options; emulator only.

Run after library_smoke.py, with the fixture QueuePilot server still connected: its queue that
plays as Grace proves a choice is saved for the queue's own profile. layout_smoke.py, which
clears the app's data, follows it."""

import json
import re
import time
import urllib.request

import smoke as s
from smoke_player import choose, focused, key, nodes, open_chip, selected

FIXTURE = "http://127.0.0.1:9010/"


def fetch(path):
    return json.load(urllib.request.urlopen(FIXTURE + path))


def saves():
    return fetch("_stream_saves")


def timelines():
    return [
        r
        for r in fetch("_requests")
        if r["path"] == "/:/timeline" and r["query"].get("ratingKey") == ["102"]
    ]


def wait_for(predicate, label, limit=30):
    for _ in range(limit * 4):
        if predicate():
            return
        time.sleep(0.25)
    raise AssertionError("Timed out waiting for " + label)


def exit_player():
    for _ in range(4):
        if "Watch with Ada" in s.text() or "Your watching queues" in s.text():
            return
        s.back()
        time.sleep(0.4)


def open_episode():
    s.click("Home")
    s.click("Series")
    s.open_library("Series")
    s.click("Orbit Nine")
    s.click("Season 1")
    s.click("Orbit Nine, S1 · E9 · The signal")
    s.click("Play")


def paused_at():
    known = len(timelines())
    key(127)
    wait_for(
        lambda: any(r["query"].get("state") == ["paused"] for r in timelines()[known:]),
        "paused timeline",
    )
    return int(
        [r for r in timelines()[known:] if r["query"].get("state") == ["paused"]][-1]["query"][
            "time"
        ][0]
    )


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.adb("logcat", "-c")
s.launch()
s.click("Home")
if not s.has_desc("Switch profile, Ada"):
    s.click(
        next(
            n.get("content-desc")
            for n in nodes()
            if n.get("content-desc", "").startswith("Switch profile, ")
        )
    )
    s.click("Ada")
s.home()

# Playback options in Settings: the defaults, a changed skip amount, and the caption style.
s.click("Settings")
s.click("Playback")
s.contains("Skip amounts apply")
for row in (
    "Skip forward, under 1 hour · 10 seconds",
    "Skip forward, 1 hour or longer · 30 seconds",
    "Skip back · 10 seconds",
    "Match frame rate · On",
    "Subtitle size and background",
):
    assert s.has_desc(row), row
s.shot("playback-settings")
s.click("Skip back · 10 seconds")
assert selected() == ["10 seconds"], selected()
s.click("15 seconds")
s.contains("Skip back · 15 seconds")
s.click("Subtitle size and background")
s.contains("Android's caption style")
if s.has_desc("Open caption settings"):
    s.click("Open caption settings")
    time.sleep(2)
    top = s.adb("shell", "dumpsys", "activity", "activities").decode()
    assert re.search(r"mResumedActivity.*(settings|Settings)", top), "Caption settings did not open"
    s.back()
    time.sleep(1)
    s.contains("Playback")
else:
    s.back()
s.back()

# 1. Plex's selected streams are played, and the resume question offers both answers.
s.post("_plex_tracks/selected")
open_episode()
s.contains("Resume from 0:04")
s.contains("Start from the beginning")
f = focused()
assert f is not None and f.get("content-desc") == "Resume from 0:04", (
    f.attrib if f is not None else None
)
s.shot("resume-prompt")
known = len(timelines())
s.click("Start from the beginning")
wait_for(
    lambda: any(r["query"].get("state") == ["playing"] for r in timelines()[known:]),
    "playing timeline",
)
first = next(r for r in timelines()[known:] if r["query"].get("state") == ["playing"])
assert int(first["query"]["time"][0]) < 3000, first
key(127)
time.sleep(1)
# A 30-second episode skips forward 10 seconds; Back uses the stored 15.
assert s.has_desc("Fast-forward 10 seconds")
assert s.has_desc("Rewind 15 seconds")
open_chip("Audio")
assert len(selected()) == 1 and "Commentary" in selected()[0], selected()
choose("Commentary")
time.sleep(2)
assert not saves(), saves()
open_chip("Audio")
choose("Original stereo")
wait_for(
    lambda: any(x["query"].get("audioStreamID") == ["9001"] for x in saves()), "saved audio choice"
)
open_chip("Subtitles")
assert len(selected()) == 1 and "Signs and songs" in selected()[0], selected()
s.shot("plex-selected-subtitles")
choose("Off")
wait_for(
    lambda: any(x["query"].get("subtitleStreamID") == ["0"] for x in saves()), "saved subtitles off"
)
assert all(x["profile"] == "ada" and x["query"].get("allParts") == ["1"] for x in saves()), saves()
logs = s.adb("logcat", "-d", "-s", "QueuePilotFrameRate").decode()
assert "frameRate=30.0 on=true" in logs, logs

# 2. Chapters row (Down from controls): choosing a chapter seeks to its timestamp.
key(20)
s.contains("CHAPTERS · 3")
s.contains("The relay")
s.contains("Closing")
s.shot("player-chapters")
choose("Closing, 0:20")
key(126)
time.sleep(1.5)
assert paused_at() >= 20000
exit_player()
s.contains("Watch with Ada")

# 3. The saved choice comes back from Plex, and Resume continues at the saved point.
s.click("Play")
s.answer_resume("Resume from 0:04")
time.sleep(2)
key(127)
open_chip("Audio")
assert len(selected()) == 1 and "Original stereo" in selected()[0], selected()
s.back()
open_chip("Subtitles")
assert len(selected()) == 1 and selected()[0].startswith("Off"), selected()
exit_player()
s.contains("Watch with Ada")

# 4. A subtitle file beside the media, selected by Plex, is loaded and played.
s.post("_plex_tracks/external")
s.click("Play")
s.answer_resume("Start from the beginning")
time.sleep(2)
key(127)
open_chip("Subtitles")
assert len(selected()) == 1 and "Sidecar" in selected()[0], selected()
s.shot("plex-external-subtitles")
s.back()
assert any(
    r["path"] == "/library/streams/9005" and r["profile"] == "ada" for r in fetch("_requests")
)
exit_player()
s.contains("Watch with Ada")


# 4b. An extra plays its own file's tracks: the trailer on the show's screen never loads the
# episode's subtitle file that just played.
def sidecars():
    return len([r for r in fetch("_requests") if r["path"] == "/library/streams/9005"])


s.back()
s.back()
wait_for(lambda: "Play trailer" in s.text(), "the show with Play trailer")
before = sidecars()


def is_playing():
    return any(
        n.get("resource-id", "").endswith(":id/exo_content_frame")
        or n.get("content-desc", "") in ("Play", "Pause")
        for n in nodes()
    )


for attempt in range(2):
    if attempt and (is_playing() or "Play trailer" not in s.text()):
        break
    s.click("Play trailer")
    for _ in range(40):
        if is_playing():
            break
        time.sleep(0.25)
    if is_playing():
        break
if not is_playing():
    raise AssertionError(
        "Timed out waiting for the trailer\n"
        + "\n".join(
            n.get("content-desc") or n.get("text", "")
            for n in nodes()
            if n.get("content-desc") or n.get("text")
        )
    )
time.sleep(3)
assert sidecars() == before, "The trailer loaded the episode subtitle file"
for _ in range(4):
    if "Play trailer" in s.text():
        break
    s.back()
    time.sleep(0.5)
s.click("Season 1")
s.click("Orbit Nine, S1 · E9 · The signal")
s.contains("Watch with Ada")

# 5. Plex selected nothing: the account's languages decide.
s.post("_plex_tracks/account")
s.click("Play")
s.answer_resume("Start from the beginning")
time.sleep(2)
key(127)
open_chip("Audio")
assert len(selected()) == 1 and "Original stereo" in selected()[0], selected()
s.back()
open_chip("Subtitles")
assert len(selected()) == 1 and "Full subtitles" in selected()[0], selected()
s.back()

# 6. Playback settings from the Video chip: frame-rate matching off clears the display-mode request.
open_chip("Video")
key(126)  # Plays on: a paused video keeps its controls on the screen.
s.adb("logcat", "-c")
choose("Match frame rate")
wait_for(
    lambda: "on=false preferredMode=0"
    in s.adb("logcat", "-d", "-s", "QueuePilotFrameRate").decode(),
    "frame-rate request cleared",
)
# The video stops while the TV may switch, then goes on, and the controls hide by themselves.
wait_for(
    lambda: "The video opens" in s.adb("logcat", "-d", "-s", "QueuePilotFrameRate").decode(),
    "the video to open after the display",
)
wait_for(
    lambda: "Player ready, playing" in s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(),
    "the video to play on",
)
wait_for(lambda: not s.has_desc("Back to title"), "the controls to hide after the switch")
key(127)
s.adb("logcat", "-c")
open_chip("Video")
choose("Match frame rate")
wait_for(
    lambda: "on=true" in s.adb("logcat", "-d", "-s", "QueuePilotFrameRate").decode(),
    "frame-rate matching restored",
)
exit_player()
s.contains("Watch with Ada")


# 7. Queues. When Plex selects nothing, the queue profile's own languages decide.
def play_queue(who):
    s.post("_native_reset")
    s.click("Home")
    s.click("Watching")
    s.contains("Your watching queues")
    if any(n.get("text") == "Clear" for n in nodes()):
        s.click("Clear")
    s.contains("Plays as " + who)
    queue = next(
        (
            n.get("content-desc")
            for n in nodes()
            if "Plays as " + who + "." in n.get("content-desc", "")
            and "Locked" not in n.get("content-desc", "")
            and n.get("content-desc", "").endswith("Play queue")
        ),
        None,
    )
    assert queue, "No queue plays as " + who
    s.click(queue)
    time.sleep(3)
    key(127)


s.post("_plex_tracks/account")
play_queue("Ada")
open_chip("Subtitles")
assert len(selected()) == 1 and "Full subtitles" in selected()[0], selected()
exit_player()
s.contains("Your watching queues")
play_queue("Grace")
open_chip("Subtitles")
assert len(selected()) == 1 and "Signs and songs" in selected()[0], selected()
exit_player()
s.contains("Your watching queues")
s.post("_plex_tracks/selected")
play_queue("Grace")
open_chip("Audio")
assert len(selected()) == 1 and "Commentary" in selected()[0], selected()
choose("Original stereo")
wait_for(
    lambda: any(
        x["profile"] == "grace" and x["query"].get("audioStreamID") == ["9001"] for x in saves()
    ),
    "queue profile save",
)
assert all(x["profile"] == "grace" for x in saves()), saves()
exit_player()
s.contains("Your watching queues")

# Restore the stored skip amount for the checks that follow.
s.click("Settings")
s.click("Playback")
s.click("Skip back · 15 seconds")
s.click("10 seconds")
s.contains("Skip back · 10 seconds")
s.back()
assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
s.post("_online")
s.post("_native_reset")
print(
    "PASS: Plex-selected audio and subtitles, choices saved per profile (library as Ada, queue as Grace), a sidecar subtitle that a trailer played next never loads, account languages when Plex selects nothing, the resume question, chapters row, length-based skip amounts, frame-rate toggle, and playback options from Settings and the player",
    flush=True,
)

#!/usr/bin/env python3
"""Title facts, the show header, Plex-style player controls, instant D-pad skip, and BIF thumbnails; emulator only.

Run after rail_smoke.py, signed in as the fixture account."""

import json
import re
import time
import urllib.request

import smoke as s
import smoke_page

FIXTURE = "http://127.0.0.1:9010/"


def requests(path):
    return [
        r for r in json.load(urllib.request.urlopen(FIXTURE + "_requests")) if r["path"] == path
    ]


def nodes():
    return list(s.screen().iter("node"))


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def focused():
    return next((n for n in nodes() if n.get("focused") == "true"), None)


def wait(check, what, limit=30):
    first = None
    for _ in range(limit):
        found = check()
        if found is not None and found is not False:
            return found
        if first is None:
            first = [n.get("content-desc") for n in nodes() if n.get("content-desc")]
        time.sleep(0.3)
    logs = s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(errors="replace")
    descs = [n.get("content-desc") for n in nodes() if n.get("content-desc")]
    raise AssertionError(
        "Timed out waiting for "
        + what
        + "\nfirst_descs="
        + repr(first)
        + "\ndescs="
        + repr(descs)
        + "\nlogs="
        + logs
        + "\n"
        + s.text()
    )


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
s.adb("shell", "wm", "size", "reset")
s.adb("shell", "wm", "density", "reset")
width, height = map(int, re.findall(r"(\d+)x(\d+)", s.adb("shell", "wm", "size").decode())[-1])
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.launch()
s.click("Home")
s.home()
if s.has_desc("Switch profile, Morgan"):
    s.click("Switch profile, Morgan")
    s.click("Ada")
    s.home()

# A film's title screen: the facts line, genres, scores, time left, credits, and a cast row.
s.click("Movies")
s.click("Films")
s.click("Glass City")
s.contains("Watch with Ada")
for line in (
    "2024 · PG · 1 h 52 min · Lantern Pictures",
    "Drama, Mystery",
    "Critics 8.1 · Audience 7.6",
    "38 min left",
    "Directed by Ines Cole · Written by Theo Marsh",
):
    s.contains(line)
s.contains("Cast")
s.cast_photos("Mara Quill", "Omar Reed")
assert any(n.get("content-desc") == "Mara Quill. The courier" for n in nodes())
s.shot("details-facts-film")

# A show's season list starts with the show's own facts, progress, and summary.
s.back()
s.click("Series")
s.open_library("Series")
s.click("Orbit Nine")
s.contains("2021 · TV-PG · 1 season · 12 episodes · Northlight Studio")
s.contains("3 of 12 episodes watched")
s.contains("A relay crew keeps a distant station talking to home.")
s.shot("details-facts-show")
smoke_page.order(s, "3 of 12 episodes watched", "Season 1")

# Instant D-pad Right while controls are hidden seeks immediately and shows a BIF thumbnail.
BIF = "/library/parts/1102/indexes/sd"
fetched = len(requests(BIF))
s.adb("logcat", "-c")
s.click("Season 1")
s.click("Orbit Nine, S1 · E9 · The signal")
s.click("Play")
s.answer_resume("Resume from 0:04")
wait(lambda: len(requests(BIF)) == fetched + 1, "BIF fetched at player start", limit=30)
time.sleep(1.5)
taps = ["22"]
s.adb("shell", "input", "keyevent", taps[0])


def seek_preview():
    """The preview and the timeline from one screen: they show for 0.8 seconds. On a slow host
    the screen can come too late, so press again: Left and Right in turn, to stay in the film."""
    screen = [(n.get("content-desc") or "", n) for n in nodes()]
    preview = next((n for d, n in screen if d.startswith("Seek preview, ") and "frame" in d), None)
    timeline = next((n for d, n in screen if d.startswith("Timeline, ")), None)
    if preview is not None and timeline is not None:
        return preview, timeline
    taps.append("21" if taps[-1] == "22" else "22")
    s.adb("shell", "input", "keyevent", taps[-1])
    return None


preview, timeline = wait(seek_preview, "a seek preview with a frame on instant skip", limit=20)
s.shot("player-instant-skip-preview")
logs = s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(errors="replace")
assert "Seek +10000 ms ->" in logs, ("Instant D-pad right must seek immediately", logs)
spoken = preview.get("content-desc")
match = re.search(r"Seek preview, (\d+):(\d\d), frame (\d+) of 7$", spoken)
assert match, spoken
seconds, frame = int(match[1]) * 60 + int(match[2]), int(match[3])
assert frame == min(7, seconds // 5 + 1), ("The frame must match the time", spoken)
bar = bounds(timeline)
x1, y1, x2, y2 = bounds(preview)
assert 0 <= x1 < x2 <= width and 0 <= y1 < y2 <= bar[1], (
    "The preview sits above the bar, inside the screen",
    (x1, y1, x2, y2),
    bar,
)
wait(
    lambda: not any((n.get("content-desc") or "").startswith("Seek preview") for n in nodes()),
    "the seek HUD to auto-hide",
    limit=20,
)

# Pausing shows the Plex-style bottom controls with transport buttons and format/bitrate chips.
s.adb("shell", "input", "keyevent", "127")
REQUIRED = (
    "Rewind ",
    "Play",
    "Fast-forward ",
    "Back to title",
    "Video, ",
    "Audio, ",
    "Subtitles, ",
    "Playback speed, ",
    "Playback info",
)


def has_controls():
    descs = [n.get("content-desc") or "" for n in nodes()]
    return all(any(d == req or d.startswith(req) for d in descs) for req in REQUIRED)


wait(has_controls, "Plex-style player controls", limit=20)
s.shot("player-controls-icons")

# Up from the transport row focuses the timeline; Up again hides the controls, as in Plex.
# Playback is paused, so the controls cannot have auto-hidden on their own.
s.adb("shell", "input", "keyevent", "19")
time.sleep(0.4)
assert has_controls(), "The first Up must only move focus to the timeline"
s.adb("shell", "input", "keyevent", "19")
wait(lambda: not has_controls(), "Up from the timeline to hide the controls", limit=10)
# OK brings the controls back on Play/Pause, so the Back presses below unwind as before.
s.adb("shell", "input", "keyevent", "23")
wait(has_controls, "OK to show the controls again", limit=10)


def focused_desc():
    node = focused()
    if node is None:
        return ""
    return next((n.get("content-desc") for n in node.iter("node") if n.get("content-desc")), "")


# With the Info panel open, Up from the Info chip reaches Pin, and Down returns to the chip
# instead of opening the Chapters rows.
for _ in range(12):
    if focused_desc().startswith("Playback info"):
        break
    s.adb("shell", "input", "keyevent", "22")
    time.sleep(0.3)
assert focused_desc().startswith("Playback info"), focused_desc()
s.adb("shell", "input", "keyevent", "23")
INFO_HEADS = ("DIRECT PLAY", "CONVERTED BY SERVER")
wait(lambda: any(n.get("text") in INFO_HEADS for n in nodes()), "Info panel", limit=20)
s.adb("shell", "input", "keyevent", "19")
wait(lambda: focused_desc() == "Pin playback info", "Up from the Info chip to Pin", limit=10)
s.adb("shell", "input", "keyevent", "20")
wait(
    lambda: focused_desc().startswith("Playback info"),
    "Down from Pin back to the Info chip",
    limit=10,
)
assert has_controls(), "Down from Pin must not open the rows"
s.adb("shell", "input", "keyevent", "23")
wait(lambda: not any(n.get("text") in INFO_HEADS for n in nodes()), "Info closed", limit=20)


def rewind_while_playing(*then):
    # Walk to Rewind while paused, so the controls cannot auto-hide mid-walk; then play, press it,
    # and send any further keys in the same command, inside the 800 ms burst.
    for _ in range(12):
        if focused_desc().startswith("Rewind "):
            break
        s.adb("shell", "input", "keyevent", "21")
        time.sleep(0.3)
    assert focused_desc().startswith("Rewind "), focused_desc()
    s.adb("shell", "input", "keyevent", "126", "23", *then)


# The Rewind button with the controls open must not leave a scrub behind. Before 0.6.16 its tap
# burst never ended, so the controls never auto-hid; Up, Up must hide them without seeking back.
rewind_while_playing()
time.sleep(2)
s.adb("logcat", "-c")
s.adb("shell", "input", "keyevent", "19")
time.sleep(0.4)
s.adb("shell", "input", "keyevent", "19")
wait(lambda: not has_controls(), "Up, Up after Rewind to hide the controls", limit=10)
logs = s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(errors="replace")
assert "Seek timeline ->" not in logs, ("Up after a skip button must not seek", logs)
# Pausing while hidden shows the controls on Play/Pause.
s.adb("shell", "input", "keyevent", "127")
wait(has_controls, "pause to show the controls", limit=10)
rewind_while_playing()
wait(lambda: not has_controls(), "the controls to auto-hide after Rewind", limit=40)
# Pausing brings the controls back, so the steps below start as before.
s.adb("shell", "input", "keyevent", "127")
wait(has_controls, "pause to show the controls", limit=10)


def seek_logs():
    return s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(errors="replace")


# Inside the burst, Up, Up after Rewind still hides without a second seek. Auto-hide would take
# 5.8 s (the burst, then 5 s), so hiding within 4 s proves that Up hid the controls.
s.adb("logcat", "-c")
rewind_while_playing("19")
started = time.monotonic()
time.sleep(0.2)
s.adb("shell", "input", "keyevent", "19")
wait(lambda: not has_controls(), "Up, Up inside the Rewind burst to hide", limit=10)
assert time.monotonic() - started < 4.0, "Up, not auto-hide, must hide the controls"
assert "Seek timeline ->" not in seek_logs(), ("Up inside a skip burst must not seek", seek_logs())
s.adb("shell", "input", "keyevent", "127")
wait(has_controls, "pause to show the controls", limit=10)
# A timeline tap still waiting to seek does seek when Up hides the controls.
s.adb("shell", "input", "keyevent", "19")
time.sleep(0.4)
s.adb("logcat", "-c")
s.adb("shell", "input", "keyevent", "22", "19")
wait(lambda: not has_controls(), "Right, Up on the timeline to hide", limit=10)
assert "Seek timeline ->" in seek_logs(), ("Up must seek a waiting timeline tap", seek_logs())
s.adb("shell", "input", "keyevent", "127")
wait(has_controls, "pause to show the controls", limit=10)

# Toggle Info panel from the Info chip and verify bitrate/buffer/sustainability readout.
info_chip = next(n for n in nodes() if (n.get("content-desc") or "").startswith("Playback info"))
ix1, iy1, ix2, iy2 = bounds(info_chip)
s.adb("shell", "input", "tap", str((ix1 + ix2) // 2), str((iy1 + iy2) // 2))
wait(
    lambda: any(n.get("text") in ("DIRECT PLAY", "CONVERTED BY SERVER") for n in nodes()),
    "Info panel",
    limit=20,
)
s.shot("player-info-panel")
s.adb("shell", "input", "tap", str((ix1 + ix2) // 2), str((iy1 + iy2) // 2))

# Up focuses the timeline; Right scrubs with BIF preview and Back cancels/hides. One tap shows its
# preview for 0.8 s, which a busy machine can read too late, so each try taps again.
s.adb("shell", "input", "keyevent", "19")
time.sleep(0.4)
tap_direction = {"key": "21"}


def tapped_preview():
    tap_direction["key"] = "22" if tap_direction["key"] == "21" else "21"
    s.adb("shell", "input", "keyevent", tap_direction["key"])
    labels = [n.get("content-desc") or "" for n in nodes()]
    return any(d.startswith("Seek preview, ") and "frame" in d for d in labels)


wait(tapped_preview, "timeline seek preview", limit=20)
s.shot("player-seek-preview")
s.back()
time.sleep(0.4)
s.back()
time.sleep(0.4)
s.back()
s.back()
s.back()
s.back()
assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
print(
    f"PASS: film and show details show facts, scores, progress, credits, and cast photos; instant D-pad skip shows BIF frame {frame} of 7 at {seconds} s above the bar; Plex-style controls, format chips, and Info panel verified",
    flush=True,
)

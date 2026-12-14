#!/usr/bin/env python3
"""Native queue, audience, graphics, rewind and durable progress checks; emulator only."""

import json
import re
import time
import urllib.request

import smoke as s


def label(node):
    if node is None:
        return ""
    for n in node.iter("node"):
        v = n.get("content-desc") or n.get("text") or ""
        if v.strip():
            return v
    return ""


def events():
    return json.load(urllib.request.urlopen("http://127.0.0.1:9010/_native_events"))


def wait_for(predicate):
    for _ in range(50):
        if predicate():
            return
        time.sleep(0.2)
    raise AssertionError("Expected playback event did not arrive")


def pause_and_resume():
    """Pause, resume, and return how far playback stepped back on resume. The step back is short
    of the rewind by Media3's pause delay; see smoke.is_rewind."""
    known = max((e["sequence"] for e in events()), default=-1)
    s.adb("shell", "input", "keyevent", "127")
    wait_for(lambda: any(e["sequence"] > known and e["state"] == "paused" for e in events()))
    paused = [e for e in events() if e["sequence"] > known and e["state"] == "paused"][-1]
    s.adb("shell", "input", "keyevent", "126")
    wait_for(
        lambda: any(
            e["sequence"] > paused["sequence"] and e["state"] == "playing" for e in events()
        )
    )
    resumed = next(
        e for e in events() if e["sequence"] > paused["sequence"] and e["state"] == "playing"
    )
    print("Rewind on resume:", paused["positionMs"], "->", resumed["positionMs"], flush=True)
    return paused["positionMs"] - resumed["positionMs"]


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
if "Decoded video:" in s.text():
    s.back()
s.post("_native_reset")
s.click("Home")
if s.has_desc("Switch profile, Morgan"):
    s.click("Switch profile, Morgan")
    s.click("Ada")
    s.home()
s.click("Watching")
if "Connect QueuePilot" in s.text():
    s.click("Connect QueuePilot")
    field = next(n for n in s.screen().iter("node") if n.get("class") == "android.widget.EditText")
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", field.get("bounds")))
    s.adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    s.adb("shell", "input", "text", "http://10.0.2.2:9010")
    s.adb("shell", "input", "keyevent", "4")
    s.click("Connect")
else:
    s.choose_people()
s.contains("5 queues")
s.shot("native-queues")
assert "Manga" not in s.text() and "Webtoons" not in s.text()
s.choose_people("Grace")
s.contains("0 queues")
s.contains("Showing 0 of 5 queues")
s.choose_people("Ada", "Grace")
s.contains("2 queues")
s.contains("Showing 2 of 5 queues")
s.shot("native-people-filter")
s.click("Movies & Shows · 2. Ada, Grace. Picks. Plays as Ada. Play queue")
time.sleep(6)
# Rewind on resume is Off by default: resuming continues from the paused position.
step_back = pause_and_resume()
assert s.is_rewind(step_back, 0), ("Rewind Off: resume continues from the pause", step_back)
s.adb("shell", "input", "keyevent", "127")
s.contains("S1 · E9 · The signal")
s.contains("Orbit Nine")
# Down reveals the player rows (Up next + Cast & X-Ray); clicking a cast member opens the full cast view.
s.adb("shell", "input", "keyevent", "20")
time.sleep(0.5)
s.contains("UP NEXT")
s.adb("shell", "input", "keyevent", "20")
time.sleep(0.5)
s.contains("CAST & X-RAY")
s.contains("Nadia Lane")
s.click("Nadia Lane, Captain Mira")
s.contains("Nadia Lane")
s.contains("Captain Mira")
s.contains("Omar Reed")
s.contains("Lena Hart")
s.cast_photos("Nadia Lane", "Omar Reed")
s.shot("native-cast-faces")
s.click("Close")
s.back()
time.sleep(0.4)
portraits = [
    r
    for r in json.load(urllib.request.urlopen("http://127.0.0.1:9010/_requests"))
    if r["path"] == "/photo/:/transcode"
    and r["query"].get("url") == ["https://images.example.com/portraits/omar.jpg"]
]
assert portraits and all(r["profile"] == "ada" for r in portraits), (
    "External portraits must go through the playing server"
)
# Left from Play/Pause reaches Rewind with the D-pad.
s.adb("shell", "input", "keyevent", "21")
time.sleep(0.3)
focus = next((n for n in s.screen().iter("node") if n.get("focused") == "true"), None)
assert focus is not None and label(focus).startswith("Rewind "), (
    "Rewind must be reachable with the D-pad: "
    + str((label(focus), focus.attrib if focus is not None else None))
)
s.shot("native-rounded-controls")
s.post("_native_offline")
s.adb("shell", "input", "keyevent", "126")
time.sleep(0.5)
s.adb("shell", "input", "keyevent", "127")
time.sleep(1)
s.contains("Progress is saved locally")
encrypted = s.app_file("shared_prefs/secrets.xml")


def outbox_size():
    secrets = s.app_file("shared_prefs/secrets.xml")
    return len(re.search(r'<string name="native-events">([^<]*)</string>', secrets).group(1))


if encrypted is not None:  # a release build's outbox cannot be read; the debug run checks it
    assert "native-events" in encrypted and "fixture-session-key" not in encrypted
    # A paused TV reports every 10 seconds. While QueuePilot is unreachable, each report must
    # replace the waiting paused report instead of adding one (a report is about 700 encrypted
    # characters).
    before = outbox_size()
    time.sleep(25)
    after = outbox_size()
    print("Offline outbox while paused:", before, "->", after, "characters", flush=True)
    assert after - before < 300, "Paused progress reports must not pile up in the outbox"
s.post("_online")
s.adb("shell", "input", "keyevent", "126")
time.sleep(0.5)
s.adb("shell", "input", "keyevent", "127")
time.sleep(1)
s.click("Next queue item")
time.sleep(3)
s.adb("shell", "input", "keyevent", "127")
s.contains("S2 · E3 · The return")
s.contains("Harbor Lights")
s.shot("native-next-item")
wait_for(lambda: any(e["index"] == 1 for e in events()))
# An episode's own guest credit comes first; the show's matching credit is not repeated.
s.adb("shell", "input", "keyevent", "20")
time.sleep(0.5)
s.contains("CAST & X-RAY")
s.click("Nadia Lane, Captain Mira (flashback)")
s.contains("Captain Mira (flashback)")
s.contains("Omar Reed")
s.cast_photos("Nadia Lane", "Omar Reed")
assert [n.get("text") for n in s.screen().iter("node")].count("Nadia Lane") == 1
s.shot("native-cast-guest")
s.click("Close")
s.back()
assert any(e["index"] == 0 and e["state"] == "skip" for e in events())
s.adb("shell", "input", "keyevent", "126")
wait_for(lambda: "Your watching queues" in s.text())
wait_for(lambda: any(e["index"] == 1 and e["state"] == "ended" for e in events()))
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.launch()
s.click("Watching")
s.contains("2 queues")
# A stored choice wins over the Off default, then Off is restored for the following checks.
s.click("Settings")
s.click("Rewind on resume · Off")
s.click("3 seconds")
s.contains("Rewind on resume · 3 seconds")
s.post("_native_reset")
s.click("Watching")
s.click("Movies & Shows · 2. Ada, Grace. Picks. Plays as Ada. Play queue")
time.sleep(6)
step_back = pause_and_resume()
assert s.is_rewind(step_back, 3), ("A stored 3-second rewind", step_back)
s.adb("shell", "input", "keyevent", "127")
s.back()
s.back()
s.contains("Your watching queues")
s.click("Settings")
s.click("Rewind on resume · 3 seconds")
s.click("Off")
s.contains("Rewind on resume · Off")
assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
print(
    "PASS: Plex-only queues, persistent people filter, profile-bound native playback, cast faces/roles, rounded controls, resume rewind Off by default and a stored 3-second choice, encrypted offline history retry, next-item playback and restart"
)

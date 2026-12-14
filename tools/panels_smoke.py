#!/usr/bin/env python3
"""Real TV menus: placement, focus, persisted choices, and non-center-blocking playback popovers."""

import re
import time

import smoke as s


def nodes():
    return list(s.screen().iter("node"))


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def label_of(node):
    if node is None:
        return ""
    for n in node.iter("node"):
        v = n.get("content-desc") or n.get("text") or ""
        if v.strip():
            return v
    return ""


def focused():
    return next((n for n in nodes() if n.get("focused") == "true"), None)


def selected():
    out = []
    for n in nodes():
        if n.get("selected") == "true" and n.get("content-desc"):
            out.append(n.get("content-desc"))
        elif n.get("checked") == "true" and label_of(n):
            out.append(label_of(n))
    return out


def key(value):
    s.adb("shell", "input", "keyevent", str(value))
    time.sleep(0.25)


def chip(prefix):
    if not any((n.get("content-desc") or "").startswith(prefix) for n in nodes()):
        key(23)
        time.sleep(0.3)
    return next(n for n in nodes() if (n.get("content-desc") or "").startswith(prefix))


def open_chip(prefix):
    node = chip(prefix)
    box = bounds(node)
    s.adb("shell", "input", "tap", str((box[0] + box[2]) // 2), str((box[1] + box[3]) // 2))
    time.sleep(0.4)
    return box


def tap_row(fragment):
    node = next(n for n in nodes() if fragment in (n.get("content-desc", "") or n.get("text", "")))
    box = bounds(node)
    s.adb("shell", "input", "tap", str((box[0] + box[2]) // 2), str((box[1] + box[3]) // 2))
    time.sleep(0.4)


def popover_right_side(chip_box):
    # Every popover choice row must sit in the right half and above the bottom chip bar, never over center video.
    rows = [
        n
        for n in nodes()
        if n.get("clickable") == "true"
        and any(c.get("state-desc") in ("Selected", "Not selected") for c in n.iter("node"))
    ]
    assert rows, "No popover rows found above chip"
    for r in rows:
        b = bounds(r)
        assert b[0] >= 960 and b[2] <= 1920, (
            "Popover must stay on the right side without covering center video",
            b,
        )
        assert b[3] <= chip_box[1], ("Popover must stay above chip bar", b, chip_box)


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
for density in (240, 320):
    s.adb("shell", "wm", "density", str(density))
    time.sleep(1)
    s.launch()
    s.click("Home")
    s.click("Settings")
    installed = re.search(
        r"versionName=(\S+)", s.adb("shell", "dumpsys", "package", s.PACKAGE).decode()
    ).group(1)
    s.contains("Playback preview · " + installed)
    # Rewind on resume defaults to Off; an explicitly stored choice survives a restart.
    s.click("Rewind on resume · Off")
    s.contains("Replay a little")
    assert selected() == ["Off"], selected()
    f = focused()
    assert f is not None and f.get("content-desc") == "Off"
    panel = bounds(next(s.screen().iter("node")))
    assert panel[0] > 960 and panel[2] < 1920, panel
    s.shot("panel-rewind-" + str(density))
    key(20)
    s.back()
    s.contains("Rewind on resume · Off")
    assert focused().get("text") == "Rewind on resume · Off"
    s.click("Rewind on resume · Off")
    key(20)
    key(23)
    s.contains("Rewind on resume · 1 second")
    s.adb("shell", "am", "force-stop", s.PACKAGE)
    s.launch()
    s.click("Settings")
    s.click("Rewind on resume · 1 second")
    assert selected() == ["1 second"]
    key(19)
    key(23)
    s.contains("Rewind on resume · Off")
    s.post("_tracks")
    s.click("Series")
    s.open_library("Series")
    s.click("Orbit Nine")
    s.click("Season 1")
    s.click("Orbit Nine, S1 · E9 · The signal")
    s.click("Play")
    s.answer_resume("Resume from 0:04")
    time.sleep(2)
    key(127)
    box = open_chip("Playback speed, ")
    popover_right_side(box)
    assert any("Normal · 1×" in x for x in selected()), selected()
    tap_row("1.5×")
    assert label_of(focused()).startswith("Playback speed, "), (
        label_of(focused()),
        focused().attrib,
    )
    open_chip("Playback speed, ")
    assert any("1.5×" in x for x in selected()), selected()
    s.shot("panel-speed-" + str(density))
    tap_row("Normal · 1×")
    box = open_chip("Audio, ")
    popover_right_side(box)
    assert any("Automatic" in x for x in selected()), selected()
    s.contains("Commentary")
    tap_row("Commentary")
    open_chip("Audio, ")
    assert any("Commentary" in x for x in selected()), selected()
    s.shot("panel-audio-" + str(density))
    s.back()
    assert label_of(focused()).startswith("Audio, "), (label_of(focused()), focused().attrib)
    box = open_chip("Subtitles, ")
    popover_right_side(box)
    s.contains("Signs and songs")
    tap_row("Signs and songs")
    open_chip("Subtitles, ")
    assert any("Signs and songs" in x for x in selected()), selected()
    s.shot("panel-subtitles-" + str(density))
    tap_row("Off")
    open_chip("Subtitles, ")
    assert any(x.startswith("Off") for x in selected()), selected()
    s.back()
    assert label_of(focused()).startswith("Subtitles, "), (label_of(focused()), focused().attrib)
    s.back()
    s.back()
    s.contains("Watch with Ada")
s.post("_unnamed_tracks")
s.click("Play")
s.answer_resume("Resume from 0:04")
time.sleep(2)
key(127)
open_chip("Audio, ")
choices = [n.get("content-desc") for n in nodes() if " · Track " in (n.get("content-desc") or "")]
assert len(choices) == 2 and choices[0] != choices[1], choices
tap_row(" · Track 2")
open_chip("Audio, ")
assert any(" · Track 2" in x for x in selected()), selected()
s.back()
s.back()
s.back()
assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
s.post("_online")
print(
    "PASS: 240/320dpi side panels, rewind default Off and persisted choice, D-pad selection/cancel, right-anchored playback popovers, focus return, speed/audio/subtitle switching and subtitle Off"
)

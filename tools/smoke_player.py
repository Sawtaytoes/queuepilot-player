"""Shared Compose/View accessibility helpers for player emulator smoke checks."""

import re
import time

import smoke as s


def key(value):
    s.adb("shell", "input", "keyevent", str(value))
    time.sleep(0.3)


def nodes():
    return list(s.screen().iter("node"))


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def label_of(node):
    if node is None:
        return ""
    for item in node.iter("node"):
        value = item.get("content-desc") or item.get("text") or ""
        if value.strip():
            return value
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


def tap_desc_prefix(prefix):
    if not any((n.get("content-desc") or "").startswith(prefix) for n in nodes()):
        key(23)
        time.sleep(0.3)
    node = next(n for n in nodes() if (n.get("content-desc") or "").startswith(prefix))
    box = bounds(node)
    s.adb("shell", "input", "tap", str((box[0] + box[2]) // 2), str((box[1] + box[3]) // 2))
    time.sleep(0.4)


def open_chip(kind):
    prefix = {
        "Audio": "Audio, ",
        "Subtitles": "Subtitles, ",
        "Video": "Video, ",
        "Playback speed": "Playback speed, ",
    }[kind]
    tap_desc_prefix(prefix)


def choose(fragment):
    node = next(n for n in nodes() if fragment in (n.get("content-desc", "") or n.get("text", "")))
    box = bounds(node)
    s.adb("shell", "input", "tap", str((box[0] + box[2]) // 2), str((box[1] + box[3]) // 2))
    time.sleep(0.4)

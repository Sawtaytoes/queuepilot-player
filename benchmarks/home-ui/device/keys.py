"""Writes the key scenes for Android's `hid` shell command: a virtual USB keyboard.

A held key is one press and one release, so Android's own input dispatcher makes the repeats, as
it does for a remote. Each scene becomes one line of JSON objects, sent to a running `hid -`.
"""

import json
import sys
from pathlib import Path

DEVICE = 1
USAGE = {"Right": 0x4F, "Left": 0x50, "Down": 0x51, "Up": 0x52}
# A plain boot keyboard: one byte of modifiers, one reserved byte, six key codes.
DESCRIPTOR = [
    0x05,
    0x01,
    0x09,
    0x06,
    0xA1,
    0x01,
    0x05,
    0x07,
    0x19,
    0xE0,
    0x29,
    0xE7,
    0x15,
    0x00,
    0x25,
    0x01,
    0x75,
    0x01,
    0x95,
    0x08,
    0x81,
    0x02,
    0x95,
    0x01,
    0x75,
    0x08,
    0x81,
    0x01,
    0x95,
    0x06,
    0x75,
    0x08,
    0x15,
    0x00,
    0x25,
    0x65,
    0x05,
    0x07,
    0x19,
    0x00,
    0x29,
    0x65,
    0x81,
    0x00,
    0xC0,
]
TAP = 50


def register():
    return [
        {
            "id": DEVICE,
            "command": "register",
            "name": "Bench Keyboard",
            "bus": "usb",
            "vid": 0x1209,
            "pid": 0x0001,
            "descriptor": DESCRIPTOR,
        }
    ]


def wait(milliseconds):
    return [{"id": DEVICE, "command": "delay", "duration": milliseconds}]


def report(usage):
    return [{"id": DEVICE, "command": "report", "report": [0, 0, usage, 0, 0, 0, 0, 0]}]


def hold(key, milliseconds, after=0):
    return report(USAGE[key]) + wait(milliseconds) + report(0) + wait(after)


def taps(key, count, every):
    return hold(key, TAP, every - TAP) * count


SCENES = {
    "register": register(),
    # For the recordings: these stop before the lists end, so every place should hold a card.
    # A row's end is empty in the same color as a missing card, and Left past the first card
    # goes to the rail, where Down scrolls nothing.
    "record": (
        hold("Right", 1400, 500)
        + hold("Left", 1200, 500)
        + hold("Down", 850, 500)
        + hold("Up", 1000, 300)
    ),
    # From the first row to the last and back, past both ends.
    "vertical": hold("Down", 1500, 700) + hold("Up", 1500, 400),
    "singles": taps("Right", 24, 250),
    "next": taps("Down", 1, 500),
    # The installed app: its Home, and then a library grid. Neither presses OK.
    "app-home": (
        taps("Right", 6, 250)
        + taps("Down", 1, 300)
        + taps("Right", 6, 250)
        + taps("Down", 1, 300)
        + taps("Right", 6, 250)
        + hold("Left", 900, 300)
        + taps("Up", 2, 300)
    ),
    "app-grid": taps("Down", 12, 250) + hold("Down", 2000, 500) + hold("Up", 1500, 400),
    # From the first card to the last.
    "held": hold("Right", 2500, 400),
    "mixed": (
        taps("Right", 3, 180)
        + taps("Down", 1, 250)
        + taps("Right", 4, 130)
        + hold("Right", 800, 150)
        + taps("Left", 3, 150)
        + taps("Down", 2, 180)
        + taps("Right", 5, 120)
        + taps("Up", 1, 200)
        + hold("Down", 650, 200)
        + taps("Right", 3, 160)
        + taps("Up", 2, 150)
        + hold("Right", 700, 300)
        + taps("Left", 2, 200)
        + taps("Down", 1, 300)
    ),
}

if __name__ == "__main__":
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    for name, events in SCENES.items():
        (out / f"{name}.json").write_text("".join(json.dumps(event) + "\n" for event in events))
        length = sum(event.get("duration", 0) for event in events)
        (out / f"{name}.seconds").write_text(f"{length / 1000 + 0.3:.1f}\n")

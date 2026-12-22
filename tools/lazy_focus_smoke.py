#!/usr/bin/env python3
"""Focus on a page that draws only the cards near the screen, far down and at speed; emulator only.

Run after library_smoke.py, with the fixture QueuePilot connected as Ada. Arrow keys arrive here
faster than the page draws its rows. Focus must keep its column, and coming back from the rail
must find something that is on the screen, not a control in the header far above it.
"""

import re
import time
import urllib.request
import xml.etree.ElementTree as ET

import smoke as s

FIXTURE = "http://127.0.0.1:9010"
UP, DOWN, LEFT, RIGHT = 19, 20, 21, 22
COLUMN = 2

assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.adb("shell", "wm", "size", "reset")
s.adb("shell", "wm", "density", "reset")
width, height = map(int, re.findall(r"(\d+)x(\d+)", s.adb("shell", "wm", "size").decode())[-1])


def archive():
    request = urllib.request.Request(
        FIXTURE + "/library/sections/3/all?sort=titleSort",
        headers={"X-Plex-Token": "fixture-ada", "X-Fixture-Check": "1"},
    )
    found = ET.fromstring(urllib.request.urlopen(request, timeout=5).read())
    return [v.get("title") for v in found.iter("Video")]


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def focused():
    return next((n for n in s.screen().iter("node") if n.get("focused") == "true"), None)


def name(node):
    return "" if node is None else node.get("content-desc") or node.get("text", "")


def press(*keys):
    """All the keys in one command: they arrive as fast as a held key's, or faster."""
    s.adb("shell", "input", "keyevent", *map(str, keys))


def settled():
    """The focused node once it is the same in two reads; a far card takes focus a little later."""
    last = None
    for _ in range(30):
        time.sleep(0.2)
        now = focused()
        here = (name(now), now.get("bounds") if now is not None else "")
        if now is not None and here == last:
            return now
        last = here
    raise AssertionError(("Focus never settled", last))


def wait_focus(title):
    for _ in range(20):
        if name(focused()) == title:
            return
        time.sleep(0.4)
    raise AssertionError(("Focus never came to", title, name(focused())))


def is_on_screen(node):
    x1, y1, x2, y2 = bounds(node)
    return 0 <= x1 < x2 <= width and 0 <= y1 < y2 <= height


titles = archive()
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.launch()
s.click("Home")
s.home()
s.click("Movies")
s.open_library("Archive")
s.contains(f"{len(titles)} titles · Sorted by Title")
s.click("Jump to #")
wait_focus(titles[0])
first = next(n for n in s.screen().iter("node") if n.get("content-desc") == titles[0])
columns = sum(
    n.get("content-desc") in titles and bounds(n)[1] == bounds(first)[1]
    for n in s.screen().iter("node")
)
assert columns > COLUMN + 1, columns

# 1. Many fast presses keep the column, down and up again.
press(*[RIGHT] * COLUMN)
wait_focus(titles[COLUMN])
left = bounds(settled())[0]
rows = []
for key, times in ((DOWN, 9), (DOWN, 25), (UP, 12), (DOWN, 25), (UP, 40), (DOWN, 25)):
    # Down stops where the next titles are still on their way, so Up is counted from the row that
    # focus reached: above the first row, it goes to the header.
    press(*[key] * (times if key == DOWN else min(times, rows[-1] - 1)))
    node = settled()
    at = titles.index(name(node))
    rows.append(at // columns)
    assert at % columns == COLUMN, ("The column changed", rows, name(node), at % columns)
    assert bounds(node)[0] == left and is_on_screen(node), (rows, node.get("bounds"))
assert rows[0] == 9 and max(rows) >= 25 and rows[-1] >= 20, rows
print("Rows after each run of keys:", rows, "in column", COLUMN, flush=True)

# 2. From far down, no key from the rail or the letter bar goes to something off the screen.
rail = next(
    n for n in s.screen().iter("node") if n.get("content-desc", "").startswith("Navigation")
)
rail_right = bounds(rail)[2]
entries = [n.get("content-desc") for n in rail.iter("node") if n.get("clickable") == "true"]
assert entries[0] == "Home" and len(entries) >= 6, entries
press(*[LEFT] * COLUMN)
tried = {}
for entry in reversed(entries):
    press(LEFT)
    beside = name(settled())
    assert beside in entries, ("Left reaches the rail", beside)
    steps = entries.index(beside) - entries.index(entry)
    if steps:
        press(*[UP if steps > 0 else DOWN] * abs(steps))
        wait_focus(entry)
    press(RIGHT)
    node = settled()
    tried[entry] = name(node)
    assert bounds(node)[0] >= rail_right and is_on_screen(node), (tried, node.get("bounds"))
    assert name(node) in titles, ("Right from the rail finds a card", tried)
s.shot("lazy-focus-from-rail")
print("Right from the rail:", tried, flush=True)

# Up and Down stay in the rail, over the tall gap above the profile too.
press(LEFT)
settled()
press(*[UP] * len(entries))
wait_focus("Home")
press(*[DOWN] * (len(entries) + 1))
wait_focus(entries[-1])
assert entries[-1].startswith("Switch profile"), entries
press(UP)
wait_focus("Settings")

s.click("Jump to #")
wait_focus(titles[0])
press(*[DOWN] * 25)
settled()
press(*[RIGHT] * columns)
letter = name(settled())
assert letter.startswith("Jump to "), letter
press(RIGHT)
node = settled()
assert name(node) == letter and is_on_screen(node), (letter, name(node), node.get("bounds"))
# They stay in the letter bar as well.
for key in (UP, DOWN):
    press(*[key] * 30)
    letter = name(settled())
    assert letter.startswith("Jump to "), letter
    press(key)
    assert name(settled()) == letter, letter

print(
    "PASS: many fast arrow keys keep their column over a long library, and far down the page no "
    "key from the rail or the letter bar goes to something off the screen, or up or down out of it"
)

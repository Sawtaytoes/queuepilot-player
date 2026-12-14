#!/usr/bin/env python3
"""The queue page: Up next and the whole queue (list and artwork grid), Start here, watched
marks, and the watch history.

Emulator only. Run after details_smoke.py, signed in as Ada with the fixture QueuePilot server
connected (native_smoke.py connects it). Every queue, item and sitting is invented.
"""

import json
import re
import time
import urllib.request

import queue_history_extra
import smoke as s

FIXTURE = "http://127.0.0.1:9010"
assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.adb("shell", "wm", "size", "reset")
s.adb("shell", "wm", "density", "reset")
width, height = map(int, re.findall(r"(\d+)x(\d+)", s.adb("shell", "wm", "size").decode())[-1])


def get(path):
    return json.load(urllib.request.urlopen(FIXTURE + path, timeout=5))


def nodes():
    return list(s.screen().iter("node"))


def texts():
    return [n.get("text", "") for n in nodes()]


def descs():
    return [n.get("content-desc", "") for n in nodes()]


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def key(code, times=1):
    for _ in range(times):
        s.adb("shell", "input", "keyevent", str(code))
        time.sleep(0.25)


def wait(check, what, tries=30):
    for _ in range(tries):
        found = check()
        # A found node counts even with no children: an ElementTree element without children is
        # falsy, so a focused button (a TextView, with no child nodes) would never be returned.
        if found is not None and (hasattr(found, "attrib") or found):
            return found
        time.sleep(0.5)
    raise AssertionError(
        "Timed out waiting for " + what + "\n" + "\n".join(t for t in texts() if t)
    )


def wait_text(value):
    return wait(lambda: value in texts(), value)


def wait_gone(value):
    return wait(lambda: value not in texts(), "no " + value)


def wait_desc(value):
    return wait(lambda: value in descs(), value)


def focused():
    return next((n for n in nodes() if n.get("focused") == "true"), None)


def order(*labels):
    """The labels appear in this order in the drawn screen, whatever is scrolled into view."""
    found = texts()
    at = [found.index(label) for label in labels]
    assert at == sorted(at), ("Out of order", labels, at)


def set_size(percent):
    s.click("Settings")
    wait(lambda: any(t.startswith("Display size · ") for t in texts()), "Display size")
    current = next(t for t in texts() if t.startswith("Display size · "))
    if current != f"Display size · {percent}%":
        s.click(current)
        s.contains("Make everything smaller")
        s.choose_display_size(percent)
        wait_text(f"Display size · {percent}%")


def scroll_to(prefix):
    """Moves D-pad focus down until the card whose spoken name starts with prefix has it; the
    page scrolls the focused card into view, as it does for a viewer with a remote."""
    for _ in range(10):
        node = focused()
        if node is not None and node.get("content-desc", "").startswith(prefix):
            _x1, y1, _x2, y2 = bounds(node)
            if 0 <= y1 < y2 <= height:
                return node
        key(20)
        time.sleep(0.3)
    s.shot("scroll-failure")
    for n in nodes():
        if re.match(r"\d+\. ", n.get("content-desc", "")):
            print("card", n.get("content-desc"), n.get("bounds"), n.get("focused"), flush=True)
    raise AssertionError("Could not focus " + prefix)


def focus_card(prefix):
    """From the action row, moves D-pad focus down into the grid, then along its first row to the
    card whose spoken name starts with prefix. Left is pressed only toward a card to the left."""
    key(20)
    time.sleep(0.3)
    for _ in range(6):
        node = focused()
        if node is not None and node.get("content-desc", "").startswith(prefix):
            return node
        target = next(n for n in nodes() if n.get("content-desc", "").startswith(prefix))
        key(22 if node is None or bounds(target)[0] > bounds(node)[0] else 21)
        time.sleep(0.3)
    raise AssertionError("Could not focus " + prefix)


def first_row(prefix):
    """The cards on the same line as the first card whose spoken name starts with prefix."""
    cards = [n for n in nodes() if re.match(r"\d+\. ", n.get("content-desc", ""))]
    first = next(n for n in cards if n.get("content-desc").startswith(prefix))
    return [n for n in cards if bounds(n)[1] == bounds(first)[1] and bounds(n)[3] > bounds(n)[1]]


s.post("_online")
s.post("_native_reset")
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.launch()
s.click("Home")
s.home()
if s.has_desc("Switch profile, Morgan"):
    s.click("Switch profile, Morgan")
    s.click("Ada")
    s.home()
set_size(100)
s.click("Watching")
wait_text("Your watching queues")
if "Clear" in texts():
    s.click("Clear")
wait_text("Plays as Grace")
assert not any("Switch" in t for t in texts()), "No profile switch in front of a queue"

# Every queue card carries an Up next action that names the queue and its audience.
for name in (
    "Up next. Movies & Shows. Ada",
    "Up next. Movies & Shows · 2. Ada, Grace",
    "Up next. Movies. Ada",
):
    wait_desc(name)

# The page opens on Up next: tonight's lineup in play order, numbered in that order, as a list
# because the queue is mostly episodes. A show appears only as the episodes the lineup takes
# from it: no watched items, no later episodes, and no entry headings.
s.click("Up next. Movies & Shows. Ada")
wait_text("Up next")
wait_text("Show whole queue · 10 items")
assert "QUEUE · ADA" in texts(), texts()
wait(
    lambda: any(t.startswith("10 items · 3 watched · about ") for t in texts()), "the summary line"
)
for chip in ("Watched · 3", "Tonight · 4", "Later · 3"):
    wait_text(chip)
wait(
    lambda: any(
        t.startswith("4 items · about ") and t.endswith(" · In play order") for t in texts()
    ),
    "the Up next note",
)
order(
    "Up next",
    "The signal",
    "A day between stars",
    "Beyond the orbit",
    "The return",
    "Tonight's lineup ends here",
)
for hidden in (
    "Drift",
    "The long night",
    "Fog warning",
    "Lights out",
    "The river crossing",
    "Orbit Nine · Season 1",
    "Show 3 watched items",
    "TONIGHT'S LINEUP · STARTS AT YOUR NEXT ITEM",
):
    assert hidden not in texts(), ("Up next shows only the lineup", hidden)
start = focused()
assert start is not None and start.get("content-desc", "").startswith(
    "1. Orbit Nine, S1 · E9 · The signal. Next"
), start.get("content-desc") if start is not None else None
s.shot("queue-up-next-list")
# Every item in Up next opens the same actions as in the whole queue.
s.click("4. Harbor Lights, S2 · E3 · The return. Not watched")
wait_text("Start here, then continue")
wait_text("Play only this item")
s.click("Close")
wait_gone("Play only this item")

# One action shows the whole queue. The switch keeps its focus and its place: a second and a
# third tap at the same point, near its right edge, switch back and forth.
s.click("Show whole queue · 10 items")
wait_text("Show up next only")
time.sleep(0.6)
switch = wait(focused, "focus")
assert switch.get("text") == "Show up next only", switch.get("text")
place = bounds(switch)
x, y = str(place[2] - 6), str((place[1] + place[3]) // 2)
for label in ("Show whole queue · 10 items", "Show up next only"):
    s.adb("shell", "input", "tap", x, y)
    wait_text(label)
    time.sleep(0.6)
    switch = wait(focused, "focus")
    assert switch.get("text") == label, (label, switch.get("text"))
    assert bounds(switch) == place, ("The switch moved under the pointer", place, bounds(switch))
# With the remote, OK on the switch keeps its focus, and a Left pressed right after it is kept:
# the redraw does not pull the focus back from Continue.
s.adb("shell", "input", "keyevent", "23", "21")
wait_text("Show whole queue · 10 items")
time.sleep(0.8)
moved = wait(focused, "focus")
assert moved.get("text", "").startswith("Continue · "), moved.get("text")
key(22)
switch = wait(focused, "focus")
assert switch.get("text") == "Show whole queue · 10 items", switch.get("text")
key(23)
wait_text("Show up next only")
time.sleep(0.6)
switch = wait(focused, "focus")
assert switch.get("text") == "Show up next only", switch.get("text")

# 1A, the whole queue as a list. Watched items fold into one row, tonight's lineup is marked, and
# its end is drawn after endPosition.
wait_text("Show 3 watched items")
wait_text("Orbit Nine · Season 1")
assert "Drift" not in texts(), "Watched items start folded"
wait_text("Next · 10 min left")
wait_text("Special")
wait_text("Section 41:10 to 58:30")
wait_text("Not watched")
wait_text("Entry 1 of 3")
wait_text("Entry 2 of 3")
order(
    "TONIGHT'S LINEUP · STARTS AT YOUR NEXT ITEM",
    "The signal",
    "A day between stars",
    "Beyond the orbit",
    "The return",
    "Tonight's lineup ends here",
    "Fog warning",
    "The river crossing",
)
assert not any("Plex" in t for t in texts()), "Source-neutral copy"
s.shot("fullqueue-list")
s.click("Show 3 watched items")
wait_text("Drift")
wait_text("Hide 3 watched items")
assert texts().count("Watched") == 3, texts()
order("The long night", "Drift", "Old friends", "The signal")
s.shot("fullqueue-list-watched")

# An item from a Plex-history entry starts here but cannot be marked: its watched state is the
# media server's, and the panel says so instead of offering it.
s.click("8. Harbor Lights, S2 · E4 · Fog warning. Not watched")
wait_text("Start here, then continue")
wait_text("Play only this item")
assert "Mark watched" not in texts(), texts()
wait(
    lambda: any("kept by its media server" in t for t in texts()), "the reason it cannot be marked"
)
s.shot("fullqueue-panel-provider")
s.click("Close")
wait_gone("Play only this item")

# A queue-owned item is marked watched and unwatched through the server.
s.click("6. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched")
wait_text("Mark watched")
s.shot("fullqueue-panel")
s.click("Mark watched")
wait_desc("6. Orbit Nine, S1 · E10 · Beyond the orbit. Watched")
assert get("/_queue_marks") == [{"setId": "ada-watch", "ratingKey": "2010", "isWatched": True}], (
    get("/_queue_marks")
)
s.click("6. Orbit Nine, S1 · E10 · Beyond the orbit. Watched")
s.click("Mark unwatched")
wait_desc("6. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched")
assert get("/_queue_marks")[-1]["isWatched"] is False

# Play only this item: the session starts at the chosen item, and Back returns to the queue.
s.click("7. Harbor Lights, S2 · E3 · The return. Not watched")
s.click("Play only this item")
wait(lambda: get("/_native_starts"), "a chosen start")
assert get("/_native_starts")[-1] == {
    "setId": "ada-watch",
    "start": {"entryKey": "harbor-lights-s2", "ratingKey": "103", "mode": "only"},
}, get("/_native_starts")
time.sleep(3)
key(127)
wait_text("S2 · E3 · The return")
wait_text("Harbor Lights")
s.back()
s.back()
wait(
    lambda: "Hide 3 watched items" in texts() or "Show 3 watched items" in texts(),
    "the full queue again",
)
returned = wait(focused, "focus")
assert returned.get("content-desc", "").startswith("7. Harbor Lights, S2 · E3 · The return"), (
    returned.get("content-desc")
)

# Start here, then continue; the player's Up next action leaves playback for the queue page,
# which opens on Up next again.
s.click("4. Orbit Nine, S1 · E9 · The signal. Next · 10 min left")
s.click("Start here, then continue")
wait(lambda: len(get("/_native_starts")) == 2, "the second chosen start")
assert get("/_native_starts")[-1]["start"] == {
    "entryKey": "orbit-nine-s1",
    "ratingKey": "102",
    "mode": "continue",
}
time.sleep(3)
key(127)
wait_text("S1 · E9 · The signal")
s.shot("player-full-queue-action")
s.click("Chapters and Up next")
s.click("Open full queue")
wait_text("Show whole queue · 10 items")
wait_text("Tonight's lineup ends here")
assert "Orbit Nine · Season 1" not in texts(), "The player opens the queue page on Up next"
wait(
    lambda: any(e["state"] == "stopped" for e in get("/_native_events")),
    "a stopped event from leaving playback",
)
# A mark from Up next: the item leaves Up next, focus lands on a remaining item, and the mark is
# undone from the whole queue.
s.click("3. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched")
s.click("Mark watched")
wait(
    lambda: not any(d.startswith("3. Orbit Nine, S1 · E10") for d in descs()),
    "Beyond the orbit leaving Up next",
)
assert get("/_queue_marks") == [{"setId": "ada-watch", "ratingKey": "2010", "isWatched": True}], (
    get("/_queue_marks")
)
order("Up next", "The signal", "A day between stars", "The return", "Tonight's lineup ends here")
wait(
    lambda: any(
        t.startswith("3 items · about ") and t.endswith(" · In play order") for t in texts()
    ),
    "the three-item Up next note",
)
wait(
    lambda: any(t.startswith("3 items · about ") and "picks what plays next" in t for t in texts()),
    "the three-item lineup note",
)
left = wait(focused, "focus")
assert left.get("content-desc", "").startswith("1. Orbit Nine, S1 · E9 · The signal"), left.get(
    "content-desc"
)
s.click("Show whole queue · 10 items")
wait_text("Show 4 watched items")
s.click("Show 4 watched items")
s.click("6. Orbit Nine, S1 · E10 · Beyond the orbit. Watched")
s.click("Mark unwatched")
wait_desc("6. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched")
assert get("/_queue_marks")[-1]["isWatched"] is False
s.back()
wait_text("Your watching queues")
queue_history_extra.run(
    {
        "width": width,
        "get": get,
        "nodes": nodes,
        "texts": texts,
        "bounds": bounds,
        "key": key,
        "wait": wait,
        "wait_text": wait_text,
        "wait_desc": wait_desc,
        "focused": focused,
        "order": order,
        "set_size": set_size,
        "scroll_to": scroll_to,
        "focus_card": focus_card,
        "first_row": first_row,
    }
)

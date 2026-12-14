#!/usr/bin/env python3
"""The guide Home and the player name shows, queues and sources; emulator only.

Run after markers_smoke.py, which leaves the second queue part-way through its second item.
"""

import json
import re
import time
import urllib.request

import smoke as s


def nodes():
    return list(s.screen().iter("node"))


def texts():
    return [n.get("text", "") for n in nodes()]


def top(label, is_last=False):
    matches = [n for n in nodes() if n.get("text") == label]
    node = matches[-1] if matches and is_last else next(iter(matches), None)
    assert node is not None, ("Missing text", label, texts())
    return int(re.findall(r"\d+", node.get("bounds"))[1])


def wait_text(label):
    for _ in range(30):
        if label in texts():
            return
        time.sleep(0.5)
    raise AssertionError("Missing text: " + label + "\n" + "\n".join(texts()))


assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
s.post("_online")
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.launch()
s.click("Home")
if s.has_desc("Switch profile, Morgan"):
    s.click("Switch profile, Morgan")
    s.click("Ada")
    s.home()


# Home is the guide: one row per queue, in the server's order, each named with its audience and
# whom it plays as, as information only. A people filter never hides queues silently: the
# Watching control names the people, and Watching's Clear is one press.
def heads():
    """The queues in the guide's left column, by their spoken names, top to bottom."""
    return [
        n.get("content-desc")
        for n in nodes()
        if (n.get("content-desc") or "").endswith(". Up next")
    ]


everything = json.load(urllib.request.urlopen("http://127.0.0.1:9010/api/native/queues?people="))[
    "queues"
]
people = s.app_file("shared_prefs/state.xml")
selected = (
    sorted(
        re.findall(
            r"<string>([a-z]+)</string>", people.split('name="queue-people"')[1].split("</set>")[0]
        )
    )
    if people and 'name="queue-people"' in people
    else []
)
time.sleep(2)
watching = next(
    (
        n.get("content-desc")
        for n in nodes()
        if (n.get("content-desc") or "").startswith("Watching, ")
    ),
    "",
)
if selected or watching != "Watching, Everyone. Change people":
    shown = (
        json.load(
            urllib.request.urlopen(
                "http://127.0.0.1:9010/api/native/queues?people=" + ",".join(selected)
            )
        )["queues"]
        if selected
        else None
    )
    assert watching.startswith("Watching, ") and watching != "Watching, Everyone. Change people", (
        watching
    )
    if shown is not None:
        for _ in range(20):
            if len(heads()) == len(shown):
                break
            time.sleep(0.5)
        assert len(heads()) == len(shown), (heads(), shown)
    s.shot("home-queues-filtered")
    s.click("Watching")
    wait_text("Your watching queues")
    if "Clear" in texts():
        s.click("Clear")
    s.click("Home")
    s.home()
for _ in range(20):
    if len(heads()) == len(everything):
        break
    time.sleep(0.5)
listed = heads()
assert [h.split(". ")[0] for h in listed] == [q["title"] for q in everything], (listed, everything)
assert (
    any(". Plays as Ada. " in h for h in listed)
    and any(". Plays as Grace. " in h for h in listed)
    and any(". Plays as Morgan. " in h for h in listed)
), listed
assert not any("Switch" in t for t in texts()), "No profile switch in front of a queue"
assert not any(t.startswith("Showing ") for t in texts()), "No filter notice on the guide"
# A locked queue says so on its row, in plain words.
wait_text("This queue is locked. Enter the TV PIN to open it.")
assert "Ready when you are" not in texts() and "Watch together" not in texts()
s.shot("home-queues-all")


# Under the guide, the media server's own on-deck items, named by the server, never the provider.
def key(code):
    s.adb("shell", "input", "keyevent", str(code))
    time.sleep(0.5)


for _ in range(len(everything) + 1):
    key(20)
wait_text("DEMO CINEMA · CONTINUE WATCHING")
wait_text("S1 · E9 · The signal")
assert "CONTINUE WATCHING" not in texts() and not any("PLEX" in x for x in texts()), (
    "The continue row names its server, not the provider"
)
s.shot("home-continuation")
for _ in range(len(everything) + 1):
    key(19)

# The first block of a row starts its queue as Resume did, and the queue continues on the item
# it was on; the player names the show.
s.tap_desc(". starts now. Movies & Shows · 2")
time.sleep(4)
s.adb("shell", "input", "keyevent", "127")
wait_text("Harbor Lights")
wait_text("S2 · E3 · The return")
s.shot("player-overlay")
events = json.load(urllib.request.urlopen("http://127.0.0.1:9010/_native_events"))
assert any(e["index"] == 1 and e["state"] == "paused" for e in events), events[-3:]
s.back()
s.back()
s.home()
assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
print(
    "PASS: the guide lists every queue in the server's order with its audience, whom it plays as, and its lock, names the people a filter keeps, names the server on its on-deck row, starts a queue from its first block where it left off, and the player names the show",
    flush=True,
)

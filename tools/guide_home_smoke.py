#!/usr/bin/env python3
"""The guide Home, walked with the remote; emulator only.

Run after who_watching_smoke.py, signed in with the fixture QueuePilot connected and Everyone
watching. The fixture's guide rows are invented (fixture_guide.py): six episodes of two shows that
stop after 6 episodes, one movie that stops after itself, a slow row of movies that QueuePilot
adds to, a Rules queue of three short films, and a queue locked on the TV.

It checks that:
1. Rows are asked for three at a time, each with the device and the profile proof, and each row
   shows a quiet loading note until it answers; the slow row fills in after the others.
2. Every queue has a row in the server's order, each block names itself by the naming rule, and
   each row ends with its marker; the locked row says why it has no lineup. A marker is drawn
   only whole: no edge of the timeline cuts it, and neither of its lines ends in an ellipsis.
3. Up from the first row reaches the Watching control, which names the people; Left leaves for
   the rail; Down returns to the rows.
4. Right scrolls every row and the ruler sideways together; Up and Down move by time; Back
   returns to the first block and Now. A row that ended left of the view keeps its marker whole
   at the timeline's left edge.
5. OK on a later block of a Picks queue starts the queue from that item, and Back from the
   player returns to that block. OK on a later block of a Rules queue opens its full queue there.
   Back from a Continue watching card's details returns to it, and Left from the first card
   reaches the rail.
6. An empty queue and a failed Plex read each show a plain message in their row. A row that
   empties under focus hands focus to its message.
7. With people picked, Home shows only their queues, and the Watching control names them.
8. With QueuePilot down, the saved queues show with a note, and the Watching control still opens
   Who's watching.
9. Bedtimes (fixture_guide's switches; invented times 50 and 110 minutes ahead): people who share
   a bedtime share one amber flag on the ruler; each row has notches only for its own people who
   are being watched for; the top area says whether the focused title ends before or runs past
   its row's bedtime; and a person who is not being watched for shows no flag. Throughout,
   every ruler label (the times, Now, and the flags) is whole, inside the timeline's edges, and
   clear of every other label, also after a sideways scroll (ruler_whole).
10. A last block wider than the view (POST /_guide_long): Right on it scrolls its stop marker
   whole into view.
11. QueuePilot down with no saved copy (the app's cache cleared): Home says so in plain words,
   keeps the Watching control and Continue watching, and fills in when QueuePilot is back.

With --font-scale-1.3 it walks only the words instead, with the system text 1.3 times larger:
Home, a sideways scroll, the long last block, and two bedtimes. Every stop marker and ruler
label stays whole (markers_whole, ruler_whole). A block's lines are merged into its
spoken name, so the screenshots show that block titles fit.
"""

import json
import re
import sys
import time
import urllib.request

import smoke as s

assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")
WHO = "Who's watching?"
EVERYONE = "Watching, Everyone. Change people"

FONT = 1.3 if "--font-scale-1.3" in sys.argv else 1.0
# The stop marker is 240 dp at the normal text size and grows with larger text (GuideLayout.stopWidth).
STOP = 240 * max(1.0, FONT)


def get(path):
    return json.load(urllib.request.urlopen("http://127.0.0.1:9010" + path, timeout=10))


def nodes():
    return list(s.screen().iter("node"))


def texts():
    return [n.get("text", "") for n in nodes()]


def label(node):
    for n in node.iter("node"):
        value = n.get("content-desc") or n.get("text") or ""
        if value.strip():
            return value
    return ""


def focused():
    node = next((n for n in nodes() if n.get("focused") == "true"), None)
    return label(node) if node is not None else ""


def heads():
    return [
        n.get("content-desc")
        for n in nodes()
        if (n.get("content-desc") or "").endswith(". Up next")
    ]


def watching():
    return next(
        (
            n.get("content-desc")
            for n in nodes()
            if (n.get("content-desc") or "").startswith("Watching, ")
        ),
        "",
    )


def wait(check, what, tries=40):
    for _ in range(tries):
        found = check()
        if found:
            return found
        time.sleep(0.5)
    raise AssertionError(
        "Timed out waiting for "
        + what
        + "\nFocus: "
        + focused()
        + "\n"
        + "\n".join(t for t in texts() if t)
    )


def wait_text(value, tries=40):
    return wait(lambda: value in texts(), value, tries)


def key(code, times=1):
    for _ in range(times):
        s.adb("shell", "input", "keyevent", str(code))
        time.sleep(0.6)


def focus_is(what, check):
    return wait(lambda: check(focused()), what)


def everyone():
    if watching() != EVERYONE:
        s.click("Watching")
        s.choose_people()
        s.click("Home")
        s.home(30)
    wait(lambda: watching() == EVERYONE, "Everyone watching")


# The stop markers, by how their titles begin (GuideText.marker).
MARKERS = (
    "Stops after ",
    "Queue ends after ",
    "Plays up to ",
    "Keeps playing until you stop",
    "Keeps adding as it plays",
)


def box(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def markers_whole(scene):
    """Every stop marker on screen is whole: inside the timeline, as wide as its STOP dp, and with
    neither line cut short. A queue's name is 240 dp wide, which gives the app's own scale; the
    timeline starts 10 dp right of it and ends 16 dp before the screen's right edge. A node's
    bounds stop at the edge that cuts it, and a line cut short by an ellipsis fills its room."""
    tree = nodes()
    head = next(
        n
        for n in tree
        if (n.get("content-desc") or "").endswith(". Up next") and box(n)[2] > box(n)[0]
    )
    hx1, _, hx2, _ = box(head)
    dp = (hx2 - hx1) / 240
    left = hx2 + 10 * dp
    right = box(tree[0])[2] - 16 * dp
    found = []
    for node in tree:
        name = node.get("content-desc") or ""
        if not name.startswith(MARKERS):
            continue
        x1, _, x2, _ = box(node)
        assert x1 >= left - 2 and x2 <= right + 2, (
            scene,
            "A marker crosses the timeline's edge",
            name,
            box(node),
            round(left),
            round(right),
        )
        assert abs(x2 - x1 - STOP * dp) <= 3, (
            scene,
            "A marker is cut",
            name,
            box(node),
            round(STOP * dp),
        )
        for line in node.iter("node"):
            if line is not node and line.get("text"):
                assert box(line)[2] < x2 - 2, (
                    scene,
                    "A marker line is cut short",
                    line.get("text"),
                    box(line),
                    box(node),
                )
        found.append((name, round((x1 - left) / dp)))
    return found


def flags():
    """The bedtime flags, left to right on the screen."""
    found = [
        (box(n)[0], n.get("text"))
        for n in nodes()
        if (n.get("text") or "").startswith("Bedtime ") and " · " in n.get("text")
    ]
    return [text for _, text in sorted(found)]


def notches():
    return {
        n.get("content-desc")
        for n in nodes()
        if (n.get("content-desc") or "").startswith("Bedtime, ")
    }


TIME = re.compile(r"^\d{1,2}:\d{2}( [AP]M)?$")
now_width = []


def ruler_whole(scene):
    """Every ruler label is whole and none overlaps another: the half-hour times, Now, and the
    bedtime flags. The ruler spans the timeline (as in markers_whole) at the Watching control's
    height, with the flag lane above it. A node's bounds stop at the edge that cuts it, so a cut
    label touches the edge, and a whole one keeps 4 dp of room. Now starts at the edge when it is
    shown, so it is checked by its width instead."""
    tree = nodes()
    head = next(
        n
        for n in tree
        if (n.get("content-desc") or "").endswith(". Up next") and box(n)[2] > box(n)[0]
    )
    hx1, _, hx2, _ = box(head)
    dp = (hx2 - hx1) / 240
    left = hx2 + 10 * dp
    right = box(tree[0])[2] - 16 * dp
    control = next(n for n in tree if (n.get("content-desc") or "").startswith("Watching, "))
    _, top, _, bottom = box(control)
    top -= 36 * dp
    labels = []
    for node in tree:
        text = node.get("text") or ""
        if not (
            TIME.match(text) or text == "Now" or (text.startswith("Bedtime ") and " · " in text)
        ):
            continue
        x1, y1, x2, y2 = box(node)
        if top <= (y1 + y2) / 2 <= bottom and x2 > left:
            labels.append((text, (x1, y1, x2, y2)))
    for text, (x1, y1, x2, y2) in labels:
        if text == "Now":
            now_width.append(x2 - x1)
            assert abs(now_width[-1] - now_width[0]) <= 2, (
                scene,
                "Now is cut",
                (x1, y1, x2, y2),
                now_width[0],
            )
        else:
            assert x1 >= left + 2 * dp, (
                scene,
                "A ruler label is cut at the left edge",
                text,
                (x1, y1, x2, y2),
                round(left),
            )
        assert x2 <= right - 2 * dp, (
            scene,
            "A ruler label is cut at the right edge",
            text,
            (x1, y1, x2, y2),
            round(right),
        )
    for i, (a, (ax1, ay1, ax2, ay2)) in enumerate(labels):
        for b, (bx1, by1, bx2, by2) in labels[i + 1 :]:
            assert not (ax1 < bx2 and bx1 < ax2 and ay1 < by2 and by1 < ay2), (
                scene,
                "Two ruler labels overlap",
                a,
                b,
            )
    return [text for text, _ in labels]


def fresh_home():
    """A new process, so Home starts with no rows read."""
    s.adb("shell", "am", "force-stop", s.PACKAGE)
    s.launch()
    s.home(30)


def long_last_block(scene):
    """10. The movie row with a last movie wider than the view: Right reaches it with its marker
    still off screen, and Right again scrolls the marker whole into view. Back returns to Now."""
    s.post("_guide_long")
    fresh_home()
    everyone()
    focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
    key(20)
    focus_is(
        "the movie", lambda f: f.startswith("Glass City.") and f.endswith(". starts now. Movies")
    )
    key(22)
    focus_is("the long movie", lambda f: f.startswith("The Long Crossing.") and "2nd in line" in f)
    time.sleep(1)
    assert "Stops after 2 movies" not in texts(), (scene, "The marker waits off screen until Right")
    key(22)
    wait_text("Stops after 2 movies")
    focus_is("the long movie still", lambda f: f.startswith("The Long Crossing."))
    time.sleep(1)
    s.shot("guide-long-last-block" + ("-font-1.3" if FONT > 1 else ""))
    found = markers_whole(scene)
    print("Markers with a long last block:", found, flush=True)
    assert any(name.startswith("Stops after 2 movies") for name, _ in found), (scene, found)
    ruler_whole(scene)
    s.back()
    focus_is("the movie row's first block after Back", lambda f: f.startswith("Glass City."))
    s.post("_online")


def font_scale_walk():
    """The words at system text 1.3 times larger: Home, a sideways scroll, the long last block,
    and two bedtimes. The font scale is set back afterward."""
    scale = s.adb("shell", "settings", "get", "system", "font_scale").decode().strip()
    try:
        s.adb("shell", "settings", "put", "system", "font_scale", str(FONT))
        s.post("_online")
        s.post("_native_reset")
        fresh_home()
        everyone()
        wait(
            lambda: "Stops after this movie" in texts() and "Reading this queue…" not in texts(),
            "every row",
        )
        focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
        time.sleep(1)
        s.shot("guide-home-font-1.3")
        print("At 1.3:", markers_whole("Home at 1.3"), ruler_whole("Home at 1.3"), flush=True)
        key(22, 5)
        focus_is(
            "the sixth episode", lambda f: f.startswith("Harbor Lights, S2 · E5 · Lights out.")
        )
        wait_text("Stops after 6 episodes")
        time.sleep(1)
        s.shot("guide-scrolled-font-1.3")
        print(
            "At 1.3 sideways:",
            markers_whole("sideways at 1.3"),
            ruler_whole("sideways at 1.3"),
            flush=True,
        )
        s.back()
        focus_is("the first block after Back", lambda f: f.endswith(". starts now. Movies & Shows"))
        long_last_block("a long last block at 1.3")
        s.post("_guide_bedtimes_split")
        fresh_home()
        everyone()
        wait(lambda: len(flags()) == 2, "two bedtime flags at 1.3")
        time.sleep(1)
        s.shot("guide-bedtime-font-1.3")
        print("Bedtimes at 1.3:", ruler_whole("two bedtimes at 1.3"), flush=True)
        key(22, 5)
        focus_is(
            "the sixth episode", lambda f: f.startswith("Harbor Lights, S2 · E5 · Lights out.")
        )
        time.sleep(1)
        ruler_whole("two bedtimes sideways at 1.3")
        s.back()
    finally:
        s.adb(
            "shell",
            "settings",
            "put",
            "system",
            "font_scale",
            scale if scale not in ("", "null") else "1.0",
        )
        s.post("_online")
    assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
    print(
        "PASS: at system text 1.3 times larger, every stop marker and ruler label on the guide stays whole, at Home, after a sideways scroll, with a long last block, and with two bedtimes",
        flush=True,
    )


if FONT > 1:
    font_scale_walk()
    sys.exit(0)

s.post("_online")
s.post("_native_reset")
fresh_home()
everyone()
# The slow row answers before the count starts again, so no earlier request is still open.
wait(
    lambda: "Stops after this movie" in texts() and "Reading this queue…" not in texts(),
    "every row",
    tries=40,
)

# 1. Rows loading. Every answer is held, so each row shows its loading note; three are asked
# for at once, and the rest wait for a free place.
s.post("_native_reset")
s.post("_guide_hold")
fresh_home()
wait(lambda: texts().count("Reading this queue…") == 5, "five loading rows")
assert watching() == EVERYONE, watching()
time.sleep(1)
s.shot("guide-rows-loading")
s.post("_guide_release")
wait_text("Stops after this movie")
assert "Reading this queue…" in texts(), "The slow row is still loading after the others answer"
wait(lambda: "Reading this queue…" not in texts(), "the slow row", tries=30)
calls = get("/_guide_calls")
print(
    "Guide calls:",
    [(c["setId"], round(c["end"] - c["start"], 1)) for c in calls["calls"]],
    "most open:",
    calls["mostOpen"],
    flush=True,
)
assert calls["mostOpen"] == 3, ("Three rows at a time", calls["mostOpen"])
assert {c["setId"] for c in calls["calls"]} == {
    "ada-watch",
    "movies-grace",
    "friends-watch",
    "movies-ada",
    "movies-family",
}, calls
assert all(c["hasDevice"] and c["hasProof"] for c in calls["calls"]), (
    "Every row names the device and carries the profile proof"
)
# The guide's requests are native calls too, listed with the rest.
native = [c for c in get("/_native_calls") if c["path"].startswith("/api/native/guide/")]
assert {c["setId"] for c in native} == {c["setId"] for c in calls["calls"]} and all(
    c["proof"] and c["device"] for c in native
), native

# 2. Every queue, in the server's order; the naming rule; the markers; the locked row.
everything = get("/api/native/queues?people=")["queues"]
assert [h.split(". ")[0] for h in heads()] == [q["title"] for q in everything], (
    heads(),
    everything,
)
# The first row's marker is past the right edge until the guide scrolls (step 4), and so is the
# slow row's at the emulator's scale: a marker the edge would cut is not drawn.
for marker in (
    "Stops after this movie",
    "Keeps playing until you stop",
    "This queue is locked. Enter the TV PIN to open it.",
):
    wait_text(marker)
shown = texts()
# The first block of a show names it; a later one of the same show names it again when it fits,
# and a special says so.
assert (
    shown.count("Orbit Nine") >= 2
    and any(t.startswith("E9 · ") for t in shown)
    and any(t.startswith("Special · ") for t in shown)
), shown
assert not any(t.endswith(" titles") or t.startswith("+") for t in shown), (
    'Never "N titles" or "+N more"'
)
focus_is(
    "the first row's first block",
    lambda f: f.startswith("Orbit Nine, S1 · E9 · The signal.")
    and f.endswith(". starts now. Movies & Shows"),
)
s.shot("guide-home-everyone")
print("Markers at Home:", markers_whole("Home"), flush=True)
print("Ruler at Home:", ruler_whole("Home"), flush=True)

# 3. The Watching control: Up from the first row, Left to the rail, Down back to the rows.
key(19)
focus_is("the Watching control", lambda f: f == EVERYONE)
s.shot("guide-watching-focused")
key(21)
focus_is("the rail", lambda f: f == "Home")
key(22)
focus_is("the Watching control again", lambda f: f == EVERYONE)
key(20)
focus_is(
    "the first queue's name",
    lambda f: f.startswith("Movies & Shows. Ada. ") and f.endswith(". Up next"),
)
key(22)
focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
# The movie row: one movie, then it stops.
key(20)
focus_is("the movie", lambda f: f.startswith("Glass City.") and f.endswith(". starts now. Movies"))
wait_text("Then stops")
s.shot("guide-stops-after-this-movie")
markers_whole("the movie row")
key(19)

# 4. Sideways: the last episode brings its stop marker, every row moves with it, and the first
# block in view names its show. Down lands by time; Back returns to the first block and Now.
key(22, 5)
focus_is(
    "the sixth episode",
    lambda f: f.startswith("Harbor Lights, S2 · E5 · Lights out.") and "6th in line" in f,
)
wait_text("Then stops")
wait_text("Stops after 6 episodes")
assert texts().count("Harbor Lights") >= 2, texts()
wait_text("Plays up to 4 movies")
wait_text("More are added as it plays")
s.shot("guide-scrolled-sideways")
sideways = markers_whole("scrolled sideways")
print("Markers scrolled sideways:", sideways, flush=True)
print("Ruler scrolled sideways:", ruler_whole("scrolled sideways"), flush=True)
# The Rules row ended left of the view: its marker stays whole at the timeline's left edge.
ended = next((x for name, x in sideways if name.startswith("Keeps playing until you stop")), None)
assert ended is not None and abs(ended) <= 2, (
    "The ended row keeps its marker at the left edge",
    sideways,
)
s.back()
focus_is("the first block after Back", lambda f: f.endswith(". starts now. Movies & Shows"))
# By time: the fourth block's start is inside the movie below it, and the slow row's second movie
# starts after the first one there ends.
key(22, 3)
focus_is("the fourth block", lambda f: f.startswith("Harbor Lights, S2 · E3 · The return."))
key(20)
focus_is(
    "the movie under it",
    lambda f: f.startswith("Glass City.") and f.endswith(". starts now. Movies"),
)
key(20)
key(22)
focus_is(
    "the second movie of the slow row",
    lambda f: f.startswith("Signal Fire.") and "2nd in line" in f,
)
key(19)
focus_is(
    "the movie above it",
    lambda f: f.startswith("Glass City.") and f.endswith(". starts now. Movies"),
)
key(19)
focus_is("the first row", lambda f: f.endswith(". starts now. Movies & Shows"))

# 5. OK on a later block starts the queue from it; Back returns to that block.
key(22, 3)
focus_is("the fourth block", lambda f: f.startswith("Harbor Lights, S2 · E3 · The return."))
starts = len(get("/_native_starts"))
key(23)
wait(lambda: len(get("/_native_starts")) > starts, "a start from the chosen block")
assert get("/_native_starts")[-1] == {
    "setId": "ada-watch",
    "start": {"entryKey": "harbor-lights-s2", "ratingKey": "103", "mode": "continue"},
}, get("/_native_starts")[-1]
time.sleep(3)
key(127)
wait_text("S2 · E3 · The return")
s.shot("guide-started-from-block")
for _ in range(4):
    if s.is_home():
        break
    s.back()
    time.sleep(1)
focus_is("the chosen block again", lambda f: f.startswith("Harbor Lights, S2 · E3 · The return."))
s.back()
focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
# A Rules queue chooses its own titles: OK on its second film opens its full queue.
key(20, 3)
focus_is("the Rules row", lambda f: f.startswith("Salt and Copper."))
key(22)
focus_is("the second film", lambda f: f.startswith("Small Hours."))
key(23)
wait(lambda: not s.is_home(), "the full queue")
s.shot("guide-rules-full-queue")
s.back()
s.home(30)
focus_is("the second film again", lambda f: f.startswith("Small Hours."))
s.back()
key(19, 3)

# Continue watching: a card keeps its focus after its details, and Left leaves for the rail.
focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
for _ in range(8):
    if focused().endswith(". Continue watching"):
        break
    key(20)
card = focus_is("a Continue watching card", lambda f: f.endswith(". Continue watching") and f)
key(23)
wait(lambda: not s.is_home(), "the card's details")
s.back()
s.home(30)
focus_is("the same card again", lambda f: f == card)
key(21)
focus_is("the rail from the first card", lambda f: f == "Home")

# 6. An empty queue and a failed Plex read, each in plain words in its row. The Rules row empties
# while its third film has focus, and Home reads it again on return: focus moves to its message.
key(22)
focus_is("the card again", lambda f: f == card)
key(19)
focus_is("the locked row", lambda f: "This queue is locked." in f)
key(19)
focus_is("the Rules row", lambda f: f.startswith("Salt and Copper."))
key(22, 2)
focus_is("the third film", lambda f: f.startswith("Kite Season."))
key(23)
wait(lambda: not s.is_home(), "the full queue")
s.post("_guide_empty")
s.post("_guide_fail")
s.back()
s.home(30)
wait_text("Nothing left to play in this queue")
wait_text("Add titles to it in QueuePilot")
focus_is("the emptied row's message", lambda f: "Nothing left to play in this queue" in f)
wait_text("Plex couldn't read this queue's library. Try again later.", tries=40)
s.shot("guide-empty-and-failed-rows")
markers_whole("empty and failed rows")
s.post("_online")

# 7. People picked: only their queues, and the control names them.
s.click("Watching")
s.choose_people("Ada")
s.click("Home")
s.home(30)
wait(lambda: watching() == "Watching, Ada. Change people" and len(heads()) == 4, "Home with Ada")
time.sleep(2)
s.shot("guide-home-filtered")
markers_whole("Home with Ada")
ruler_whole("Home with Ada")
s.click("Watching")
s.choose_people()
s.click("Home")
s.home(30)
wait(lambda: watching() == EVERYONE and len(heads()) == 5, "Home with Everyone again")

# 8. QueuePilot down: the saved queues and their note; the Watching control still opens Who's
# watching, and Back returns to Home.
s.post("_native_offline")
fresh_home()
wait_text("Saved queues · reconnect to start playback")
wait(
    lambda: texts().count("Reconnect to QueuePilot to see what plays next") == 5, "five saved rows"
)
for _ in range(3):
    if focused() == EVERYONE:
        break
    key(19)
assert focused() == EVERYONE, focused()
s.shot("guide-queuepilot-down")
key(23)
wait_text(WHO)
s.back()
s.home(30)
s.post("_online")

# 9. Bedtimes. Ada and Grace share one: one flag names both, and each row's notches name only its
# own people. The first block ends before it; the movie below runs past Grace's.
s.post("_guide_bedtimes_shared")
fresh_home()
everyone()
wait(lambda: len(flags()) == 1, "one shared bedtime flag")
assert flags()[0].endswith(" · Ada and Grace"), flags()
wait(
    lambda: {"Bedtime, Ada", "Bedtime, Grace", "Bedtime, Ada and Grace"} <= notches(),
    "each row's notches",
)
focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
wait(
    lambda: any(t.startswith("Done ") and t.endswith(" before Ada's bedtime") for t in texts()),
    "Done before Ada's bedtime",
)
s.shot("guide-bedtime-shared")
ruler_whole("a shared bedtime")
key(20)
focus_is("the movie", lambda f: f.startswith("Glass City.") and f.endswith(". starts now. Movies"))
wait(
    lambda: any(t.startswith("Runs ") and t.endswith(" past Grace's bedtime") for t in texts()),
    "Runs past Grace's bedtime",
)
s.shot("guide-bedtime-runs-past")
print("Bedtime flags:", flags(), "notches:", sorted(notches()), flush=True)
# Two times: two flags, earliest first. With only Ada picked, Grace's bedtime is not shown.
s.post("_guide_bedtimes_split")
fresh_home()
everyone()
wait(lambda: len(flags()) == 2, "two bedtime flags")
assert flags()[0].endswith(" · Ada") and flags()[1].endswith(" · Grace"), flags()
s.shot("guide-bedtime-two-flags")
print("Ruler with two bedtimes:", ruler_whole("two bedtimes"), flush=True)
# Every half hour in view keeps its time: a flag has its own lane above them.
shown_times = [t for t in ruler_whole("two bedtimes") if TIME.match(t)]
assert len(shown_times) >= 4, ("A flag hid a time", shown_times)
# Sideways, the flags and times stay whole at the edges.
key(22, 5)
focus_is("the sixth episode", lambda f: f.startswith("Harbor Lights, S2 · E5 · Lights out."))
wait_text("Stops after 6 episodes")
time.sleep(1)
print(
    "Ruler with two bedtimes, sideways:", ruler_whole("two bedtimes scrolled sideways"), flush=True
)
s.shot("guide-bedtime-scrolled")
s.back()
focus_is("the first block after Back", lambda f: f.endswith(". starts now. Movies & Shows"))
s.click("Watching")
s.choose_people("Ada")
s.click("Home")
s.home(30)
wait(lambda: watching() == "Watching, Ada. Change people" and len(flags()) == 1, "Ada's flag alone")
assert flags()[0].endswith(" · Ada"), flags()
wait(lambda: notches() == {"Bedtime, Ada"}, "only Ada's notches")
s.shot("guide-bedtime-ada-only")
ruler_whole("Ada alone")
s.post("_online")
s.click("Watching")
s.choose_people()
s.click("Home")
s.home(30)
wait(lambda: watching() == EVERYONE, "Everyone watching again")

# 10. A last block wider than the view: Right brings its marker in whole.
long_last_block("a long last block")

# 11. QueuePilot down with no saved copy: Android's cache trim deletes the app's saved lists.
# Home says so in plain words, keeps the Watching control and Continue watching, and fills in
# when QueuePilot is back (a resume asks again at once).
s.post("_native_offline")
s.adb("shell", "am", "force-stop", s.PACKAGE)
s.adb("shell", "pm", "trim-caches", "999G")
s.launch()
s.home(30)
UNREACHABLE = "QueuePilot couldn't be reached. Your library is still here, and Watching still changes the people."
wait_text(UNREACHABLE)
assert not heads(), ("No queue rows without QueuePilot or a saved copy", heads())
assert "Saved queues · reconnect to start playback" not in texts()
focus_is("the Watching control", lambda f: f == EVERYONE or f.startswith("Watching, "))
wait(lambda: any(t == "Continue watching" for t in texts()), "Continue watching")
s.shot("guide-queuepilot-down-no-saved-copy")
s.post("_online")
s.adb("shell", "input", "keyevent", "3")
s.wait_backgrounded()
s.launch()
s.home(30)
wait(lambda: len(heads()) == 5, "the rows once QueuePilot is back")
assert UNREACHABLE not in texts()

assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
print(
    "PASS: the guide asks for rows three at a time with the device and proof and fills them in as they answer, lists every queue with its blocks and end marker, draws every marker whole and keeps an ended row's marker at the left edge, reaches the Watching control and the rail, scrolls every row together, moves by time, starts from a chosen block and returns to it, opens a Rules queue at a chosen film, returns to a Continue watching card and leaves it Left for the rail, shows empty and failed rows in plain words, moves focus off a row that empties, filters by people, keeps the Watching control with QueuePilot down with and without a saved copy, brings a long last block's marker in with Right, shows each bedtime only for the people being watched for, and keeps every ruler label and flag whole and apart",
    flush=True,
)

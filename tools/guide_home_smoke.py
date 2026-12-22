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

import sys
import time

import guide_home_extra
import smoke as s
from guide_home_ui import (
    EVERYONE,
    FONT,
    everyone,
    flags,
    focus_is,
    focused,
    fresh_home,
    get,
    heads,
    key,
    long_last_block,
    markers_whole,
    ruler_whole,
    texts,
    wait,
    wait_text,
    watching,
)

assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")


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

# Steps 7 to 11.
guide_home_extra.run()

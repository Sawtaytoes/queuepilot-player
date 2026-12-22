#!/usr/bin/env python3
"""A queue started from outside the app (an NFC card, the chooser, the remote); emulator only.

QueuePilot's server sends the start intent over ADB (`server/src/tvAppStart.ts` in the QueuePilot
repository). This check sends the same command. Run it after cold_start_smoke.py, with the
fixture QueuePilot connected and a profile chosen. Every account, queue and title is invented.

It checks that:
1. Android resolves the start action in the app's package, which is how the server decides that
   this build takes a remote start, to the entry that only DUMP holders (the ADB shell and the
   system) may start.
2. A start while the app is closed opens it and plays the queue, as a queue card press does.
3. A start while a queue plays replaces it, in the same activity.
4. A locked queue still asks for the TV PIN, and leaving the app while it asks cancels the start.
5. Any other id or action, or a start sent straight to the exported MainActivity, starts nothing.
6. Leaving the app before the first item reaches the player cancels the start, so it never
   plays behind Home.
7. Each start's one-time ticket goes back with the session, also after the TV PIN, and a start
   whose ticket the server did not send, or that already started a session, is refused on the
   screen and plays nothing.
8. A server without the ticket route refuses the start with a reason, and starts nothing, and a
   start without a ticket starts nothing.
9. Once the first item reaches the player, the start is a sitting: Home pauses it, as any
   sitting, and its reports go to the queue's session, never straight to Plex.
10. A converted stream that the server answers with after the person left starts paused.
"""

import atexit
import json
import time
import urllib.request

import remote_start_extra
import smoke as s
from remote_start_common import (
    ACTION,
    CATEGORY,
    FIXTURE,
    activity_of,
    app_log,
    behind_home,
    cancelled,
    clear_log,
    get,
    pause,
    playing,
    remote_start,
    restore,
    sessions,
    started_playing,
    tasks,
    texts,
    wait,
)

assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")


atexit.register(restore)

s.post("_online")
s.post("_native_reset")

# 1. The server's capability check answers with this build's activity.
resolved = s.adb(
    "shell",
    "cmd",
    "package",
    "resolve-activity",
    "--brief",
    "-a",
    ACTION,
    "-c",
    "android.intent.category.DEFAULT",
    "-c",
    CATEGORY,
    "-p",
    s.PACKAGE,
).decode()
print("Resolve:", " ".join(resolved.split()), flush=True)
assert s.PACKAGE + "/dev.queuepilot.player.TicketedRemoteStart" in resolved, resolved
entry = s.adb(
    "shell",
    "cmd",
    "package",
    "resolve-activity",
    "-a",
    ACTION,
    "-c",
    "android.intent.category.DEFAULT",
    "-p",
    s.PACKAGE,
).decode()
assert "permission=android.permission.DUMP" in entry, (
    "Only the ADB shell and the system may send a start",
    entry,
)

# 2. Closed app: the start opens it and plays the queue. The fixture extra is test routing,
# read only when the activity is created, and only on an emulator.
s.adb("shell", "am", "force-stop", s.PACKAGE)
heard = len(get("/_native_events"))
ticket = remote_start("ada-watch", "--ez", "fixture", "true")
wait(lambda: any(c["setId"] == "ada-watch" for c in sessions()), "the cold start session")
started_playing("ada-watch", heard, "the cold start playing by itself")
pause()
playing("the cold remote start")
s.shot("remote-start-cold")
first = sessions()[-1]
assert first["setId"] == "ada-watch" and first["proof"] and len(first["device"]) >= 8, first
assert first["remoteStart"] == ticket, (
    "The session carries the start's ticket back to its server",
    first,
)
assert not first["hasUnlock"], first
assert first["onScreen"] is None, ("A start with nothing playing names no item on screen", first)
cold_ticket = ticket  # used: step 7 sends it again

# 3. While a queue plays, a start for another queue replaces it in the same activity, and names
# the item that played last. The cold start moves to its second item first, so the index is real.
s.adb("shell", "input", "keyevent", "126")
time.sleep(0.5)
s.adb("shell", "input", "keyevent", "127")
time.sleep(1)
heard = len(get("/_native_events"))
s.click("Next queue item")
wait(
    lambda: any(
        e["sessionId"] == first["sessionId"] and e["state"] == "playing" and e["index"] == 1
        for e in get("/_native_events")[heard:]
    )
    or None,
    "the second item playing",
)
count = len(sessions())
heard = len(get("/_native_events"))
cold = activity_of("ada-watch")
assert cold, "The cold start names its activity"
remote_start("movies-grace")
wait(
    lambda: len(sessions()) > count and sessions()[-1]["setId"] == "movies-grace",
    "the warm start session",
)
started_playing("movies-grace", heard, "the warm start playing by itself")
pause()
playing("the warm remote start")
s.shot("remote-start-warm")
assert tasks() == 1, ("A start reuses the running activity, never stacks a second one", tasks())
warm = sessions()[-1]
assert warm["onScreen"] == {"sessionId": first["sessionId"], "index": 1}, (
    "The start names the replaced item, so a rewatch queue leaves it out",
    warm,
)
assert activity_of("movies-grace") == cold, (
    "The warm start reaches the same activity (onNewIntent), not a recreated one",
    cold,
    activity_of("movies-grace"),
)
events = json.load(urllib.request.urlopen(FIXTURE + "/_native_events", timeout=5))
assert any(e.get("state") == "stopped" and e.get("setId") == "ada-watch" for e in events), (
    "The replaced queue reports stopped"
)

# 4. A locked queue asks for the TV PIN, and the PIN plays it.
count = len(sessions())
heard = len(get("/_native_events"))
ticket = remote_start("movies-family")
wait(lambda: "Enter the TV PIN" in texts() or None, "the TV PIN")
s.shot("remote-start-locked")
for digit in "1357":
    s.click(digit)
s.click("Unlock")
accepted = wait(
    lambda: [c for c in sessions()[count:] if c["hasUnlock"] and c.get("sessionId")] or None,
    "the unlocked session",
)[0]
assert accepted["setId"] == "movies-family" and accepted["remoteStart"] == ticket, (
    "The retry after the PIN keeps the ticket",
    accepted,
)
warm_index = [
    e["index"]
    for e in get("/_native_events")
    if e["sessionId"] == warm["sessionId"] and e["state"] == "playing"
][-1]
assert accepted["onScreen"] == {"sessionId": warm["sessionId"], "index": warm_index}, (
    "The retry keeps the item that was on screen",
    accepted,
    warm_index,
)
started_playing(
    "movies-family", heard, "the unlocked start playing by itself", session=accepted["sessionId"]
)
# Counted once the queue plays: the fixture takes each ticket once, as the server does, so a
# second retry would be refused, and would replace the playing queue with a refusal.
time.sleep(2)
unlocked = [c for c in sessions()[count:] if c["hasUnlock"]]
assert len(unlocked) == 1, ("The PIN sends one retry", sessions()[count:])
pause()
playing("the locked remote start")

# 4b. Leaving the app while the TV PIN is asked cancels the start: the panel is gone when the
# person returns, and the answer to a PIN sent just before leaving neither unlocks nor starts.
s.adb("shell", "input", "keyevent", "3")
s.wait_stopped()  # the unlock lasts only while the app is in front
count = len(sessions())
unlocks = len([c for c in get("/_native_calls") if c["path"] == "/api/native/unlock"])
remote_start("movies-family")
wait(lambda: "Enter the TV PIN" in texts() or None, "the TV PIN again")
s.post("_hold_unlock")
for digit in "1357":
    s.click(digit)
s.click("Unlock")
wait(
    lambda: len([c for c in get("/_native_calls") if c["path"] == "/api/native/unlock"]) > unlocks
    or None,
    "the PIN sent",
)
clear_log()
s.adb("shell", "input", "keyevent", "3")
wait(lambda: cancelled() or None, "the start cancelled by Home")
behind_home()
s.post("_release_unlock")  # the correct PIN's answer arrives after Home
wait(lambda: "TV PIN answer dropped: unlocked" in app_log() or None, "the late PIN answer dropped")
time.sleep(1)
assert not [c for c in sessions()[count:] if c["hasUnlock"] or c.get("sessionId")], (
    "A start the person left never starts",
    sessions()[count:],
)
s.launch()
time.sleep(2)
assert "Enter the TV PIN" not in texts(), "The PIN panel of a start the person left is closed"
assert tasks() == 1, tasks()
# The late answer unlocked nothing: the next start of the locked queue asks again.
remote_start("movies-family")
wait(lambda: "Enter the TV PIN" in texts() or None, "the TV PIN after the late answer")
assert not [c for c in sessions()[count:] if c["hasUnlock"] or c.get("sessionId")], sessions()[
    count:
]
# Nothing has played since the unlocked start, so each start here, including one that replaced
# a pending start, names that start's item as the one on screen.
shown = [
    e["index"]
    for e in get("/_native_events")
    if e["sessionId"] == accepted["sessionId"] and e["state"] == "playing"
][-1]
assert sessions()[count:] and all(
    c["onScreen"] == {"sessionId": accepted["sessionId"], "index": shown}
    for c in sessions()[count:]
), ("A pending start keeps the item on screen", sessions()[count:])
s.click("Cancel")
time.sleep(1)

# Steps 5 to 10.
remote_start_extra.run(cold_ticket)

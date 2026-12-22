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
import re
import shlex
import time
import urllib.request
import uuid

import smoke as s

FIXTURE = "http://127.0.0.1:9010"
ACTION = "dev.queuepilot.player.action.START_QUEUE"
EXTRA = "dev.queuepilot.player.extra.QUEUE_ID"
TICKET = "dev.queuepilot.player.extra.START_TICKET"
CATEGORY = "dev.queuepilot.player.category.START_TICKET"  # the server asks for it before a start
FOREIGN_TICKET = "00000000-0000-4000-8000-00000000f0e1"  # fixture_server.py refuses it
CONVERSION = "/video/:/transcode/universal"
MEDIA = "/video/sample.mp4"  # every fixture item's file, as fixture_server.plex_media names it
assert s.adb("shell", "getprop", "ro.hardware").decode().strip() in ("ranchu", "goldfish")


def get(path):
    return json.load(urllib.request.urlopen(FIXTURE + path, timeout=5))


def texts():
    return [n.get("text", "") for n in s.screen().iter("node")]


def wait(check, what, tries=40):
    for _ in range(tries):
        found = check()
        if found:
            return found
        time.sleep(0.5)
    raise AssertionError(
        "Timed out waiting for " + what + "\n" + "\n".join(t for t in texts() if t)
    )


def remote_start(queue_id, *extra, action=ACTION, ticket=None, has_ticket=True):
    """The server's command (tvAppStart.startInTvApp), plus any test-only extras. Returns the
    start's one-time ticket, which the app sends back with the session. adb shell joins its
    arguments into one command line, so the id is quoted: the invalid ids this check sends
    must reach the app whole (the server sends only ids that need no quoting)."""
    ticket = ticket or str(uuid.uuid4())
    ticket_extra = ("--es", TICKET, ticket) if has_ticket else ()
    out = s.adb(
        "shell",
        "am",
        "start",
        "-a",
        action,
        "-c",
        "android.intent.category.DEFAULT",
        "-c",
        CATEGORY,
        "-n",
        s.PACKAGE + "/dev.queuepilot.player.TicketedRemoteStart",
        "--es",
        EXTRA,
        shlex.quote(queue_id),
        *ticket_extra,
        "--activity-clear-top",
        "--activity-single-top",
        *extra,
    ).decode(errors="replace")
    print("Remote start", queue_id + ":", " ".join(out.split())[:160], flush=True)
    return ticket


def sessions():
    return [c for c in get("/_native_calls") if c["path"] == "/api/native/sessions"]


def playing(what):
    wait(lambda: "Decoded video: 1280 × 720" in s.text() or None, what)


def pause():
    time.sleep(3)
    s.adb("shell", "input", "keyevent", "127")


def started_playing(set_id, heard, what, session=None):
    """The queue's new session (or the session named) heard "playing" before any key was
    pressed: the start plays by itself, as a press on its queue card does."""
    wait(
        lambda: any(
            e["setId"] == set_id and e["state"] == "playing" and session in (None, e["sessionId"])
            for e in get("/_native_events")[heard:]
        )
        or None,
        what,
        tries=60,
    )


def last_played():
    """The item QueuePilot last heard playing, as a start names the item on screen."""
    played = [e for e in get("/_native_events") if e["state"] == "playing"][-1]
    return {"sessionId": played["sessionId"], "index": played["index"]}


log_mark = None


def clear_log():
    """Starts the app's log afresh. `logcat -c` can leave lines logged just before it, so a
    marker line is written too, and app_log() reads only what follows the last one."""
    global log_mark
    s.adb("logcat", "-c")
    log_mark = f"remote start check mark {time.time_ns()}"
    s.adb("shell", "log", "-p", "i", "-t", "QueuePilotQueues", "'" + log_mark + "'")
    wait(
        lambda: log_mark in s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(errors="replace")
        or None,
        "the log mark",
    )


def app_log():
    log = s.adb("logcat", "-d", "-s", "QueuePilotQueues").decode(errors="replace")
    return log.rsplit(log_mark, 1)[-1] if log_mark else log


def activity_of(queue_id):
    """The activity that took the latest remote start for queue_id, from the app's log."""
    log = app_log()
    found = re.findall(
        r"Remote start for queue " + re.escape(queue_id) + r" in activity (\d+)", log
    )
    return found[-1] if found else None


def ready_log():
    log = app_log()
    return [line for line in log.splitlines() if "Player ready, " in line]


def cancelled():
    log = app_log()
    return "Pending queue start cancelled" in log


def behind_home():
    front = s.adb("shell", "dumpsys", "activity", "activities").decode(errors="replace")
    resumed = [
        line.strip()
        for line in front.splitlines()
        if "mResumedActivity" in line or "topResumedActivity" in line
    ]
    assert resumed and not any(s.PACKAGE + "/" in line for line in resumed), (
        "The app stays behind Home",
        resumed,
    )
    # Home resumes the launcher before Android stops the app; until onStop runs, a player that
    # becomes ready still plays, and onStop then pauses it. Wait for the stop.
    s.wait_stopped()


PLAYBACK_SETTING = "When a file can't play directly · "
changed_setting = []  # the setting's value before this check changed it, until it is set back


def setting(label):
    """Settings > Playback > When a file can't play directly, as conversion_smoke.py sets it.
    The first change records the value it replaces, so restore() can set it back."""
    s.click("Settings")
    s.click("Playback")
    current = next(
        n.get("content-desc")
        for n in s.screen().iter("node")
        if n.get("content-desc", "").startswith(PLAYBACK_SETTING)
    )
    if not changed_setting:
        changed_setting.append(current[len(PLAYBACK_SETTING) :])
    s.click(current)
    s.click(label)
    s.contains(PLAYBACK_SETTING + label)
    s.back()
    s.back()
    if label == changed_setting[0]:
        changed_setting.clear()


def to_home():
    """Back to the app's Home from a player or a panel."""
    for _ in range(4):
        if s.is_home():
            return
        s.back()
        time.sleep(1)
    s.home()


def tasks():
    dump = s.adb("shell", "dumpsys", "activity", "activities").decode(errors="replace")
    return sum(
        1
        for line in dump.splitlines()
        if "ActivityRecord{" in line and s.PACKAGE + "/" in line and "Hist" in line
    )


def records():
    """The app's activity records (their identities), oldest first."""
    dump = s.adb("shell", "dumpsys", "activity", "activities").decode(errors="replace")
    return [
        re.search(r"ActivityRecord\{(\w+)", line).group(1)
        for line in dump.splitlines()
        if "ActivityRecord{" in line and s.PACKAGE + "/" in line and "Hist" in line
    ]


def restore():
    """A step that fails still leaves the fixture at full speed and online for the next check, and
    the playback setting as it found it (conversion_smoke.py requires Ask)."""
    try:
        s.post("_online")
        s.post("_native_reset")
    except Exception as error:
        print("Fixture restore failed:", error, flush=True)
    if not changed_setting:
        return
    print("Restoring the playback setting to", changed_setting[0], flush=True)
    try:
        s.adb("shell", "am", "force-stop", s.PACKAGE)
        s.launch()
        to_home()
        setting(changed_setting[0])
    except Exception as error:
        print(
            "Setting restore failed; conversion_smoke.py will find it changed:", error, flush=True
        )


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

# 5. Anything else starts nothing.
count = len(sessions())
for queue_id, action in (
    ("ada watch", ACTION),
    ("../sessions", ACTION),
    ("ada-watch", "android.intent.action.VIEW"),
):
    try:
        remote_start(queue_id, action=action)
    except Exception as refused:
        print("Refused by Android:", refused, flush=True)
# A start without its ticket (a server from before tickets) starts nothing.
remote_start("ada-watch", has_ticket=False)
# Any app may start MainActivity, which the launcher opens, so the app ignores a start sent there.
# It is the server's command with a valid ticket; only the component differs.
out = s.adb(
    "shell",
    "am",
    "start",
    "-n",
    s.PACKAGE + "/dev.queuepilot.player.MainActivity",
    "-a",
    ACTION,
    "-c",
    "android.intent.category.DEFAULT",
    "-c",
    CATEGORY,
    "--es",
    EXTRA,
    "ada-watch",
    "--es",
    TICKET,
    str(uuid.uuid4()),
    "--activity-clear-top",
    "--activity-single-top",
).decode(errors="replace")
print("Start sent to MainActivity:", " ".join(out.split())[:160], flush=True)
time.sleep(4)
assert len(sessions()) == count, ("Only a valid start intent starts a queue", sessions()[count:])
assert tasks() == 1, ("No start stacks a second activity", tasks())
s.back()

# 5b. A start that replaces a start still waiting for the server names the item that last
# played, not nothing: the pending start has played nothing. The fixture holds the first
# answer until the second start plays; the app then drops it, and the second keeps playing.
played = last_played()
s.post("_hold_next_session")
count = len(sessions())
remote_start("ada-watch")
wait(lambda: [c for c in sessions()[count:] if c["isHeld"]] or None, "the held session request")
remote_start("ada-watch")
wait(lambda: len(sessions()) > count + 1 or None, "the replacing session request")
assert [c["isHeld"] for c in sessions()[count:]] == [True, False], sessions()[count:]
assert [c["onScreen"] for c in sessions()[count:]] == [played, played], (
    "A pending start keeps the item that last played",
    played,
    sessions()[count:],
)
replacing = wait(lambda: sessions()[count + 1].get("sessionId"), "the replacing answer")
began = wait(
    lambda: [
        e for e in get("/_native_events") if e["sessionId"] == replacing and e["state"] == "playing"
    ]
    or None,
    "the replacing start playing",
    tries=60,
)[0]
clear_log()
s.post("_release_session")
held = wait(lambda: sessions()[count].get("sessionId"), "the held answer")
wait(lambda: "Queue start answer dropped" in app_log() or None, "the held answer dropped")
# The replacing start still owns the player after the drop: a pause and a play pressed now
# report from its session. The pause must come after the replacing start began playing (a
# first item reports "paused" while it buffers, before that), and the play after the pause.
s.adb("shell", "input", "keyevent", "127")
paused = wait(
    lambda: [
        e
        for e in get("/_native_events")
        if e["sessionId"] == replacing
        and e["state"] == "paused"
        and e["sequence"] > began["sequence"]
    ]
    or None,
    "the pause from the replacing start",
)[0]
s.adb("shell", "input", "keyevent", "126")
wait(
    lambda: any(
        e["sessionId"] == replacing
        and e["state"] == "playing"
        and e["sequence"] > paused["sequence"]
        for e in get("/_native_events")
    )
    or None,
    "the play from the replacing start",
)
assert not [e for e in get("/_native_events") if e["sessionId"] == held], (
    "The replaced start plays nothing"
)
s.adb("shell", "input", "keyevent", "3")
time.sleep(1)

# 6. Home while the server is still answering: the answer is dropped, and nothing plays. The
# fixture holds the answer until the app is behind Home.
s.post("_hold_next_session")
count = len(sessions())
remote_start("ada-watch")
wait(lambda: [c for c in sessions()[count:] if c["isHeld"]] or None, "the held session request")
media = len([r for r in get("/_requests") if r["path"] == MEDIA])
clear_log()
s.adb("shell", "input", "keyevent", "3")
wait(lambda: cancelled() or None, "Home during the session request cancels the start")
behind_home()
s.post("_release_session")
wait(lambda: sessions()[count].get("sessionId") or None, "the answer after Home")
time.sleep(3)
assert len([r for r in get("/_requests") if r["path"] == MEDIA]) == media, (
    "A start the person left must never play"
)
behind_home()

# 7. A ticket this server did not send (a card another QueuePilot server read) plays nothing, and
# the TV says why.
media = len([r for r in get("/_requests") if r["path"] == MEDIA])
remote_start("ada-watch", ticket=FOREIGN_TICKET)
wait(lambda: "another QueuePilot server" in s.text() or None, "the refusal of a foreign start")
s.shot("remote-start-foreign")
time.sleep(2)
assert len([r for r in get("/_requests") if r["path"] == MEDIA]) == media, (
    "A refused start plays nothing"
)
s.back()
# A ticket that already started a session (the cold start's) is refused the same way.
count = len(sessions())
remote_start("ada-watch", ticket=cold_ticket)
wait(lambda: "another QueuePilot server" in s.text() or None, "the refusal of a used ticket")
time.sleep(2)
assert not [c for c in sessions()[count:] if c.get("sessionId")], (
    "A used ticket starts no second session",
    sessions()[count:],
)
assert len([r for r in get("/_requests") if r["path"] == MEDIA]) == media, (
    "A used ticket plays nothing"
)
s.back()

# 8. A QueuePilot server from before card starts has no route for the ticket: the start is
# refused there with a reason, and never falls back to that server's queue of the same id.
s.post("_no_remote_starts")
count = len(sessions())
remote_start("ada-watch")
wait(
    lambda: "cannot take a start from a card" in s.text() or None, "the refusal on an older server"
)
s.shot("remote-start-older-server")
assert len(sessions()) == count, (
    "An older server never starts a ticketed start as a plain one",
    sessions()[count:],
)
s.back()
played = last_played()  # step 9's replacement names it, after the reset forgets the events
s.post("_native_reset")

# 9. Home after the first item reached the player, while it still buffers: the start is now a
# sitting, which leaving the app pauses as any sitting. Nothing plays behind Home, the pause
# reaches the queue's session (which reports to Plex as the queue's profile), the app sends no
# Plex timeline of its own, and QueuePilot hears no "playing" for an item that never played.
s.post("_video_kbps/16")
before = len(get("/_requests"))
remote_start("ada-watch")
wait(
    lambda: any(r["path"] == MEDIA for r in get("/_requests")[before:]) or None,
    "the first item buffering",
)
clear_log()
pressed = len(get("/_requests"))
s.adb("shell", "input", "keyevent", "3")
wait(
    lambda: any(
        e["setId"] == "ada-watch" and e["state"] == "paused" for e in get("/_native_events")
    )
    or None,
    "the pause reported to the queue session",
)
behind_home()
# The media arrives at full speed while the app is behind Home: the player becomes ready (the
# app logs each ready player with its state), paused, and never plays.
s.post("_online")
wait(lambda: ready_log() or None, "the item ready behind Home", tries=60)
time.sleep(3)
assert all("Player ready, paused" in line for line in ready_log()), ready_log()
assert not cancelled(), "A start that reached the player is a sitting, which Home pauses"
assert not [r for r in get("/_requests")[pressed:] if r["path"] == "/:/timeline"], (
    "A queue item never reports straight to Plex"
)
assert not [e for e in get("/_native_events") if e["state"] == "playing"], (
    "An item behind Home never plays"
)
behind_home()
# The TV launcher's own intent (MAIN, LEANBACK_LAUNCHER) reaches the activity a card start
# opened, never a second one beside it, and starts nothing.
count = len(sessions())
before = records()
s.adb("shell", "monkey", "-p", s.PACKAGE, "-c", "android.intent.category.LEANBACK_LAUNCHER", "1")
time.sleep(3)
to_home()
assert tasks() == 1, ("Opening the app after a card start never stacks a second activity", tasks())
assert records() == before, (
    "The launcher reaches the same activity, not a new one in its place",
    before,
    records(),
)
assert len(sessions()) == count, (
    "Opening the app from the launcher starts nothing",
    sessions()[count:],
)
# The item that reached the player but never played is not the one on screen: a start that
# replaces it names the item that last played.
remote_start("movies-grace")
wait(lambda: len(sessions()) > count or None, "the start that replaces the unplayed item")
assert sessions()[count]["onScreen"] == played, (
    "An item that never played is not on screen",
    played,
    sessions()[count],
)
wait(lambda: sessions()[count].get("sessionId") or None, "the replacing session")
wait(
    lambda: any(
        e["sessionId"] == sessions()[count]["sessionId"] and e["state"] == "playing"
        for e in get("/_native_events")
    )
    or None,
    "the replacing start playing",
    tries=60,
)
pause()
to_home()

# 10. A first item whose video is ready but whose audio the TV can't decode, with Home pressed
# while the server still decides its conversion: the converted stream it answers with after
# Home starts paused, so nothing plays behind Home.
setting("Convert on the server")
s.adb("shell", "input", "keyevent", "3")
time.sleep(1)
s.post("_native_reset")
s.post("_unsupported_audio")
s.post("_hold_decision")
before = len(get("/_requests"))
remote_start("ada-watch")
wait(
    lambda: any(r["path"] == CONVERSION + "/decision" for r in get("/_requests")[before:]) or None,
    "the conversion decision",
)
s.adb("shell", "input", "keyevent", "3")
wait(
    lambda: any(
        e["setId"] == "ada-watch" and e["state"] == "paused" for e in get("/_native_events")
    )
    or None,
    "the pause reported to the queue session",
)
behind_home()
heard = len(get("/_native_events"))
clear_log()
s.post("_release_decision")  # the decision answers only after Home
wait(
    lambda: any(r["path"] == CONVERSION + "/start.m3u8" for r in get("/_requests")[before:])
    or None,
    "the converted stream after Home",
)
# The converted player becomes ready behind Home, paused.
wait(
    lambda: any(line.endswith(", converted") for line in ready_log()) or None,
    "the converted stream ready behind Home",
    tries=60,
)
time.sleep(3)
assert all("Player ready, paused" in line for line in ready_log()), ready_log()
assert any(line.endswith("Player ready, paused, converted") for line in ready_log()), (
    "The converted player itself is ready, paused",
    ready_log(),
)
assert not [e for e in get("/_native_events")[heard:] if e["state"] == "playing"], (
    "The converted stream never plays behind Home"
)
assert not [r for r in get("/_requests")[before:] if r["path"] == "/:/timeline"], (
    "A queue item never reports straight to Plex"
)
behind_home()
s.post("_online")
s.launch()
to_home()
if changed_setting:
    setting(changed_setting[0])
s.post("_native_reset")
print("PASS: remote start", flush=True)

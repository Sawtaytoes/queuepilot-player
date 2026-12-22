"""How remote_start_smoke.py and remote_start_extra.py send a start and read what came of it;
emulator only."""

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
FOREIGN_TICKET = "00000000-0000-4000-8000-00000000f0e1"  # fixture_household.py refuses it
CONVERSION = "/video/:/transcode/universal"
MEDIA = "/video/sample.mp4"  # every fixture item's file, as fixture_media.plex_media names it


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

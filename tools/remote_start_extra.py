"""Second half of remote_start_smoke.py: starts that must do nothing or be refused, and leaving
the app."""

import time
import uuid

import smoke as s
from remote_start_common import (
    ACTION,
    CATEGORY,
    CONVERSION,
    EXTRA,
    FOREIGN_TICKET,
    MEDIA,
    TICKET,
    app_log,
    behind_home,
    cancelled,
    changed_setting,
    clear_log,
    get,
    last_played,
    pause,
    ready_log,
    records,
    remote_start,
    sessions,
    setting,
    tasks,
    to_home,
    wait,
)


def run(cold_ticket):
    """cold_ticket is the ticket step 2 used."""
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
    assert len(sessions()) == count, (
        "Only a valid start intent starts a queue",
        sessions()[count:],
    )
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
            e
            for e in get("/_native_events")
            if e["sessionId"] == replacing and e["state"] == "playing"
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
        lambda: "cannot take a start from a card" in s.text() or None,
        "the refusal on an older server",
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
    s.adb(
        "shell", "monkey", "-p", s.PACKAGE, "-c", "android.intent.category.LEANBACK_LAUNCHER", "1"
    )
    time.sleep(3)
    to_home()
    assert tasks() == 1, (
        "Opening the app after a card start never stacks a second activity",
        tasks(),
    )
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
        lambda: any(r["path"] == CONVERSION + "/decision" for r in get("/_requests")[before:])
        or None,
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

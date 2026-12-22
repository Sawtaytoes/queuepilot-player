"""Who may use the fixture's queues: the Plex Home's profile tokens, the profile each queue plays
as, the TV PIN lock, and the record of native calls.
"""

import json

import fixture_state as state

# THE TV IS A HOUSEHOLD DEVICE. Any profile token of the fixture's Plex Home may use every queue;
# a queue plays as the profile it names (PLAYS_AS), whoever is signed in. Anything else is 403.
HOUSEHOLD = ("fixture-root", "fixture-user-ada", "fixture-user-grace", "fixture-user-morgan")
PLAYS_AS = {
    "ada-watch": "Ada",
    "movies-grace": "Grace",
    "friends-watch": "Ada",
    "movies-ada": "Ada",
    "movies-family": "Morgan",
}


def is_native_profile(handler):
    return handler.headers.get("X-Plex-Profile-Token") in HOUSEHOLD


# "Locked on TV": the household TV PIN opens it. Unlocks are bound to the device that asked.
TV_PIN = "1357"
LOCKED = {"movies-family"}


def is_unlocked(handler):
    token = handler.headers.get("X-QueuePilot-Unlock", "")
    return bool(token) and state.unlocks.get(token) == handler.headers.get(
        "X-QueuePilot-Device", ""
    )


def refuse_locked(handler, set_id):
    if set_id in LOCKED and not is_unlocked(handler):
        handler.respond(
            json.dumps(
                {"error": "This queue is locked. Enter the TV PIN to open it.", "isLocked": True}
            ),
            "application/json",
            423,
        )
        return True
    return False


# The ticket another QueuePilot server would have sent: this fixture server refuses it, as a real
# server refuses a ticket it did not send (remote_start_smoke.py).
FOREIGN_TICKET = "00000000-0000-4000-8000-00000000f0e1"


def note_call(handler, path, set_id=None, remote_start=None, is_held=False, on_screen=None):
    # Complete before it is listed: a check reading the list never sees a call half-recorded.
    call = {
        "isHeld": is_held,
        "onScreen": on_screen,
        "path": path,
        "setId": set_id,
        "remoteStart": remote_start,
        "proof": handler.headers.get("X-Plex-Profile-Token", ""),
        "device": handler.headers.get("X-QueuePilot-Device", ""),
        "hasUnlock": bool(handler.headers.get("X-QueuePilot-Unlock", "")),
    }
    state.native_calls.append(call)
    return call


def grants(set_id):
    # The queue profile's server-scoped grant, as the real server hands it with a new session.
    return [
        {
            "serverId": "fixture-server",
            "baseUrl": "http://10.0.2.2:9010",
            "token": "fixture-" + PLAYS_AS.get(set_id, "Ada").lower(),
        }
    ]

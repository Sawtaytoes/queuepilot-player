"""QueuePilot's queue routes: the queue list, full queues, history, people, and guide rows, and
the writes to a queue (TV PIN unlock, add a title, mark watched).
"""

import json
import time
from urllib.parse import parse_qs

import fixture_guide
import fixture_state as state
from fixture_catalog import addable_title
from fixture_history import history
from fixture_household import (
    LOCKED,
    PLAYS_AS,
    TV_PIN,
    is_native_profile,
    is_unlocked,
    note_call,
    refuse_locked,
)
from fixture_queues import full_queue


def get(handler, path, parsed):
    """Returns True when it answered."""
    if path.startswith("/api/native/queues/") and path.endswith("/full"):
        if state.native_offline:
            handler.respond(
                json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503
            )
            return True
        note_call(handler, path)
        if not is_native_profile(handler):
            handler.respond(
                json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                "application/json",
                403,
            )
            return True
        if refuse_locked(handler, path.split("/")[4]):
            return True
        full = full_queue(path.split("/")[4])
        if not full:
            handler.respond(json.dumps({"error": "Unknown queue"}), "application/json", 404)
            return True
        handler.respond(json.dumps(full), "application/json")
        return True
    if path == "/api/native/history":
        if state.native_offline:
            handler.respond(
                json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503
            )
            return True
        note_call(handler, path)
        if not is_native_profile(handler):
            handler.respond(
                json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                "application/json",
                403,
            )
            return True
        days = max(1, min(365, int(parse_qs(parsed.query).get("days", ["30"])[0])))
        # Every queue's history; a locked queue without an unlock is left out and counted.
        found = history(days)
        found["hiddenLockedQueues"] = 0 if is_unlocked(handler) else len(LOCKED)
        state.history_requests.append({"days": days})
        handler.respond(json.dumps(found), "application/json")
        return True
    if path.startswith("/avatars/") or (
        path.startswith("/api/native/people/") and path.endswith("/avatar")
    ):
        name = (
            path.split("/")[-2]
            if path.endswith("/avatar")
            else path.split("/")[-1].removesuffix(".jpg")
        )
        handler.respond((state.ROOT / (name + ".jpg")).read_bytes(), "image/jpeg")
        return True
    # A guide row is a native call too, listed with the device and the profile proof it sent.
    if path.startswith("/api/native/guide/") and not state.native_offline:
        note_call(handler, path, set_id=path.rsplit("/", 1)[1])
    if fixture_guide.get(
        handler,
        path,
        state.native_offline,
        is_native_profile(handler),
        lambda set_id: set_id in LOCKED and not is_unlocked(handler),
    ):
        return True
    if path == "/api/native/queues":
        if state.native_offline:
            handler.respond(
                json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503
            )
            return True
        selected = set(parse_qs(parsed.query).get("people", [""])[0].split(",")) - {""}
        # Titles repeat, as they do on a real server; people and the Plex profile tell them apart.
        names = {"ada": "Ada", "grace": "Grace"}
        queues = [
            {"id": "ada-watch", "title": "Movies & Shows", "kind": "picks", "people": ["ada"]},
            {"id": "movies-grace", "title": "Movies", "kind": "picks", "people": ["grace"]},
            {
                "id": "friends-watch",
                "title": "Movies & Shows · 2",
                "kind": "picks",
                "people": ["ada", "grace"],
            },
            {"id": "movies-ada", "title": "Movies", "kind": "rules", "people": ["ada"]},
            {
                "id": "movies-family",
                "title": "Movies",
                "kind": "picks",
                "people": ["ada", "grace"],
            },
        ]
        for q in queues:
            q.update(
                audience=", ".join(names[p] for p in q["people"]),
                playsAs=PLAYS_AS[q["id"]],
                isLocked=q["id"] in LOCKED,
            )
        if selected:
            queues = [
                q for q in queues if selected.issubset(set(q["people"])) and "ada" in selected
            ]
        handler.respond(
            json.dumps(
                {
                    "queues": queues,
                    "people": fixture_guide.people(),
                    "timeZone": fixture_guide.TIME_ZONE,
                }
            ),
            "application/json",
        )
        return True
    if path == "/api/sets":
        handler.respond(
            json.dumps(
                {
                    "sets": [
                        {
                            "id": "demo-watching",
                            "label": "Ada · Watching",
                            "activity": "watching",
                        }
                    ]
                }
            ),
            "application/json",
        )
        return True
    return False


def unlock(handler, value):
    """POST /api/native/unlock."""
    if not is_native_profile(handler):
        handler.respond(
            json.dumps({"error": "This TV is not signed in to this Plex Home"}),
            "application/json",
            403,
        )
        return
    device = handler.headers.get("X-QueuePilot-Device", "")
    if len(device) < 8:
        handler.respond(
            json.dumps({"error": "Send X-QueuePilot-Device with this TV's identifier"}),
            "application/json",
            400,
        )
        return
    now = time.monotonic()
    if now < state.unlock_state["until"]:
        handler.respond(
            json.dumps(
                {
                    "error": "Too many wrong PINs. Wait, then try again.",
                    "retryAfterSeconds": int(state.unlock_state["until"] - now) + 1,
                }
            ),
            "application/json",
            429,
        )
        return
    if value.get("pin") != TV_PIN:
        state.unlock_state["wrong"] += 1
        if state.unlock_state["wrong"] >= 5:
            state.unlock_state.update(wrong=0, until=now + 60)
            handler.respond(
                json.dumps(
                    {
                        "error": "Too many wrong PINs. Wait, then try again.",
                        "retryAfterSeconds": 60,
                    }
                ),
                "application/json",
                429,
            )
            return
        left = 5 - state.unlock_state["wrong"]
        handler.respond(
            json.dumps(
                {
                    "error": f"That PIN is not correct. {left} tries left.",
                    "attemptsLeft": left,
                }
            ),
            "application/json",
            403,
        )
        return
    state.unlock_gate.wait(60)
    state.unlock_state["wrong"] = 0
    token = "fixture-unlock-" + str(len(state.unlocks) + 1)
    state.unlocks[token] = device
    handler.respond(
        json.dumps({"unlockToken": token, "expiresAt": int(time.time() * 1000) + 4 * 3600000}),
        "application/json",
    )


def add_title(handler, path, value):
    """POST /api/native/queues/<id>/items."""
    if not is_native_profile(handler):
        handler.respond(
            json.dumps({"error": "This TV is not signed in to this Plex Home"}),
            "application/json",
            403,
        )
        return
    set_id = path.split("/")[4]
    if refuse_locked(handler, set_id):
        return
    if set_id == "movies-ada":
        handler.respond(
            json.dumps(
                {"error": "A Rules queue chooses its own titles. Add this to a Picks queue."}
            ),
            "application/json",
            409,
        )
        return
    if set_id not in PLAYS_AS:
        handler.respond(json.dumps({"error": "Unknown queue"}), "application/json", 404)
        return
    key = str(value.get("ratingKey", "")).strip()
    kind = addable_title(key)
    if kind is None:
        handler.respond(
            json.dumps({"error": "That title is not available to this profile"}),
            "application/json",
            404,
        )
        return
    if kind == "episode":
        handler.respond(
            json.dumps({"error": "Only a movie or a show can be added to a queue"}),
            "application/json",
            400,
        )
        return
    duplicate = any(a["setId"] == set_id and a["ratingKey"] == key for a in state.queue_adds)
    state.queue_adds.append(
        {
            "setId": set_id,
            "ratingKey": key,
            "plexServer": value.get("plexServer"),
            "added": not duplicate,
        }
    )
    handler.respond(
        json.dumps(
            {
                "added": not duplicate,
                "key": "rk:" + key,
                **({"duplicateOf": "rk:" + key} if duplicate else {}),
                "title": key,
            }
        ),
        "application/json",
    )


def mark_watched(handler, path, value):
    """POST /api/native/queues/<id>/watched."""
    if not is_native_profile(handler):
        handler.respond(
            json.dumps({"error": "This TV is not signed in to this Plex Home"}),
            "application/json",
            403,
        )
        return
    set_id = path.split("/")[4]
    if refuse_locked(handler, set_id):
        return
    full = full_queue(set_id)
    if not full:
        handler.respond(json.dumps({"error": "Unknown queue"}), "application/json", 404)
        return
    entry = next((e for e in full["entries"] if e["entryKey"] == value.get("entryKey")), None)
    if not entry or not any(i["ratingKey"] == value.get("ratingKey") for i in entry["items"]):
        handler.respond(json.dumps({"error": "Unknown item"}), "application/json", 404)
        return
    if entry["watchHistory"] != "queue":
        handler.respond(
            json.dumps({"error": "This entry keeps its watched state in Plex"}),
            "application/json",
            409,
        )
        return
    state.queue_marks[(set_id, value["ratingKey"])] = bool(value.get("isWatched"))
    handler.respond(
        json.dumps(
            {
                "entryKey": value["entryKey"],
                "ratingKey": value["ratingKey"],
                "state": "watched" if value.get("isWatched") else "unwatched",
            }
        ),
        "application/json",
    )

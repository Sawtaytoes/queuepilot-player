"""POSTs under /api/native/: the steps every one passes, then the playback sessions and their
events. The writes to a queue are in fixture_queue_routes.py.
"""

import json
import time

import fixture_state as state
from fixture_household import (
    FOREIGN_TICKET,
    PLAYS_AS,
    grants,
    is_native_profile,
    note_call,
    refuse_locked,
)
from fixture_media import PROFILE_LANGUAGES
from fixture_queue_routes import add_title, mark_watched, unlock
from fixture_queues import full_queue


def post(handler, path, body):
    """Returns False only for a session route it does not know."""
    if state.native_offline:
        handler.respond(json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503)
        return True
    if path in ("/api/native/sessions", "/api/native/remote-starts") and handler.drops_kept(path):
        return True
    value = json.loads(body or "{}")
    # A card's start: the same session, on its own route, with the server's ticket.
    route = path
    # As an older QueuePilot server answers an unknown route: plain text, not JSON.
    if path == "/api/native/remote-starts" and state.remote_route["is_missing"]:
        handler.respond("404 Not Found", "text/plain", 404)
        return True
    if path == "/api/native/remote-starts":
        path = "/api/native/sessions"
    # The hold goes to the first session request, marked on its call before the call is listed.
    with state.held_session["lock"]:
        is_held = path == "/api/native/sessions" and state.held_session["is_next"]
        state.held_session["is_next"] = state.held_session["is_next"] and not is_held
    call = note_call(
        handler,
        path,
        value.get("setId") if isinstance(value, dict) else None,
        value.get("ticket") if route != path else None,
        is_held,
        value.get("onScreen") if route != path else None,
    )
    if path == "/api/native/unlock":
        unlock(handler, value)
        return True
    if path.startswith("/api/native/queues/") and path.endswith("/items"):
        add_title(handler, path, value)
        return True
    if path.startswith("/api/native/queues/") and path.endswith("/watched"):
        mark_watched(handler, path, value)
        return True
    if path == "/api/native/sessions":
        time.sleep(state.session_delay["seconds"])
        if call["isHeld"]:
            state.session_gate.wait(60)
        # One request at a time, so a ticket's check and its session are one step, as the server's claim is.
        with state.session_lock:
            # As the server, each ticket starts one session: a second use is refused as a foreign one.
            if route != path and (
                value.get("ticket") in (None, FOREIGN_TICKET)
                or value.get("ticket") in state.used_tickets
            ):
                handler.respond(
                    json.dumps(
                        {
                            "error": "This start came from another QueuePilot server, or it expired. Start the queue again.",
                            "isForeignStart": True,
                        }
                    ),
                    "application/json",
                    409,
                )
                return True
            if not is_native_profile(handler):
                handler.respond(
                    json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                    "application/json",
                    403,
                )
                return True
            if refuse_locked(handler, value.get("setId")):
                return True
            plays_as = PLAYS_AS.get(value.get("setId"), "Ada")
            start = value.get("start")
            if start is not None:
                full = full_queue(value["setId"])
                if not full or full["kind"] != "picks":
                    handler.respond(
                        json.dumps({"error": "Only a Picks queue starts from a chosen item"}),
                        "application/json",
                        409,
                    )
                    return True
                entry = next(
                    (e for e in full["entries"] if e["entryKey"] == start.get("entryKey")),
                    None,
                )
                picked = next(
                    (
                        i
                        for i in (entry or {}).get("items", [])
                        if i["ratingKey"] == start.get("ratingKey")
                    ),
                    None,
                )
                if picked is None:
                    handler.respond(
                        json.dumps({"error": "That item is not in this entry"}),
                        "application/json",
                        404,
                    )
                    return True
                state.native_starts.append({"setId": value["setId"], "start": start})
                chosen = [picked] + (
                    [
                        i
                        for i in entry["items"]
                        if i["position"] > picked["position"] and i["state"] != "watched"
                    ]
                    if start.get("mode") == "continue"
                    else []
                )
                ident = "native-fixture-" + str(len(state.native_sessions) + 1)
                plan = {
                    "id": ident,
                    "sessionKey": "fixture-session-key",
                    "setId": value["setId"],
                    "profileUuid": plays_as.lower(),
                    "profileName": plays_as,
                    "languages": PROFILE_LANGUAGES.get(plays_as),
                    "homeServerId": "fixture-server",
                    "grants": grants(value["setId"]),
                    "sequence": 0,
                    "cursor": 0,
                    "expiresAt": int(time.time() * 1000) + 86400000,
                    "refill": False,
                    "target": len(chosen),
                    "handed": len(chosen),
                    "items": [
                        {
                            "ratingKey": i["ratingKey"],
                            "positionKey": f"{n}:home:{i['ratingKey']}",
                            "resumeMs": 0,
                            "type": i["type"],
                            "title": i["title"],
                            "show": i["show"],
                            "season": i["season"],
                            "episode": i["episode"],
                        }
                        for n, i in enumerate(chosen)
                    ],
                }
                state.native_sessions[ident] = plan
                call["sessionId"] = ident
                if route != path:
                    state.used_tickets.add(value["ticket"])
                handler.respond(json.dumps(plan), "application/json")
                return True
            ident = "native-fixture-" + str(len(state.native_sessions) + 1)
            plan = {
                "id": ident,
                "sessionKey": "fixture-session-key",
                "setId": value["setId"],
                "profileUuid": plays_as.lower(),
                "profileName": plays_as,
                "languages": PROFILE_LANGUAGES.get(plays_as),
                "homeServerId": "fixture-server",
                "grants": grants(value["setId"]),
                "sequence": 0,
                "cursor": 0,
                "expiresAt": int(time.time() * 1000) + 86400000,
                "refill": False,
                "target": 2,
                "handed": 2,
                "items": [
                    {
                        "ratingKey": "102",
                        "positionKey": "0:home:102",
                        "resumeMs": 4000,
                        "type": "episode",
                        "title": "The signal",
                        "show": "Orbit Nine",
                        "season": 1,
                        "episode": 9,
                    },
                    {
                        "ratingKey": "103",
                        "positionKey": "1:home:103",
                        "resumeMs": 0,
                        "type": "episode",
                        "title": "The return",
                        "show": "Harbor Lights",
                        "season": 2,
                        "episode": 3,
                    },
                ],
            }
            plan["cursor"] = state.native_resume.get(value["setId"], 0)
            state.native_sessions[ident] = plan
            call["sessionId"] = ident
            if route != path:
                state.used_tickets.add(value["ticket"])
            handler.respond(json.dumps(plan), "application/json")
            return True
    ident = path.split("/")[4]
    plan = state.native_sessions.get(ident)
    if not plan or handler.headers.get("X-Native-Session-Key") != "fixture-session-key":
        handler.respond(
            json.dumps({"error": "Native session authorization failed"}),
            "application/json",
            403,
        )
        return True
    if path.endswith("/continue"):
        if plan["cursor"] == len(plan["items"]):
            handler.respond(json.dumps({"complete": True}), "application/json")
            return True
        handler.respond(
            json.dumps({"error": "The current lineup has not finished"}),
            "application/json",
            409,
        )
        return True
    if path.endswith("/events"):
        if any(e["id"] == value["id"] for e in state.native_events):
            handler.respond(
                json.dumps({"ok": True, "duplicate": True, "cursor": plan["cursor"]}),
                "application/json",
            )
            return True
        if value["sequence"] <= plan["sequence"] or value["index"] != plan["cursor"]:
            handler.respond(
                json.dumps({"error": "Stale or out-of-order event"}),
                "application/json",
                409,
            )
            return True
        state.native_events.append(dict(value, setId=plan["setId"], sessionId=ident))
        plan["sequence"] = value["sequence"]
        if value["state"] in ("ended", "skip", "section-end"):
            plan["cursor"] += 1
        state.native_resume[plan["setId"]] = (
            plan["cursor"] if plan["cursor"] < len(plan["items"]) else 0
        )
        handler.respond(json.dumps({"ok": True, "cursor": plan["cursor"]}), "application/json")
        return True
    return False

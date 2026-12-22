"""The plex.tv routes under /api/v2: device-link PINs, the Plex Home's users, and each user's
server list.
"""

import json
import time
from urllib.parse import parse_qs

import fixture_state as state
from fixture_media import ACCOUNT_PROFILE

users = [
    {
        "id": 1,
        "uuid": "ada",
        "title": "Ada",
        "protected": False,
        "admin": True,
        "thumb": "/avatars/ada.jpg",
    },
    {"id": 2, "uuid": "grace", "title": "Grace", "protected": False, "thumb": "/avatars/grace.jpg"},
    {
        "id": 3,
        "uuid": "morgan",
        "title": "Morgan",
        "protected": True,
        "thumb": "/avatars/nadia.jpg",
    },
]


def post(handler, path, body):
    """Returns True when it answered."""
    if path == "/api/v2/pins":
        if state.cloud_offline:
            handler.respond("{}", "application/json", 503)
            return True
        assert parse_qs(body).get("strong") == ["false"]
        state.next_pin += 1
        lifetime = 1 if state.expire_next else 900
        state.expire_next = False
        pin = {
            "id": state.next_pin,
            "code": "ABCD",
            "expiresIn": lifetime,
            "client": handler.headers.get("X-Plex-Client-Identifier"),
            "claimed": False,
            "created": time.monotonic(),
        }
        state.pins[state.next_pin] = pin
        handler.respond(
            json.dumps({k: pin[k] for k in ["id", "code", "expiresIn"]}), "application/json"
        )
        return True
    if path.startswith("/api/v2/home/users/") and path.endswith("/switch"):
        if state.cloud_offline:
            handler.respond("{}", "application/json", 503)
            return True
        if handler.headers.get("X-Plex-Token") != "fixture-root":
            handler.respond("{}", "application/json", 401)
            return True
        user = path.split("/")[-2]
        if user == "morgan" and parse_qs(body).get("pin") != ["2468"]:
            handler.respond("{}", "application/json", 401)
            return True
        if user not in ["ada", "grace", "morgan"]:
            handler.respond("{}", "application/json", 404)
            return True
        handler.respond(json.dumps({"authToken": "fixture-user-" + user}), "application/json")
        return True
    return False


def get(handler, path):
    """Returns True when it answered."""
    if path.startswith("/api/v2/"):
        if state.cloud_offline:
            handler.respond("{}", "application/json", 503)
            return True
        token = handler.headers.get("X-Plex-Token", "")
        if path.startswith("/api/v2/pins/"):
            pin = state.pins.get(int(path.split("/")[-1]))
            if not pin or time.monotonic() - pin["created"] > pin["expiresIn"]:
                handler.respond("{}", "application/json", 410)
                return True
            if handler.headers.get("X-Plex-Client-Identifier") != pin["client"]:
                handler.respond("{}", "application/json", 403)
                return True
            handler.respond(
                json.dumps({"authToken": "fixture-root" if pin["claimed"] else None}),
                "application/json",
            )
            return True
        if path == "/api/v2/user" and token == "fixture-root":
            handler.respond(
                json.dumps({"title": "Ada", "id": 1, "profile": ACCOUNT_PROFILE}),
                "application/json",
            )
            return True
        if path == "/api/v2/user" and token.startswith("fixture-user-"):
            handler.respond(
                json.dumps(
                    {
                        "title": token.removeprefix("fixture-user-").title(),
                        "profile": ACCOUNT_PROFILE,
                    }
                ),
                "application/json",
            )
            return True
        if path == "/api/v2/home/users" and token == "fixture-root":
            handler.respond(json.dumps({"users": users}), "application/json")
            return True
        if path == "/api/v2/resources" and token.startswith("fixture-user-"):
            user = token.removeprefix("fixture-user-")
            handler.respond(
                json.dumps(
                    [
                        {
                            "name": "Demo Cinema",
                            "clientIdentifier": "fixture-server",
                            "provides": "server",
                            "accessToken": "fixture-" + user,
                            "connections": [
                                {
                                    "uri": "http://203.0.113.5:32400",
                                    "local": False,
                                    "relay": False,
                                },
                                {
                                    "uri": "https://relay.example.com",
                                    "local": False,
                                    "relay": True,
                                },
                                {"uri": "http://10.0.2.2:9010", "local": True, "relay": False},
                            ],
                        }
                    ]
                ),
                "application/json",
            )
            return True
        handler.respond("{}", "application/json", 401)
        return True
    return False

"""The watch history of GET /api/native/history. Invented data."""

import time


def history(days):
    now = int(time.time() * 1000)
    hour = 3600000

    def item(
        set_id,
        entry,
        key,
        title,
        show,
        season,
        episode,
        kind,
        start,
        end,
        state,
        position,
        duration,
        source="native-tv",
        approximate=False,
    ):
        return {
            "setId": set_id,
            "entryKey": entry,
            "ratingKey": str(key),
            "plexServer": None,
            "title": title,
            "show": show,
            "season": season,
            "episode": episode,
            "type": kind,
            "startedAt": start,
            "endedAt": end,
            "state": state,
            "positionMs": position,
            "durationMs": duration,
            "source": source,
            "isTimeApproximate": approximate,
        }

    queues = [
        {
            "setId": "ada-watch",
            "title": "Movies & Shows",
            "lastWatchedAt": now - 2 * hour,
            "sittings": [
                {
                    "startedAt": now - 3 * hour,
                    "endedAt": now - 2 * hour,
                    "items": [
                        item(
                            "ada-watch",
                            "orbit-nine-s1",
                            2008,
                            "Old friends",
                            "Orbit Nine",
                            1,
                            8,
                            "episode",
                            now - 3 * hour,
                            now - 3 * hour + 1440000,
                            "finished",
                            1440000,
                            1440000,
                        ),
                        item(
                            "ada-watch",
                            "orbit-nine-s1",
                            102,
                            "The signal",
                            "Orbit Nine",
                            1,
                            9,
                            "episode",
                            now - 3 * hour + 1500000,
                            now - 2 * hour,
                            "partial",
                            893000,
                            1440000,
                        ),
                    ],
                },
                {
                    "startedAt": now - 27 * hour,
                    "endedAt": now - 26 * hour,
                    "items": [
                        item(
                            "ada-watch",
                            "orbit-nine-s1",
                            2006,
                            "The long night",
                            "Orbit Nine",
                            1,
                            6,
                            "episode",
                            now - 27 * hour,
                            now - 27 * hour + 1440000,
                            "finished",
                            1440000,
                            1440000,
                        ),
                        item(
                            "ada-watch",
                            "orbit-nine-s1",
                            2007,
                            "Drift",
                            "Orbit Nine",
                            1,
                            7,
                            "episode",
                            now - 27 * hour + 1500000,
                            now - 26 * hour,
                            "finished",
                            1440000,
                            1440000,
                            "queue-ledger",
                        ),
                    ],
                },
            ],
        },
        {
            "setId": "friends-watch",
            "title": "Movies & Shows · 2",
            "lastWatchedAt": now - 50 * hour,
            "sittings": [
                {
                    "startedAt": now - 52 * hour,
                    "endedAt": now - 50 * hour,
                    "items": [
                        item(
                            "friends-watch",
                            "friday-films",
                            303,
                            "Paper Moons",
                            None,
                            None,
                            None,
                            "movie",
                            now - 52 * hour,
                            now - 50 * hour,
                            "finished",
                            6720000,
                            6720000,
                            approximate=True,
                        )
                    ],
                }
            ],
        },
    ]
    since = now - days * 86400000
    for queue in queues:
        queue["sittings"] = [x for x in queue["sittings"] if x["startedAt"] >= since]
    return {
        "profile": {"uuid": "ada", "name": "Ada"},
        "sittingGapMinutes": 75,
        "since": since,
        "queues": [q for q in queues if q["sittings"]],
    }

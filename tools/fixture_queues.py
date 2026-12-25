"""The full queues of QueuePilot's /api/native routes, as the switches and watched marks leave
them. Invented data.
"""

import fixture_state as state
from fixture_catalog import FILMS


# The full queue, history and watched-mark routes (QueuePilot's /api/native). Invented queues:
# an episode queue (list layout), a movie queue (grid layout) and a Rules queue (lineup only).
def _episode(
    position,
    key,
    show,
    season,
    episode,
    title,
    state="unwatched",
    offset=0,
    lineup=None,
    next_=False,
    owned=True,
    special=False,
    duration=1440000,
):
    return {
        "position": position,
        "ratingKey": str(key),
        "serverId": "fixture-server",
        "plexServer": None,
        "title": title,
        "type": "episode",
        "show": show,
        "season": season,
        "episode": episode,
        "isSpecial": special,
        "durationMs": duration,
        "state": state,
        "offsetMs": offset,
        "section": None,
        "lineupIndex": lineup,
        "isNext": next_,
        "canMarkWatched": owned,
        "artwork": {
            "thumb": "/art/poster.jpg",
            "parentThumb": None,
            "grandparentThumb": "/art/poster.jpg",
            "art": None,
        },
    }


def _film(
    position, key, state="unwatched", offset=0, lineup=None, next_=False, owned=True, section=None
):
    title = next(t for k, t, _ in FILMS if k == key)
    return {
        "position": position,
        "ratingKey": str(key),
        "serverId": "fixture-server",
        "plexServer": None,
        "title": title,
        "type": "movie",
        "show": None,
        "season": None,
        "episode": None,
        "isSpecial": False,
        "durationMs": 6720000,
        "state": state,
        "offsetMs": offset,
        "section": section,
        "lineupIndex": lineup,
        "isNext": next_,
        "canMarkWatched": owned,
        "artwork": {
            "thumb": "/art/poster.jpg",
            "parentThumb": None,
            "grandparentThumb": None,
            "art": None,
        },
    }


def _entry(key, title, kind, history, items, lane="pool"):
    return {
        "entryKey": key,
        "title": title,
        "type": kind,
        "lane": lane,
        "watchHistory": history,
        "isShuffled": False,
        "isUnresolved": False,
        "items": items,
    }


def full_queues():
    wild = _film(9, 312, section={"startMs": 2470000, "endMs": 3510000})
    wild.update(title="The river crossing", durationMs=3600000)
    return {
        "ada-watch": {
            "setId": "ada-watch",
            "kind": "picks",
            "layout": "list",
            "isWholeQueue": True,
            "isLineupShuffled": False,
            "lineup": {"count": 4, "endPosition": 6},
            "isTruncated": False,
            "entries": [
                _entry(
                    "orbit-nine-s1",
                    "Orbit Nine · Season 1",
                    "show",
                    "queue",
                    [
                        _episode(0, 2006, "Orbit Nine", 1, 6, "The long night", "watched"),
                        _episode(1, 2007, "Orbit Nine", 1, 7, "Drift", "watched"),
                        _episode(2, 2008, "Orbit Nine", 1, 8, "Old friends", "watched"),
                        _episode(
                            3, 102, "Orbit Nine", 1, 9, "The signal", "in_progress", 840000, 0, True
                        ),
                        _episode(
                            4,
                            2100,
                            "Orbit Nine",
                            0,
                            1,
                            "A day between stars",
                            lineup=1,
                            special=True,
                            duration=1080000,
                        ),
                        _episode(5, 2010, "Orbit Nine", 1, 10, "Beyond the orbit", lineup=2),
                    ],
                ),
                _entry(
                    "harbor-lights-s2",
                    "Harbor Lights · Season 2",
                    "show",
                    "provider",
                    [
                        _episode(
                            6,
                            103,
                            "Harbor Lights",
                            2,
                            3,
                            "The return",
                            lineup=3,
                            owned=False,
                            duration=2760000,
                        ),
                        _episode(
                            7,
                            2204,
                            "Harbor Lights",
                            2,
                            4,
                            "Fog warning",
                            owned=False,
                            duration=2760000,
                        ),
                        _episode(
                            8,
                            2205,
                            "Harbor Lights",
                            2,
                            5,
                            "Lights out",
                            owned=False,
                            duration=2760000,
                        ),
                    ],
                ),
                _entry(
                    "wild-current", "Wild Current · The river crossing", "movie", "queue", [wild]
                ),
            ],
        },
        "friends-watch": {
            "setId": "friends-watch",
            "kind": "picks",
            "layout": "grid",
            "isWholeQueue": True,
            "isLineupShuffled": False,
            "lineup": {"count": 2, "endPosition": 3},
            "isTruncated": False,
            "entries": [
                _entry(
                    "friday-films",
                    "Collection: Friday Night Films Collection",
                    "collection",
                    "queue",
                    [
                        _film(0, 303, "watched"),
                        _film(1, 304, "watched"),
                        _film(2, 302, "in_progress", 4440000, 0, True),
                        _film(3, 305, lineup=1),
                    ],
                ),
                # Seven one-film entries. One poster per row was the defect: each one-item entry drew
                # its own heading and its own row. They must share rows with each other now.
                *[
                    _entry(
                        f"lantern-{k}",
                        "Lantern Pictures · " + next(t for f, t, _ in FILMS if f == k),
                        "movie",
                        "queue",
                        [_film(4 + i, k)],
                    )
                    for i, k in enumerate([306, 307, 308, 309, 310, 311, 301])
                ],
            ],
        },
        "movies-grace": {
            "setId": "movies-grace",
            "kind": "picks",
            "layout": "grid",
            "isWholeQueue": True,
            "isLineupShuffled": False,
            "lineup": {"count": 4, "endPosition": 3},
            "isTruncated": False,
            "entries": [
                _entry(
                    f"grace-{k}",
                    "Grace picks · " + next(t for f, t, _ in FILMS if f == k),
                    "movie",
                    "queue",
                    [_film(i, k, lineup=i, next_=i == 0)],
                )
                for i, k in enumerate([302, 303, 304, 305])
            ],
        },
        "movies-family": {
            "setId": "movies-family",
            "kind": "picks",
            "layout": "grid",
            "isWholeQueue": True,
            "isLineupShuffled": False,
            "lineup": {"count": 1, "endPosition": 0},
            "isTruncated": False,
            "entries": [
                _entry(
                    f"family-{k}",
                    "Family night · " + next(t for f, t, _ in FILMS if f == k),
                    "movie",
                    "queue",
                    [_film(i, k, lineup=0 if i == 0 else None, next_=i == 0)],
                )
                for i, k in enumerate([306, 307, 308])
            ],
        },
        "movies-ada": {
            "setId": "movies-ada",
            "kind": "rules",
            "layout": "grid",
            "isWholeQueue": False,
            "isLineupShuffled": True,
            "lineup": {"count": 3, "endPosition": 2},
            "isTruncated": False,
            "entries": [
                _entry(
                    None,
                    "Movies",
                    "lineup",
                    "provider",
                    [
                        _film(0, 307, lineup=0, next_=True, owned=False),
                        _film(1, 308, lineup=1, owned=False),
                        _film(2, 309, lineup=2, owned=False),
                    ],
                )
            ],
        },
    }


SHUFFLED_LINEUP = {"103": 0, "102": 1, "2204": 2, "2100": 3, "2010": 4}


LONG_NEXT_TITLE = "The signal that kept returning across the long dark between the outer stations"


def full_queue(set_id):
    full = full_queues().get(set_id)
    if not full:
        return None
    if set_id in state.shuffled:
        full.update(isLineupShuffled=True)
    for entry in full["entries"]:
        for item in entry["items"]:
            if set_id in state.shuffled:
                item.update(
                    lineupIndex=SHUFFLED_LINEUP.get(item["ratingKey"]),
                    isNext=item["ratingKey"] == "103",
                )
            if set_id in state.long_next and item.get("isNext"):
                item.update(title=LONG_NEXT_TITLE)
            mark = state.queue_marks.get((set_id, item["ratingKey"]))
            if mark is not None:
                item.update(state="watched" if mark else "unwatched", offsetMs=0)
            # The engine leaves a watched item out of the lineup, so a mark takes it out here too.
            if mark:
                item.update(lineupIndex=None, isNext=False)
    # The lineup's count and end follow the items still in it.
    items = [i for e in full["entries"] for i in e["items"] if i["lineupIndex"] is not None]
    full["lineup"] = {
        "count": len(items),
        "endPosition": max((i["position"] for i in items), default=None),
    }
    return full

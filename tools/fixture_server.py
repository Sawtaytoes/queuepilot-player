#!/usr/bin/env python3
"""Local Plex-shaped fixture. All identities and tokens are invented."""

import contextlib
import json
import os
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

import fixture_connections
import fixture_guide
from fixture_library import (
    ARCHIVE,
    DEMOS,
    FOLDERS,
    SECTION_SHOWS,
    film_xml,
    first_character,
    new_episodes_xml,
    show_xml,
    sorted_items,
)

ROOT = Path(os.environ.get("FIXTURE_ROOT", "/fixtures"))
requests = []
offline = False
cloud_offline = False
pins = {}
next_pin = 0
expire_next = False
native_events = []
# The conversion decision answers only while this is set: _hold_decision clears it and
# _release_decision sets it, so a check can act while the decision is outstanding.
decision_gate = threading.Event()
decision_gate.set()
# Held, a correct PIN's answer waits (POST /_hold_unlock) until /_release_unlock or /_online.
unlock_gate = threading.Event()
unlock_gate.set()
# Held, the next session request's answer waits (POST /_hold_next_session) until /_release_session.
held_session = {"is_next": False, "lock": threading.Lock()}
session_gate = threading.Event()
session_gate.set()
native_sessions = {}
# Like the engine, a new session for a queue starts where its previous session stopped.
native_resume = {}
SHOW_FIELDS = {
    "102": 'grandparentTitle="Orbit Nine" parentIndex="1" parentTitle="Season 1" grandparentThumb="/art/show-orbit.jpg"',
    "103": 'grandparentTitle="Harbor Lights" parentIndex="2" parentTitle="Season 2" grandparentThumb="/art/show-harbor.jpg"',
}
native_offline = False
# Seconds a new queue session waits before it answers: a slow server, for remote_start_smoke.py.
session_delay = {"seconds": 0}
# A QueuePilot server from before card starts in the TV app: it has no /api/native/remote-starts.
remote_route = {"is_missing": False}
# The start tickets that already started a session.
used_tickets = set()
session_lock = threading.Lock()
video_fixture = "sample.mp4"
# The video's pace in bits per second, or 0 for full speed: POST /_video_kbps/<n>.
video_bps = 0
markers = False
# Plex's stream metadata for tracks.mkv: '' (none sent), 'selected' (Plex marks Commentary and
# Signs and songs), 'external' (Plex marks a subtitle file beside the media), or 'account' (Plex
# marks nothing, so the account's language settings decide).
plex_tracks = ""
# What Plex marks selected; PUT /library/parts/1102 changes it, as the real server does.
stream_choice = {}
stream_saves = []
# The account's plex.tv language settings: English audio when available, English subtitles
# whenever the audio is in another language.
ACCOUNT_PROFILE = {
    "autoSelectAudio": True,
    "defaultAudioLanguage": "en",
    "defaultSubtitleLanguage": "en",
    "autoSelectSubtitle": 1,
}
# Each queue profile's plex.tv language settings, as the QueuePilot server sends them with a plan.
# Grace's audio language is Japanese, so Japanese audio needs only her forced English subtitles.
PROFILE_LANGUAGES = {
    "Ada": ACCOUNT_PROFILE,
    "Grace": {
        "autoSelectAudio": True,
        "defaultAudioLanguage": "ja",
        "defaultSubtitleLanguage": "en",
        "autoSelectSubtitle": 1,
    },
}
STREAM_CHOICES = {
    "selected": {"audio": 9002, "subtitle": 9004},
    "external": {"audio": 9001, "subtitle": 9005},
    "account": {},
}
EXTERNAL_SRT = "1\n00:00:00,000 --> 00:00:29,000\nSidecar line\n"
# Chapters for the 30-second clip, each with a chapter image.
CHAPTERS = "".join(
    f'<Chapter id="{80 + i}" index="{i + 1}" tag="{tag}" startTimeOffset="{start}" endTimeOffset="{end}" thumb="/library/media/1102/chapterImages/{i + 1}"/>'
    for i, (tag, start, end) in enumerate(
        [("Opening", 0, 10000), ("The relay", 10000, 20000), ("Closing", 20000, 30000)]
    )
)
# The universal transcoder refuses with a 2000-series code, as Plex does when conversion is off.
conversion_refused = False
CONVERSION = "/video/:/transcode/universal"


def plex_media():
    """The episode's Media element: plain for sample.mp4, with Plex streams for tracks.mkv, a WMV
    file's facts for unplayable.wmv, and TrueHD audio for unsupported-audio.mkv."""
    if video_fixture == "unsupported-audio.mkv":
        return '<Media container="mkv" videoCodec="h264" audioCodec="truehd"><Part id="1102" container="mkv" key="/video/sample.mp4"/></Media>'
    if video_fixture == "unplayable.wmv":
        return '<Media container="asf" videoCodec="wmv2" audioCodec="wmav2"><Part id="1102" container="asf" key="/video/sample.mp4"/></Media>'
    if not plex_tracks:
        return '<Media><Part id="1102" indexes="sd" key="/video/sample.mp4"/></Media>'

    def sel(kind, ident):
        return ' selected="1"' if stream_choice.get(kind) == ident else ""

    streams = (
        '<Stream id="9000" streamType="1" index="0" codec="h264" frameRate="30.000"/>'
        f'<Stream id="9001" streamType="2" index="1" codec="aac" languageCode="jpn" title="Original stereo" default="1"{sel("audio", 9001)}/>'
        f'<Stream id="9002" streamType="2" index="2" codec="aac" languageCode="jpn" title="Commentary"{sel("audio", 9002)}/>'
        f'<Stream id="9003" streamType="3" index="3" codec="srt" languageCode="eng" title="Full subtitles"{sel("subtitle", 9003)}/>'
        f'<Stream id="9004" streamType="3" index="4" codec="srt" languageCode="eng" title="Signs and songs" forced="1"{sel("subtitle", 9004)}/>'
    )
    if plex_tracks == "external":
        streams += f'<Stream id="9005" streamType="3" codec="srt" languageCode="eng" title="Sidecar" key="/library/streams/9005"{sel("subtitle", 9005)}/>'
    return f'<Media container="mkv" videoCodec="h264" audioCodec="aac"><Part id="1102" indexes="sd" container="mkv" key="/video/sample.mp4">{streams}</Part></Media>'


# Invented films. One has a long title and summary, so the details screen must clamp both;
# twelve fill several rows, so a smaller Display size visibly gains columns.
LONG_TITLE = "The Extraordinarily Long Voyage of the Lantern Keeper and the Seven Lighthouses Beyond the Northern Sea, Told in Twelve Winters by the Last Keeper of the Northern Light and Her Crew of Two, and of the Ice That Came After"
LONG_SUMMARY = " ".join(
    [
        "A retired lantern keeper sails north to relight seven lighthouses that went dark in the same winter."
    ]
    * 9
    + ["The final lighthouse waits beyond the ice."]
)
FILMS = [
    (301, LONG_TITLE, LONG_SUMMARY),
    (302, "Glass City", "A courier crosses a city built from glass."),
] + [
    (300 + i, t, "An invented film for the browsing fixture.")
    for i, t in enumerate(
        [
            "Paper Moons",
            "The Quiet Orchard",
            "Signal Fire",
            "North of Tomorrow",
            "Salt and Copper",
            "Small Hours",
            "Kite Season",
            "The Lantern Road",
            "Low Tide",
            "Blue Hour",
        ],
        3,
    )
]
# Full metadata for one film, as /library/metadata/<key> returns it: the facts, genres and
# credits the title screen shows, and a resume point partway through.
GLASS_CITY = (
    '<MediaContainer><Video ratingKey="302" type="movie" title="Glass City" librarySectionID="2" art="/art/backdrop.jpg" year="2024" contentRating="PG" studio="Lantern Pictures" rating="8.1" audienceRating="7.6" duration="6720000" viewOffset="4440000" summary="A courier crosses a city built from glass." thumb="/art/poster.jpg">'
    '<Media videoResolution="1080" audioChannels="6"><Part id="1302" key="/video/sample.mp4"/></Media>'
    '<Genre tag="Drama"/><Genre tag="Mystery"/><Director tag="Ines Cole"/><Writer tag="Theo Marsh"/>'
    '<Role tag="Mara Quill" role="The courier" thumb="/art/nadia.jpg"/><Role tag="Omar Reed" role="The glazier" thumb="/art/omar.jpg"/>'
    # Glass City is in two collections, so Go to collection asks which one.
    '<Collection id="71" filter="collection=71" tag="Glass Saga"/><Collection id="73" filter="collection=73" tag="City Stories"/></Video></MediaContainer>'
)


# Extras of several kinds, listed out of order, as /library/metadata/<key>/extras returns them.
# Each plays the 30-second clip; none of them may be scrobbled or reported.
def extra_xml(key, extra_type, subtype, title):
    return f'<Video ratingKey="{key}" key="/library/metadata/{key}" type="clip" extraType="{extra_type}" subtype="{subtype}" title="{title}" duration="30000" thumb="/art/poster.jpg"><Media><Part id="1{key}" key="/video/sample.mp4"/></Media></Video>'


EXTRAS = {
    "302": [
        ("3027", "12", "other", "Gag reel"),
        ("3021", "1", "trailer", "Teaser"),
        ("3023", "5", "behindTheScenes", "Building the glass city"),
        ("3022", "1", "trailer", "Official trailer"),
        ("3024", "2", "deleted", "The alley chase"),
        ("3025", "10", "featurette", "On glass"),
        ("3026", "3", "interview", "Ines Cole on light"),
        ("3028", "1", "trailer", "Official trailer"),
    ],
    "303": [("3031", "10", "featurette", "Making paper moons")],
    "100": [("1001", "1", "trailer", "Orbit Nine trailer")],
}
# Collections: two hold Glass City; Orbit Nine is in one, which opens directly.
COLLECTIONS = {
    "1": [("803", "Relay Station Tales", ["100"])],
    "2": [("801", "Glass Saga", ["302", "304"]), ("802", "City Stories", ["305", "302", "303"])],
}
# Watched marks each profile set on a show or season through /:/scrobble and /:/unscrobble,
# by (token, ratingKey), so one profile's marks never show for another.
watched_marks = {}
# A check turns extras off to see a title without any; /_online turns them back on.
hide_extras = False


# Seek thumbnails for the 30-second clip: a Roku BIF with a frame every five seconds. Each
# frame is a different fixture JPEG, so the preview shows which frame was chosen.
def bif():
    import struct

    names = ["low", "nadia", "omar", "ada", "grace", "low", "nadia"]
    frames = [(ROOT / (n + ".jpg")).read_bytes() for n in names]
    header = (
        bytes([0x89, 0x42, 0x49, 0x46, 0x0D, 0x0A, 0x1A, 0x0A])
        + struct.pack("<III", 0, len(frames), 5000)
        + bytes(44)
    )
    offset = 64 + (len(frames) + 1) * 8
    index = b""
    for i, frame in enumerate(frames):
        index += struct.pack("<II", i, offset)
        offset += len(frame)
    index += struct.pack("<II", 0xFFFFFFFF, offset)
    return header + index + b"".join(frames)


def films():
    from xml.sax.saxutils import quoteattr

    return (
        "<MediaContainer>"
        + "".join(
            f'<Video ratingKey="{key}" type="movie" title={quoteattr(title)} summary={quoteattr(summary)} year="2024" thumb="/art/poster.jpg"/>'
            for key, title, summary in FILMS
        )
        + "</MediaContainer>"
    )


def section_items(section):
    if section == "1":
        return SECTION_SHOWS, show_xml
    if section == "2":
        return [
            {"key": str(k), "title": t, "summary": d, "addedAt": 1700000000 + k * 1000}
            for k, t, d in FILMS
        ], film_xml
    if section == "4":
        return DEMOS, film_xml
    return ARCHIVE, film_xml


def section_page(section, query):
    """A section listing honoring sort, X-Plex-Container-Start and -Size, with totalSize."""
    items, xml = section_items(section)
    ordered = sorted_items(items, query.get("sort", [""])[0])
    start = int(query.get("X-Plex-Container-Start", ["0"])[0])
    size = int(query.get("X-Plex-Container-Size", [str(len(ordered))])[0])
    page = ordered[start : start + size]
    return (
        f'<MediaContainer size="{len(page)}" totalSize="{len(ordered)}" offset="{start}">'
        + "".join(xml(f) for f in page)
        + "</MediaContainer>"
    )


def first_characters(section):
    items, _ = section_items(section)
    counts = {}
    for f in items:
        counts[first_character(f["title"])] = counts.get(first_character(f["title"]), 0) + 1
    keys = sorted(counts, key=lambda c: (c != "#", c))
    return (
        "<MediaContainer>"
        + "".join(f'<Directory key="{c}" title="{c}" size="{counts[c]}"/>' for c in keys)
        + "</MediaContainer>"
    )


EPISODES = [
    ("102", "The signal", "100", SHOW_FIELDS["102"], "9"),
    ("103", "The return", "200", SHOW_FIELDS["103"], "3"),
]


def search_hubs(query, section):
    """Plex's /hubs/search: the matching titles grouped into Movie, Show and Episode hubs."""
    q = query.casefold()
    sections = [section] if section else ["1", "2", "3", "4"]
    movies = [
        f
        for s in sections
        if s in ("2", "3", "4")
        for f in section_items(s)[0]
        if q in f["title"].casefold()
    ]
    shows = [f for f in SECTION_SHOWS if "1" in sections and q in f["title"].casefold()]
    episodes = [e for e in EPISODES if "1" in sections and q in e[1].casefold()]
    hubs = ""
    if movies:
        hubs += (
            f'<Hub type="movie" hubIdentifier="movie" title="Movies" size="{len(movies)}">'
            + "".join(film_xml(f) for f in movies[:30])
            + "</Hub>"
        )
    if shows:
        hubs += (
            f'<Hub type="show" hubIdentifier="show" title="Shows" size="{len(shows)}">'
            + "".join(show_xml(f) for f in shows)
            + "</Hub>"
        )
    if episodes:
        hubs += (
            f'<Hub type="episode" hubIdentifier="episode" title="Episodes" size="{len(episodes)}">'
            + "".join(
                f'<Video ratingKey="{k}" grandparentRatingKey="{show}" type="episode" index="{index}" title="{t}" thumb="/art/poster.jpg" {fields}/>'
                for k, t, show, fields, index in episodes
            )
            + "</Hub>"
        )
    return "<MediaContainer>" + hubs + "</MediaContainer>"


# Titles a queue may hold, for the native add-to-queue route: movies and shows only.
def addable_title(key):
    if key in ("100", "200"):
        return "show"
    if key in [str(k) for k, _, _ in FILMS] or any(f["key"] == key for f in ARCHIVE):
        return "movie"
    if key in ("102", "103"):
        return "episode"
    return None


queue_adds = []


def viewed(token, key, total, default):
    """A show's or season's watched count for one profile: all or none after that profile's mark."""
    mark = watched_marks.get((token, key))
    return default if mark is None else total if mark else 0


# Intro, mid-credits and final credits for the 30-second clip, in Plex's millisecond offsets.
MARKERS = '<Marker type="intro" startTimeOffset="6000" endTimeOffset="14000"/><Marker type="credits" startTimeOffset="18000" endTimeOffset="21000"/><Marker type="credits" final="1" startTimeOffset="25000" endTimeOffset="30000"/>'
# Reserved example domain: the guest has no route to it, so only the server transcoder can serve it.
EXTERNAL_PORTRAIT = "https://images.example.com/portraits/omar.jpg"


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
                    "Friday films",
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


queue_marks = {}
# POST /_shuffled_lineup: Ada's episode queue draws a random-order lineup that moves between shows.
shuffled = set()
SHUFFLED_LINEUP = {"103": 0, "102": 1, "2204": 2, "2100": 3, "2010": 4}
# POST /_long_next_title: the next item of Ada's episode queue has a title too long for Continue.
long_next = set()
LONG_TITLE = "The signal that kept returning across the long dark between the outer stations"
native_starts = []
history_requests = []


def full_queue(set_id):
    full = full_queues().get(set_id)
    if not full:
        return None
    if set_id in shuffled:
        full.update(isLineupShuffled=True)
    for entry in full["entries"]:
        for item in entry["items"]:
            if set_id in shuffled:
                item.update(
                    lineupIndex=SHUFFLED_LINEUP.get(item["ratingKey"]),
                    isNext=item["ratingKey"] == "103",
                )
            if set_id in long_next and item.get("isNext"):
                item.update(title=LONG_TITLE)
            mark = queue_marks.get((set_id, item["ratingKey"]))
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
unlocks = {}
unlock_state = {"wrong": 0, "until": 0.0}
native_calls = []


def is_unlocked(handler):
    token = handler.headers.get("X-QueuePilot-Unlock", "")
    return bool(token) and unlocks.get(token) == handler.headers.get("X-QueuePilot-Device", "")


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
    native_calls.append(call)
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


class Handler(fixture_connections.Connections, BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def respond(self, data, mime="application/xml", code=200):
        if isinstance(data, str):
            data = data.encode()
        self.send_response(code)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        global \
            offline, \
            cloud_offline, \
            next_pin, \
            expire_next, \
            native_offline, \
            video_fixture, \
            markers, \
            plex_tracks, \
            stream_choice, \
            conversion_refused, \
            hide_extras, \
            video_bps
        path = urlparse(self.path).path
        # Read first, so a kept connection's next request never starts inside this one's body.
        body = self.rfile.read(int(self.headers.get("Content-Length", "0"))).decode()
        if path == "/_offline":
            offline = True
            self.respond("ok")
            return
        if path == "/_ass":
            video_fixture = "styled.mkv"
            self.respond("ok")
            return
        if path.startswith("/_video_kbps/"):
            video_bps = int(path.rsplit("/", 1)[1]) * 1000
            self.respond("ok")
            return
        if path == "/_tracks":
            video_fixture = "tracks.mkv"
            self.respond("ok")
            return
        if path == "/_unnamed_tracks":
            video_fixture = "tracks.mp4"
            self.respond("ok")
            return
        if path == "/_markers":
            markers = True
            self.respond("ok")
            return
        if path == "/_unplayable":
            video_fixture = "unplayable.wmv"
            self.respond("ok")
            return
        # A file Media3 opens whose audio this TV can't decode: the video alone can be ready.
        if path == "/_unsupported_audio":
            video_fixture = "unsupported-audio.mkv"
            self.respond("ok")
            return
        if path == "/_hold_decision":
            decision_gate.clear()
            self.respond("ok")
            return
        if path == "/_release_decision":
            decision_gate.set()
            self.respond("ok")
            return
        if path == "/_hold_next_session":
            held_session["is_next"] = True
            session_gate.clear()
            self.respond("ok")
            return
        if path == "/_release_session":
            held_session["is_next"] = False
            session_gate.set()
            self.respond("ok")
            return
        if path in ("/_hold_unlock", "/_release_unlock"):
            (unlock_gate.clear() if path == "/_hold_unlock" else unlock_gate.set())
            self.respond("ok")
            return
        if path == "/_conversion_refused":
            conversion_refused = True
            self.respond("ok")
            return
        if path.startswith("/_plex_tracks/"):
            plex_tracks = path.split("/")[-1]
            stream_choice = dict(STREAM_CHOICES[plex_tracks])
            video_fixture = "tracks.mkv"
            stream_saves.clear()
            self.respond("ok")
            return
        if path == "/_online":
            fixture_connections.disarm()
            decision_gate.set()
            unlock_gate.set()
            session_gate.set()
            held_session["is_next"] = False
            conversion_refused = False
            plex_tracks = ""
            stream_choice.clear()
            video_fixture = "sample.mp4"
            video_bps = 0
            markers = False
            offline = False
            cloud_offline = False
            native_offline = False
            watched_marks.clear()
            hide_extras = False
            fixture_guide.reset()
            self.respond("ok")
            return
        if path == "/_no_extras":
            hide_extras = True
            self.respond("ok")
            return
        if fixture_guide.post(self, path):
            return
        if path == "/_shuffled_lineup":
            shuffled.add("ada-watch")
            self.respond("ok")
            return
        if path == "/_long_next_title":
            long_next.add("ada-watch")
            self.respond("ok")
            return
        if path == "/_native_reset":
            fixture_connections.disarm(forget=True)
            shuffled.clear()
            long_next.clear()
            native_events.clear()
            native_sessions.clear()
            native_resume.clear()
            queue_marks.clear()
            native_starts.clear()
            history_requests.clear()
            queue_adds.clear()
            unlocks.clear()
            native_calls.clear()
            unlock_state.update(wrong=0, until=0.0)
            session_delay["seconds"] = 0
            remote_route["is_missing"] = False
            used_tickets.clear()
            fixture_guide.reset()
            self.respond("ok")
            return
        if path == "/_close_kept_session":
            fixture_connections.arm()
            self.respond("ok")
            return
        if path == "/_no_remote_starts":
            remote_route["is_missing"] = True
            self.respond("ok")
            return
        if path.startswith("/_session_delay/"):
            session_delay["seconds"] = float(path.split("/")[-1])
            self.respond("ok")
            return
        if path == "/_unlock_reset":
            unlocks.clear()
            unlock_state.update(wrong=0, until=0.0)
            self.respond("ok")
            return
        if path == "/_native_offline":
            native_offline = True
            self.respond("ok")
            return
        if path == "/_cloud_offline":
            cloud_offline = True
            self.respond("ok")
            return
        if path == "/_expire_next":
            expire_next = True
            self.respond("ok")
            return
        if path == "/_claim":
            if pins:
                pins[max(pins)]["claimed"] = True
            self.respond("ok")
            return
        if path.startswith("/api/native/"):
            if native_offline:
                self.respond(
                    json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503
                )
                return
            if path in ("/api/native/sessions", "/api/native/remote-starts") and self.drops_kept(
                path
            ):
                return
            value = json.loads(body or "{}")
            # A card's start: the same session, on its own route, with the server's ticket.
            route = path
            # As an older QueuePilot server answers an unknown route: plain text, not JSON.
            if path == "/api/native/remote-starts" and remote_route["is_missing"]:
                self.respond("404 Not Found", "text/plain", 404)
                return
            if path == "/api/native/remote-starts":
                path = "/api/native/sessions"
            # The hold goes to the first session request, marked on its call before the call is listed.
            with held_session["lock"]:
                is_held = path == "/api/native/sessions" and held_session["is_next"]
                held_session["is_next"] = held_session["is_next"] and not is_held
            call = note_call(
                self,
                path,
                value.get("setId") if isinstance(value, dict) else None,
                value.get("ticket") if route != path else None,
                is_held,
                value.get("onScreen") if route != path else None,
            )
            if path == "/api/native/unlock":
                if not is_native_profile(self):
                    self.respond(
                        json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                        "application/json",
                        403,
                    )
                    return
                device = self.headers.get("X-QueuePilot-Device", "")
                if len(device) < 8:
                    self.respond(
                        json.dumps({"error": "Send X-QueuePilot-Device with this TV's identifier"}),
                        "application/json",
                        400,
                    )
                    return
                now = time.monotonic()
                if now < unlock_state["until"]:
                    self.respond(
                        json.dumps(
                            {
                                "error": "Too many wrong PINs. Wait, then try again.",
                                "retryAfterSeconds": int(unlock_state["until"] - now) + 1,
                            }
                        ),
                        "application/json",
                        429,
                    )
                    return
                if value.get("pin") != TV_PIN:
                    unlock_state["wrong"] += 1
                    if unlock_state["wrong"] >= 5:
                        unlock_state.update(wrong=0, until=now + 60)
                        self.respond(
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
                    left = 5 - unlock_state["wrong"]
                    self.respond(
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
                unlock_gate.wait(60)
                unlock_state["wrong"] = 0
                token = "fixture-unlock-" + str(len(unlocks) + 1)
                unlocks[token] = device
                self.respond(
                    json.dumps(
                        {"unlockToken": token, "expiresAt": int(time.time() * 1000) + 4 * 3600000}
                    ),
                    "application/json",
                )
                return
            if path.startswith("/api/native/queues/") and path.endswith("/items"):
                if not is_native_profile(self):
                    self.respond(
                        json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                        "application/json",
                        403,
                    )
                    return
                set_id = path.split("/")[4]
                if refuse_locked(self, set_id):
                    return
                if set_id == "movies-ada":
                    self.respond(
                        json.dumps(
                            {
                                "error": "A Rules queue chooses its own titles. Add this to a Picks queue."
                            }
                        ),
                        "application/json",
                        409,
                    )
                    return
                if set_id not in PLAYS_AS:
                    self.respond(json.dumps({"error": "Unknown queue"}), "application/json", 404)
                    return
                key = str(value.get("ratingKey", "")).strip()
                kind = addable_title(key)
                if kind is None:
                    self.respond(
                        json.dumps({"error": "That title is not available to this profile"}),
                        "application/json",
                        404,
                    )
                    return
                if kind == "episode":
                    self.respond(
                        json.dumps({"error": "Only a movie or a show can be added to a queue"}),
                        "application/json",
                        400,
                    )
                    return
                duplicate = any(a["setId"] == set_id and a["ratingKey"] == key for a in queue_adds)
                queue_adds.append(
                    {
                        "setId": set_id,
                        "ratingKey": key,
                        "plexServer": value.get("plexServer"),
                        "added": not duplicate,
                    }
                )
                self.respond(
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
                return
            if path.startswith("/api/native/queues/") and path.endswith("/watched"):
                if not is_native_profile(self):
                    self.respond(
                        json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                        "application/json",
                        403,
                    )
                    return
                set_id = path.split("/")[4]
                if refuse_locked(self, set_id):
                    return
                full = full_queue(set_id)
                if not full:
                    self.respond(json.dumps({"error": "Unknown queue"}), "application/json", 404)
                    return
                entry = next(
                    (e for e in full["entries"] if e["entryKey"] == value.get("entryKey")), None
                )
                if not entry or not any(
                    i["ratingKey"] == value.get("ratingKey") for i in entry["items"]
                ):
                    self.respond(json.dumps({"error": "Unknown item"}), "application/json", 404)
                    return
                if entry["watchHistory"] != "queue":
                    self.respond(
                        json.dumps({"error": "This entry keeps its watched state in Plex"}),
                        "application/json",
                        409,
                    )
                    return
                queue_marks[(set_id, value["ratingKey"])] = bool(value.get("isWatched"))
                self.respond(
                    json.dumps(
                        {
                            "entryKey": value["entryKey"],
                            "ratingKey": value["ratingKey"],
                            "state": "watched" if value.get("isWatched") else "unwatched",
                        }
                    ),
                    "application/json",
                )
                return
            if path == "/api/native/sessions":
                time.sleep(session_delay["seconds"])
                if call["isHeld"]:
                    session_gate.wait(60)
                # One request at a time, so a ticket's check and its session are one step, as the server's claim is.
                with session_lock:
                    # As the server, each ticket starts one session: a second use is refused as a foreign one.
                    if route != path and (
                        value.get("ticket") in (None, FOREIGN_TICKET)
                        or value.get("ticket") in used_tickets
                    ):
                        self.respond(
                            json.dumps(
                                {
                                    "error": "This start came from another QueuePilot server, or it expired. Start the queue again.",
                                    "isForeignStart": True,
                                }
                            ),
                            "application/json",
                            409,
                        )
                        return
                    if not is_native_profile(self):
                        self.respond(
                            json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                            "application/json",
                            403,
                        )
                        return
                    if refuse_locked(self, value.get("setId")):
                        return
                    plays_as = PLAYS_AS.get(value.get("setId"), "Ada")
                    start = value.get("start")
                    if start is not None:
                        full = full_queue(value["setId"])
                        if not full or full["kind"] != "picks":
                            self.respond(
                                json.dumps(
                                    {"error": "Only a Picks queue starts from a chosen item"}
                                ),
                                "application/json",
                                409,
                            )
                            return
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
                            self.respond(
                                json.dumps({"error": "That item is not in this entry"}),
                                "application/json",
                                404,
                            )
                            return
                        native_starts.append({"setId": value["setId"], "start": start})
                        chosen = [picked] + (
                            [
                                i
                                for i in entry["items"]
                                if i["position"] > picked["position"] and i["state"] != "watched"
                            ]
                            if start.get("mode") == "continue"
                            else []
                        )
                        ident = "native-fixture-" + str(len(native_sessions) + 1)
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
                        native_sessions[ident] = plan
                        call["sessionId"] = ident
                        if route != path:
                            used_tickets.add(value["ticket"])
                        self.respond(json.dumps(plan), "application/json")
                        return
                    ident = "native-fixture-" + str(len(native_sessions) + 1)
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
                    plan["cursor"] = native_resume.get(value["setId"], 0)
                    native_sessions[ident] = plan
                    call["sessionId"] = ident
                    if route != path:
                        used_tickets.add(value["ticket"])
                    self.respond(json.dumps(plan), "application/json")
                    return
            ident = path.split("/")[4]
            plan = native_sessions.get(ident)
            if not plan or self.headers.get("X-Native-Session-Key") != "fixture-session-key":
                self.respond(
                    json.dumps({"error": "Native session authorization failed"}),
                    "application/json",
                    403,
                )
                return
            if path.endswith("/continue"):
                if plan["cursor"] == len(plan["items"]):
                    self.respond(json.dumps({"complete": True}), "application/json")
                    return
                self.respond(
                    json.dumps({"error": "The current lineup has not finished"}),
                    "application/json",
                    409,
                )
                return
            if path.endswith("/events"):
                if any(e["id"] == value["id"] for e in native_events):
                    self.respond(
                        json.dumps({"ok": True, "duplicate": True, "cursor": plan["cursor"]}),
                        "application/json",
                    )
                    return
                if value["sequence"] <= plan["sequence"] or value["index"] != plan["cursor"]:
                    self.respond(
                        json.dumps({"error": "Stale or out-of-order event"}),
                        "application/json",
                        409,
                    )
                    return
                native_events.append(dict(value, setId=plan["setId"], sessionId=ident))
                plan["sequence"] = value["sequence"]
                if value["state"] in ("ended", "skip", "section-end"):
                    plan["cursor"] += 1
                native_resume[plan["setId"]] = (
                    plan["cursor"] if plan["cursor"] < len(plan["items"]) else 0
                )
                self.respond(json.dumps({"ok": True, "cursor": plan["cursor"]}), "application/json")
                return
        if path == "/api/v2/pins":
            if cloud_offline:
                self.respond("{}", "application/json", 503)
                return
            assert parse_qs(body).get("strong") == ["false"]
            next_pin += 1
            lifetime = 1 if expire_next else 900
            expire_next = False
            pin = {
                "id": next_pin,
                "code": "ABCD",
                "expiresIn": lifetime,
                "client": self.headers.get("X-Plex-Client-Identifier"),
                "claimed": False,
                "created": time.monotonic(),
            }
            pins[next_pin] = pin
            self.respond(
                json.dumps({k: pin[k] for k in ["id", "code", "expiresIn"]}), "application/json"
            )
            return
        if path.startswith("/api/v2/home/users/") and path.endswith("/switch"):
            if cloud_offline:
                self.respond("{}", "application/json", 503)
                return
            if self.headers.get("X-Plex-Token") != "fixture-root":
                self.respond("{}", "application/json", 401)
                return
            user = path.split("/")[-2]
            if user == "morgan" and parse_qs(body).get("pin") != ["2468"]:
                self.respond("{}", "application/json", 401)
                return
            if user not in ["ada", "grace", "morgan"]:
                self.respond("{}", "application/json", 404)
                return
            self.respond(json.dumps({"authToken": "fixture-user-" + user}), "application/json")
            return
        self.respond("missing", code=404)

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path
        if path == "/_native_events":
            self.respond(json.dumps(native_events), "application/json")
            return
        if path == "/_stream_saves":
            self.respond(json.dumps(stream_saves), "application/json")
            return
        if path == "/_native_starts":
            self.respond(json.dumps(native_starts), "application/json")
            return
        if path == "/_native_calls":
            self.respond(json.dumps(native_calls), "application/json")
            return
        if path == "/_kept_drops":
            self.respond(json.dumps(fixture_connections.drops()), "application/json")
            return
        if path == "/_history_requests":
            self.respond(json.dumps(history_requests), "application/json")
            return
        if path == "/_queue_adds":
            self.respond(json.dumps(queue_adds), "application/json")
            return
        if path == "/_queue_marks":
            self.respond(
                json.dumps(
                    [
                        {"setId": k[0], "ratingKey": k[1], "isWatched": v}
                        for k, v in queue_marks.items()
                    ]
                ),
                "application/json",
            )
            return
        if path.startswith("/api/native/queues/") and path.endswith("/full"):
            if native_offline:
                self.respond(
                    json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503
                )
                return
            note_call(self, path)
            if not is_native_profile(self):
                self.respond(
                    json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                    "application/json",
                    403,
                )
                return
            if refuse_locked(self, path.split("/")[4]):
                return
            full = full_queue(path.split("/")[4])
            if not full:
                self.respond(json.dumps({"error": "Unknown queue"}), "application/json", 404)
                return
            self.respond(json.dumps(full), "application/json")
            return
        if path == "/api/native/history":
            if native_offline:
                self.respond(
                    json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503
                )
                return
            note_call(self, path)
            if not is_native_profile(self):
                self.respond(
                    json.dumps({"error": "This TV is not signed in to this Plex Home"}),
                    "application/json",
                    403,
                )
                return
            days = max(1, min(365, int(parse_qs(parsed.query).get("days", ["30"])[0])))
            # Every queue's history; a locked queue without an unlock is left out and counted.
            found = history(days)
            found["hiddenLockedQueues"] = 0 if is_unlocked(self) else len(LOCKED)
            history_requests.append({"days": days})
            self.respond(json.dumps(found), "application/json")
            return
        if path.startswith("/avatars/") or (
            path.startswith("/api/native/people/") and path.endswith("/avatar")
        ):
            name = (
                path.split("/")[-2]
                if path.endswith("/avatar")
                else path.split("/")[-1].removesuffix(".jpg")
            )
            self.respond((ROOT / (name + ".jpg")).read_bytes(), "image/jpeg")
            return
        # A guide row is a native call too, listed with the device and the profile proof it sent.
        if path.startswith("/api/native/guide/") and not native_offline:
            note_call(self, path, set_id=path.rsplit("/", 1)[1])
        if fixture_guide.get(
            self,
            path,
            native_offline,
            is_native_profile(self),
            lambda set_id: set_id in LOCKED and not is_unlocked(self),
        ):
            return
        if path == "/api/native/queues":
            if native_offline:
                self.respond(
                    json.dumps({"error": "QueuePilot is unavailable"}), "application/json", 503
                )
                return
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
            self.respond(
                json.dumps(
                    {
                        "queues": queues,
                        "people": fixture_guide.people(),
                        "timeZone": fixture_guide.TIME_ZONE,
                    }
                ),
                "application/json",
            )
            return
        if path.startswith("/api/v2/"):
            if cloud_offline:
                self.respond("{}", "application/json", 503)
                return
            token = self.headers.get("X-Plex-Token", "")
            if path.startswith("/api/v2/pins/"):
                pin = pins.get(int(path.split("/")[-1]))
                if not pin or time.monotonic() - pin["created"] > pin["expiresIn"]:
                    self.respond("{}", "application/json", 410)
                    return
                if self.headers.get("X-Plex-Client-Identifier") != pin["client"]:
                    self.respond("{}", "application/json", 403)
                    return
                self.respond(
                    json.dumps({"authToken": "fixture-root" if pin["claimed"] else None}),
                    "application/json",
                )
                return
            if path == "/api/v2/user" and token == "fixture-root":
                self.respond(
                    json.dumps({"title": "Ada", "id": 1, "profile": ACCOUNT_PROFILE}),
                    "application/json",
                )
                return
            if path == "/api/v2/user" and token.startswith("fixture-user-"):
                self.respond(
                    json.dumps(
                        {
                            "title": token.removeprefix("fixture-user-").title(),
                            "profile": ACCOUNT_PROFILE,
                        }
                    ),
                    "application/json",
                )
                return
            if path == "/api/v2/home/users" and token == "fixture-root":
                self.respond(json.dumps({"users": users}), "application/json")
                return
            if path == "/api/v2/resources" and token.startswith("fixture-user-"):
                user = token.removeprefix("fixture-user-")
                self.respond(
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
                return
            self.respond("{}", "application/json", 401)
            return
        if path == "/_requests":
            self.respond(json.dumps(requests), "application/json")
            return
        if path == "/api/sets":
            self.respond(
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
            return
        token = self.headers.get("X-Plex-Token", "")
        # A check script's own read names itself with X-Fixture-Check; plex_mark_check.py checks every other request.
        requests.append(
            {
                "path": path,
                "query": parse_qs(parsed.query),
                "isMarked": parse_qs(parsed.query).get("queuepilot-client") == ["tv"],
                "isCheck": self.headers.get("X-Fixture-Check") == "1",
                "range": self.headers.get("Range", ""),
                "profile": "ada"
                if token == "fixture-ada"
                else "grace"
                if token == "fixture-grace"
                else "morgan"
                if token == "fixture-morgan"
                else "unknown",
            }
        )
        if token not in ("fixture-ada", "fixture-grace", "fixture-morgan"):
            self.respond("denied", code=401)
            return
        if offline:
            self.respond("unavailable", code=503)
            return
        if path == "/:/timeline":
            self.respond("<MediaContainer/>")
            return
        if path == "/library/onDeck":
            self.respond(
                f'<MediaContainer><Video ratingKey="102" type="episode" index="9" title="The signal" thumb="/art/poster.jpg" {SHOW_FIELDS["102"]}/><Video ratingKey="103" type="episode" index="3" title="The return" thumb="/art/poster.jpg" {SHOW_FIELDS["103"]}/></MediaContainer>'
            )
            return
        if path == "/library/sections":
            self.respond(
                '<MediaContainer><Directory key="1" type="show" title="Series"/><Directory key="2" type="movie" title="Films"/><Directory key="3" type="movie" title="Archive"/><Directory key="4" type="movie" title="Demos"/></MediaContainer>'
            )
            return
        query = parse_qs(parsed.query)
        if path == "/library/sections/2/all" and not query:
            self.respond(films())
            return
        if path == "/library/sections/1/all" and query.get("type") == ["4"]:
            self.respond(new_episodes_xml())
            return
        if path in (
            "/library/sections/1/all",
            "/library/sections/2/all",
            "/library/sections/3/all",
            "/library/sections/4/all",
        ):
            self.respond(section_page(path.split("/")[3], query))
            return
        if path == "/library/sections/4/folder":
            # Like the server, a folder listing ignores paging and is in name order.
            found = FOLDERS.get(query.get("parent", [""])[0])
            if found is None:
                self.respond("missing", code=404)
                return
            self.respond("<MediaContainer>" + "".join(found) + "</MediaContainer>")
            return
        if path in (
            "/library/sections/1/firstCharacter",
            "/library/sections/2/firstCharacter",
            "/library/sections/3/firstCharacter",
            "/library/sections/4/firstCharacter",
        ):
            self.respond(first_characters(path.split("/")[3]))
            return
        if path == "/hubs/search":
            self.respond(search_hubs(query.get("query", [""])[0], query.get("sectionId", [""])[0]))
            return
        if path in ("/:/scrobble", "/:/unscrobble"):
            watched_marks[(token, query.get("key", [""])[0])] = path == "/:/scrobble"
            self.respond("<MediaContainer/>")
            return
        if path.startswith("/library/metadata/") and path.endswith("/extras"):
            found = None if hide_extras else EXTRAS.get(path.split("/")[3])
            if found is None:
                self.respond('<MediaContainer size="0"/>')
                return
            self.respond(
                f'<MediaContainer size="{len(found)}">'
                + "".join(extra_xml(*e) for e in found)
                + "</MediaContainer>"
            )
            return
        if path.startswith("/library/sections/") and path.endswith("/collections"):
            found = COLLECTIONS.get(path.split("/")[3], [])
            self.respond(
                "<MediaContainer>"
                + "".join(
                    f'<Directory ratingKey="{k}" key="/library/collections/{k}/children" type="collection" title="{t}" thumb="/art/poster.jpg" childCount="{len(m)}"/>'
                    for k, t, m in found
                )
                + "</MediaContainer>"
            )
            return
        if path.startswith("/library/collections/") and path.endswith("/children"):
            members = next(
                (m for c in COLLECTIONS.values() for k, _, m in c if k == path.split("/")[3]), None
            )
            if members is None:
                self.respond("missing", code=404)
                return
            film_facts = {str(k): (t, d) for k, t, d in FILMS}
            shows = {f["key"]: f for f in SECTION_SHOWS}
            self.respond(
                "<MediaContainer>"
                + "".join(
                    show_xml(shows[m])
                    if m in shows
                    else film_xml(
                        {"key": m, "title": film_facts[m][0], "summary": film_facts[m][1]}
                    )
                    for m in members
                )
                + "</MediaContainer>"
            )
            return
        if path == "/library/metadata/303":
            # Paper Moons plays the 30-second clip from the start, so its end can be reached.
            from xml.sax.saxutils import quoteattr

            key = path.split("/")[3]
            title, summary = next((t, d) for k, t, d in FILMS if str(k) == key)
            self.respond(
                f'<MediaContainer><Video ratingKey="{key}" type="movie" title={quoteattr(title)} librarySectionID="2" year="2024" duration="30000" summary={quoteattr(summary)} art="/art/backdrop.jpg" thumb="/art/poster.jpg"><Media><Part id="1{key}" key="/video/sample.mp4"/></Media><Collection id="73" tag="City Stories"/></Video></MediaContainer>'
            )
            return
        if path == "/library/metadata/100/children":
            self.respond(
                '<MediaContainer><Directory ratingKey="101" type="season" title="Season 1" thumb="/art/poster.jpg"/></MediaContainer>'
            )
            return
        if path == "/library/metadata/101/children":
            self.respond(
                f'<MediaContainer><Video ratingKey="102" grandparentRatingKey="100" type="episode" index="9" title="The signal" thumb="/art/poster.jpg" {SHOW_FIELDS["102"]}/></MediaContainer>'
            )
            return
        if path == "/library/metadata/200/children":
            self.respond(
                '<MediaContainer><Directory ratingKey="201" type="season" title="Season 2" thumb="/art/poster.jpg"/></MediaContainer>'
            )
            return
        if path == "/library/metadata/201/children":
            self.respond(
                f'<MediaContainer><Video ratingKey="103" grandparentRatingKey="200" type="episode" index="3" title="The return" thumb="/art/poster.jpg" {SHOW_FIELDS["103"]}/></MediaContainer>'
            )
            return
        if path in ("/library/metadata/100", "/library/metadata/200"):
            collection = (
                '<Collection id="75" tag="Relay Station Tales"/>' if path.endswith("100") else ""
            )
            # Like many anime libraries, the show holds the cast and its episodes carry no Role.
            # One portrait is a server path; the other is an external HTTPS portrait host.
            self.respond(
                f'<MediaContainer><Directory ratingKey="{path.split("/")[-1]}" type="show" title="{"Orbit Nine" if path.endswith("100") else "Harbor Lights"}" year="2021" contentRating="TV-PG" studio="Northlight Studio" childCount="1" leafCount="12" viewedLeafCount="{viewed(token, path.split("/")[-1], 12, 3)}" librarySectionID="1" summary="A relay crew keeps a distant station talking to home." art="/art/backdrop.jpg" thumb="/art/poster.jpg"><Genre tag="Science Fiction"/><Genre tag="Drama"/><Role tag="Nadia Lane" role="Captain Mira" thumb="/art/nadia.jpg"/><Role tag="Omar Reed" role="Sol" thumb="{EXTERNAL_PORTRAIT}"/>{collection}</Directory></MediaContainer>'
            )
            return
        if path in ("/library/metadata/101", "/library/metadata/201"):
            self.respond(
                f'<MediaContainer><Directory ratingKey="{path.split("/")[-1]}" parentRatingKey="{"100" if path.endswith("101") else "200"}" type="season" title="Season {1 if path.endswith("101") else 2}" index="{1 if path.endswith("101") else 2}" leafCount="1" viewedLeafCount="{viewed(token, path.split("/")[-1], 1, 0)}" thumb="/art/poster.jpg"/></MediaContainer>'
            )
            return
        if path == "/library/metadata/103":
            self.respond(
                f'<MediaContainer><Video ratingKey="103" parentRatingKey="201" grandparentRatingKey="200" {SHOW_FIELDS["103"]} type="episode" index="3" title="The return" duration="30000" art="/art/backdrop.jpg" thumb="/art/poster.jpg"><Media><Part id="1103" indexes="sd" key="/video/sample.mp4"/></Media><Role tag="Nadia Lane" role="Captain Mira (flashback)" thumb="/art/nadia.jpg"/></Video></MediaContainer>'
            )
            return
        if path == "/library/metadata/102":
            self.respond(
                f'<MediaContainer><Video ratingKey="102" parentRatingKey="101" grandparentRatingKey="100" {SHOW_FIELDS["102"]} type="episode" index="9" title="The signal" duration="{240000 if video_fixture.endswith("styled.mkv") else 30000}" viewOffset="{60000 if video_fixture.endswith("styled.mkv") else 4000}" art="/art/backdrop.jpg" thumb="/art/poster.jpg">{plex_media()}<Director tag="Lena Hart"/>{MARKERS if markers and parse_qs(parsed.query).get("includeMarkers") == ["1"] else ""}{CHAPTERS if plex_tracks and parse_qs(parsed.query).get("includeChapters") == ["1"] else ""}</Video></MediaContainer>'
            )
            return
        if path == "/library/streams/9005" and plex_tracks == "external":
            self.respond(EXTERNAL_SRT, "application/x-subrip")
            return
        if path == "/library/metadata/302":
            self.respond(GLASS_CITY)
            return
        if path in ("/library/parts/1102/indexes/sd", "/library/parts/1103/indexes/sd"):
            self.respond(bif(), "application/octet-stream")
            return
        if path == "/photo/:/transcode":
            width = int(parse_qs(parsed.query).get("width", ["240"])[0])
            art = parse_qs(parsed.query).get("url", [""])[0]
            name = (
                art.split("/")[-1]
                if art in ("/art/nadia.jpg", "/art/omar.jpg", EXTERNAL_PORTRAIT)
                else ("high.jpg" if width > 240 else "low.jpg")
            )
            data = (ROOT / name).read_bytes()
            self.respond(data, "image/jpeg")
            return
        if path == CONVERSION + "/decision":
            decision_gate.wait(60)
            if conversion_refused:
                self.respond(
                    '<MediaContainer size="0" generalDecisionCode="2000" generalDecisionText="Conversion is turned off on this server." transcodeDecisionCode="2000"/>'
                )
                return
            self.respond(
                '<MediaContainer size="1" generalDecisionCode="1001" generalDecisionText="Direct play not available; Conversion OK." transcodeDecisionCode="1001" transcodeDecisionText="Video and audio are being converted." mdeDecisionCode="1001"/>'
            )
            return
        if path == CONVERSION + "/start.m3u8":
            # Like Plex: a master playlist that names the session's media playlist.
            session = parse_qs(parsed.query).get("session", [""])[0]
            self.respond(
                f'#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1280x720,CODECS="avc1.64001f,mp4a.40.2"\nsession/{session}/base/index.m3u8\n',
                "application/vnd.apple.mpegurl",
            )
            return
        if path.startswith(CONVERSION + "/session/"):
            name = path.rsplit("/", 1)[-1]
            file = ROOT / "conversion" / name
            if "/" in name or not file.is_file():
                self.respond("missing", code=404)
                return
            with contextlib.suppress(BrokenPipeError, ConnectionResetError):
                self.respond(
                    file.read_bytes(),
                    "application/vnd.apple.mpegurl" if name.endswith(".m3u8") else "video/mp2t",
                )
            return
        if path in (CONVERSION + "/ping", CONVERSION + "/stop"):
            self.respond("")
            return
        if path == "/video/sample.mp4":
            data = (ROOT / video_fixture).read_bytes()
            start = 0
            end = len(data) - 1
            range_header = self.headers.get("Range", "")
            if range_header.startswith("bytes="):
                values = range_header[6:].split("-")
                start = int(values[0])
                end = min(int(values[1]), end) if values[1] else end
                if start > end:
                    self.send_response(416)
                    self.send_header("Content-Range", f"bytes */{len(data)}")
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                    return
            self.send_response(206 if range_header else 200)
            self.send_header(
                "Content-Type",
                "video/x-matroska"
                if video_fixture.endswith(".mkv")
                else "video/x-ms-asf"
                if video_fixture.endswith(".wmv")
                else "video/mp4",
            )
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Length", str(end - start + 1))
            if range_header:
                self.send_header("Content-Range", f"bytes {start}-{end}/{len(data)}")
            self.end_headers()
            try:
                # A slow network, for the playback stats probe: 16 KiB at a time, paced. The rate is
                # read once per chunk, so a reset to full speed mid-response sends the rest at once.
                at = start
                while at <= end:
                    pace = video_bps
                    if not pace:
                        self.wfile.write(data[at : end + 1])
                        break
                    chunk = data[at : min(at + 16384, end + 1)]
                    if not chunk:
                        break
                    self.wfile.write(chunk)
                    at += len(chunk)
                    time.sleep(len(chunk) * 8 / pace)
            except (BrokenPipeError, ConnectionResetError):
                pass
            return
        self.respond("missing", code=404)


def do_PUT(self):
    """PUT /library/parts/<id>: Plex saves the profile's audio and subtitle choice for the part."""
    parsed = urlparse(self.path)
    path = parsed.path
    query = parse_qs(parsed.query)
    token = self.headers.get("X-Plex-Token", "")
    profile = {"fixture-ada": "ada", "fixture-grace": "grace", "fixture-morgan": "morgan"}.get(
        token, "unknown"
    )
    # Recorded with the reads, so plex_mark_check.py sees the writes' mark too.
    requests.append(
        {
            "path": path,
            "query": query,
            "isMarked": query.get("queuepilot-client") == ["tv"],
            "isCheck": self.headers.get("X-Fixture-Check") == "1",
            "range": "",
            "profile": profile,
            "method": "PUT",
        }
    )
    if profile == "unknown":
        self.respond("denied", code=401)
        return
    if path != "/library/parts/1102":
        self.respond("missing", code=404)
        return
    stream_saves.append({"path": path, "query": query, "profile": profile})
    if "audioStreamID" in query:
        stream_choice["audio"] = int(query["audioStreamID"][0])
    if "subtitleStreamID" in query:
        stream_choice["subtitle"] = int(query["subtitleStreamID"][0])
    self.respond("")


Handler.do_PUT = do_PUT
if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 9010), Handler).serve_forever()

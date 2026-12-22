"""The fixture server's invented titles: films, extras, collections, and episodes, with the
section listings and searches over them and fixture_library's libraries.
"""

import fixture_state as state
from fixture_library import (
    ARCHIVE,
    DEMOS,
    SECTION_SHOWS,
    film_xml,
    first_character,
    show_xml,
    sorted_items,
)

SHOW_FIELDS = {
    "102": 'grandparentTitle="Orbit Nine" parentIndex="1" parentTitle="Season 1" grandparentThumb="/art/show-orbit.jpg"',
    "103": 'grandparentTitle="Harbor Lights" parentIndex="2" parentTitle="Season 2" grandparentThumb="/art/show-harbor.jpg"',
}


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


def viewed(token, key, total, default):
    """A show's or season's watched count for one profile: all or none after that profile's mark."""
    mark = state.watched_marks.get((token, key))
    return default if mark is None else total if mark else 0

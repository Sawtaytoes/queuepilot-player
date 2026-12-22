"""The fixture server's invented libraries: the Archive (section 3), the shows of section 1, and
the Demos folders (section 4), with the sorts and the XML the Plex fixture answers with. Every
title is invented. Split out of fixture_server.py; the server's catalog and library
routes serve them."""

# The Archive library (section 3): a few hundred invented films across the alphabet, with
# added, release, rating and last-watched values in orders unlike the title order, so every
# sort, every page and every letter jump has a different answer. No letter X; four titles
# start with a digit and file under "#".
ARCHIVE_WORDS = {
    "A": "Amber",
    "B": "Bright",
    "C": "Copper",
    "D": "Distant",
    "E": "Emerald",
    "F": "Frozen",
    "G": "Golden",
    "H": "Hollow",
    "I": "Iron",
    "J": "Jade",
    "K": "Kindred",
    "L": "Lunar",
    "M": "Midnight",
    "N": "Northern",
    "O": "Open",
    "P": "Painted",
    "Q": "Quiet",
    "R": "Rusted",
    "S": "Silver",
    "T": "Tidal",
    "U": "Upper",
    "V": "Velvet",
    "W": "Winter",
    "Y": "Yellow",
    "Z": "Zero",
}
ARCHIVE_NOUNS = [
    "Harbor",
    "Signal",
    "Garden",
    "Station",
    "River",
    "Lantern",
    "Orchard",
    "Canyon",
    "Meadow",
    "Bridge",
    "Comet",
    "Island",
    "Forest",
    "Tower",
    "Valley",
    "Engine",
    "Atlas",
    "Beacon",
]


def _archive():
    titles = ["3 Rivers", "7 Bridges", "9 Lanterns", "12 Comets"]
    for letter, word in ARCHIVE_WORDS.items():
        titles += [f"{word} {noun}" for noun in ARCHIVE_NOUNS[: (ord(letter) * 7) % 13 + 6]]
    films = []
    for i, title in enumerate(titles):
        films.append(
            {
                "key": str(5000 + i),
                "title": title,
                "addedAt": 1700000000 + ((i * 37) % len(titles)) * 3600,
                "originallyAvailableAt": f"{1980 + (i * 11) % 45}-{(i % 12) + 1:02d}-{(i % 27) + 1:02d}",
                "audienceRating": f"{((i * 13) % 90) / 10 + 1:.1f}",
                "lastViewedAt": 1750000000 + i * 600 if i % 5 == 0 else None,
            }
        )
    return films


ARCHIVE = _archive()


def title_sort(title):
    return title[4:] if title.startswith("The ") else title


def first_character(title):
    c = title_sort(title)[:1].upper()
    return c if c.isalpha() else "#"


SORTS = {
    "titleSort": lambda f: (title_sort(f["title"]).casefold(), False),
    "addedAt:desc": lambda f: (f.get("addedAt") or 0, True),
    "originallyAvailableAt:desc": lambda f: (f.get("originallyAvailableAt") or "", True),
    "audienceRating:desc": lambda f: (float(f.get("audienceRating") or 0), True),
    "lastViewedAt:desc": lambda f: (f.get("lastViewedAt") or 0, True),
}


def sorted_items(items, sort):
    if not sort:
        return items
    key = SORTS[sort]
    reverse = key(items[0])[1] if items else False
    return sorted(items, key=lambda f: key(f)[0], reverse=reverse)


def film_xml(f):
    from xml.sax.saxutils import quoteattr

    extra = "".join(
        f' {k}="{f[k]}"'
        for k in ("addedAt", "originallyAvailableAt", "audienceRating", "lastViewedAt")
        if f.get(k)
    )
    return f'<Video ratingKey="{f["key"]}" type="movie" title={quoteattr(f["title"])} summary={quoteattr(f.get("summary", "An invented film for the browsing fixture."))} year="2024" art="/art/backdrop.jpg" thumb="/art/poster.jpg"{extra}/>'


SECTION_SHOWS = [{"key": "100", "title": "Orbit Nine"}, {"key": "200", "title": "Harbor Lights"}]


def show_xml(f):
    return f'<Directory ratingKey="{f["key"]}" key="/library/metadata/{f["key"]}/children" type="show" title="{f["title"]}" art="/art/backdrop.jpg" thumb="/art/poster.jpg"/>'


# Demos (section 4): a few test clips, organized in folders. Its folder view has nested folders.
DEMOS = [
    {"key": "4001", "title": "Bass Sweep", "addedAt": 1690000000},
    {"key": "4002", "title": "Channel Check", "addedAt": 1690000100},
    {"key": "4003", "title": "Color Bars", "addedAt": 1690000200},
    {"key": "4004", "title": "Motion Test", "addedAt": 1690000300},
]


def demo(key):
    return next(f for f in DEMOS if f["key"] == key)


def folder_xml(parent, title):
    return f'<Directory key="/library/sections/4/folder?parent={parent}" title="{title}"/>'


FOLDERS = {
    "": [folder_xml(41, "Audio"), folder_xml(42, "Video")],
    "41": [folder_xml(43, "Surround"), film_xml(demo("4001"))],
    "43": [film_xml(demo("4002"))],
    "42": [film_xml(demo("4003")), film_xml(demo("4004"))],
}
# Newly added episodes, newest first: three of Orbit Nine and one of Harbor Lights.
NEW_EPISODES = [
    ("106", "Orbit Nine", "100", "12", 1760000300),
    ("105", "Orbit Nine", "100", "11", 1760000200),
    ("103", "Harbor Lights", "200", "3", 1760000150),
    ("104", "Orbit Nine", "100", "10", 1760000100),
]


def new_episodes_xml():
    return (
        "<MediaContainer>"
        + "".join(
            f'<Video ratingKey="{k}" grandparentRatingKey="{show}" grandparentTitle="{title}" grandparentThumb="/art/poster.jpg" type="episode" index="{i}" parentIndex="1" title="Episode {i}" addedAt="{added}" thumb="/art/poster.jpg"/>'
            for k, title, show, i, added in NEW_EPISODES
        )
        + "</MediaContainer>"
    )

"""The Plex server's token check, and its library routes."""

from urllib.parse import parse_qs

import fixture_state as state
from fixture_catalog import (
    COLLECTIONS,
    EXTRAS,
    FILMS,
    GLASS_CITY,
    SHOW_FIELDS,
    extra_xml,
    films,
    first_characters,
    search_hubs,
    section_page,
    viewed,
)
from fixture_library import FOLDERS, SECTION_SHOWS, film_xml, new_episodes_xml, show_xml
from fixture_media import CHAPTERS, EXTERNAL_PORTRAIT, MARKERS, plex_media


def admit(handler, path, parsed):
    """Records the request, then returns True when it refused it: every route after this one
    needs a server token and a server that is up."""
    token = handler.headers.get("X-Plex-Token", "")
    # A check script's own read names itself with X-Fixture-Check; plex_mark_check.py checks every other request.
    state.requests.append(
        {
            "path": path,
            "query": parse_qs(parsed.query),
            "isMarked": parse_qs(parsed.query).get("queuepilot-client") == ["tv"],
            "isCheck": handler.headers.get("X-Fixture-Check") == "1",
            "range": handler.headers.get("Range", ""),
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
        handler.respond("denied", code=401)
        return True
    if state.offline:
        handler.respond("unavailable", code=503)
        return True
    return False


def get(handler, path, parsed):
    """Returns True when it answered."""
    token = handler.headers.get("X-Plex-Token", "")
    if path == "/library/onDeck":
        handler.respond(
            f'<MediaContainer><Video ratingKey="102" type="episode" index="9" title="The signal" thumb="/art/poster.jpg" {SHOW_FIELDS["102"]}/><Video ratingKey="103" type="episode" index="3" title="The return" thumb="/art/poster.jpg" {SHOW_FIELDS["103"]}/></MediaContainer>'
        )
        return True
    if path == "/library/sections":
        handler.respond(
            '<MediaContainer><Directory key="1" type="show" title="Series"/><Directory key="2" type="movie" title="Films"/><Directory key="3" type="movie" title="Archive"/><Directory key="4" type="movie" title="Demos"/></MediaContainer>'
        )
        return True
    query = parse_qs(parsed.query)
    if path == "/library/sections/2/all" and not query:
        handler.respond(films())
        return True
    if path == "/library/sections/1/all" and query.get("type") == ["4"]:
        handler.respond(new_episodes_xml())
        return True
    if path in (
        "/library/sections/1/all",
        "/library/sections/2/all",
        "/library/sections/3/all",
        "/library/sections/4/all",
    ):
        handler.respond(section_page(path.split("/")[3], query))
        return True
    if path == "/library/sections/4/folder":
        # Like the server, a folder listing ignores paging and is in name order.
        found = FOLDERS.get(query.get("parent", [""])[0])
        if found is None:
            handler.respond("missing", code=404)
            return True
        handler.respond("<MediaContainer>" + "".join(found) + "</MediaContainer>")
        return True
    if path in (
        "/library/sections/1/firstCharacter",
        "/library/sections/2/firstCharacter",
        "/library/sections/3/firstCharacter",
        "/library/sections/4/firstCharacter",
    ):
        handler.respond(first_characters(path.split("/")[3]))
        return True
    if path == "/hubs/search":
        handler.respond(search_hubs(query.get("query", [""])[0], query.get("sectionId", [""])[0]))
        return True
    if path in ("/:/scrobble", "/:/unscrobble"):
        state.watched_marks[(token, query.get("key", [""])[0])] = path == "/:/scrobble"
        handler.respond("<MediaContainer/>")
        return True
    if path.startswith("/library/metadata/") and path.endswith("/extras"):
        found = None if state.hide_extras else EXTRAS.get(path.split("/")[3])
        if found is None:
            handler.respond('<MediaContainer size="0"/>')
            return True
        handler.respond(
            f'<MediaContainer size="{len(found)}">'
            + "".join(extra_xml(*e) for e in found)
            + "</MediaContainer>"
        )
        return True
    if path.startswith("/library/sections/") and path.endswith("/collections"):
        found = COLLECTIONS.get(path.split("/")[3], [])
        handler.respond(
            "<MediaContainer>"
            + "".join(
                f'<Directory ratingKey="{k}" key="/library/collections/{k}/children" type="collection" title="{t}" thumb="/art/poster.jpg" childCount="{len(m)}"/>'
                for k, t, m in found
            )
            + "</MediaContainer>"
        )
        return True
    if path.startswith("/library/collections/") and path.endswith("/children"):
        members = next(
            (m for c in COLLECTIONS.values() for k, _, m in c if k == path.split("/")[3]), None
        )
        if members is None:
            handler.respond("missing", code=404)
            return True
        film_facts = {str(k): (t, d) for k, t, d in FILMS}
        shows = {f["key"]: f for f in SECTION_SHOWS}
        handler.respond(
            "<MediaContainer>"
            + "".join(
                show_xml(shows[m])
                if m in shows
                else film_xml({"key": m, "title": film_facts[m][0], "summary": film_facts[m][1]})
                for m in members
            )
            + "</MediaContainer>"
        )
        return True
    if path == "/library/metadata/303":
        # Paper Moons plays the 30-second clip from the start, so its end can be reached.
        from xml.sax.saxutils import quoteattr

        key = path.split("/")[3]
        title, summary = next((t, d) for k, t, d in FILMS if str(k) == key)
        handler.respond(
            f'<MediaContainer><Video ratingKey="{key}" type="movie" title={quoteattr(title)} librarySectionID="2" year="2024" duration="30000" summary={quoteattr(summary)} art="/art/backdrop.jpg" thumb="/art/poster.jpg"><Media><Part id="1{key}" key="/video/sample.mp4"/></Media><Collection id="73" tag="City Stories"/></Video></MediaContainer>'
        )
        return True
    if path == "/library/metadata/100/children":
        handler.respond(
            '<MediaContainer><Directory ratingKey="101" type="season" title="Season 1" thumb="/art/poster.jpg"/></MediaContainer>'
        )
        return True
    if path == "/library/metadata/101/children":
        handler.respond(
            f'<MediaContainer><Video ratingKey="102" grandparentRatingKey="100" type="episode" index="9" title="The signal" thumb="/art/poster.jpg" {SHOW_FIELDS["102"]}/></MediaContainer>'
        )
        return True
    if path == "/library/metadata/200/children":
        handler.respond(
            '<MediaContainer><Directory ratingKey="201" type="season" title="Season 2" thumb="/art/poster.jpg"/></MediaContainer>'
        )
        return True
    if path == "/library/metadata/201/children":
        handler.respond(
            f'<MediaContainer><Video ratingKey="103" grandparentRatingKey="200" type="episode" index="3" title="The return" thumb="/art/poster.jpg" {SHOW_FIELDS["103"]}/></MediaContainer>'
        )
        return True
    if path in ("/library/metadata/100", "/library/metadata/200"):
        collection = (
            '<Collection id="75" tag="Relay Station Tales"/>' if path.endswith("100") else ""
        )
        # Like many anime libraries, the show holds the cast and its episodes carry no Role.
        # One portrait is a server path; the other is an external HTTPS portrait host.
        handler.respond(
            f'<MediaContainer><Directory ratingKey="{path.split("/")[-1]}" type="show" title="{"Orbit Nine" if path.endswith("100") else "Harbor Lights"}" year="2021" contentRating="TV-PG" studio="Northlight Studio" childCount="1" leafCount="12" viewedLeafCount="{viewed(token, path.split("/")[-1], 12, 3)}" librarySectionID="1" summary="A relay crew keeps a distant station talking to home." art="/art/backdrop.jpg" thumb="/art/poster.jpg"><Genre tag="Science Fiction"/><Genre tag="Drama"/><Role tag="Nadia Lane" role="Captain Mira" thumb="/art/nadia.jpg"/><Role tag="Omar Reed" role="Sol" thumb="{EXTERNAL_PORTRAIT}"/>{collection}</Directory></MediaContainer>'
        )
        return True
    if path in ("/library/metadata/101", "/library/metadata/201"):
        handler.respond(
            f'<MediaContainer><Directory ratingKey="{path.split("/")[-1]}" parentRatingKey="{"100" if path.endswith("101") else "200"}" type="season" title="Season {1 if path.endswith("101") else 2}" index="{1 if path.endswith("101") else 2}" leafCount="1" viewedLeafCount="{viewed(token, path.split("/")[-1], 1, 0)}" thumb="/art/poster.jpg"/></MediaContainer>'
        )
        return True
    if path == "/library/metadata/103":
        handler.respond(
            f'<MediaContainer><Video ratingKey="103" parentRatingKey="201" grandparentRatingKey="200" {SHOW_FIELDS["103"]} type="episode" index="3" title="The return" duration="30000" art="/art/backdrop.jpg" thumb="/art/poster.jpg"><Media><Part id="1103" indexes="sd" key="/video/sample.mp4"/></Media><Role tag="Nadia Lane" role="Captain Mira (flashback)" thumb="/art/nadia.jpg"/></Video></MediaContainer>'
        )
        return True
    if path == "/library/metadata/102":
        handler.respond(
            f'<MediaContainer><Video ratingKey="102" parentRatingKey="101" grandparentRatingKey="100" {SHOW_FIELDS["102"]} type="episode" index="9" title="The signal" duration="{240000 if state.video_fixture.endswith("styled.mkv") else 30000}" viewOffset="{60000 if state.video_fixture.endswith("styled.mkv") else 4000}" art="/art/backdrop.jpg" thumb="/art/poster.jpg">{plex_media()}<Director tag="Lena Hart"/>{MARKERS if state.markers and parse_qs(parsed.query).get("includeMarkers") == ["1"] else ""}{CHAPTERS if state.plex_tracks and parse_qs(parsed.query).get("includeChapters") == ["1"] else ""}</Video></MediaContainer>'
        )
        return True
    if path == "/library/metadata/302":
        handler.respond(GLASS_CITY)
        return True
    return False

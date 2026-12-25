"""Second half of queue_history_smoke.py: artwork grid, Rules/other-profile/shuffled queues, and History."""

import re
import time
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

import smoke as s


def badge_at_tv_density(h):
    """A 1080p TV is 320 dpi, so its tiles are narrower than this emulator's. A state badge stays
    inside its tile's focus ring, and one that is too wide wraps instead of being cut off."""

    def restart():
        s.adb("shell", "am", "force-stop", s.PACKAGE)
        s.launch()

    def badge(text):
        return h["bounds"](next(n for n in h["nodes"]() if n.get("text") == text))

    s.adb("shell", "wm", "density", "320")
    try:
        restart()
        for percent in (100, 125):
            h["set_size"](percent)
            s.click("Watching")
            h["wait_text"]("Your watching queues")
            s.click("Up next. Movies & Shows · 2. Ada, Grace")
            h["wait_text"]("Next · 38 min left")
            s.shot(f"queue-up-next-grid-320dpi-{percent}")
            card = h["bounds"](h["first_row"]("1. Glass City")[0])
            wide, short = badge("Next · 38 min left"), badge("Not watched")
            inset = round(11 * 2 * percent / 100) - 2
            assert card[0] + inset <= wide[0] and wide[2] <= card[2] - inset, (percent, wide, card)
            if percent == 125:
                lines = (wide[3] - wide[1]) / (short[3] - short[1])
                assert lines > 1.3, ("The wide badge must wrap, not clip", wide, short)
            s.back()
            h["wait_text"]("Your watching queues")
        h["set_size"](100)
    finally:
        s.adb("shell", "wm", "density", "reset")
    restart()


def run(h):
    width = h["width"]
    get = h["get"]
    nodes = h["nodes"]
    texts = h["texts"]
    bounds = h["bounds"]
    key = h["key"]
    wait = h["wait"]
    wait_text = h["wait_text"]
    wait_desc = h["wait_desc"]
    focused = h["focused"]
    order = h["order"]
    set_size = h["set_size"]
    scroll_to = h["scroll_to"]
    focus_card = h["focus_card"]
    first_row = h["first_row"]

    # 1B, an artwork grid, because the queue is mostly movies.
    columns = {}
    for percent in (100, 125):
        if percent != 100:
            set_size(percent)
            s.click("Watching")
            wait_text("Your watching queues")
        s.click("Up next. Movies & Shows · 2. Ada, Grace")
        wait_text("Show whole queue · 11 items")
        # A film from a collection names it and its place, watched films counted.
        wait_desc("1. Glass City. Next · 38 min left. Friday Night Films Collection · 3 of 4")
        wait_desc("2. Signal Fire. Not watched. Friday Night Films Collection · 4 of 4")
        for title, line in (
            ("Glass City", "Friday Night Films Collection · 3 of 4"),
            ("Signal Fire", "Friday Night Films Collection · 4 of 4"),
        ):
            name, under = (
                bounds(next(n for n in nodes() if n.get("text") == text)) for text in (title, line)
            )
            assert under[1] >= name[3] and under[0] == name[0], (title, name, under)
        if percent == 100:
            s.shot("queue-up-next-grid")
        assert len(first_row("1. Glass City")) == 2, "Up next is one row of posters"
        page = order("Up next", "Glass City", "Signal Fire", "Tonight's lineup ends here")
        for hidden in (
            "Paper Moons",
            "The Quiet Orchard",
            "North of Tomorrow",
            "Collection: Friday Night Films Collection",
            "Watched",
        ):
            assert hidden not in page, ("Up next shows only the lineup", hidden)
        s.click("Show whole queue · 11 items")
        wait_text("Show up next only")
        page = order(
            "Collection: Friday Night Films Collection",
            "Paper Moons",
            "Glass City",
            "Signal Fire",
            "Tonight's lineup ends here",
            "North of Tomorrow",
        )
        assert "Next · 38 min left" in page, page
        assert "Show 2 watched items" not in page and page.count("Watched") == 2, (
            "The grid keeps watched cards in place"
        )
        assert "TONIGHT'S LINEUP · STARTS AT YOUR NEXT ITEM" not in page, (
            "The next marker must not break a grid row"
        )
        assert not any(t.startswith("Lantern Pictures · ") for t in page), (
            "A one-item entry has no heading of its own"
        )
        focus_card("3. Glass City")
        scroll_to("7. Small Hours")
        row = first_row("5. North of Tomorrow")
        columns[percent] = len(row)
        assert len(row) >= 3, ("One poster per row", percent, [n.get("content-desc") for n in row])
        assert all(bounds(n)[0] >= 0 and bounds(n)[2] <= width for n in row), (
            "A card runs off the screen"
        )
        s.shot(f"fullqueue-grid-{percent}")
        s.back()
        wait_text("Your watching queues")
    assert columns[100] > columns[125], columns
    badge_at_tv_density(h)
    s.click("Watching")
    wait_text("Your watching queues")

    # A Rules queue has no stored order: its lineup only, no Start here, and the reason is shown.
    s.click("Up next. Movies. Ada")
    wait_text("A Rules queue has no stored order, so this is its current lineup.")
    wait(lambda: any("always starts from the top" in t for t in texts()), "the Rules reason")
    assert not any(t.startswith("Show whole queue") for t in texts()), texts()
    s.click("1. Salt and Copper. Next")
    wait_text("Close")
    assert "Start here, then continue" not in texts() and "Mark watched" not in texts(), texts()
    s.shot("fullqueue-rules")
    s.click("Close")
    s.back()
    wait_text("Your watching queues")

    # A queue that plays as another profile opens with no profile switch.
    s.click("Up next. Movies. Grace")
    wait_text("Glass City")
    wait_text("Paper Moons")
    assert not any("Switch" in t or "plays as" in t for t in texts()), texts()
    row = first_row("1. Glass City")
    assert len(row) == 4, [n.get("content-desc") for n in row]
    call = [
        c for c in get("/_native_calls") if c["path"] == "/api/native/queues/movies-grace/full"
    ][-1]
    assert call["proof"] in ("fixture-root", "fixture-user-ada") and len(call["device"]) >= 8, call
    s.shot("fullqueue-other-profile")
    s.back()
    wait_text("Your watching queues")

    # A shuffled queue: Up next follows the engine's random-order lineup across shows.
    s.post("_shuffled_lineup")
    s.click("Up next. Movies & Shows. Ada")
    wait(
        lambda: any(
            t.startswith("5 items · about ") and t.endswith(" · Random order") for t in texts()
        ),
        "the random-order note",
    )
    start = wait(focused, "focus")
    assert start.get("content-desc", "").startswith(
        "1. Harbor Lights, S2 · E3 · The return. Next"
    ), start.get("content-desc")
    s.shot("queue-up-next-shuffled")
    page = order(
        "Up next",
        "The return",
        "The signal",
        "Fog warning",
        "A day between stars",
        "Beyond the orbit",
        "Tonight's lineup ends here",
    )
    for hidden in ("Lights out", "Drift", "The river crossing", "Orbit Nine · Season 1"):
        assert hidden not in page, hidden
    assert any("plays in random order" in t for t in page), ("The random-order lineup note", page)
    s.back()
    wait_text("Your watching queues")
    s.post("_native_reset")

    # A long next title ends in an ellipsis on Continue at 320 dpi and 125% Display size.
    s.adb("shell", "wm", "size", "1920x1080")
    s.adb("shell", "wm", "density", "320")
    set_size(125)
    s.click("Watching")
    wait_text("Your watching queues")

    def action_row():
        s.click("Up next. Movies & Shows. Ada")
        switch = wait(
            lambda: next(
                (n for n in nodes() if n.get("text", "").startswith("Show whole queue · ")), None
            ),
            "the switch",
        )
        return bounds(switch), bounds(
            next(n for n in nodes() if n.get("text", "").startswith("Continue · "))
        )

    short_switch, _ = action_row()
    s.back()
    wait_text("Your watching queues")
    s.post("_long_next_title")
    long_switch, play = action_row()
    assert (
        long_switch[2] - long_switch[0] == short_switch[2] - short_switch[0]
        and long_switch[2] <= 1920
        and play[2] <= long_switch[0]
    ), (short_switch, long_switch, play)

    def on_action(prefix):
        return focused() is not None and focused().get("text", "").startswith(prefix)

    for _ in range(8):
        if on_action("Continue · ") or on_action("Show whole queue · "):
            break
        key(19)
    if on_action("Show whole queue · "):
        key(21)
    assert on_action("Continue · "), focused().attrib if focused() is not None else None
    key(22)
    assert on_action("Show whole queue · "), focused().attrib if focused() is not None else None
    s.shot("queue-up-next-long-title")
    place = bounds(focused())
    x, y = str(place[2] - 6), str((place[1] + place[3]) // 2)
    for label in ("Show up next only", "Show whole queue · "):
        s.adb("shell", "input", "tap", x, y)
        time.sleep(0.6)
        wait(lambda current=label: on_action(current), label)
        assert bounds(focused()) == place, (
            "The switch moved under the pointer",
            place,
            bounds(focused()),
        )
    s.back()
    wait_text("Your watching queues")
    s.post("_native_reset")
    s.adb("shell", "wm", "size", "reset")
    s.adb("shell", "wm", "density", "reset")
    set_size(100)
    s.click("Watching")
    wait_text("Your watching queues")

    # History (2B): queue, then sitting, then what was watched.
    skew = int(s.adb("shell", "date", "+%s").decode().strip()) - time.time()
    assert abs(skew) < 120, (
        f"The emulator clock is {skew:+.0f} s from the fixture clock, so History names the wrong days. Run the checks with tools/tv-checks.sh, which sets the emulator clock."
    )
    zone = ZoneInfo(s.adb("shell", "getprop", "persist.sys.timezone").decode().strip() or "UTC")

    def day(at, now):
        date = datetime.fromtimestamp(at, zone).date()
        today = datetime.fromtimestamp(now, zone).date()
        if date == today:
            return "Today"
        if date == today - timedelta(days=1):
            return "Yesterday"
        return f"{date:%A, %B} {date.day}" + ("" if date.year == today.year else f", {date.year}")

    def days(hours):
        fixtures = (asked - 5, time.time() + 5)
        apps = (asked + skew - 5, time.time() + skew + 5)
        return {day(fixture - hours * 3600, app) for fixture in fixtures for app in apps}

    asked = time.time()
    s.click("History")
    wait_text("3 sittings in 2 queues · Last 30 days")
    assert get("/_history_requests")[-1] == {"days": 30}
    wait_text("1 locked queue is not shown · Enter PIN")
    spans = [
        m
        for m in map(
            re.compile(
                r"^([A-Z]+(?:, [A-Z]+ \d+(?:, \d{4})?)?) · (ABOUT )?\d+:\d\d [AP]M( TO \d+:\d\d [AP]M)?$"
            ).match,
            texts(),
        )
        if m
    ]
    assert len(spans) == 3, [t for t in texts() if " · " in t]
    assert sum(bool(m.group(2)) for m in spans) == 1, (
        "A play recorded before exact times says about"
    )
    for m, hours in zip(spans, (3, 27, 52), strict=True):
        assert m.group(1) in {d.upper() for d in days(hours)}, (
            "Sitting",
            hours,
            "hours ago is named",
            m.group(0),
            "not",
            days(hours),
            "in",
            zone,
        )
    wait_text("Orbit Nine · S1 · E9 · The signal · 62%")
    wait_text("Orbit Nine · S1 · E7 · Drift · Recorded by the queue")
    assert not days(50) & {"Today", "Yesterday"}, days(50)
    wait_text("Paper Moons")
    wait(
        lambda: [t for t in texts() if t in {"1 sitting · last watched " + d for d in days(50)}],
        f"1 sitting · last watched {sorted(days(50))} ({zone})",
    )
    wait(
        lambda: any(t.endswith("times are approximate") for t in texts()), "the approximate footer"
    )
    order(
        "Movies & Shows",
        "Orbit Nine · S1 · E9 · The signal · 62%",
        "Movies & Shows · 2",
        "Paper Moons",
    )
    assert not any("Plex" in t for t in texts()), "Source-neutral copy"
    s.shot("history")
    sitting = next(
        n
        for n in nodes()
        if n.get("content-desc", "").startswith("Movies & Shows. ")
        and "62%" in n.get("content-desc", "")
    )
    x1, y1, x2, y2 = bounds(sitting)
    s.adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
    time.sleep(0.5)
    wait_text("Continue the queue")
    wait_text("Play S1 · E9 · The signal")
    wait_text("Play S1 · E8 · Old friends")
    wait_text("Open the queue")
    s.shot("history-panel")
    s.click("Open the queue")
    wait_text("Show whole queue · 10 items")
    s.back()
    wait_text("3 sittings in 2 queues · Last 30 days")
    s.click("Period, Last 30 days")
    s.click("Last 7 days")
    wait_text("3 sittings in 2 queues · Last 7 days")
    assert get("/_history_requests")[-1] == {"days": 7}
    s.click("Home")
    s.home()
    assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
    print(
        f"PASS: Up next in play order (list, grid, and shuffled) with a switch to the whole queue, full queue list and grid chosen by the server ({columns} grid columns at 100/125%), lineup start and end, folded watched items, Start here (only and continue), watched marks with the Plex-history and Rules refusals, the player Up next action, and history by queue and sitting with approximate times and a period choice",
        flush=True,
    )

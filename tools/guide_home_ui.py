"""How guide_home_smoke.py and guide_home_extra.py read and drive the guide Home; emulator only."""

import json
import re
import sys
import time
import urllib.request

import smoke as s

WHO = "Who's watching?"
EVERYONE = "Watching, Everyone. Change people"

FONT = 1.3 if "--font-scale-1.3" in sys.argv else 1.0
# The stop marker is 240 dp at the normal text size and grows with larger text (GuideLayout.stopWidth).
STOP = 240 * max(1.0, FONT)


def get(path):
    return json.load(urllib.request.urlopen("http://127.0.0.1:9010" + path, timeout=10))


def nodes():
    return list(s.screen().iter("node"))


def texts():
    return [n.get("text", "") for n in nodes()]


def label(node):
    for n in node.iter("node"):
        value = n.get("content-desc") or n.get("text") or ""
        if value.strip():
            return value
    return ""


def focused():
    node = next((n for n in nodes() if n.get("focused") == "true"), None)
    return label(node) if node is not None else ""


def heads():
    return [
        n.get("content-desc")
        for n in nodes()
        if (n.get("content-desc") or "").endswith(". Up next")
    ]


def watching():
    return next(
        (
            n.get("content-desc")
            for n in nodes()
            if (n.get("content-desc") or "").startswith("Watching, ")
        ),
        "",
    )


def wait(check, what, tries=40):
    for _ in range(tries):
        found = check()
        if found:
            return found
        time.sleep(0.5)
    raise AssertionError(
        "Timed out waiting for "
        + what
        + "\nFocus: "
        + focused()
        + "\n"
        + "\n".join(t for t in texts() if t)
    )


def wait_text(value, tries=40):
    return wait(lambda: value in texts(), value, tries)


def key(code, times=1):
    for _ in range(times):
        s.adb("shell", "input", "keyevent", str(code))
        time.sleep(0.6)


def focus_is(what, check):
    return wait(lambda: check(focused()), what)


def everyone():
    if watching() != EVERYONE:
        s.click("Watching")
        s.choose_people()
        s.click("Home")
        s.home(30)
    wait(lambda: watching() == EVERYONE, "Everyone watching")


# The stop markers, by how their titles begin (GuideText.marker).
MARKERS = (
    "Stops after ",
    "Queue ends after ",
    "Plays up to ",
    "Keeps playing until you stop",
    "Keeps adding as it plays",
)


def box(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def markers_whole(scene):
    """Every stop marker on screen is whole: inside the timeline, as wide as its STOP dp, and with
    neither line cut short. A queue's name is 240 dp wide, which gives the app's own scale; the
    timeline starts 10 dp right of it and ends 16 dp before the screen's right edge. A node's
    bounds stop at the edge that cuts it, and a line cut short by an ellipsis fills its room."""
    tree = nodes()
    head = next(
        n
        for n in tree
        if (n.get("content-desc") or "").endswith(". Up next") and box(n)[2] > box(n)[0]
    )
    hx1, _, hx2, _ = box(head)
    dp = (hx2 - hx1) / 240
    left = hx2 + 10 * dp
    right = box(tree[0])[2] - 16 * dp
    found = []
    for node in tree:
        name = node.get("content-desc") or ""
        if not name.startswith(MARKERS):
            continue
        x1, _, x2, _ = box(node)
        assert x1 >= left - 2 and x2 <= right + 2, (
            scene,
            "A marker crosses the timeline's edge",
            name,
            box(node),
            round(left),
            round(right),
        )
        assert abs(x2 - x1 - STOP * dp) <= 3, (
            scene,
            "A marker is cut",
            name,
            box(node),
            round(STOP * dp),
        )
        for line in node.iter("node"):
            if line is not node and line.get("text"):
                assert box(line)[2] < x2 - 2, (
                    scene,
                    "A marker line is cut short",
                    line.get("text"),
                    box(line),
                    box(node),
                )
        found.append((name, round((x1 - left) / dp)))
    return found


def flags():
    """The bedtime flags, left to right on the screen."""
    found = [
        (box(n)[0], n.get("text"))
        for n in nodes()
        if (n.get("text") or "").startswith("Bedtime ") and " · " in n.get("text")
    ]
    return [text for _, text in sorted(found)]


def notches():
    return {
        n.get("content-desc")
        for n in nodes()
        if (n.get("content-desc") or "").startswith("Bedtime, ")
    }


TIME = re.compile(r"^\d{1,2}:\d{2}( [AP]M)?$")
now_width = []


def ruler_whole(scene):
    """Every ruler label is whole and none overlaps another: the half-hour times, Now, and the
    bedtime flags. The ruler spans the timeline (as in markers_whole) at the Watching control's
    height, with the flag lane above it. A node's bounds stop at the edge that cuts it, so a cut
    label touches the edge, and a whole one keeps 4 dp of room. Now starts at the edge when it is
    shown, so it is checked by its width instead."""
    tree = nodes()
    head = next(
        n
        for n in tree
        if (n.get("content-desc") or "").endswith(". Up next") and box(n)[2] > box(n)[0]
    )
    hx1, _, hx2, _ = box(head)
    dp = (hx2 - hx1) / 240
    left = hx2 + 10 * dp
    right = box(tree[0])[2] - 16 * dp
    control = next(n for n in tree if (n.get("content-desc") or "").startswith("Watching, "))
    _, top, _, bottom = box(control)
    top -= 36 * dp
    labels = []
    for node in tree:
        text = node.get("text") or ""
        if not (
            TIME.match(text) or text == "Now" or (text.startswith("Bedtime ") and " · " in text)
        ):
            continue
        x1, y1, x2, y2 = box(node)
        if top <= (y1 + y2) / 2 <= bottom and x2 > left:
            labels.append((text, (x1, y1, x2, y2)))
    for text, (x1, y1, x2, y2) in labels:
        if text == "Now":
            now_width.append(x2 - x1)
            assert abs(now_width[-1] - now_width[0]) <= 2, (
                scene,
                "Now is cut",
                (x1, y1, x2, y2),
                now_width[0],
            )
        else:
            assert x1 >= left + 2 * dp, (
                scene,
                "A ruler label is cut at the left edge",
                text,
                (x1, y1, x2, y2),
                round(left),
            )
        assert x2 <= right - 2 * dp, (
            scene,
            "A ruler label is cut at the right edge",
            text,
            (x1, y1, x2, y2),
            round(right),
        )
    for i, (a, (ax1, ay1, ax2, ay2)) in enumerate(labels):
        for b, (bx1, by1, bx2, by2) in labels[i + 1 :]:
            assert not (ax1 < bx2 and bx1 < ax2 and ay1 < by2 and by1 < ay2), (
                scene,
                "Two ruler labels overlap",
                a,
                b,
            )
    return [text for text, _ in labels]


def fresh_home():
    """A new process, so Home starts with no rows read."""
    s.adb("shell", "am", "force-stop", s.PACKAGE)
    s.launch()
    s.home(30)


def long_last_block(scene):
    """10. The movie row with a last movie wider than the view: Right reaches it with its marker
    still off screen, and Right again scrolls the marker whole into view. Back returns to Now."""
    s.post("_guide_long")
    fresh_home()
    everyone()
    focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
    key(20)
    focus_is(
        "the movie", lambda f: f.startswith("Glass City.") and f.endswith(". starts now. Movies")
    )
    key(22)
    focus_is("the long movie", lambda f: f.startswith("The Long Crossing.") and "2nd in line" in f)
    time.sleep(1)
    assert "Stops after 2 movies" not in texts(), (scene, "The marker waits off screen until Right")
    key(22)
    wait_text("Stops after 2 movies")
    focus_is("the long movie still", lambda f: f.startswith("The Long Crossing."))
    time.sleep(1)
    s.shot("guide-long-last-block" + ("-font-1.3" if FONT > 1 else ""))
    found = markers_whole(scene)
    print("Markers with a long last block:", found, flush=True)
    assert any(name.startswith("Stops after 2 movies") for name, _ in found), (scene, found)
    ruler_whole(scene)
    s.back()
    focus_is("the movie row's first block after Back", lambda f: f.startswith("Glass City."))
    s.post("_online")

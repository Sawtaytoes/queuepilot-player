"""Reading a screen that Compose draws: descriptions on the cards themselves, and a long page read
from its top to its end. A lazy page has only the cards near the screen in the view tree, so a
check that is about the whole page scrolls through it, as a viewer does.
"""

import re
import time
import xml.etree.ElementTree as ElementTree
from collections import Counter


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))


def raise_descriptions(root):
    """Compose reports a card's description on a child as large as the card, and leaves the card,
    which has the focus and the click, without one. This moves it to the card, where a View has
    it."""
    for card in root.iter("node"):
        if card.get("content-desc") or card.get("text"):
            continue
        if "true" not in (card.get("clickable"), card.get("focusable")):
            continue
        for child in card.findall("node"):
            if (
                child.get("content-desc")
                and not child.get("text")
                and len(child) == 0
                and child.get("bounds") == card.get("bounds")
                and "true" not in (child.get("clickable"), child.get("focusable"))
            ):
                card.set("content-desc", child.get("content-desc"))
                child.set("content-desc", "")
                break
    return root


def words(node):
    return node.get("content-desc") or node.get("text") or ""


def page_nodes(root, height):
    """The nodes right of the rail that have words and are whole on the screen, top to bottom."""
    nodes = list(root.iter("node"))
    rail = next((n for n in nodes if n.get("content-desc", "").startswith("Navigation, ")), None)
    in_rail = {id(n) for n in rail.iter("node")} if rail is not None else set()
    return [
        n
        for n in nodes
        if id(n) not in in_rail
        and words(n)
        and len(bounds(n)) == 4
        and 0 < bounds(n)[1] < bounds(n)[3] < height
    ]


def moved_by(before, after):
    """How many pixels the page moved up between two reads, or None when they share no words."""

    def places(nodes):
        keys = [(bounds(n)[0], n.get("class"), words(n)) for n in nodes]
        once = Counter(keys)
        return {k: bounds(n)[1] for k, n in zip(keys, nodes, strict=True) if once[k] == 1}

    old, new = places(before), places(after)
    votes = Counter(old[k] - new[k] for k in old.keys() & new.keys())
    return votes.most_common(1)[0][0] if votes else None


def read_page(smoke):
    """Every node with words on the page, in reading order, with bounds measured from the page's
    top. The page is left at its top."""
    width, height = map(
        int, re.findall(r"(\d+)x(\d+)", smoke.adb("shell", "wm", "size").decode())[-1]
    )

    def swipe(start, end):
        x = str(int(width * 0.91))
        smoke.adb(
            *("shell", "input", "swipe", x, str(int(height * start)), x, str(int(height * end))),
            "500",
        )
        time.sleep(0.7)
        return page_nodes(smoke.screen(), height)

    def to_top(now):
        for _ in range(40):
            last, now = now, swipe(0.3, 0.85)
            if moved_by(last, now) == 0:
                return now
        raise AssertionError("The page never reached its top")

    now = to_top(page_nodes(smoke.screen(), height))
    found = {}
    top = 0
    for _ in range(40):
        for node in now:
            x1, y1, x2, y2 = bounds(node)
            place = (y1 + top, x1, node.get("class", ""), words(node))
            if place not in found:
                whole = f"[{x1},{y1 + top}][{x2},{y2 + top}]"
                found[place] = ElementTree.Element(node.tag, {**node.attrib, "bounds": whole})
        last, now = now, swipe(0.8, 0.35)
        step = moved_by(last, now)
        assert step is not None, "Two reads of the page share no words"
        if step == 0:
            to_top(now)
            return [found[place] for place in sorted(found)]
        top += step
    raise AssertionError("The page never reached its end")


def order(smoke, *labels):
    """The labels appear in this order on the page, top to end. Returns every text of the page."""
    found = [n.get("text", "") for n in read_page(smoke)]
    missing = [label for label in labels if label not in found]
    assert not missing, ("Missing from the page", missing, found)
    at = [found.index(label) for label in labels]
    assert at == sorted(at), ("Out of order", labels, at)
    return found

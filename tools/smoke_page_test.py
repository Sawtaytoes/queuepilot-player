"""Tests for smoke_page.py, which reads the screens that Compose draws."""

import unittest
import xml.etree.ElementTree as ET

import smoke_page


def node(bounds, children="", **attributes):
    given = "".join(f' {k.replace("_", "-")}="{v}"' for k, v in attributes.items())
    return f'<node bounds="{bounds}"{given}>{children}</node>'


def page(names, top, card=200, height=1000):
    """A screen that shows the part of a page of 200-pixel cards that starts at top."""
    cards = "".join(
        node(f"[100,{at * card + 20 - top}][900,{(at + 1) * card - top}]", text=name)
        for at, name in enumerate(names)
        if at * card - top < height and (at + 1) * card - top > 0
    )
    rail = node("[0,1][90,999]", node("[0,10][90,60]", text="Home"), content_desc="Navigation, x")
    return ET.fromstring("<hierarchy>" + rail + cards + "</hierarchy>")


class Screen:
    """A page that scrolls when it is swiped, as smoke.py shows it."""

    def __init__(self, names, top):
        self.names, self.top = names, top

    def adb(self, *args):
        if args[1] == "wm":
            return b"Physical size: 1000x1000"
        moved = self.top + int(args[4]) - int(args[6])
        self.top = max(0, min(moved, len(self.names) * 200 - 990))
        return b""

    def screen(self):
        return page(self.names, self.top)


class SmokePageTest(unittest.TestCase):
    def test_a_card_gets_the_description_of_the_child_that_covers_it(self):
        fake = node("[0,0][10,10]", content_desc="Glass City")
        root = ET.fromstring(
            node("[0,0][10,10]", node("[1,1][5,5]", text="1") + fake, focusable="true")
        )
        smoke_page.raise_descriptions(root)
        self.assertEqual("Glass City", root.get("content-desc"))
        self.assertEqual(1, sum(bool(n.get("content-desc")) for n in root.iter("node")))

    def test_other_descriptions_stay_where_they_are(self):
        for inner in (
            node("[1,1][5,5]", content_desc="A picture"),
            node("[0,0][10,10]", content_desc="A button", clickable="true"),
        ):
            root = ET.fromstring(node("[0,0][10,10]", inner, focusable="true"))
            smoke_page.raise_descriptions(root)
            self.assertIsNone(root.get("content-desc"))

    def test_a_long_page_is_read_once_from_top_to_end(self):
        smoke_page.time.sleep = lambda _seconds: None
        names = [f"Film {i}" for i in range(23)]
        screen = Screen(names, 1300)
        found = smoke_page.read_page(screen)
        self.assertEqual(names, [n.get("text") for n in found])
        self.assertEqual(
            [i * 200 + 20 for i in range(23)], [smoke_page.bounds(n)[1] for n in found]
        )
        self.assertEqual(0, screen.top)

    def test_a_row_reads_card_by_card_whatever_the_height_of_its_words(self):
        first = node("[100,400][400,800]", node("[110,760][300,790]", text="A"), clickable="true")
        second = node("[500,400][800,800]", node("[510,740][700,770]", text="B"), clickable="true")
        root = ET.fromstring("<hierarchy>" + first + second + "</hierarchy>")
        places = smoke_page.card_places(root)
        read = sorted(root.iter("node"), key=lambda n: places[id(n)])
        self.assertEqual(["A", "B"], [n.get("text") for n in read if n.get("text")])


if __name__ == "__main__":
    unittest.main()

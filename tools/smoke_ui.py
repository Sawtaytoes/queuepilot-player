"""Image, cast-photo, people-picker, Display size, and PIN helpers shared by tools/smoke.py."""

import re
import struct
import time
import zlib
from collections import Counter


def cast_photos(smoke, *names):
    """A cast card's portrait is described only after its image has been decoded and shown."""
    for _ in range(20):
        described = {n.get("content-desc", "") for n in smoke.screen().iter("node")}
        if all("Photo of " + name in described for name in names):
            return
        time.sleep(0.5)
    raise AssertionError(
        "Missing cast photos: " + ", ".join(n for n in names if "Photo of " + n not in described)
    )


def pixels(png):
    """Decode an 8-bit RGB or RGBA screencap PNG into (width, height, step, rows of bytes)."""
    assert png[:8] == b"\x89PNG\r\n\x1a\n"
    at = 8
    data = b""
    while at < len(png):
        size, kind = struct.unpack(">I4s", png[at : at + 8])
        body = png[at + 8 : at + 8 + size]
        at += 12 + size
        if kind == b"IHDR":
            width, height, depth, color = struct.unpack(">IIBB", body[:10])
        elif kind == b"IDAT":
            data += body
    assert depth == 8 and color in (2, 6), (depth, color)
    step = 4 if color == 6 else 3
    stride = width * step
    raw = zlib.decompress(data)
    rows = []
    previous = bytearray(stride)
    for y in range(height):
        kind = raw[y * (stride + 1)]
        line = bytearray(raw[y * (stride + 1) + 1 : (y + 1) * (stride + 1)])
        for x in range(stride):
            a = line[x - step] if x >= step else 0
            b = previous[x]
            c = previous[x - step] if x >= step else 0
            if kind == 1:
                line[x] = (line[x] + a) & 255
            elif kind == 2:
                line[x] = (line[x] + b) & 255
            elif kind == 3:
                line[x] = (line[x] + (a + b) // 2) & 255
            elif kind == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(bytes(line))
        previous = line
    return width, height, step, rows


def ink(image, box):
    """The share of pixels inside box that differ clearly from the box's most common color."""
    width, height, step, rows = image
    x1, y1, x2, y2 = box
    colors = [
        rows[y][x * step : x * step + 3]
        for y in range(max(0, y1), min(height, y2))
        for x in range(max(0, x1), min(width, x2))
    ]
    if not colors:
        return 0
    ground = Counter(colors).most_common(1)[0][0]
    return sum(1 for c in colors if sum(abs(c[i] - ground[i]) for i in range(3)) > 90) / len(colors)


def choose_people(smoke, *names):
    """From Watching: Who's watching, pick exactly these fixture people (none for Everyone), Show,
    then Watching again. The choice is the people filter that Home and Watching read."""
    smoke.click("Who's watching")
    smoke.contains("Who's watching?")
    time.sleep(1)

    def state(name):
        node = next(
            (
                n
                for n in smoke.screen().iter("node")
                if n.get("clickable") == "true"
                and any(c.get("content-desc") == name for c in n.iter("node"))
            ),
            None,
        )
        return node.get("state-desc") if node is not None else None

    if state("Everyone") != "Selected":
        smoke.click("Everyone")
    for name in names:
        smoke.click(name)
        for _ in range(10):
            if state(name) == "Selected":
                break
            time.sleep(0.4)

    def focused_label():
        node = next((n for n in smoke.screen().iter("node") if n.get("focused") == "true"), None)
        return (
            next(
                (
                    (c.get("content-desc") or c.get("text"))
                    for c in node.iter("node")
                    if (c.get("content-desc") or c.get("text"))
                ),
                "",
            )
            if node is not None
            else ""
        )

    for _ in range(6):
        if focused_label().startswith("Show "):
            break
        smoke.adb("shell", "input", "keyevent", "20")
        time.sleep(0.5)
    assert focused_label().startswith("Show "), ("Down reaches the Show button", focused_label())
    smoke.adb("shell", "input", "keyevent", "23")
    time.sleep(1)
    smoke.home(30)
    smoke.click("Watching")
    smoke.contains("Your watching queues")


def choose_display_size(smoke, percent):
    """Chooses percent in the open Display size panel with the remote, as a person does."""
    target = f"{percent}%"
    where = ""
    for _ in range(30):
        found = list(smoke.screen().iter("node"))
        rows = [
            n.get("content-desc")
            for n in found
            if re.fullmatch(r"\d+%|Auto · \d+%", n.get("content-desc") or "")
        ]
        now = next((n for n in found if n.get("focused") == "true"), None)
        where = (now.get("content-desc") or now.get("text") or "") if now is not None else ""
        if where == target:
            smoke.adb("shell", "input", "keyevent", "23")
            break
        if where in rows and target in rows:
            code = "20" if rows.index(target) > rows.index(where) else "19"
        else:
            code = "19" if where == "Cancel" else "20"
        smoke.adb("shell", "input", "keyevent", code)
        time.sleep(0.3)
    else:
        raise AssertionError(
            f"Remote focus did not reach {target} in the Display size panel; it is on {where!r}\n"
            + smoke.text()
        )
    for _ in range(10):
        if "Make everything smaller" not in smoke.text():
            return
        time.sleep(0.5)
    raise AssertionError(
        f"The Display size panel stayed open after OK on {target}\n" + smoke.text()
    )


def enter_pin(smoke, value):
    assert not any(n.get("class") == "android.widget.EditText" for n in smoke.screen().iter("node"))
    smoke.shot("profile-pin")
    for digit in value:
        smoke.click(digit)
    smoke.click("Continue")


def click(smoke, label):
    print("Click:", label, flush=True)
    width, height = map(
        int, re.findall(r"(\d+)x(\d+)", smoke.adb("shell", "wm", "size").decode())[-1]
    )
    for _ in range(6):
        root = smoke.screen()
        node = next(
            (
                n
                for n in root.iter("node")
                if n.get("content-desc", "").casefold() == label.casefold()
                and n.get("enabled") != "false"
            ),
            None,
        )
        if node is None:
            node = next(
                (
                    n
                    for n in root.iter("node")
                    if n.get("text", "").casefold() == label.casefold()
                    and n.get("enabled") != "false"
                ),
                None,
            )
        if node is not None:
            x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", node.get("bounds")))
            # A row that scrolls has controls past its visible edge, where no tap lands: the tree
            # reports their left side right of their right side, or their top below their bottom.
            if 0 <= (y1 + y2) // 2 < height and y1 < y2 and 0 <= x1 < x2 <= width:
                smoke.adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
                time.sleep(0.5)
                return
        smoke.adb(
            "shell",
            "input",
            "swipe",
            str(int(width * 0.91)),
            str(int(height * 0.84)),
            str(int(width * 0.91)),
            str(int(height * 0.33)),
            "300",
        )
        time.sleep(0.3)
    raise AssertionError("Missing control: " + label + "\n" + smoke.text())


def wait_until_still(smoke):
    """Until two readings in a row show the same page, five at most. A library's Recently Added row
    arrives after its cards and moves them down, and a tap at a card's old place misses it."""
    before = None
    for _ in range(5):
        now = [
            (n.get("content-desc"), n.get("text"), n.get("bounds")) for n in smoke.screen().iter()
        ]
        if now == before:
            return
        before = now
        time.sleep(0.2)


def open_library(smoke, name):
    """Tap a library card by name; the rail's entry of the same name is not a library card."""
    print("Open library:", name, flush=True)
    for _ in range(20):
        root = smoke.screen()
        rail = next(
            (n for n in root.iter("node") if n.get("content-desc", "").startswith("Navigation")),
            None,
        )
        in_rail = {id(n) for n in rail.iter("node")} if rail is not None else set()
        node = next(
            (
                n
                for n in root.iter("node")
                if n.get("content-desc") == name and id(n) not in in_rail
            ),
            None,
        )
        if node is not None:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            smoke.adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
            time.sleep(0.5)
            wait_until_still(smoke)
            return
        time.sleep(0.5)
    raise AssertionError("Missing library: " + name + "\n" + smoke.text())


RESUMED_LINE = re.compile(r"mResumedActivity|topResumedActivity|ResumedActivity:|^\s*Resumed:")


def activity_records(dump, package):
    """Each activity record of `package` in `dumpsys activity -a activities`, as its text block."""
    component = re.compile(r"(?<![\w.])" + re.escape(package) + r"/")
    return [
        block
        for block in re.split(r"\n\s*\* Hist #", dump)[1:]
        if component.search(block.split("\n", 1)[0])
    ]


def record_state(block):
    """The lifecycle state an activity record reports on its own state line, or None."""
    found = re.search(r"(?m)^\s*m?[sS]tate=([A-Z_]+)\b", block)
    return found.group(1) if found else None


def resumed_activities(smoke, dump=None):
    """The resumed-activity lines of `dumpsys activity activities`."""
    dump = (
        dump
        if dump is not None
        else smoke.adb("shell", "dumpsys", "activity", "activities").decode(errors="replace")
    )
    return [line.strip() for line in dump.splitlines() if RESUMED_LINE.search(line)]


def is_in_front(package, lines):
    """Whether these resumed-activity lines include one of the app's activities."""
    return any(package + "/" in line for line in lines)


def wait_backgrounded(smoke, seconds=15):
    """Home has taken effect: some activity is resumed, and none of it is the app's."""
    lines = []
    for _ in range(seconds * 2):
        lines = resumed_activities(smoke)
        if lines and not is_in_front(smoke.PACKAGE, lines):
            return
        time.sleep(0.5)
    raise AssertionError("The app did not leave the screen after Home", lines)


def wait_stopped(smoke, seconds=20):
    """Android has stopped every activity of the app after Home, so its onStop ran."""
    blocks = []
    for _ in range(seconds * 2):
        blocks = activity_records(
            smoke.adb("shell", "dumpsys", "activity", "-a", "activities").decode(errors="replace"),
            smoke.PACKAGE,
        )
        if blocks and all(record_state(block) == "STOPPED" for block in blocks):
            return
        time.sleep(0.5)
    raise AssertionError(
        "Android did not stop the app after Home", [block[:1500] for block in blocks]
    )

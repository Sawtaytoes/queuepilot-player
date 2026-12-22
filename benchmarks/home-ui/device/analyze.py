"""Turns the raw files of run.sh into numbers. The same code reads all three apps.

python3 analyze.py <directory of raw files>
"""

import json
import re
import sys
from itertools import pairwise
from pathlib import Path

VSYNC = 1e9 / 59.94
# Android key codes for up, down, left, and right, as a change of row and of column.
MOVES = {19: (-1, 0), 20: (1, 0), 21: (0, -1), 22: (0, 1)}
SCENES = ("vertical", "singles", "held", "mixed")
# Columns of a frame row in Probe.java.
INTENDED, STARTED, TOTAL = 0, 1, 2
# The parts of a frame that run on the main thread, up to the end of drawing.
MAIN_PARTS = slice(3, 8)


def percentile(values, share):
    if not values:
        return None
    ordered = sorted(values)
    at = (len(ordered) - 1) * share
    low = int(at)
    high = min(low + 1, len(ordered) - 1)
    return ordered[low] + (ordered[high] - ordered[low]) * (at - low)


def presents(path):
    """Each buffer's queue time and actual presentation time, from SurfaceFlinger."""
    rows = {}
    for line in path.read_text().splitlines():
        parts = line.split("\t")
        if len(parts) == 3 and 0 < int(parts[1]) < 2**62:
            rows[int(parts[0])] = int(parts[1])
    return sorted(rows.items())


def frame_of(ring_time, frames):
    """The frame that shows a ring recorded at ring_time: the first whose drawing ends after it.

    Compose can record a drawing while it handles the key, before the frame that shows it starts.
    """
    return next((row for row in frames if row[INTENDED] + sum(row[MAIN_PARTS]) >= ring_time), None)


def presented(frame, shown):
    """When the frame's buffer reached the display, or None if SurfaceFlinger's record lost it."""
    start, end = frame[STARTED], frame[INTENDED] + frame[TOTAL]
    # The buffer is queued inside the frame's swap, so between its start and its end.
    found = [at for queued, at in shown if start < queued <= end + 500_000]
    return found[-1] if found else None


def frame_numbers(frames):
    durations = [row[TOTAL] / 1e6 for row in frames]
    count = len(durations)
    return {
        "frames": count,
        "p50": percentile(durations, 0.5),
        "p90": percentile(durations, 0.9),
        "p95": percentile(durations, 0.95),
        "p99": percentile(durations, 0.99),
        "over16": 100 * sum(value > 16.7 for value in durations) / count,
        "over33": 100 * sum(value > 33.3 for value in durations) / count,
        # The frame started one or more refreshes after the one it was meant for.
        "missedVsync": 100
        * sum(row[STARTED] - row[INTENDED] > VSYNC / 2 for row in frames)
        / count,
    }


def skipped_refreshes(shown):
    """Refreshes that showed an old picture while something was moving (gaps under 100 ms)."""
    times = [at for _, at in shown]
    gaps = [round((b - a) / VSYNC) for a, b in pairwise(times)]
    moving = [gap for gap in gaps if 1 <= gap <= 6]
    return 100 * sum(gap - 1 for gap in moving) / max(1, sum(moving))


def key_numbers(run, shown):
    frames = sorted(run["frames"])
    keys, focuses, rings = run["keys"], run["focuses"], run["rings"]
    latency, to_focus, unmoved, unringed, unmatched, astray = [], [], 0, 0, 0, 0
    place = None
    for index, (event_time, dispatched, code) in enumerate(keys):
        until = keys[index + 1][1] if index + 1 < len(keys) else float("inf")
        moved = [row for row in focuses if dispatched <= row[0] < until]
        if not moved:
            unmoved += 1
            continue
        focus_time, row, column = moved[-1]
        # A vertical move may land on any column; a move the other way is a mistake.
        if place and code in MOVES:
            down, right = MOVES[code]
            astray += (row - place[0]) * down < 0 or (right != 0 and row != place[0])
        place = (row, column)
        to_focus.append((focus_time - event_time) / 1e6)
        own = [ring for ring in rings if ring[0] >= focus_time and ring[2:] == [row, column]]
        later = [ring for ring in rings if ring[0] >= focus_time]
        # Focus left before the ring was drawn: the viewer waits for the next ring that is.
        if not own or own[0] is not later[0]:
            unringed += 1
        if not later:
            continue
        frame = frame_of(later[0][0], frames)
        at = presented(frame, shown) if frame else None
        if at is None:
            unmatched += 1
        else:
            latency.append((at - event_time) / 1e6)
    return latency, {
        "keys": len(keys),
        "unmoved": unmoved,
        "unringed": unringed,
        "astray": astray,
        "unmatched": unmatched,
        "keyToFocus50": percentile(to_focus, 0.5),
    }


def stalls(messages):
    durations = [row[1] / 1e6 for row in messages]
    return (
        {
            "p95": percentile(durations, 0.95),
            "longest": max(durations),
            "over16": sum(value > 16.7 for value in durations),
            "busyMs": sum(durations),
        }
        if durations
        else None
    )


def memory(path):
    text = path.read_text()
    return int(re.search(r"TOTAL PSS:\s+(\d+)", text)[1]) / 1024


def read_app(directory, name):
    """The installed app, from `gfxinfo framestats`: the same frame times, but no ring."""
    result = {"name": name, "scenes": {}}
    for scene in ("app-home", "app-grid"):
        rows = set((directory / f"{name}.{scene}.framestats").read_text().split())
        frames = []
        for line in sorted(rows):
            values = [int(value) for value in line.strip(",").split(",")]
            # A nonzero flag marks a frame that Android leaves out of its own statistics.
            if values[0] == 0:
                frames.append([values[1], values[2], values[13] - values[1]])
        result["scenes"][scene] = frame_numbers(frames)
    start = (directory / f"{name}.start").read_text()
    result["all"] = {
        "totalTime": int(re.search(r"TotalTime: (\d+)", start)[1]),
        "pssOpen": memory(directory / f"{name}.open"),
        "pssAfter": memory(directory / f"{name}.after"),
    }
    return result


def read_run(directory, name):
    if name.endswith("-app"):
        return read_app(directory, name)
    result = {"name": name, "scenes": {}}
    everything, latencies = [], []
    for scene in SCENES:
        path = directory / f"{name}.{scene}.json"
        run = json.loads(path.read_text())
        shown = presents(directory / f"{name}.{scene}.latency")
        latency, counts = key_numbers(run, shown)
        everything += run["frames"]
        latencies += latency
        result["scenes"][scene] = {
            **frame_numbers(run["frames"]),
            "skippedRefreshes": skipped_refreshes(shown),
            "ring50": percentile(latency, 0.5),
            "ring95": percentile(latency, 0.95),
            **counts,
            "droppedReports": run["droppedReports"],
            "mainStalls": stalls(run["mainMessages"]),
            "jsStalls": stalls(run["jsMessages"]),
        }
    start = (directory / f"{name}.start").read_text()
    posters = re.search(r"sinceStart=(\d+) sinceProcess=(\d+)", start)
    result["all"] = {
        **frame_numbers(everything),
        "ring50": percentile(latencies, 0.5),
        "ring95": percentile(latencies, 0.95),
        "unmoved": sum(scene["unmoved"] for scene in result["scenes"].values()),
        "unringed": sum(scene["unringed"] for scene in result["scenes"].values()),
        "astray": sum(scene["astray"] for scene in result["scenes"].values()),
        "totalTime": int(re.search(r"TotalTime: (\d+)", start)[1]),
        "posters": int(posters[1]) if posters else None,
        "pssOpen": memory(directory / f"{name}.open"),
        "pssAfter": memory(directory / f"{name}.after"),
    }
    return result


def main():
    directory = Path(sys.argv[1])
    names = sorted(path.name[:-6] for path in directory.glob("*.start"))
    for name in names:
        run = read_run(directory, name)
        for part, numbers in {"all": run["all"], **run["scenes"]}.items():
            print(
                name,
                part,
                {
                    key: round(value, 1) if isinstance(value, float) else value
                    for key, value in numbers.items()
                    if value is not None
                },
            )


if __name__ == "__main__":
    main()

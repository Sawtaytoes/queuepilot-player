"""Finds missing cards in the recordings of record.sh, from pixels, the same way for every app.

    python3 blanks.py <recording.mp4>...

A resting row has dark strips of at most 16 dp between posters and 95 dp between rows. A dark
patch of 60 x 130 dp inside the rows is therefore a card that is missing, or, in the
placeholder's lighter color, a card whose picture is not there yet.
"""

import json
import subprocess
import sys
from pathlib import Path

WIDTH, HEIGHT, DP = 240, 135, 4
LEFT, TOP = 120 // DP, 216 // DP
PATCH_WIDTH, PATCH_HEIGHT = 60 // DP, 128 // DP
PICTURE, PLACEHOLDER = 80, 34


def frames(path):
    command = [
        "ffmpeg",
        "-loglevel",
        "error",
        "-i",
        path,
        "-vf",
        f"scale={WIDTH}:{HEIGHT}:flags=area",
        "-fps_mode",
        "passthrough",
        "-f",
        "rawvideo",
        "-pix_fmt",
        "rgb24",
        "-",
    ]
    with subprocess.Popen(command, stdout=subprocess.PIPE) as process:
        while len(frame := process.stdout.read(WIDTH * HEIGHT * 3)) == WIDTH * HEIGHT * 3:
            yield frame


def dark_patch(frame):
    """None, 'missing', or 'placeholder' for the first dark patch in the rows."""
    run = [0] * WIDTH
    for y in range(TOP, HEIGHT):
        wide = 0
        for x in range(LEFT, WIDTH):
            at = (y * WIDTH + x) * 3
            run[x] = run[x] + 1 if max(frame[at : at + 3]) < PICTURE else 0
            wide = wide + 1 if run[x] >= PATCH_HEIGHT else 0
            if wide >= PATCH_WIDTH:
                middle = ((y - PATCH_HEIGHT // 2) * WIDTH + x - PATCH_WIDTH // 2) * 3
                return "missing" if max(frame[middle : middle + 3]) < PLACEHOLDER else "placeholder"
    return None


def scan(path):
    found = [dark_patch(frame) for frame in frames(path)]
    return {
        "recording": Path(path).name,
        "frames": len(found),
        "missing": found.count("missing"),
        "placeholder": found.count("placeholder"),
    }


def main():
    for path in sys.argv[1:]:
        print(json.dumps(scan(path)))


if __name__ == "__main__":
    main()

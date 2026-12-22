#!/usr/bin/env python3
"""Makes dolby-vision-7.mkv: the fixture's test picture as HEVC, marked as Dolby Vision profile 7.

FFmpeg writes no such mark, so the file is made with a track title of exactly the length of
Matroska's Dolby Vision element, which then takes the title's place. The picture is ordinary HEVC,
as the base picture of a real profile 7 file is.

Usage: dolby_vision_fixture.py <fixture directory>, which holds sample.mp4."""

import subprocess
import sys
from pathlib import Path

PROFILE, LEVEL, HDR10_COMPATIBLE = 7, 6, 6
# DOVIDecoderConfigurationRecord: version 1.0, then the profile, the level, and three flags for
# the extra data, the second layer, and the base picture; 24 bytes in all.
RECORD = bytes(
    [1, 0, PROFILE << 1 | LEVEL >> 5, (LEVEL & 31) << 3 | 0b111, HDR10_COMPATIBLE << 4]
) + bytes(19)
ADD_ID_TYPE = b"\x41\xe7\x84" + b"dvcC"
ADD_ID_DATA = b"\x41\xed" + bytes([0x80 | len(RECORD)]) + RECORD
PAYLOAD = ADD_ID_TYPE + ADD_ID_DATA
MAPPING, NAME = b"\x41\xe4", b"\x53\x6e"


def main():
    root = Path(sys.argv[1])
    output = root / "dolby-vision-7.mkv"
    title = "D" * len(PAYLOAD)
    command = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-i", root / "sample.mp4"]
    command += ["-map", "0:v", "-map", "0:a", "-c:v", "libx265", "-preset", "ultrafast"]
    command += ["-x265-params", "log-level=error:pools=2", "-pix_fmt", "yuv420p", "-c:a", "copy"]
    # Without checksums, the changed track list needs no new one.
    command += ["-metadata:s:v:0", "title=" + title, "-write_crc32", "0", "-y", output]
    subprocess.run(command, check=True)
    size = bytes([0x80 | len(PAYLOAD)])
    data = output.read_bytes()
    placeholder = NAME + size + title.encode()
    assert data.count(placeholder) == 1, "FFmpeg wrote the track title differently"
    output.write_bytes(data.replace(placeholder, MAPPING + size + PAYLOAD))


if __name__ == "__main__":
    main()

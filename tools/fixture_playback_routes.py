"""Playback: the timeline, subtitle files, seek thumbnails, artwork, conversion, the video itself,
and the PUT that saves a stream choice.
"""

import contextlib
import time
from urllib.parse import parse_qs, urlparse

import fixture_state as state
from fixture_media import CONVERSION, EXTERNAL_PORTRAIT, EXTERNAL_SRT, bif


def get(handler, path, parsed):
    """Returns True when it answered."""
    if path == "/:/timeline":
        handler.respond("<MediaContainer/>")
        return True
    if path == "/library/streams/9005" and state.plex_tracks == "external":
        handler.respond(EXTERNAL_SRT, "application/x-subrip")
        return True
    if path in ("/library/parts/1102/indexes/sd", "/library/parts/1103/indexes/sd"):
        handler.respond(bif(), "application/octet-stream")
        return True
    if path == "/photo/:/transcode":
        width = int(parse_qs(parsed.query).get("width", ["240"])[0])
        art = parse_qs(parsed.query).get("url", [""])[0]
        name = (
            art.split("/")[-1]
            if art in ("/art/nadia.jpg", "/art/omar.jpg", EXTERNAL_PORTRAIT)
            else ("high.jpg" if width > 240 else "low.jpg")
        )
        data = (state.ROOT / name).read_bytes()
        handler.respond(data, "image/jpeg")
        return True
    if path == CONVERSION + "/decision":
        state.decision_gate.wait(60)
        if state.conversion_refused:
            handler.respond(
                '<MediaContainer size="0" generalDecisionCode="2000" generalDecisionText="Conversion is turned off on this server." transcodeDecisionCode="2000"/>'
            )
            return True
        handler.respond(
            '<MediaContainer size="1" generalDecisionCode="1001" generalDecisionText="Direct play not available; Conversion OK." transcodeDecisionCode="1001" transcodeDecisionText="Video and audio are being converted." mdeDecisionCode="1001"/>'
        )
        return True
    if path == CONVERSION + "/start.m3u8":
        # Like Plex: a master playlist that names the session's media playlist.
        session = parse_qs(parsed.query).get("session", [""])[0]
        handler.respond(
            f'#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=4000000,RESOLUTION=1280x720,CODECS="avc1.64001f,mp4a.40.2"\nsession/{session}/base/index.m3u8\n',
            "application/vnd.apple.mpegurl",
        )
        return True
    # An unplayable file is still sent, so the app asks for the conversion whose pieces are refused.
    is_playable_file = path == "/video/sample.mp4" and state.video_fixture != "unplayable.wmv"
    if state.is_video_refused and (is_playable_file or path.endswith(".ts")):
        handler.respond("busy", code=503)
        return True
    if path.startswith(CONVERSION + "/session/"):
        name = path.rsplit("/", 1)[-1]
        file = state.ROOT / "conversion" / name
        if "/" in name or not file.is_file():
            handler.respond("missing", code=404)
            return True
        with contextlib.suppress(BrokenPipeError, ConnectionResetError):
            handler.respond(
                file.read_bytes(),
                "application/vnd.apple.mpegurl" if name.endswith(".m3u8") else "video/mp2t",
            )
        return True
    if path in (CONVERSION + "/ping", CONVERSION + "/stop"):
        handler.respond("")
        return True
    if path == "/video/sample.mp4":
        data = (state.ROOT / state.video_fixture).read_bytes()
        start = 0
        end = len(data) - 1
        range_header = handler.headers.get("Range", "")
        if range_header.startswith("bytes="):
            values = range_header[6:].split("-")
            start = int(values[0])
            end = min(int(values[1]), end) if values[1] else end
            if start > end:
                handler.send_response(416)
                handler.send_header("Content-Range", f"bytes */{len(data)}")
                handler.send_header("Content-Length", "0")
                handler.end_headers()
                return True
        handler.send_response(206 if range_header else 200)
        handler.send_header(
            "Content-Type",
            "video/x-matroska"
            if state.video_fixture.endswith(".mkv")
            else "video/x-ms-asf"
            if state.video_fixture.endswith(".wmv")
            else "video/mp4",
        )
        handler.send_header("Accept-Ranges", "bytes")
        handler.send_header("Content-Length", str(end - start + 1))
        if range_header:
            handler.send_header("Content-Range", f"bytes {start}-{end}/{len(data)}")
        handler.end_headers()
        try:
            # A slow network, for the playback stats probe: 16 KiB at a time, paced. The rate is
            # read once per chunk, so a reset to full speed mid-response sends the rest at once.
            at = start
            while at <= end:
                pace = state.video_bps
                if not pace:
                    handler.wfile.write(data[at : end + 1])
                    break
                chunk = data[at : min(at + 16384, end + 1)]
                if not chunk:
                    break
                handler.wfile.write(chunk)
                at += len(chunk)
                time.sleep(len(chunk) * 8 / pace)
        except (BrokenPipeError, ConnectionResetError):
            pass
        return True
    return False


def put(handler):
    """PUT /library/parts/<id>: Plex saves the profile's audio and subtitle choice for the part."""
    parsed = urlparse(handler.path)
    path = parsed.path
    query = parse_qs(parsed.query)
    token = handler.headers.get("X-Plex-Token", "")
    profile = {"fixture-ada": "ada", "fixture-grace": "grace", "fixture-morgan": "morgan"}.get(
        token, "unknown"
    )
    # Recorded with the reads, so plex_mark_check.py sees the writes' mark too.
    state.requests.append(
        {
            "path": path,
            "query": query,
            "isMarked": query.get("queuepilot-client") == ["tv"],
            "isCheck": handler.headers.get("X-Fixture-Check") == "1",
            "range": "",
            "profile": profile,
            "method": "PUT",
        }
    )
    if profile == "unknown":
        handler.respond("denied", code=401)
        return
    if path != "/library/parts/1102":
        handler.respond("missing", code=404)
        return
    state.stream_saves.append({"path": path, "query": query, "profile": profile})
    if "audioStreamID" in query:
        state.stream_choice["audio"] = int(query["audioStreamID"][0])
    if "subtitleStreamID" in query:
        state.stream_choice["subtitle"] = int(query["subtitleStreamID"][0])
    handler.respond("")

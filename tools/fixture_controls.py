"""The test controls: the routes that start with /_. A POST sets a switch or resets; a GET reads
what the server recorded. fixture_guide.py holds the guide's own.
"""

import json

import fixture_connections
import fixture_guide
import fixture_state as state
from fixture_media import STREAM_CHOICES


def post(handler, path):
    """Returns True when the path was a switch."""
    if path == "/_offline":
        state.offline = True
        handler.respond("ok")
        return True
    if path == "/_ass":
        state.video_fixture = "styled.mkv"
        handler.respond("ok")
        return True
    if path.startswith("/_video_kbps/"):
        state.video_bps = int(path.rsplit("/", 1)[1]) * 1000
        handler.respond("ok")
        return True
    if path == "/_tracks":
        state.video_fixture = "tracks.mkv"
        handler.respond("ok")
        return True
    if path == "/_unnamed_tracks":
        state.video_fixture = "tracks.mp4"
        handler.respond("ok")
        return True
    if path == "/_markers":
        state.markers = True
        handler.respond("ok")
        return True
    if path == "/_unplayable":
        state.video_fixture = "unplayable.wmv"
        handler.respond("ok")
        return True
    # A file Media3 opens whose audio this TV can't decode: the video alone can be ready.
    if path == "/_unsupported_audio":
        state.video_fixture = "unsupported-audio.mkv"
        handler.respond("ok")
        return True
    # Dolby Vision profile 7, which this TV plays as the HEVC inside.
    if path == "/_dolby_vision":
        state.video_fixture = "dolby-vision-7.mkv"
        handler.respond("ok")
        return True
    if path == "/_hold_decision":
        state.decision_gate.clear()
        handler.respond("ok")
        return True
    if path == "/_release_decision":
        state.decision_gate.set()
        handler.respond("ok")
        return True
    if path == "/_hold_next_session":
        state.held_session["is_next"] = True
        state.session_gate.clear()
        handler.respond("ok")
        return True
    if path == "/_release_session":
        state.held_session["is_next"] = False
        state.session_gate.set()
        handler.respond("ok")
        return True
    if path in ("/_hold_unlock", "/_release_unlock"):
        (state.unlock_gate.clear() if path == "/_hold_unlock" else state.unlock_gate.set())
        handler.respond("ok")
        return True
    if path in ("/_conversion_refused", "/_conversion_allowed"):
        state.conversion_refused = path == "/_conversion_refused"
        handler.respond("ok")
        return True
    # Plex answers 503 for the video itself: the file, and a conversion's pieces.
    if path in ("/_refuse_video", "/_serve_video"):
        state.is_video_refused = path == "/_refuse_video"
        handler.respond("ok")
        return True
    if path.startswith("/_plex_tracks/"):
        state.plex_tracks = path.split("/")[-1]
        state.stream_choice = dict(STREAM_CHOICES[state.plex_tracks])
        state.video_fixture = "tracks.mkv"
        state.stream_saves.clear()
        handler.respond("ok")
        return True
    if path == "/_online":
        fixture_connections.disarm()
        state.decision_gate.set()
        state.unlock_gate.set()
        state.session_gate.set()
        state.held_session["is_next"] = False
        state.conversion_refused = False
        state.is_video_refused = False
        state.plex_tracks = ""
        state.stream_choice.clear()
        state.video_fixture = "sample.mp4"
        state.video_bps = 0
        state.markers = False
        state.offline = False
        state.cloud_offline = False
        state.native_offline = False
        state.watched_marks.clear()
        state.hide_extras = False
        fixture_guide.reset()
        handler.respond("ok")
        return True
    if path == "/_no_extras":
        state.hide_extras = True
        handler.respond("ok")
        return True
    if fixture_guide.post(handler, path):
        return True
    if path == "/_shuffled_lineup":
        state.shuffled.add("ada-watch")
        handler.respond("ok")
        return True
    if path == "/_long_next_title":
        state.long_next.add("ada-watch")
        handler.respond("ok")
        return True
    if path == "/_native_reset":
        fixture_connections.disarm(forget=True)
        state.shuffled.clear()
        state.long_next.clear()
        state.native_events.clear()
        state.native_sessions.clear()
        state.native_resume.clear()
        state.queue_marks.clear()
        state.native_starts.clear()
        state.history_requests.clear()
        state.queue_adds.clear()
        state.unlocks.clear()
        state.native_calls.clear()
        state.unlock_state.update(wrong=0, until=0.0)
        state.session_delay["seconds"] = 0
        state.remote_route["is_missing"] = False
        state.used_tickets.clear()
        fixture_guide.reset()
        handler.respond("ok")
        return True
    if path == "/_close_kept_session":
        fixture_connections.arm()
        handler.respond("ok")
        return True
    if path == "/_no_remote_starts":
        state.remote_route["is_missing"] = True
        handler.respond("ok")
        return True
    if path.startswith("/_session_delay/"):
        state.session_delay["seconds"] = float(path.split("/")[-1])
        handler.respond("ok")
        return True
    if path == "/_unlock_reset":
        state.unlocks.clear()
        state.unlock_state.update(wrong=0, until=0.0)
        handler.respond("ok")
        return True
    if path == "/_native_offline":
        state.native_offline = True
        handler.respond("ok")
        return True
    if path == "/_cloud_offline":
        state.cloud_offline = True
        handler.respond("ok")
        return True
    if path == "/_expire_next":
        state.expire_next = True
        handler.respond("ok")
        return True
    if path == "/_claim":
        if state.pins:
            state.pins[max(state.pins)]["claimed"] = True
        handler.respond("ok")
        return True
    return False


def get(handler, path):
    """Returns True when the path was a record."""
    if path == "/_native_events":
        handler.respond(json.dumps(state.native_events), "application/json")
        return True
    if path == "/_stream_saves":
        handler.respond(json.dumps(state.stream_saves), "application/json")
        return True
    if path == "/_native_starts":
        handler.respond(json.dumps(state.native_starts), "application/json")
        return True
    if path == "/_native_calls":
        handler.respond(json.dumps(state.native_calls), "application/json")
        return True
    if path == "/_kept_drops":
        handler.respond(json.dumps(fixture_connections.drops()), "application/json")
        return True
    if path == "/_history_requests":
        handler.respond(json.dumps(state.history_requests), "application/json")
        return True
    if path == "/_queue_adds":
        handler.respond(json.dumps(state.queue_adds), "application/json")
        return True
    if path == "/_queue_marks":
        handler.respond(
            json.dumps(
                [
                    {"setId": k[0], "ratingKey": k[1], "isWatched": v}
                    for k, v in state.queue_marks.items()
                ]
            ),
            "application/json",
        )
        return True
    if path == "/_requests":
        handler.respond(json.dumps(state.requests), "application/json")
        return True
    return False

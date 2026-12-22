"""Everything the fixture server's switches change and its checks read, in one module.

Every reader and writer uses `fixture_state.<name>` (imported as `state`). Never copy a name out
with `from fixture_state import ...`: a switch rebinds it, and the copy would keep the old value.
"""

import os
import threading
from pathlib import Path

ROOT = Path(os.environ.get("FIXTURE_ROOT", "/fixtures"))
requests = []
offline = False
cloud_offline = False
pins = {}
next_pin = 0
expire_next = False
native_events = []
# The conversion decision answers only while this is set: _hold_decision clears it and
# _release_decision sets it, so a check can act while the decision is outstanding.
decision_gate = threading.Event()
decision_gate.set()
# Held, a correct PIN's answer waits (POST /_hold_unlock) until /_release_unlock or /_online.
unlock_gate = threading.Event()
unlock_gate.set()
# Held, the next session request's answer waits (POST /_hold_next_session) until /_release_session.
held_session = {"is_next": False, "lock": threading.Lock()}
session_gate = threading.Event()
session_gate.set()
native_sessions = {}
# Like the engine, a new session for a queue starts where its previous session stopped.
native_resume = {}
native_offline = False
# Seconds a new queue session waits before it answers: a slow server, for remote_start_smoke.py.
session_delay = {"seconds": 0}
# A QueuePilot server from before card starts in the TV app: it has no /api/native/remote-starts.
remote_route = {"is_missing": False}
# The start tickets that already started a session.
used_tickets = set()
session_lock = threading.Lock()
video_fixture = "sample.mp4"
# The video's pace in bits per second, or 0 for full speed: POST /_video_kbps/<n>.
video_bps = 0
markers = False
# Plex's stream metadata for tracks.mkv: '' (none sent), 'selected' (Plex marks Commentary and
# Signs and songs), 'external' (Plex marks a subtitle file beside the media), or 'account' (Plex
# marks nothing, so the account's language settings decide).
plex_tracks = ""
# What Plex marks selected; PUT /library/parts/1102 changes it, as the real server does.
stream_choice = {}
stream_saves = []
# The universal transcoder refuses with a 2000-series code, as Plex does when conversion is off.
conversion_refused = False
is_video_refused = False
# Watched marks each profile set on a show or season through /:/scrobble and /:/unscrobble,
# by (token, ratingKey), so one profile's marks never show for another.
watched_marks = {}
# A check turns extras off to see a title without any; /_online turns them back on.
hide_extras = False
queue_adds = []
queue_marks = {}
# POST /_shuffled_lineup: Ada's episode queue draws a random-order lineup that moves between shows.
shuffled = set()
# POST /_long_next_title: the next item of Ada's episode queue has a title too long for Continue.
long_next = set()
native_starts = []
history_requests = []
unlocks = {}
unlock_state = {"wrong": 0, "until": 0.0}
native_calls = []

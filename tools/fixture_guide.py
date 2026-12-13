"""QueuePilot's TV guide rows for the fixture server: GET /api/native/guide/<setId>. Invented data.

One row per queue that fixture_server.py lists, in the shape of the server's answer,
{id, guide, error} (QueuePilot docs/native-tv.md):

- ada-watch: six episodes of two shows, the first in progress and a special between seasons; it
  stops after 6 episodes and runs past the right edge of the guide, so the guide scrolls sideways.
- movies-grace: one movie, then it stops ("Stops after this movie"). POST /_guide_long adds a
  second movie after it, 4 h 20 min long, wider than the guide's view, so its stop marker comes in
  only when Right is pressed on it ("Stops after 2 movies").
- friends-watch: the slow row. It answers after SLOW_SECONDS, with a movie in progress and one
  more, and QueuePilot adds more as the sitting plays.
- movies-ada: a Rules queue of three short films, each shorter than a block's minimum width, and
  no stop. POST /_guide_empty empties it (count 0, end "queue").
- movies-family: the failing row. It is locked on the TV (fixture_server.LOCKED), so without an
  unlock it has no guide and says why, as the server's authorizeQueue does. Unlocked, it is one
  movie and then the queue ends.

POST /_guide_fail makes the slow row fail as a Plex read does, after its wait.

POST /_guide_bedtimes_shared gives Ada and Grace one bedtime, 50 minutes from the switch, and
POST /_guide_bedtimes_split gives Ada that one and Grace one an hour later. people() serves them,
with TIME_ZONE, for GET /api/native/queues; by default nobody has a bedtime.

POST /_guide_hold holds every row's answer until POST /_guide_release, so a check can see rows
still loading. GET /_guide_calls lists each request with its headers' presence, start and end, and
the most requests that were open at once. /_online and /_native_reset call reset().
"""
import json
import threading
import time

SLOW_SECONDS = 4
# Six hours behind UTC all year, unlike the emulator's own UTC clock: a TV that read a bedtime on
# its own clock instead of this one would put the flag 6 hours off, and the checks would fail.
TIME_ZONE = 'Etc/GMT+6'
TIME_ZONE_OFFSET_HOURS = -6
LOCK_ERROR = 'This queue is locked. Enter the TV PIN to open it.'
PLEX_ERROR = "Plex couldn't read this queue's library. Try again later."
_lock = threading.Lock()
_released = threading.Event()
_released.set()
_state = {'is_empty': False, 'is_failing': False, 'is_long': False, 'open': 0, 'most_open': 0, 'bedtimes': {}}
_calls = []


def reset():
    _released.set()
    with _lock:
        # A request still open from before the reset stays counted until it ends.
        _state.update(is_empty=False, is_failing=False, is_long=False, most_open=_state['open'], bedtimes={})
        _calls.clear()


def _art():
    return {'thumb': '/art/poster.jpg', 'parentThumb': None, 'grandparentThumb': '/art/poster.jpg', 'art': '/art/poster.jpg'}


def _episode(key, entry, show, season, episode, title, minutes, year, offset_minutes=0):
    return {'title': title, 'type': 'episode', 'show': show, 'season': season, 'episode': episode, 'year': year,
            'durationMs': minutes * 60000, 'offsetMs': offset_minutes * 60000,
            'state': 'in_progress' if offset_minutes else 'unwatched', 'artwork': _art(), 'ratingKey': str(key),
            'serverId': 'fixture-server', 'plexServer': None, 'entryKey': entry, 'canMarkWatched': True}


def _movie(key, entry, title, minutes, year, offset_minutes=0):
    item = _episode(key, entry, None, None, None, title, minutes, year, offset_minutes)
    item.update(type='movie')
    return item


def _guide(kind, length, unit, end, items, restart=False):
    return {'kind': kind, 'isLineupShuffled': False, 'isRestartPending': restart,
            'sitting': {'playbackLength': length, 'unit': unit, 'count': len(items), 'end': end}, 'items': items}


def rows():
    """Each fixture queue's row. The keys and entries match fixture_server.full_queues(), so a
    start from a chosen block names an item the fixture's session route knows."""
    orbit, harbor = 'orbit-nine-s1', 'harbor-lights-s2'
    shorts = [] if _state['is_empty'] else [
        _movie(307, None, 'Salt and Copper', 7, 2019),
        _movie(308, None, 'Small Hours', 9, 2020),
        _movie(309, None, 'Kite Season', 6, 2018)]
    return {
        'ada-watch': _guide('picks', 6, 'items', 'length', [
            _episode(102, orbit, 'Orbit Nine', 1, 9, 'The signal', 24, 2021, 14),
            _episode(2100, orbit, 'Orbit Nine', 0, 1, 'A day between stars', 18, 2021),
            _episode(2010, orbit, 'Orbit Nine', 1, 10, 'Beyond the orbit', 24, 2021),
            _episode(103, harbor, 'Harbor Lights', 2, 3, 'The return', 46, 2019),
            _episode(2204, harbor, 'Harbor Lights', 2, 4, 'Fog warning', 46, 2019),
            _episode(2205, harbor, 'Harbor Lights', 2, 5, 'Lights out', 46, 2019)]),
        'movies-grace': _guide('picks', 2 if _state['is_long'] else 1, 'entries', 'length', [_movie(302, 'grace-302', 'Glass City', 112, 2024)]
                               + ([_movie(310, 'grace-310', 'The Long Crossing', 260, 2023)] if _state['is_long'] else [])),
        'friends-watch': _guide('picks', 4, 'items', 'more', [
            _movie(302, 'friday-films', 'Glass City', 112, 2024, 74),
            _movie(305, 'friday-films', 'Signal Fire', 104, 2022)]),
        'movies-ada': _guide('rules', None, 'items', 'queue' if _state['is_empty'] else 'infinite', shorts),
        'movies-family': _guide('picks', 3, 'entries', 'queue', [_movie(306, 'family-306', 'North of Tomorrow', 112, 2019)]),
    }


def _clock(minutes_ahead):
    """The wall-clock HH:MM in TIME_ZONE that many minutes from now."""
    return time.strftime('%H:%M', time.gmtime(time.time() + TIME_ZONE_OFFSET_HOURS * 3600 + minutes_ahead * 60))


def people():
    """QueuePilot's people for GET /api/native/queues, each with the bedtime the switches set."""
    names = {'ada': 'Ada', 'grace': 'Grace'}
    return [{'id': id, 'displayName': name, 'bedtime': _state['bedtimes'].get(id)} for id, name in names.items()]


def post(handler, path):
    """The guide's switches. Returns True when the path was one of them."""
    if path == '/_guide_hold':
        _released.clear()
    elif path == '/_guide_release':
        _released.set()
    elif path == '/_guide_empty':
        _state['is_empty'] = True
    elif path == '/_guide_fail':
        _state['is_failing'] = True
    elif path == '/_guide_long':
        _state['is_long'] = True
    elif path == '/_guide_bedtimes_shared':
        _state['bedtimes'] = {'ada': _clock(50), 'grace': _clock(50)}
    elif path == '/_guide_bedtimes_split':
        _state['bedtimes'] = {'ada': _clock(50), 'grace': _clock(110)}
    else:
        return False
    handler.respond('ok')
    return True


def get(handler, path, is_offline, is_household, is_locked):
    """Answers the guide route and the call list. Returns True when it answered. is_locked(set_id)
    says whether the queue is locked on the TV for this request."""
    if path == '/_guide_calls':
        with _lock:
            body = {'calls': list(_calls), 'mostOpen': _state['most_open']}
        handler.respond(json.dumps(body), 'application/json')
        return True
    if not path.startswith('/api/native/guide/'):
        return False
    if is_offline:
        handler.respond(json.dumps({'error': 'QueuePilot is unavailable'}), 'application/json', 503)
        return True
    if not is_household:
        handler.respond(json.dumps({'error': 'This TV is not signed in to this Plex Home'}), 'application/json', 403)
        return True
    set_id = path.rsplit('/', 1)[1]
    call = {'setId': set_id, 'hasDevice': bool(handler.headers.get('X-QueuePilot-Device')),
            'hasProof': bool(handler.headers.get('X-Plex-Profile-Token')), 'start': time.time()}
    with _lock:
        _state['open'] += 1
        _state['most_open'] = max(_state['most_open'], _state['open'])
    try:
        _released.wait(120)
        if set_id == 'friends-watch':
            time.sleep(SLOW_SECONDS)
        guide = rows().get(set_id)
        if is_locked(set_id):
            body = {'id': set_id, 'guide': None, 'error': LOCK_ERROR}
        elif set_id == 'friends-watch' and _state['is_failing']:
            body = {'id': set_id, 'guide': None, 'error': PLEX_ERROR}
        elif guide is None:
            body = {'id': set_id, 'guide': None, 'error': 'This queue is not available.'}
        else:
            body = {'id': set_id, 'guide': guide, 'error': None}
        handler.respond(json.dumps(body), 'application/json')
    finally:
        with _lock:
            _state['open'] -= 1
            call['end'] = time.time()
            _calls.append(call)
    return True

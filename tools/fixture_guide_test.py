#!/usr/bin/env python3
"""Tests for fixture_guide.py, the fixture's guide rows; needs no emulator."""
import json
import sys
import threading
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import fixture_guide  # noqa: E402


class Handler:
    def __init__(self, headers=None):
        self.headers = headers if headers is not None else {'X-QueuePilot-Device': 'tv', 'X-Plex-Profile-Token': 'p'}
        self.answers = []

    def respond(self, data, mime='application/xml', code=200):
        self.answers.append((code, json.loads(data) if mime == 'application/json' else data))


def row(set_id, headers=None, is_locked=lambda set_id: set_id == 'movies-family'):
    handler = Handler(headers)
    assert fixture_guide.get(handler, '/api/native/guide/' + set_id, False, True, is_locked)
    return handler.answers[-1]


def test_rows():
    fixture_guide.reset()
    code, body = row('ada-watch')
    assert code == 200 and body['id'] == 'ada-watch' and body['error'] is None
    sitting = body['guide']['sitting']
    assert sitting == {'playbackLength': 6, 'unit': 'items', 'count': 6, 'end': 'length'}, sitting
    assert [i['ratingKey'] for i in body['guide']['items']][:2] == ['102', '2100']
    assert row('movies-grace')[1]['guide']['sitting']['end'] == 'length'
    assert row('movies-ada')[1]['guide']['sitting']['end'] == 'infinite'
    # The locked row fails as the server's does: 200, no guide, and why in plain words.
    code, body = row('movies-family')
    assert code == 200 and body['guide'] is None and 'TV PIN' in body['error'], body
    unlocked = row('movies-family', is_locked=lambda set_id: False)[1]['guide']['sitting']
    assert unlocked == {'playbackLength': 3, 'unit': 'entries', 'count': 1, 'end': 'queue'}, unlocked


def test_slow_row_and_most_open():
    fixture_guide.reset()
    slow, fixture_guide.SLOW_SECONDS = fixture_guide.SLOW_SECONDS, 0.3
    try:
        started = time.time()
        threads = [threading.Thread(target=row, args=(i,)) for i in ('friends-watch', 'ada-watch')]
        for thread in threads:
            thread.start()
        for thread in threads:
            thread.join()
        assert time.time() - started >= 0.3
    finally:
        fixture_guide.SLOW_SECONDS = slow
    calls = Handler()
    fixture_guide.get(calls, '/_guide_calls', False, True, lambda set_id: False)
    listed = calls.answers[-1][1]
    assert listed['mostOpen'] == 2, listed
    assert all(c['hasDevice'] and c['hasProof'] for c in listed['calls'])


def test_switches():
    fixture_guide.reset()
    handler = Handler()
    assert fixture_guide.post(handler, '/_guide_empty')
    sitting = row('movies-ada')[1]['guide']['sitting']
    assert sitting == {'playbackLength': None, 'unit': 'items', 'count': 0, 'end': 'queue'}, sitting
    assert fixture_guide.post(handler, '/_guide_fail')
    slow, fixture_guide.SLOW_SECONDS = fixture_guide.SLOW_SECONDS, 0
    try:
        assert 'Plex' in row('friends-watch')[1]['error']
    finally:
        fixture_guide.SLOW_SECONDS = slow
    assert fixture_guide.post(handler, '/_guide_long')
    long = row('movies-grace')[1]['guide']
    assert [i['durationMs'] for i in long['items']] == [112 * 60000, 260 * 60000], long
    assert long['sitting'] == {'playbackLength': 2, 'unit': 'entries', 'count': 2, 'end': 'length'}, long
    assert fixture_guide.post(handler, '/_guide_hold')
    held = threading.Thread(target=row, args=('movies-grace',))
    held.start()
    time.sleep(0.2)
    assert held.is_alive(), 'A held row waits'
    assert fixture_guide.post(handler, '/_guide_release')
    held.join(2)
    assert not held.is_alive()
    assert not fixture_guide.post(handler, '/_online')
    fixture_guide.reset()
    assert row('movies-ada')[1]['guide']['sitting']['end'] == 'infinite'
    assert row('friends-watch')[1]['error'] is None
    assert len(row('movies-grace')[1]['guide']['items']) == 1, 'A reset ends the long movie'


def test_bedtimes():
    fixture_guide.reset()
    assert [p['bedtime'] for p in fixture_guide.people()] == [None, None]
    handler = Handler()
    assert fixture_guide.post(handler, '/_guide_bedtimes_shared')
    ada, grace = (p['bedtime'] for p in fixture_guide.people())
    assert ada == grace and len(ada) == 5 and ada[2] == ':', (ada, grace)
    # On the server's clock, six hours behind UTC: 50 minutes from now there.
    ahead = time.gmtime(time.time() - 6 * 3600 + 50 * 60)
    minutes_of = lambda text: int(text[:2]) * 60 + int(text[3:])  # noqa: E731
    assert abs(minutes_of(ada) - (ahead.tm_hour * 60 + ahead.tm_min)) % 1440 in (0, 1, 1439), ada
    assert fixture_guide.post(handler, '/_guide_bedtimes_split')
    ada, grace = (p['bedtime'] for p in fixture_guide.people())
    minutes = lambda text: int(text[:2]) * 60 + int(text[3:])  # noqa: E731
    assert (minutes(grace) - minutes(ada)) % 1440 == 60, (ada, grace)
    fixture_guide.reset()
    assert [p['bedtime'] for p in fixture_guide.people()] == [None, None]


def test_refusals():
    handler = Handler()
    unlocked = lambda set_id: False  # noqa: E731
    assert fixture_guide.get(handler, '/api/native/guide/ada-watch', True, True, unlocked)
    assert handler.answers[-1][0] == 503
    assert fixture_guide.get(handler, '/api/native/guide/ada-watch', False, False, unlocked)
    assert handler.answers[-1][0] == 403
    assert not fixture_guide.get(handler, '/api/native/queues', False, True, unlocked)


if __name__ == '__main__':
    for test in (test_rows, test_slow_row_and_most_open, test_switches, test_bedtimes, test_refusals):
        test()
    print('PASS: fixture guide')

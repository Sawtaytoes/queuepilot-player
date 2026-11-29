#!/usr/bin/env python3
"""Every request the app sent the fixture Plex server carries the QueuePilot TV mark; emulator only.

tv-checks.sh runs this last, so it covers every check's reads and writes: libraries, artwork,
playback, subtitles, timelines, and the audio and subtitle choices saved with PUT. QueuePilot's
server skips Plex log lines with `queuepilot-client=tv` when it reads which profile the Plex app
signed in as (server/src/profiles.ts in the QueuePilot repository), so an unmarked request from
this app could be read as the Plex app's. A check script's own Plex read sends the fixture-only
header `X-Fixture-Check: 1` and is left out; every other request counts as the app's.
"""
import json
import urllib.request

recorded = json.load(urllib.request.urlopen('http://127.0.0.1:9010/_requests', timeout=5))
requests = [r for r in recorded if not r.get('isCheck')]
writes = sum(1 for r in requests if r.get('method') == 'PUT')
unmarked = sorted({(r.get('method', 'GET'), r['path']) for r in requests if not r['isMarked']})
assert requests and writes, f'The checks sent {len(requests)} Plex requests and {writes} writes'
assert not unmarked, 'Plex requests without queuepilot-client=tv: ' + repr(unmarked[:10])
print(f'PASS: all {len(requests)} app Plex requests carry queuepilot-client=tv, {writes} of them writes; {len(recorded) - len(requests)} check-script reads left out')

#!/usr/bin/env python3
"""A queue start that the server's closed connection dropped is sent again; emulator only.

A server closes a kept-alive connection after an idle time (Node's default is 5 seconds). A
request the TV sends at that moment reaches a closed socket, and Android's HTTP client reports
"unexpected end of stream". The client sends a request again on another connection when a
recycled connection dropped it, but only when the client holds the request's body itself, not
when the app streams it. Here the fixture keeps its connections open while Home loads, then
closes the connection that carries the next queue start, with no answer (fixture_connections.py).
The start must still play, once, with its ticket, and the screen must show no error.

Run it after remote_start_smoke.py, with the fixture QueuePilot connected and a profile chosen.
"""
import smoke as s
import atexit,json,time,urllib.request,uuid

FIXTURE='http://127.0.0.1:9010'
assert s.adb('shell','getprop','ro.hardware').decode().strip() in ('ranchu','goldfish')

def get(path):return json.load(urllib.request.urlopen(FIXTURE+path,timeout=5))
def texts():return [n.get('text','') for n in s.screen().iter('node')]
def wait(check,what,tries=60):
    for _ in range(tries):
        found=check()
        if found:return found
        time.sleep(.5)
    raise AssertionError('Timed out waiting for '+what+'\n'+'\n'.join(t for t in texts() if t))
def starts():return [c for c in get('/_native_calls') if c['path']=='/api/native/sessions']

def restore():
    """A failure still leaves the fixture answering normally for the next check."""
    try:s.post('_online');s.post('_native_reset')
    except Exception as error:print('Fixture restore failed:',error,flush=True)
atexit.register(restore)

s.post('_online');s.post('_native_reset')
s.adb('shell','am','force-stop',s.PACKAGE)
# Home's requests leave kept connections in the app's connection pool.
s.post('_close_kept_session')
s.launch();s.contains('What are we watching?')
time.sleep(2)
assert not get('/_kept_drops'),('Nothing is dropped before the start',get('/_kept_drops'))

# The server's start command (as remote_start_smoke.py sends it).
ticket=str(uuid.uuid4())
out=s.adb('shell','am','start','-a','dev.queuepilot.player.action.START_QUEUE','-c','android.intent.category.DEFAULT',
          '-c','dev.queuepilot.player.category.START_TICKET','-n',s.PACKAGE+'/dev.queuepilot.player.TicketedRemoteStart',
          '--es','dev.queuepilot.player.extra.QUEUE_ID','ada-watch','--es','dev.queuepilot.player.extra.START_TICKET',ticket,
          '--activity-clear-top','--activity-single-top').decode(errors='replace')
print('Remote start:',' '.join(out.split())[:160],flush=True)
drop=wait(lambda:get('/_kept_drops'),'the server closing the start\'s kept connection')
print('Closed with no answer:',drop,flush=True)
assert len(drop)==1 and drop[0]['path']=='/api/native/remote-starts' and drop[0]['answeredOnConnection']>=1,drop
session=wait(lambda:[c for c in starts() if c.get('sessionId')] or None,'the start sent again on another connection')
assert len(starts())==1 and session[0]['setId']=='ada-watch' and session[0]['remoteStart']==ticket,('The same start, once',starts())
wait(lambda:any(e['sessionId']==session[0]['sessionId'] and e['state']=='playing' for e in get('/_native_events')) or None,'the start playing')
shown=s.text()
assert 'unexpected end of stream' not in shown,shown
s.shot('kept-connection-start')
s.adb('shell','input','keyevent','127');time.sleep(1)
for _ in range(4):
    if 'What are we watching?' in s.text():break
    s.back();time.sleep(1)
s.contains('What are we watching?')
print('PASS: kept connection',flush=True)

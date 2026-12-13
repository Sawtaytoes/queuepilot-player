#!/usr/bin/env python3
"""Who's watching, the first screen at a cold start, walked with the remote; emulator only.

Run after kept_connection_smoke.py, signed in with the fixture QueuePilot connected. The fixture
lists two invented people, Ada and Grace, and five queues. Its people filter keeps a queue when
every picked person is on it and Ada is picked (fixture_server.py), as QueuePilot's server keeps a
queue when every picked person is on it and its required members are present. So Everyone is 5
queues, Ada 4, Ada and Grace 2, and Grace alone 0.

It checks that:
1. A cold start asks Who's watching before Home, with Everyone picked and focused.
2. Enter on a person picks them and clears Everyone; Enter again removes them; removing the last
   person turns Everyone back on. Each choice shows QueuePilot's own count and the button's count.
3. The button opens Home with that choice as Home's people filter.
4. Home reaches Who's watching in one press (Up from the first row to the Watching control,
   then OK), the screen shows the current choice with focus on it, and Back returns to Home
   without changing it.
5. Back from Home goes to the rail and then leaves the app: it never returns to Who's watching.
6. At 320 dpi and Display size 125%, the button is whole on screen and Down reaches it, and with
   QueuePilot down, the saved-copy note shows whole too.
7. When Android recreates the activity while Who's watching is open (a system font size change
   does), Who's watching comes back with the choice on screen, and Back still leaves the stored
   choice as it was.
8. Starts from outside the app: a remote start plays at once; a return to the app while it still
   runs resumes where it was; and a new process asks Who's watching, also when Android brings back
   the task whose first intent was the remote start.
"""
import smoke as s
import json,re,time,urllib.request,uuid

assert s.adb('shell','getprop','ro.hardware').decode().strip() in ('ranchu','goldfish')
WHO="Who's watching?"

def nodes():return list(s.screen().iter('node'))
def texts():return [n.get('text','') for n in nodes()]
def label(node):
    """A node's spoken name: its own, or the first name or text inside it. Compose keeps a
    choice's name and a button's text on child nodes of the focusable node."""
    for n in node.iter('node'):
        value=n.get('content-desc') or n.get('text') or ''
        if value.strip():return value
    return ''
def focused():
    node=next((n for n in nodes() if n.get('focused')=='true'),None)
    return label(node) if node is not None else ''
def choice(name):
    """The choice's clickable node. Compose puts its spoken name on a child node of it."""
    return next((n for n in nodes() if n.get('clickable')=='true' and label(n)==name),None)
def state(name):
    """'Selected' or 'Not selected', as the choice says it, or None when it is not on screen."""
    node=choice(name)
    return node.get('state-desc') if node is not None else None
def wait(check,what,tries=30):
    for _ in range(tries):
        found=check()
        if found:return found
        time.sleep(.5)
    raise AssertionError('Timed out waiting for '+what+'\nFocus: '+focused()+'\n'+'\n'.join(t for t in texts() if t))
def wait_text(value):return wait(lambda:value in texts(),value)
def key(code,times=1):
    for _ in range(times):s.adb('shell','input','keyevent',str(code));time.sleep(.5)
def move_to(name,code):
    """Moves focus with one D-pad direction until name has it."""
    for _ in range(6):
        if focused()==name:return
        key(code)
    assert focused()==name,('D-pad focus did not reach '+name,focused())
def picked(*names):
    wanted={n:('Selected' if n in names else 'Not selected') for n in ('Everyone','Ada','Grace')}
    try:wait(lambda:all(state(n)==v for n,v in wanted.items()),'picked: '+', '.join(names),tries=12)
    except AssertionError:
        def show(node,depth=0):
            a=node.attrib;keep={k:a[k] for k in ('text','content-desc','state-desc','selected','focused','clickable','class') if a.get(k) not in (None,'','false')}
            print('  '*depth+repr(keep),flush=True)
            for c in node:show(c,depth+1)
        show(s.screen())
        raise
def heads():
    """The queues in the guide's left column, by their spoken names."""
    return [n.get('content-desc') for n in nodes() if (n.get('content-desc') or '').endswith('. Up next')]
def watching():
    return next((n.get('content-desc') for n in nodes() if (n.get('content-desc') or '').startswith('Watching, ')),'')
def cold_start():
    s.adb('shell','am','force-stop',s.PACKAGE);s.launch(is_asked=True);wait_text(WHO)
def log():return s.adb('logcat','-d','-s','QueuePilotQueues').decode(errors='replace')
def sessions():
    calls=json.load(urllib.request.urlopen('http://127.0.0.1:9010/_native_calls',timeout=5))
    return [c for c in calls if c['path']=='/api/native/sessions']
# pidof exits 1 when no process runs; that is an empty answer here, not a failure.
def pid():return s.adb('shell','pidof '+s.PACKAGE+' || true').decode().strip()
def remote_start(queue_id):
    """QueuePilot's start command (remote_start_smoke.py), with a fresh ticket and fixture routing."""
    s.adb('shell','am','start','-a','dev.queuepilot.player.action.START_QUEUE','-c','android.intent.category.DEFAULT',
          '-c','dev.queuepilot.player.category.START_TICKET','-n',s.PACKAGE+'/dev.queuepilot.player.TicketedRemoteStart',
          '--es','dev.queuepilot.player.extra.QUEUE_ID',queue_id,'--es','dev.queuepilot.player.extra.START_TICKET',str(uuid.uuid4()),'--ez','fixture','true')
def from_recents():
    """Starts MainActivity marked as launched from history (FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY),
    close to what Recents sends: Android brings a running activity forward, or recreates it from
    its saved state in a new process."""
    s.adb('shell','am','start','-W','-n',s.PACKAGE+'/dev.queuepilot.player.MainActivity','-f','0x10100000')
def to_launcher():s.adb('shell','input','keyevent','3');s.wait_backgrounded();s.wait_stopped()

s.post('_online');s.post('_native_reset')
# Start from Everyone, whatever an earlier check stored.
cold_start()
if state('Everyone')!='Selected':
    move_to('Everyone',21);key(23);picked('Everyone');key(20);key(23);s.home(30)
    cold_start()

# 1. The first screen, before Home, with Everyone picked and focused.
assert not s.is_home(),'Who\'s watching comes before Home'
wait(lambda:focused()=='Everyone','focus on Everyone')
picked('Everyone');wait_text('All 5 queues');wait_text('Show all 5 queues')
wait(lambda:'Ada' in texts() and 'Grace' in texts(),'the fixture people')
time.sleep(1);s.shot('whos-watching-everyone')

# 2. Pick, add, remove, and remove the last person.
key(22);assert focused()=='Ada',focused()
key(23);picked('Ada');wait_text('4 queues fit Ada');wait_text('Show 4 queues')
key(22);assert focused()=='Grace',focused()
key(23);picked('Ada','Grace');wait_text('2 queues fit Ada and Grace');wait_text('Show 2 queues')
s.shot('whos-watching-two-picked')
key(23);picked('Ada');wait_text('4 queues fit Ada')
key(21);assert focused()=='Ada',focused()
key(23);picked('Everyone');wait_text('All 5 queues');wait_text('Show all 5 queues')
# No queue includes Grace alone: the screen says so, and the button only opens Home.
key(22);key(23);picked('Grace');wait_text('No queue includes Grace');wait_text('Show Home')
s.shot('whos-watching-no-queue')
key(23);picked('Everyone')

# 3. Ada, then the button: Home shows the queues that fit Ada.
key(21);assert focused()=='Ada',focused()
key(23);picked('Ada');wait_text('Show 4 queues')
key(20);wait(lambda:focused()=='Show 4 queues','focus on the button')
key(23);s.home(30);wait(lambda:len(heads())==4,'the 4 queues that fit Ada')
assert WHO not in texts() and watching()=='Watching, Ada. Change people',watching()
s.shot('whos-watching-home-filtered')

# 4. One press from Home: Up from the first row reaches the Watching control, and OK opens Who's
# watching with Ada still picked and focused. Back returns to Home with the choice unchanged.
wait(lambda:focused().endswith('. starts now. Movies & Shows'),'focus on the first row\'s first block')
key(19);wait(lambda:focused()=='Watching, Ada. Change people','focus on the Watching control')
key(23);wait_text(WHO);picked('Ada');wait(lambda:focused()=='Ada','focus on the current choice')
wait_text('4 queues fit Ada');s.shot('whos-watching-reopened')
key(22);key(23);picked('Ada','Grace')  # changed on screen, then left with Back
s.back();s.home(30);wait(lambda:watching()=='Watching, Ada. Change people' and len(heads())==4,'Home with Ada')
# Back keeps Home's place: focus is on the Watching control again.
wait(lambda:focused()=='Watching, Ada. Change people','focus back on the Watching control')

# 7 (here, while Ada is stored). Android recreates the activity while Who's watching is open: a
# system font size change does, because the app does not handle one itself. Who's watching comes
# back with the choice on screen, and Back then leaves the stored choice as it was.
key(23);wait_text(WHO);picked('Ada');key(22);key(23);picked('Ada','Grace')
scale=s.adb('shell','settings','get','system','font_scale').decode().strip()
try:
    for size in ('1.3',scale if scale not in ('','null') else '1.0'):
        restored=log().count("Who's watching restored")
        s.adb('shell','settings','put','system','font_scale',size)
        wait(lambda:log().count("Who's watching restored")>restored,'the recreated activity at font scale '+size)
        wait_text(WHO);picked('Ada','Grace')
        if size=='1.3':s.shot('whos-watching-recreated')
finally:
    s.adb('shell','settings','put','system','font_scale',scale if scale not in ('','null') else '1.0')
s.back();s.home(30);wait(lambda:watching()=='Watching, Ada. Change people' and len(heads())==4,'Home with Ada after Back')
# The recreated activity has no earlier Home place, so Home starts on the first row's first block.
A='Watching, Ada. Change people'
wait(lambda:focused().endswith('. starts now. Movies & Shows') or focused()==A,'focus on Home')
if focused()!=A:key(19);wait(lambda:focused()==A,'focus on the Watching control')

# Everyone again through the screen, for the checks that follow.
key(23);wait_text(WHO);picked('Ada')
move_to('Everyone',21);key(23);picked('Everyone')
key(20);wait(lambda:focused()=='Show all 5 queues','focus on the button')
key(23);s.home(30);wait(lambda:watching()=='Watching, Everyone. Change people' and len(heads())==5,'Home with Everyone')

# 5. Back from Home: first to the rail, then out of the app; never back to Who's watching. New
# people start Home from the top, on the first row's first block.
wait(lambda:focused().endswith('. starts now. Movies & Shows'),'focus on the first row\'s first block')
s.back();wait(lambda:focused()=='Home','focus on the rail')
s.back();s.wait_backgrounded()

# 6. At a Shield's 320 dpi and the largest Display size, the button stays whole on screen, and
# Down reaches it: the count and the queue chips under the faces show only when they fit whole.
SAVED='Saved queues · reconnect to start playback'
def show_button():
    return next((n for n in nodes() if n.get('clickable')=='true' and label(n).startswith('Show ')),None)
def whole(node,what,tall):
    """Compose reports clipped bounds, so a node cut short shows as shorter than its full height."""
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
    print(what+' at 320 dpi and 125%:',node.get('bounds'),flush=True)
    assert 0<=y1 and y2<=1080 and y2-y1>=tall,(what+' is whole on screen',node.get('bounds'))
def display_size(text):
    s.click('Settings');row=wait(lambda:next((t for t in texts() if t.startswith('Display size · ')),None),'Display size')
    if row!='Display size · '+text:
        s.click(row);s.contains('Make everything smaller');s.choose_display_size(text.removesuffix('%'))
        wait_text('Display size · '+text)
    return row.removeprefix('Display size · ')
s.adb('shell','wm','size','1920x1080');s.adb('shell','wm','density','320')
before=None
try:
    s.adb('shell','am','force-stop',s.PACKAGE);s.launch()
    before=display_size('125%')
    cold_start();picked('Everyone');wait_text('Show all 5 queues')
    whole(show_button(),'Show button',100)
    for _ in range(3):
        if focused().startswith('Show '):break
        key(20)
    assert focused()=='Show all 5 queues',focused()
    s.shot('whos-watching-320dpi-125')
    s.back();s.home(30)
    # QueuePilot down: the TV's saved copy, and its note by the button, whole on screen.
    s.post('_native_offline');cold_start();wait_text(SAVED)
    whole(next(n for n in nodes() if n.get('text')==SAVED),'Saved note',36);whole(show_button(),'Show button',100)
    s.shot('whos-watching-320dpi-125-saved')
    s.post('_online');s.back();s.home(30)
finally:
    s.post('_online')
    if before is not None:display_size(before)
    s.adb('shell','wm','size','reset');s.adb('shell','wm','density','reset')

# 8. Starts from outside the app. A remote start plays at once, with no question.
s.adb('shell','am','force-stop',s.PACKAGE);count=len(sessions())
remote_start('ada-watch')
wait(lambda:len(sessions())>count and sessions()[-1]['setId']=='ada-watch','the remote start\'s session')
time.sleep(2);assert WHO not in texts(),'A remote start plays at once'
started=pid();assert started,'The remote start runs the app'
# A return from Recents to the app while it still runs resumes where it was: the same process,
# and no question.
to_launcher();from_recents();time.sleep(2)
assert pid()==started and WHO not in texts(),('A return to the running app resumes where it was',pid(),started)
# Android ends the process behind the launcher. Recents then brings back the task, whose first
# intent is the remote start: a new process, so it asks.
to_launcher();s.adb('shell','am','kill',s.PACKAGE)
wait(lambda:pid()!=started,'the app\'s process to end')
from_recents();wait_text(WHO);assert pid() and pid()!=started,(pid(),started)
assert len(sessions())==count+1,'Recents never sends the remote start again'
s.shot('whos-watching-recents-new-process')
s.back();s.home(30)

assert 'FATAL EXCEPTION' not in s.adb('logcat','-d','-b','crash').decode()
print("PASS: Who's watching comes first at a cold start with Everyone, picks and removes people with the remote, shows QueuePilot's count, opens Home with the choice, is one press from Home with the current choice, Back never loops, the button and the saved-copy note stay on screen at 320 dpi and 125%, a recreated activity brings it back with its choice, a remote start plays at once, a return to the running app resumes it, and a new process from Recents asks",flush=True)

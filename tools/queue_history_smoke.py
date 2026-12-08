#!/usr/bin/env python3
"""The queue page: Up next and the whole queue (list and artwork grid), Start here, watched
marks, and the watch history.

Emulator only. Run after details_smoke.py, signed in as Ada with the fixture QueuePilot server
connected (native_smoke.py connects it). Every queue, item and sitting is invented.
"""
import smoke as s
import json,re,time,urllib.request
from datetime import datetime,timedelta
from zoneinfo import ZoneInfo

FIXTURE='http://127.0.0.1:9010'
assert s.adb('shell','getprop','ro.hardware').decode().strip() in ('ranchu','goldfish')
s.adb('shell','wm','size','reset');s.adb('shell','wm','density','reset')
width,height=map(int,re.findall(r'(\d+)x(\d+)',s.adb('shell','wm','size').decode())[-1])

def get(path):return json.load(urllib.request.urlopen(FIXTURE+path,timeout=5))
def nodes():return list(s.screen().iter('node'))
def texts():return [n.get('text','') for n in nodes()]
def descs():return [n.get('content-desc','') for n in nodes()]
def bounds(node):return tuple(map(int,re.findall(r'-?\d+',node.get('bounds'))))
def key(code,times=1):
    for _ in range(times):s.adb('shell','input','keyevent',str(code));time.sleep(.25)
def wait(check,what,tries=30):
    for _ in range(tries):
        found=check()
        # A found node counts even with no children: an ElementTree element without children is
        # falsy, so a focused button (a TextView, with no child nodes) would never be returned.
        if found is not None and (hasattr(found,'attrib') or found):return found
        time.sleep(.5)
    raise AssertionError('Timed out waiting for '+what+'\n'+'\n'.join(t for t in texts() if t))
def wait_text(value):return wait(lambda:value in texts(),value)
def wait_gone(value):return wait(lambda:value not in texts(),'no '+value)
def wait_desc(value):return wait(lambda:value in descs(),value)
def focused():return next((n for n in nodes() if n.get('focused')=='true'),None)
def order(*labels):
    """The labels appear in this order in the drawn screen, whatever is scrolled into view."""
    found=texts();at=[found.index(label) for label in labels]
    assert at==sorted(at),('Out of order',labels,at)
def set_size(percent):
    s.click('Settings');wait(lambda:any(t.startswith('Display size · ') for t in texts()),'Display size')
    current=next(t for t in texts() if t.startswith('Display size · '))
    if current!=f'Display size · {percent}%':
        s.click(current);s.contains('Make everything smaller');s.choose_display_size(percent)
        wait_text(f'Display size · {percent}%')
def scroll_to(prefix):
    """Moves D-pad focus down until the card whose spoken name starts with prefix has it; the
    page scrolls the focused card into view, as it does for a viewer with a remote."""
    for _ in range(10):
        node=focused()
        if node is not None and node.get('content-desc','').startswith(prefix):
            x1,y1,x2,y2=bounds(node)
            if 0<=y1<y2<=height:return node
        key(20);time.sleep(.3)
    s.shot('scroll-failure')
    for n in nodes():
        if re.match(r'\d+\. ',n.get('content-desc','')):print('card',n.get('content-desc'),n.get('bounds'),n.get('focused'),flush=True)
    raise AssertionError('Could not focus '+prefix)
def focus_card(prefix):
    """From the action row, moves D-pad focus down into the grid, then along its first row to the
    card whose spoken name starts with prefix. Left is pressed only toward a card to the left."""
    key(20);time.sleep(.3)
    for _ in range(6):
        node=focused()
        if node is not None and node.get('content-desc','').startswith(prefix):return node
        target=next(n for n in nodes() if n.get('content-desc','').startswith(prefix))
        key(22 if node is None or bounds(target)[0]>bounds(node)[0] else 21);time.sleep(.3)
    raise AssertionError('Could not focus '+prefix)
def first_row(prefix):
    """The cards on the same line as the first card whose spoken name starts with prefix."""
    cards=[n for n in nodes() if re.match(r'\d+\. ',n.get('content-desc',''))]
    first=next(n for n in cards if n.get('content-desc').startswith(prefix))
    return [n for n in cards if bounds(n)[1]==bounds(first)[1] and bounds(n)[3]>bounds(n)[1]]

s.post('_online');s.post('_native_reset')
s.adb('shell','am','force-stop',s.PACKAGE);s.launch();s.click('Home');s.contains('What are we watching?')
if s.has_desc('Switch profile, Morgan'):s.click('Switch profile, Morgan');s.click('Ada');s.contains('What are we watching?')
set_size(100)
s.click('Watching');wait_text('Your watching queues')
if 'Clear' in texts():s.click('Clear')
wait_text('Plays as Grace')
assert not any('Switch' in t for t in texts()),'No profile switch in front of a queue'

# Every queue card carries an Up next action that names the queue and its audience.
for name in ('Up next. Movies & Shows. Ada','Up next. Movies & Shows · 2. Ada, Grace','Up next. Movies. Ada'):wait_desc(name)

# The page opens on Up next: tonight's lineup in play order, numbered in that order, as a list
# because the queue is mostly episodes. A show appears only as the episodes the lineup takes
# from it: no watched items, no later episodes, and no entry headings.
s.click('Up next. Movies & Shows. Ada')
wait_text('Up next');wait_text('Show whole queue · 10 items')
assert 'QUEUE · ADA' in texts(),texts()
wait(lambda:any(t.startswith('10 items · 3 watched · about ') for t in texts()),'the summary line')
for chip in ('Watched · 3','Tonight · 4','Later · 3'):wait_text(chip)
wait(lambda:any(t.startswith('4 items · about ') and t.endswith(' · In play order') for t in texts()),'the Up next note')
order('Up next','The signal','A day between stars','Beyond the orbit','The return',"Tonight's lineup ends here")
for hidden in ('Drift','The long night','Fog warning','Lights out','The river crossing','Orbit Nine · Season 1','Show 3 watched items',"TONIGHT'S LINEUP · STARTS AT YOUR NEXT ITEM"):
    assert hidden not in texts(),('Up next shows only the lineup',hidden)
start=focused();assert start is not None and start.get('content-desc','').startswith('1. Orbit Nine, S1 · E9 · The signal. Next'),start.get('content-desc') if start is not None else None
s.shot('queue-up-next-list')
# Every item in Up next opens the same actions as in the whole queue.
s.click('4. Harbor Lights, S2 · E3 · The return. Not watched')
wait_text('Start here, then continue');wait_text('Play only this item');s.click('Close');wait_gone('Play only this item')

# One action shows the whole queue. The switch keeps its focus and its place: a second and a
# third tap at the same point, near its right edge, switch back and forth.
s.click('Show whole queue · 10 items');wait_text('Show up next only');time.sleep(.6)
switch=wait(focused,'focus');assert switch.get('text')=='Show up next only',switch.get('text')
place=bounds(switch);x,y=str(place[2]-6),str((place[1]+place[3])//2)
for label in ('Show whole queue · 10 items','Show up next only'):
    s.adb('shell','input','tap',x,y);wait_text(label);time.sleep(.6)
    switch=wait(focused,'focus');assert switch.get('text')==label,(label,switch.get('text'))
    assert bounds(switch)==place,('The switch moved under the pointer',place,bounds(switch))
# With the remote, OK on the switch keeps its focus, and a Left pressed right after it is kept:
# the redraw does not pull the focus back from Continue.
s.adb('shell','input','keyevent','23','21');wait_text('Show whole queue · 10 items');time.sleep(.8)
moved=wait(focused,'focus');assert moved.get('text','').startswith('Continue · '),moved.get('text')
key(22);switch=wait(focused,'focus');assert switch.get('text')=='Show whole queue · 10 items',switch.get('text')
key(23);wait_text('Show up next only');time.sleep(.6)
switch=wait(focused,'focus');assert switch.get('text')=='Show up next only',switch.get('text')

# 1A, the whole queue as a list. Watched items fold into one row, tonight's lineup is marked, and
# its end is drawn after endPosition.
wait_text('Show 3 watched items');wait_text('Orbit Nine · Season 1')
assert 'Drift' not in texts(),'Watched items start folded'
wait_text('Next · 10 min left');wait_text('Special');wait_text('Section 41:10 to 58:30');wait_text('Not watched')
wait_text('Entry 1 of 3');wait_text('Entry 2 of 3')
order("TONIGHT'S LINEUP · STARTS AT YOUR NEXT ITEM",'The signal','A day between stars','Beyond the orbit','The return',"Tonight's lineup ends here",'Fog warning','The river crossing')
assert not any('Plex' in t for t in texts()),'Source-neutral copy'
s.shot('fullqueue-list')
s.click('Show 3 watched items');wait_text('Drift');wait_text('Hide 3 watched items')
assert texts().count('Watched')==3,texts()
order('The long night','Drift','Old friends','The signal')
s.shot('fullqueue-list-watched')

# An item from a Plex-history entry starts here but cannot be marked: its watched state is the
# media server's, and the panel says so instead of offering it.
s.click('8. Harbor Lights, S2 · E4 · Fog warning. Not watched')
wait_text('Start here, then continue');wait_text('Play only this item')
assert 'Mark watched' not in texts(),texts()
wait(lambda:any("kept by its media server" in t for t in texts()),'the reason it cannot be marked')
s.shot('fullqueue-panel-provider');s.click('Close');wait_gone('Play only this item')

# A queue-owned item is marked watched and unwatched through the server.
s.click('6. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched')
wait_text('Mark watched');s.shot('fullqueue-panel');s.click('Mark watched')
wait_desc('6. Orbit Nine, S1 · E10 · Beyond the orbit. Watched')
assert get('/_queue_marks')==[{'setId':'ada-watch','ratingKey':'2010','isWatched':True}],get('/_queue_marks')
s.click('6. Orbit Nine, S1 · E10 · Beyond the orbit. Watched');s.click('Mark unwatched')
wait_desc('6. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched')
assert get('/_queue_marks')[-1]['isWatched'] is False

# Play only this item: the session starts at the chosen item, and Back returns to the queue.
s.click('7. Harbor Lights, S2 · E3 · The return. Not watched');s.click('Play only this item')
wait(lambda:get('/_native_starts'),'a chosen start')
assert get('/_native_starts')[-1]=={'setId':'ada-watch','start':{'entryKey':'harbor-lights-s2','ratingKey':'103','mode':'only'}},get('/_native_starts')
time.sleep(3);key(127);wait_text('S2 · E3 · The return');wait_text('Harbor Lights')
s.back();wait(lambda:'Hide 3 watched items' in texts() or 'Show 3 watched items' in texts(),'the full queue again')
returned=wait(focused,'focus');assert returned.get('content-desc','').startswith('7. Harbor Lights, S2 · E3 · The return'),returned.get('content-desc')

# Start here, then continue; the player's Up next action leaves playback for the queue page,
# which opens on Up next again.
s.click('4. Orbit Nine, S1 · E9 · The signal. Next · 10 min left');s.click('Start here, then continue')
wait(lambda:len(get('/_native_starts'))==2,'the second chosen start')
assert get('/_native_starts')[-1]['start']=={'entryKey':'orbit-nine-s1','ratingKey':'102','mode':'continue'}
time.sleep(3);key(127);wait_text('S1 · E9 · The signal');s.shot('player-full-queue-action')
s.click('Up next');wait_text('Show whole queue · 10 items');wait_text("Tonight's lineup ends here")
assert 'Orbit Nine · Season 1' not in texts(),'The player opens the queue page on Up next'
wait(lambda:any(e['state']=='stopped' for e in get('/_native_events')),'a stopped event from leaving playback')
# A mark from Up next: the item leaves Up next, focus lands on a remaining item, and the mark is
# undone from the whole queue.
s.click('3. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched');s.click('Mark watched')
wait(lambda:not any(d.startswith('3. Orbit Nine, S1 · E10') for d in descs()),'Beyond the orbit leaving Up next')
assert get('/_queue_marks')==[{'setId':'ada-watch','ratingKey':'2010','isWatched':True}],get('/_queue_marks')
order('Up next','The signal','A day between stars','The return',"Tonight's lineup ends here")
wait(lambda:any(t.startswith('3 items · about ') and t.endswith(' · In play order') for t in texts()),'the three-item Up next note')
wait(lambda:any(t.startswith('3 items · about ') and 'picks what plays next' in t for t in texts()),'the three-item lineup note')
left=wait(focused,'focus');assert left.get('content-desc','').startswith('1. Orbit Nine, S1 · E9 · The signal'),left.get('content-desc')
s.click('Show whole queue · 10 items');wait_text('Show 4 watched items');s.click('Show 4 watched items')
s.click('6. Orbit Nine, S1 · E10 · Beyond the orbit. Watched');s.click('Mark unwatched')
wait_desc('6. Orbit Nine, S1 · E10 · Beyond the orbit. Not watched')
assert get('/_queue_marks')[-1]['isWatched'] is False
s.back();wait_text('Your watching queues')

# 1B, an artwork grid, because the queue is mostly movies. Up next is the two films of tonight's
# lineup, numbered in play order. The whole queue keeps watched cards in place, dimmed; the grid
# gains columns at a smaller Display size and loses them at a larger one. It is ONE wrapping
# grid: the seven one-film entries after the lineup share rows, with no heading each, and the
# next item is marked by its badge, not by a line that breaks the row.
columns={}
for percent in (100,125):
    if percent!=100:set_size(percent);s.click('Watching');wait_text('Your watching queues')
    s.click('Up next. Movies & Shows · 2. Ada, Grace');wait_text('Show whole queue · 11 items')
    wait_desc('1. Glass City. Next · 38 min left');wait_desc('2. Signal Fire. Not watched')
    order('Up next','Glass City','Signal Fire',"Tonight's lineup ends here")
    for hidden in ('Paper Moons','The Quiet Orchard','North of Tomorrow','Friday films','Watched'):
        assert hidden not in texts(),('Up next shows only the lineup',hidden)
    assert len(first_row('1. Glass City'))==2,'Up next is one row of posters'
    if percent==100:s.shot('queue-up-next-grid')
    s.click('Show whole queue · 11 items');wait_text('Friday films');wait_text('Show up next only')
    wait_text('Next · 38 min left')
    focus_card('3. Glass City')
    assert 'Show 2 watched items' not in texts() and texts().count('Watched')==2,'The grid keeps watched cards in place'
    assert "TONIGHT'S LINEUP · STARTS AT YOUR NEXT ITEM" not in texts(),'The next marker must not break a grid row'
    assert not any(t.startswith('Lantern Pictures · ') for t in texts()),'A one-item entry has no heading of its own'
    order('Paper Moons','Glass City','Signal Fire',"Tonight's lineup ends here",'North of Tomorrow')
    # Down from the next item (Glass City, third column) lands on the poster below it in the
    # flowing grid: Small Hours, on the same row as North of Tomorrow at both sizes.
    scroll_to('7. Small Hours');row=first_row('5. North of Tomorrow')
    columns[percent]=len(row)
    # Several posters from different entries share the row: the one-per-row defect is gone.
    assert len(row)>=3,('One poster per row',percent,[n.get('content-desc') for n in row])
    assert all(0<=bounds(n)[0] and bounds(n)[2]<=width for n in row),'A card runs off the screen'
    s.shot(f'fullqueue-grid-{percent}')
    s.back();wait_text('Your watching queues')
assert columns[100]>columns[125],columns
set_size(100);s.click('Watching');wait_text('Your watching queues')

# A Rules queue has no stored order: its lineup only, no Start here, and the reason is shown.
# It has only its lineup (isWholeQueue is false), so the page offers no switch to the whole queue.
s.click('Up next. Movies. Ada');wait_text('A Rules queue has no stored order, so this is its current lineup.')
wait(lambda:any('always starts from the top' in t for t in texts()),'the Rules reason')
assert not any(t.startswith('Show whole queue') for t in texts()),texts()
s.click('1. Salt and Copper. Next')
wait_text('Close');assert 'Start here, then continue' not in texts() and 'Mark watched' not in texts(),texts()
s.shot('fullqueue-rules');s.click('Close');s.back();wait_text('Your watching queues')

# A queue that plays as another profile opens with no profile switch: the TV is a household
# device, and the server reads the queue as the profile it names. Its four one-film entries
# share one row.
s.click('Up next. Movies. Grace');wait_text('Glass City');wait_text('Paper Moons')
assert not any('Switch' in t or 'plays as' in t for t in texts()),texts()
row=first_row('1. Glass City');assert len(row)==4,[n.get('content-desc') for n in row]
call=[c for c in get('/_native_calls') if c['path']=='/api/native/queues/movies-grace/full'][-1]
assert call['proof'] in ('fixture-root','fixture-user-ada') and len(call['device'])>=8,call
s.shot('fullqueue-other-profile');s.back();wait_text('Your watching queues')

# A shuffled queue: Up next follows the engine's random-order lineup across shows, and still
# shows each show only as the episodes the lineup takes from it.
s.post('_shuffled_lineup')
s.click('Up next. Movies & Shows. Ada')
wait(lambda:any(t.startswith('5 items · about ') and t.endswith(' · Random order') for t in texts()),'the random-order note')
order('Up next','The return','The signal','Fog warning','A day between stars','Beyond the orbit',"Tonight's lineup ends here")
for hidden in ('Lights out','Drift','The river crossing','Orbit Nine · Season 1'):assert hidden not in texts(),hidden
wait(lambda:any('plays in random order' in t for t in texts()),'the random-order lineup note')
start=wait(focused,'focus');assert start.get('content-desc','').startswith('1. Harbor Lights, S2 · E3 · The return. Next'),start.get('content-desc')
s.shot('queue-up-next-shuffled')
s.back();wait_text('Your watching queues');s.post('_native_reset')

# A long next title ends in an ellipsis on Continue. On a 1080p panel's density at the largest
# Display size, the switch keeps the width it has beside a short title, and the remote reaches it.
s.adb('shell','wm','size','1920x1080');s.adb('shell','wm','density','320')
set_size(125);s.click('Watching');wait_text('Your watching queues')
def action_row():
    s.click('Up next. Movies & Shows. Ada')
    switch=wait(lambda:next((n for n in nodes() if n.get('text','').startswith('Show whole queue · ')),None),'the switch')
    return bounds(switch),bounds(next(n for n in nodes() if n.get('text','').startswith('Continue · ')))
short_switch,_=action_row();s.back();wait_text('Your watching queues')
s.post('_long_next_title');long_switch,play=action_row()
assert long_switch[2]-long_switch[0]==short_switch[2]-short_switch[0] and long_switch[2]<=1920 and play[2]<=long_switch[0],(short_switch,long_switch,play)
def on_action(prefix):return (focused() is not None and focused().get('text','').startswith(prefix))
for _ in range(8):
    if on_action('Continue · ') or on_action('Show whole queue · '):break
    key(19)
if on_action('Show whole queue · '):key(21)
assert on_action('Continue · '),focused().attrib if focused() is not None else None
key(22);assert on_action('Show whole queue · '),focused().attrib if focused() is not None else None
s.shot('queue-up-next-long-title')
# The whole view adds the watched fold; the switch stays where it was for a second and third tap.
place=bounds(focused());x,y=str(place[2]-6),str((place[1]+place[3])//2)
for label in ('Show up next only','Show whole queue · '):
    s.adb('shell','input','tap',x,y);time.sleep(.6)
    wait(lambda:on_action(label),label)
    assert bounds(focused())==place,('The switch moved under the pointer',place,bounds(focused()))
s.back();wait_text('Your watching queues');s.post('_native_reset')
s.adb('shell','wm','size','reset');s.adb('shell','wm','density','reset')
set_size(100);s.click('Watching');wait_text('Your watching queues')

# History (2B): queue, then sitting, then what was watched. It is reached from the rail.
# History names days with the emulator's clock, in the emulator's time zone. The fixture dates its
# sittings with this container's clock, at each request: they start 3, 27 and 52 hours before it,
# and the Paper Moons queue was last watched 50 hours before it. tools/tv-checks.sh sets the
# emulator to this clock, because a snapshot load sets the guest clock back. With the clocks apart,
# History names other days, such as "last watched yesterday" for that queue.
skew=int(s.adb('shell','date','+%s').decode().strip())-time.time()
assert abs(skew)<120,f'The emulator clock is {skew:+.0f} s from the fixture clock, so History names the wrong days. Run the checks with tools/tv-checks.sh, which sets the emulator clock.'
zone=ZoneInfo(s.adb('shell','getprop','persist.sys.timezone').decode().strip() or 'UTC')
def day(at,now):
    """QueueDetail.day: Today, Yesterday, or the weekday and date, with the year when it is not
    this year (a sitting late in December, seen on January 1 or 2)."""
    date=datetime.fromtimestamp(at,zone).date();today=datetime.fromtimestamp(now,zone).date()
    if date==today:return 'Today'
    if date==today-timedelta(days=1):return 'Yesterday'
    return f'{date:%A, %B} {date.day}'+('' if date.year==today.year else f', {date.year}')
def days(hours):
    """Every label for the time this many hours before the fixture's clock. The fixture reads this
    container's clock, and the app the emulator's (skew apart), each between the History click and
    now; a few seconds more cover the one-second resolution of the skew. A label changes at most
    once in each span, so the ends of the two spans give every label a midnight in them allows."""
    fixtures=(asked-5,time.time()+5);apps=(asked+skew-5,time.time()+skew+5)
    return {day(fixture-hours*3600,app) for fixture in fixtures for app in apps}
asked=time.time()
s.click('History');wait_text('3 sittings in 2 queues · Last 30 days')
assert get('/_history_requests')[-1]=={'days':30}
wait_text('Every queue · Watch history'.upper())
wait_text('1 locked queue is not shown · Enter PIN')
spans=[m for m in map(re.compile(r'^([A-Z]+(?:, [A-Z]+ \d+(?:, \d{4})?)?) · (ABOUT )?\d+:\d\d [AP]M( TO \d+:\d\d [AP]M)?$').match,texts()) if m]
assert len(spans)==3,[t for t in texts() if ' · ' in t]
assert sum(bool(m.group(2)) for m in spans)==1,'A play recorded before exact times says about'
# The sittings in screen order: Movies & Shows (3 and 27 hours ago), then Paper Moons' queue (52).
for m,hours in zip(spans,(3,27,52)):
    assert m.group(1) in {d.upper() for d in days(hours)},('Sitting',hours,'hours ago is named',m.group(0),'not',days(hours),'in',zone)
wait_text('Orbit Nine · S1 · E9 · The signal · 62%');wait_text('Orbit Nine · S1 · E7 · Drift · Recorded by the queue')
# 50 hours is always at least two calendar days ago, so it is named by its weekday, in its own case.
assert not days(50)&{'Today','Yesterday'},days(50)
wait_text('Paper Moons');wait(lambda:[t for t in texts() if t in {'1 sitting · last watched '+d for d in days(50)}],f'1 sitting · last watched {sorted(days(50))} ({zone})');wait(lambda:any(t.endswith('times are approximate') for t in texts()),'the approximate footer')
order('Movies & Shows','Orbit Nine · S1 · E9 · The signal · 62%','Movies & Shows · 2','Paper Moons')
assert not any('Plex' in t for t in texts()),'Source-neutral copy'
s.shot('history')
sitting=next(n for n in nodes() if n.get('content-desc','').startswith('Movies & Shows. ') and '62%' in n.get('content-desc',''))
x1,y1,x2,y2=bounds(sitting);s.adb('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));time.sleep(.5)
wait_text('Continue the queue');wait_text('Play S1 · E9 · The signal');wait_text('Play S1 · E8 · Old friends');wait_text('Open the queue')
s.shot('history-panel');s.click('Open the queue');wait_text('Show whole queue · 10 items')
s.back();wait_text('3 sittings in 2 queues · Last 30 days')
s.click('Period, Last 30 days');s.click('Last 7 days');wait_text('3 sittings in 2 queues · Last 7 days')
assert get('/_history_requests')[-1]=={'days':7}
s.click('Home');s.contains('What are we watching?')
assert 'FATAL EXCEPTION' not in s.adb('logcat','-d','-b','crash').decode()
print(f'PASS: Up next in play order (list, grid, and shuffled) with a switch to the whole queue, full queue list and grid chosen by the server ({columns} grid columns at 100/125%), lineup start and end, folded watched items, Start here (only and continue), watched marks with the Plex-history and Rules refusals, the player Up next action, and history by queue and sitting with approximate times and a period choice',flush=True)

# QueuePilot TV

A native Android TV preview with a TV-guide home screen of QueuePilot queues, Plex device-link sign-in,
profile selection, artwork browsing, and a Media3 player. The launcher label is
**QueuePilot**. It keeps the existing `dev.queuepilot.player.prototype` application ID, so
it updates the app formerly labeled QueuePilot Lab in place.

## Connect your library

Choose **Sign in with Plex**, open **plex.tv/link** on a phone or computer, and enter the
four-character code displayed on the TV. The app then opens the signed-in account's own Plex
Home profile and discovers its servers, with no profile choice. A single available server
connects automatically; multiple servers appear as cards. The rail's avatar opens the profile
picker, where protected profiles use their existing Plex Home PIN. No API token, profile name, or
Plex server address needs to be entered on the television. The profile picker marks a
protected profile **🔒 PIN** and the account owner **Owner**; other profiles carry no label.

The rail shows icons only while focus is in the content and expands with labels when focus
moves left onto it; Left lands on the selected entry, and Back from a top-level screen returns
to the rail.

With QueuePilot connected, Home is a TV guide. Each queue QueuePilot lists for the people
watching gets one row, in the server's order. The left column names the queue, shows up to three
faces and then a "+N" disc, and names its audience as text ("Ada, Grace"). The row shows what the
queue plays next on one time scale, from Now: one block per title, each named by itself, and a
marker after the last one: "Stops after this movie", "Stops after 6 episodes", "Queue ends after
3 episodes", "Keeps playing until you stop", or "Plays up to 12 episodes". A marker is drawn only
whole: it waits off screen until a sideways scroll brings all of it into view, and a row that has
ended left of the view keeps its marker at the timeline's left edge. Right on a last block that
is wider than the view brings its marker in. With larger system text, the marker widens with the
text, and a block's name takes one line when two would push its time out. The top of the screen
describes the focused block: its backdrop, name, episode line and year, when it starts and ends,
its length, and the clock. The ruler shows Now and each half hour, and a time that an edge of
the view would cut is left out, so every time it shows is whole, also while the guide scrolls.
Every row and the ruler scroll sideways together; Up and Down move by
time, and Back returns to the first block and Now. OK on a row's first block starts the queue
where it left off. OK on a later block of a Picks queue starts the queue from that title; in a
Rules queue it opens the full queue at that title. OK on a queue's name opens its full queue.
Rows are read from QueuePilot three at a time, the rows on screen first, and each fills in as it
answers; a row that cannot be read says why. Home reads the rows again whenever it opens, and
after 9 minutes, before QueuePilot forgets the lineup it showed. The media server's own
Continue watching row is under the guide, named by its server; a focused card keeps its focus by
its title when the row comes back in another order. Library, Search, History,
Watching, and Settings stay on the rail.

At the top left, the **Watching** control names the people watching, with their faces. Up from
the first row reaches it, and OK opens **Who's watching?**. It stays on screen when QueuePilot
cannot be reached. Without QueuePilot, Home shows the library and a card to connect QueuePilot.

A bedtime belongs to a person, and only some people have one; the owner sets it in QueuePilot's
people editor. Home shows a bedtime only when that person is being watched for (with Everyone,
everyone's): an amber flag at the time, "Bedtime 8:30 PM · Ada", in a lane of its own above the
ruler's times so it never hides one; one flag for people who share a time ("Ada and Grace"); and
an amber notch at the top and bottom edges of each row whose people include that person. A notch
at a side of the focus ring moves just clear of it. Two flags close together near the right edge
both show: the earlier one moves left. The lane takes room only when someone in QueuePilot has a
bedtime; without one, the rows keep that room. The top of the screen says how the focused title
fits its row's earliest bedtime: "Runs 1 h 31 min past Ada's bedtime" or "Done 1 h 9 min before
Ada's bedtime". A bedtime is a wall-clock time read in QueuePilot's `timeZone`; tonight's is the next
one, or one that passed less than 6 hours ago, and none shows when it is more than 8 hours away.
It never blocks, delays, or locks playback.

Watching lists every queue as a card. A card names its audience as text beside the faces, and
says whom the queue plays as ("Plays as Grace") as information only: nobody chooses a profile to
use a queue, because QueuePilot plays each queue as the profile it names. A queue locked on the
TV carries a lock. When QueuePilot cannot be reached, Home and Watching show the last saved
queues under "Saved queues · reconnect to start playback" and keep asking: after 2, 4, 8, 15
and 30 seconds, as soon as Android reports a network, and when the app resumes. The live
queues replace the saved ones as soon as QueuePilot answers, also when only the list for the
people picked was the saved copy, and the note goes with them. With no saved copy, Home says
that QueuePilot couldn't be reached and keeps the library and the Watching control.

With QueuePilot connected, a cold start asks **Who's watching?** before Home. It lists
QueuePilot's people, not Plex profiles, with **Everyone** first and chosen by default, in a
space-filling grid of large cards that scales to the number of people in the household. OK on a
person picks or removes them; picking a person ends Everyone, and removing the last person
turns Everyone back on. QueuePilot's own answer for those people says how many
queues fit, and the button reads "Show N queues". The choice is the people filter that Home and
Watching already use, so it survives a restart. Home's **Watching** control and Watching's
**Who's watching** button open the screen again with the current choice; Back there leaves the
choice unchanged.
A start from a card or the remote never stops at this screen; it plays at once. A return from
Recents to the app while it still runs resumes where it was. A cold start, which is a new process,
asks, also when Android brings back a task that a remote start opened. When Android recreates the
app while Who's watching is open, as a system font size change does, Who's watching comes back
with its choice. People's photos download on their own two threads, so they never delay the
queue list or Home's rows. It is the app's first screen in
Kotlin and Compose for TV, with the guide Home. While a people filter is active, Watching says
"Showing N of M queues" with a one-press **Clear**. The continue cards name
the media server they come from; an episode is named by its show, then
"S1 · E9 · Title". The rail's avatar switches profile. The chosen profile is used for library browsing,
search, title screens, a single title played outside a queue, and the server's own continue
row; a queue always plays as its own profile. D-pad focus outlines the selected
card. Back returns to the preceding screen. Libraries use square-cornered artwork cards,
and configuration dialogs use bounded widths. **Explore the demo** opens a fictional
catalog for reviewing the same native layout without an account.

Every queue card, each queue's name on Home, and the player's queue controls have an **Up
next** action. The queue page opens on **Up next**: the items QueuePilot plays next, in play order. It
is tonight's lineup from the QueuePilot engine, in the engine's order, which is random for a
shuffled queue. A show appears only as the episodes the lineup takes from it, never as its
whole episode list, and watched items and later episodes are left out. **Show whole queue**
lists the whole ordered queue instead, and **Show up next only** returns. The server chooses
the layout from the content: a list for a queue of mostly episodes, an artwork grid for a queue
of mostly movies. Each item shows whether it is watched, in progress, or not watched, and the
next item is marked. A line shows where tonight's lineup ends. In the whole queue, the list
opens at the next item with the watched items folded into one row; the grid keeps watched
cards in place, dimmed, and flows the items of every entry into one wrapping grid: an entry
gets a heading only when it holds more than one item, and the next item is marked by its own
badge. Select an item in either view for **Start here, then continue**, **Play only this
item**, or **Mark watched** / **Mark unwatched**. Starting at an item never marks the earlier
items watched. A Rules queue chooses its own order, so it lists its current lineup and offers
no Start here. An item whose watched state the media server keeps cannot be marked from the
TV, and its panel says so.

**History** on the rail shows every queue's watching by queue, then by sitting (a queue's plays
less than 75 minutes apart), then what was watched in it. It includes plays in other apps only
when a queue tracks them. A time recorded before exact times were kept reads "about". Select a
sitting to continue its queue, play one of its items again, or open the queue. Choose
7, 30, 90, or 365 days. A locked queue's history is left out until the TV PIN is entered, and
the screen says how many queues it left out.

**Locked queues.** A queue marked "Locked on TV" in QueuePilot asks for the household TV PIN
before it opens, plays, takes a title, or marks an item. The PIN is entered on a number pad with
the D-pad or the remote's number keys. A wrong PIN says how many tries are left; after five,
every try waits 60 seconds. A correct PIN keeps locked queues open until the app leaves the
foreground. QueuePilot enforces the lock (`423` until `POST /api/native/unlock`), not only the
TV, and with no PIN set nothing is locked.

**Display size** in Settings scales the whole interface and applies at once. **Auto**, the
default, sets the size from the screen's diagonal and the viewing distance, both entered in
the same panel (55 in and 9 ft until changed): the size is the fourth root of the ratio
between a 55 in screen's viewing angle at 10 ft (22.6°) and this screen's, rounded to 5% and
kept within 85% to 125%. A 97 in screen at 6.5 ft is **Auto · 85%**. A manual size from 50% to
125% in 5% steps overrides it, while text keeps an 80% scale floor and an 11 sp minimum so
labels stay crisp on a 1080p canvas. Grids gain columns at smaller sizes. The Media3 control groups
are scaled about their anchored edge. The title screen keeps a long title to two lines and a
summary to four, with **More** for the full text.

**Library browsing.** A library opens as one grid that keeps loading as focus moves down, with
no page buttons: the next page arrives before focus reaches the last loaded row, and focus
stays where it is while it arrives. **Sort** opens a side panel: Title, Recently added, Release
date, Rating, or Last watched. The choice is kept for that library and profile. In title order a
**# A–Z** bar runs down the right edge; a letter starts the grid at its first title and loads
the titles before it as focus moves up. Back from a title returns to that title, however deep
in the library it was. **Search** (on the rail, and in each library's header for that library
alone) takes the on-screen keyboard, and voice when the device has a speech recognizer, and
groups the results as Movies, Shows, and Episodes; a result opens its title screen.

**Recently Added.** A movie or show library's own screen starts with a Recently Added row above
its grid. A movie library lists its 20 newest movies (`all?type=1&sort=addedAt:desc`). A show
library reads its 60 newest episodes (`all?type=4&sort=addedAt:desc`) and shows one card per
show, newest first, with the count ("3 new episodes"); a card opens the show. The row is on the
library's first screen only: not in a show, a season, a folder, a collection, or search. Its
cards are spoken as "Recently added, …", so they are never confused with the grid's. A fresh visit
starts with focus on the row's first card, with the screen at its top; Back from a title returns
to the card it was opened from.

**View as Folders.** The library's Sort panel also has **View as · Titles / Folders**, kept per
library and profile like the sort. Folders lists the library through the media server's folder
browsing (`/library/sections/<key>/folder`, and `?parent=<id>` for a folder inside it), with
folders first as folder tiles and then the files. Back walks up one folder. Folders keeps the
server's folder order, so its panel (**Options · Folders**) offers no sort and the grid has no
letter bar. A server that ignores paging for a folder listing sends the whole folder at once,
or the same first page again; either way the grid then stops asking for more.

**All Movies and Shows** is the first card under both Series and Movies. It merges every movie
and show library that it includes into one grid, and each title carries a small chip with its
library's name in that library's own color (Charcuterie's categorical hues, without Lime, which
is the focus color; a library keeps its color by its place in the server's library order). A
library's Sort panel has **In All Movies and Shows · Included / Not included**. A library is
included by default, except one viewed as Folders, which stays out until it is included by hand,
so demo content stays separate without any library name in the app. A choice equal to the
view's default is not stored, so the default keeps following the view. The media server has no
listing across libraries, so the TV reads each included library in pages of 500 titles, merges
them, and keeps them for five minutes; a grid keeps the read it started with until it is opened
again, so its pages and letters always agree. All five sorts, the # A–Z letter bar, the count line, and
infinite scroll work in the merged grid, sorted on the TV: title order ignores a leading "The",
"A", or "An", accents and case, and uses Plex's `titleSort` when it differs; missing dates or
ratings sort last. Its Search searches each included library (`/hubs/search` with each
`sectionId`) and merges the results once each. Not available in the merged grid: an offline
saved copy (it needs the server), and a sort order identical to the server's in every language;
the server's own title order can differ for articles of other languages.

**Add to queue** on a title screen, and on a show's season list, lists every Picks queue, each
with its audience ("Ada, Grace"); a locked queue carries a lock and asks for the TV PIN. The
title goes to the top of the chosen queue, and a title already in it is reported, not repeated.
An episode is added as its show. A Rules queue chooses its own titles and cannot take one; the
panel says so instead of offering it. This needs
QueuePilot's `POST /api/native/queues/:setId/items`.

A title screen shows what Plex sends about the title: year, content rating, length or season
and episode counts, studio, genres, critic and audience scores, time left or episodes
watched, director and writers, and a cast row with portraits. A show's season list and a
season's episode list start with the same facts for that show or season.

**Extras.** A title screen and a show's season list show the title's extras from Plex
(`/library/metadata/<key>/extras`) in one row per kind: Trailers, Behind the scenes, Deleted
scenes, Featurettes, Interviews, Scenes, Shorts, and Other (music videos and anything else Plex
names). Plex's numbered `extraType` decides the kind; its `subtype` word is read when the number
is missing. **Play trailer**, beside Play, starts the first trailer. An extra reports nothing to
Plex and never touches a queue, so it is never marked watched and never moves the title's resume
point. Back, or the extra's end, returns to the same title screen with focus on the extra. A movie
or episode played from its title screen, outside a queue, also returns to its title screen when
it ends, with focus on its first extra (or on Play when it has none); a queue still moves to its
next item.

**Go to show**, **Go to season**, and **Go to collection.** An episode's title screen opens its
show or its season; when a listing leaves out the season's key, the episode's record supplies it.
A movie's title screen and a show's season list offer Go to collection when the title has
`Collection` tags: one collection opens at once, and several open a side panel to choose from.
The collection is found by name in `/library/sections/<key>/collections` and opens in its own
order (`/library/collections/<key>/children`); if the name is not listed, the section filtered to
the collection's tag is shown instead, in the section's order.

**Mark watched** on a show's or a season's list opens a panel that says how many episodes it
changes, for which profile, and how many are watched now. **Watched** sends Plex's `/:/scrobble`
and **Unwatched** sends `/:/unscrobble` on the show or season, with the chosen profile's token;
Cancel changes nothing. The facts line then shows the new count.

**Look.** The colors, radii, and type are the QueuePilot web app's: Charcuterie's `daylight`
variant in the dark scheme, with Charcuterie's categorical Lime as the accent and a 3 dp lime
focus ring. Every color is a named token in `TvTheme.java`, the only file allowed to hold a
color literal (`tools/theme_check.py`, which reads Java and Kotlin). Compose screens take the same
tokens through `QueuePilotTvTheme.kt`. The typeface is Charcuterie's Outfit, bundled from
`google/fonts` under the SIL Open Font License (`tools/fonts/OFL.txt`, `tools/fonts/fetch.sh`).

Icons are [Lucide](https://lucide.dev) icons, vendored as Android vector drawables from
the pinned `lucide-static` release under its ISC license (`tools/lucide/LICENSE`). They mark
the rail, the player controls, Skip, the Settings rows, the queue card labels, and the title
actions, the queue page and its item panel, and the history. Each one sits beside a text label
or carries a spoken name.

Credentials and the profile roster are encrypted with Android Keystore. Previously connected
unprotected profiles can use their saved server credentials and catalog cache without a
Plex cloud lookup. Protected-profile switching currently requires an online PIN check.
An unreachable server still cannot stream media, and cached tokens cannot renew themselves.
Account credentials go only to Plex; discovered server credentials go only to direct server
connections. Redirects and relays are refused, and cleartext server connections are limited
to local private IP addresses.

## Playback and current limits

The player opens supported files directly with Media3, reports decoded video dimensions,
and offers a Cast overlay. Artwork cards request a 720-pixel derivative; title artwork
requests 1440 pixels. Each picture is decoded no larger than the view that shows it, on its own
background threads, and the most recent 32 MB of decoded artwork stays in memory, so Back draws a
screen's pictures at once. The detail screen can compare actual 240px and 1440px responses.
The interface does not claim native 4K composition on every Android TV device.

Connect a QueuePilot server in Settings or Watching. The TV lists **Plex queues only**,
with people portraits, the audience as text, and the existing required/optional audience
filter. A queue starts
inside the app using an engine-produced plan. The TV is authorized as a household device: its
Plex profile must belong to the server owner's Plex Home, and it never has to match the queue.
The session hands the TV the queue profile's grant for each server the queue's items live on,
and the TV streams the queue's items with it, so a queue plays, scrobbles and records history as
the profile the queue names, whoever is holding the remote.

While anything plays, the Android media session names it in one line ("Orbit Nine · S1 E9 ·
The signal") and carries its poster, as image bytes and, for a title on QueuePilot's own Plex
server, as QueuePilot's tokenless poster address. Other devices that read the TV's
now-playing status, such as a universal remote through its Cast integration, show that title and
poster instead of an app icon. No Plex address, which would carry a token, is published.
Native playback never sends `/api/play` or controls another app or the room.

Playback sends profile-scoped Plex progress and resume history. Queue starts also preserve
QueuePilot-owned history and authored section boundaries. Pending native progress is encrypted
locally and retried in order, off the main thread. Repeated progress reports of the same state
keep only the latest, and at most 200 events wait. A session that QueuePilot refuses, and an
event that fails 20 times with a server error or for longer than a session lasts (24 hours), is
retained for review as its latest event, for the last 20 such sessions, rather than silently
borrowing owner privileges. Queue snapshots and the people filter survive restart;
starting a new queue still requires the server. An active lineup is not restored after a crash.

The Cast overlay shows available portraits, actor names and roles from Plex metadata.
It is the title cast, not scene-by-scene actor recognition. An episode lists its own credits
first, then its season's and show's, once each: many libraries keep the cast only on the show.
Portraits load through the connected server's image transcoder, including external portrait
URLs; a portrait the server cannot fetch is requested directly without credentials.
Profiles also show their avatars.
**Rewind on resume** is Off by default. Choose 1, 3, 5 or 10 seconds in Settings; a stored
choice is kept.

**Audio and subtitles follow Plex.** The player plays the audio and subtitle streams that Plex
marks `selected="1"` on the part for the profile that is playing. Plex derives that mark from the
profile's own choice for the title and from the account's language settings on plex.tv. When
Plex chose an audio stream but no subtitle stream, subtitles are off. Only when Plex selected
nothing at all does the app use the playing profile's plex.tv settings (`GET /api/v2/user`,
its `profile`): the default audio language when automatic audio selection is on, otherwise the
file's default audio stream; and subtitles in the default subtitle language, always or only
with audio in another language, as the account's subtitle mode says, preferring full subtitles
to forced ones. A subtitle is never shown in another language. A library title uses the chosen
profile's settings. A queue item uses the queue profile's settings, which the plan carries as
`languages`, because the TV holds no plex.tv token for another profile. QueuePilot servers send
them from server pull request 389 on; an older server omits them. A plan without them falls back to the chosen profile's settings only when the queue plays as the
chosen profile; another profile's queue then keeps Plex's selection. The chosen profile's
settings never apply to another profile's queue. Changing a track in the player saves it for that profile with
`PUT /library/parts/<id>?audioStreamID=<id>&allParts=1` (or `subtitleStreamID`, 0 for Off), as
Plex's own players do; a queue item saves with the queue profile's grant. Subtitle files beside
the media (SRT, WebVTT, ASS) are loaded with the video so they can be chosen. Embedded ASS
still uses the libass renderer.

**Resume.** A title with a saved position asks first: **Resume from 12:34** or **Start from the
beginning**. Resuming honors Rewind on resume. Back closes the question and plays nothing. A
queue continues where QueuePilot says, without asking: a queue's card or its first block on Home
starts it where it left off.

**Chapters, Up next, and Cast & X-Ray.** Press **Down** during playback (from hidden controls or
the bottom transport bar) to reveal stacked rows below the timeline: **Chapters** (with Plex
chapter images or BIF frames and a **NOW** badge), **Up next** (the queue's upcoming items with
projected start times), and **Cast & X-Ray** (actors and crew). Selecting a chapter seeks to it
inside a queue's authored section; selecting the first Up next card advances the queue, and other
cards open the full queue page.

**Direct D-pad seeking and Plex-style player controls.** The player replaces Media3's stock
controller with Compose for TV controls (`PlayerOsd`) that keep the center of the video clear:
- With controls hidden, **Left/Right** skips immediately by the configured `SkipIntervals`
  (under an hour forward is 10 seconds, an hour or longer is 30 seconds, back is 10 seconds; all
  three are configurable in **Settings → Playback**), coalescing repeated taps within 800 ms, and
  shows a minimal seek HUD with a BIF preview thumbnail on both taps and holds.
- **Holding Left/Right** accelerates smoothly through **2×, 4×, 8×, 16×, and 32×** scrub tiers and
  commits a single seek on release.
- **OK/Center** opens the bottom controls on Play/Pause without pausing; **Up** focuses the
  timeline; **Back** dismisses an active Skip Intro / Skip Credits prompt, closes open popovers or
  rows, hides controls, or exits playback.
- **Up** from the focused timeline hides the controls, as in Plex. If timeline taps have not
  sought yet, **Up** seeks first. With a Skip Intro / Skip Credits button on screen, **Up** moves to it instead.
  With the Info panel open, **Up** from the `Info` chip reaches the panel's **Pin** button, and
  **Down** returns to the chip.
- The skip-back and skip-forward buttons draw their seconds inside the arrow's ring. The numeral
  is sized from the icon, so a larger system font or a smaller Display size cannot push it out.
- Right-aligned **format and bitrate chips** (`Video`, `Audio`, `Subtitles`, `Speed`, and `Info`
  with total stream bitrate) open non-center-blocking bottom-right popovers (Left/Right switches
  between neighboring pickers) without dimming or covering the center of the picture. Format chips
  describe source streams only and never claim passthrough.

**Match frame rate** (On by default) asks Android for the display mode whose refresh rate is the
video's frame rate, or a whole multiple of it, at the current resolution, through the window's
`preferredDisplayModeId`. `Surface.setFrameRate` changes the refresh rate only when the change is
seamless unless the app passes `CHANGE_FRAME_RATE_ALWAYS`, which needs Android 12; an HDMI mode
change is never seamless, and the NVIDIA Shield runs Android 11. A display already at a whole
multiple keeps its mode, so a 29.97 fps video on a 59.94 Hz display causes no switch. Leaving the
player clears the request. The frame rate comes from Plex's video stream, else from the decoder.
The switch comes before the file opens: HDMI connects again at a switch, and sound that is already
open can be lost. The video opens once the display shows the mode and the HDMI audio has been back
for a second, and after eight seconds in any case. A switch during playback, after the setting
changed, stops the video for the same wait.

**Subtitle size and background.** Text subtitles (SRT, WebVTT and similar) use Android's caption
style: size, font, color, and background, from the device's caption settings, which
**Settings → Playback → Subtitle size and background** opens. Styled ASS subtitles keep their
own look.

**When a file can't play directly** (Settings → Playback) decides what happens when this TV
can't open a file, has no decoder for its video or audio, or fails to play it. A file that asks for more
than a decoder lists is tried first, because some decoders play more than they list. **Ask** (the default) shows the reason, such as
"This TV can't open WMV files like this one.", with two buttons: **Convert on the server** and
**Stop so I can fix the file**. **Convert on the server** and **Stop** do that without asking.
When only the audio stands in the way, the video is copied as it is, 4K HEVC too, and the audio
becomes AAC. Conversion uses Plex's universal transcoder: the app asks Plex's `decision` endpoint first, then
plays HLS with H.264 video and AAC, AC3, E-AC3, or MP3 audio, copying streams the TV can play.
It continues from the same point, as the same profile (a queue item converts with the queue
profile's grant), so watch progress and scrobbling reach the right account. Plex's selected
audio is converted; a subtitle from inside the file is burned into the picture, after the app
saves it as the profile's choice, because Plex burns the stored one (if Plex refuses that save,
nothing is converted). A subtitle file beside the media stays as you had it. A paused conversion is kept
alive, and leaving the player or a failure of the converted stream ends it on the server. If Plex refuses, its
reason is shown. A network failure is never offered for conversion.

**Sound that doesn't start.** When the TV's sound output refuses the audio, or takes it and never
plays it, the app opens the file once more by itself. A second failure within a minute says that the
sound didn't start, that the file seems fine, and offers a conversion of the sound.

**Dolby Vision profile 7**, the kind on Ultra HD discs, plays as Dolby Vision where the decoder and
the display have it, and as the HDR10 picture inside the file where they don't.

**Settings → Playback** holds these options, and the player's options menu opens the same panel
as **Playback settings**, so they are one press away while watching.
Plex intro and credits markers show **Skip Intro** or **Skip Credits** at the bottom right
while playback is inside the marker. The button takes D-pad focus without pausing; Enter
seeks to the marker end. It hides after eight seconds unless the controls are showing, and
when playback leaves the marker. Final credits (Plex's `final` flag, or credits ending within
two seconds of the end) finish the title instead: Plex receives a finished timeline and a
queue moves to its next item. Skips never leave an authored queue section, and nothing is
skipped automatically.
While seeking—whether via instant D-pad skips, hold-scrubbing, or the focused timeline—a preview
of the frame at that time appears above the bar with the timestamp and chapter name beneath it. The
thumbnails come from Plex's seek index (`/library/parts/<id>/indexes/sd`, a BIF file), preloaded
at player start and decoded off the main thread into a 12-frame LRU with ±2 frame prefetch; a file
over 32 MB or one that does not parse is ignored, and the time is shown alone. Queue playback keeps
the preview inside the authored section.
Browsing and settings use a side panel; playback audio, subtitle, video, and speed popovers stay
anchored bottom-right above their launching chips. Back closes a popover and returns focus to its
chip; playback controls stay visible while a popover is open. Embedded Matroska ASS uses libass
with attached fonts, authored styles, positioned signs, drawings and animation. See
[ASS rendering](docs/ass-rendering.md) for its resource bounds and seek limitations.
See [native sessions](docs/native-sessions.md).

**Playback stats and Info panel.** `PlaybackStats` runs in every build and samples once a second
only while the controls or the top-right **Info** panel (toggled from the total-bitrate chip or
the Info key, and pinnable per profile) are visible: video and audio bitrates at the playhead and
their averages beside Plex's stated rates, 60-second sparklines, total stream rate, network
throughput and Media3's bandwidth estimate, seconds buffered ahead with a `Sustainability` verdict,
rebuffers, dropped frames, fps, and Direct play vs Converted status. On a debuggable build,
`adb shell am start -n dev.queuepilot.player.prototype/dev.queuepilot.player.MainActivity --ez playback-stats true`
still enables the plain-text debug readout and `PlaybackStats` logcat samples (`false` turns it
off). On the emulator a sample costs well under a millisecond of main-thread time and allocates
nothing; see [performance](docs/performance-2026-11.md#playback-stats-cost).

This preview converts on the server only when a file can't play directly; it does not lower
quality for a slow network. It does not import real story ordering manifests, or download media. External ASS and ASS in other containers remain
outside the custom renderer. HDR conversion, Dolby Vision, and passthrough still need
explicit device evidence.
Library grids request pages of about 48 items, always whole rows. Demo Episode 9 → OVA → Episode 10 ordering and
progress remain separate from real Plex items. Use this for testing rather than the family
player's default viewing sessions.

## Build and test

The toolchain uses official Eclipse Temurin, Google Android SDK, Android TV API 30,
Gradle 8.13, AGP 8.13.2, Google Media3 1.11.1, Kotlin 2.4.10, and Jetpack Compose for TV
(Compose bill of materials 2026.06.01, `androidx.tv:tv-material` 1.1.0). The app requires
Android 11 or newer. The screens are Java Views today; new and redesigned screens are Kotlin
and Compose for TV ([decision](docs/decisions/2026-11-17-the-tv-app-moves-to-kotlin-and-compose-for-tv-screen-by-screen-and-no-source-file-grows-past-a-size-limit.md)).
Build the Docker toolchain with `docker build -t queuepilot-player-build:0.1 tools`.

```sh
./tools/build.sh /absolute/path/to/queuepilot-player /absolute/path/to/build-cache
```

The build runs unit tests, Android lint, ktlint (Kotlin formatting), and builds the debug and
release APKs. CI (`.forgejo/workflows/ci.yml`) runs the same steps, without the native ASS library, plus
`tools/theme_check.py` and `tools/size_check.py` on every pull request that changes more than
documentation. `size_check.py` fails any source file over 400 lines unless
`tools/size-exceptions.txt` lists it with a ceiling it may not pass.

Forgejo is the working repository. After each push to `main`, `.forgejo/workflows/publish.yml`
pushes `main` to the public copy at <https://github.com/Sawtaytoes/queuepilot-player>
([decision](docs/decisions/2026-11-25-the-public-github-copy-is-pushed-from-forgejo-and-every-commit-uses-the-no-reply-address.md)).

TVs get the release APK, `android/app/build/outputs/apk/release/app-release.apk`. R8 shrinks it,
and it is not debuggable, so Android compiles it ahead of time. It is signed with the key in the
build cache's `android/debug.keystore`, which signed every debug build the TVs had, so it installs
over one in place and keeps the sign-in and settings ([decision](docs/decisions/2026-11-17-tvs-get-a-release-build-signed-with-the-key-of-their-debug-installs.md)).
Preserve and back up the cache's `android` directory: an APK signed with any other key cannot
update the TVs. The debug APK, `android/app/build/outputs/apk/debug/app-debug.apk`, is for
development. Before a TV gets a release APK, the emulator checks and `tools/upgrade_smoke.py`
must pass against it.

```sh
adb install -r android/app/build/outputs/apk/release/app-release.apk
adb shell am start -n dev.queuepilot.player.prototype/dev.queuepilot.player.MainActivity
```

ADB is only a deployment/testing tool. The app performs its own authentication and playback.
The disposable emulator fixture checks code authorization, cancellation, expiry, profile PINs,
discovery, encrypted storage, media playback, and remote navigation. It uses invented data,
refuses physical-device targets, and accepts fixture routing only on an emulator.
See [test environment](docs/testing.md) and [verification](docs/verification-0.6.3.md).
`tools/perf_probe.py` measures start time, frames, memory, and main-thread work in the
emulator; see [performance](docs/performance-2026-11.md).
The emulator checks run in the shared, browser-reachable [QueuePilot Test environment](test-environment/README.md)
without involving a household TV; `tools/tv-lab.sh test` runs them there.

## Foundation

This is independent Java/Android code, not a Plezy fork. Plezy is a reference for the Plex
protocol, pending its dependency provenance review. The standard Plex authorization flow
does not require adopting Plezy. Roku needs a separate BrightScript/SceneGraph client;
see [Roku evaluation](docs/roku.md).

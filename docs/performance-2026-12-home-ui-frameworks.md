# Home screen benchmark, December 2026: Views, Compose for TV, and React Native for TV

Measured 2026-12-22 on an NVIDIA Shield. The question: is React Native too slow for the app's
browsing screens? The player stays native in every case, so nothing here measures playback. This
report gives numbers and names no winner; a decision record is separate.

## The decision rule

The rule was fixed before the first run. React Native "keeps up" when, with compiled code, it is
no worse than Compose by more than each limit.

| Line | React Native | Compose | Worse by | Limit | Result |
| --- | --- | --- | --- | --- | --- |
| p95 frame time | 16.5 ms | 14.4 ms | 2.1 ms | 3 ms | Pass |
| Frames over 16.7 ms | 4.7% | 2.9% | 1.8 points | 3 points | Pass |
| p95 key to ring | 87.0 ms | 68.4 ms | 18.6 ms | 17 ms | **Fail** |
| Cold start to first posters | 539 ms | 475 ms | 64 ms | 500 ms | Pass |
| PSS on open | 230.2 MB | 75.8 MB | 154.4 MB | 60 MB | **Fail** |
| PSS after full scroll | 266.4 MB | 368.5 MB | -102.1 MB | 60 MB | Pass |
| Blank cards in held scrolling | 0 frames | 0 frames | 0 | None that Compose does not show | Pass |

The key-to-ring line fails by 1.6 ms, which is less than the difference between two runs of the same
app. Compared round by round, React Native was 13.0 to 24.1 ms slower, and one of the five rounds
was inside the limit. The limit of 17 ms is one refresh of the display. The rule names one memory
limit; it is applied here to both moments that were measured, and they disagree.

## Results

Each value is the median of five runs, with the lowest and highest run in parentheses. "Compiled"
is after `cmd package compile -m speed -f`. "Sideloaded" is after a plain `adb install`, which is
how the TVs get the app today: Android has then compiled none of the app's code. It can compile
some of it later, while the TV is idle; that later state was not measured.

| Compiled | Views | Compose | React Native |
| --- | --- | --- | --- |
| Frame p50, ms | 9.0 (8.9-9.1) | 7.5 (7.3-7.6) | 12.3 (12.2-12.4) |
| Frame p90, ms | 11.1 (10.8-11.2) | 11.5 (11.3-11.9) | 15.3 (15.2-15.4) |
| Frame p95, ms | 13.3 (12.4-14.5) | 14.4 (13.7-15.2) | 16.5 (16.4-16.7) |
| Frame p99, ms | 18.3 (17.4-19.1) | 24.5 (22.7-25.8) | 20.1 (19.9-20.6) |
| Frames over 16.7 ms, % | 1.9 (1.3-2.2) | 2.9 (2.7-3.6) | 4.7 (4.2-5.1) |
| Frames over 33.3 ms, % | 0.0 (0.0-0.0) | 0.3 (0.1-0.3) | 0.0 (0.0-0.0) |
| Started a refresh late, % | 0.0 (0.0-0.0) | 0.2 (0.1-0.3) | 0.0 (0.0-0.0) |
| Key to ring p50, ms | 52.9 (49.6-54.4) | 50.3 (46.1-53.2) | 76.7 (74.4-78.5) |
| Key to ring p95, ms | 67.8 (60.2-71.0) | 68.4 (62.9-72.0) | 87.0 (84.9-87.7) |
| Wrong moves | 2 (2-2) | 0 (0-0) | 0 (0-0) |
| Cold start `TotalTime`, ms | 584 (569-618) | 377 (352-402) | 333 (315-341) |
| Cold start to first posters, ms | 575 (566-610) | 475 (421-503) | 539 (521-597) |
| PSS on open, MB | 110 (108-123) | 75.8 (75.5-89.0) | 230 (217-231) |
| PSS after full scroll, MB | 301 (293-313) | 369 (356-387) | 266 (255-272) |
| APK, arm64, MB | 6.0 | 7.6 | 21.9 |

| Sideloaded | Views | Compose | React Native |
| --- | --- | --- | --- |
| Frame p50, ms | 9.1 (9.0-9.1) | 7.6 (7.3-7.9) | 12.2 (12.2-12.3) |
| Frame p90, ms | 11.3 (10.9-11.9) | 12.4 (12.0-13.2) | 15.9 (15.8-16.0) |
| Frame p95, ms | 13.5 (12.2-14.4) | 16.6 (15.3-17.8) | 17.5 (17.2-18.1) |
| Frame p99, ms | 19.0 (17.7-20.1) | 59.2 (50.9-65.6) | 21.8 (20.3-23.4) |
| Frames over 16.7 ms, % | 2.1 (1.7-2.6) | 5.0 (4.1-5.5) | 6.8 (6.6-7.3) |
| Frames over 33.3 ms, % | 0.0 (0.0-0.0) | 2.2 (1.6-2.4) | 0.0 (0.0-0.1) |
| Started a refresh late, % | 0.0 (0.0-0.0) | 1.7 (1.5-1.8) | 0.0 (0.0-0.0) |
| Key to ring p50, ms | 53.9 (48.9-55.0) | 52.7 (50.6-59.8) | 80.5 (77.4-82.0) |
| Key to ring p95, ms | 68.6 (64.6-69.7) | 311 (288-359) | 87.1 (86.8-88.9) |
| Wrong moves | 2 (2-2) | 6 (5-7) | 0 (0-0) |
| Cold start `TotalTime`, ms | 828 (792-844) | 730 (725-743) | 374 (354-381) |
| Cold start to first posters, ms | 633 (602-663) | 914 (905-947) | 823 (743-839) |
| PSS on open, MB | 162 (161-166) | 124 (123-125) | 266 (264-267) |
| PSS after full scroll, MB | 352 (345-354) | 385 (358-451) | 306 (302-309) |

Lower is better in every row. A frame longer than 16.7 ms does not always miss a refresh, because
Android can have more than one frame in progress. "Wrong moves" counts, for each run, the key
presses that ended on a card that the key does not point to. `TotalTime` ends at the first frame,
and React Native's first frame can come before its JavaScript has drawn anything, so compare the
time to first posters instead. That time is taken when a window copy is asked for, not when it is
done. A copy asked for while the first frame is still being drawn waits for that frame, so the time
can be shorter than `TotalTime`: by 195 ms at the median for the sideloaded Views app. For slow
first frames, read it as a lower bound.

### By scene, compiled

| Scene | Value | Views | Compose | React Native |
| --- | --- | --- | --- | --- |
| 24 single presses | Frame p95, ms | 10.8 (10.5-12.7) | 10.0 (9.7-10.2) | 14.6 (14.3-14.8) |
| 24 single presses | Over 16.7 ms, % | 0.8 (0.0-1.4) | 0.0 (0.0-0.0) | 0.6 (0.0-1.4) |
| 24 single presses | Key to ring p95, ms | 59.5 (53.8-72.0) | 53.7 (49.6-54.8) | 80.8 (65.5-88.3) |
| Held Right | Frame p95, ms | 14.2 (14.0-16.0) | 14.1 (13.4-15.2) | 18.9 (18.0-19.3) |
| Held Right | Over 16.7 ms, % | 2.6 (1.7-4.3) | 0.9 (0.0-2.7) | 12.1 (8.6-13.8) |
| Held Right | Key to ring p95, ms | 68.3 (52.1-69.6) | 52.7 (51.7-67.6) | 87.0 (85.7-87.3) |
| Down and up | Frame p95, ms | 19.8 (16.7-20.3) | 26.5 (23.3-28.5) | 18.4 (15.8-20.5) |
| Down and up | Over 16.7 ms, % | 7.4 (5.7-9.0) | 19.0 (16.7-20.7) | 8.2 (2.5-16.4) |
| Down and up | Key to ring p95, ms | 64.4 (59.9-67.2) | 72.7 (63.1-79.5) | 83.4 (75.2-88.6) |
| Mixed | Frame p95, ms | 11.7 (11.5-13.1) | 13.0 (12.6-14.2) | 16.7 (16.1-17.6) |
| Mixed | Over 16.7 ms, % | 1.0 (0.5-1.7) | 1.8 (1.3-2.0) | 4.9 (3.0-6.4) |
| Mixed | Key to ring p95, ms | 67.2 (66.4-71.1) | 66.1 (59.4-71.8) | 86.4 (85.4-88.0) |

Sideloaded Compose loses most of its time in "down and up": its p95 frame time there is 135 ms
and its p95 key to ring is 537 ms. While a key is held, focus jumps back and some key repeats do
nothing. The compiled app does not do this.

### Compose with only its baseline profile

| Compose | Sideloaded | Baseline profile only | Compiled |
| --- | --- | --- | --- |
| Frame p95, ms | 16.6 (15.3-17.8) | 15.4 (14.9-15.9) | 14.4 (13.7-15.2) |
| Frames over 16.7 ms, % | 5.0 (4.1-5.5) | 4.0 (3.8-4.5) | 2.9 (2.7-3.6) |
| Key to ring p95, ms | 311 (288-359) | 74.5 (73.3-75.8) | 68.4 (62.9-72.0) |
| Wrong moves | 6 (5-7) | 1 (0-1) | 0 (0-0) |
| Cold start `TotalTime`, ms | 730 (725-743) | 377 (353-409) | 377 (352-402) |
| Cold start to first posters, ms | 914 (905-947) | 476 (454-520) | 475 (421-503) |
| PSS on open, MB | 124 (123-125) | 75.2 (75.1-88.7) | 75.8 (75.5-89.0) |

Three runs. The app was installed, opened once for 20 seconds, and compiled with
`-m speed-profile`, so the profile is the one in the APK plus what Android saw in those 20
seconds. The cold start is as fast as fully compiled code. Down and up is between the two: its p95
frame time is 45.9 ms, against 26.5 ms compiled and 135 ms sideloaded. An `adb install` does not
compile a profile by itself.

### Blocked threads

Two compiled runs of each app, with every message of the main and JavaScript threads timed. These
runs are separate from the ones above.

| App and thread | p95 message, ms | Longest, ms | Messages over 16.7 ms in a run | Busy in a run, s |
| --- | --- | --- | --- | --- |
| Views, main | 6.3 | 14.0 | 0.0 | 5.8 |
| Compose, main | 5.9 | 25.6 | 1.0 | 6.9 |
| React Native, main | 8.1 | 15.6 | 0.0 | 7.2 |
| React Native, JavaScript | 11.8 | 26.7 | 15.0 | 3.5 |

The p95 is the median of the eight scenes (two runs of four). The longest message is from either
run. The last two columns are the mean of the two runs.

The React Native main thread was never blocked for a whole refresh. Its JavaScript thread was, at
times, most often while a key was held. That delays the ring and not the scrolling, which runs
without JavaScript.

### Missing cards

Three compiled recordings of each app: Right held along the first row, Left back, Down held
through the rows, and Up. `device/blanks.py` looks in every recorded frame for a dark patch as
large as a card. As a check, it found the card in all 66 frames of a recording in which one card
was painted over, and in all 66 with the placeholder's color, and in none of the same frames
without the paint. A recording stores a frame only when the picture changes. Two earlier sets of
recordings were discarded because of the scene, not the apps: the first ran past the end of the
row, where empty space looks like a missing card, and the second moved Compose's focus to the rail.

| Three recordings of each app | Frames | With a missing card | With a card without its picture |
| --- | --- | --- | --- |
| Views | 864 | 0 | 0 |
| Compose | 794 | 0 | 0 |
| React Native | 870 | 0 | 0 |

### The installed app

QueuePilot 0.6.17-preview on the same Shield: Home, and one library grid, with read-only
navigation and nothing played. Its data comes from the network and its screens differ from the
bench screen, so these numbers place the bench apps; they do not compare frameworks.

| | Compiled | Sideloaded |
| --- | --- | --- |
| Home: frames p50, ms | 9.3 (8.9-9.5) | 10.4 (10.1-10.7) |
| Home: frames p95, ms | 16.0 (14.7-16.5) | 29.4 (27.9-38.8) |
| Home: frames over 16.7 ms, % | 4.0 (3.6-5.2) | 11.2 (9.2-12.3) |
| Home: frames over 33.3 ms, % | 0.4 (0.0-0.4) | 5.0 (4.7-5.6) |
| Library grid: frames p50, ms | 8.6 (8.2-9.1) | 8.6 (8.4-9.0) |
| Library grid: frames p95, ms | 25.0 (16.9-34.4) | 25.2 (20.6-28.0) |
| Library grid: frames over 16.7 ms, % | 11.1 (5.8-12.8) | 15.0 (10.7-18.7) |
| Library grid: frames over 33.3 ms, % | 3.4 (2.6-5.3) | 3.1 (2.6-4.7) |
| Cold start `TotalTime`, ms | 417 (408-425) | 454 (443-487) |
| PSS on Home, MB | 177 (174-184) | 171 (159-176) |
| PSS after the grid, MB | 384 (359-395) | 378 (375-391) |

"Sideloaded" is emulated here with `-m verify`, because the app was not reinstalled. Key to ring
is not known for this app: it has no probe.

## Method

- **The screen.** A rail with 7 labels, a title and a backdrop that follow focus, and 12 rows of
  30 posters. A focused card gets a 3 dp ring and grows to 1.06 in 150 ms, and the row scrolls to
  keep it in place. All three apps read the same invented titles, 60 posters (300 x 450), and 20
  backdrops (1280 x 720) from the APK, decode them off the main thread, and use a 32 MB picture
  cache.

![The three bench apps](evidence/home-ui-frameworks-2026-12.jpg)

- **The apps.** All are release builds: minified, arm64 only, and not debuggable. Sources and the
  steps to repeat this are in [`benchmarks/home-ui`](../benchmarks/home-ui/README.md).

| | Views | Compose | React Native |
| --- | --- | --- | --- |
| Stands for | The app's Java screens | The app's Compose screens | A rewrite |
| Versions | Android framework | Compose BOM 2026.06.01, TV Material 1.1.0, Kotlin 2.4.10 | `react-native-tvos` 0.89.0-0, React 19.3.0, New Architecture, Hermes bytecode |
| Rows | Every card exists at once | `LazyColumn` and `LazyRow` with stable keys and nested prefetch | Nested `FlatList` with native snap scrolling |
| Ring | A new background for each focus | Drawn from focus state | Set from JavaScript in `onFocus`, on the native driver |
| Tuned with | Nothing: it copies today's pattern | A baseline profile; one other way to prepare rows ahead was tried and dropped | Four other list setups, below |

- **Device.** Android 11, a 1920 x 1080 display override at density 320, 59.94 Hz, 3 GB of memory.
- **Keys.** Android's `hid` command makes a virtual USB keyboard, so the system's own input
  dispatcher makes the repeats of a held key. Four scenes: 24 single presses Right, 250 ms apart;
  Right held across a row; Down held through all rows, then Up; and a mix.
- **Frames.** `FrameMetrics`, from the refresh a frame was meant for to its end. The installed
  app's come from `gfxinfo framestats`, which holds the same values.
- **Key to ring.** From the key's event time to the moment that SurfaceFlinger showed the first
  frame with the new ring. React Native is timed to the ring that its JavaScript draws, not to the
  native focus change.
- **First posters.** From the launch command to the first window copy, taken about every 30 ms,
  that shows all visible posters.
- **Order.** Five rounds. Each round measured every app in both states, and the order of the apps
  and of the states changed between rounds.

### React Native setups that were tried first

One compiled run each, before the five rounds. The setup with the best worst case was kept.

| Setup | p95 frame ms | Over 16.7 ms | Key to ring p95 ms | Note |
| --- | --- | --- | --- | --- |
| Narrow window (7), ring on the native driver | 21.8 | 8.7 | 127 | Held keys skip rows |
| **Wide window (25), ring on the native driver** | 16.6 | 4.8 | 87.2 | Kept |
| Narrow window, ring from React state | 23.3 | 10.3 | 392 | Held keys skip rows |
| Wide window, ring from React state | 17.0 | 5.6 | 101 |  |

A narrower window shows the ring sooner while nobody scrolls between rows (about 65 ms p95 for
single presses, against 84 ms with the wide window) and later while someone does. So the key-to-ring
line of the rule depends on this choice. The kept window is larger than the whole screen of 12 rows. React Native
therefore builds every row in the pause after the start, before the memory on open is read and
before Down is held. Compose builds a row when it comes near. This explains why React Native is
better in "down and up": with the narrow window its p95 frame time there was 37.2 ms, worse than
Compose's 26.5 ms. It explains only a part of the memory: the two narrow setups opened at 215 and
162 MB, still over the limit of 136 MB. FlashList 2 was also tried (p95 frame 16.5 ms, key to ring
165 ms). It moved focus to the wrong columns, so it was dropped, and its raw file was not kept.

## Limits

- **One Shield, one screen.** Other TVs, a larger screen, and real navigation between screens were
  not measured.
- **No network and no real data.** All pictures were local. A real app also spends time on both.
- **Memory after scrolling depends on when pictures are freed.** Views and Compose release bitmaps
  only when the garbage collector runs; React Native's picture library manages its own. The
  number after scrolling probably shows that timing as much as it shows need.
- **The scroll animation is not the same.** Views and React Native scroll a row in 250 ms with an
  ease-out; Compose uses its own spring, which ends a little sooner. So Compose drew slightly fewer
  frames (968 against 1,005 in a run).
- **Each app has one author.** The Compose app and the React Native app could both be
  tuned further, and the rule compares fully compiled code. Against Compose with only its profile,
  the key-to-ring difference is 12.5 ms. The Views app copies a pattern that is known to hold every card.
- **Six rounds were planned.** The container that holds the `adb` connection was recreated by
  another task during the sixth. That round was dropped whole; the five complete rounds are above.
- **The React Native APK that was measured was built with React Native's community command-line
  package.** The delivered source builds without it, because it brought in packages of Chinese
  origin. The JavaScript bundle and every native library are byte-identical in both APKs; only
  `classes.dex` (36 bytes smaller) and the generated baseline profile differ.
- **Recordings and thread logging were separate runs.** Both cost time, so their frame times are
  not used.

All runs are in [the raw results](evidence/home-ui-frameworks-2026-12.json).

# Home screen benchmark: Views, Compose for TV, and React Native for TV

Three release apps draw the same TV Home screen from the same invented titles and pictures. The
results and the method are in
[the December 2026 report](../../docs/performance-2026-12-home-ui-frameworks.md). Nothing here is
part of the QueuePilot app, and CI does not build it.

| Folder | What it is |
| --- | --- |
| `shared/` | The titles, the artwork generator, the screen's measurements (`Look.java`), the app's artwork loader without its network part, and the probe that records keys, focus, rings, and frames |
| `views/` | The pattern of the app's Java screens: every card exists at once, and focus builds a new background |
| `compose/` | Kotlin and Compose for TV at the app's versions, with a baseline profile |
| `rn/` | `react-native-tvos` with the New Architecture and Hermes. `rn/android` holds only the files that the template cannot make |
| `device/` | The scripts that run on the TV, and the analysis |

## Build

`build.sh <checkout> [native|rn|all]` runs inside the `queuepilot-player-build` image
(`tools/Dockerfile`) and writes `build/apk/{views,compose,rn}.apk`. Set `ANDROID_HOME` to a
writable SDK. React Native also needs:

- Node.js 24 and Gradle 9.4.1 (name it in `GRADLE_RN`)
- `platforms;android-37.0`, `build-tools;37.0.0`, and `ndk;28.2.13676358`; the build installs
  its own CMake

`package.json` overrides one peer dependency. Without the override, npm installs a second copy of
React Native inside the first, and the app stops at its first picture. `bundle.js` makes the
JavaScript bundle without React Native's community command-line package, which brings in packages
of Chinese origin. After a change in `node_modules` alone, pass `--rerun` to
`createBundleReleaseJsAndAssets`; Gradle does not track that folder.

## Measure

Use a TV that nobody is watching. The apps are named `dev.queuepilot.bench.{views,compose,rn}`.

One round for one state. `out` is emptied first, because `summarize.py` takes the state from the
folder name alone.

```sh
python3 device/keys.py keys
mkdir -p raw/comp raw/side
adb shell 'cd /data/local/tmp; if [ -d bench/out ]; then rm -r -- bench/out; fi; mkdir -p bench/out'
adb push keys device/run.sh device/app.sh device/record.sh /data/local/tmp/bench/
adb install build/apk/views.apk                        # the same for compose and rn
adb shell cmd package compile -m speed -f dev.queuepilot.bench.views   # only for "compiled"
adb shell 'cd /data/local/tmp/bench; sh run.sh r1-comp false views | hid -'
adb shell 'cd /data/local/tmp/bench; sh app.sh r1-comp | hid -'        # the installed app
adb pull /data/local/tmp/bench/out/. raw/comp/        # raw/side/ for the sideloaded state
python3 device/summarize.py raw evidence.json
```

`summarize.py` needs `raw/side` and `raw/comp`, and also reads these folders when they exist:

| Folder | Made with |
| --- | --- |
| `raw/stalls` | `run.sh <tag> true <app>` |
| `raw/video` | `record.sh <tag> <app>`, for `blanks.py` |
| `raw/profile` | `run.sh` after `cmd package compile -m speed-profile -f` on the Compose app |
| `raw/pilot` | `run.sh` with other React Native list setups |

- **Sideloaded** means uninstalled and installed again before the round. The shell may not clear
  an app's profile, so a second run after an install would already benefit from the first.
- The installed app is not reinstalled. `cmd package compile -m speed -f <package>` puts it in the
  compiled state, and `-m verify -f` stands in for sideloaded. Put back the state you found.
- `hid` makes a virtual USB keyboard, so Android's input dispatcher makes the key repeats. On
  Android 11, its registration needs the `bus` field.
- The second argument of `run.sh` is `true` for the runs that measure how long the main and
  JavaScript threads are blocked. Those runs log every message, so their frame times do not count.
- `record.sh` and `blanks.py` look for missing cards in a recording of held scrolling. The
  recorded scene stops before the end of a row, where the empty space looks like a missing card.
  Look at one recording of each app too: a scene that ends in the wrong place shows no cards moving.
- `adb` must stay connected for a whole round. Drop a round that was interrupted.

Afterward, uninstall the three apps, remove `/data/local/tmp/bench`, and put the TV to sleep.

# The TV screens stay in Compose after a benchmark, and every install compiles the app

**Status:** Accepted

**Date:** 2026-12-22

**Type:** Code structure and toolchain

**Supersedes:** None. It confirms point 3 of [the Compose for TV decision](2026-11-17-the-tv-app-moves-to-kotlin-and-compose-for-tv-screen-by-screen-and-no-source-file-grows-past-a-size-limit.md), now with measurements.

**Superseded by:** None

## Decision

1. **New and redesigned screens stay in Kotlin with Compose for TV.** The app does not move its
   browsing screens to React Native. The player is native in every case.
2. **Every install or update of the app on a TV is followed by a full compile:**
   `cmd package compile -m speed -f <package>`. An install is not finished before that. An
   update resets the compiled code, so the step belongs to each one.
3. **"React Native is too slow" is not a reason to give any more.** It is not what the benchmark
   shows. A new look at React Native needs a reason other than speed, such as screens that are
   shared with the web app.

## Context

The owner asked whether Android-native is really better than React Native for the browsing
screens, and asked for speed benchmarks, because the app still felt rough. Until then, nobody had
measured it.

The same Home screen was built three times and measured on one Shield: Java Views, Compose for TV,
and React Native for TV with the New Architecture. The rule for "React Native keeps up" was fixed
before the first run. The report is
[Home screen benchmark, December 2026](../performance-2026-12-home-ui-frameworks.md).

## Why

- **React Native missed two of the seven lines.** On opening, it used 230 MB of memory against
  76 MB for Compose, with a limit of 60 MB more. Its focus ring came 18.6 ms later at the 95th
  percentile, with a limit of 17 ms. The second miss is smaller than the difference between two
  runs, so it is weak evidence by itself. The first is not: the React Native app built all of its
  rows right after the start, but the setups that built fewer still opened at 162 and 215 MB, and
  their focus ring was much slower.
- **It gave no gain that would pay for a rewrite.** In most scenes, its frames took longer than
  Compose's. It was better in one scene, holding Down through the rows, because its rows were
  already built. It used less memory after a long scroll. Its APK is 21.9 MB against 7.6 MB. The app would also have two user
  interface systems for as long as the move takes.
- **The roughness has another cause.** After a plain `adb install`, Android has compiled none of
  the app. In that state the ring in Compose came 311 ms after the key at the 95th percentile,
  against 68 ms when compiled, and focus jumped back while Down was held. The installed app's
  Home had 11.2% slow frames before the compile and 4.0% after it.

## Evidence

- [The report](../performance-2026-12-home-ui-frameworks.md) has the numbers, the rule that was
  fixed before the first run, and the steps to measure again. The three test apps are in
  `benchmarks/home-ui/`.
- [The raw results](../evidence/home-ui-frameworks-2026-12.json) hold every run that was kept.

## What stays open

- The library grid of the installed app is rough even when it is compiled: 11.1% of its frames
  took longer than 16.7 ms. It is a View screen that loads titles in pages, adds each whole page
  at once, and keeps every card it has loaded. The next step for it is a list that makes only the
  cards near the screen.
- The benchmark covers one Shield and one screen, with invented data and no network.

# Plex-style player controls, darker TV surfaces, and space-filling Who's watching

**Status:** Accepted

**Date:** 2026-12-14

**Type:** Player UX and TV design system

**Supersedes:** None in this repository (replaces Media3's stock `PlayerView` controller with Compose for TV controls and refines the TV Guide and Who's watching surfaces introduced in `0.6.11`–`0.6.13`).

**Superseded by:** None

## Decision

1. **Replace Media3's stock controller with Compose for TV controls (`PlayerOsd`).**
   `PlayerView.setUseController(false)` turns off the stock controller, and `MainActivity.dispatchKeyEvent` routes remote keys through a pure state machine (`PlayerKeys`) and scrub controller (`ScrubController`).
   - While controls are hidden, **D-pad Left/Right** immediately skips back/forward by the configured `SkipIntervals` (coalescing taps within 800 ms) and shows a minimal seek HUD with a BIF preview thumbnail on both taps and holds.
   - **Holding Left/Right** accelerates through five scrub speed tiers (`20 s/s`, `40 s/s`, `80 s/s`, `160 s/s`, and `max(320, durationSec / 20) s/s`, labeled `2×`–`32×` in the HUD like Plex) without issuing intermediate seeks, committing a single `seekTo` on release.
   - **D-pad Up** focuses the timeline; **Center/OK** triggers an active Skip Intro / Skip Credits button or opens the bottom controls on Play/Pause without toggling playback; **D-pad Down** reveals stacked **Chapters**, **Up next** (with projected start times), and **Cast & X-Ray** rows below the timeline; **Back** dismisses an active skip prompt, closes open popovers or rows, hides controls, or exits playback.
   - **Format chips and live bitrates** sit on the right of the bottom transport bar (`Video`, `Audio`, `Subtitles`, `Speed`, and `Info` with total stream rate). Track pickers (`PlayerPopover`) anchor bottom-right in the right third of the screen so they never obscure or dim the center of the picture. Format chips describe source streams only and never claim passthrough.
   - **`PlaybackStats` runs in every build** (attaching ~150 KB of lightweight per-sample counters), sampling at 1 Hz only while the controls or the top-right Info panel (which supports per-profile pinning and 60 s sparklines) are visible and the activity is in the foreground. The plain debug readout remains debug-only.
   - **BIF thumbnail indexes** are fetched at player start and decoded off the main thread into a 12-frame LRU with ±2 frame prefetch (`BifFrames`).
2. **Shift TV pages one Charcuterie surface step darker and add Outfit SemiBold/Bold hierarchy.**
   TV pages sit on `SURFACE_SUNKEN` (`#0B0F16`), cards and guide blocks on `SURFACE_BASE`, and focused cards on `SURFACE_RAISED`, with `SURFACE_INVERSE` white focus pills and `CONTENT_MUTED` aligned to Charcuterie 1.11.0 (`#99A1B0`). Guide blocks use full-bleed artwork behind a left-to-right scrim with a 1.04× focus lift and `ACCENT_CONTENT` progress bars and Now line.
3. **Who's watching uses a dynamic space-filling card grid.**
   Because Who's watching occupies its own full screen before loading the queues, `WhoIsWatchingScreen` dynamically lays out `Everyone` and each person into 1, 2, or 3 balanced rows of large cards sized to fill the available screen area cleanly at every Display size (including 320 dpi / 125%).

## Context

The stock Media3 `PlayerView` controller forced viewers to open the UI and navigate to seek buttons instead of pressing Left/Right directly on the remote, offered no accelerated hold-scrubbing for movies, opened modal dialogs that blocked the center of the picture for tracks and chapters, and hid bitrate statistics behind a debug-only build flag. On the TV Guide and Who's watching screens, using only Outfit weights 400/500, partial block art, and a small horizontal row of person avatars left large dark gaps on 1080p TV canvases.

## Why

- **Muscle memory from TV players:** Direct Left/Right instant skip with preview thumbnails, hold acceleration for long movies, non-center-blocking track pickers, and stacked Chapters + Up next + Cast rows below the timeline keep the center of the video clear while making every playback control reachable in 1–2 remote presses.
- **Pure, unit-tested player logic:** Keeping `ScrubController`, `PlayerKeys`, and `StreamFacts` free of Android dependencies allows deterministic JVM unit tests for every key transition, hold tier, section clamp, and bitrate precedence rule.
- **Dedicated screen utilization:** Scaling Who's watching cards to the available screen makes picking people effortless from across the room while preserving automatic compactness on constrained Display sizes.

## Evidence

- Pure JVM unit tests (`ScrubControllerTest`, `PlayerKeysTest`, `StreamFactsTest`) alongside existing unit tests via `tools/build.sh` (`testDebugUnitTest`, `lintDebug`, `ktlintCheck`, `assembleDebug`, `assembleRelease`).
- Static repository gates (`tools/size_check.py`, `tools/theme_check.py`, `docsLint.js`, personal-detail check).
- Full Android TV emulator suite (`tools/tv-checks.sh`) and in-place upgrade verification (`tools/upgrade_smoke.py`) recorded on the release PR.

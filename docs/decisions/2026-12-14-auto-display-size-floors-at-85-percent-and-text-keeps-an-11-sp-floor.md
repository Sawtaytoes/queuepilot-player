# Auto Display size floors at 85%, and text keeps an 11 sp floor without double shrinking

**Status:** Accepted

**Date:** 2026-12-14

**Type:** UI scaling and typography

**Supersedes:** None in this repository (revises the Auto Display size formula and Compose/View text ramp introduced in `0.5.7`).

**Superseded by:** In part, for the skip-button numeral only, by [Up from the player timeline hides the controls, and a skip numeral is part of its icon](2026-12-21-up-from-the-player-timeline-hides-the-controls-and-a-skip-numeral-is-part-of-its-icon.md)

## Decision

1. **Auto Display size uses a fourth-root viewing-angle curve with an 85% floor.**
   `DisplaySize.autoPercent(diagonal, feet)` computes `(angle(55, 10) / angle(diagonal, feet))^0.25`,
   rounded to 5% and clamped to **85% to 125%**. The default 55 in screen at 9 ft stays **Auto · 95%**,
   and a 97 in screen at 6.5 ft becomes **Auto · 85%** instead of 65%. Manual choices stay **50% to 125%**
   in 5% steps.
2. **Text never double-shrinks or drops below 11 sp.**
   `DisplaySize.textScale(scale)` floors text scaling at **80%** (`0.8f`), and both View screens
   (`TvUi.textSize`) and Compose screens (`QueuePilotTvTheme`) enforce a **11 sp** minimum in unscaled
   device sp (22 px on a 1080p / 320 dpi canvas).
3. **Compose screens use a direct TV type ramp instead of `TvUi.typeSize()`.**
   `QueuePilotTvTheme` sets `LocalDensity` to `Density(density * scale, fontScale * (textScale(scale) / scale))`
   and defines Outfit roles directly (`displayMedium` 42 sp, `displaySmall` 34 sp, `headlineSmall` 23 sp,
   `titleLarge` 17 sp, `titleMedium` / `labelLarge` 15.5 sp, `bodyLarge` 15 sp, `bodyMedium` 13.8 sp),
   with `GuideSize.Row` at 72 dp, `GuideSize.Hero` at 172 dp, `GuideSize.FlagLane` at 30 dp,
   `GuideLayout.MIN_BLOCK` at 128 dp (`TEXT_PAD` 14 dp), and `GuideLayout.STOP_WIDTH` at 240 dp so
   labels and stop markers fit whole at normal and 1.3x system font sizes.

## Context

`0.5.7` introduced `TvUi.typeSize()` (shrinking body sizes by 20% and larger headings by 45%) alongside
an Auto Display size curve using `sqrt(angle_ref / angle)` clamped to 50%–125%. On a 1920 × 1080 / 320 dpi
Android TV canvas (`density = 2.0`), Auto 65% reduced effective density to `1.3 px/dp` and combined with
`TvUi.typeSize()` to draw body and guide detail text at 16.6 px (8.3 sp equivalent), clock text at 23.8 px,
and the collapsed rail at 99 px with 29 px icons. On a 4K-upscaled TV, the entire TV Guide appeared
severely undersized and low resolution.

## Why

- **Single scale pass for Compose:** Keeping `TvUi.typeSize()` inside `QueuePilotTvTheme` shrunk already-compact
  TV Guide text a second time. Direct sp roles scaled by `DisplaySize.textScale()` with an 11 sp floor keep
  every label legible at 1080p even when a viewer picks a small manual Display size.
- **Gentler Auto scaling:** The TV Guide and Compose screens are already laid out for TV density; fourth-root
  scaling with an 85% floor still fits extra columns in library grids on very large screens (6 columns vs 5 at
  100%) without shrinking the rail, icons, and rows below TV scale.
- **`LocalDensity.fontScale` carries the text-floor ratio:** Passing `density.fontScale * (textScale / scale)`
  into Compose's `LocalDensity` automatically widens `GuideLayout.stopWidth` and triggers existing large-font
  safeguards (`GuideLabeler.titleLines`, `WatchingControl` caption hiding) when a viewer picks 50%–75% manually.

## Evidence

- JVM unit tests (`DisplaySizeTest`, `GuideLayoutTest`, `GuideMarkerTest`, and the full `testDebugUnitTest` suite), `lintDebug`, `ktlintCheck`, `tools/theme_check.py`, `tools/size_check.py`, and personal-detail checks pass on this branch.
- Full Android TV emulator suite (`tools/tv-checks.sh`, including `display_smoke.py` at 240/320 dpi, `who_watching_smoke.py`, `guide_home_smoke.py` at 1.0x and 1.3x system font scale, and `restyle_smoke.py` at Auto 85% and 100%) and in-place upgrade verification (`tools/upgrade_smoke.py` from `0.6.11` to `0.6.13`) pass against the signed release APK.

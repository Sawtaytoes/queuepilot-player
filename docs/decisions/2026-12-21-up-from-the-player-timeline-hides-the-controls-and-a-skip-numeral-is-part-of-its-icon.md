# Up from the player timeline hides the controls, and a skip numeral is part of its icon

**Status:** Accepted

**Date:** 2026-12-21

**Type:** Player UX

**Supersedes:** In part, decision 2 of [Auto Display size floors at 85%, and text keeps an 11 sp floor](2026-12-14-auto-display-size-floors-at-85-percent-and-text-keeps-an-11-sp-floor.md), for the skip-button numeral only. This record also adds to [Plex-style player controls](2026-12-14-plex-style-player-controls-and-tv-ui-polish.md), which did not say what Up does on the timeline.

**Superseded by:** None

## Decision

1. **Up on the focused timeline hides the player controls, as in Plex.** `PlayerKeys` answers
   `HideControls`, with two exceptions. When timeline taps are still waiting for their 800 ms burst
   to end, Up answers `CommitTimelineScrubAndHide`: the seek happens, then the controls hide, so a
   quick Right, Right, Up keeps the skip. When a Skip Intro or Skip Credits button is on screen, Up
   passes through, so focus moves up to that button as before.
2. **The Info panel's Pin button is reached from the `Info` chip.** Before this change, the only way
   to reach Pin was Up from the timeline. While the panel is open in Controls mode, the chip's Up
   target is Pin, and Pin's Down target is the chip. Pin has its own focus zone,
   `FocusZone.InfoPanel`, so Down from Pin returns to the chip instead of opening the rows.
3. **The skip seconds are drawn as part of the icon, not as label text.** On the skip-back and
   skip-forward buttons, the rotate icon fills 80% of the button. The numeral is 38% of the icon
   and sits 5% of the icon below the ring's center, away from the arrowhead, which reaches into the
   ring's upper corner. All three are in dp, so the numeral keeps its place in the ring at every
   system font size and Display size.
4. **The 11 sp floor does not apply to that numeral.** At 1080p (2 px per dp), the numeral is
   13.4 dp: 22.7 px at Auto 85%, 25.4 px at Auto 95%, 26.8 px at 100%, and 33.4 px at 125%. So it
   meets the floor's 22 px across the whole Auto range. A manual Display size below 85% shrinks it
   with the icon, down to 13.4 px at 50%. A numeral held at the floor would cross the arrow there.
5. **A skip button's tap burst ends after its 800 ms window.** With the controls open, the
   skip-back and skip-forward buttons seek at once. Their burst only joins quick presses and shows
   the preview, so `PlayerOsdMedia` resets it when the window ends. Before this, nothing ended it,
   so auto-hide never ran, and the controls stayed up until Back. Up on the timeline seeks only
   for timeline taps still waiting to commit, so it never seeks back to a skip button's target.
   Within that window, Center and Back on the timeline also treat the burst as no scrub: Center
   toggles play, and Back hides. A skip button pressed while timeline taps wait cancels their
   pending seek, because the press seeks at once.

## Context

On a Shield, the 10 and 30 badges spilled past the rotate arrow. The icon was 20 dp, so the ring's
inner circle was about 13 dp across. The badge was `labelSmall` text, which grows with the system
font size and with the 11 sp floor at small Display sizes. Pressing Up on the timeline did nothing
visible, while Plex hides the controls on that press.

## Why

- **The numeral must fit at every Display size and font size.** A numeral sized in sp can outgrow
  an icon sized in dp. Sizing both in dp keeps their ratio fixed.
- **Measured, not estimated.** Outfit SemiBold's glyph outlines, placed as Compose centers the line,
  were compared with Lucide's `rotate-ccw` and `rotate-cw` strokes. Every skip choice (5, 10, 15,
  20, 30, 45, and 60) clears the ring and the arrowhead by at least 1.47 dp on both icons. A first
  version without the drop measured 0 dp, touching the arrowhead.
- **Up from the top control is the Plex gesture for "put it away".** No other control is above the
  timeline, except a skip button, which still receives focus.

## Evidence

- `PlayerKeysTest.controlsTimelineUpHidesLikePlexAndPinDownReturnsToTheInfoChip` covers each key
  outcome.
- `tools/details_smoke.py` checks on the emulator that Up from the timeline hides the controls,
  that Up and Down move between the Info chip and Pin, and that after the Rewind button the
  controls auto-hide and Up, Up hides them without a seek, both after the burst and inside it, and
  that Right, Up on the timeline does seek. `tools/markers_smoke.py` still checks that Up
  from the timeline reaches Skip Intro.
- `tools/build.sh`, the emulator checks, and a screenshot of the buttons are recorded on the pull
  request.

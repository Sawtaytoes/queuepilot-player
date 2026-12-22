# A poster card's text sits inside its focus ring

**Status:** Accepted

**Date:** 2026-12-21

**Type:** TV UI

**Supersedes:** None. This record adds to [Plex-style player controls, darker TV surfaces, and space-filling Who's watching](2026-12-14-plex-style-player-controls-and-tv-ui-polish.md), which did not set the inner spacing of a poster card.

**Superseded by:** None

## Decision

1. **The words under a poster card's art are inset 11 dp from the card's edge.** The card pads
   its left, top, and right sides by 3 dp, the width of the square focus ring, so its art meets
   the ring (`TvUi.padCard()`). The title, the detail line, and any badge or chip sit in a
   column, `TvUi.cardText()`, that pads a further 8 dp on the left and right. So the ring never
   touches the text.
2. **Every poster card uses that column:** the full queue's grid tiles, library posters, the
   Recently Added row, a title's extras row, and the signed-out demo posters. The inset is one
   theme value, `TvTheme.CARD_TEXT_INSET`, so the cards stay alike.
3. **The art keeps its 3 dp inset.** Square art meeting a square ring reads as one framed
   picture, and a wider gap would shrink every poster in a row.
4. **A state badge that is wider than its tile takes a second line.** The inset leaves a queue
   tile 126 dp for its badge at 100% on a 1080p, 320 dpi TV, and "Next · 1 h 10 min left" needs
   more. A wrapped badge keeps every word. A list row has the room, so its badge stays on one
   line.

## Context

On a 1080p Shield, a focused poster in a queue's Up next grid showed its title, its length, and
its "Not watched" badge touching the left side of the lime focus ring. The card's only padding
was the ring's own 3 dp, so the text started exactly where the ring did.

## Why

Text needs clear space inside a frame to be read at a distance. Art does not: a poster that
meets its frame is the usual TV look. One shared column keeps the five card types from drifting
apart again.

## Evidence

The owner's report and photo, recorded in the private project notes. Emulator screenshots of
the Up next grid at 320 dpi are attached to the pull request.
`tools/queue_history_extra.py` checks the badge at 320 dpi, at 100% and 125%.

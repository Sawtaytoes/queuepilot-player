# A poster card's text sits inside its focus ring

**Status:** Accepted

**Date:** 2026-12-21

**Type:** TV UI

**Supersedes:** None. This record adds to [Plex-style player controls, darker TV surfaces, and space-filling Who's watching](2026-12-14-plex-style-player-controls-and-tv-ui-polish.md), which did not set the inner spacing of a poster card.

**Superseded by:** None

## Decision

1. **The words under a poster card's art are inset 11 dp from the card's edge.** The card pads
   3 dp on every side, the width of the square focus ring, so its art fills the card up to the
   ring. The title, the detail line, and any badge or chip sit in a column, `TvUi.cardText()`,
   that pads a further 8 dp on the left and right. So the ring never draws over the text.
2. **Every poster card uses that column:** the full queue's grid tiles, library posters, the
   Recently Added row, a title's extras row, and the signed-out demo posters. The inset is one
   theme value, `TvTheme.CARD_TEXT_INSET`, so the cards stay alike.
3. **The art keeps its 3 dp inset.** Square art meeting a square ring reads as one framed
   picture, and a wider gap would shrink every poster in a row.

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
the Up next grid and library posters before and after the change are attached to the pull
request.

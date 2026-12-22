# The TV app wears the QueuePilot mark, and every queue keeps one color

**Status:** Accepted

**Date:** 2026-12-22

**Type:** TV design system

**Supersedes:** None. It refines the surfaces in [Plex-style player controls, darker TV surfaces, and space-filling Who's watching](2026-12-14-plex-style-player-controls-and-tv-ui-polish.md).

**Superseded by:** None

## Decision

1. **One mark everywhere.** The launch screen, the launcher banner and icon, sign-in, Who's
   watching, and the rail all draw the QueuePilot web app's mark: the amber tile with a play
   triangle and three queue lines. `tools/brand-art.mjs` writes every copy from one set of shapes.
   The amber is for the logo only. Buttons, text, and focus keep the lime accent.
2. **A queue has one color.** The color comes from the queue's place in the server's full list
   (`TvTheme.QUEUE_COLORS`), so a choice of people does not change it. Home draws it as a bar beside
   the queue's name and in the line above the focused title. Watching draws it on the queue's card.
   Lime is not one of the colors, because lime means focus and Now.
3. **A backdrop never sits behind a row or a time.** Home's picture ends above the first row and
   fades into the page. The next picture fades in over the last one. The title page has the same
   backdrop, and it scrolls away with the page.
4. **Names are short on the screen and full when spoken.** The left column shows first names when no
   two people share one. The spoken text keeps the full names.
5. **Headings are bold, and they do not repeat the app's name.** The rail's logo names the app, so
   small lines such as "QUEUEPILOT" and "YOUR LIBRARY" are gone. A card's second line is the year,
   not the word "movie".
6. **Continue watching starts at the left edge of the page** under a full-size heading, with the
   media server's name beside it.

## Context

The owner used the app for a day, called it usable, and asked for better sizes and colors, a real
logo, and screens that feel like home. The app read as unfinished. It had a text symbol in place
of a logo, a black launch, a picture that ran behind the first rows, long names cut short, and
headings in a light weight.

## Why

The web app already solves these with a logo tile, bold headings, and one color per item, so the
TV app now follows it.

## Evidence

- `tools/look.py` photographs every screen on the emulator with fixture data, at the density that the
  TVs use.
- A recorded cold start shows the logo from the first frame of the launch until Who's watching
  fades in.
- `tools/theme_check.py` keeps every color in `TvTheme.java`, including the new image files.

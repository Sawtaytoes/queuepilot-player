# A page of many cards draws only the cards near the screen, and moves focus by row and column

**Status:** Accepted

**Date:** 2026-12-22

**Type:** Code structure and performance

**Supersedes:** None. It is the next step that [the Compose benchmark decision](2026-12-22-the-tv-screens-stay-in-compose-after-a-benchmark-and-every-install-compiles-the-app.md) left open for the library grid.

**Superseded by:** None

## Decision

1. **The library grid and the queue page are lazy lists in Compose for TV** (`LazyPage`). Only the
   cards near the screen exist. The page does not use RecyclerView.
2. **The page moves the focus itself.** Inside the cards, a move is counted in rows and columns
   (`PageNav.move`). A search among the drawn cards is used only between the cards and the views
   around them, with the rules of Android's own focus search.
   From the rail or the letter bar, a key goes only to something on the screen: the header is
   still there far above it. While a card is on its way to being drawn, the next key counts from
   that card (`CardFocus`).
3. **The top of the page stays a View.** The heading, tools, notes, and Recently Added row scroll
   with the list, but the screens that own them keep writing to them as before.
4. **The cards keep their look.** `ViewLook.kt` draws text, shapes, and the focus ring as the View
   cards do. A redesign is a separate decision.

## Context

Both screens kept a View for every card they had loaded. A 1,200-title library held 7,656 views
after 200 presses of Down in ten seconds, and a 400-item queue held more than 5,000 from the
start. On a TV, "Input dispatching timed out" stopped the app twice while Android drew a large
View page.

## Why

- **A held key must never change the column.** A lazy list has no card yet where the focus goes
  next. Android and Compose both search among the cards that exist, so they can choose a card in
  a wrong column, or leave the list. Counting cannot.
- **A View at the top keeps the change small.** The screens fill the top of the page at several
  moments: the count, the tools, the Recently Added row, and the notes of a queue. None of that
  has many views.
- **The focus and the ring do not compose anything.** The ring is read while a card is drawn, so
  a move draws two cards again.

## Evidence

One emulator, API 30, 1080p, with invented titles and the same script for both builds: 200 presses
of Down in about ten seconds, then `dumpsys gfxinfo` and `dumpsys meminfo`. The emulator renders in
software, so its frame times are not a TV's. The memory and the number of cards are the result.

| Page | Views in the app | Cards that exist | Memory after the scroll (PSS) | Median frame |
| --- | --- | --- | --- | --- |
| Library, 1,200 titles, before | 7,656 | about 1,000 loaded | 186 MB | 39.7 ms |
| Library, 1,200 titles, after | 260 | 16 on the screen | 98 MB | 34.5 ms |
| Queue grid, 400 items, before | 5,065 | 400 | 153 MB | 42.8 ms |
| Queue grid, 400 items, after | 94 | 6 on the screen | 86 MB | 39.1 ms |
| Queue list, 400 items, before | 5,688 | 397 | 147 MB | 39.3 ms |
| Queue list, 400 items, after | 95 | 5 on the screen | 84 MB | 21.4 ms |

The list also keeps a row or two ready past the screen, which this count leaves out.

## What changes for a viewer

- Down on the last row keeps the focus. Before, it could jump to the navigation rail.
- Right on the last card of a short row goes to the letter bar, or stays. Before, it could jump to
  a card in the row above.
- Up on the first loaded row, after a letter jump, waits for the titles above it.

## What stays open

- No TV has been measured with this build yet.

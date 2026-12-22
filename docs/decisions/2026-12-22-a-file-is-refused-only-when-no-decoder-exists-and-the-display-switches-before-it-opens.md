# A file is refused only when no decoder exists, and the display switches before it opens

**Status:** Accepted

**Date:** 2026-12-22

**Type:** Playback

**Supersedes:** None. Asking before a conversion stays as it is: Settings → Playback → When a file
can't play directly decides.

**Superseded by:** None

## Decision

1. **The app never refuses a file because of what a decoder lists.** Before it plays a file, it
   refuses only one that has no decoder at all. A file that asks for more than a decoder lists is
   played. If the decoder then fails, its error is the reason that the viewer reads.
2. **Dolby Vision profile 7 plays as the HEVC inside where the TV has no Dolby Vision**, whether
   the decoder or the display lacks it.
3. **The display switches to the film's frame rate before the file opens.** The file opens once the
   display shows the mode, and the mode and the HDMI audio have stood still for a second. A TV
   that ignores the request costs two seconds, and no wait is longer than eight. Leaving the app
   stops the wait, and coming back starts it over, so nothing opens behind another app.
4. **Audio that opens and never moves counts as a failure of the sound output**, like audio that
   the output refuses. The app opens the file once more by itself. A second failure within a
   minute is reported as the sound output's, never as the file's or the server's.
5. **When only the audio stands in the way, the server converts only the audio.** The video is
   copied, so a 4K HDR picture keeps its quality. A subtitle that is burned in still converts it.

## Context

A 4K film with Dolby Vision profile 7 and DTS-HD audio was refused with "The video is HEVC, which
this TV can't decode." The same TV plays that video. An earlier fix had covered audio that
goes away at a frame-rate switch. It did not touch this check, so the message could still appear.

## Why

- **A decoder's list is not what it can do.** The TV's Dolby Vision decoder lists profiles 4, 5, 8,
  and 9. It plays profile 7 all the same. Media3 keeps the two apart: "exceeds capabilities" means
  that a decoder for this kind of video exists, and "unsupported" means that none does.
  The app asked `isTypeSupported(type)`, which takes both as a no.
- **Media3 has no other way for profile 7.** For profiles 8 and 9 it uses the HEVC or AV1
  decoder by itself when Dolby Vision is missing. For 7 it does not, because the format doesn't
  promise a compatible base picture. On Ultra HD discs, where profile 7 is used, that picture is
  HDR10.
- **A switch under an open file takes its sound away.** HDMI connects again, and for a moment
  the receiver offers no audio formats. The app opened the file first and switched after.
- **The audio is the player's clock.** When the sound output takes audio and never plays it, the
  position stands still and no audio error comes. Media3 reports a stuck player after ten seconds.
  The app read that as "The file couldn't be read from the server."
- **The old conversion turned 4K HEVC into H.264**, also when only the audio was at fault.

## Evidence

- `ServerConversionTest`, `DolbyVisionBaseTest`, `OpenWhenSettledTest`, and `AudioRetryTest`.
- `conversion_smoke.py` plays a file marked as Dolby Vision profile 7 on the emulator, which has no
  Dolby Vision decoder. The app before this change refuses the same file there.
- The server answered a request for audio alone with "copy" for a 4K HEVC video, and with AAC in 2
  and 6 channels for the DTS audio.

## What stays open

The emulator has one display mode and no HDMI, so the wait for a switch and the second try for
stuck audio are covered by unit tests only. A TV with a receiver has to show them.

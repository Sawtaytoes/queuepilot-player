package dev.queuepilot.player;

import java.util.UUID;

/**
 * Conversion on the server: when a file cannot play directly, asking with its reason,
 * converting from the resume point, and ending the conversion on leaving.
 */
@androidx.media3.common.util.UnstableApi
final class ConversionPlayback {
  private final MainActivity host;

  ConversionPlayback(MainActivity host) {
    this.host = host;
  }

  /** The server conversion the player is streaming, or null when it plays the file directly. */
  ConversionSession conversion;

  /** What became of the playing item, and so what Play does next. */
  final PlaybackAttempt attempt = new PlaybackAttempt();

  /** The subtitle that the last conversion burned, for another try: its tracks don't name it. */
  private long burnedSubtitle = -1;

  /** Whether the last conversion left the video as it is, for another try. */
  private boolean isOnlyAudio;

  String playingFact(String name) {
    return host.playingEntry == null ? "" : host.playingEntry.facts().optString(name);
  }

  /**
   * Whether the item plays or is about to. A failed player still says that it means to play, which
   * is true only while {@link AudioRetry} is about to open the file again.
   */
  boolean isMeantToPlay() {
    return host.player != null
        && host.player.getPlayWhenReady()
        && (host.player.getPlayerError() == null || attempt.isRetrying());
  }

  /** Plays; after a failure, tries again from the same place. Every Play comes here. */
  void play() {
    androidx.media3.exoplayer.ExoPlayer player = host.player;
    if (player == null) return;
    switch (attempt.play(player.getPlayerError() != null)) {
      case RESUME -> player.play();
      case OPEN_AGAIN -> {
        player.play();
        openAgain();
      }
      case CONVERT_AGAIN -> {
        host.closePanels(); // The last refusal's panel; a new refusal opens its own.
        convertOnServer(true);
      }
      case WAIT -> {}
    }
  }

  /** Opens a stopped player's address, from the same place, to play or to stay paused as before. */
  void openAgain() {
    host.status.setText("Opening video…");
    host.player.prepare();
    // The player may always have meant to play, so its listener hears of no change.
    if (host.playerOsd == null) return;
    if (host.player.getPlayWhenReady()) host.playerOsd.onPlaybackPausedChanged(true);
    else host.playerOsd.onUserActivity(); // What a seek showed meanwhile hides now.
  }

  /** The TV's audio went away: {@link AudioRetry} opens the file again soon. */
  void waitForAudio() {
    android.util.Log.i(MainActivity.QUEUE_LOG, "Audio retry: the TV's audio output failed");
    attempt.retrying();
    explain("The TV's audio stopped for a moment. Trying again…");
  }

  void audioIsBack() {
    android.util.Log.i(MainActivity.QUEUE_LOG, "Audio retry: opens the file again");
    attempt.retried();
    openAgain();
  }

  /** Says in the middle of the picture, and beside the title, why no video plays. */
  void explain(String text) {
    host.status.setText(text);
    if (host.playerOsd != null) host.playerOsd.getState().setFailureText(text);
  }

  /**
   * A file this TV can't play directly: ask, convert on the server, or stop, as Settings → Playback
   * says. Once per item; a failing conversion only says so.
   */
  void cannotPlayDirectly(DirectPlayFailure.Reason reason) {
    if (host.player == null) return;
    if (conversion != null) {
      // The converted stream failed: end the server's session instead of keeping it alive.
      endConversion();
      attempt.conversionFailed();
      explain("The server's conversion stopped. Press Play to try again.");
      return;
    }
    if (!attempt.takeFailure()) return;
    if (!reason.isConvertible() || host.playingEntry == null) {
      explain("This file couldn't be played. " + reason.text() + " Press Play to try again.");
      return;
    }
    explain(reason.text());
    isOnlyAudio = reason.isOnlyAudio();
    switch (ServerConversion.mode(host.prefs().getString(ServerConversion.PREFERENCE_KEY, null))) {
      case ServerConversion.CONVERT -> convertOnServer(false);
      case ServerConversion.STOP -> {
        host.back();
        host.message(reason.title(), reason.text() + " Settings says to stop.");
      }
      default -> {
        attempt.asking();
        ConversionSession.ask(
            host,
            host.panel(),
            reason,
            () -> convertOnServer(false),
            () -> {
              host.back();
              host.message("Stopped", reason.text());
            },
            () -> {
              attempt.answeredNo();
              explain(reason.text() + " Press Play to try again.");
            });
      }
    }
  }

  /**
   * Plays the item again through Plex's universal transcoder, from where it was, as the same
   * profile. Plex's own stream choice for the part decides the converted audio; a subtitle from
   * inside the file is burned into the picture. {@code isAgain} follows a conversion that failed.
   */
  private void convertOnServer(boolean isAgain) {
    PlexCatalog.Entry entry = host.playingEntry;
    if (host.player == null || entry == null) return;
    long position = Math.max(host.sectionFloor, host.player.getCurrentPosition());
    androidx.media3.common.Tracks current = host.player.getCurrentTracks();
    if (!isAgain)
      burnedSubtitle =
          host.playbackTracks != null
              ? host.playbackTracks.burnedSubtitleId(current)
              : PlaybackTracks.isEmbeddedTextSelected(current) ? 0 : -1;
    long burned = burnedSubtitle;
    attempt.asking();
    String partId = entry.facts().optString("partId");
    ConversionSession session =
        new ConversionSession(
            host.playingOrigin,
            host.playingToken,
            new ServerConversion.Request(
                entry.key(),
                UUID.randomUUID().toString(),
                host.prefs().getString("plex-client-id", ""),
                host.deviceName,
                -1,
                burned >= 0,
                isOnlyAudio));
    PlaybackTracks tracks =
        host.playbackTracks == null
            ? null
            : host.playbackTracks.forConversion(host.playbackTracks.shownSidecar(current));
    explain("Asking the server to convert this file…");
    int request = host.generation;
    host.network.execute(
        () -> {
          String refusal;
          try {
            // Plex burns the part's stored subtitle, so the one on screen is saved first.
            if (burned > 0
                && !PlaybackTracks.save(
                    session.origin, session.token, partId, PlexTracks.SUBTITLE, burned)) {
              refusal = "Plex didn't save the subtitle to burn into the picture.";
            } else {
              ServerConversion.Decision decision = session.decide();
              refusal = decision.isPlayable() ? null : decision.text();
            }
          } catch (Exception e) {
            refusal = e.getMessage() == null ? "" : e.getMessage();
          }
          String reason = refusal;
          host.runOnUiThread(
              () -> {
                if (request != host.generation || host.player == null) return;
                if (reason != null) {
                  attempt.answeredNo();
                  explain("The server can't convert this file. Press Play to try again.");
                  host.message(
                      "The server can't convert this file",
                      reason.isEmpty() ? "Plex refused the conversion." : reason);
                  return;
                }
                boolean wasAdvancing = host.advancing;
                host.advancing = true; // Not a stop: the same item continues.
                host.playbackTracks = tracks;
                host.playerScreen.startPlayer(session.url(), session.token, entry.title(), entry.cast());
                host.advancing = wasAdvancing;
                // Set after startPlayer, whose release of the direct player ends no conversion.
                conversion = session;
                host.player.seekTo(position);
                host.status.setText(
                    isOnlyAudio && burned < 0
                        ? "Converting the sound on the server"
                        : "Converting on the server");
              });
        });
  }

  /** Ends the server's conversion session, if one is playing. */
  void endConversion() {
    if (conversion == null) return;
    conversion.stop(host.progressNetwork);
    conversion = null;
  }
}

package dev.queuepilot.player;

import android.view.WindowManager;
import android.widget.FrameLayout;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.Util;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.util.List;

/**
 * The player screen: ExoPlayer with its view, styled subtitles, media session, always-on
 * [PlaybackStats], and the Compose Plex-style [PlayerOsdBridge] controls.
 */
@androidx.media3.common.util.UnstableApi
final class PlayerScreen {
  private final MainActivity host;

  /** Holds a video until the TV has switched to its frame rate. */
  private final OpenWhenSettled opening;

  PlayerScreen(MainActivity host) {
    this.host = host;
    opening =
        new OpenWhenSettled(
            new MainThreadClock(host.handler),
            new OpenWhenSettled.Tv() {
              @Override
              public int mode() {
                return DisplayModeSwitch.shown(host.getWindow());
              }

              @Override
              public boolean hasHdmiAudio() {
                return AudioRetry.hasHdmiAudio(host);
              }
            });
  }

  private AssPlayback assPlayback;

  private AudioRetry audioRetry;

  private androidx.media3.session.MediaSession mediaSession;

  void startPlayer(String url, String secret, String title, String cast) {
    // Read before the last player goes: its request for a display mode ends with it.
    boolean hadJustEnded = opening.hasJustEnded();
    int lastMode = DisplayModeSwitch.requested(host.getWindow());
    host.reset();
    if (host.current == null || !host.current.kind().equals("player")) host.history.push(host.current);
    host.current = new Screen("player");
    host.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    FrameLayout root = new FrameLayout(host);
    root.setBackgroundColor(TvTheme.VIDEO_BACKDROP);
    host.playerView = new PlayerView(host);
    host.playerView.setUseController(false);
    root.addView(host.playerView, new FrameLayout.LayoutParams(-1, -1));
    host.status = host.ui.text("Opening video…", 13, TvUi.MUTED);
    host.playingMarkers = host.playingEntry == null ? List.of() : host.playingEntry.skipMarkers();
    host.playerControls.reset();
    host.setContentView(root);
    androidx.media3.datasource.DataSource.Factory dataSourceFactory =
        PlexDataSource.factory(host.playingOrigin.isEmpty() ? host.server() : host.playingOrigin, secret);
    AssPlayback ass = new AssPlayback(host, dataSourceFactory, android.net.Uri.parse(url));
    assPlayback = ass;
    host.playerView.getOverlayFrameLayout().addView(ass.overlay, new FrameLayout.LayoutParams(-1, -1));
    PlaybackStats playbackStats = new PlaybackStats();
    long statedKbps = host.playingEntry == null ? -1 : host.playingEntry.facts().optLong("bitrate", -1);
    playbackStats.setStated(statedKbps > 0 ? statedKbps * 1000 : -1, -1, -1);
    ExoPlayer.Builder builder = new ExoPlayer.Builder(host, ass.renderers(host));
    if (!Util.isRunningOnEmulator()) builder.setStuckPlayingDetectionTimeoutMs(AudioRetry.STUCK_MS);
    host.player =
        PlaybackStatsTaps.tap(playbackStats, builder, host)
            .setSeekBackIncrementMs(SkipIntervals.backMs(PlaybackSettings.back(host.prefs())))
            .setSeekForwardIncrementMs(
                SkipIntervals.forwardMs(
                    host.playingEntry == null ? -1 : host.playingEntry.duration(),
                    PlaybackSettings.forwardShort(host.prefs()),
                    PlaybackSettings.forwardLong(host.prefs())))
            .setLoadControl(
                new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setTargetBufferBytes(32 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build())
            .setMediaSourceFactory(
                new DefaultMediaSourceFactory(
                    dataSourceFactory, PlaybackStatsTaps.tap(playbackStats, ass.extractors(host))))
            .build();
    playbackStats.attach(host.player);
    mediaSession = new androidx.media3.session.MediaSession.Builder(
                host, new SessionPlayer(
                    host.player, host.conversionPlayback::play, opening::isHolding))
            .build();
    host.playerView.setPlayer(host.player);
    host.playbackMenus.applyCaptionStyle();
    boolean hasDebugStats = PlaybackStatsOverlay.attachDebug(host, playbackStats, root);
    host.playerOsd = PlayerOsdBridge.install(host, root, host.player, playbackStats, hasDebugStats);
    host.rewind.reset();
    audioRetry =
        new AudioRetry(
            new MainThreadClock(host.handler),
            () -> AudioRetry.hasHdmiAudio(host),
            host.conversionPlayback::audioIsBack);
    host.player.addListener(
        new Player.Listener() {
          @Override
          public void onTracksChanged(Tracks tracks) {
            if (host.player == null) return;
            if (host.playbackTracks != null) host.playbackTracks.apply(host.player, tracks);
            if (host.playerOsd != null) host.playerOsd.onTracksOrVideoChanged();
            // A file can open and still have no video or audio this TV decodes.
            DirectPlayFailure.Reason undecodable =
                DirectPlayFailure.fromTracks(
                    DirectPlayFailure.isUndecodable(tracks, C.TRACK_TYPE_VIDEO),
                    DirectPlayFailure.isUndecodable(tracks, C.TRACK_TYPE_AUDIO),
                    host.conversionPlayback.playingFact("videoCodec"),
                    host.conversionPlayback.playingFact("audioCodec"));
            if (undecodable != null) host.conversionPlayback.cannotPlayDirectly(undecodable);
            // A player that stops, or hasn't opened yet, has no tracks to match.
            else if (!tracks.isEmpty()) matchFrameRate();
          }

          @Override
          public void onVideoSizeChanged(VideoSize size) {
            ass.videoSize(Math.round(size.width * size.pixelWidthHeightRatio), size.height);
            String label = "Decoded video: " + size.width + " × " + size.height;
            host.status.setText(label);
            if (host.playerOsd != null) {
              host.playerOsd.setStatusText(label);
              host.playerOsd.onTracksOrVideoChanged();
            }
          }

          @Override
          public void onPlayWhenReadyChanged(boolean ready, int reason) {
            if (host.playerOsd != null) host.playerOsd.onPlaybackPausedChanged(ready);
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
              if (!ready) {
                host.rewind.pause();
                host.playbackReports.reportPlayback("paused");
              } else {
                long currentPosition = host.player.getCurrentPosition(),
                    resumePosition =
                        host.rewind.resume(currentPosition, host.sectionFloor, host.rewindSeconds());
                if (resumePosition != currentPosition) host.player.seekTo(resumePosition);
                if (host.player.getPlaybackState() == Player.STATE_READY)
                  host.playbackReports.reportPlayback("playing");
              }
            }
          }

          @Override
          public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_READY) {
              boolean isPlaying = host.player.getPlayWhenReady();
              // The emulator checks read this to tell a ready player from one still buffering.
              android.util.Log.i(
                  MainActivity.QUEUE_LOG,
                  "Player ready, "
                      + (isPlaying ? "playing" : "paused")
                      + (host.conversionPlayback.conversion != null ? ", converted" : ", direct"));
              host.playbackReports.reportPlayback(isPlaying ? "playing" : "paused");
              if (host.playerOsd != null) host.playerOsd.onTracksOrVideoChanged();
            }
            if (state == Player.STATE_ENDED) {
              host.playbackReports.reportPlayback("ended");
              if (host.nativePlan != null && !host.advancing) {
                host.advancing = true;
                host.nativeIndex++;
                host.nativeQueuePlayback.loadNativeItem();
              } else if (host.nativePlan == null && !host.advancing)
                host.handler.post(() -> host.titleScreen.returnToTitle());
            }
          }

          @Override
          public void onPlayerError(PlaybackException error) {
            boolean isSoundFault = AudioRetry.isOutputFault(error.errorCode, error.getCause());
            if (isSoundFault && host.conversionPlayback.attempt.isOpen() && audioRetry.take()) {
              host.conversionPlayback.waitForAudio();
              return;
            }
            host.playbackReports.reportPlayback("error");
            if (host.playerOsd != null) host.playerOsd.showErrorControls();
            host.conversionPlayback.cannotPlayDirectly(
                isSoundFault
                    ? DirectPlayFailure.fromSoundOutput(
                        host.conversionPlayback.playingFact("audioCodec"))
                    : DirectPlayFailure.fromError(
                        error.errorCode,
                        host.conversionPlayback.playingFact("container"),
                        host.conversionPlayback.playingFact("videoCodec"),
                        host.conversionPlayback.playingFact("audioCodec")));
          }
        });
    host.player.setMediaItem(
        new MediaItem.Builder()
            .setUri(url)
            .setMediaId(host.playingEntry == null ? "video" : host.playingEntry.key())
            .setMediaMetadata(host.playbackLauncher.nowPlayingMetadata(title))
            .setMimeType(
                ServerConversion.isConversion(url)
                    ? androidx.media3.common.MimeTypes.APPLICATION_M3U8
                    : null)
            .setSubtitleConfigurations(
                host.playbackTracks == null
                    ? List.of()
                    : host.playbackTracks.externalSubtitles(
                        host.playingOrigin.isEmpty() ? host.server() : host.playingOrigin))
            .build());
    if (host.playbackTracks != null) host.playbackTracks.prepare(host.player);
    int mode = host.playbackMenus.requestFrameRate();
    if (opening.isSwitching(lastMode, mode, hadJustEnded)) hold(mode);
    else host.player.prepare();
    // An item whose answer came after the person left the app (the next queue item, a converted
    // stream, a start) waits paused; leaving pauses any player that already plays (onStop).
    if (host.isInForeground) host.player.play();
    host.playerView.requestFocus();
    final ExoPlayer observedPlayer = host.player;
    host.handler.postDelayed(
        new Runnable() {
          private long reportedAt = 0;

          public void run() {
            if (host.player == null || host.player != observedPlayer) return;
            if (host.nativePlan != null
                && host.sectionEnd >= 0
                && host.player.getCurrentPosition() >= host.sectionEnd
                && !host.advancing) {
              host.playbackReports.reportPlayback("section-end");
              host.advancing = true;
              host.nativeIndex++;
              host.nativeQueuePlayback.loadNativeItem();
              return;
            }
            if (host.playerOsd != null) host.playerOsd.refreshPosition();
            host.playerControls.updateSkip();
            long now = android.os.SystemClock.elapsedRealtime();
            if (now - reportedAt >= 10000) {
              host.playbackReports.reportPlayback(host.player.isPlaying() ? "playing" : "paused");
              if (host.conversionPlayback.conversion != null && !host.player.isPlaying())
                host.conversionPlayback.conversion.ping(host.progressNetwork);
              reportedAt = now;
            }
            host.handler.postDelayed(this, 250);
          }
        },
        250);
  }

  /**
   * Matches the TV to the playing video again: the setting changed, or only the opened file told
   * its frame rate. A switch would take the sound away, so the player stops for it and goes on.
   */
  void matchFrameRate() {
    if (host.player == null || opening.isHolding()) return;
    // A player that stopped may open again at any moment; its tracks then bring it here.
    int state = host.player.getPlaybackState();
    if (state != Player.STATE_READY && state != Player.STATE_BUFFERING) return;
    int lastMode = DisplayModeSwitch.requested(host.getWindow());
    int mode = host.playbackMenus.requestFrameRate();
    if (mode == lastMode || !opening.isSwitching(lastMode, mode, false)) return;
    host.player.stop();
    hold(mode);
  }

  /** Opens the file, to play or to stay paused as before, once the TV has switched. */
  private void hold(int mode) {
    android.util.Log.i(DisplayModeSwitch.LOG_TAG, "The video waits for the display");
    opening.hold(
        mode,
        () -> {
          android.util.Log.i(
              DisplayModeSwitch.LOG_TAG,
              "The video opens; shownMode=" + DisplayModeSwitch.shown(host.getWindow()));
          host.conversionPlayback.openAgain();
        });
    if (!host.isInForeground) opening.pause();
  }

  /** The app left the screen, or is back on it. */
  void onForegroundChanged(boolean isInForeground) {
    if (isInForeground) opening.resume();
    else opening.pause();
  }

  long playingDuration() {
    long duration = host.player == null ? -1 : host.player.getDuration();
    if (duration > 0) return duration;
    return host.playingEntry == null ? -1 : host.playingEntry.duration();
  }

  void releasePlayer() {
    host.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    opening.cancel();
    if (DisplayModeSwitch.requested(host.getWindow()) != 0) opening.requestEnded();
    DisplayModeSwitch.clear(host.getWindow());
    host.conversionPlayback.attempt.opened();
    host.conversionPlayback.endConversion();
    host.playerControls.reset();
    if (audioRetry != null) {
      audioRetry.close();
      audioRetry = null;
    }
    if (host.playerOsd != null) {
      host.playerOsd.close();
      host.playerOsd = null;
    }
    if (host.player != null) {
      if (!host.advancing) host.playbackReports.reportPlayback("stopped");
      if (mediaSession != null) {
        mediaSession.release();
        mediaSession = null;
      }
      host.player.release();
      host.player = null;
    }
    if (assPlayback != null) {
      assPlayback.close();
      assPlayback = null;
    }
    host.playerView = null;
  }
}

package dev.queuepilot.player;

import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import androidx.media3.common.PlaybackException;
import androidx.media3.exoplayer.ExoPlayer;

/**
 * Plays on from the same place when the TV's audio goes away for a moment. A frame-rate switch
 * makes HDMI connect again, and a receiver behind it may lose its audio formats for a second or
 * two. The player then fails to open the audio, though nothing is wrong with the file. So the
 * first failure waits for the HDMI audio and prepares again; only a second one soon after is
 * taken as the file's fault. Main thread only.
 */
@androidx.media3.common.util.UnstableApi
final class AudioRetry {
  /** Whether a failure may be tried again: once, then not until a minute has gone by. */
  static final class Rule {
    static final long AGAIN_AFTER_MS = 60_000;
    /** A track that turns undecodable this soon after a mode switch is the switch's doing. */
    static final long SWITCH_MS = 10_000;

    private long lastAt = -1;

    boolean takeError(int code, long nowMs) {
      boolean isAudio =
          code == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
              || code == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED;
      return isAudio && take(nowMs);
    }

    boolean takeTracks(DirectPlayFailure.Kind kind, long switchedAtMs, long nowMs) {
      return kind == DirectPlayFailure.Kind.AUDIO
          && switchedAtMs >= 0
          && nowMs - switchedAtMs <= SWITCH_MS
          && take(nowMs);
    }

    private boolean take(long nowMs) {
      if (lastAt >= 0 && nowMs - lastAt < AGAIN_AFTER_MS) return false;
      lastAt = nowMs;
      return true;
    }
  }

  private static final long FIRST_WAIT_MS = 2_000, POLL_MS = 500, LAST_WAIT_MS = 8_000;

  private final MainActivity host;
  private final ExoPlayer player;
  private final Handler handler;
  private final Rule rule = new Rule();
  private long failedAt;

  AudioRetry(MainActivity host, ExoPlayer player, Handler handler) {
    this.host = host;
    this.player = player;
    this.handler = handler;
  }

  /** True when the player will try again, so the failure is not shown or reported. */
  boolean afterError(int code) {
    if (!rule.takeError(code, SystemClock.elapsedRealtime())) return false;
    start("error " + code);
    return true;
  }

  /** The same, for tracks whose audio this TV says it can't decode. */
  boolean afterTracks(DirectPlayFailure.Kind kind) {
    if (!rule.takeTracks(kind, DisplayModeSwitch.lastSwitchAt(), SystemClock.elapsedRealtime()))
      return false;
    // Not an error yet, so the player is still running: stop it where it is.
    player.stop();
    start("undecodable audio after a mode switch");
    return true;
  }

  private void start(String why) {
    Log.i(MainActivity.QUEUE_LOG, "Audio retry: " + why);
    failedAt = SystemClock.elapsedRealtime();
    host.conversionPlayback.explain("The TV's audio stopped for a moment. Trying again…");
    handler.postDelayed(this::prepareWhenBack, FIRST_WAIT_MS);
  }

  private void prepareWhenBack() {
    if (host.player != player) return;
    long waited = SystemClock.elapsedRealtime() - failedAt;
    if (!hasHdmiAudio() && waited < LAST_WAIT_MS) {
      handler.postDelayed(this::prepareWhenBack, POLL_MS);
      return;
    }
    Log.i(MainActivity.QUEUE_LOG, "Audio retry: prepare after " + waited + " ms");
    // A failed or stopped player keeps its position and its play or pause.
    player.prepare();
  }

  private boolean hasHdmiAudio() {
    AudioManager audio = host.getSystemService(AudioManager.class);
    for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
      int type = device.getType();
      if (type == AudioDeviceInfo.TYPE_HDMI
          || type == AudioDeviceInfo.TYPE_HDMI_ARC
          || type == AudioDeviceInfo.TYPE_HDMI_EARC) return true;
    }
    return false;
  }
}

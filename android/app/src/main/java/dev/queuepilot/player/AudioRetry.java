package dev.queuepilot.player;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.util.StuckPlayerException;
import java.util.function.BooleanSupplier;

/**
 * Plays on from the same place when the TV's audio output fails for a moment. HDMI may connect
 * again, and a receiver behind it may lose its audio formats for a second or two. The player then
 * fails to open the audio, or opens it and the audio never moves, though nothing is wrong with the
 * file. So the first failure waits for the HDMI audio and opens the file again; a second one soon
 * after goes to {@link ConversionPlayback#cannotPlayDirectly}. {@link PlaybackAttempt#retrying}
 * keeps Play from opening it earlier.
 */
@androidx.media3.common.util.UnstableApi
final class AudioRetry {
  /** One try, then none until this much time has gone by. */
  static final long AGAIN_AFTER_MS = 60_000;

  static final long FIRST_WAIT_MS = 2_000, POLL_MS = 500, LAST_WAIT_MS = 8_000;

  /**
   * A player that says it plays while its position stands still this long has audio that never
   * started. Media3 alone waits 10 seconds, and 30 on an emulator, whose audio can be that slow.
   */
  static final int STUCK_MS = 6_000;

  private final WaitClock clock;
  private final BooleanSupplier hasHdmiAudio;
  private final Runnable openAgain;
  private final Runnable check = this::openWhenBack;

  private boolean hasTried;
  private long failedAt;

  AudioRetry(WaitClock clock, BooleanSupplier hasHdmiAudio, Runnable openAgain) {
    this.clock = clock;
    this.hasHdmiAudio = hasHdmiAudio;
    this.openAgain = openAgain;
  }

  /**
   * Whether the TV's audio output failed: it refused the audio, or took it and never played it.
   * The audio is the player's clock, so its position then stands still.
   */
  static boolean isOutputFault(int code, Throwable cause) {
    return code == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
        || code == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
        || (cause instanceof StuckPlayerException stuck
            && stuck.stuckType == StuckPlayerException.STUCK_PLAYING_NO_PROGRESS);
  }

  /** After an output fault: true when the file is opened again soon. */
  boolean take() {
    long now = clock.now();
    if (hasTried && now - failedAt < AGAIN_AFTER_MS) return false;
    hasTried = true;
    failedAt = now;
    clock.later(check, FIRST_WAIT_MS);
    return true;
  }

  private void openWhenBack() {
    boolean isWaitOver = clock.now() - failedAt >= LAST_WAIT_MS;
    if (!isWaitOver && !hasHdmiAudio.getAsBoolean()) clock.later(check, POLL_MS);
    else openAgain.run();
  }

  /** The player is released: nothing is left to open. */
  void close() {
    clock.cancel(check);
  }

  static boolean hasHdmiAudio(Context context) {
    AudioManager audio = context.getSystemService(AudioManager.class);
    for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
      int type = device.getType();
      if (type == AudioDeviceInfo.TYPE_HDMI
          || type == AudioDeviceInfo.TYPE_HDMI_ARC
          || type == AudioDeviceInfo.TYPE_HDMI_EARC) return true;
    }
    return false;
  }
}

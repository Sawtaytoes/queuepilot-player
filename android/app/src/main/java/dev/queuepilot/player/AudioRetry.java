package dev.queuepilot.player;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import androidx.media3.common.PlaybackException;
import java.util.function.BooleanSupplier;

/**
 * Plays on from the same place when the TV's audio goes away for a moment. A frame-rate switch
 * makes HDMI connect again, and a receiver behind it may lose its audio formats for a second or
 * two. The player then fails to open the audio, though nothing is wrong with the file. So the
 * first failure waits for the HDMI audio and opens the file again; only a second one soon after is
 * taken as the file's fault. {@link PlaybackAttempt#retrying} keeps Play from opening it earlier.
 */
final class AudioRetry {
  /** One try, then none until this much time has gone by. */
  static final long AGAIN_AFTER_MS = 60_000;

  static final long FIRST_WAIT_MS = 2_000, POLL_MS = 500, LAST_WAIT_MS = 8_000;

  private final WaitClock clock;
  private final BooleanSupplier hasHdmiAudio;
  private final Runnable openAgain;
  private final Runnable check = this::openWhenBack;

  /** A TV that plays through its own speakers has no HDMI audio to wait for. */
  private final boolean isOnHdmi;

  private boolean hasTried;
  private long failedAt;

  AudioRetry(WaitClock clock, BooleanSupplier hasHdmiAudio, Runnable openAgain) {
    this.clock = clock;
    this.hasHdmiAudio = hasHdmiAudio;
    this.openAgain = openAgain;
    isOnHdmi = hasHdmiAudio.getAsBoolean();
  }

  /** True when the file is opened again soon, so the failure is not the file's. */
  boolean take(int code) {
    if (code != PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
        && code != PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED) return false;
    long now = clock.now();
    if (hasTried && now - failedAt < AGAIN_AFTER_MS) return false;
    hasTried = true;
    failedAt = now;
    clock.later(check, FIRST_WAIT_MS);
    return true;
  }

  private void openWhenBack() {
    boolean isWaitOver = clock.now() - failedAt >= LAST_WAIT_MS;
    if (isOnHdmi && !isWaitOver && !hasHdmiAudio.getAsBoolean()) clock.later(check, POLL_MS);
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

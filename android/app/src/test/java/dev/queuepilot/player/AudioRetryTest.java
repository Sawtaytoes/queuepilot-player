package dev.queuepilot.player;

import static org.junit.Assert.*;

import androidx.media3.common.PlaybackException;
import org.junit.Test;

public class AudioRetryTest {
  private static final int INIT = PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED;
  private static final int WRITE = PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED;

  /** Runs the one task that waits when its time comes. */
  private static final class Clock implements WaitClock {
    long now = 1_000;
    long dueAt;
    Runnable task;

    @Override
    public long now() {
      return now;
    }

    @Override
    public void later(Runnable next, long delayMs) {
      task = next;
      dueAt = now + delayMs;
    }

    @Override
    public void cancel(Runnable cancelled) {
      if (task == cancelled) task = null;
    }

    void pass(long ms) {
      long end = now + ms;
      while (task != null && dueAt <= end) {
        now = dueAt;
        Runnable due = task;
        task = null;
        due.run();
      }
      now = end;
    }
  }

  private final Clock clock = new Clock();
  private boolean hasHdmi = true;
  private int opened;

  private AudioRetry retry() {
    return new AudioRetry(clock, () -> hasHdmi, () -> opened++);
  }

  @Test
  public void theFileOpensAgainOnceHdmiAudioIsBack() {
    AudioRetry retry = retry();
    hasHdmi = false;
    assertTrue(retry.take(INIT));
    clock.pass(4_000);
    assertEquals("HDMI audio is still away", 0, opened);
    hasHdmi = true;
    clock.pass(AudioRetry.POLL_MS);
    assertEquals(1, opened);
    clock.pass(60_000);
    assertEquals("once", 1, opened);
  }

  @Test
  public void theWaitEndsWhenHdmiAudioStaysAway() {
    AudioRetry retry = retry();
    hasHdmi = false;
    assertTrue(retry.take(WRITE));
    clock.pass(AudioRetry.LAST_WAIT_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aFilmThatOpensWhileHdmiIsAwayStillWaitsForIt() {
    hasHdmi = false; // The last film's end switched the mode a moment ago.
    AudioRetry retry = retry();
    assertTrue(retry.take(INIT));
    clock.pass(AudioRetry.FIRST_WAIT_MS);
    assertEquals(0, opened);
    hasHdmi = true;
    clock.pass(AudioRetry.POLL_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aSecondAudioFailureSoonAfterIsTheFiles() {
    AudioRetry retry = retry();
    assertTrue(retry.take(INIT));
    clock.pass(5_000);
    assertFalse(retry.take(WRITE));
    clock.pass(AudioRetry.AGAIN_AFTER_MS - 5_001);
    assertFalse(retry.take(INIT));
    clock.pass(1);
    assertTrue(retry.take(INIT));
  }

  @Test
  public void otherErrorsAreNotTriedAgain() {
    AudioRetry retry = retry();
    assertFalse(retry.take(PlaybackException.ERROR_CODE_DECODING_FAILED));
    assertFalse(retry.take(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS));
    clock.pass(10_000);
    assertEquals(0, opened);
    assertTrue("and they use up no try", retry.take(INIT));
  }

  @Test
  public void aReleasedPlayerOpensNothing() {
    AudioRetry retry = retry();
    assertTrue(retry.take(INIT));
    retry.close();
    clock.pass(10_000);
    assertEquals(0, opened);
  }
}

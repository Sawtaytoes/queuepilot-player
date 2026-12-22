package dev.queuepilot.player;

import static org.junit.Assert.*;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.util.StuckPlayerException;
import org.junit.Test;

@androidx.media3.common.util.UnstableApi
public class AudioRetryTest {
  private final FakeClock clock = new FakeClock();
  private boolean hasHdmi = true;
  private int opened;

  private AudioRetry retry() {
    return new AudioRetry(clock, () -> hasHdmi, () -> opened++);
  }

  @Test
  public void theFileOpensAgainOnceHdmiAudioIsBack() {
    AudioRetry retry = retry();
    hasHdmi = false;
    assertTrue(retry.take());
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
    assertTrue(retry.take());
    clock.pass(AudioRetry.LAST_WAIT_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aFilmThatOpensWhileHdmiIsAwayStillWaitsForIt() {
    hasHdmi = false; // The last film's end switched the mode a moment ago.
    AudioRetry retry = retry();
    assertTrue(retry.take());
    clock.pass(AudioRetry.FIRST_WAIT_MS);
    assertEquals(0, opened);
    hasHdmi = true;
    clock.pass(AudioRetry.POLL_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aSecondAudioFailureSoonAfterIsNotTriedAgain() {
    AudioRetry retry = retry();
    assertTrue(retry.take());
    clock.pass(5_000);
    assertFalse(retry.take());
    clock.pass(AudioRetry.AGAIN_AFTER_MS - 5_001);
    assertFalse(retry.take());
    clock.pass(1);
    assertTrue(retry.take());
  }

  @Test
  public void refusedAudioAndAudioThatNeverMovesAreTheOutputsFault() {
    assertTrue(
        AudioRetry.isOutputFault(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, null));
    assertTrue(
        AudioRetry.isOutputFault(PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED, null));
    assertTrue(stuck(StuckPlayerException.STUCK_PLAYING_NO_PROGRESS));
  }

  @Test
  public void otherErrorsAreNot() {
    assertFalse(AudioRetry.isOutputFault(PlaybackException.ERROR_CODE_DECODING_FAILED, null));
    assertFalse(AudioRetry.isOutputFault(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, null));
    assertFalse(AudioRetry.isOutputFault(PlaybackException.ERROR_CODE_TIMEOUT, null));
    assertFalse("a server that sends nothing", stuck(StuckPlayerException.STUCK_BUFFERING_NO_PROGRESS));
  }

  private static boolean stuck(int type) {
    return AudioRetry.isOutputFault(
        PlaybackException.ERROR_CODE_TIMEOUT,
        new StuckPlayerException(type, AudioRetry.STUCK_MS));
  }

  @Test
  public void aReleasedPlayerOpensNothing() {
    AudioRetry retry = retry();
    assertTrue(retry.take());
    retry.close();
    clock.pass(10_000);
    assertEquals(0, opened);
  }
}

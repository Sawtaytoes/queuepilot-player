package dev.queuepilot.player;

import static org.junit.Assert.*;

import androidx.media3.common.PlaybackException;
import org.junit.Test;

public class AudioRetryTest {
  private static final int INIT = PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED;
  private static final int WRITE = PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED;
  private final AudioRetry.Rule rule = new AudioRetry.Rule();

  @Test
  public void aSecondAudioFailureSoonAfterIsTheFiles() {
    assertTrue(rule.takeError(INIT, 1_000));
    assertFalse(rule.takeError(WRITE, 5_000));
    assertFalse(rule.takeError(INIT, 60_999));
    assertTrue(rule.takeError(INIT, 61_000));
  }

  @Test
  public void otherErrorsAreNotTriedAgain() {
    assertFalse(rule.takeError(PlaybackException.ERROR_CODE_DECODING_FAILED, 1_000));
    assertFalse(rule.takeError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 1_000));
    assertTrue("and they use up no try", rule.takeError(INIT, 1_000));
  }

  @Test
  public void undecodableAudioIsTriedAgainOnlyJustAfterAModeSwitch() {
    assertFalse(rule.takeTracks(DirectPlayFailure.Kind.AUDIO, -1, 50_000));
    assertFalse(rule.takeTracks(DirectPlayFailure.Kind.AUDIO, 30_000, 50_000));
    assertFalse(rule.takeTracks(DirectPlayFailure.Kind.VIDEO, 49_000, 50_000));
    assertTrue(rule.takeTracks(DirectPlayFailure.Kind.AUDIO, 49_000, 50_000));
    assertFalse(rule.takeTracks(DirectPlayFailure.Kind.AUDIO, 49_000, 51_000));
  }
}

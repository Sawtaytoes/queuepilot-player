package dev.queuepilot.player;

import static org.junit.Assert.*;

import dev.queuepilot.player.PlaybackAttempt.Play;
import org.junit.Test;

public class PlaybackAttemptTest {
  private final PlaybackAttempt attempt = new PlaybackAttempt();

  @Test
  public void playAfterAnErrorOpensTheFileAgainAndASecondFailureSpeaksUp() {
    assertTrue(attempt.takeFailure());
    assertFalse("the same failure says it once", attempt.takeFailure());
    assertEquals(Play.OPEN_AGAIN, attempt.play(true));
    assertTrue(attempt.takeFailure());
  }

  @Test
  public void playAfterAPauseOnlyPlays() {
    assertEquals(Play.RESUME, attempt.play(false));
  }

  @Test
  public void aFailedConversionIsAskedForAgainAndItsDeadAddressIsNotOpened() {
    attempt.conversionFailed();
    assertFalse(attempt.takeFailure());
    assertEquals(Play.CONVERT_AGAIN, attempt.play(true));
  }

  @Test
  public void aRefusedNewConversionStillLeavesTheOldAddressDead() {
    attempt.conversionFailed();
    attempt.asking();
    assertEquals(Play.WAIT, attempt.play(true));
    attempt.answeredNo();
    assertEquals(Play.CONVERT_AGAIN, attempt.play(true));
  }

  @Test
  public void playWaitsWhileTheServerDecides() {
    assertTrue(attempt.takeFailure());
    attempt.asking();
    assertEquals(Play.WAIT, attempt.play(true));
    assertEquals("and the answer still decides", Play.WAIT, attempt.play(true));
  }

  @Test
  public void aRefusalOrAClosedPanelLeavesPlayWorking() {
    attempt.asking();
    attempt.answeredNo();
    assertEquals(Play.OPEN_AGAIN, attempt.play(true));
  }

  @Test
  public void playLeavesTheOpeningToAPlayerThatTriesAgainByItself() {
    attempt.retrying();
    assertEquals(Play.RESUME, attempt.play(true));
    assertTrue("so Play/Pause pauses", attempt.isRetrying());
    assertFalse(attempt.isOpen());
    assertFalse("and no other failure is told meanwhile", attempt.takeFailure());
    attempt.retried();
    assertTrue(attempt.isOpen());
    assertTrue("a second failure is the file's", attempt.takeFailure());
    assertEquals(Play.OPEN_AGAIN, attempt.play(true));
  }

  @Test
  public void aNewItemStartsClean() {
    attempt.conversionFailed();
    attempt.opened();
    assertEquals(Play.RESUME, attempt.play(false));
    assertTrue(attempt.takeFailure());
  }
}

package dev.queuepilot.player;

import static org.junit.Assert.*;

import org.junit.Test;

public class OpenWhenSettledTest {
  private static final int MENU = 1, FILM = 2;

  private final FakeClock clock = new FakeClock();
  private int shown = MENU;
  private boolean hasHdmi = true;
  private int opened;

  private final OpenWhenSettled opening =
      new OpenWhenSettled(
          clock,
          new OpenWhenSettled.Tv() {
            @Override
            public int mode() {
              return shown;
            }

            @Override
            public boolean hasHdmiAudio() {
              return hasHdmi;
            }
          });

  private void hold(int wanted) {
    opening.hold(wanted, () -> opened++);
  }

  @Test
  public void theFilmOpensAfterTheSwitchAndNotBefore() {
    hold(FILM);
    clock.pass(400);
    shown = FILM;
    hasHdmi = false;
    clock.pass(600);
    hasHdmi = true;
    clock.pass(OpenWhenSettled.STEADY_MS - OpenWhenSettled.POLL_MS);
    assertEquals("HDMI audio only just came back", 0, opened);
    assertTrue(opening.isHolding());
    clock.pass(2 * OpenWhenSettled.POLL_MS);
    assertEquals(1, opened);
    assertFalse(opening.isHolding());
    clock.pass(60_000);
    assertEquals("once", 1, opened);
  }

  @Test
  public void aReceiverThatConnectsSlowlyIsWaitedFor() {
    hold(FILM);
    shown = FILM;
    hasHdmi = false;
    clock.pass(5_000);
    assertEquals(0, opened);
    hasHdmi = true;
    clock.pass(OpenWhenSettled.STEADY_MS + OpenWhenSettled.POLL_MS);
    assertEquals(1, opened);
  }

  @Test
  public void theFilmOpensInAnyCaseInTheEnd() {
    hold(FILM);
    shown = FILM;
    hasHdmi = false;
    clock.pass(OpenWhenSettled.LAST_WAIT_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aTvThatIgnoresTheRequestCostsTwoSeconds() {
    hold(FILM);
    clock.pass(OpenWhenSettled.SWITCH_WAIT_MS - 1);
    assertEquals(0, opened);
    clock.pass(OpenWhenSettled.POLL_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aTvWithItsOwnSpeakersWaitsForNoHdmiAudio() {
    hasHdmi = false;
    hold(FILM);
    shown = FILM;
    clock.pass(OpenWhenSettled.STEADY_MS + OpenWhenSettled.POLL_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aFilmThatStartsWhileTheReceiverIsAwayWaitsForIt() {
    opening.requestEnded(); // The last film's end switches the TV, and the audio goes away.
    hasHdmi = false;
    shown = FILM;
    hold(FILM);
    clock.pass(3_000);
    assertEquals(0, opened);
    hasHdmi = true;
    clock.pass(OpenWhenSettled.STEADY_MS + OpenWhenSettled.POLL_MS);
    assertEquals(1, opened);
  }

  @Test
  public void nothingOpensBehindAnotherApp() {
    hold(FILM);
    opening.pause();
    clock.pass(60_000);
    assertEquals(0, opened);
    assertTrue(opening.isHolding());
    opening.resume();
    clock.pass(400);
    shown = FILM;
    clock.pass(OpenWhenSettled.STEADY_MS + OpenWhenSettled.POLL_MS);
    assertEquals(1, opened);
    opening.pause();
    opening.resume();
    clock.pass(60_000);
    assertEquals("nothing is held any more", 1, opened);
  }

  @Test
  public void theTvsOwnModeOnlyHasToStandStill() {
    shown = FILM;
    hold(0);
    clock.pass(500);
    shown = MENU;
    clock.pass(OpenWhenSettled.STEADY_MS);
    assertEquals("the switch began the wait again", 0, opened);
    clock.pass(2 * OpenWhenSettled.POLL_MS);
    assertEquals(1, opened);
  }

  @Test
  public void aReleasedPlayerOpensNothing() {
    hold(FILM);
    opening.cancel();
    assertFalse(opening.isHolding());
    clock.pass(60_000);
    assertEquals(0, opened);
  }

  @Test
  public void onlyASwitchHoldsTheVideo() {
    assertTrue(opening.isSwitching(0, FILM, false));
    assertFalse("the TV shows the mode already", opening.isSwitching(0, MENU, false));
    assertFalse("no request, before or now", opening.isSwitching(0, 0, false));
    shown = FILM;
    assertFalse("the next film has the same rate", opening.isSwitching(FILM, FILM, false));
    assertTrue("back to the TV's own mode", opening.isSwitching(FILM, 0, false));
  }

  @Test
  public void aFilmRightAfterAnotherWaitsForTheWayBack() {
    shown = FILM;
    assertFalse(opening.hasJustEnded());
    opening.requestEnded();
    assertTrue(opening.hasJustEnded());
    // The TV still names the last film's mode, and is about to leave it.
    assertTrue(opening.isSwitching(0, FILM, opening.hasJustEnded()));
    clock.pass(OpenWhenSettled.RECENT_MS);
    assertFalse(opening.hasJustEnded());
  }
}

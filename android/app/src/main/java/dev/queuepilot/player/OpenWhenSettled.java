package dev.queuepilot.player;

/**
 * Opens a video only when the TV shows the display mode that the video asked for. An HDMI mode
 * switch makes the TV and the receiver behind it connect again. Sound or video that opens before
 * that can fail, or never start, though nothing is wrong with the file. So the switch comes first,
 * and the player opens the file once the mode and the HDMI audio have stood still for a moment.
 */
final class OpenWhenSettled {
  /** The mode and the audio stood still for this long. */
  static final long STEADY_MS = 1_000;

  static final long POLL_MS = 100;

  /** A TV that hasn't begun to switch by now will not: Android may ignore the request. */
  static final long SWITCH_WAIT_MS = 2_000;

  /** The video opens then in any case. */
  static final long LAST_WAIT_MS = 8_000;

  /** After a request ends, the TV may still be on its way back to its own mode. */
  static final long RECENT_MS = 3_000;

  /** What the TV shows now. */
  interface Tv {
    int mode();

    boolean hasHdmiAudio();
  }

  private final WaitClock clock;
  private final Tv tv;
  private final Runnable check = this::check;

  private Runnable open;
  private int wanted, firstMode, lastMode;
  private long startedAt, steadySince;

  /**
   * A TV with its own speakers never has HDMI audio to wait for. Kept from one video to the next,
   * because the next can start while the audio is away.
   */
  private boolean hadHdmiAudio;

  private boolean hasEnded;
  private long endedAt;

  OpenWhenSettled(WaitClock clock, Tv tv) {
    this.clock = clock;
    this.tv = tv;
  }

  /** The request for a mode ended, so the TV goes back to its own. */
  void requestEnded() {
    hasEnded = true;
    endedAt = clock.now();
    hadHdmiAudio |= tv.hasHdmiAudio();
  }

  boolean hasJustEnded() {
    return hasEnded && clock.now() - endedAt < RECENT_MS;
  }

  /**
   * Whether the TV switches now, or may be about to. {@code before} is the mode that was requested
   * until now, {@code wanted} the one requested since; 0 leaves the choice to the TV.
   */
  boolean isSwitching(int before, int wanted, boolean hadJustEnded) {
    if (wanted != 0 && tv.mode() != wanted) return true;
    return hadJustEnded || (before != 0 && before != wanted);
  }

  /** Runs {@code open} once the TV shows {@code wanted}, or any mode for 0, and stands still. */
  void hold(int wanted, Runnable open) {
    clock.cancel(check);
    this.wanted = wanted;
    this.open = open;
    startedAt = steadySince = clock.now();
    firstMode = lastMode = tv.mode();
    hadHdmiAudio |= tv.hasHdmiAudio();
    clock.later(check, POLL_MS);
  }

  boolean isHolding() {
    return open != null;
  }

  /** The app left the screen, and the TV its mode: nothing opens behind the next app. */
  void pause() {
    clock.cancel(check);
  }

  /** The app is back, and asks for its mode again: the wait starts over. */
  void resume() {
    if (isHolding()) hold(wanted, open);
  }

  /** The player is released: nothing is left to open. */
  void cancel() {
    clock.cancel(check);
    open = null;
  }

  private void check() {
    long now = clock.now();
    int mode = tv.mode();
    boolean hasAudio = tv.hasHdmiAudio();
    hadHdmiAudio |= hasAudio;
    boolean isWantedShown = wanted == 0 || mode == wanted;
    if (!isWantedShown || mode != lastMode || (hadHdmiAudio && !hasAudio)) steadySince = now;
    lastMode = mode;
    boolean isIgnored =
        !isWantedShown && mode == firstMode && now - startedAt >= SWITCH_WAIT_MS;
    if (now - steadySince < STEADY_MS && !isIgnored && now - startedAt < LAST_WAIT_MS) {
      clock.later(check, POLL_MS);
      return;
    }
    Runnable due = open;
    open = null;
    due.run();
  }
}

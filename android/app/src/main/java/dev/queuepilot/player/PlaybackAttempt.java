package dev.queuepilot.player;

/**
 * What became of the playing item, and so what Play does next. A player that failed only plays
 * again when it is told to open the item again, and a conversion that failed needs a new one: its
 * address is dead once the server's session ends.
 */
final class PlaybackAttempt {
  enum Play {
    /** Nothing failed: play. */
    RESUME,
    /** Open the same address again, then play. */
    OPEN_AGAIN,
    /** Ask the server for a new conversion; its answer starts the player. */
    CONVERT_AGAIN,
    /** The viewer or the server is still answering; their answer decides. */
    WAIT
  }

  private enum State { OPENED, ASKING, FAILED, CONVERSION_FAILED }

  private State state = State.OPENED;

  /** A new item, or a new player for the same one. */
  void opened() {
    state = State.OPENED;
  }

  /** A first failure is handled; a second one before Play says nothing new. */
  boolean takeFailure() {
    if (state != State.OPENED) return false;
    state = State.FAILED;
    return true;
  }

  /** The panel asks the viewer, or the server decides about a conversion. */
  void asking() {
    state = State.ASKING;
  }

  /** The question ended with no video. */
  void answeredNo() {
    state = State.FAILED;
  }

  void conversionFailed() {
    state = State.CONVERSION_FAILED;
  }

  /** Play was pressed; {@code hasError} says that the player stopped with an error. */
  Play play(boolean hasError) {
    if (state == State.CONVERSION_FAILED) return Play.CONVERT_AGAIN;
    if (!hasError) return Play.RESUME;
    if (state == State.ASKING) return Play.WAIT;
    state = State.OPENED;
    return Play.OPEN_AGAIN;
  }
}

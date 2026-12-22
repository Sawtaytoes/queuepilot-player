package dev.queuepilot.player;

import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.Player;
import java.util.function.BooleanSupplier;

/**
 * The player as the media session shows it to phones, voice, and the system. Their Play goes the
 * same way as the remote's, so it also tries again after a failure.
 */
@androidx.media3.common.util.UnstableApi
final class SessionPlayer extends ForwardingPlayer {
  private final Runnable play;
  private final BooleanSupplier isHeld;

  /** {@code isHeld} says that the player opens by itself soon; see {@link OpenWhenSettled}. */
  SessionPlayer(Player player, Runnable play, BooleanSupplier isHeld) {
    super(player);
    this.play = play;
    this.isHeld = isHeld;
  }

  @Override
  public void play() {
    play.run();
  }

  @Override
  public void setPlayWhenReady(boolean playWhenReady) {
    if (playWhenReady) play.run();
    else super.setPlayWhenReady(false);
  }

  /** A controller prepares a failed player just before it plays; {@link #play} does both. */
  @Override
  public void prepare() {
    if (getPlayerError() == null && !isHeld.getAsBoolean()) super.prepare();
  }
}

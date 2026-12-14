package dev.queuepilot.player;

import android.os.SystemClock;

/**
 * The player's Skip Intro and Skip Credits state inside Plex markers. Drives the Compose skip
 * button in [PlayerOsdBridge] and pulls focus once per marker when the controls are hidden.
 */
@androidx.media3.common.util.UnstableApi
final class PlayerControls {
  private final MainActivity host;

  PlayerControls(MainActivity host) {
    this.host = host;
  }

  MarkerSkip.Marker skipMarker;

  private long skipShownAt;

  boolean isSkipDismissed;

  boolean isControllerVisible;

  private boolean isSkipVisible;

  /**
   * Shows Skip Intro or Skip Credits while the position is inside a Plex marker, and pulls focus
   * to it once per marker. It hides after a few seconds unless the controls are showing, and when
   * playback leaves the marker. Nothing is skipped without the viewer pressing it.
   */
  void updateSkip() {
    if (host.playerOsd == null || host.player == null) return;
    MarkerSkip.Marker marker =
        MarkerSkip.active(
            host.playingMarkers,
            host.player.getCurrentPosition(),
            host.sectionFloor,
            host.sectionEnd);
    long now = SystemClock.elapsedRealtime();
    if (marker == null) {
      skipMarker = null;
      isSkipDismissed = false;
      if (isSkipVisible) hideSkip();
      return;
    }
    if (!marker.equals(skipMarker)) {
      skipMarker = marker;
      isSkipDismissed = false;
      showSkip(marker, true);
    } else if (isSkipVisible && !isControllerVisible && now - skipShownAt >= MarkerSkip.VISIBLE_MS) {
      isSkipDismissed = true;
      hideSkip();
    } else if (!isSkipVisible && isSkipDismissed && isControllerVisible) {
      showSkip(marker, false);
    }
  }

  void onOsdVisibilityChanged(boolean visible) {
    isControllerVisible = visible;
    updateSkip();
  }

  void dismissSkip() {
    if (!isSkipVisible) return;
    isSkipDismissed = true;
    hideSkip();
  }

  private void showSkip(MarkerSkip.Marker marker, boolean isFocusPulled) {
    isSkipVisible = true;
    skipShownAt = SystemClock.elapsedRealtime();
    if (host.playerOsd != null) host.playerOsd.setSkipMarker(MarkerSkip.label(marker), isFocusPulled);
  }

  private void hideSkip() {
    isSkipVisible = false;
    if (host.playerOsd != null) host.playerOsd.setSkipMarker(null, false);
  }

  void skipMarker() {
    if (host.player == null || skipMarker == null) return;
    long target =
        MarkerSkip.target(
            skipMarker, host.playerScreen.playingDuration(), host.sectionFloor, host.sectionEnd);
    hideSkip();
    skipMarker = null;
    host.player.seekTo(target);
  }

  void reset() {
    skipMarker = null;
    isSkipDismissed = false;
    isControllerVisible = false;
    isSkipVisible = false;
  }
}

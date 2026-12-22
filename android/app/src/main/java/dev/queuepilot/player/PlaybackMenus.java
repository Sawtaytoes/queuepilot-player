package dev.queuepilot.player;

import android.view.View;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.DefaultTrackNameProvider;
import androidx.media3.ui.SubtitleView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's track, speed, video, chapter, frame-rate, and caption helpers. Supplies data and
 * selection handlers for [PlayerPopover] while saving audio and subtitle choices to Plex.
 */
@androidx.media3.common.util.UnstableApi
final class PlaybackMenus {
  private static final float[] SPEEDS = {.5f, .75f, 1f, 1.25f, 1.5f, 2f};
  private static final String[] SPEED_LABELS = {
    "0.5×", "0.75×", "Normal · 1×", "1.25×", "1.5×", "2×"
  };

  private final MainActivity host;

  PlaybackMenus(MainActivity host) {
    this.host = host;
  }

  TvPanel.Builder playbackPanel(TvPanel.Builder builder, View anchor) {
    return builder.setAnchor(
        anchor,
        () -> {
          if (host.playerOsd != null) host.playerOsd.onHostPanelOpened();
        },
        () -> {
          if (host.playerOsd != null) host.playerOsd.onHostPanelClosed();
        });
  }

  List<PopoverChoice> speedChoices() {
    List<PopoverChoice> list = new ArrayList<>();
    float current = host.player == null ? 1f : host.player.getPlaybackParameters().speed;
    for (int i = 0; i < SPEEDS.length; i++) {
      boolean isSelected = Math.abs(current - SPEEDS[i]) < .001f;
      list.add(new PopoverChoice("speed-" + i, SPEED_LABELS[i], "", isSelected, false));
    }
    return list;
  }

  void selectSpeedChoice(int index) {
    if (host.player == null || index < 0 || index >= SPEEDS.length) return;
    host.player.setPlaybackSpeed(SPEEDS[index]);
  }

  List<PopoverChoice> videoChoices() {
    List<PopoverChoice> list = new ArrayList<>();
    if (host.player != null) {
      Tracks tracks = host.player.getCurrentTracks();
      DefaultTrackNameProvider names = new DefaultTrackNameProvider(host.getResources());
      int count = 0;
      for (Tracks.Group group : tracks.getGroups()) {
        if (group.getType() != C.TRACK_TYPE_VIDEO) continue;
        for (int i = 0; i < group.length; i++) {
          if (!group.isTrackSupported(i, true)) continue;
          Format f = group.getTrackFormat(i);
          String detail = StreamFacts.INSTANCE.formatRate(f.averageBitrate > 0 ? f.averageBitrate : f.peakBitrate);
          list.add(new PopoverChoice("video-" + count++, names.getTrackName(f), detail, group.isTrackSelected(i), false));
        }
      }
    }
    boolean matched = PlaybackSettings.isFrameRateMatched(host.prefs());
    list.add(
        new PopoverChoice(
            "match-frame-rate",
            "Match frame rate",
            matched ? "On" : "Off",
            matched,
            true));
    list.add(new PopoverChoice("playback-settings", "Playback settings…", "", false, true));
    return list;
  }

  void selectVideoChoice(int index) {
    if (host.player == null) return;
    List<TrackSelectionOverride> overrides = new ArrayList<>();
    for (Tracks.Group group : host.player.getCurrentTracks().getGroups()) {
      if (group.getType() != C.TRACK_TYPE_VIDEO) continue;
      for (int i = 0; i < group.length; i++) {
        if (group.isTrackSupported(i, true))
          overrides.add(new TrackSelectionOverride(group.getMediaTrackGroup(), i));
      }
    }
    if (index >= 0 && index < overrides.size()) {
      TrackSelectionParameters params =
          host.player
              .getTrackSelectionParameters()
              .buildUpon()
              .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
              .setOverrideForType(overrides.get(index))
              .build();
      host.player.setTrackSelectionParameters(params);
      return;
    }
    int action = index - overrides.size();
    if (action == 0) {
      boolean next = !PlaybackSettings.isFrameRateMatched(host.prefs());
      host.prefs().edit().putBoolean(FrameRateMatch.PREFERENCE_KEY, next).apply();
      host.playerScreen.matchFrameRate();
    } else if (action == 1) {
      playbackSettings().show();
    }
  }

  private record TrackEntry(
      String title, String detail, TrackSelectionOverride override, Tracks.Group group, int index) {}

  private List<TrackEntry> buildTracks(int type) {
    List<TrackEntry> entries = new ArrayList<>();
    if (host.player == null) return entries;
    boolean text = type == C.TRACK_TYPE_TEXT;
    entries.add(new TrackEntry(text ? "Off" : "Automatic", "", null, null, -1));
    DefaultTrackNameProvider names = new DefaultTrackNameProvider(host.getResources());
    Tracks tracks = host.player.getCurrentTracks();
    for (Tracks.Group group : tracks.getGroups()) {
      if (group.getType() != type) continue;
      for (int i = 0; i < group.length; i++) {
        if (!group.isTrackSupported(i, true)) continue;
        Format format = group.getTrackFormat(i);
        String name = names.getTrackName(format);
        if (format.label != null && !name.contains(format.label)) name += " · " + format.label;
        PlexTracks.Stream plex =
            host.playbackTracks == null
                ? null
                : host.playbackTracks.streamFor(tracks, type, group, i);
        String detail = trackDetail(type, format, plex);
        entries.add(
            new TrackEntry(
                name,
                detail,
                new TrackSelectionOverride(group.getMediaTrackGroup(), i),
                group,
                i));
      }
    }
    // Containers do not always expose track titles; never show indistinguishable rows.
    Map<String, Integer> counts = new HashMap<>();
    for (TrackEntry entry : entries) counts.merge(entry.title(), 1, Integer::sum);
    for (int i = 1; i < entries.size(); i++) {
      TrackEntry e = entries.get(i);
      if (counts.get(e.title()) > 1)
        entries.set(i, new TrackEntry(e.title() + " · Track " + i, e.detail(), e.override(), e.group(), e.index()));
    }
    return entries;
  }

  private static String trackDetail(int type, Format f, PlexTracks.Stream plex) {
    if (type == C.TRACK_TYPE_TEXT) {
      return StreamFacts.INSTANCE.subtitleCodec(
          f.sampleMimeType == null ? "" : f.sampleMimeType, plex == null ? "" : plex.codec());
    }
    String codec =
        StreamFacts.INSTANCE.audioCodec(
            f.sampleMimeType == null ? "" : f.sampleMimeType,
            f.codecs == null ? "" : f.codecs,
            plex == null ? "" : plex.codec(),
            plex == null ? "" : plex.extendedDisplayTitle());
    int ch = f.channelCount > 0 ? f.channelCount : (plex == null ? 0 : plex.channels());
    String channels = StreamFacts.INSTANCE.channelsLabel(ch);
    long bps =
        StreamFacts.INSTANCE.resolveTrackBps(
            -1L,
            0,
            plex == null ? 0L : plex.bitrateKbps(),
            f.averageBitrate,
            f.peakBitrate,
            10);
    String rate = StreamFacts.INSTANCE.formatRate(bps);
    List<String> parts = new ArrayList<>();
    if (!codec.isEmpty()) parts.add(codec);
    if (!channels.isEmpty()) parts.add(channels);
    if (!rate.isEmpty()) parts.add(rate);
    return String.join(" · ", parts);
  }

  List<PopoverChoice> trackChoices(int type) {
    List<PopoverChoice> choices = new ArrayList<>();
    if (host.player == null) return choices;
    boolean text = type == C.TRACK_TYPE_TEXT;
    List<TrackEntry> entries = buildTracks(type);
    boolean disabled = host.player.getTrackSelectionParameters().disabledTrackTypes.contains(type);
    boolean automatic =
        !text
            && host.player.getTrackSelectionParameters().overrides.values().stream()
                .noneMatch(override -> override.getType() == type);
    int selected = 0;
    for (int i = 1; i < entries.size(); i++) {
      TrackEntry e = entries.get(i);
      if (!disabled && !automatic && e.group().isTrackSelected(e.index())) selected = i;
    }
    for (int i = 0; i < entries.size(); i++) {
      TrackEntry e = entries.get(i);
      choices.add(new PopoverChoice("track-" + type + "-" + i, e.title(), e.detail(), i == selected, false));
    }
    if (text) choices.add(new PopoverChoice("subtitle-style", "Subtitle style…", "", false, true));
    return choices;
  }

  void selectTrackChoice(int type, int index) {
    if (host.player == null) return;
    boolean text = type == C.TRACK_TYPE_TEXT;
    List<TrackEntry> entries = buildTracks(type);
    if (text && index == entries.size()) {
      playbackSettings().show();
      return;
    }
    if (index < 0 || index >= entries.size()) return;
    boolean disabled = host.player.getTrackSelectionParameters().disabledTrackTypes.contains(type);
    boolean automatic =
        !text
            && host.player.getTrackSelectionParameters().overrides.values().stream()
                .noneMatch(override -> override.getType() == type);
    int selectedRow = 0;
    for (int i = 1; i < entries.size(); i++) {
      TrackEntry e = entries.get(i);
      if (!disabled && !automatic && e.group().isTrackSelected(e.index())) selectedRow = i;
    }
    TrackSelectionParameters.Builder parameters =
        host.player
            .getTrackSelectionParameters()
            .buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, text && index == 0);
    if (index > 0) parameters.setOverrideForType(entries.get(index).override());
    host.player.setTrackSelectionParameters(parameters.build());
    // Confirming the row that is already playing changes nothing to save.
    if (index != selectedRow)
      saveTrackChoice(type, entries.get(index).group(), entries.get(index).index());
  }

  PlaybackSettings playbackSettings() {
    return new PlaybackSettings(host, host.prefs(), host::panel, host.playerScreen::matchFrameRate, () -> {});
  }

  List<Chapters.Chapter> playingChapters() {
    return host.playingEntry == null
        ? List.of()
        : Chapters.fromJson(host.playingEntry.facts().optJSONArray("chapters"));
  }

  /** Asks for the display mode of the playing video; returns it, or 0 for the TV's own. */
  int requestFrameRate() {
    return DisplayModeSwitch.apply(
        host.getWindow(),
        PlaybackSettings.isFrameRateMatched(host.prefs()),
        host.playbackTracks == null ? 0 : host.playbackTracks.frameRate(),
        host.player.getCurrentTracks());
  }

  /** Text subtitles follow Android's caption settings; ASS keeps its own styles. */
  void applyCaptionStyle() {
    SubtitleView subtitles =
        host.playerView == null ? null : host.playerView.getSubtitleView();
    if (subtitles == null) return;
    subtitles.setUserDefaultStyle();
    subtitles.setUserDefaultTextSize();
  }

  /** The chosen profile's plex.tv language settings, or null. Call off the main thread. */
  PlexTracks.Languages chosenLanguages() throws Exception {
    String proof = host.profileProof();
    PlexTracks.Languages known = host.accountLanguages.get(proof);
    if (known != null) return known;
    PlexTracks.Languages read = PlexTracks.Languages.fromUser(host.auth.user(proof));
    host.accountLanguages.put(proof, read);
    return read;
  }

  /** Saves a track the viewer chose to Plex, for the profile that is playing the item. */
  private void saveTrackChoice(int type, Tracks.Group group, int index) {
    PlaybackTracks known = host.playbackTracks;
    if (host.player == null || known == null || !known.hasStreams() || host.playingEntry == null)
      return;
    boolean isText = type == C.TRACK_TYPE_TEXT;
    if (group == null && !isText) return; // Automatic audio is not a choice to save.
    long streamId =
        group == null ? 0 : known.streamId(host.player.getCurrentTracks(), type, group, index);
    String origin = host.playingOrigin, secret = host.playingToken;
    String partId = host.playingEntry.facts().optString("partId");
    host.progressNetwork.execute(
        () ->
            PlaybackTracks.save(
                origin,
                secret,
                partId,
                isText ? PlexTracks.SUBTITLE : PlexTracks.AUDIO,
                streamId));
  }
}

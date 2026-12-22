package dev.queuepilot.player;

import static org.junit.Assert.*;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ForwardingExtractorOutput;
import androidx.media3.extractor.ForwardingTrackOutput;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.TrackOutput;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

@androidx.media3.common.util.UnstableApi
public class DolbyVisionBaseTest {
  private static final List<byte[]> HEVC_SETUP = List.of(new byte[] {1, 2, 3});

  private static Format dolbyVision(String codecs) {
    return new Format.Builder()
        .setId("1")
        .setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION)
        .setCodecs(codecs)
        .setWidth(3840)
        .setHeight(2160)
        .setInitializationData(HEVC_SETUP)
        .build();
  }

  @Test
  public void profile7PlaysAsTheHevcInside() {
    for (String codecs : List.of("dvhe.07.06", "dvh1.07.06")) {
      Format base = DolbyVisionBase.base(dolbyVision(codecs));
      assertEquals(MimeTypes.VIDEO_H265, base.sampleMimeType);
      assertNull("the string names Dolby Vision only", base.codecs);
      assertEquals(HEVC_SETUP, base.initializationData);
      assertEquals(3840, base.width);
      assertEquals("1", base.id);
    }
  }

  @Test
  public void everythingElseStays() {
    // Profile 5 has no picture that HEVC alone shows right; Media3 itself handles 8 and later.
    for (String codecs : List.of("dvhe.05.06", "dvhe.08.06", "dav1.10.06")) {
      Format format = dolbyVision(codecs);
      assertSame(format, DolbyVisionBase.base(format));
    }
    Format hevc = new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).build();
    assertSame(hevc, DolbyVisionBase.base(hevc));
    Format unnamed = dolbyVision(null);
    assertSame(unnamed, DolbyVisionBase.base(unnamed));
  }

  @Test
  public void thePlayerIsToldOfTheHevcTrack() {
    List<Format> formats = new ArrayList<>();
    Extractor file =
        new Extractor() {
          @Override
          public boolean sniff(ExtractorInput input) {
            return true;
          }

          @Override
          public void init(ExtractorOutput output) {
            output.track(1, C.TRACK_TYPE_VIDEO).format(dolbyVision("dvhe.07.06"));
          }

          @Override
          public int read(ExtractorInput input, PositionHolder seekPosition) {
            return RESULT_END_OF_INPUT;
          }

          @Override
          public void seek(long position, long timeUs) {}

          @Override
          public void release() {}
        };
    Extractor wrapped = DolbyVisionBase.wrap(() -> new Extractor[] {file}).createExtractors()[0];
    assertSame(file, wrapped.getUnderlyingImplementation());
    TrackOutput track =
        new ForwardingTrackOutput(new PlaybackStatsTapsTest.RecordingOutput()) {
          @Override
          public void format(Format format) {
            formats.add(format);
          }
        };
    wrapped.init(
        new ForwardingExtractorOutput(new PlaybackStatsTapsTest.RecordingOutput()) {
          @Override
          public TrackOutput track(int id, int type) {
            return track;
          }
        });
    assertEquals(1, formats.size());
    assertEquals(MimeTypes.VIDEO_H265, formats.get(0).sampleMimeType);
  }
}

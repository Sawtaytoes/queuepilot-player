package dev.queuepilot.player;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.view.Display;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.ForwardingExtractor;
import androidx.media3.extractor.ForwardingExtractorOutput;
import androidx.media3.extractor.ForwardingTrackOutput;
import androidx.media3.extractor.TrackOutput;
import java.util.List;
import java.util.Map;

/**
 * Plays the HDR10 picture inside a Dolby Vision profile 7 file, the kind on Ultra HD discs, where
 * the TV or its display has no Dolby Vision. That picture is ordinary HEVC, which decoders read
 * past the Dolby Vision additions. Media3 does this itself for profiles 8 and 9 but not for 7, so
 * it would call such a file undecodable. With Dolby Vision at hand the file is left as it is.
 */
@androidx.media3.common.util.UnstableApi
final class DolbyVisionBase {
  private DolbyVisionBase() {}

  /** The extractors, naming profile 7 video as the HEVC it contains when this TV needs that. */
  static ExtractorsFactory wrap(Context context, ExtractorsFactory factory) {
    return hasDolbyVision(context) ? factory : wrap(factory);
  }

  static ExtractorsFactory wrap(ExtractorsFactory factory) {
    return new ExtractorsFactory() {
      @Override
      public Extractor[] createExtractors() {
        return wrap(factory.createExtractors());
      }

      @Override
      public Extractor[] createExtractors(Uri uri, Map<String, List<String>> headers) {
        return wrap(factory.createExtractors(uri, headers));
      }

      private Extractor[] wrap(Extractor[] extractors) {
        for (int index = 0; index < extractors.length; index++)
          extractors[index] = new BaseExtractor(extractors[index]);
        return extractors;
      }
    };
  }

  /** The format to decode: profile 7 becomes its HEVC base, anything else stays. */
  static Format base(Format format) {
    if (!MimeTypes.VIDEO_DOLBY_VISION.equals(format.sampleMimeType)
        || format.codecs == null
        || !(format.codecs.startsWith("dvhe.07") || format.codecs.startsWith("dvh1.07")))
      return format;
    // The codec string only describes Dolby Vision; the HEVC setup data stays in the format.
    return format.buildUpon().setSampleMimeType(MimeTypes.VIDEO_H265).setCodecs(null).build();
  }

  private static boolean hasDolbyVision(Context context) {
    try {
      return isShown(context)
          && !MediaCodecUtil.getDecoderInfos(MimeTypes.VIDEO_DOLBY_VISION, false, false).isEmpty();
    } catch (MediaCodecUtil.DecoderQueryException unknown) {
      return true; // The player asks again and reports it.
    }
  }

  private static boolean isShown(Context context) {
    Display display =
        context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
    if (display == null || !display.isHdr() || display.getHdrCapabilities() == null) return false;
    for (int type : display.getHdrCapabilities().getSupportedHdrTypes())
      if (type == Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION) return true;
    return false;
  }

  private static final class BaseExtractor extends ForwardingExtractor {
    BaseExtractor(Extractor delegate) {
      super(delegate);
    }

    @Override
    public void init(ExtractorOutput output) {
      super.init(
          new ForwardingExtractorOutput(output) {
            @Override
            public TrackOutput track(int id, int type) {
              return new ForwardingTrackOutput(super.track(id, type)) {
                @Override
                public void format(Format format) {
                  super.format(base(format));
                }
              };
            }
          });
    }
  }
}

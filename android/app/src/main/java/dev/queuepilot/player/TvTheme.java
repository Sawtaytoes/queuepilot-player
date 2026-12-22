package dev.queuepilot.player;

import android.content.Context;
import android.graphics.Typeface;

/**
 * Every color, radius, focus and surface value in the TV interface, and its typeface. This is
 * the only file that holds a color literal; {@code tools/theme_check.py} enforces that.
 *
 * <p>The look is the QueuePilot web app's own theme with a lime accent: Charcuterie's {@code
 * daylight} variant in the dark scheme ({@code resolveTokens({scheme: "dark", variant:
 * "daylight"})}, tokens source at Charcuterie {@code 33891c2}), with the {@code intent.accent}
 * roles replaced by the library's categorical family 4, Lime. Each constant names the token it
 * copies. Charcuterie emits CSS and JSON, not Android resources, so these values are copied by
 * hand; regenerate them from the library when its tokens change.
 */
final class TvTheme {
  private TvTheme() {}

  // Surfaces.
  /** {@code surface.base}: the page, and the collapsed rail (the web app's rail is the page). */
  static final int SURFACE_BASE = 0xff131822;
  /** {@code surface.raised}: cards, queue rows, and image placeholders behind artwork. */
  static final int SURFACE_RAISED = 0xff1d2430;
  /** {@code surface.sunken}: wells behind artwork before it loads. */
  static final int SURFACE_SUNKEN = 0xff0b0f16;
  /** {@code surface.overlay}: side panels and dialogs. */
  static final int SURFACE_OVERLAY = 0xff252d3b;
  /** {@code surface.inverse}: focused pills and crisp inverse buttons over media. */
  static final int SURFACE_INVERSE = 0xfff5f7fa;

  // Text and icons.
  /** {@code content.primary}. */
  static final int CONTENT_PRIMARY = 0xffedf0f5;
  /** {@code content.secondary}: supporting text. */
  static final int CONTENT_SECONDARY = 0xffa9b2c1;
  /** {@code content.muted}: inactive rail entries (Charcuterie 1.11.0). */
  static final int CONTENT_MUTED = 0xff99a1b0;
  /** {@code content.disabled}: disabled labels and subtle dividers. */
  static final int CONTENT_DISABLED = 0xff5b6474;

  // Borders.
  /** {@code border.subtle}: the resting edge of a card. */
  static final int BORDER_SUBTLE = 0xff212936;
  /** {@code border.default}: panel edges and progress tracks. */
  static final int BORDER_DEFAULT = 0xff2e3745;
  /** {@code border.strong}: emphasized borders and active tracks. */
  static final int BORDER_STRONG = 0xff737d8e;

  // Neutral intent: secondary buttons, chips, and the rail's current page.
  /** {@code intent.neutral.surface}. */
  static final int NEUTRAL_SURFACE = 0xff222a37;
  /** {@code intent.neutral.surfaceHover}. */
  static final int NEUTRAL_SURFACE_HOVER = 0xff2b3442;
  /** {@code intent.neutral.border}. */
  static final int NEUTRAL_BORDER = 0xff374152;
  /** {@code intent.neutral.content}. */
  static final int NEUTRAL_CONTENT = 0xffb7c0ce;

  // Accent: categorical.4 (Lime), in place of the daylight indigo intent.accent.
  /** {@code categorical.4.solid}: primary buttons and progress fill behind dark ink. */
  static final int ACCENT_SOLID = 0xff73a40a;
  /** {@code categorical.4.solidHover}: focused primary button fill. */
  static final int ACCENT_SOLID_HOVER = 0xff82b429;
  /** {@code categorical.4.content}: accent text, icons, and progress. */
  static final int ACCENT_CONTENT = 0xffa3cf68;
  /** {@code categorical.4.onSolid}: text and icons on {@link #ACCENT_SOLID}. */
  static final int ACCENT_ON_SOLID = 0xff0c1204;
  /** {@code categorical.4.surface}: a tinted card, such as the queue to resume. */
  static final int ACCENT_SURFACE = 0xff1f2910;
  /** {@code categorical.4.surfaceHover}. */
  static final int ACCENT_SURFACE_HOVER = 0xff2a3719;
  /** {@code categorical.4.border}. */
  static final int ACCENT_BORDER = 0xff5b7a2d;
  /** {@code categorical.4.content} at 35%: soft glow for the Now line and timeline knob. */
  static final int ACCENT_GLOW = 0x59a3cf68;
  /** Audio bitrate sparkline stroke in the player Info panel ({@code categorical.7.content}). */
  static final int AUDIO_SPARKLINE = 0xff7bc8ff;

  // Brand: the QueuePilot mark, the same two-tone tile as the web app's icon. Only the logo
  // (tools/brand-art.mjs) uses these; no control or text does.
  /** The mark's amber tile, and the launcher icon's background. */
  static final int BRAND_TILE = 0xffd97706;
  /** The mark's three queue lines. */
  static final int BRAND_LINES = 0xfffde68a;

  // Danger: Charcuterie's intent.danger in the same scheme and variant (tokens at Charcuterie
  // db44bcd). Compose's error roles use them; no View screen draws an error color yet.
  /** {@code intent.danger.solid}. */
  static final int DANGER_SOLID = 0xffbe3241;
  /** {@code intent.danger.onSolid}: text and icons on {@link #DANGER_SOLID}. */
  static final int DANGER_ON_SOLID = 0xffffffff;
  /** {@code intent.danger.surface}. */
  static final int DANGER_SURFACE = 0xff351920;
  /** {@code intent.danger.content}. */
  static final int DANGER_CONTENT = 0xfff79399;

  // Warning: Charcuterie's intent.warning in the same scheme and variant (@charcuterie/tokens
  // 1.10.2, resolveTokens({scheme: "dark", variant: "daylight"})). The guide's bedtime flag,
  // its notches, and "Runs past bedtime" use it.
  /** {@code intent.warning.solid}: the bedtime flag and the notches on a row. */
  static final int WARNING_SOLID = 0xffd29b2b;
  /** {@code intent.warning.onSolid}: text and icons on {@link #WARNING_SOLID}. */
  static final int WARNING_ON_SOLID = 0xff1b1305;
  /** {@code intent.warning.content}: warning words on the page, as "Runs past bedtime". */
  static final int WARNING_CONTENT = 0xffecc673;

  // Focus.
  /**
   * {@code categorical.4.content} as the focus ring, the proposed {@code tv} density's ring. The
   * daylight {@code focus.ring} is indigo and disappears against a lime button.
   */
  static final int FOCUS_RING = ACCENT_CONTENT;
  /** The proposed {@code tv} density's {@code focusRing.width}, 3 px, as dp. */
  static final int FOCUS_RING_WIDTH = 3;
  /**
   * How far a poster card's text sits in from the card's edge. Art fills the card to the 3 dp
   * focus ring, but text needs clear space, or the ring touches the first letters.
   */
  static final int CARD_TEXT_INSET = 11;
  /**
   * {@code elevation.medium} ({@code 0 4px 14px}) as a View elevation for the focused card. The
   * look's 4% lift is not applied: a scaled View is clipped by its row at the screen edge.
   */
  static final int FOCUS_ELEVATION = 4;

  /** {@code elevation.high} ({@code 0 16px 40px}) as a View elevation for the open rail. */
  static final int RAIL_ELEVATION = 16;
  /** {@code scrim}, {@code rgb(6 9 16 / 0.66)}: over the content while the rail is open. */
  static final int SCRIM = 0xa8060910;

  // Radii, in dp ({@code radius.*}; the TV layout keeps the px values as dp).
  /** {@code radius.none}: posters and stills are square. */
  static final int RADIUS_NONE = 0;
  /** {@code radius.sm}: badges and small chips. */
  static final int RADIUS_SM = 4;
  /** {@code radius.md}: buttons, rail entries, and chips. */
  static final int RADIUS_MD = 8;
  /** {@code radius.lg}: cards and rows. */
  static final int RADIUS_LG = 10;
  /** {@code radius.xl}: panels and large cards. */
  static final int RADIUS_XL = 14;
  /** {@code radius.full}, for a circle at any size Charcuterie has. */
  static final int RADIUS_FULL = 9999;

  // Translucent surfaces. Charcuterie has no translucent surface token except the scrim, so
  // these are the named surface at a stated opacity.
  /** {@code surface.base} at 82%: the debug playback-stats readout over video. */
  static final int PLAYER_BAR = 0xd0131822;
  /** {@code surface.base} at 80%: a position number over artwork. */
  static final int ART_LABEL = 0xcc131822;
  /** {@code surface.sunken} at 92%: opaque edge of top and bottom gradients over video. */
  static final int OSD_SCRIM = 0xeb0b0f16;
  /** {@code surface.sunken} at 0%: transparent edge of gradients over video. */
  static final int OSD_SCRIM_CLEAR = 0x000b0f16;
  /** {@code surface.base} at 94%: anchored player pickers and info card. */
  static final int OSD_PANEL = 0xf0131822;
  /** {@code content.primary} at 12%: translucent resting chip over video. */
  static final int OSD_CHIP = 0x1fedf0f5;
  /** {@code content.primary} at 16%: translucent chip border over video. */
  static final int OSD_CHIP_BORDER = 0x29edf0f5;
  /** {@code content.primary} at 25%: unplayed timeline track over video. */
  static final int TRACK_REST = 0x40edf0f5;
  /** {@code content.primary} at 45%: buffered timeline range over video. */
  static final int TRACK_BUFFERED = 0x73edf0f5;
  /** {@code surface.raised} at 40%: a focused Media3 control. */
  static final int CONTROL_FOCUSED = 0x661d2430;
  /** {@code surface.raised} at 53%: a pressed Media3 control. */
  static final int CONTROL_PRESSED = 0x881d2430;

  /**
   * Library chips in All Movies and Shows: Charcuterie's categorical hues 1, 2, 3, 5, 6, 7, 8, 9
   * and 10 in the daylight dark scheme (Red, Orange, Amber, Green, Teal, Blue, Indigo, Purple,
   * Pink). Lime, hue 4, is left out: it is the accent and the focus ring. Index i of each array is
   * one hue: {@code categorical.<n>.content} for the text, {@code .surface} for the fill, {@code
   * .border} for the edge.
   */
  static final int[] CHIP_CONTENT = {
    0xffffa5a2, 0xffffaa69, 0xffdfbd45, 0xff57d8a1, 0xff00d5e2, 0xff7bc8ff, 0xffb0bbff,
    0xffdea9ff, 0xffff9fd2
  };

  static final int[] CHIP_SURFACE = {
    0xff381c1b, 0xff361f0e, 0xff2d2508, 0xff0d2c1e, 0xff002b2f, 0xff0e2839, 0xff20233b,
    0xff2d1f35, 0xff351c29
  };

  static final int[] CHIP_BORDER = {
    0xffac5857, 0xffa3612a, 0xff876e06, 0xff168058, 0xff007d85, 0xff2577a9, 0xff626bb2,
    0xff8960a2, 0xffa25881
  };

  /** {@code surface.sunken} at 100%, 60%, and 20%: the page's edge over a title's backdrop. */
  static final int[] PAGE_FADE = {SURFACE_SUNKEN, 0x990b0f16, 0x330b0f16};
  /**
   * {@code surface.sunken} at 100%, 88%, and 60%: the same edge where a title's words run over the
   * picture, so muted text keeps its contrast on a bright one.
   */
  static final int[] PAGE_FADE_BEHIND_TEXT = {SURFACE_SUNKEN, 0xe00b0f16, 0x990b0f16};

  /**
   * A queue's own color on Home and in Watching, by its place among every queue: the hues of
   * {@link #CHIP_CONTENT}, ordered so that neighbors are far apart.
   */
  static final int[] QUEUE_COLORS = {
    CHIP_CONTENT[5], CHIP_CONTENT[2], CHIP_CONTENT[8], CHIP_CONTENT[4], CHIP_CONTENT[1],
    CHIP_CONTENT[7], CHIP_CONTENT[3], CHIP_CONTENT[0], CHIP_CONTENT[6]
  };

  static int queueColor(int index) {
    return QUEUE_COLORS[Math.floorMod(index, QUEUE_COLORS.length)];
  }

  /** Video letterboxing: black, not a theme surface, so bars never tint the picture. */
  static final int VIDEO_BACKDROP = 0xff000000;

  /**
   * The fictional demo catalog's drawn artwork. Picture content, not chrome, so no token
   * applies; it lives here only so every color literal is in one file.
   */
  static final int[] DEMO_ART_BACKGROUNDS = {
    0xff112737, 0xff203233, 0xff252641, 0xff123d3d, 0xff352834
  };

  static final int DEMO_ART_PLANET = 0xff669da5,
      DEMO_ART_RING = 0xffc5e6cc,
      DEMO_ART_TOWER = 0xffb4a063,
      DEMO_ART_TOWER_TOP = 0xfff0e4ae,
      DEMO_ART_CITY = 0xff73748e,
      DEMO_ART_CITY_ALTERNATE = 0xff43827e;

  // Type: Charcuterie's font.sans, Outfit (SIL OFL 1.1, tools/fonts/OFL.txt), bundled as the
  // variable font with named weights in res/font/outfit.xml.
  /** {@code fontWeight.normal}. */
  static final int WEIGHT_NORMAL = 400;
  /** {@code fontWeight.medium}: supporting labels and buttons. */
  static final int WEIGHT_MEDIUM = 500;
  /** {@code fontWeight.semibold}: headings, card titles, and chips. */
  static final int WEIGHT_SEMIBOLD = 600;
  /** {@code fontWeight.bold}: hero display titles. */
  static final int WEIGHT_BOLD = 700;

  private static Typeface regular, medium, semibold, bold;

  /** Outfit at {@link #WEIGHT_NORMAL}. */
  static Typeface regular(Context context) {
    if (regular == null) regular = Typeface.create(family(context), WEIGHT_NORMAL, false);
    return regular;
  }

  /** Outfit at {@link #WEIGHT_MEDIUM}. */
  static Typeface medium(Context context) {
    if (medium == null) medium = Typeface.create(family(context), WEIGHT_MEDIUM, false);
    return medium;
  }

  /** Outfit at {@link #WEIGHT_SEMIBOLD}. */
  static Typeface semibold(Context context) {
    if (semibold == null) semibold = Typeface.create(family(context), WEIGHT_SEMIBOLD, false);
    return semibold;
  }

  /** Outfit at {@link #WEIGHT_BOLD}. */
  static Typeface bold(Context context) {
    if (bold == null) bold = Typeface.create(family(context), WEIGHT_BOLD, false);
    return bold;
  }

  private static Typeface family(Context context) {
    return context.getResources().getFont(R.font.outfit);
  }
}

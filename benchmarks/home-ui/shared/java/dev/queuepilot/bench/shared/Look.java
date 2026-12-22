package dev.queuepilot.bench.shared;

/** The one screen's measurements, in dp on a 960 x 540 dp display, and its colors. */
public final class Look {
  private Look() {}

  public static final int BACKGROUND = 0xFF0B0F16, RING = 0xFFA3CF68, TEXT = 0xFFF2F4F7, MUTED = 0xFF9AA4B2;
  /** What a poster shows until its picture is decoded. */
  public static final int PLACEHOLDER = 0xFF1B2330;

  public static final int RAIL_WIDTH = 96, RAIL_ITEM = 40, HERO_HEIGHT = 210;
  public static final int BACKDROP_WIDTH = 640, BACKDROP_HEIGHT = 360;
  public static final int ROW_HEIGHT = 320, ROW_LABEL = 28, ROW_TOP = 10, ROW_START = 24;
  public static final int POSTER_WIDTH = 150, POSTER_HEIGHT = 225, RING_WIDTH = 3;
  public static final int CARD_WIDTH = POSTER_WIDTH + 2 * RING_WIDTH, FRAME_HEIGHT = POSTER_HEIGHT + 2 * RING_WIDTH;
  public static final int CARD_GAP = 10, TITLE_GAP = 4, TITLE_LINE = 18, SUBTITLE_LINE = 16;
  public static final int CARD_HEIGHT = FRAME_HEIGHT + TITLE_GAP + TITLE_LINE + SUBTITLE_LINE;
  public static final int FOCUS_MS = 150, SCROLL_MS = 250;
  public static final float FOCUS_SCALE = 1.06f;
  /** Room after the last card and row, so that they can also rest at the pinned place. */
  public static final int ROW_END = 960 - RAIL_WIDTH - ROW_START - CARD_WIDTH;
  public static final int ROWS_END = 540 - HERO_HEIGHT - ROW_HEIGHT;

  public static final int ROWS = 12, COLUMNS = 30, TITLES = 60, BACKDROPS = 20;

  public static int title(int row, int column) {
    return (row * 7 + column) % TITLES;
  }

  public static String poster(int title) {
    return "posters/p" + (title < 10 ? "0" : "") + title + ".jpg";
  }

  public static String backdrop(int title) {
    int index = title % BACKDROPS;
    return "backdrops/b" + (index < 10 ? "0" : "") + index + ".jpg";
  }

  public static String cardId(int row, int column) {
    return "card-" + row + "-" + column;
  }
}

package dev.primordia.core.voyage.talk;

/**
 * Where things stand on the talk screens, in pixels from their frame's corner, so a test can tell that no words run under
 * a button. The frame is never larger than the kit allows ({@code Tidepool.MAX_W}, {@code MAX_H}). Pure.
 */
public final class HailLayout {
    private HailLayout() {}

    /** The frame as drawn, the kit's button, and a line of small text. */
    public static final int W = 400, H = 230, BUTTON_H = 20, LINE = 9;
    /** The speaker's side, the window they stand in, their words, and the topics under those. */
    public static final int TOP = 24, LEFT = 150, STAGE_H = 90, SAY_H = 46, TAB_H = 16;
    /** Where the row of buttons at the bottom starts, and what a topic shows. */
    public static final int FOOT = H - 10 - BUTTON_H, BODY = TOP + SAY_H + 3 + TAB_H + 4;
    public static final int RIGHT_W = W - 24 - LEFT - 10;

    /** What they remember: where its rows start on the left, and how many show at once. */
    public static final int MEMORIES = TOP + STAGE_H + 64, MEMORY_ROWS = 2;

    /** The spice board: a row's height, its columns, the button that buys the local spice, and the line under it. */
    public static final int ROW = 12, NAME_X = 14, HOLD_X = 90, PAYS_X = 116, BUY_W = 56;

    public static int legend(int rows) {
        return BODY + 10 + rows * ROW + 2;
    }

    /** A ship's hail: its frame, the captain's side, and where its buttons start for so many. */
    public static final int SHIP_W = 380, SHIP_H = 186, SHIP_LEFT = 112, SHIP_LINE = 11;
    public static final int SHIP_RIGHT_W = SHIP_W - 24 - SHIP_LEFT - 10, SHIP_BUTTON_W = (SHIP_RIGHT_W - 4) / 2;

    public static int shipButtons(int count) {
        return SHIP_H - 10 - (count + 1) / 2 * (BUTTON_H + 3) + 3;
    }

    /** How many lines of text fit over a ship's buttons, with the gap between its words and what there is to know. */
    public static int shipLines(int buttons) {
        return (shipButtons(buttons) - 2 - 26 - 5) / SHIP_LINE;
    }
}

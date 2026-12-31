package dev.primordia.core.text;

import java.util.function.IntUnaryOperator;

/**
 * Where Minecraft's large words across the middle go, and how large they are, so that they stay on the screen and off the chat. No
 * Minecraft imports; everything in GUI pixels.
 *
 * @param big   how many times its own size the title is drawn
 * @param small the same for the line under it
 * @param wide  how wide that line may be in its own size before it goes on in another
 * @param lines how many lines it takes
 * @param y     the upper edge of the title
 * @param subY  the upper edge of the first line under it
 */
public record TitleFit(int big, int small, int wide, int lines, int y, int subY) {
    /** As Minecraft draws them, then smaller. */
    private static final int[][] SIZES = {{4, 2}, {3, 2}, {3, 1}, {2, 1}};
    /** The most lines under a title at a size that can still go down. */
    public static final int MOST = 2;
    /** A line of the font with the space to the next. */
    public static final int LINE = 10;

    /** How far down the last line reaches. */
    public int bottom() { return lines == 0 ? y + 9 * big : subY + (lines * LINE - 1) * small; }

    /**
     * @param room  how wide both may be
     * @param title how wide the title is in its own size
     * @param under how many lines the text under it takes when a line may be so wide; 0 for no text
     * @param top   what hangs from the top ends here
     * @param floor what they must end above
     */
    public static TitleFit of(int height, int room, int title, IntUnaryOperator under, int top, int floor) {
        TitleFit fit = null;
        for (int[] s : SIZES) {
            int wide = room / s[1], lines = under.applyAsInt(wide), gap = s[0] == 4 ? 14 : 8;
            // Minecraft has the title 40 over the middle; from there it only moves up, and down when it would hang into the top.
            int high = 9 * s[0] + (lines == 0 ? 0 : gap + (lines * LINE - 1) * s[1]);
            int y = Math.max(top, Math.min(height / 2 - 40, floor - high));
            fit = new TitleFit(s[0], s[1], wide, lines, y, y + 9 * s[0] + gap);
            if (title * s[0] <= room && lines <= MOST && y + high <= floor) return fit;
        }
        return fit;
    }
}

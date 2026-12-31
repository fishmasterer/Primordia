package dev.primordia.core.text;

/**
 * Where the chat's lines stand at the bottom left, so that what else is said near them keeps clear of them. No Minecraft imports.
 *
 * @param bottom the lower edge of the newest line
 * @param high   how high one line is
 * @param rights where the words of each line end, the newest first, 0 for one that is no longer shown
 */
public record ChatRows(double bottom, double high, int[] rights) {
    public static final ChatRows NONE = new ChatRows(0, 0, new int[0]);
    /** The space between the chat and what stands over it. */
    public static final int GAP = 3;

    /** The upper edge of the lines that reach as far right as {@code left}, or {@code none} when none does. */
    public double top(double left, double none) {
        for (int i = rights.length - 1; i >= 0; i--) if (rights[i] > left) return bottom - (i + 1) * high;
        return none;
    }

    /** Where a text whose lower edge would be at {@code low}, and that begins at {@code left}, ends instead: over the lines it would cross. */
    public int clear(int low, double left) {
        return (int) Math.min(low, Math.floor(top(left, low + GAP)) - GAP);
    }
}

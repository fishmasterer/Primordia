package dev.primordia.core.anim;

/**
 * Where the look-at label stands: over the head of what is looked at, but always whole on the screen, under what hangs from
 * the top, and above the crosshair. All in the thin style's fine pixels. No Minecraft imports.
 *
 * @param x the label's middle
 * @param y its top
 */
public record LabelSpot(double x, double y) {
    /** Room kept to the sides of the screen, and over the crosshair. */
    public static final double EDGE = 4, CROSSHAIR = 9;
    /** Room kept free over the hearts and the hotbar. */
    public static final double FOOT = 56;

    /**
     * @param headX   where the top of its head is on the screen, or not a number when that is behind the camera
     * @param wide    the label's size
     * @param top     the first free row under what hangs from the top of the screen
     */
    public static LabelSpot over(double headX, double headY, double wide, double high, double w, double h, double top) {
        boolean seen = !Double.isNaN(headX) && !Double.isNaN(headY);
        double least = wide / 2 + EDGE, x = seen ? Math.max(least, Math.min(w - least, headX)) : w / 2;
        if (wide + 2 * EDGE > w) x = w / 2;
        double y = Math.min(seen ? headY - high : top, h / 2 - CROSSHAIR - high);
        return new LabelSpot(x, Math.max(top, y));
    }

    /** The left end of the lines beside it: past its right side, or as near to that as they fit. */
    public static double beside(double right, double wide, double w) {
        return Math.max(EDGE, Math.min(right, w - wide - EDGE));
    }

    /** The top of the lines beside it: level with the crosshair, clear of the label and of the hotbar where there is room. */
    public static double besideTop(double labelBottom, double high, double h) {
        return Math.max(labelBottom, Math.min(h / 2 - high / 2, h - FOOT - high));
    }
}

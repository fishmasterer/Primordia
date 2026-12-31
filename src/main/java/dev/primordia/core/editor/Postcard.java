package dev.primordia.core.editor;

/**
 * A picture of a creature small enough to hand to somebody: the 128 by 128 colours of a map, so it hangs in an item frame and
 * is read as any map is. No Minecraft imports.
 */
public final class Postcard {
    private Postcard() {}

    public static final int SIDE = 128, PIXELS = SIDE * SIDE;
    /** A player makes one at most this often, in ticks. */
    public static final int WAIT = 60 * 20;
    /** The most letters of what is written on it. */
    public static final int LETTERS = 48;

    /** The middle square of a picture, as large as the picture is high (or wide, if that is less). */
    public static int[] square(int[] rgb, int w, int h) {
        int side = Math.min(w, h), x0 = (w - side) / 2, y0 = (h - side) / 2;
        int[] out = new int[side * side];
        for (int y = 0; y < side; y++) System.arraycopy(rgb, (y0 + y) * w + x0, out, y * side, side);
        return Clip.smaller(out, side, side, SIDE, SIDE);
    }

    /**
     * The picture in the colours there are, what a pixel is off by carried on to those beside and under it.
     *
     * @param rgb     {@link #PIXELS} colours, 0xRRGGBB
     * @param palette the colours there are, -1 for a number that is none
     * @return the number in the palette for each
     */
    public static byte[] paint(int[] rgb, int[] palette) {
        double[][] left = new double[3][PIXELS + SIDE + 2];
        byte[] out = new byte[PIXELS];
        for (int i = 0; i < PIXELS; i++) {
            double[] want = new double[3];
            for (int c = 0; c < 3; c++) want[c] = Math.max(0, Math.min(255, (rgb[i] >> 16 - 8 * c & 0xFF) + left[c][i]));
            int best = -1;
            double least = Double.MAX_VALUE;
            for (int p = 0; p < palette.length; p++) {
                if (palette[p] < 0) continue;
                double r = want[0] - (palette[p] >> 16 & 0xFF), g = want[1] - (palette[p] >> 8 & 0xFF), b = want[2] - (palette[p] & 0xFF);
                double off = 0.3 * r * r + 0.59 * g * g + 0.11 * b * b;
                if (off < least) {
                    least = off;
                    best = p;
                }
            }
            out[i] = (byte) best;
            int x = i % SIDE;
            for (int c = 0; c < 3; c++) {
                double off = (want[c] - (palette[best] >> 16 - 8 * c & 0xFF)) * 0.75; // not all of it, or flat colours turn to grain
                if (x < SIDE - 1) left[c][i + 1] += off * 7 / 16;
                if (x > 0) left[c][i + SIDE - 1] += off * 3 / 16;
                left[c][i + SIDE] += off * 5 / 16;
                if (x < SIDE - 1) left[c][i + SIDE + 1] += off / 16;
            }
        }
        return out;
    }

    /** Whether these can be the colours of one: as many as there have to be, and each one of the {@code colours} there are. */
    public static boolean valid(byte[] picture, int colours) {
        if (picture == null || picture.length != PIXELS) return false;
        for (byte b : picture) if ((b & 0xFF) < 4 || (b & 0xFF) >= colours) return false; // the first four are no colour at all
        return true;
    }
}

package dev.primordia.core.look;

/** A plain ARGB image, row-major. Core code paints and reads these; the client uploads them as textures. */
public record Img(int w, int h, int[] argb) {
    public Img(int w, int h) { this(w, h, new int[w * h]); }

    public int get(int x, int y) { return argb[y * w + x]; }

    public void set(int x, int y, int c) { argb[y * w + x] = c; }

    public static int alpha(int c) { return c >>> 24; }

    /** Copies {@code src} into this image with its top-left at (x, y). */
    public void blit(Img src, int x, int y) {
        for (int j = 0; j < src.h; j++) System.arraycopy(src.argb, j * src.w, argb, (y + j) * w + x, src.w);
    }
}

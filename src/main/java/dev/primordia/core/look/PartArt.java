package dev.primordia.core.look;

/**
 * A hand-built part: geometry, a grey texture, a colour mask (red base, green accent, blue detail, black fixed)
 * an optional glow layer whose alpha sets brightness, and optional animation clips. All images share one size.
 */
public record PartArt(String partId, GeoModel geo, Img texture, Img mask, Img glow, PartAnim anim) {
    public PartArt {
        if (anim == null) anim = PartAnim.NONE;
    }

    /** A part with no animation clips. */
    public PartArt(String partId, GeoModel geo, Img texture, Img mask, Img glow) {
        this(partId, geo, texture, mask, glow, PartAnim.NONE);
    }

    /** Mask channel per pixel: 0 base, 1 accent, 2 detail, 3 fixed, -1 clear. */
    public int channel(int x, int y) {
        int m = mask.get(x, y);
        if (Img.alpha(m) == 0) return -1;
        int r = (m >> 16) & 255, g = (m >> 8) & 255, b = m & 255;
        if (r > 127) return 0;
        if (g > 127) return 1;
        if (b > 127) return 2;
        return 3;
    }

    /** This part's sheet in a creature's colours: each grey becomes a step on its channel's ramp. */
    public Img colour(int[][] ramps) {
        Img out = new Img(texture.w(), texture.h());
        for (int y = 0; y < texture.h(); y++) {
            for (int x = 0; x < texture.w(); x++) {
                int t = texture.get(x, y);
                if (Img.alpha(t) < 128) continue;
                int ch = channel(x, y);
                int rgb = ch < 0 || ch == 3 ? t & 0xFFFFFF : ramps[ch][Ramp.step((t >> 16) & 255)];
                out.set(x, y, 0xFF000000 | rgb);
            }
        }
        return out;
    }

    /** The glow layer in the detail colour at full value, premultiplied by its alpha (for additive drawing). */
    public Img glowLayer(int detailRgb) {
        Img out = new Img(texture.w(), texture.h());
        if (glow == null) return out;
        int c = Ramp.glow(detailRgb);
        for (int i = 0; i < out.argb().length; i++) {
            int a = Img.alpha(glow.argb()[i]);
            if (a == 0) continue;
            int r = ((c >> 16) & 255) * a / 255, g = ((c >> 8) & 255) * a / 255, b = (c & 255) * a / 255;
            out.argb()[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        return out;
    }
}

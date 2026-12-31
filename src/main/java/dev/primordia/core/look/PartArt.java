package dev.primordia.core.look;

import java.util.ArrayList;
import java.util.List;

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

    /** The colours an iris may have: an animal's ambers, browns, greens and greys. */
    private static final int[] IRIS = {0xC98F2E, 0xB8742A, 0x7A4A22, 0xD0A038, 0x8C8A3A, 0x6F8794};

    /** The colours of the eyes that are mostly iris (a bone {@code hues}): bright ones too, for they are what is seen of the face. */
    private static final int[] HUES = {0xE09A18, 0x3C9A60, 0x3F88C4, 0xCC4A26, 0x7450B0, 0xDCBE2C, 0x24989A, 0xB43048, 0x8CB02C, 0xC8742A};

    /** A creature's own eye colour: drawn by its seed from those that aren't the colour of its hide. */
    public static int iris(int hide, long seed) { return iris(IRIS, hide, seed); }

    private static int iris(int[] of, int hide, long seed) {
        int from = (int) Math.floorMod(seed ^ seed >>> 17 ^ seed >>> 41, (long) of.length);
        for (int i = 0; i < of.length; i++) {
            int c = of[(from + i) % of.length], r = (c >> 16 & 255) - (hide >> 16 & 255), g = (c >> 8 & 255) - (hide >> 8 & 255), b = (c & 255) - (hide & 255);
            if (r * r + g * g + b * b > 70 * 70) return c;
        }
        return of[from];
    }

    /** Mask channel per pixel: 0 base, 1 accent, 2 detail, 3 fixed, 4 iris (white in the mask), -1 clear. */
    public int channel(int x, int y) {
        int m = mask.get(x, y);
        if (Img.alpha(m) == 0) return -1;
        int r = (m >> 16) & 255, g = (m >> 8) & 255, b = m & 255;
        if (r > 127 && g > 127 && b > 127) return 4;
        if (r > 127) return 0;
        if (g > 127) return 1;
        if (b > 127) return 2;
        return 3;
    }

    /**
     * This part with another grown onto it, drawn in this one's space: one model, one sheet, this one's motion. The other's bones are
     * renamed by {@code prefix}; those whose parent it doesn't have itself hang on this one's bone of that name (a jaw's).
     */
    public PartArt joined(PartArt other, String prefix) {
        int down = texture.h(), w = Math.max(texture.w(), other.texture.w());
        Img tex = new Img(w, down + other.texture.h()), masks = new Img(tex.w(), tex.h()), lit = glow == null ? null : new Img(tex.w(), tex.h());
        tex.blit(texture, 0, 0);
        tex.blit(other.texture, 0, down);
        masks.blit(mask, 0, 0);
        masks.blit(other.mask, 0, down);
        if (lit != null) lit.blit(glow, 0, 0);
        List<GeoModel.Bone> bones = new ArrayList<>(geo.bones());
        for (GeoModel.Bone b : other.geo.bones()) {
            List<GeoModel.Cube> cubes = b.cubes().stream().map(c -> new GeoModel.Cube(c.origin(), c.size(), c.u(), c.v() + down, c.inflate(), c.pivot(), c.rotation(), c.px())).toList();
            String parent = b.parent() == null ? "socket" : other.geo.bone(b.parent()).isEmpty() ? b.parent() : prefix + b.parent();
            GeoModel.Bone now = new GeoModel.Bone(prefix + b.name(), parent, b.pivot(), b.rotation(), cubes,
                    b.held().stream().map(h -> new GeoModel.Corner(other.geo.bone(h.bone()).isEmpty() ? h.bone() : prefix + h.bone(), h.at())).toList());
            int at = 0;
            while (at < bones.size() && !bones.get(at).name().equals(now.name())) at++;
            if (at == bones.size()) bones.add(now);
            else { // both have it, such as the rings of a forearm and its spur: one bone holds the cubes of both
                GeoModel.Bone was = bones.get(at);
                bones.set(at, new GeoModel.Bone(was.name(), was.parent(), was.pivot(), was.rotation(), java.util.stream.Stream.concat(was.cubes().stream(), cubes.stream()).toList()));
            }
        }
        return new PartArt(partId, new GeoModel(tex.w(), tex.h(), List.copyOf(bones), geo.frameU(), geo.frameV()), tex, masks, lit, anim);
    }

    /** This part's sheet in a creature's colours: each grey becomes a step on its channel's ramp. */
    public Img colour(int[][] ramps) {
        return colour(ramps, "solid", 0);
    }

    /**
     * This part's sheet in a creature's colours, with the creature's marking carried over the part's hide: base
     * pixels take the body's stripes, spots or mottling, so legs come out ringed and tails spotted. Mouths and eyes
     * keep their own art. Greys between the five levels become half steps.
     */
    public Img colour(int[][] ramps, String pattern, long seed) {
        boolean carry = !partId.contains("mouth") && !partId.contains("eyes");
        int[] iris = Ramp.of(iris(geo.bone("hues").isPresent() ? HUES : IRIS, ramps[0][Ramp.MID], seed));
        Img out = new Img(texture.w(), texture.h());
        for (int y = 0; y < texture.h(); y++) {
            for (int x = 0; x < texture.w(); x++) {
                int t = texture.get(x, y);
                if (Img.alpha(t) < 128) continue;
                int ch = channel(x, y);
                if (ch == 0 && carry) ch = carried(pattern, seed, x, y);
                int rgb = ch < 0 || ch == 3 ? t & 0xFFFFFF : Ramp.tone(ch == 4 ? iris : ramps[ch], Ramp.toneOf((t >> 16) & 255));
                out.set(x, y, 0xFF000000 | rgb);
            }
        }
        return out;
    }

    /** The channel a base pixel takes under the creature's marking, in sheet space: 0 base, 1 accent, 2 detail. */
    static int carried(String pattern, long seed, int x, int y) {
        switch (pattern == null ? "solid" : pattern) {
            case "stripes" -> {
                if (Math.floorMod(y + (int) (seed & 3), 6) < 2 && Quirks.hash(seed, 51, x / 5, y / 6) > 0.2) return 2;
            }
            case "spots" -> {
                int cx = Math.floorDiv(x, 5), cy = Math.floorDiv(y, 5);
                double h = Quirks.hash(seed, 52, cx, cy);
                int ox = (int) (h * 3), oy = (int) (h * 31 % 3), dx = Math.floorMod(x, 5) - ox, dy = Math.floorMod(y, 5) - oy;
                if (h > 0.35 && dx == 0 && dy == 0) return 2; // single dots: a 2x2 block on a small part reads as an eye
            }
            case "mottled" -> {
                if (Quirks.hash(seed, 53, x / 2, y / 2) > 0.7) return 1;
            }
            default -> { }
        }
        return 0;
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

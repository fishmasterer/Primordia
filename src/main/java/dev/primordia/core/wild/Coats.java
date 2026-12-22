package dev.primordia.core.wild;

import dev.primordia.core.genome.Paint;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The colours creatures of other planets wear: hand-picked sets of a strong, fairly dark hide, a paler belly or bare skin that
 * goes with it, and one bright or very dark colour for marks, kept to a small share of the body. They are never mixed, because a hue picked by arithmetic is what makes a creature
 * look muddy or garish.
 */
public final class Coats {
    private Coats() {}

    public static final List<Paint> ALL = List.of(
            coat(0x3A4060, 0xB8735C, 0xB4C0D0, "calm"),            // midnight, bare rust skin and silver
            coat(0x4B4FA0, 0xA9A4E0, 0xF08A3C, "calm_glow_spots"), // indigo with orange lights
            coat(0xB5651D, 0xF1E3C6, 0x2B2B3A, "calm"),            // rust and cream, marked in soot
            coat(0x3F7F5C, 0xE6DDB8, 0xE8A030, "calm"),            // forest and gold
            coat(0x5A3F78, 0xC9B8DD, 0x6FE3F0, "calm_glow_spots"), // violet with cyan lights
            coat(0xB4502F, 0xF0D2A0, 0x2F6E7A, "calm"),            // brick and teal
            coat(0x6F8448, 0xD8D2A0, 0xC0452E, "calm_gradient"),   // moss, marked in red
            coat(0xD9CDB8, 0xF4EEE0, 0x8A2F4A, "calm"),            // bone and wine
            coat(0x2F6F86, 0xE9D9B0, 0xF0623E, "calm"),            // deep teal and coral
            coat(0x3B3A44, 0x8E8AA0, 0x7FF0C0, "calm_glow_spots"), // charcoal with mint lights
            coat(0xC9A227, 0xF3E6B8, 0x2E6E8E, "calm"),            // gold and blue
            coat(0x8F2F3C, 0xE8B8A0, 0xF2C14E, "calm_gradient"));  // crimson and gold

    /** The coats of the home planet, by the kind of animal a body is: each a hide, a pale belly and one marking, all of them colours an old Earth wore. */
    public static final java.util.Map<String, List<Paint>> HOME = java.util.Map.of(
            "mammal", List.of(
                    coat(0x7A5234, 0xE8D6B0, 0x3A2416, "calm"),    // chestnut, marked in dark brown
                    coat(0xB98A52, 0xF3E7C8, 0x5E3A1E, "calm"),    // tawny and bark
                    coat(0x6E6A66, 0xDCD6CC, 0x2E2B2A, "calm"),    // wolf grey and charcoal
                    coat(0x3B302A, 0xB89F84, 0x17120F, "calm"),    // near black with a tan belly
                    coat(0xA3542A, 0xF1DDB8, 0xF4EEDF, "calm"),    // fox red, marked in white
                    coat(0xD8C9A8, 0xF6F0E0, 0x7A5A3A, "calm")),   // cream, marked in brown
            "reptile", List.of(
                    coat(0x6B7A3A, 0xE2D9A8, 0x3E4424, "calm"),    // olive, marked in dark moss
                    coat(0x4F6B4A, 0xD6DDB0, 0xB5642A, "calm"),    // fern and burnt orange
                    coat(0xB89A5A, 0xF2E8C8, 0x7A4A22, "calm"),    // sand, marked in bark
                    coat(0x3F5560, 0xC9D6CF, 0xA8572E, "calm")),   // river blue-grey and clay
            "bird", List.of(
                    coat(0x8A4B2E, 0xEAD9B8, 0x2B2622, "calm"),    // russet with black
                    coat(0x4A5560, 0xE4E2DA, 0xC98A2E, "calm"),    // slate with ochre
                    coat(0x2C2A2E, 0xEDEAE2, 0xB23A2A, "calm"),    // black and white, a red crown
                    coat(0xA88A52, 0xF0E6C6, 0x3E5A6A, "calm")),   // buff with blue-grey
            "amphibian", List.of(
                    coat(0x2B2A28, 0xE0A22E, 0xE87A1E, "calm"),    // black with orange spots
                    coat(0x5E7A2E, 0xE9E0A0, 0x2A2A24, "calm"),    // leaf green, spotted black
                    coat(0x8A3A22, 0xF0C98A, 0x2A1A14, "calm"),    // brick red, spotted dark
                    coat(0x3A5A78, 0xD8E0D0, 0xE8C83A, "calm")),   // blue with yellow spots
            "insect", List.of(
                    coat(0x2A2420, 0x6A5A48, 0x8A2A1E, "calm"),    // black with a red shell
                    coat(0x6A4420, 0xC9A45A, 0x2E1E12, "calm"),    // amber and dark brown
                    coat(0x24402E, 0x8AA06A, 0x12241A, "calm"),    // deep green
                    coat(0x7A2A1E, 0xD8A070, 0x1E1614, "calm")));  // red, marked in black

    private static Paint coat(int hide, int belly, int marks, String pattern) {
        return new Paint(hide, belly, marks, pattern);
    }

    /** How far from its ground a hide must be to be seen on it: red, green and blue apart, together. */
    static final int SEEN = 130;

    /** A coat for each of a planet's species, no two alike while there are coats to go round, given the ground each lives on. */
    public static List<Paint> deal(long seed, List<Integer> grounds) {
        SplittableRandom r = new SplittableRandom(seed ^ 0x6A09E667F3BCC909L);
        List<Paint> left = new ArrayList<>(ALL), out = new ArrayList<>();
        for (int ground : grounds) {
            if (left.isEmpty()) left.addAll(ALL);
            List<Paint> seen = left.stream().filter(c -> apart(c.base(), ground) >= SEEN).toList();
            Paint p = seen.isEmpty() ? left.stream().max(java.util.Comparator.comparingInt(c -> apart(c.base(), ground))).orElseThrow()
                    : seen.get(r.nextInt(seen.size()));
            left.remove(p);
            out.add(p);
        }
        return out;
    }

    static int apart(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }
}

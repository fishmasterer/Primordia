package dev.primordia.core.wild;

import dev.primordia.core.genome.Paint;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The colours creatures of other planets wear: hand-picked sets of a hide, a paler belly that goes with it, and one
 * colour for hair and small marks. They are never mixed, because a hue picked by arithmetic is what makes a creature
 * look muddy or garish.
 */
public final class Coats {
    private Coats() {}

    public static final List<Paint> ALL = List.of(
            coat(0x5B6E8C, 0xC9D3DD, 0xE8A25C, "calm"),           // slate and apricot
            coat(0x6F8455, 0xD8D9B0, 0x3F4A32, "calm_gradient"),  // moss
            coat(0xB4623F, 0xF0CFA8, 0x4A2E2A, "calm"),           // terracotta
            coat(0xC9A26B, 0xF3E3C2, 0x7A4B32, "calm_gradient"),  // sand
            coat(0x6B4A6E, 0xD9BFD0, 0x7FE0C4, "calm_glow_spots"),// plum with mint lights
            coat(0x3F7F7C, 0xCFE6D6, 0xF28C6B, "calm"),           // teal and coral
            coat(0xD8D2C4, 0xF5F1E8, 0x5A6B8C, "calm"),           // ivory and blue
            coat(0x474A5A, 0x9FA3B4, 0x6FE3F0, "calm_glow_spots"),// charcoal with cyan lights
            coat(0x8F3B36, 0xE3B59A, 0x3A2024, "calm_gradient"),  // oxblood
            coat(0xA9C4D6, 0xEEF5F7, 0x3F5C8A, "calm"),           // ice
            coat(0xC79A3A, 0xF0E0AE, 0x4B3A2A, "calm"),           // ochre
            coat(0x9C8CC0, 0xE6DFF2, 0x4A3F70, "calm"));          // lilac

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

package dev.primordia.core.voyage.mind;

import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;

import java.util.List;

/**
 * Every star's neighbours within an empire's reach ({@link EmpireLand#REACH}), worked out once for a galaxy, so that a
 * turn scores only stars within reach and costs little. Pure.
 */
public final class StarReach {
    private StarReach() {}

    private record Cache(Galaxy g, int[][] near, boolean[] settleable) {}

    private static volatile Cache cache;

    /** The stars within reach of a star, by address, itself left out. */
    public static int[] near(Galaxy g, int star) {
        int[][] n = of(g);
        return star >= 0 && star < n.length ? n[star] : new int[0];
    }

    /** Whether an empire may settle a star: one it may hold, with a planet to live on. */
    public static boolean settleable(Galaxy g, int star) {
        of(g);
        boolean[] s = cache.settleable;
        return star >= 0 && star < s.length && s[star];
    }

    static int[][] of(Galaxy g) {
        Cache c = cache;
        if (c != null && c.g == g) return c.near;
        List<Star> stars = g.stars();
        int[][] near = new int[stars.size()][];
        double reach = EmpireLand.REACH;
        for (int i = 0; i < stars.size(); i++) {
            int[] buf = new int[stars.size()];
            int k = 0;
            for (int j = 0; j < stars.size(); j++) if (i != j && stars.get(i).distance(stars.get(j)) <= reach) buf[k++] = j;
            near[i] = java.util.Arrays.copyOf(buf, k);
        }
        boolean[] settle = new boolean[stars.size()];
        for (int i = 0; i < stars.size(); i++) settle[i] = dev.primordia.core.galaxy.EmpireGen.holdable(g, stars.get(i)) && !stars.get(i).planets().isEmpty();
        cache = new Cache(g, near, settle);
        return near;
    }
}

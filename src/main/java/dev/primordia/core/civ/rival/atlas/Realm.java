package dev.primordia.core.civ.rival.atlas;

import java.util.List;

/** A city's part of a nation's land: a round of {@code reach} blocks about it. Cities with the same {@code nation} share one border. */
public record Realm(int x, int z, int reach, int nation, int colour) {
    /**
     * Which nation's land a place is in: that of the city it lies deepest inside, or null outside them all. Where two
     * nations meet, the border runs between them.
     */
    public static Realm at(List<Realm> realms, double x, double z) {
        Realm best = null;
        double most = 0;
        for (Realm r : realms) {
            if (Math.abs(x - r.x) > r.reach || Math.abs(z - r.z) > r.reach) continue;
            double in = r.reach - Math.hypot(x - r.x, z - r.z);
            if (in > most) {
                most = in;
                best = r;
            }
        }
        return best;
    }
}

package dev.primordia.core.galaxy;

import java.util.List;

/**
 * The space round the heart of the galaxy, which the Gloam hold. As in Spore, a drive throws a ship much less far there,
 * so the way to the Kiln is star by star through their space, however strong the drive. Pure, the same on the map and on
 * the server.
 *
 * @param radius how far out it goes from the centre, in map units
 * @param reach  the furthest any ship hops into it, within it or out of it
 */
public record CoreSpace(double radius, double reach) {
    /**
     * The furthest hop there as a share of the radius, 14 in a galaxy of 300 stars, where they lie close enough for it. It
     * puts two or three of the Gloam's stars between the edge and the centre, whatever the galaxy's size.
     */
    public static final double SHARE = 0.49;
    /** Never less than this, near how far apart the stars lie. */
    public static final double LEAST = 8;

    public boolean holds(Star s) {
        return Math.hypot(s.x(), s.y()) <= radius;
    }

    /** How far a ship that hops {@code reach} elsewhere hops between these two stars. */
    public double reach(Star from, Star to, double reach) {
        return holds(from) || holds(to) ? Math.min(reach, this.reach) : reach;
    }

    /** The space round the centre of a galaxy with these stars. Where they lie too thinly for {@link #SHARE}, hops are as long as it takes to get in, so the centre can always be reached. */
    static CoreSpace of(List<Star> stars, Star centre, double radius) {
        CoreSpace plain = new CoreSpace(radius, Math.max(LEAST, SHARE * radius));
        // The way in whose longest hop is the shortest, from any star outside.
        double[] need = new double[stars.size()];
        boolean[] done = new boolean[stars.size()];
        for (int i = 0; i < need.length; i++) need[i] = plain.holds(stars.get(i)) ? Double.MAX_VALUE : 0;
        while (true) {
            int at = -1;
            for (int i = 0; i < need.length; i++) if (!done[i] && need[i] < Double.MAX_VALUE && (at < 0 || need[i] < need[at])) at = i;
            if (at < 0) return plain;
            Star s = stars.get(at);
            if (s.address() == centre.address()) return new CoreSpace(radius, Math.max(plain.reach, Math.ceil(need[at])));
            done[at] = true;
            for (int i = 0; i < need.length; i++) if (!done[i] && need[i] > 0) need[i] = Math.min(need[i], Math.max(need[at], s.distance(stars.get(i))));
        }
    }
}

package dev.primordia.core.civ.war;

/**
 * A walled city's answer to a ram or a siege tower at its wall: once a night its war wagon comes out of a side gate,
 * crewed by two of its garrison, drives round to the attacker and strikes it. Beaten, it is knocked out, not lost.
 * Points are offsets from the city's centre.
 */
public final class SortieRules {
    private SortieRules() {}

    /** A ram or tower this near the wall ring, outside it, brings the wagon out. */
    public static final int THREAT = 12;
    /** Its crew, taken from the garrison standing in the square or the gateways. */
    public static final int CREW = 2;
    /** It strikes what it touches this often, for this much. */
    public static final int STRIKE_TICKS = 2 * 20;
    public static final double STRIKE = 6, STRIKE_REACH = 0.8;
    /** How far outside the ring it comes out, and how far out it keeps going round a corner. */
    public static final int OUT = 7, ROUND = 9;

    /** Whether something at an offset is outside the ring and near enough to bring the wagon out. */
    public static boolean threat(double dx, double dz, int ring) {
        double out = Math.max(Math.abs(dx), Math.abs(dz)) - ring;
        return out >= 0 && out <= THREAT;
    }

    /** The gate it comes out of: of the two beside the attacked side, the one nearer the attacker. */
    public static SiegeRules.Gate sideGate(double dx, double dz) {
        SiegeRules.Gate at = SiegeRules.gateToward((int) Math.round(dx), (int) Math.round(dz));
        SiegeRules.Gate best = null;
        double bestAlong = -Double.MAX_VALUE;
        for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
            if (g.dx * at.dx + g.dz * at.dz != 0) continue; // the attacked gate itself, and the one behind the city
            double along = g.dx * dx + g.dz * dz;
            if (along > bestAlong) {
                bestAlong = along;
                best = g;
            }
        }
        return best;
    }

    /** Where to drive next from {@code (x, z)} to reach {@code (tx, tz)} without crossing the city: straight there if it can, else the next corner of the shorter way round. */
    public static double[] way(double x, double z, double tx, double tz, int ring) {
        if (clear(x, z, tx, tz, ring)) return new double[]{tx, tz};
        int r = ring + ROUND;
        double[][] corners = {{-r, -r}, {r, -r}, {r, r}, {-r, r}};
        double[] best = {tx, tz};
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            double[] c = corners[i];
            double here = Math.hypot(c[0] - x, c[1] - z);
            if (here < TURNED || !clear(x, z, c[0], c[1], ring)) continue;
            for (int turn = 1; turn <= 3; turn += 2) {
                double far = here;
                int at = i;
                for (int n = 0; n < 3 && !clear(corners[at][0], corners[at][1], tx, tz, ring); n++) {
                    at = (at + turn) % 4;
                    far += 2 * r;
                }
                far += Math.hypot(corners[at][0] - tx, corners[at][1] - tz);
                if (far < least) {
                    least = far;
                    best = c;
                }
            }
        }
        return best.clone();
    }

    /** This near a corner it has turned it, and looks for the next. */
    private static final double TURNED = 2;

    /** Whether the straight line between two points stays off the city, and a little ground round it where they themselves do. */
    static boolean clear(double x, double z, double tx, double tz, int ring) {
        double off = Math.min(ring + 3, Math.min(Math.max(Math.abs(x), Math.abs(z)), Math.max(Math.abs(tx), Math.abs(tz)))) - 1e-6;
        for (int i = 0; i <= 64; i++) {
            double t = i / 64.0;
            if (Math.max(Math.abs(x + (tx - x) * t), Math.abs(z + (tz - z) * t)) < off) return false;
        }
        return true;
    }
}

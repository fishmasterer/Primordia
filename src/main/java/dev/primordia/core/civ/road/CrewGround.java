package dev.primordia.core.civ.road;

/**
 * The ground as whoever drives a vehicle takes it: wheels keep out of water, and a boat keeps to it. What it can't go on is a wall to
 * {@link WayPlan} and {@link Footing#walkable}, so both plan round it. Pure.
 */
public final class CrewGround {
    private CrewGround() {}

    /** Higher than any world, so that no step leads up to it. */
    static final int WALL = 100_000;

    /** What a column is at the height a vehicle is at. */
    public interface Level {
        boolean known(int x, int z);

        /** The height of open water that a boat floating at the vehicle's own height could be on. */
        boolean floats(int x, int z);
    }

    /** For wheels and legs. One that is in the water already may get out of it. */
    public static Footing.Ground land(Footing.Ground g, boolean swims) {
        return new Footing.Ground() {
            @Override
            public int y(int x, int z) {
                int y = g.y(x, z);
                return y != UNKNOWN && !swims && g.wet(x, z) ? WALL : y;
            }

            @Override
            public boolean wet(int x, int z) {
                return swims && g.wet(x, z);
            }

            @Override
            public int up() {
                return g.up();
            }

            @Override
            public boolean bank(int x, int z) {
                return g.bank(x, z);
            }
        };
    }

    /** As a vehicle finds it that rolls over gaps up to {@code wide} blocks: what is no wider, with a rim on both sides, is as high as the lower rim, and dry. */
    public static Footing.Ground spanned(Footing.Ground g, int wide) {
        return new Footing.Ground() {
            /** The height of the rims, or UNKNOWN where there is no gap to roll over. */
            private int rim(int x, int z, int y) {
                for (int k = 0; k < 2; k++) {
                    int dx = 1 - k, dz = k;
                    for (int a = 1; a <= wide; a++) {
                        int one = g.y(x - dx * a, z - dz * a);
                        if (one == UNKNOWN) break;
                        if (one < y + 2) continue;
                        for (int b = 1; a + b - 1 <= wide; b++) {
                            int two = g.y(x + dx * b, z + dz * b);
                            if (two == UNKNOWN) break;
                            if (two >= y + 2 && Math.abs(one - two) <= 1) return Math.min(one, two);
                        }
                        break;
                    }
                }
                return UNKNOWN;
            }

            @Override
            public int y(int x, int z) {
                int y = g.y(x, z), rim = y == UNKNOWN ? UNKNOWN : rim(x, z, y);
                return rim == UNKNOWN ? y : rim;
            }

            @Override
            public boolean wet(int x, int z) {
                return g.wet(x, z) && rim(x, z, g.y(x, z)) == UNKNOWN;
            }

            @Override
            public int up() {
                return g.up();
            }

            @Override
            public boolean bank(int x, int z) {
                return g.bank(x, z);
            }
        };
    }

    /** For a boat that reaches {@code reach} blocks to each side: all of it has to be on the water. */
    public static Footing.Ground sea(Level l, int reach) {
        return new Footing.Ground() {
            @Override
            public int y(int x, int z) {
                if (!l.known(x, z)) return UNKNOWN;
                for (int dx = -reach; dx <= reach; dx++)
                    for (int dz = -reach; dz <= reach; dz++) if (l.known(x + dx, z + dz) && !l.floats(x + dx, z + dz)) return WALL;
                return 0;
            }

            @Override
            public boolean wet(int x, int z) {
                return false;
            }
        };
    }
}

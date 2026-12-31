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

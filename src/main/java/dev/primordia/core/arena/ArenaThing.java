package dev.primordia.core.arena;

/**
 * Something in an arena that the apex, the players and their companions can all use. Its blocks are part of the
 * {@link ArenaPlan}; this says where it is and what it does. Heights are the plan's own, 0 at the arena's floor.
 *
 * @param x     its middle
 * @param y     the height of the part that matters: the log on its ropes, the tip of a stone tooth, the pool's floor
 * @param reach how far from its middle it takes hold of someone, in blocks
 * @param turn  the way it faces or swings, in degrees as the game counts them: 0 is +z, 90 is -x
 * @param from  how many players it takes before it is ready to use. A smaller group finds it spent or shut.
 */
public record ArenaThing(Kind kind, int x, int y, int z, int reach, int turn, int from) {
    public enum Kind {
        /** A spiked log on two ropes: cut one and it swings along {@code turn}. */ LOG,
        /** A plant that shuts on whoever steps in it. */ SNAPJAW,
        /** Ice that is already cracked: the next slam opens it. */ THIN_ICE,
        /** Snow over the edge of a cliff: a roar or a blow brings it down. */ SHELF,
        /** A pillar of ice: cover, until something heavy runs into it. */ PILLAR,
        /** A pool that warms whoever stands in it. */ HOT_POOL,
        /** A stone tooth in the roof: shaken or shot, it falls. */ TOOTH,
        /** A crystal the cave is lit by: struck, it flashes, and then is dark for a while. */ CRYSTAL,
        /** Warm air that carries up whoever steps into it. */ WIND,
        /** The sea: it comes in and goes out over the whole beach. */ TIDE,
        /** A ship's gun: loaded and lit, it fires along {@code turn}. */ CANNON,
        /** A barrel of powder: it rolls when hit, and bursts. */ BARREL,
        /** A mast to climb: cut, it falls along {@code turn}. */ MAST
    }

    /** Whether a group of this many finds it ready. */
    public boolean ready(int players) {
        return players >= from;
    }
}

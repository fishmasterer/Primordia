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
        /** A mast to climb: cut, it falls along {@code turn}. */ MAST,
        /** A stack of rock: whatever charges into it brings it down. */ STACK,
        /** A boulder at the edge of a drop, to be pushed or shaken off. */ BOULDER,
        /** A cart on rails round the rim. */ CART,
        /** Stone laid over the sand: nothing digs up through it. */ STONE_FLOOR,
        /** A gong: its sound drives out whatever is under the sand. */ GONG,
        /** Sand that swallows whoever stands on it. */ QUICKSAND,
        /** A wall of roots, there to be broken through or caught in. */ ROOT_WALL,
        /** A hive on a bough: shot or shaken down, its bees go for whoever is nearest. */ HIVE,
        /** A mushroom that throws up whoever lands on it. */ MUSHROOM,
        /** The root the forest's apex heals from, until it is broken. */ HEART_ROOT,
        /** Wheat high enough to hide in. */ WHEAT,
        /** A scarecrow: shaken, it looks alive. */ SCARECROW,
        /** Sails to ride, and to be hit by. */ WINDMILL,
        /** A round bale: cover, and it rolls. */ BALE,
        /** A lily pad that tips when something heavy lands on it. */ LILY_PAD,
        /** A vent whose bubbles lift, and burn. */ GAS,
        /** A gate that lets the water out. */ DAM,
        /** Grass that burns once. */ DRY_GRASS,
        /** Water to put a fire out in. */ WATERHOLE,
        /** Shade from the noon heat. */ SHADE,
        /** A fin of rock no roll gets through. */ FIN,
        /** Loose stone that slides away downhill, along {@code turn}. */ SCREE,
        /** Boulders held up by logs. */ PEN,
        /** A rope bridge: it can be cut, and it does not hold an apex. */ BRIDGE,
        /** Water that carries whoever swims into it along {@code turn}. */ CURRENT,
        /** A column of bubbles to breathe in. */ AIR,
        /** A clam that shuts on whatever touches it. */ CLAM,
        /** A column that falls when it is rammed. */ COLUMN
    }

    /** Whether a group of this many finds it ready. */
    public boolean ready(int players) {
        return players >= from;
    }
}

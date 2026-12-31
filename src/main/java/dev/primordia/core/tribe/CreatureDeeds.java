package dev.primordia.core.tribe;

/**
 * What a player at the Creature stage did to a people of the young world, and what it is worth when they meet again as a
 * tribe or a town (docs/early-peoples.md, "What is remembered"). Kept for each player and people, never on the people itself.
 */
public final class CreatureDeeds {
    private CreatureDeeds() {}

    /** One robbed cart, or one driven clear of hunters; and the most that all of them together can be worth. */
    public static final int CART = 10, CARTS_MOST = 30;
    /** What a friend or a thief starts with as that tribe's rival, a crate laid at its fire, and the most of all together. */
    public static final int FRIEND = 20, THIEF = -20, CRATE = 10, CAMP_MOST = 20;
    /** Members won over, one a day, before the camp calls you a friend. */
    public static final int FRIENDS = 3;
    /** Days a tribe leaves an old friend's new tribe alone. */
    public static final int LEFT_ALONE = 3;
    /** Blocks within which a member sees who takes from the stores. */
    public static final int SEEN = 6;
    /** Of each kind, meat and greens: what a pack eats in a day. */
    public static final int FOOD = 8, SCRAPS = 3;
    /** A crate's goods. */
    public static final int CRATE_GOODS = dev.primordia.core.civ.rival.TradeRoute.CRATE;
    /** One day in this many, hunters come for a camp or a cart while a creature is by. */
    public static final int HUNTED_ONE_IN = 3;
    /** Hunters give up after this many ticks. */
    public static final int HUNT_TICKS = 20 * 120;

    /** Whether hunters come this day for a people, the same however often it is asked. */
    public static boolean hunted(java.util.UUID people, long day) {
        return new java.util.Random(people.getLeastSignificantBits() * 31 + day * 0x9E3779B97F4A7C15L).nextInt(HUNTED_ONE_IN) == 0;
    }

    /** With one civilization. {@code standing} is what its cities will think of this player's town, and {@code sampled} whether its first cart was robbed. */
    public record Carts(int standing, boolean sampled) {
        public static final Carts NONE = new Carts(0, false);

        public Carts robbed() {
            return new Carts(Math.max(-CARTS_MOST, standing - CART), true);
        }

        public Carts defended() {
            return new Carts(Math.min(CARTS_MOST, standing + CART), sampled);
        }
    }

    /** What a town of several players starts with: all of them together, held to what one could be worth. */
    public static int together(java.util.List<Carts> players) {
        return Math.clamp(players.stream().mapToInt(Carts::standing).sum(), -CARTS_MOST, CARTS_MOST);
    }

    /**
     * With one free tribe.
     *
     * @param friends   members won over
     * @param friendDay the day the last was, -1 for never
     * @param ateDay    the day it last ate at their fire, -1 for never
     * @param thief     seen taking from their stores
     * @param helped    fought their hunters off once
     * @param crate     laid a crate at their fire
     */
    public record Camp(int friends, long friendDay, long ateDay, boolean thief, boolean helped, boolean crate) {
        public static final Camp NONE = new Camp(0, -1, -1, false, false, false);

        public boolean friend() {
            return friends >= FRIENDS;
        }

        public boolean mayBefriend(long today) {
            return !friend() && friendDay != today;
        }

        /** One more won over, once a day. The one that makes you a friend also forgives a theft. */
        public Camp befriended(long today) {
            if (!mayBefriend(today)) return this;
            int n = friends + 1;
            return new Camp(n, today, ateDay, thief && n < FRIENDS, helped, crate);
        }

        /** Struck one of them: whoever was won over is lost again. */
        public Camp struck() {
            return friends == 0 ? this : new Camp(0, friendDay, ateDay, thief, helped, crate);
        }

        public Camp caught() {
            return new Camp(0, friendDay, ateDay, true, helped, crate);
        }

        public boolean mayEat(long today) {
            return friend() && ateDay != today;
        }

        public Camp ate(long today) {
            return new Camp(friends, friendDay, today, thief, helped, crate);
        }

        public Camp helpedOut() {
            return new Camp(friends, friendDay, ateDay, thief, true, crate);
        }

        public Camp gaveCrate() {
            return new Camp(friends, friendDay, ateDay, thief, helped, true);
        }

        /** What it adds to a first impression when the tribe becomes this player's rival. */
        public int start() {
            int n = (friend() ? FRIEND : thief ? THIEF : 0) + (crate ? CRATE : 0);
            return Math.clamp(n, -CAMP_MOST, CAMP_MOST);
        }
    }
}

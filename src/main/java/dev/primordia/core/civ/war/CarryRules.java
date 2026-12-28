package dev.primordia.core.civ.war;

/**
 * How much a party carries, and what too much does to its pace: Mount &amp; Blade II: Bannerlord's sums with its 20 for each man made one Minecraft
 * stack. Weights are exact whole numbers in {@link #STACK}ths of a stack. Pure.
 */
public final class CarryRules {
    private CarryRules() {}

    /** One stack: divisible by every size of stack there is in Minecraft (1, 16, 64), and by 99 at which a data pack may set it. */
    public static final long STACK = 64 * 99;
    /** The stacks that a player, a hero, a fit troop or a riding animal carries, and one with a Hauler's body or a pack animal. */
    public static final int ONE = 1, PACK = 5;
    /** What a full load takes from the pace, and what each whole load above it takes. */
    public static final double FULL = 0.02, OVER = 0.40;
    /** What each animal beyond one for every troop takes from the pace, by its share of the troops, and the most of it. */
    public static final double HERD = 0.30, MOST_HERD = 0.80;
    /** Nothing more is put in from so many times what the party can carry. Ours: Bannerlord has no such limit. */
    public static final int MOST = 2;
    /** However much it carries, a party still goes this fast. Ours. */
    public static final double SLOWEST = 0.2;

    /**
     * Who carries.
     *
     * @param troops fit ones: the hurt and captives carry nothing
     * @param people the player and the heroes with them, without {@code haulers}
     * @param haulers those of them who have a Hauler's body
     * @param mounts animals to ride, and {@code packs} those with a chest
     */
    public record Carriers(int troops, int people, int haulers, int mounts, int packs) {
        public int animals() { return mounts + packs; }
    }

    /** The weight that they can carry; {@code more} is what a talent adds to what haulers and pack animals do. */
    public static long capacity(Carriers c, double more) {
        long plain = (long) ONE * (c.troops + c.people + c.mounts) * STACK;
        return plain + Math.round((long) PACK * (c.haulers + c.packs) * STACK * (1 + Math.max(0, more)));
    }

    /** What so many of an item weigh, that stack to {@code stack}. Rounded up, so that nothing is free. */
    public static long weight(long count, int stack) {
        int size = Math.max(1, stack);
        return Math.ceilDiv(Math.multiplyExact(Math.max(0, count), STACK), (long) size);
    }

    /** How many more of an item fit. */
    public static long room(long load, long capacity, int stack) {
        long left = MOST * capacity - load;
        return left <= 0 ? 0 : left / weight(1, stack);
    }

    /** What is left of a party's pace with this load, 1 being all of it. {@code eased} is what a talent takes off what too much costs. */
    public static double pace(long load, long capacity, double eased) {
        if (load <= 0) return 1;
        if (capacity <= 0) return SLOWEST;
        double share = (double) load / capacity;
        return Math.max(SLOWEST, 1 - FULL * Math.min(1, share) - OVER * Math.max(0, share - 1) * (1 - Math.clamp(eased, 0, 1)));
    }

    /** What is left of it with this many animals to look after. */
    public static double herd(int animals, int troops) {
        int over = animals - Math.max(0, troops);
        return over <= 0 ? 1 : 1 - Math.min(MOST_HERD, HERD * over / Math.max(1, troops));
    }

    /** Whole stacks, as they are shown. */
    public static long stacks(long weight) {
        return Math.ceilDiv(Math.max(0, weight), STACK);
    }
}

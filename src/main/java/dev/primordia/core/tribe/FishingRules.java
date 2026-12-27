package dev.primordia.core.tribe;

/**
 * Fishing (brief T3, Spore's fishing tool): a tribe's Fisher works open water near the camp. A spot is found, not built:
 * any water at least {@link #POOL} by {@link #POOL} and {@link #DEPTH} deep within {@link #REACH} of the Totem. Each spot
 * holds a day's catch that refills at dawn, so a big tribe needs more water or other food. The catch is one number on
 * the server, so two tribes fishing the same water share it, first come.
 *
 * <p>All numbers are invented and checked at the next play-test.
 */
public final class FishingRules {
    private FishingRules() {}

    /** Open water a spot needs: this wide each way, this deep at its centre. */
    public static final int POOL = 3, DEPTH = 2;
    /** How far from the Totem a fisher looks for water. */
    public static final int REACH = 32;
    /** How far a gatherer goes for water, from where it stands (Tribe plan, step 6). */
    public static final int GATHERER_REACH = 24;
    /** Spots are counted in squares of this many blocks, so one pond is one spot whichever bank a fisher stands on. */
    public static final int CELL = 8;
    /** Food points one spot gives in a day, and per catch before skill. */
    public static final int DAY_CATCH = 24, PER_CATCH = 3;
    /** Ticks between catches at skill 1: the same pace as a gatherer fishing while it forages, so a fisher never beats one by much. */
    public static final int CATCH_TICKS = 80;

    /** Most spots a chief may pin for the fishers (brief T3: "the chief can pin up to 3"). */
    public static final int PINS = 3;

    /** Whether two pinned blocks fall in the same spot (same world, same {@link #CELL} square). */
    public static boolean sameSpot(TribeGear.Spot a, TribeGear.Spot b) {
        return a.dim().equals(b.dim()) && Math.floorDiv(a.x(), CELL) == Math.floorDiv(b.x(), CELL)
                && Math.floorDiv(a.z(), CELL) == Math.floorDiv(b.z(), CELL);
    }

    /**
     * Fishers Auto asks for: one per spot with water in reach, at most one per {@link #AUTO_MEMBERS_PER_FISHER}
     * grown members, out of the hands Auto puts on food, always leaving one of those for gathering or hunting. A spot
     * gives {@link #DAY_CATCH} a day, about four members' upkeep, so a fisher per spot is all the water can feed.
     */
    public static int autoFishers(int foodHands, int members, int spots) {
        if (spots <= 0 || foodHands <= 1) return 0;
        return Math.max(0, Math.min(Math.min(spots, members / AUTO_MEMBERS_PER_FISHER), foodHands - 1));
    }

    /** Grown members per fisher Auto spares; below this many no fisher is spared. */
    public static final int AUTO_MEMBERS_PER_FISHER = 5;

    /** The spot a block of water belongs to: its {@link #CELL} square, in its world. */
    public record Spot(String dim, int cx, int cz) {
        public static Spot at(String dim, int x, int z) {
            return new Spot(dim, Math.floorDiv(x, CELL), Math.floorDiv(z, CELL));
        }
    }

    /** What a spot has given on {@code day}. A new day refills it. */
    public record Catch(long day, int taken) {
        public static final Catch FRESH = new Catch(-1, 0);

        /** What is left to catch on {@code today}. */
        public int left(long today) {
            return today != day ? DAY_CATCH : Math.max(0, DAY_CATCH - taken);
        }

        /** Takes up to {@code want} food on {@code today}; the result says how much was had. */
        public Took take(long today, int want) {
            int had = Math.max(0, Math.min(want, left(today)));
            int before = today != day ? 0 : taken;
            return new Took(new Catch(today, before + had), had);
        }
    }

    public record Took(Catch after, int food) {}

    /** Food one catch brings at this skill (at least 1). */
    public static int perCatch(double skill) {
        return Math.max(1, (int) Math.round(PER_CATCH * skill));
    }
}

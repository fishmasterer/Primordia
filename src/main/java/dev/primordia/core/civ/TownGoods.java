package dev.primordia.core.civ;

import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;

import java.util.Map;

/**
 * The Town Chest's rules: which goods it makes, how many a day, and the town's stores of them.
 *
 * <p>A Town Chest turns vanilla items into stockpile goods, so there is no MineColonies-style request chasing
 * (civilization-stage-research.md section 5). Food goes into the tribe's food store, which citizens already eat from,
 * and uses the tribe's own daily intake cap ({@code TribeRules.dailyIntakeCap}); this class covers the two goods a
 * town adds, materials and wealth.
 *
 * <p>The daily cap is section 9.4's: "each good converts at most 2 x citizens per day ... without a cap, any automatic
 * farm ends the economy on day one", and wealth at most citizens / 2 a day, as vanilla limits villager restocks for the
 * same reason. Starting values for the CivEconomySim, not playtested.
 */
public final class TownGoods {
    private TownGoods() {}

    /** Materials taken in per citizen per day (section 9.4). */
    public static final int MATERIALS_PER_CITIZEN = 2;
    /** Citizens per point of wealth taken in a day (section 9.4: citizens / 2). */
    public static final int CITIZENS_PER_WEALTH = 2;
    /** Emeralds per point of wealth (section 9.4: "4 emeralds make 1 wealth"). The datapack default uses this. */
    public static final int EMERALDS_PER_WEALTH = 4;

    /** Whether the Town Chest makes this good (food goes to the tribe's store instead; fuel waits for vehicles). */
    public static boolean chestGood(Resource r) {
        return r == Resource.MATERIALS || r == Resource.WEALTH;
    }

    /** The most of {@code r} a town of {@code citizens} takes in through its Town Chests in one day. */
    public static int dailyCap(Resource r, int citizens) {
        int c = Math.max(0, citizens);
        return switch (r) {
            case MATERIALS -> MATERIALS_PER_CITIZEN * c;
            case WEALTH -> c / CITIZENS_PER_WEALTH;
            default -> 0;
        };
    }

    /**
     * What one kind of item is worth: {@code per} items make {@code amount} of {@code good}. From the
     * {@code primordia:town_goods} data map, so servers can change it.
     */
    public record Value(Resource good, int amount, int per) {
        public Value {
            if (!chestGood(good)) throw new IllegalArgumentException("A Town Chest makes materials or wealth, not " + good.id());
            if (amount < 1 || per < 1) throw new IllegalArgumentException("amount and per must be at least 1");
        }
    }

    /** What converting a stack did: items used up and goods made. */
    public record Converted(int itemsUsed, int added) {
        public static final Converted NONE = new Converted(0, 0);
    }

    /**
     * Converts as much of a stack of {@code count} items as {@code room} allows, in whole lots of {@code v.per()}.
     * Items that don't make a whole lot, or don't fit today, are left for later.
     */
    public static Converted convert(Value v, int count, int room) {
        int lots = Math.min(Math.max(0, count) / v.per(), Math.max(0, room) / v.amount());
        return lots <= 0 ? Converted.NONE : new Converted(lots * v.per(), lots * v.amount());
    }

    /**
     * A town's stores and what its Town Chests took in on {@code day}. A new day starts the intake at zero.
     * Immutable; saved with the town (TownSavedData).
     */
    public record Ledger(Stockpile goods, long day, int materialsToday, int wealthToday) {
        public static final Ledger EMPTY = new Ledger(Stockpile.EMPTY, -1, 0, 0);

        public Ledger {
            if (goods == null) goods = Stockpile.EMPTY;
            materialsToday = Math.max(0, materialsToday);
            wealthToday = Math.max(0, wealthToday);
        }

        public long amount(Resource r) {
            return goods.amount(r);
        }

        /** How much of {@code r} was taken in today (zero if the ledger was last touched on another day). */
        public int takenToday(Resource r, long today) {
            if (day != today) return 0;
            return r == Resource.MATERIALS ? materialsToday : r == Resource.WEALTH ? wealthToday : 0;
        }

        /** How much more of {@code r} the chests may take today, also kept under the store's cap. */
        public int room(Resource r, int citizens, long today) {
            long left = dailyCap(r, citizens) - takenToday(r, today);
            long space = goods.cap() - goods.amount(r);
            return (int) Math.max(0, Math.min(left, space));
        }

        /** The ledger after the chests took in {@code n} of {@code r} today. Doesn't check the room; callers do. */
        public Ledger takeIn(Resource r, int n, long today) {
            int m = takenToday(Resource.MATERIALS, today), w = takenToday(Resource.WEALTH, today);
            if (r == Resource.MATERIALS) m += n;
            else if (r == Resource.WEALTH) w += n;
            return new Ledger(goods.add(r, n), today, m, w);
        }

        /** Spends {@code cost} from the store if all of it is there (buildings, upkeep); otherwise returns this ledger. */
        public Ledger spend(Map<Resource, Long> cost) {
            return goods.take(cost).map(g -> new Ledger(g, day, materialsToday, wealthToday)).orElse(this);
        }
    }
}

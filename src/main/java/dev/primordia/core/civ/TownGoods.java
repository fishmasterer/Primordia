package dev.primordia.core.civ;

import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;

import java.util.Map;

/**
 * The Town Chest's rules: which goods it makes, how many a day, and the town's stores of them.
 *
 * <p>A Town Chest turns vanilla items into stockpile goods, so there is no MineColonies-style request chasing
 * (civilization-stage-research.md section 5). Food goes into the tribe's food store, which citizens already eat from,
 * and uses the tribe's own daily intake cap ({@code TribeRules.dailyIntakeCap}); this class covers the two goods a
 * town adds: materials for its stockpile, and treasure (emeralds, gold and diamonds) as money for its fund, which
 * {@link Resource#WEALTH} stands for here.
 *
 * <p>The daily cap is section 9.4's guard against farms ("without a cap, any automatic farm ends the economy on day
 * one"), with the Fable balance review's numbers: materials 2 per citizen and never under 32, 1 emerald per citizen,
 * +25% per extra player in the team up to double, the last lot of the day may overfill, and past the cap one more
 * per citizen converts at a quarter of its value before items wait. Starting values for the CivEconomySim.
 */
public final class TownGoods {
    private TownGoods() {}

    /** Materials taken in per citizen per day (section 9.4). */
    public static final int MATERIALS_PER_CITIZEN = 2;
    /** The materials cap never goes under this, so the first house (30) is affordable on day one (Fable review). */
    public static final int MIN_MATERIALS = 32;
    /** Money taken in for treasure per citizen per day: an emerald's worth (Fable review: up from section 9.4's citizens / 2, which was too tight). */
    public static final int MONEY_PER_CITIZEN = MoneyRules.EMERALD;
    /** Past the cap, the next {@code citizens} goods convert at a quarter of their value, then items wait. */
    public static final int OVERFLOW_DIVISOR = 4;
    /** Each player in the town's team past the first adds this share of the cap, up to {@link #MAX_COOP}. */
    public static final double COOP_PER_PLAYER = 0.25, MAX_COOP = 2.0;
    /**
     * Food a festival costs. Section 9.4 priced it at 20 for a food unit of one per citizen a day; the tribe's food
     * points are six per citizen a day, so the Fable review scaled it to 120.
     */
    public static final int FESTIVAL_FOOD = 120;

    /** Whether the Town Chest makes this good (food goes to the tribe's store instead; fuel waits for vehicles). */
    public static boolean chestGood(Resource r) {
        return r == Resource.MATERIALS || r == Resource.WEALTH;
    }

    /** What a chest's good is called on the screens: treasure is money by then. */
    public static String name(Resource r) {
        return r == Resource.WEALTH ? "money" : r.id();
    }

    /** The cap's multiplier for a team of {@code players} (1 for a solo town, up to {@link #MAX_COOP}). */
    public static double coop(int players) {
        return Math.min(MAX_COOP, 1 + COOP_PER_PLAYER * Math.max(0, players - 1));
    }

    /** The most of {@code r} a town of {@code citizens} and {@code players} takes in at full value in one day. */
    public static int dailyCap(Resource r, int citizens, int players) {
        int c = TownScale.counted(citizens);
        int base = switch (r) {
            case MATERIALS -> Math.max(MIN_MATERIALS, MATERIALS_PER_CITIZEN * c);
            case WEALTH -> MONEY_PER_CITIZEN * c;
            default -> 0;
        };
        return (int) Math.floor(base * coop(players));
    }

    /** The day's cap with the town's mood: {@code pay} multiplies what it takes in of money, and never makes it nothing. */
    public static int dailyCap(Resource r, int citizens, int players, double pay) {
        int cap = dailyCap(r, citizens, players);
        return r != Resource.WEALTH || cap == 0 ? cap : Math.max(1, (int) Math.round(cap * pay));
    }

    /** A solo town's cap. */
    public static int dailyCap(Resource r, int citizens) {
        return dailyCap(r, citizens, 1);
    }

    /** How much more of {@code r} converts at a quarter of its value once the cap is full: one per citizen, or an emerald. */
    public static int overflowCap(Resource r, int citizens, int players) {
        return chestGood(r) ? (int) Math.floor((r == Resource.WEALTH ? MONEY_PER_CITIZEN : 1) * TownScale.counted(citizens) * coop(players)) : 0;
    }

    /**
     * What one kind of item is worth: {@code per} items make {@code amount} of {@code good}. From the
     * {@code primordia:town_goods} data map, so servers can change it.
     */
    public record Value(Resource good, int amount, int per) {
        public Value {
            if (!chestGood(good)) throw new IllegalArgumentException("A Town Chest makes materials or money, not " + good.id());
            if (amount < 1 || per < 1) throw new IllegalArgumentException("amount and per must be at least 1");
        }
    }

    /** What converting a stack did: items used up and goods made. */
    public record Converted(int itemsUsed, int added) {
        public static final Converted NONE = new Converted(0, 0);
    }

    /**
     * Converts as much of a stack of {@code count} items as {@code room} allows, in whole lots of {@code v.per()}.
     * The last lot may overfill the room (Fable review: otherwise a 26 cap filled by 4-material logs sticks at 24).
     * Items that don't make a whole lot, or come after the room is used, are left for later.
     */
    public static Converted convert(Value v, int count, int room) {
        if (room <= 0) return Converted.NONE;
        int lots = Math.min(Math.max(0, count) / v.per(), (room + v.amount() - 1) / v.amount());
        return lots <= 0 ? Converted.NONE : new Converted(lots * v.per(), lots * v.amount());
    }

    /** The ledger after a stack went in, how many of its items were used, and the money they made for the town's fund. */
    public record Intake(Ledger ledger, int itemsUsed, int money) {}

    /**
     * Puts one stack through the chest: first at full value up to the day's cap, then at a quarter of its value up to
     * the overflow band ({@link #overflowCap}); the rest waits.
     */
    public static Intake intake(Ledger l, Value v, int count, int citizens, int players, long today) {
        return intake(l, v, count, citizens, players, today, 1);
    }

    /** The same in a town whose mood multiplies its money by {@code pay}. */
    public static Intake intake(Ledger l, Value v, int count, int citizens, int players, long today, double pay) {
        Resource r = v.good();
        Converted full = convert(v, count, l.room(r, citizens, players, today, pay));
        Ledger after = full.added() > 0 ? l.takeIn(r, full.added(), today) : l;
        int left = count - full.itemsUsed();
        Value quarter = new Value(r, v.amount(), v.per() * OVERFLOW_DIVISOR);
        Converted over = convert(quarter, left, after.overflowRoom(r, citizens, players, today));
        if (over.added() > 0) after = after.overflowIn(r, over.added(), today);
        return new Intake(after, full.itemsUsed() + over.itemsUsed(), r == Resource.WEALTH ? full.added() + over.added() : 0);
    }

    /**
     * A town's stores and what its Town Chests took in on {@code day}, at full value and in the quarter-value
     * overflow band. Money is only counted here: it goes to the town's fund. A new day starts both at zero. Immutable; saved with the town (TownSavedData).
     */
    public record Ledger(Stockpile goods, long day, int materialsToday, int moneyToday, int materialsOver, int moneyOver) {
        public static final Ledger EMPTY = new Ledger(Stockpile.EMPTY, -1, 0, 0, 0, 0);

        public Ledger {
            if (goods == null) goods = Stockpile.EMPTY;
            materialsToday = Math.max(0, materialsToday);
            moneyToday = Math.max(0, moneyToday);
            materialsOver = Math.max(0, materialsOver);
            moneyOver = Math.max(0, moneyOver);
        }

        public Ledger(Stockpile goods, long day, int materialsToday, int moneyToday) {
            this(goods, day, materialsToday, moneyToday, 0, 0);
        }

        public long amount(Resource r) {
            return goods.amount(r);
        }

        /** How much of {@code r} was taken in at full value today (zero if the ledger was last touched on another day). */
        public int takenToday(Resource r, long today) {
            if (day != today) return 0;
            return r == Resource.MATERIALS ? materialsToday : r == Resource.WEALTH ? moneyToday : 0;
        }

        /** How much of {@code r} came in through the quarter-value band today. */
        public int overflowToday(Resource r, long today) {
            if (day != today) return 0;
            return r == Resource.MATERIALS ? materialsOver : r == Resource.WEALTH ? moneyOver : 0;
        }

        private int space(Resource r) {
            if (r == Resource.WEALTH) return Integer.MAX_VALUE; // a fund has no store to fill
            return (int) Math.max(0, Math.min(Integer.MAX_VALUE, goods.cap() - goods.amount(r)));
        }

        /** How much more of {@code r} the chests may take today at full value, also kept under the store's cap. */
        public int room(Resource r, int citizens, int players, long today) {
            return room(r, citizens, players, today, 1);
        }

        public int room(Resource r, int citizens, int players, long today, double pay) {
            return Math.max(0, Math.min(dailyCap(r, citizens, players, pay) - takenToday(r, today), space(r)));
        }

        public int room(Resource r, int citizens, long today) {
            return room(r, citizens, 1, today);
        }

        /** How much more of {@code r} the quarter-value band may take today. */
        public int overflowRoom(Resource r, int citizens, int players, long today) {
            return Math.max(0, Math.min(overflowCap(r, citizens, players) - overflowToday(r, today), space(r)));
        }

        /** The ledger after the chests took in {@code n} of {@code r} at full value today. Doesn't check the room. */
        public Ledger takeIn(Resource r, int n, long today) {
            return add(r, n, today, false);
        }

        /** The ledger after {@code n} of {@code r} came in through the quarter-value band today. */
        public Ledger overflowIn(Resource r, int n, long today) {
            return add(r, n, today, true);
        }

        private Ledger add(Resource r, int n, long today, boolean over) {
            int m = takenToday(Resource.MATERIALS, today), w = takenToday(Resource.WEALTH, today);
            int mo = overflowToday(Resource.MATERIALS, today), wo = overflowToday(Resource.WEALTH, today);
            if (r == Resource.MATERIALS) { if (over) mo += n; else m += n; }
            else if (r == Resource.WEALTH) { if (over) wo += n; else w += n; }
            return new Ledger(r == Resource.WEALTH ? goods : goods.add(r, n), today, m, w, mo, wo);
        }

        /** Goods that don't pass through a Town Chest (node yields): added under the store's cap, outside the intake. */
        public Ledger receive(Resource r, long n) {
            return new Ledger(goods.add(r, n), day, materialsToday, moneyToday, materialsOver, moneyOver);
        }

        /** Spends {@code cost} from the store if all of it is there (buildings, upkeep); otherwise returns this ledger. */
        public Ledger spend(Map<Resource, Long> cost) {
            return goods.take(cost).map(g -> new Ledger(g, day, materialsToday, moneyToday, materialsOver, moneyOver)).orElse(this);
        }
    }
}

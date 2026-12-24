package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Optional;

/**
 * Trade's three contracts (civilization-win-routes.md 2.1 step 4). With the Trade bar at 25, 50 and 75 a
 * city offers one larger job with a deadline; each leaves something permanent. A missed deadline costs nothing but
 * time: the job comes back after {@link #RETRY_DAYS}. Buying the city, once the bar is full, is
 * {@link CityPrice}. Pure: the mod side keeps the numbers in the route's progress record.
 */
public final class TradeContracts {
    private TradeContracts() {}

    /** Progress keys (route "trade"). */
    public static final String TIER = "contract", KIND = "contractKind", ITEM = "contractItem", NEED = "contractNeed", GOT = "contractGot",
            DUE = "contractDue", RETRY = "contractRetry", DONE = "contractsDone";

    /** How full the Trade bar is when each tier is offered, in order. */
    public static final int[] AT = {25, 50, 75};
    public static final int RETRY_DAYS = 2;

    /** What a contract asks. */
    public enum Kind {
        /** Crates of one wanted good within the deadline (tier 1). */
        BULK("A bulk order", 3),
        /** Raise the route one grade (tier 2). */
        GRADE("Raise the road", 5),
        /** Crates of goods beyond the day's limit are no use; on a rail, tier 2 is a larger bulk order instead. */
        BIG_BULK("A great order", 4),
        /** Pay food or materials from the town's stockpile at the keeper (tier 3). */
        SHORTAGE("Fill a shortage", 3);

        public final String displayName;
        public final int days;

        Kind(String displayName, int days) {
            this.displayName = displayName;
            this.days = days;
        }
    }

    /** The reward each tier leaves. */
    public enum Reward {
        TRADING_POST("Trading post: your crews bring back its speciality"),
        PARTNERSHIP("Partnership: its caravans pay you 100 money a day while the route runs"),
        CONFIDENCE("Confidence: once the city can be bought, its keeper hints at what it would take that day");

        public final String text;

        Reward(String text) {
            this.text = text;
        }
    }

    public static Reward reward(int tier) {
        return Reward.values()[tier - 1];
    }

    /** A contract on offer. {@code item} is a good id for bulk orders, a resource name for a shortage, "" for a grade. */
    public record Contract(int tier, Kind kind, String item, int need, int got, long due) {
        public boolean met() {
            return got >= need;
        }

        public boolean late(long online) {
            return online > due;
        }
    }

    /** Units in a bulk order (2.1: 48 of a wanted item), a great order, and a shortage. */
    public static final int BULK_ITEMS = 48, BIG_BULK_ITEMS = 96, SHORTAGE = 40;

    /**
     * The next tier due at this much of the Trade bar, if one is: the lowest tier reached and not done, when no contract is running
     * and any retry wait is over.
     */
    public static Optional<Integer> due(int trade, int doneMask, boolean running, long online, long retryAt) {
        if (running || online < retryAt) return Optional.empty();
        for (int t = 1; t <= AT.length; t++)
            if ((doneMask & bit(t)) == 0 && trade >= AT[t - 1]) return Optional.of(t);
        return Optional.empty();
    }

    public static int bit(int tier) {
        return 1 << (tier - 1);
    }

    /**
     * The contract a tier offers: a bulk order of its first want; raising the road a grade (a great order if it is
     * already a rail); a shortage of food, or materials for a Builder or Martial city.
     */
    public static Contract offer(int tier, List<String> wants, TradeRoute.Grade grade, RivalTrait trait, long online) {
        return switch (tier) {
            case 1 -> new Contract(1, Kind.BULK, wants.isEmpty() ? "minecraft:wheat" : wants.get(0), BULK_ITEMS, 0, online + Kind.BULK.days);
            case 2 -> grade == TradeRoute.Grade.RAIL
                    ? new Contract(2, Kind.BIG_BULK, wants.isEmpty() ? "minecraft:wheat" : wants.get(wants.size() - 1), BIG_BULK_ITEMS, 0, online + Kind.BIG_BULK.days)
                    : new Contract(2, Kind.GRADE, "", grade.ordinal() + 1, grade.ordinal(), online + Kind.GRADE.days);
            default -> new Contract(3, Kind.SHORTAGE, trait == RivalTrait.BUILDER || trait == RivalTrait.MARTIAL ? "MATERIALS" : "FOOD",
                    SHORTAGE, 0, online + Kind.SHORTAGE.days);
        };
    }

    /** One line for the keeper and the card. */
    public static String describe(Contract c, long online, java.util.function.Function<String, String> names) {
        long left = Math.max(0, c.due() - online);
        String what = switch (c.kind()) {
            case BULK, BIG_BULK -> c.got() + "/" + c.need() + " " + names.apply(c.item());
            case GRADE -> "make the route a " + TradeRoute.Grade.of(c.need()).displayName.toLowerCase();
            case SHORTAGE -> c.need() + " " + c.item().toLowerCase() + " from your stockpile (pay it with me)";
        };
        return c.kind().displayName + ": " + what + ", " + left + " day" + (left == 1 ? "" : "s") + " left. Reward: " + reward(c.tier()).text;
    }

    /** Money a Partnership's caravans pay a day while the route runs. */
    public static final int CARAVAN_MONEY = 100;
    /** Speciality items a trading post's crews bring back on a day with a delivery. */
    public static final int POST_ITEMS = 4;
}

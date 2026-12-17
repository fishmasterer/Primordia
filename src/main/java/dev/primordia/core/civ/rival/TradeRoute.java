package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Optional;

/**
 * The Trade route, first part (civilization-win-routes.md 2.1, build order step 1: without contracts): open a route
 * at the city's market, raise its grade by riding a road or rail to it, and carry what it wants. Each delivery is one
 * crate of a single item; the route's grade sets how many count a day, whether you carry them in person or your
 * Market's crews take them. Pure: the mod side keeps the counters in the route's progress record.
 */
public final class TradeRoute {
    private TradeRoute() {}

    /** The progress record's route name and keys. */
    public static final String ROUTE = "trade";
    /** Progress key: 1 once the route runs through the Nether (a portal at each end, travelled once). */
    public static final String NETHER = "nether";
    /** A Nether road opens between portals within this many blocks of the town's land and of the city's land. */
    public static final int NETHER_PORTAL_REACH = 64;
    public static final String OPEN = "open", GRADE = "grade", DAY = "day", TODAY = "today", STREAK_ITEM = "streakItem",
            STREAK = "streak", DELIVERIES = "deliveries", LAST_DELIVERY = "lastDelivery";

    /** A route's grade: what the road to the city is, and so how many deliveries a day count. */
    public enum Grade {
        TRAIL("Trail", 1), ROAD("Road", 2), RAIL("Rail", 3);

        public final String displayName;
        public final int perDay;

        Grade(String displayName, int perDay) {
            this.displayName = displayName;
            this.perDay = perDay;
        }

        public static Grade of(int ordinal) {
            return values()[Math.max(0, Math.min(values().length - 1, ordinal))];
        }
    }

    /** Wealth to open a route (2.1 step 1); a Mercantile town opens them free (2.3). */
    public static final int OPEN_COST = 5;
    /** Items in one delivery. */
    public static final int CRATE = 16;
    /** Loyalty a crate earns: double for a wanted good. */
    public static final int BASE = 3, WANTED = 2;
    /** The third crate in a row of the same item counts half (wants get full). */
    public static final int FULL_AFTER = 2;

    /** Why a route can't open, checked in this order. */
    public enum Refusal { ALREADY_OPEN, RELATION, WEALTH }

    public static Optional<Refusal> openRefusal(boolean open, int relation, RivalTrait trait, long wealth, boolean free) {
        if (open) return Optional.of(Refusal.ALREADY_OPEN);
        if (relation <= trait.routeOpensAt()) return Optional.of(Refusal.RELATION);
        if (!free && wealth < OPEN_COST) return Optional.of(Refusal.WEALTH);
        return Optional.empty();
    }

    /** Goods that count as bulk materials (Builders like them more, win-routes 6). */
    public static final List<String> BULK = List.of("minecraft:oak_log", "minecraft:spruce_log", "minecraft:cobblestone",
            "minecraft:sand", "minecraft:clay_ball", "minecraft:glass");

    /** One delivery's worth: the loyalty before the trait multiplier, and the source it is tagged with. */
    public record Worth(int loyalty, LoyaltySource source, boolean wanted, boolean full) {}

    /**
     * What a crate of {@code item} earns: {@link #BASE}, doubled if the city wants it, halved (rounded up) if it is
     * the third or later crate in a row of the same item.
     */
    public static Worth worth(String item, List<String> wants, String streakItem, int streak) {
        boolean wanted = wants.contains(item);
        int v = BASE * (wanted ? WANTED : 1);
        boolean full = item.equals(streakItem) && streak >= FULL_AFTER;
        if (full) v = (v + 1) / 2;
        return new Worth(v, BULK.contains(item) ? LoyaltySource.TRADE_BULK : LoyaltySource.TRADE, wanted, full);
    }

    /** Deliveries still counting today at a grade, after {@code done}. */
    public static int left(Grade grade, int done) {
        return Math.max(0, grade.perDay - done);
    }

    // ---- grading the road by riding it -------------------------------------------------------------------------

    /** A ride counts only with at least this many samples (one a second), so a short hop never grades a route. */
    public static final int MIN_SAMPLES = 20;
    /** Share of a ride that must be on road (or rail) for that grade. */
    public static final double ON_GRADE = 0.85;

    /**
     * The grade a ride from your town's land to the city shows: rail if nearly all of it was on rails, road if
     * nearly all was on road blocks or rails, else trail. Empty if the ride was too short to tell.
     */
    public static Optional<Grade> graded(int samples, int onRoad, int onRail) {
        if (samples < MIN_SAMPLES) return Optional.empty();
        if (onRail >= samples * ON_GRADE) return Optional.of(Grade.RAIL);
        if (onRoad + onRail >= samples * ON_GRADE) return Optional.of(Grade.ROAD);
        return Optional.of(Grade.TRAIL);
    }

    /** One line for the card and the keeper. */
    public static String describe(Grade grade, int doneToday) {
        return grade.displayName + ": " + left(grade, doneToday) + " of " + grade.perDay + " deliveries left today";
    }
}

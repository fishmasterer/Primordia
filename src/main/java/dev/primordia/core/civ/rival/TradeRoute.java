package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;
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
    public static final String OPEN = "open", GRADE = "grade", DAY = "day", TODAY = "today", DELIVERIES = "deliveries", LAST_DELIVERY = "lastDelivery";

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

    /** Money to open a route (2.1 step 1); a Mercantile town opens them free (2.3). */
    public static final int OPEN_COST = 250;
    /** The Standing from which a city opens a route: never while it thinks ill of you. */
    public static final int OPENS = 0;
    /** Items in one delivery. */
    public static final int CRATE = 16;
    /** Why a route can't open, checked in this order. */
    public enum Refusal { ALREADY_OPEN, RELATION, MONEY }

    public static Optional<Refusal> openRefusal(boolean open, int relation, long money, boolean free) {
        if (open) return Optional.of(Refusal.ALREADY_OPEN);
        if (relation < OPENS) return Optional.of(Refusal.RELATION);
        if (!free && money < CivTuning.money(OPEN_COST)) return Optional.of(Refusal.MONEY);
        return Optional.empty();
    }

    /** Goods that count as bulk materials (Builders like them more, win-routes 6). */
    public static final List<String> BULK = List.of("minecraft:oak_log", "minecraft:spruce_log", "minecraft:cobblestone",
            "minecraft:sand", "minecraft:clay_ball", "minecraft:glass");

    /** One delivery's worth: how dear the good was there, the loyalty, and the source it is tagged with. */
    public record Worth(PriceBand band, int loyalty, LoyaltySource source) {}

    /**
     * What a crate of {@code item} earns in a city where it stands at {@code band}. One of the city's own {@code speciality} is
     * paid for but wins nothing: it may have been bought there a moment ago.
     */
    public static Worth worth(String item, PriceBand band, String speciality) {
        return new Worth(band, item.equals(speciality) ? 0 : band.loyalty, BULK.contains(item) ? LoyaltySource.TRADE_BULK : LoyaltySource.TRADE);
    }

    /** Deliveries still counting today at a grade, after {@code done}. */
    public static int left(Grade grade, int done) {
        return Math.max(0, grade.perDay - done);
    }

    /** The same, where the door on the way ({@link DoorRules}) lets {@code more} through. */
    public static int left(Grade grade, int done, int more) {
        return Math.max(0, Math.min(dev.primordia.core.civ.CivTuning.now().bars().trade().aDay(), grade.perDay + more) - done);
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
        return describe(grade, doneToday, 0);
    }

    /** The same, where the door on the way lets {@code more} through. */
    public static String describe(Grade grade, int doneToday, int more) {
        return grade.displayName + ": " + left(grade, doneToday, more) + " of " + (grade.perDay + more) + " deliveries left today";
    }
}

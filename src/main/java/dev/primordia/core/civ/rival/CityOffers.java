package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;

import java.util.Optional;
import java.util.UUID;

/**
 * What a rival city asks of a town by itself, as Spore's nations do: a pact against a city both dislike, or that the town stop trading
 * with the city's enemy. The town accepts, refuses or bargains. Also how long a city is pleased that the town fought its enemy.
 * Pure; the numbers are {@link OfferTuning}. Kept as progress, as all of {@link CityDealings} is.
 */
public final class CityOffers {
    private CityOffers() {}

    public enum Kind {
        /** Stand together against a third city. */
        PACT("offerPact"),
        /** Stop trading with a third city. */
        STOP("offerStop"),
        /** A trade agreement ({@link TradePacts}); the third city is the one that offers. */
        TRADE("offerTrade");

        /** Progress by the third city: the days left to answer. */
        public final String route;

        Kind(String route) {
            this.route = route;
        }
    }

    /** Under {@link CityDealings#ROUTE}: the online day from which the city may ask again, and the first on which it no longer counts that the town fought it. */
    public static final String REST = "offerRest", FOUGHT = "fought";
    /** Progress by the third city: the online day from which the town may trade with it again without breaking its word. */
    public static final String PROMISED = "promised";

    private static OfferTuning t() {
        return OfferTuning.now();
    }

    private static int step() {
        return CivTuning.now().bars().opinionStep();
    }

    public static boolean dislikes(int relation) {
        return relation <= t().dislikes();
    }

    /**
     * What a city asks about a third one, if anything. It has to be that one's enemy. One that doesn't dislike the town wants it on its
     * side against a city that does; one that dislikes the town wants its enemy to lose the trade.
     *
     * @param relation what the city thinks of the town
     * @param other    what the third one does
     * @param cities   the cities the town has, its own counted
     * @param canJoin  whether a pact against the third city could be made now
     * @param trades   whether the town trades with it
     */
    public static Optional<Kind> asks(int relation, int other, boolean enemies, int cities, boolean canJoin, boolean trades) {
        if (!enemies) return Optional.empty();
        if (dislikes(relation)) return trades ? Optional.of(Kind.STOP) : Optional.empty();
        return canJoin && cities >= t().cities() && dislikes(other) ? Optional.of(Kind.PACT) : Optional.empty();
    }

    /** Whether a city that has something to ask does so today. */
    public static boolean today(UUID town, UUID city, long onlineDay) {
        return RivalAims.roll(town, city, onlineDay * 4 + 1, 10000) < t().chance() * 10000;
    }

    /** How likely it is to agree when the town bargains. */
    public static double bargain(Kind kind, int relation) {
        return kind == Kind.PACT ? CityDealings.pactChance(relation) : t().stopMore();
    }

    /** Its answer on this day of the town's. */
    public static boolean agrees(Kind kind, UUID town, UUID city, long onlineDay, int relation) {
        return RivalAims.roll(town, city, onlineDay * 4 + 2 + kind.ordinal(), 10000) < bargain(kind, relation) * 10000;
    }

    /** What it pays when it agrees to more. */
    public static int more(Kind kind) {
        return CivTuning.money(kind == Kind.PACT ? t().pactMore() : t().stopPays());
    }

    public static int days() {
        return t().days();
    }

    public static int restUntil(long onlineDay) {
        return (int) onlineDay + t().rest();
    }

    /** Whether something kept until an online day still holds on this one. */
    public static boolean holds(int until, long onlineDay) {
        return until > onlineDay;
    }

    /** What stopping the trade does to the relation, and starting it again too soon. */
    public static int kept() {
        return t().stopSteps() * step();
    }

    public static int broken() {
        return t().stopBroken() * step();
    }

    public static int stopDays() {
        return t().stopDays();
    }

    public static int foughtUntil(long onlineDay) {
        return (int) onlineDay + t().foughtDays();
    }
}

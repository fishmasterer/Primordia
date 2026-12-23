package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Buying a city whose Trade bar is full (exact Civilization handoff, step 1). It has a usual price anyone can work out
 * and a price of its own it doesn't tell, a little above or below that and new each day. A town makes one of five offers
 * a day: too low and it is refused, far too low and the city takes it badly, far too high and it remembers that kindly.
 * The numbers are {@link CivTuning.Bars}. Pure rules.
 */
public final class CityPrice {
    private CityPrice() {}

    /** Progress key (route "trade"): the online day of the town's last offer, plus one. */
    public static final String OFFER_DAY = "offerDay";

    /** What a city says to an offer. */
    public enum Answer {
        SOLD(true), GENEROUS(true), LOW(false), INSULT(false);

        public final boolean sold;

        Answer(boolean sold) {
            this.sold = sold;
        }

        /** What it does to the relation meter. */
        public int relation() {
            CivTuning.Bars t = CivTuning.now().bars();
            return t.opinionStep() * switch (this) {
                case SOLD -> 0;
                case GENEROUS -> t.generous();
                case LOW -> t.lowOffer();
                case INSULT -> t.insult();
            };
        }
    }

    /** What a city like this usually goes for. */
    public static double usual(int level, RivalTrait trait) {
        CivTuning.Bars t = CivTuning.now().bars();
        return CivTuning.now().moneyScale() * t.pricePerLevel() * level * (trait == RivalTrait.MERCHANT ? t.merchantPrice() : 1);
    }

    /** What share of the usual price the city wants of this town on this online day of the town's: the same whenever it is asked. */
    public static double mood(UUID town, UUID city, long onlineDay) {
        CivTuning.Bars t = CivTuning.now().bars();
        long seed = town.getMostSignificantBits() * 31 + town.getLeastSignificantBits();
        seed = seed * 31 + city.getMostSignificantBits();
        seed = seed * 31 + city.getLeastSignificantBits();
        return t.rollLow() + new Random(seed * 31 + onlineDay * 0x9E3779B97F4A7C15L).nextDouble() * (t.rollHigh() - t.rollLow());
    }

    /** The offers a town may make, lowest first. */
    public static List<Integer> offers(int level, RivalTrait trait) {
        List<Integer> out = new ArrayList<>();
        for (double share : CivTuning.now().bars().offers()) out.add((int) Math.max(1, Math.round(usual(level, trait) * share)));
        return out;
    }

    /** How far off its price an offer may be before the city takes it badly or kindly. */
    public static double band() {
        return CivTuning.now().bars().priceBand() * CivTuning.now().moneyScale();
    }

    /** What a city that wants {@code value} says to {@code offer}. */
    public static Answer answer(double offer, double value) {
        double band = band();
        if (offer >= value + band) return Answer.GENEROUS;
        if (offer >= value - band / 10) return Answer.SOLD;
        return offer >= value - band ? Answer.LOW : Answer.INSULT;
    }

    /** The hint a keeper gives a town that kept its third contract. */
    public static String hint(double mood) {
        if (mood < 0.95) return "Between us, it would take a little less than usual today.";
        if (mood > 1.05) return "Between us, it wants a little more than usual today.";
        return "Between us, it would settle for about the usual today.";
    }

    /** Why an offer can't be made now. */
    public enum Refusal { NOT_FULL, FREE_CITY, HELD, RANK, ASKED, MONEY }

    /** Whether the town has made its offer on this online day. */
    public static boolean asked(int offerDay, long onlineDay) {
        return offerDay == onlineDay + 1;
    }
}

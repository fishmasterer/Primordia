package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivTuning;

import java.util.List;
import java.util.Optional;

/**
 * Buying a city whose Trade bar is full, by Spore's sums: it has a price it never tells, by what stands in it and how large its nation is, and
 * less for what the town has traded there. A town makes one of five fixed offers. Too low is refused and costs Standing, and the bar falls
 * back; well over is taken and thanked for. The numbers are {@link CivTuning.Price}. Pure rules.
 */
public final class CityPrice {
    private CityPrice() {}

    /** Progress keys (route "trade"): what the town's deliveries there have been paid in all, and which offer was refused last, plus one, until the next delivery. */
    public static final String PAID = "paid", REFUSED = "refused";
    /** What a delivery was paid on average in worlds from before that was counted. */
    public static final int CRATE_PAID = 70;

    /** What a city says to an offer. */
    public enum Answer {
        SOLD(true), GENEROUS(true), LOW(false), INSULT(false);

        public final boolean sold;

        Answer(boolean sold) { this.sold = sold; }
    }

    /**
     * The hidden price.
     *
     * @param buildings what stands in the city, {@code towers} of them Watchtowers
     * @param cities    how many its nation has, itself counted
     * @param paid      what the town's deliveries there were paid
     */
    public static double price(int buildings, int towers, int cities, long paid) {
        CivTuning.Price t = CivTuning.now().bars().price();
        double scale = CivTuning.now().moneyScale();
        double worth = t.base() + t.building() * buildings + t.tower() * towers;
        double v = t.mult() * worth * (Math.max(1, cities) + 3) / 5;
        if (cities <= 1) v *= t.alone();
        return scale * Math.max(t.least(), Math.min(t.most(), v - Math.min(paid / scale, t.pastTrade())));
    }

    /** The offers a town may make, lowest first. */
    public static List<Integer> offers() {
        double scale = CivTuning.now().moneyScale();
        return CivTuning.now().bars().offers().stream().map(o -> (int) Math.max(1, Math.round(o * scale))).toList();
    }

    /** Which offer is the least that a price would be sold for. */
    public static int enough(double price) {
        List<Integer> offers = offers();
        for (int i = 0; i < offers.size(); i++) if (answer(offers.get(i), price).sold) return i;
        return offers.size() - 1;
    }

    /** How far off its price an offer may be before the city takes it badly or kindly. */
    public static double band() { return CivTuning.now().bars().priceBand() * CivTuning.now().moneyScale(); }

    /** What a city that wants {@code price} says to {@code offer}. */
    public static Answer answer(double offer, double price) {
        double band = band();
        if (offer >= price + band) return Answer.GENEROUS;
        if (offer >= price - band / 10) return Answer.SOLD;
        return offer >= price - band ? Answer.LOW : Answer.INSULT;
    }

    /** What an offer does to the Standing with the city's nation. */
    public static int standing(double offer, double price) {
        CivTuning.Bars t = CivTuning.now().bars();
        return t.opinionStep() * switch (answer(offer, price)) {
            case SOLD -> 0;
            case GENEROUS -> more(offer - price).map(CivTuning.Generous::steps).orElse(t.generous());
            case LOW -> t.lowOffer();
            case INSULT -> t.insult();
        };
    }

    /** And with each of that nation's trade partners. */
    public static int partners(double offer, double price) {
        return CivTuning.now().bars().opinionStep() * more(offer - price).map(CivTuning.Generous::partners).orElse(0);
    }

    private static Optional<CivTuning.Generous> more(double over) {
        CivTuning.Generous best = null;
        for (CivTuning.Generous g : CivTuning.now().bars().price().generous())
            if (over >= g.over() * CivTuning.now().moneyScale() && (best == null || g.over() > best.over())) best = g;
        return Optional.ofNullable(best);
    }

    /** Why an offer can't be made now. */
    public enum Refusal { NOT_FULL, FREE_CITY, HELD, RANK, MONEY }
}

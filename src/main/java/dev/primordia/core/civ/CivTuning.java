package dev.primordia.core.civ;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The Civilization stage's numbers, from {@code data/primordia/civ_tuning.json}, so a data pack can change them. The
 * mod's own file is built in, and is what holds until a server has loaded one. A part a pack's file leaves out keeps
 * the mod's own numbers.
 *
 * @param moneyScale what one unit of a price in the notes the stage is built from is worth in our money
 * @param bars       winning a city: its price and what it thinks of an offer
 * @param dealings   what a town and a rival city's chief may agree on, short of winning it
 */
public record CivTuning(double moneyScale, Bars bars, Dealings dealings) {
    /** The file, in {@code data/primordia}. */
    public static final String FILE = "civ_tuning.json";

    /**
     * @param price          what a city wants for itself, which it never tells
     * @param offers         the offers a town may pick from, lowest first, before {@code moneyScale}
     * @param priceBand      how far off an offer may be before the city takes it badly, or well, before {@code moneyScale}
     * @param opinionStep    one step of opinion on the relation meter
     * @param lowOffer       steps for an offer refused as too low
     * @param insult         steps for one that is far too low
     * @param generous       steps for one that is far more than it wanted
     * @param influenceShare the share of a city's people that fills the Influence bar: half, when as many are won over as are not
     * @param trade          what trade is worth on the Trade bar
     * @param tribes         what all of a city's own tribes together are worth, in points
     * @param defenders      what counts toward a place's Defenders, and when a city is open to each way
     * @param crowd          how a city's Mood takes preachers
     * @param moves          what a rival nation's move does to a bar of a place a town holds
     */
    public record Bars(Price price, List<Double> offers, double priceBand,
                       int opinionStep, int lowOffer, int insult, int generous, double influenceShare, Trade trade, int tribes, dev.primordia.core.civ.war.CityDefence.Weights defenders,
                       dev.primordia.core.civ.vehicle.CrowdTuning crowd, dev.primordia.core.civ.rival.MoveTuning moves) {
        public Bars {
            offers = List.copyOf(offers);
            if (!(influenceShare > 0) || influenceShare > 1) throw new IllegalArgumentException("influence_share is above 0 and at most 1");
            if (priceBand < 0) throw new IllegalArgumentException("a price band is no less than 0");
            if (offers.isEmpty() || offers.size() > MAX_OFFERS) throw new IllegalArgumentException("1 to " + MAX_OFFERS + " offers");
            for (double o : offers) if (!(o > 0)) throw new IllegalArgumentException("every offer is above 0");
        }
    }

    /** An offer this far {@code over} the price moves the Standing with the city's nation by so many {@code steps}, and with each of its trade partners by so many {@code partners}. Ours. */
    public record Generous(int over, int steps, int partners) {}

    /**
     * A city's hidden price ({@link dev.primordia.core.civ.rival.CityPrice}), before {@code moneyScale}. Spore's sums, but for {@code generous}, which is ours.
     *
     * @param base      what a city without a building is worth, and {@code building} and {@code tower} what each building and each Watchtower adds
     * @param mult      times this and a fifth of its nation's cities and three more
     * @param alone     and this for a city that is its nation's only one
     * @param pastTrade the most that what the town traded there takes off
     * @param least     no city goes for less, and none for more than {@code most}
     * @param generous  what offers far over the price do beyond the usual thanks
     */
    public record Price(double base, double building, double tower, double mult, double alone, double pastTrade, double least, double most, List<Generous> generous) {
        public static final Price USUAL = new Price(500, 1440, 1000, 1.1, 2.0 / 3, 4000, 2000, 16000, List.of(new Generous(8000, 4, 1), new Generous(16000, 6, 2)));

        public Price {
            generous = List.copyOf(generous);
            if (!(least > 0) || most < least || !(mult > 0) || !(alone > 0) || pastTrade < 0) throw new IllegalArgumentException("a price must be above 0, and run from its least to its most");
        }

        static Price read(JsonObject o, Price u) {
            List<Generous> more = u.generous;
            if (o.has("generous")) {
                more = new ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("generous")) more.add(new Generous(e.getAsJsonArray().get(0).getAsInt(), e.getAsJsonArray().get(1).getAsInt(), e.getAsJsonArray().get(2).getAsInt()));
            }
            return new Price(of(o, "base", u.base), of(o, "building", u.building), of(o, "tower", u.tower), of(o, "mult", u.mult), of(o, "alone", u.alone), of(o, "past_trade", u.pastTrade),
                    of(o, "least", u.least), of(o, "most", u.most), more);
        }

        private static double of(JsonObject o, String key, double usual) { return o.has(key) ? o.get(key).getAsDouble() : usual; }
    }

    /**
     * The Trade bar ({@link dev.primordia.core.civ.rival.TradeRace}). {@code mult} and {@code base} are Spore's: a delivery adds {@code mult}
     * times its value over the cities its nation has and {@code base}. The rest are ours.
     *
     * @param delivery what a delivery of a good the city has its usual share of is worth: a cart of six crates
     * @param wanted   and this many times that for one it is short of
     * @param glut     or for one it has far too much of
     * @param most     the most a delivery is worth
     * @param liked    how much more it counts for each point of Standing above 0
     * @param from     the Standing under which no trade counts
     * @param aDay     deliveries from one nation that count at a city in a day, however good its road
     * @param fairMost the most a Fair is worth
     */
    public record Trade(double mult, double base, double delivery, double wanted, double glut, double most, double liked, int from, int aDay, int fairMost) {
        public static final Trade USUAL = new Trade(8, 6, 6, 1.5, 0.5, 10, 0.01, 0, 7, 10);

        public Trade {
            if (mult <= 0 || base < 0 || delivery <= 0 || aDay < 1) throw new IllegalArgumentException("trade has to be worth something");
        }

        static Trade read(JsonObject b, Trade u) {
            return new Trade(of(b, "trade_mult", u.mult), of(b, "trade_base", u.base), of(b, "trade_delivery", u.delivery), of(b, "trade_wanted", u.wanted), of(b, "trade_glut", u.glut),
                    of(b, "trade_delivery_most", u.most), of(b, "trade_liked", u.liked), (int) of(b, "trade_from", u.from), (int) of(b, "trade_deliveries_a_day", u.aDay), (int) of(b, "trade_fair_most", u.fairMost));
        }

        private static double of(JsonObject b, String key, double usual) {
            return b.has(key) ? b.get(key).getAsDouble() : usual;
        }
    }

    /**
     * Sums are before {@code moneyScale}.
     *
     * @param gifts           the gifts a member may give, smallest first
     * @param giftPerPoint    how much of a gift is worth one point of relation
     * @param treatyGiftShare a city already under treaty takes a gift for one part in this many
     * @param wordSteps       steps of opinion a kind word gains, and a hard one costs
     * @param pactPays        what a city pays the town that stands with it against another
     * @param pactBreak       what a town pays to break that pact
     * @param pactFrom        the relation from which a city may agree to one
     * @param pactSure        the relation from which it is as likely to as it gets
     * @param pactMost        how likely that is, 0 to 1
     * @param tributePerLevel what a city asks to raid another, and demands of a weaker town, for each of its levels
     * @param hireFrom        the relation a city wants before it can be paid to raid
     * @param raidReach       how far from it a city goes to raid for a pact or for pay, in blocks
     * @param demandDays      days with a leader or steward on before a demand left unanswered counts as refused
     * @param refuseSteps     steps of opinion a refusal costs
     * @param spareDays       online days a city that was paid leaves the town be
     * @param pauseDays       online days without decay while the town stops its own trade
     */
    public record Dealings(List<Double> gifts, double giftPerPoint, int treatyGiftShare, int wordSteps, double pactPays, double pactBreak,
                           int pactFrom, int pactSure, double pactMost, double tributePerLevel, int hireFrom, int raidReach,
                           int demandDays, int refuseSteps, int spareDays, int pauseDays) {
        public Dealings {
            gifts = List.copyOf(gifts);
            if (gifts.isEmpty() || gifts.size() > MAX_OFFERS) throw new IllegalArgumentException("1 to " + MAX_OFFERS + " gifts");
            for (double g : gifts) if (!(g > 0)) throw new IllegalArgumentException("every gift is above 0");
            if (!(giftPerPoint > 0) || treatyGiftShare < 1) throw new IllegalArgumentException("gift_per_point is above 0 and treaty_gift_share at least 1");
            if (pactPays < 0 || pactBreak < 0 || !(tributePerLevel > 0)) throw new IllegalArgumentException("a sum can't be below 0, and tribute_per_level is above 0");
            if (pactSure <= pactFrom || pactMost < 0 || pactMost > 1) throw new IllegalArgumentException("pact_sure is above pact_from, and pact_most from 0 to 1");
            if (demandDays < 1 || spareDays < 0 || pauseDays < 0) throw new IllegalArgumentException("days can't be below 0, and demand_days is at least 1");
        }
    }

    /** As many offers as the keeper's screen has room for. */
    public static final int MAX_OFFERS = 5;

    private static final CivTuning BUNDLED = bundled();
    private static volatile CivTuning now = BUNDLED;

    public CivTuning {
        if (!(moneyScale > 0)) throw new IllegalArgumentException("money_scale must be above 0");
    }

    /** The numbers in use. */
    public static CivTuning now() {
        return now;
    }

    /** Uses a server's file from now on, or the mod's own for {@code null}. */
    public static void use(JsonElement file) {
        now = file == null ? BUNDLED : read(file, BUNDLED);
    }

    /** A sum of the stage's in this world's money, whole. */
    public static int money(double sum) {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(sum * now().moneyScale()));
    }

    /** Reads a file, taking what it leaves out from {@code otherwise}. Throws if a number is missing its sense. */
    static CivTuning read(JsonElement file, CivTuning otherwise) {
        JsonObject o = file.getAsJsonObject();
        double scale = o.has("money_scale") ? o.get("money_scale").getAsDouble() : otherwise.moneyScale();
        Bars bars = otherwise == null ? null : otherwise.bars();
        if (o.has("bars")) {
            JsonObject b = o.getAsJsonObject("bars");
            List<Double> offers = new ArrayList<>();
            if (b.has("offers")) for (JsonElement e : b.getAsJsonArray("offers")) offers.add(e.getAsDouble());
            else offers.addAll(bars.offers());
            bars = new Bars(
                    Price.read(b.has("price") ? b.getAsJsonObject("price") : new JsonObject(), bars == null ? Price.USUAL : bars.price()),
                    offers,
                    b.has("price_band") ? b.get("price_band").getAsDouble() : bars.priceBand(),
                    b.has("opinion_step") ? b.get("opinion_step").getAsInt() : bars.opinionStep(),
                    b.has("low_offer_steps") ? b.get("low_offer_steps").getAsInt() : bars.lowOffer(),
                    b.has("insult_steps") ? b.get("insult_steps").getAsInt() : bars.insult(),
                    b.has("generous_steps") ? b.get("generous_steps").getAsInt() : bars.generous(),
                    b.has("influence_share") ? b.get("influence_share").getAsDouble() : bars.influenceShare(),
                    Trade.read(b, bars == null ? Trade.USUAL : bars.trade()),
                    b.has("tribes_head") ? b.get("tribes_head").getAsInt() : bars == null ? 33 : bars.tribes(),
                    dev.primordia.core.civ.war.CityDefence.Weights.read(b.has("defenders") ? b.getAsJsonObject("defenders") : new JsonObject(), bars == null ? dev.primordia.core.civ.war.CityDefence.Weights.USUAL : bars.defenders()),
                    dev.primordia.core.civ.vehicle.CrowdTuning.read(b.has("crowd") ? b.getAsJsonObject("crowd") : new JsonObject(), bars == null ? dev.primordia.core.civ.vehicle.CrowdTuning.USUAL : bars.crowd()),
                    dev.primordia.core.civ.rival.MoveTuning.read(b.has("moves") ? b.getAsJsonObject("moves") : new JsonObject(), bars == null ? dev.primordia.core.civ.rival.MoveTuning.USUAL : bars.moves()));
        }
        Dealings dealings = otherwise == null ? null : otherwise.dealings();
        if (o.has("dealings")) dealings = readDealings(o.getAsJsonObject("dealings"), dealings);
        return new CivTuning(scale, bars, dealings);
    }

    private static Dealings readDealings(JsonObject d, Dealings was) {
        List<Double> gifts = new ArrayList<>();
        if (d.has("gifts")) for (JsonElement e : d.getAsJsonArray("gifts")) gifts.add(e.getAsDouble());
        else gifts.addAll(was.gifts());
        return new Dealings(gifts,
                d.has("gift_per_point") ? d.get("gift_per_point").getAsDouble() : was.giftPerPoint(),
                d.has("treaty_gift_share") ? d.get("treaty_gift_share").getAsInt() : was.treatyGiftShare(),
                d.has("word_steps") ? d.get("word_steps").getAsInt() : was.wordSteps(),
                d.has("pact_pays") ? d.get("pact_pays").getAsDouble() : was.pactPays(),
                d.has("pact_break") ? d.get("pact_break").getAsDouble() : was.pactBreak(),
                d.has("pact_from") ? d.get("pact_from").getAsInt() : was.pactFrom(),
                d.has("pact_sure") ? d.get("pact_sure").getAsInt() : was.pactSure(),
                d.has("pact_most") ? d.get("pact_most").getAsDouble() : was.pactMost(),
                d.has("tribute_per_level") ? d.get("tribute_per_level").getAsDouble() : was.tributePerLevel(),
                d.has("hire_from") ? d.get("hire_from").getAsInt() : was.hireFrom(),
                d.has("raid_reach") ? d.get("raid_reach").getAsInt() : was.raidReach(),
                d.has("demand_days") ? d.get("demand_days").getAsInt() : was.demandDays(),
                d.has("refuse_steps") ? d.get("refuse_steps").getAsInt() : was.refuseSteps(),
                d.has("spare_days") ? d.get("spare_days").getAsInt() : was.spareDays(),
                d.has("pause_days") ? d.get("pause_days").getAsInt() : was.pauseDays());
    }

    private static CivTuning bundled() {
        try (InputStream in = CivTuning.class.getResourceAsStream("/data/primordia/" + FILE)) {
            if (in == null) throw new IllegalStateException("No " + FILE);
            return read(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

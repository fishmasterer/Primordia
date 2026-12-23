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
 */
public record CivTuning(double moneyScale, Bars bars) {
    /** The file, in {@code data/primordia}. */
    public static final String FILE = "civ_tuning.json";

    /**
     * @param pricePerLevel  a city's usual price is this many times its level, before {@code moneyScale}
     * @param merchantPrice  and this many times that for a Merchant city
     * @param rollLow        the least of the usual price a city may want on a day
     * @param rollHigh       the most
     * @param offers         the offers a town may pick from, as shares of the usual price, lowest first
     * @param priceBand      how far off an offer may be before the city takes it badly, or well, before {@code moneyScale}
     * @param opinionStep    one step of opinion on the relation meter
     * @param lowOffer       steps for an offer refused as too low
     * @param insult         steps for one that is far too low
     * @param generous       steps for one that is far more than it wanted
     */
    public record Bars(double pricePerLevel, double merchantPrice, double rollLow, double rollHigh, List<Double> offers, double priceBand,
                       int opinionStep, int lowOffer, int insult, int generous) {
        public Bars {
            offers = List.copyOf(offers);
            if (pricePerLevel <= 0 || merchantPrice <= 0 || rollLow <= 0 || rollHigh < rollLow || priceBand < 0)
                throw new IllegalArgumentException("a price must be above 0, and its roll run from low to high");
            if (offers.isEmpty() || offers.size() > MAX_OFFERS) throw new IllegalArgumentException("1 to " + MAX_OFFERS + " offers");
            for (double o : offers) if (!(o > 0)) throw new IllegalArgumentException("every offer is above 0");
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

    /** Reads a file, taking what it leaves out from {@code otherwise}. Throws if a number is missing its sense. */
    static CivTuning read(JsonElement file, CivTuning otherwise) {
        JsonObject o = file.getAsJsonObject();
        double scale = o.has("money_scale") ? o.get("money_scale").getAsDouble() : otherwise.moneyScale();
        Bars bars = otherwise == null ? null : otherwise.bars();
        if (o.has("bars")) {
            JsonObject b = o.getAsJsonObject("bars");
            JsonArray roll = b.has("price_roll") ? b.getAsJsonArray("price_roll") : null;
            List<Double> offers = new ArrayList<>();
            if (b.has("offers")) for (JsonElement e : b.getAsJsonArray("offers")) offers.add(e.getAsDouble());
            else offers.addAll(bars.offers());
            bars = new Bars(
                    b.has("price_per_level") ? b.get("price_per_level").getAsDouble() : bars.pricePerLevel(),
                    b.has("merchant_price") ? b.get("merchant_price").getAsDouble() : bars.merchantPrice(),
                    roll != null ? roll.get(0).getAsDouble() : bars.rollLow(),
                    roll != null ? roll.get(1).getAsDouble() : bars.rollHigh(),
                    offers,
                    b.has("price_band") ? b.get("price_band").getAsDouble() : bars.priceBand(),
                    b.has("opinion_step") ? b.get("opinion_step").getAsInt() : bars.opinionStep(),
                    b.has("low_offer_steps") ? b.get("low_offer_steps").getAsInt() : bars.lowOffer(),
                    b.has("insult_steps") ? b.get("insult_steps").getAsInt() : bars.insult(),
                    b.has("generous_steps") ? b.get("generous_steps").getAsInt() : bars.generous());
        }
        return new CivTuning(scale, bars);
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

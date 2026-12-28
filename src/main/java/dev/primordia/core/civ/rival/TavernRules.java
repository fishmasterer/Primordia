package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityWards;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.core.civ.war.Troop;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.Function;

/**
 * A rival city's tavern (docs/city-folk.md): every town and city has one, in the back of its Playhouse. As in Bannerlord its keeper knows who
 * looks for work, has a band of soldiers for hire from some other people, buys captives and hears what other cities pay.
 */
public final class TavernRules {
    private TavernRules() {}

    /** Hired soldiers cost this many times a recruit, as in Bannerlord. */
    public static final int DEAR = 3;
    /** The ranks a band can have, and how many threes ({@link Offers#BAND}) it comes in. */
    public static final int LEAST_TIER = 2, MOST_TIER = 4, FEWEST = 2, MOST = 4;
    /** Where a town's standing keeps which band it hired last, plus one ({@link CityStanding#progress}). */
    public static final String ROUTE = "tavern", HIRED = "hired";

    private static final List<CityWards.Kind> GIVES_WAY = List.of(CityWards.Kind.HOMES, CityWards.Kind.HOMES_GARDEN, CityWards.Kind.SHOPS, CityWards.Kind.GARDENS);

    /**
     * The ward a city keeps its Playhouse in, by its place among the wards: the first of its houses, or of what else can give way. None if its
     * holder has put one up somewhere, or in a village, which has no wards.
     *
     * @param own    what the city's own people build in each ward
     * @param placed what its holder has put in some of them
     */
    public static Optional<Integer> ward(List<CityWards.Kind> own, Map<Integer, CityWards.Kind> placed) {
        if (placed.containsValue(CityWards.Kind.TAVERN)) return Optional.empty();
        for (CityWards.Kind k : GIVES_WAY) for (int i = 0; i < own.size(); i++) if (own.get(i) == k && !placed.containsKey(i)) return Optional.of(i);
        return Optional.empty();
    }

    /** A band that waits in a tavern: what they are, and how many. */
    public record Band(Troop troop, int count) {}

    /**
     * The band of a window of days, the same for everybody who asks.
     *
     * @param lines what somebody of their people starts as
     * @param next  what each can become
     */
    public static Optional<Band> band(long seed, List<Troop> lines, Function<Troop, List<Troop>> next) {
        List<Troop> from = lines.stream().filter(t -> !t.elite()).toList();
        if (from.isEmpty()) from = lines;
        if (from.isEmpty()) return Optional.empty();
        Random r = new Random(seed);
        Troop t = from.get(r.nextInt(from.size()));
        for (int tier = LEAST_TIER + r.nextInt(MOST_TIER - LEAST_TIER + 1); t.tier() < tier; ) {
            List<Troop> up = next.apply(t);
            if (up.isEmpty()) break;
            t = up.get(r.nextInt(up.size()));
        }
        return Optional.of(new Band(t, Offers.BAND * (FEWEST + r.nextInt(MOST - FEWEST + 1))));
    }

    public static long seed(long city, long window) {
        long h = city * 0x9E3779B97F4A7C15L ^ (window + 1) * 0xC2B2AE3D27D4EB4FL;
        return h ^ h >>> 31;
    }

    /** What a band costs, before the money scale. */
    public static double price(Band b) {
        return DEAR * b.count() * Offers.price(b.troop(), false);
    }
}

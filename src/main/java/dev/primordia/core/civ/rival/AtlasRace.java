package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * What the Atlas tells of the race for the cities (docs/atlas.md): who holds how many of those that count, and who is winning which.
 * Pure: the mod side fills these from {@link CityRace} and the screen draws them.
 */
public final class AtlasRace {
    private AtlasRace() {}

    /**
     * One way of winning a city that somebody leads.
     *
     * @param points how far they are, 0 to {@link RivalCityRules#JOIN}
     * @param who    what to call them; {@code colour} theirs, 0xRRGGBB
     */
    public record Lead(Bar bar, int points, String who, int colour, boolean yours) {}

    /**
     * Whoever holds cities that count, once the town knows of one of them.
     *
     * @param cities   how many, also those the town hasn't met
     * @param standing how they feel about the town, -100 to 100
     */
    public record Nation(String name, int colour, int cities, int standing, boolean yours) {}

    /** @param total how many cities count toward the end of the stage */
    public record Tally(int total, List<Nation> nations) {
        public static final Tally NONE = new Tally(0, List.of());

        /** Yours first, then whoever holds the most. Those with none are left out, unless they are you. */
        public Tally {
            nations = nations.stream().filter(n -> n.yours() || n.cities() > 0)
                    .sorted(Comparator.comparing((Nation n) -> !n.yours()).thenComparing(n -> -n.cities()).thenComparing(Nation::name)).toList();
        }

        public int yours() {
            return nations.stream().filter(Nation::yours).mapToInt(Nation::cities).sum();
        }

        public List<Nation> others() {
            return nations.stream().filter(n -> !n.yours()).toList();
        }

        /** The colour of whoever holds each city that counts, nation by nation; {@code unknown} for those of nobody the town has met. */
        public List<Integer> squares(int unknown) {
            List<Integer> out = new ArrayList<>();
            for (Nation n : nations) for (int i = 0; i < n.cities() && out.size() < total; i++) out.add(n.colour());
            while (out.size() < total) out.add(unknown);
            return out;
        }
    }

    /** The lead that is furthest along, which a city's name shows. */
    public static Optional<Lead> furthest(List<Lead> leads) {
        return leads.stream().max(Comparator.comparingInt(Lead::points));
    }

    /** What others lead at a city the town holds, the most pressing first. */
    public static List<Lead> threats(List<Lead> leads) {
        return leads.stream().filter(l -> !l.yours()).sorted(Comparator.comparingInt((Lead l) -> -l.points())).toList();
    }

    /** Points {@code step} apart along a line of points on the screen, its two ends not among them. */
    public static List<double[]> dots(List<double[]> line, double step) {
        List<double[]> out = new ArrayList<>();
        double next = step, whole = 0, gone = 0;
        for (int i = 1; i < line.size(); i++) whole += far(line, i);
        for (int i = 1; i < line.size(); i++) {
            double[] a = line.get(i - 1), b = line.get(i);
            double piece = far(line, i);
            for (; next <= gone + piece && next < whole - step / 2; next += step) {
                double k = (next - gone) / piece;
                out.add(new double[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k});
            }
            gone += piece;
        }
        return out;
    }

    private static double far(List<double[]> line, int i) {
        return Math.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]);
    }
}

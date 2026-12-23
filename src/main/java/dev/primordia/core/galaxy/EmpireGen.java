package dev.primordia.core.galaxy;

import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.Temperament;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;

/**
 * The empires of a galaxy, worked out from the world seed: one for every {@link #STARS_EACH} stars, the written ones
 * ({@code data/<ns>/empires}) among them and nearest home. The Gloam aren't counted: theirs are the stars round the
 * centre ({@link Galaxy#gloam}). The same seed, size and data always give the same empires.
 */
public final class EmpireGen {
    private EmpireGen() {}

    public static final int STARS_EACH = 12, MAX_START = 4;
    /** Ids of the empires made here are this and a number. */
    public static final String ID = "primordia:realm_";

    /**
     * An empire and the stars it begins with.
     *
     * @param home   its home star, which no other empire ever takes
     * @param stars  every star it begins with, home first
     * @param people the seed its species is made from; 0 for a written empire, whose people have a design
     */
    public record Realm(String id, Empire empire, int home, List<Integer> stars, long people) {
        public Realm {
            stars = List.copyOf(stars);
        }
    }

    private static final String[] FIRST = {"Or", "Tha", "Kel", "Vi", "Mor", "Ze", "Ash", "Bru", "Ily", "Quo", "Sar", "Dre", "Nul", "Fa", "Ghe", "Pry", "Ulu", "Cae"};
    private static final String[] LAST = {"veth", "ruun", "dari", "mosk", "lian", "zhar", "tesh", "nori", "quil", "bane", "sith", "olan", "rek", "wyn", "gath", "mere"};

    /** Whether an empire may hold a star: one with no part in the story, nothing odd about it, outside the Gloam's seventh. */
    public static boolean holdable(Galaxy g, Star s) {
        return s.role() == Star.Role.NONE && s.kind() != Star.Kind.BLACK_HOLE && s.kind() != Star.Kind.YOUNG && !g.gloam(s);
    }

    /** The core's empires. @param written the empires in the data, by id, the Gloam's included or not */
    public static Map<String, Realm> generate(Galaxy galaxy, long seed, Map<String, Empire> written) {
        Galaxy g = galaxy.core(); // so a world given a Reach keeps the empires it had
        SplittableRandom r = new SplittableRandom(seed ^ 0x3C6EF372FE94F82BL);
        Map<String, Integer> bearings = new TreeMap<>();
        written.forEach((id, e) -> { if (!e.core()) bearings.put(id, e.angle()); });
        Map<String, Integer> homes = new TreeMap<>();
        g.empireStars(bearings).forEach((star, id) -> homes.put(id, star));
        double near = homes.values().stream().mapToDouble(a -> g.home().distance(g.stars().get(a))).max().orElse(DriveRange.FAR);

        // Homes for the rest: spread out, on stars with planets, and further from home than the written ones.
        int wanted = Math.max(0, g.size() / STARS_EACH - homes.size());
        List<Star> pool = new ArrayList<>(g.stars().stream().filter(s -> holdable(g, s) && !homes.containsValue(s.address()) && !s.planets().isEmpty()).toList());
        Collections.shuffle(pool, new Random(r.nextLong()));
        List<Star> taken = new ArrayList<>(homes.values().stream().map(g.stars()::get).toList());
        List<Star> made = new ArrayList<>();
        for (double apart = 34; made.size() < wanted && apart >= 0; apart -= 2)
            for (Star s : pool) {
                if (made.size() >= wanted) break;
                double gap = apart;
                if (g.home().distance(s) <= near || taken.stream().anyMatch(o -> o.address() == s.address() || o.distance(s) < gap)) continue;
                taken.add(s);
                made.add(s);
            }

        List<String> kinds = new TreeMap<>(Temperament.REGISTRY.all()).entrySet().stream().filter(e -> e.getValue().common()).map(Map.Entry::getKey).toList();
        List<String> deck = new ArrayList<>();
        Set<String> names = new HashSet<>();
        Map<String, Empire> empires = new LinkedHashMap<>();
        Map<String, Long> people = new LinkedHashMap<>();
        for (String id : homes.keySet()) empires.put(id, written.get(id));
        double hue = r.nextDouble();
        for (int i = 0; i < made.size(); i++) {
            if (deck.isEmpty()) { // every temperament comes up before any comes up again
                deck.addAll(kinds);
                Collections.shuffle(deck, new Random(r.nextLong()));
            }
            String trait = deck.isEmpty() ? "" : deck.remove(0);
            Temperament t = Temperament.of(trait);
            String word = word(r);
            while (!names.add(word)) word = word(r);
            String title = t.titles().isEmpty() ? "Empire" : t.titles().get(r.nextInt(t.titles().size()));
            hue += 0.6180339887; // golden steps, so neighbours in the list are far apart in colour
            int colour = Colours.hsb(hue, 0.45 + 0.35 * r.nextDouble(), 0.75 + 0.2 * r.nextDouble());
            String craves = Spice.values()[r.nextInt(Spice.values().length)].id;
            String id = ID + (i + 1);
            empires.put(id, new Empire("the " + word + " " + title, trait, colour, "", craves, List.of(), 0, t.blurb()));
            homes.put(id, made.get(i).address());
            people.put(id, r.nextLong() | 1);
        }

        // Starting stars, one round at a time so nobody is boxed in by whoever came first.
        Set<Integer> held = new HashSet<>(homes.values());
        Map<String, List<Integer>> stars = new LinkedHashMap<>();
        Map<String, Integer> start = new LinkedHashMap<>();
        for (String id : empires.keySet()) {
            stars.put(id, new ArrayList<>(List.of(homes.get(id))));
            start.put(id, 1 + r.nextInt(MAX_START));
        }
        for (int round = 1; round < MAX_START; round++)
            for (String id : empires.keySet()) {
                if (start.get(id) <= round) continue;
                nearestFree(g, stars.get(id), held).ifPresent(s -> {
                    held.add(s.address());
                    stars.get(id).add(s.address());
                });
            }
        Map<String, Realm> out = new LinkedHashMap<>();
        empires.forEach((id, e) -> out.put(id, new Realm(id, e, homes.get(id), stars.get(id), people.getOrDefault(id, 0L))));
        return out;
    }

    /** The free star an empire holding {@code mine} would settle next: the nearest to any of its own, within reach. */
    static Optional<Star> nearestFree(Galaxy g, List<Integer> mine, Set<Integer> held) {
        return g.stars().stream().filter(s -> holdable(g, s) && !held.contains(s.address()) && EmpireLand.gap(g, s, mine) <= EmpireLand.REACH)
                .min(Comparator.comparingDouble((Star s) -> EmpireLand.gap(g, s, mine)).thenComparingInt(Star::address));
    }

    private static String word(SplittableRandom r) {
        return FIRST[r.nextInt(FIRST.length)] + LAST[r.nextInt(LAST.length)];
    }

    /** Hue, saturation and brightness to RRGGBB. */
    private static final class Colours {
        static int hsb(double h, double s, double b) {
            double[] rgb = new double[3];
            for (int i = 0; i < 3; i++) {
                double k = (5 - 2 * i + (h - Math.floor(h)) * 6) % 6;
                rgb[i] = b - b * s * Math.max(0, Math.min(1, Math.min(k, 4 - k)));
            }
            return (int) Math.round(rgb[0] * 255) << 16 | (int) Math.round(rgb[1] * 255) << 8 | (int) Math.round(rgb[2] * 255);
        }
    }
}

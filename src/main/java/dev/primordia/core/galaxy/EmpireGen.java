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
 *
 * <p>Those of the {@link Reach} are made after the core's, shell by shell ({@link #reach}), so none of them changes when
 * a world is given more shells.
 */
public final class EmpireGen {
    private EmpireGen() {}

    public static final int STARS_EACH = 12, MAX_START = 4;
    /** Ids of the empires made here are this and a number. */
    public static final String ID = "primordia:realm_";
    /** Ids of the Reach's are this and their home star's address. */
    public static final String REACH = ID + "r";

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

    /**
     * The written empires as they are in one world. One with {@link Empire#names} takes a name from them and gives up its
     * design, so its people are made from {@link #castPeople}; its temperament, colour, posts and favours stay. A favour's text
     * may name another empire by its id in braces, and has that empire's name here put in.
     *
     * @param vary false for a world from before names varied: everyone keeps the name and body they had there
     */
    public static Map<String, Empire> cast(Map<String, Empire> written, long seed, boolean vary) {
        Map<String, String> names = new LinkedHashMap<>();
        written.forEach((id, e) -> names.put(id, vary && !e.names().isEmpty() ? e.names().get(draws(seed, id).nextInt(e.names().size())) : e.name()));
        Map<String, Empire> out = new LinkedHashMap<>();
        written.forEach((id, e) -> out.put(id, new Empire(names.get(id), e.trait(), e.colour(), vary && !e.names().isEmpty() ? "" : e.body(), e.craves(), e.posts(), e.angle(),
                e.blurb(), e.favours().stream().map(f -> f.withChain(f.chain(), named(f.text(), names))).toList(), e.names())));
        return Collections.unmodifiableMap(out);
    }

    /** The seed a written empire's people are made from, in a world where they have no design. */
    public static long castPeople(long seed, String id) {
        SplittableRandom r = draws(seed, id);
        r.nextLong(); // the name's
        return r.nextLong() | 1;
    }

    /** Each empire has its own draws, so one that a data pack adds changes none of the others. */
    private static SplittableRandom draws(long seed, String id) {
        return new SplittableRandom(seed ^ id.hashCode() * 0x9E3779B97F4A7C15L);
    }

    private static String named(String text, Map<String, String> names) {
        for (var n : names.entrySet()) text = text.replace("{" + n.getKey() + "}", n.getValue());
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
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

    /**
     * The Reach's empires, as many for its stars as in the core. Each shell's are worked out from the seed, the shell's
     * number and the homes before it. They begin only with stars of their own shell, so more shells later take no star a
     * town or a planet's people already have, and nothing here depends on the core's empires, which data packs may change.
     */
    public static Map<String, Realm> reach(Galaxy g, long seed) {
        Map<String, Realm> out = new LinkedHashMap<>();
        Set<Integer> homes = new HashSet<>(), held = new HashSet<>();
        List<String> kinds = new TreeMap<>(Temperament.REGISTRY.all()).entrySet().stream().filter(e -> e.getValue().common()).map(Map.Entry::getKey).toList();
        Set<String> names = new HashSet<>();
        List<String> deck = new ArrayList<>();
        for (int k = 0; k < g.shells(); k++) {
            // Where they are has its own draws, so new temperaments or titles may rename empires but move none.
            SplittableRandom r = new SplittableRandom((seed ^ 0x1F83D9ABFB41BD6BL) + k * 0x9E3779B97F4A7C15L), looks = new SplittableRandom(r.nextLong());
            deck.clear();
            List<Star> shell = g.shell(k), made = new ArrayList<>();
            int wanted = shell.size() / STARS_EACH, first = shell.get(0).address(), last = shell.get(shell.size() - 1).address();
            List<Star> pool = new ArrayList<>(shell.stream().filter(s -> holdable(g, s) && !s.planets().isEmpty()).toList());
            Collections.shuffle(pool, new Random(r.nextLong()));
            for (double apart = 34; made.size() < wanted && apart >= 0; apart -= 2)
                for (Star s : pool) {
                    if (made.size() >= wanted) break;
                    if (homes.contains(s.address()) || apart > 0 && g.near(s, apart).stream().anyMatch(o -> homes.contains(o.address()))) continue;
                    homes.add(s.address());
                    held.add(s.address());
                    made.add(s);
                }
            Map<String, Empire> empires = new LinkedHashMap<>();
            Map<String, List<Integer>> stars = new LinkedHashMap<>();
            Map<String, Integer> start = new LinkedHashMap<>();
            Map<String, Long> people = new LinkedHashMap<>();
            for (Star s : made) {
                if (deck.isEmpty()) {
                    deck.addAll(kinds);
                    Collections.shuffle(deck, new Random(looks.nextLong()));
                }
                String trait = deck.isEmpty() ? "" : deck.remove(0), name = "";
                Temperament t = Temperament.of(trait);
                for (int tries = 0; tries < 50; tries++) { // two alike far apart do no harm, and there are tens of thousands to draw from
                    String title = t.titles().isEmpty() ? "Empire" : t.titles().get(looks.nextInt(t.titles().size()));
                    name = "the " + FIRST[looks.nextInt(FIRST.length)] + FIRST[looks.nextInt(FIRST.length)].toLowerCase(java.util.Locale.ROOT) + LAST[looks.nextInt(LAST.length)] + " " + title;
                    if (names.add(name)) break;
                }
                int colour = Colours.hsb(looks.nextDouble(), 0.45 + 0.35 * looks.nextDouble(), 0.75 + 0.2 * looks.nextDouble());
                String id = REACH + s.address();
                empires.put(id, new Empire(name, trait, colour, "", Spice.values()[looks.nextInt(Spice.values().length)].id, List.of(), 0, t.blurb()));
                stars.put(id, new ArrayList<>(List.of(s.address())));
                start.put(id, 1 + r.nextInt(MAX_START));
                people.put(id, r.nextLong() | 1);
            }
            for (int round = 1; round < MAX_START; round++)
                for (String id : empires.keySet()) {
                    if (start.get(id) <= round) continue;
                    nearestFree(g, stars.get(id), held, first, last).ifPresent(s -> {
                        held.add(s.address());
                        stars.get(id).add(s.address());
                    });
                }
            empires.forEach((id, e) -> out.put(id, new Realm(id, e, stars.get(id).get(0), stars.get(id), people.get(id))));
        }
        return out;
    }

    /** {@link #nearestFree(Galaxy, List, Set)}, among the stars of one shell. */
    private static Optional<Star> nearestFree(Galaxy g, List<Integer> mine, Set<Integer> held, int first, int last) {
        return mine.stream().flatMap(a -> g.near(g.stars().get(a), EmpireLand.REACH).stream())
                .filter(s -> s.address() >= first && s.address() <= last && holdable(g, s) && !held.contains(s.address()))
                .min(Comparator.comparingDouble((Star s) -> EmpireLand.gap(g, s, mine)).thenComparingInt(Star::address));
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

package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityKit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * How rival cities make civilizations ({@code docs/civilizations.md}): which cities stand together, which is the capital, and
 * who comes after it. Works from cities and their places alone, whoever put them there. Every tie is broken by city id, so the
 * same cities always give the same civilizations. Pure.
 */
public final class CivilizationRules {
    private CivilizationRules() {}

    /** The fewest and the most cities a civilization starts with. */
    public static final int LEAST = 2, MOST = 3;
    /** Of every 7 cities, 3 civilizations: 3, 2 and 2. */
    private static final double PER_CITY = 3 / 7.0;

    /** How many cities each civilization gets when {@code cities} are shared out, the larger first; one city alone makes none. */
    public static List<Integer> sizes(int cities) {
        if (cities < LEAST) return List.of();
        int n = (int) Math.round(cities * PER_CITY);
        n = Math.max((cities + MOST - 1) / MOST, Math.min(cities / LEAST, n));
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(cities / n + (i < cities % n ? 1 : 0));
        return out;
    }

    /** How far, in blocks, a city may be from the nearest other of its civilization. */
    public static final int FARTHEST = 1500;

    /**
     * Shares out cities of one world between civilizations so that neighbours stand together. A city with none within
     * {@link #FARTHEST} is in no group.
     */
    public static List<List<RivalCity>> group(Collection<RivalCity> cities) {
        return group(cities, Rings.USUAL);
    }

    public static List<List<RivalCity>> group(Collection<RivalCity> cities, Rings rings) {
        List<RivalCity> rest = new ArrayList<>(cities);
        rest.sort(Comparator.comparing(RivalCity::id));
        List<List<RivalCity>> out = new ArrayList<>();
        while (!rest.isEmpty()) {
            // Cities that can be reached from one another in steps that are short enough: rings far apart are shared out each by itself.
            List<RivalCity> near = new ArrayList<>(List.of(rest.remove(0)));
            for (int i = 0; i < near.size(); i++) {
                RivalCity from = near.get(i);
                for (RivalCity c : List.copyOf(rest)) if (between(from, c) <= rings.wide(FARTHEST) && rest.remove(c)) near.add(c);
            }
            near.sort(Comparator.comparing(RivalCity::id));
            for (List<RivalCity> g : share(near)) {
                List<RivalCity> close = g.stream().filter(c -> g.stream().anyMatch(o -> o != c && between(o, c) <= rings.wide(FARTHEST))).toList();
                if (close.size() >= LEAST) out.add(close);
            }
        }
        return out;
    }

    private static List<List<RivalCity>> share(List<RivalCity> left) {
        List<List<RivalCity>> out = new ArrayList<>();
        // The city farthest from the rest picks its nearest neighbours first, so that nobody is left with a far one.
        for (int size : sizes(left.size())) {
            double cx = left.stream().mapToInt(RivalCity::x).average().orElse(0), cz = left.stream().mapToInt(RivalCity::z).average().orElse(0);
            RivalCity first = left.get(0);
            for (RivalCity c : left) if (Math.hypot(c.x() - cx, c.z() - cz) > Math.hypot(first.x() - cx, first.z() - cz)) first = c;
            RivalCity from = first;
            List<RivalCity> g = new ArrayList<>(left.stream().sorted(Comparator.comparingDouble((RivalCity c) -> c == from ? -1 : between(from, c))).limit(size).toList());
            left.removeAll(g);
            out.add(g);
        }
        // Then cities change places for as long as that brings neighbours closer.
        while (improved(out)) { }
        return out;
    }

    private static boolean improved(List<List<RivalCity>> groups) {
        for (int a = 0; a < groups.size(); a++)
            for (int b = 0; b < groups.size(); b++) {
                List<RivalCity> ga = groups.get(a), gb = groups.get(b);
                if (a == b) continue;
                for (int i = 0; i < ga.size(); i++) {
                    double was = apart(ga) + apart(gb);
                    if (ga.size() > gb.size()) {
                        RivalCity c = ga.remove(i);
                        gb.add(c);
                        if (apart(ga) + apart(gb) < was - 0.5) return true;
                        gb.remove(gb.size() - 1);
                        ga.add(i, c);
                    }
                    for (int j = 0; j < gb.size(); j++) {
                        RivalCity c = ga.get(i), d = gb.get(j);
                        ga.set(i, d);
                        gb.set(j, c);
                        if (apart(ga) + apart(gb) < was - 0.5) return true;
                        ga.set(i, c);
                        gb.set(j, d);
                    }
                }
            }
        return false;
    }

    /** Cities that found a civilization of their own past a town's ring, the most remote of them, if at least so many others are left to join those there. */
    public static final int REMOTE = 3;

    /** Where cities past a ring belong: those that found a civilization of their own, and the others by the place in the list of the one each joins. */
    public record Joined(List<RivalCity> fresh, java.util.Map<RivalCity, Integer> to) {}

    /**
     * Shares out the cities past a ring: the most remote and its nearest neighbours are a civilization of their own, and each of the rest joins the
     * nearest there is that has room. All of them end up about as large.
     *
     * @param there the cities of each civilization there already
     */
    public static Joined join(Collection<RivalCity> far, List<List<RivalCity>> there) {
        List<RivalCity> rest = new ArrayList<>(far);
        rest.sort(Comparator.comparing(RivalCity::id));
        if (there.isEmpty()) return new Joined(List.of(), java.util.Map.of());
        List<RivalCity> fresh = new ArrayList<>();
        if (rest.size() >= 2 * REMOTE) {
            RivalCity most = rest.stream().max(Comparator.comparingDouble(c -> there.stream().mapToDouble(g -> nearest(c, g)).min().orElse(0))).orElseThrow();
            rest.stream().sorted(Comparator.comparingDouble((RivalCity c) -> c == most ? -1 : between(most, c))).limit(REMOTE).forEach(fresh::add);
            rest.removeAll(fresh);
        }
        int[] size = there.stream().mapToInt(List::size).toArray();
        int all = rest.size();
        for (int n : size) all += n;
        int room = (all + size.length - 1) / size.length;
        java.util.Map<RivalCity, Integer> to = new java.util.LinkedHashMap<>();
        while (!rest.isEmpty()) {
            RivalCity next = null;
            int side = -1;
            double least = Double.MAX_VALUE;
            for (RivalCity c : rest) for (int i = 0; i < size.length; i++) {
                double d = nearest(c, there.get(i));
                if (size[i] < room && d < least) {
                    least = d;
                    next = c;
                    side = i;
                }
            }
            to.put(next, side);
            size[side]++;
            rest.remove(next);
        }
        return new Joined(fresh, to);
    }

    private static double nearest(RivalCity c, List<RivalCity> cities) {
        return cities.stream().mapToDouble(o -> between(c, o)).min().orElse(1e9);
    }

    /** All the ways between the cities of a group, added up. */
    static double apart(List<RivalCity> g) {
        double sum = 0;
        for (int i = 0; i < g.size(); i++) for (int j = i + 1; j < g.size(); j++) sum += between(g.get(i), g.get(j));
        return sum;
    }

    private static double between(RivalCity a, RivalCity b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    /** The city to rule: the largest, by level, then citizens. A Hermit only if there is no other, as its chief keeps out of all dealings. */
    public static Optional<RivalCity> largest(Collection<RivalCity> cities) {
        return cities.stream().max(Comparator.comparing((RivalCity c) -> c.trait() != RivalTrait.HERMIT).thenComparingInt(RivalCity::level).thenComparingInt(RivalCity::citizens).thenComparing(RivalCity::id, Comparator.reverseOrder()));
    }

    /** A new civilization of these cities, unlike those there already in name and, as far as there are colours, in colour. */
    public static Civilization found(List<RivalCity> cities, Collection<Civilization> others) {
        RivalCity capital = largest(cities).orElseThrow();
        Set<String> names = new HashSet<>(), colours = new HashSet<>();
        Set<UUID> ids = new HashSet<>();
        for (Civilization o : others) {
            ids.add(o.id());
            names.add(o.name());
            if (o.dim().equals(capital.dim()) && !o.fallen()) colours.add(CityKit.nearestColour(o.colour()));
        }
        long seed = capital.id().getMostSignificantBits() ^ capital.id().getLeastSignificantBits();
        UUID id = new UUID(seed * 0x9E3779B97F4A7C15L, ids.size());
        while (ids.contains(id)) id = new UUID(id.getMostSignificantBits() + 1, id.getLeastSignificantBits());
        List<RivalCity> order = new ArrayList<>(cities);
        order.sort(Comparator.comparing((RivalCity c) -> !c.id().equals(capital.id())).thenComparing(RivalCity::id));
        List<Civilization.Member> members = order.stream().map(c -> new Civilization.Member(c.id(), 0)).toList();
        return new Civilization(id, capital.dim(), name(seed, names), colour(order, colours), capital.founded(), capital.id(), 0, members, List.of());
    }

    /** The capital's own colour, else that of another of its cities, else any that is still free. */
    private static int colour(List<RivalCity> cities, Set<String> taken) {
        for (RivalCity c : cities) if (!taken.contains(CityKit.nearestColour(c.colour()))) return c.colour();
        for (int rgb : CityKit.HIGHLIGHTS) if (!taken.contains(CityKit.nearestColour(rgb))) return rgb;
        return cities.get(0).colour();
    }

    private static final String[] FIRST = {"Aur", "Bel", "Cas", "Dor", "Esk", "Fal", "Gal", "Hesh", "Ist", "Kar", "Lor", "Mar", "Nor", "Osk", "Per",
            "Rhen", "Sar", "Tal", "Umb", "Val", "Wes", "Yss", "Zeph"};
    private static final String[] LAST = {"ia", "mark", "land", "ania", "eth", "onia", "ur", "esh"};

    private static String name(long seed, Set<String> taken) {
        Random r = new Random(seed ^ 0x436976696C6EL);
        String n = "";
        for (int i = 0; i < 64; i++) {
            n = FIRST[r.nextInt(FIRST.length)] + LAST[r.nextInt(LAST.length)];
            if (!taken.contains(n)) return n;
        }
        return n;
    }

    /**
     * Whoever rules now: itself while its capital is still its own, else under a new ruler in the largest city left, one that
     * answers to no other city if there is one.
     */
    public static Civilization ruled(Civilization c, List<RivalCity> cities, Set<UUID> absorbed) {
        if (c.fallen() || c.has(c.capital())) return c;
        List<RivalCity> free = cities.stream().filter(x -> c.has(x.id()) && !absorbed.contains(x.id())).toList();
        return largest(free.isEmpty() ? cities.stream().filter(x -> c.has(x.id())).toList() : free).map(x -> c.withCapital(x.id(), c.reign() + 1)).orElse(c);
    }

    // ---- words ----------------------------------------------------------------------------------------------------

    /**
     * What a city's card says of the civilization it is in.
     *
     * @param others the names of its other cities that the town has met, and {@code unmet} how many it hasn't
     */
    public static String line(String name, String capital, boolean isCapital, List<String> others, int unmet) {
        if (!isCapital) return "A city of " + name + ". Its ruler sits in " + (capital.isEmpty() ? "a city you haven't met" : capital)
                + " and settles war, peace and tribute for it";
        List<String> with = new ArrayList<>(others);
        if (unmet > 0) with.add(unmet + (unmet == 1 ? " city" : " cities") + " you haven't met");
        String all = with.size() < 2 ? String.join("", with) : String.join(", ", with.subList(0, with.size() - 1)) + " and " + with.get(with.size() - 1);
        return "The capital of " + name + ". Its ruler settles war, peace and tribute for " + all + " too";
    }
}

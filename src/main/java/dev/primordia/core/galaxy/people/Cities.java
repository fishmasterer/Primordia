package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.rival.RivalTrait;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The cities of a planet's people and the nations that hold them (docs/planet-peoples.md, "Cities"): one of each on a
 * {@code CITY} world, three to five cities of two or three nations on a {@code NATIONS} world. Spore's civilisations
 * on a planet ({@code cCivData}): a colour, wealth, and cities that change hands.
 *
 * @param pacts   one for each two nations
 * @param marches war parties on the road, sent this dawn; the next one settles any that nobody saw arrive
 * @param calm    dawns since any two nations left were at war
 * @param united  dawns lived since one nation came to hold every city, or -1 while there are more
 * @param program how far its people are on their way to space
 */
public record Cities(List<City> cities, List<Nation> nations, List<Pact> pacts, List<March> marches, int calm, int united, Program program) {
    public Cities {
        cities = List.copyOf(cities);
        nations = List.copyOf(nations);
        pacts = List.copyOf(pacts);
        marches = List.copyOf(marches);
    }

    /**
     * @param colour its banners and roofs, one of {@link CityRules#COLOURS}
     * @param trait  its look, and how it takes to visitors
     */
    public record Nation(int index, String colour, RivalTrait trait) {}

    public enum State { PEACE, TRADE, WAR }

    /** Nations {@code a} and {@code b} (a &lt; b) and how they stand. */
    public record Pact(int a, int b, State state) {
        public boolean between(int m, int n) {
            return a == Math.min(m, n) && b == Math.max(m, n);
        }
    }

    /**
     * A war party on its way.
     *
     * @param nation   who sent it: its city may have fallen since
     * @param vehicles three to five, by the wealth of the city it left
     * @param day      the dawn it set out
     */
    public record March(int from, int to, int nation, int vehicles, long day) {}

    /** A people's space program (Spore's {@code mActiveSpaceProgram}): none, a tower going up by its largest city, or an empire of its own. */
    public record Program(Stage stage, int dawns) {
        public static final Program NONE = new Program(Stage.NONE, 0);
    }

    public enum Stage { NONE, BUILDING, SPACE }

    /**
     * The same after a save lost an entry it couldn't read: what is left is numbered by its place again, and what
     * named the lost one goes. The rest stands as it was, so nothing built is laid twice.
     */
    public Cities mended() {
        boolean whole = true;
        for (int i = 0; i < cities.size(); i++) whole &= cities.get(i).index() == i;
        for (int i = 0; i < nations.size(); i++) whole &= nations.get(i).index() == i;
        int n = nations.size();
        whole &= cities.stream().allMatch(c -> c.nation() >= 0 && c.nation() < n && c.founder() >= 0 && c.founder() < n);
        if (whole) return this;
        List<Integer> kept = nations.stream().map(Nation::index).toList();
        List<Nation> nat = new ArrayList<>();
        for (Nation x : nations) nat.add(new Nation(nat.size(), x.colour(), x.trait()));
        List<City> left = new ArrayList<>();
        for (City c : cities) {
            int holds = kept.indexOf(c.nation()), built = kept.indexOf(c.founder());
            if (holds >= 0 || built >= 0) left.add(c.numbered(left.size(), built >= 0 ? built : holds, holds >= 0 ? holds : built));
        }
        List<Pact> ties = pacts.stream().filter(p -> kept.contains(p.a()) && kept.contains(p.b()))
                .map(p -> new Pact(kept.indexOf(p.a()), kept.indexOf(p.b()), p.state())).toList();
        return new Cities(left, nat, ties, List.of(), calm, united, program);
    }

    public Cities withCities(List<City> c) {
        return new Cities(c, nations, pacts, marches, calm, united, program);
    }

    public Cities withPacts(List<Pact> p) {
        return new Cities(cities, nations, p, marches, calm, united, program);
    }

    public Cities withMarches(List<March> m) {
        return new Cities(cities, nations, pacts, m, calm, united, program);
    }

    public Cities withProgram(Program p) {
        return new Cities(cities, nations, pacts, marches, calm, united, p);
    }

    public Cities city(int i, UnaryOperator<City> change) {
        List<City> c = new ArrayList<>(cities);
        c.set(i, change.apply(c.get(i)));
        return withCities(c);
    }

    public Nation nationOf(City c) {
        return nations.get(c.nation());
    }

    /** How two nations stand; at peace with itself. */
    public State state(int m, int n) {
        for (Pact p : pacts) if (p.between(m, n)) return p.state();
        return State.PEACE;
    }

    public Cities withState(int m, int n, State s) {
        return withPacts(pacts.stream().map(p -> p.between(m, n) ? new Pact(p.a(), p.b(), s) : p).toList());
    }

    /** The nations that hold a city, in order. */
    public List<Integer> standing() {
        return cities.stream().map(City::nation).distinct().sorted().toList();
    }

    /** Whether any two nations that still hold a city are at war. */
    public boolean atWar() {
        List<Integer> left = standing();
        return pacts.stream().anyMatch(p -> p.state() == State.WAR && left.contains(p.a()) && left.contains(p.b()));
    }

    /** The one nation that holds every city of a planet that had more, if it has come to that. */
    public Optional<Nation> victor() {
        return united >= 0 ? Optional.of(nations.get(cities.get(0).nation())) : Optional.empty();
    }

    /** Its largest city, the richest of those as large: where a launch tower goes up. */
    public City largest() {
        City best = cities.get(0);
        for (City c : cities)
            if (c.size().compareTo(best.size()) > 0 || c.size() == best.size() && c.wealth() > best.wealth()) best = c;
        return best;
    }

    /** The nearest city to another that a test takes, if any. */
    public Optional<City> nearest(City to, java.util.function.Predicate<City> which) {
        return cities.stream().filter(c -> c.index() != to.index() && which.test(c))
                .min(java.util.Comparator.comparingDouble((City c) -> Math.hypot(c.x() - to.x(), c.z() - to.z())).thenComparingInt(City::index));
    }
}

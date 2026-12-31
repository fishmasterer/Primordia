package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.faction.Memory;
import dev.primordia.core.galaxy.PlanetCharacter;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.species.GivenNames;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.SplittableRandom;

/** The numbers and choices of a planet's cities (docs/planet-peoples.md, "Cities"). Every number is a starting value. */
public final class CityRules {
    private CityRules() {}

    public static final int MOST_WEALTH = 100, ENGINES = 4, WHOLE = 100;
    /** In blocks: a city is built when a player first comes this near; its ground is held this far beyond its wall. */
    public static final int BUILD_RANGE = 250, RING = 24;
    /** In blocks: no colony or claim this near a city's held ground, as for a camp. */
    public static final int NO_COLONY = 64;
    /** In blocks: citizens and carts are real only this near a player, and go again past {@link #HIDE}. */
    public static final int SHOW = 96, HIDE = 112;
    /** The most citizens and vehicles shown for a city; of the citizens, its chief, its market keeper and two guards at the gate. */
    public static final int CITIZENS = 16, VEHICLES = 6, STAFF = 4;
    /** In blocks: a city owns the nearest vent this near. */
    public static final int VENT = 200;
    /** In blocks: a ship is noticed this near, and is over the city this low. */
    public static final int SHIP_RANGE = 150, LOW = 40;
    /** Ticks low and slow over a city that make it panic, and what counts as slow, in blocks a tick. */
    public static final int HOVER = 30 * 20;
    public static final double SLOW = 0.5;
    /** Dawns a city's guns remember harm. */
    public static final int GRUDGE = 3;
    /** Dawns between a nation's war parties, and vehicles in one. */
    public static final int WAR_EVERY = 4, PARTY_FEWEST = 3, PARTY_MOST = 5;
    /** Quiet dawns after which two nations left on a planet fall out, so its wars do come to an end. */
    public static final int FALL_OUT = 12;
    /** Dawns from one nation to a space program, and from that to an empire. */
    public static final int TO_PROGRAM = 20, TO_SPACE = 20;
    /** Banner and roof colours a nation may have, told apart from the sky. */
    public static final List<String> COLOURS = List.of("red", "yellow", "light_blue", "orange", "lime", "purple", "white", "pink");

    /** The most guards a city has. */
    public static int garrison(CitySize size) {
        return size == CitySize.CITY ? 12 : 8;
    }

    /** The most wall engines a city has: one on each corner tower, and a village has none. */
    public static int engines(CitySize size) {
        return size == CitySize.VILLAGE ? 0 : ENGINES;
    }

    /** Half the width of a city's held ground: its plan and the ring round it. */
    public static int held(City c) {
        return RivalCityLayout.footprint(c.size()) + RING;
    }

    public static boolean held(City c, double x, double z) {
        return Math.max(Math.abs(x - c.x() - 0.5), Math.abs(z - c.z() - 0.5)) <= held(c) + 0.5;
    }

    /** The cities of a planet as P1 dealt them; empty when it has none. */
    public static Optional<Cities> found(PlanetRecipe planet) {
        PlanetCharacter c = planet.character();
        if (c.tech() != PlanetCharacter.Tech.CITY && c.tech() != PlanetCharacter.Tech.NATIONS || c.people().isEmpty()) return Optional.empty();
        PlanetCharacter.People p = c.people().get();
        return Optional.of(found(planet.id().dimension(), p.seed(), p.places()));
    }

    /**
     * The cities an empire has on a world of its own ({@code core.voyage.fight.StarWar}): one nation, long in space. The
     * first is a walled city where {@code grown}, the rest are towns.
     *
     * @param look a number of the empire's own, so all its cities are alike
     */
    public static Optional<Cities> settled(PlanetRecipe planet, long seed, long look, int want, boolean grown) {
        return settled(planet, seed, look, want, grown, List.of());
    }

    /** As above, with the place of the first of them already chosen: a capital's. */
    public static Optional<Cities> settled(PlanetRecipe planet, long seed, long look, int want, boolean grown, List<PlanetCharacter.Place> first) {
        List<PlanetCharacter.Place> places = dev.primordia.core.galaxy.PeoplePlaces.settlements(planet, seed, want, first);
        if (places.isEmpty()) return Optional.empty();
        Cities made = found(planet.id().dimension(), seed, places);
        Random r = new Random(look);
        var nation = new Cities.Nation(0, COLOURS.get(r.nextInt(COLOURS.size())), RivalTrait.values()[r.nextInt(RivalTrait.values().length)]);
        List<City> cities = grown ? made.cities() : made.cities().stream().map(c -> new City(c.index(), c.x(), c.z(), 0, 0, c.name(), CitySize.TOWN, c.wealth(),
                garrison(CitySize.TOWN), ENGINES, WHOLE, City.UNBUILT, 0, List.of(), java.util.Map.of(), CityBook.EMPTY)).toList();
        return Optional.of(new Cities(cities, List.of(nation), List.of(), List.of(), 0, 0, new Cities.Program(Cities.Stage.SPACE, 0)));
    }

    static Cities found(String planet, long seed, List<PlanetCharacter.Place> places) {
        // Nations are counted afresh: one may have lost every place it was dealt to a saved planet's builds.
        List<Integer> dealt = places.stream().map(PlanetCharacter.Place::nation).distinct().sorted().toList();
        Random deck = new Random(new SplittableRandom(seed ^ 0x43495459L).nextLong());
        List<String> colours = new ArrayList<>(COLOURS);
        List<RivalTrait> traits = new ArrayList<>(List.of(RivalTrait.values()));
        Collections.shuffle(colours, deck);
        Collections.shuffle(traits, deck);
        List<Cities.Nation> nations = new ArrayList<>();
        for (int n = 0; n < dealt.size(); n++) nations.add(new Cities.Nation(n, colours.get(n), traits.get(n)));
        List<City> cities = new ArrayList<>();
        List<String> taken = new ArrayList<>();
        for (int i = 0; i < places.size(); i++) {
            PlanetCharacter.Place at = places.get(i);
            int nation = dealt.indexOf(at.nation());
            SplittableRandom r = new SplittableRandom(seed * 31 + i * 0x9E3779B97F4A7C15L);
            String name = GivenNames.pick(planet, r.nextLong(), taken);
            taken.add(name);
            CitySize size = cities.stream().noneMatch(c -> c.nation() == nation) ? CitySize.CITY : CitySize.TOWN;
            cities.add(new City(i, at.x(), at.z(), nation, nation, name, size, 20 + r.nextInt(31), garrison(size), ENGINES, WHOLE,
                    City.UNBUILT, 0, List.of(), java.util.Map.of(), CityBook.EMPTY));
        }
        return new Cities(cities, nations, pacts(nations.size(), seed), List.of(), 0, -1, Cities.Program.NONE);
    }

    /** How each two of {@code n} nations stand at first, by seed: at least one war, and one trade where there are three. */
    static List<Cities.Pact> pacts(int n, long seed) {
        List<Cities.Pact> out = new ArrayList<>();
        List<Cities.State> deck = new ArrayList<>(List.of(Cities.State.WAR, Cities.State.TRADE));
        SplittableRandom r = new SplittableRandom(seed ^ 0x50414354L);
        int pairs = n * (n - 1) / 2;
        while (deck.size() < pairs) deck.add(Cities.State.values()[r.nextInt(3)]);
        if (pairs > 1) Collections.shuffle(deck, new Random(r.nextLong()));
        for (int a = 0, i = 0; a < n; a++) for (int b = a + 1; b < n; b++) out.add(new Cities.Pact(a, b, deck.get(i++)));
        return out;
    }

    /** Which vent each city works, as an index into {@code vents} or -1: the nearest within {@link #VENT}, each vent one city's. */
    public static int[] vents(Cities all, List<int[]> vents) {
        int[] out = new int[all.cities().size()];
        java.util.Arrays.fill(out, -1);
        List<double[]> pairs = new ArrayList<>();
        for (City c : all.cities())
            for (int v = 0; v < vents.size(); v++) {
                double d = Math.hypot(vents.get(v)[0] - c.x(), vents.get(v)[1] - c.z());
                if (d <= VENT) pairs.add(new double[]{d, c.index(), v});
            }
        pairs.sort(java.util.Comparator.comparingDouble((double[] p) -> p[0]).thenComparingDouble(p -> p[1]).thenComparingDouble(p -> p[2]));
        java.util.Set<Integer> used = new java.util.HashSet<>();
        for (double[] p : pairs) {
            int c = (int) p[1], v = (int) p[2];
            if (out[c] < 0 && used.add(v)) out[c] = v;
        }
        return out;
    }

    /** What a city does when a team's ship comes near. */
    public enum Welcome { CROWD, INDOORS, GUNS }

    /**
     * How a city takes a team's ship: guns within {@link #GRUDGE} dawns of harm, indoors when it thinks badly of the
     * team, or keeps to itself and has never met it; else a crowd.
     */
    public static Welcome welcome(City c, RivalTrait trait, String team, long day) {
        for (Memory m : c.of(team).values()) if (harm(m.kind()) && day - m.day() < GRUDGE) return Welcome.GUNS;
        int mood = c.mood(team);
        if (mood < 0 || trait == RivalTrait.HERMIT && mood == 0) return Welcome.INDOORS;
        return Welcome.CROWD;
    }

    /** Whether a kind of memory is harm a city's guns answer. Being frightened is not. */
    public static boolean harm(String kind) {
        return switch (kind) {
            case PeopleMemory.CITY_HARMED, PeopleMemory.STOLE_ONE, PeopleMemory.DESTROYED, PeopleMemory.ABDUCTED, PeopleMemory.SPICE_STOLEN,
                 PeopleMemory.FOUGHT_AGAINST -> true;
            default -> false;
        };
    }
}

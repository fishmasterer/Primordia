package dev.primordia.core.galaxy.people;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The people of one planet (docs/planet-peoples.md): its camps and how each two of them get on. The planet's and the
 * same for every team; only memories are a team's. Kept by planet in world data {@code primordia_planet_peoples}.
 *
 * @param planet the planet's dimension id
 * @param seed   what its names, tempers and chances come from (P1's {@code People.seed})
 * @param day    the last world day its camps lived through, or -1 before the first
 * @param camps  its camps, in the order of P1's places
 * @param bonds  one for each two camps
 * @param allies teams all of whose camps came to be Friendly with them: the people are their allies for good
 * @param uplift the team raising these people toward cities and the day it began, or {@link Uplift#NONE} (brief E2)
 * @param cities its cities and nations, on a world that has those and no camps
 */
public record PlanetPeople(String planet, long seed, long day, List<Camp> camps, List<Bond> bonds, List<String> allies, Uplift uplift, Optional<Cities> cities) {
    public PlanetPeople {
        camps = List.copyOf(camps);
        bonds = List.copyOf(bonds);
        allies = List.copyOf(allies);
        uplift = uplift == null ? Uplift.NONE : uplift;
    }

    public PlanetPeople(String planet, long seed, long day, List<Camp> camps, List<Bond> bonds) {
        this(planet, seed, day, camps, bonds, List.of(), Uplift.NONE, Optional.empty());
    }

    /** Who is raising a tribe world toward cities, from when; P6 builds the city over the days after (brief E2). */
    public record Uplift(String team, long day) {
        public static final Uplift NONE = new Uplift("", -1);

        public boolean none() {
            return team.isEmpty();
        }
    }

    /** How two camps get on. */
    public enum Tie {
        /** They send each other gift parties. */
        FRIENDS,
        /** They keep apart. */
        WARY,
        /** They raid each other. */
        FEUD
    }

    /** Camps {@code a} and {@code b} (a &lt; b, indices into {@link #camps}) and how they get on. */
    public record Bond(int a, int b, Tie tie) {
        public boolean has(int camp) {
            return a == camp || b == camp;
        }

        public int other(int camp) {
            return a == camp ? b : a;
        }
    }

    public PlanetPeople withDay(long d) {
        return new PlanetPeople(planet, seed, d, camps, bonds, allies, uplift, cities);
    }

    public PlanetPeople withCamps(List<Camp> c) {
        return new PlanetPeople(planet, seed, day, c, bonds, allies, uplift, cities);
    }

    public PlanetPeople withCities(Cities c) {
        return new PlanetPeople(planet, seed, day, camps, bonds, allies, uplift, Optional.of(c));
    }

    public PlanetPeople withAllies(List<String> a) {
        return new PlanetPeople(planet, seed, day, camps, bonds, a, uplift, cities);
    }

    public PlanetPeople withUplift(Uplift u) {
        return new PlanetPeople(planet, seed, day, camps, bonds, allies, u, cities);
    }

    /** The same people with camps {@code a} and {@code b} now getting on as {@code tie}. */
    public PlanetPeople withTie(int a, int b, Tie tie) {
        List<Bond> out = new ArrayList<>();
        for (Bond x : bonds) out.add(x.has(a) && x.has(b) && a != b ? new Bond(x.a(), x.b(), tie) : x);
        return new PlanetPeople(planet, seed, day, camps, out, allies, uplift, cities);
    }

    /** The same people with camp {@code i} changed. */
    public PlanetPeople camp(int i, UnaryOperator<Camp> change) {
        List<Camp> c = new ArrayList<>(camps);
        c.set(i, change.apply(c.get(i)));
        return withCamps(c);
    }

    /** How camps {@code a} and {@code b} get on; {@link Tie#WARY} for a camp with itself. */
    public Tie tie(int a, int b) {
        for (Bond x : bonds) if (x.has(a) && x.has(b) && a != b) return x.tie();
        return Tie.WARY;
    }
}

package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalTrait;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.BiPredicate;

/**
 * What a Monolith does (docs/planet-peoples.md, "Monoliths"). As in Spore it simply works: a camp becomes a village, a
 * town and a city, the city builds a launch tower, and its people become an empire. Nothing that happens to them stops
 * it. Its days pass only while one of the team that set it down is in the star system. Numbers are starting values.
 */
public final class UpliftRules {
    private UpliftRules() {}

    /** In blocks: how near a camp's fire, or a city's wall, a Monolith has to stand. */
    public static final int REACH = 48;
    /** Dawns from a camp to a village, on to a town, and on to a city; the launch tower begins with the city. */
    public static final int STEP = 2, STEPS = 3;
    /** How many dawns' work a Monolith does on a launch tower in one. */
    public static final int HASTE = 3;
    /** Dawns in a row that others were in the star system for and none of its team was, after which a Monolith stops: nobody holds a planet still for good. */
    public static final int LAPSE = 10;

    /** Why a Monolith can't start its work here. */
    public enum No {
        /** No camp or city near. */
        NOBODY,
        /** Another Monolith is at work on this planet. */
        TAKEN,
        /** These people have an empire already. */
        IN_SPACE,
        /** The team has a Monolith at work on another planet. */
        ONE_EACH,
        /** Another team is Liked at this camp, and a camp that grows trades and asks for things no more. */
        BEFRIENDED
    }

    /** What a dawn brought. */
    public enum Event { VILLAGE, TOWN, CITY, LAPSED }

    public record Result(PlanetPeople people, List<Event> events) {}

    /** Dawns from setting a Monolith down to an empire, one of the team in the star system for each. */
    public static int dawns(boolean fromCamp) {
        return (fromCamp ? STEP * STEPS : 0) + (CityRules.TO_SPACE + HASTE - 1) / HASTE;
    }

    /** How far a spot is from a camp's fire, or from outside a city's wall. */
    private static double gap(City c, int x, int z) {
        int half = dev.primordia.core.civ.rival.RivalCityLayout.footprint(c.size());
        return Math.hypot(Math.max(0, Math.abs(x - c.x()) - half), Math.max(0, Math.abs(z - c.z()) - half));
    }

    /** The camp ({@code {i, -1}}) or city ({@code {-1, i}}) a Monolith here would raise. */
    public static Optional<int[]> target(PlanetPeople p, int x, int z) {
        int[] best = null;
        double near = REACH;
        for (Camp c : p.camps()) {
            if (p.grown(c.index())) continue;
            double d = Math.hypot(x - c.x(), z - c.z());
            if (d <= near) { near = d; best = new int[]{c.index(), -1}; }
        }
        if (p.cities().isPresent()) for (City c : p.cities().get().cities()) {
            double d = gap(c, x, z);
            if (d <= near) { near = d; best = new int[]{-1, c.index()}; }
        }
        return Optional.ofNullable(best);
    }

    /**
     * @param elsewhere whether the team has a Monolith at work on another planet
     * @param atWar     whether two teams are at war
     */
    public static Optional<No> refusal(PlanetPeople p, int x, int z, boolean elsewhere, String team, BiPredicate<String, String> atWar) {
        if (!p.uplift().none()) return Optional.of(p.uplift().done() ? No.IN_SPACE : No.TAKEN);
        if (p.cities().filter(c -> c.program().stage() == Cities.Stage.SPACE).isPresent()) return Optional.of(No.IN_SPACE);
        Optional<int[]> at = target(p, x, z);
        if (at.isEmpty()) return Optional.of(No.NOBODY);
        if (at.get()[0] >= 0 && PeopleMood.shielded(p.camps().get(at.get()[0]), team, atWar)) return Optional.of(No.BEFRIENDED);
        return elsewhere ? Optional.of(No.ONE_EACH) : Optional.empty();
    }

    /** A Monolith is set down, and all its people remember who did it. By a city, the wars of its planet stop and its launch tower begins at once. */
    public static PlanetPeople start(PlanetPeople p, String team, int x, int y, int z, long day) {
        int[] at = target(p, x, z).orElseThrow();
        // One that raises a camp somebody else's Monolith left a village or a town goes on from there.
        boolean raised = at[1] >= 0 && at[1] == p.uplift().city();
        Uplift u = new Uplift(team, raised ? p.uplift().camp() : at[0], at[1], x, y, z, 0, false, 0, p.uplift().lapsed());
        PlanetPeople out = p.withUplift(u);
        if (at[1] >= 0 && (!raised || p.cities().orElseThrow().cities().get(at[1]).size() == CitySize.CITY)) out = out.withCities(aim(p.cities().orElseThrow()));
        for (Camp c : p.camps()) out = PeopleMood.remember(out, c.index(), team, PeopleMemory.UPLIFTED, 1, day).people();
        if (out.cities().isPresent()) for (City c : out.cities().get().cities()) out = out.withCities(out.cities().get().city(c.index(), k -> k.remember(team, PeopleMemory.UPLIFTED, day)));
        return out;
    }

    /** Every nation looks up together, and their tower begins if it hasn't. */
    private static Cities aim(Cities all) {
        List<Cities.Pact> peace = all.pacts().stream().map(q -> new Cities.Pact(q.a(), q.b(), Cities.State.TRADE)).toList();
        Cities out = all.withPacts(peace).withMarches(List.of());
        return out.program().stage() == Cities.Stage.NONE ? out.withProgram(new Cities.Program(Cities.Stage.BUILDING, 0)) : out;
    }

    /** One dawn of a Monolith's work, with one of its team in the star system. The tower's own dawns are {@link CitySim}'s. */
    public static Result dawn(PlanetPeople p) {
        Uplift u = p.uplift();
        if (!u.rising()) return new Result(p, List.of());
        int d = u.dawns() + 1;
        List<Event> events = new ArrayList<>();
        if (u.camp() >= 0 && d % STEP == 0) {
            if (u.city() < 0) {
                p = village(p, u.camp());
                u = u.with(0, d, false);
                events.add(Event.VILLAGE);
            } else {
                CitySize now = p.cities().orElseThrow().cities().get(u.city()).size();
                if (now != CitySize.CITY) {
                    CitySize next = now == CitySize.VILLAGE ? CitySize.TOWN : CitySize.CITY;
                    p = p.withCities(p.cities().orElseThrow().city(u.city(), c -> c.grown(next)));
                    if (next == CitySize.CITY) p = p.withCities(aim(p.cities().orElseThrow()));
                    events.add(next == CitySize.TOWN ? Event.TOWN : Event.CITY);
                }
            }
        }
        return new Result(p.withUplift(u.with(u.city(), d, false)), events);
    }

    /** A planet's people after the dawns up to a day, and what those brought. */
    public record Lived(PlanetPeople people, List<PeopleSim.Event> camps, List<CitySim.Event> cities, List<Event> raised) {}

    /**
     * Brings a planet's camps, its cities and a Monolith's work to {@code today}, somebody being in its star system.
     *
     * @param vents    which cities work a vent
     * @param space    whether the server lets peoples reach space by themselves
     * @param teamHere whether one of the Monolith's team is among those there
     */
    public static Lived live(PlanetPeople p, long today, PeopleSim.World w, boolean[] vents, boolean space, boolean teamHere) {
        long from = p.day();
        if (from >= today) return new Lived(p, List.of(), List.of(), List.of());
        List<PeopleSim.Event> camps = List.of();
        List<CitySim.Event> cities = List.of();
        List<Event> raised = List.of();
        if (!p.camps().isEmpty()) {
            PeopleSim.Result r = PeopleSim.catchUp(p, today, w);
            p = r.people();
            camps = r.events();
        }
        if (teamHere && from >= 0) {
            Result r = dawn(p);
            p = r.people();
            raised = r.events();
            p = p.withUplift(p.uplift().awayFor(0));
        } else if (from >= 0 && p.uplift().rising()) {
            int away = p.uplift().away() + 1;
            p = p.withUplift(away < LAPSE ? p.uplift().awayFor(away) : p.uplift().lapse());
            if (away >= LAPSE) raised = List.of(Event.LAPSED);
        }
        if (p.cities().isPresent()) {
            int pace = !p.uplift().rising() ? 1 : teamHere ? HASTE : 0;
            CitySim.Caught c = CitySim.catchUp(p.withDay(from), today, vents, space, w.online(), pace);
            p = c.people();
            cities = c.events();
            if (p.uplift().rising() && p.cities().orElseThrow().program().stage() == Cities.Stage.SPACE)
                p = p.withUplift(p.uplift().with(p.uplift().city(), p.uplift().dawns(), true));
        }
        return new Lived(p.withDay(today), camps, cities, raised);
    }

    /** The Monolith is taken up again: its people stay as they are and go no further by it. A tower begun is left to them. */
    public static PlanetPeople stop(PlanetPeople p) {
        return p.uplift().rising() ? p.withUplift(p.uplift().stopped()) : p;
    }

    /** A lapsed Monolith is taken away: nothing stands there now. */
    public static PlanetPeople taken(PlanetPeople p) {
        return p.withUplift(p.uplift().stopped());
    }

    /** A camp becomes a village of its own people, in its own name, with all it remembers. Its feuds and friends are behind it. */
    private static PlanetPeople village(PlanetPeople p, int camp) {
        Camp c = p.camps().get(camp);
        SplittableRandom r = new SplittableRandom(p.seed() * 31 + camp);
        RivalTrait trait = switch (c.trait()) {
            case WARLIKE, PROUD -> RivalTrait.MARTIAL;
            case GREEDY, CURIOUS -> RivalTrait.MERCHANT;
            case FORGIVING -> RivalTrait.DEVOUT;
            case CAUTIOUS -> RivalTrait.HERMIT;
            case STUBBORN, AUSTERE -> RivalTrait.BUILDER;
        };
        String colour = CityRules.COLOURS.get(r.nextInt(CityRules.COLOURS.size()));
        City city = new City(0, c.x(), c.z(), 0, 0, c.name(), CitySize.VILLAGE, 20, CityRules.garrison(CitySize.VILLAGE), 0, CityRules.WHOLE,
                City.UNBUILT, 0, c.seen(), c.memories(), CityBook.EMPTY);
        List<PlanetPeople.Bond> bonds = p.bonds().stream().filter(b -> !b.has(camp)).toList();
        return new PlanetPeople(p.planet(), p.seed(), p.day(), p.camps(), bonds, p.allies(), p.uplift(),
                Optional.of(new Cities(List.of(city), List.of(new Cities.Nation(0, colour, trait)), List.of(), List.of(), 0, -1, Cities.Program.NONE)));
    }

    /** The city whose people go to space: the one a Monolith raises, else the largest. Its launch tower stands beside it. */
    public static City launches(PlanetPeople p) {
        Cities all = p.cities().orElseThrow();
        int i = p.uplift().none() ? -1 : p.uplift().city();
        return i >= 0 && i < all.cities().size() ? all.cities().get(i) : all.largest();
    }
}

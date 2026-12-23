package dev.primordia.core.galaxy.people;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * A planet's cities living through their dawns (docs/planet-peoples.md, "Cities"), as numbers. A dawn that somebody was
 * in the star system for brings wars and the way to space on; one caught up on later is only work, trade and mending,
 * so no city falls and no empire is born while nobody is there. Every chance is seeded by planet and day.
 */
public final class CitySim {
    private CitySim() {}

    /** Wealth a dawn from a city's work, from a vent it works, and to each side of a cart's trip. */
    public static final int WORK = 2, SPICE = 2, TRADE = 3;
    /** What mends a dawn, and what a new guard or engine costs. */
    public static final int MEND = 10, GUARD_COST = 1, ENGINE_COST = 4;
    /** What a war party costs a vehicle, and the wealth that sends one more than three. */
    public static final int VEHICLE_COST = 3, RICH = 30;
    /** The share of a fallen city's wealth its new nation finds there, in tenths. */
    public static final int SPOILS = 5;

    /** What happened on a dawn, for the game to show. */
    public record Event(Kind kind, int from, int to, int amount) {
        public enum Kind { CART, MARCH, HELD, FELL, WAR, UNITED, PROGRAM, SPACE }
    }

    public record Result(Cities cities, List<Event> events) {}

    /**
     * One dawn, {@code day}.
     *
     * @param vents   which cities work a vent
     * @param watched whether a player was in the star system for it
     * @param space   whether the server lets peoples reach space ({@code peoplesReachSpace})
     */
    public static Result dawn(Cities all, long seed, long day, boolean[] vents, boolean watched, boolean space) {
        return dawn(all, seed, day, vents, watched, space, 1, all.largest().index());
    }

    /**
     * @param pace how many dawns' work is done on a launch tower: 1, more by a Monolith, 0 while the team raising them is away
     * @param site the city the tower stands by
     */
    static Result dawn(Cities all, long seed, long day, boolean[] vents, boolean watched, boolean space, int pace, int site) {
        SplittableRandom r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + day * 0x632BE59BD9B4E019L);
        List<Event> events = new ArrayList<>();
        // War parties nobody saw arrive did, in the night.
        if (watched) {
            for (Cities.March m : all.marches()) {
                Result s = settle(all, m, r);
                all = s.cities();
                events.addAll(s.events());
            }
            all = all.withMarches(List.of());
        }
        all = work(all, vents, events);
        if (watched) {
            all = wars(all, day, events);
            all = toSpace(all, space, pace, site, events);
        }
        return new Result(all, List.copyOf(events));
    }

    /** A people after some dawns, and what happened on them. */
    public record Caught(PlanetPeople people, List<Event> events) {}

    /**
     * Brings a planet's cities to {@code today}: only today's dawn is one somebody was there for; those before it, at
     * most {@link PeopleRules#CATCH_UP} in all, are quiet ones. What its cities remember fades as a camp's does.
     */
    public static Caught catchUp(PlanetPeople p, long today, boolean[] vents, boolean space, java.util.Set<String> online) {
        return catchUp(p, today, vents, space, online, 1);
    }

    static Caught catchUp(PlanetPeople p, long today, boolean[] vents, boolean space, java.util.Set<String> online, int pace) {
        if (p.day() < 0) return new Caught(p.withDay(today), List.of());
        List<Event> events = new ArrayList<>();
        for (long d = Math.max(p.day() + 1, today - PeopleRules.CATCH_UP + 1); d <= today; d++) {
            Result r = dawn(p.cities().orElseThrow(), p.seed(), d, vents, d == today, space, pace, UpliftRules.launches(p).index());
            p = p.withCities(r.cities());
            // Where camps live too, their own dawn has done this.
            if (p.camps().isEmpty()) p = PeopleMood.fade(p, online, d);
            events = r.events();
        }
        return new Caught(p.withDay(Math.max(p.day(), today)), events);
    }

    /** A day's work, trade and mending. */
    private static Cities work(Cities all, boolean[] vents, List<Event> events) {
        int[] earned = new int[all.cities().size()];
        for (City c : all.cities()) earned[c.index()] += WORK + (c.index() < vents.length && vents[c.index()] ? SPICE : 0);
        for (int[] pair : carts(all)) {
            earned[pair[0]] += TRADE;
            earned[pair[1]] += TRADE;
            events.add(new Event(Event.Kind.CART, pair[0], pair[1], TRADE));
        }
        for (City c : all.cities()) {
            int wealth = c.wealth() + earned[c.index()], garrison = c.garrison(), engines = c.engines();
            if (garrison < CityRules.garrison(c.size()) && wealth >= GUARD_COST) { garrison++; wealth -= GUARD_COST; }
            if (engines < CityRules.engines(c.size()) && wealth >= ENGINE_COST) { engines++; wealth -= ENGINE_COST; }
            // Its walls mend, and one burnt building is built again.
            City done = CityDeals.rebuilt(c.with(wealth, garrison, engines, c.wall() + MEND));
            all = all.city(c.index(), x -> done);
        }
        return all;
    }

    /** The pairs of cities a cart runs between: for each two nations at trade, their two cities nearest each other. */
    public static List<int[]> carts(Cities all) {
        List<int[]> out = new ArrayList<>();
        for (Cities.Pact p : all.pacts()) {
            if (p.state() != Cities.State.TRADE) continue;
            int[] best = null;
            double near = Double.MAX_VALUE;
            for (City a : all.cities()) for (City b : all.cities()) {
                if (a.nation() != p.a() || b.nation() != p.b()) continue;
                double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
                if (d < near) { near = d; best = new int[]{a.index(), b.index()}; }
            }
            if (best != null) out.add(best);
        }
        return out;
    }

    /** Nations at war send their parties; two that have been quiet too long fall out. */
    private static Cities wars(Cities all, long day, List<Event> events) {
        List<Integer> left = all.standing();
        // A people on its way to space has other things to do.
        if (left.size() < 2 || all.program().stage() != Cities.Stage.NONE) return all;
        if (!all.atWar()) {
            int calm = all.calm() + 1;
            if (calm < CityRules.FALL_OUT) return calm(all, calm);
            // Peace holds longer than trade: those who only trade fall out first.
            Cities.Pact weakest = null;
            for (Cities.Pact p : all.pacts())
                if (left.contains(p.a()) && left.contains(p.b()) && (weakest == null || weakest.state() == Cities.State.PEACE && p.state() == Cities.State.TRADE)) weakest = p;
            events.add(new Event(Event.Kind.WAR, weakest.a(), weakest.b(), 0));
            return calm(all.withState(weakest.a(), weakest.b(), Cities.State.WAR), 0);
        }
        all = calm(all, 0);
        List<Cities.March> out = new ArrayList<>();
        for (int nation : left) {
            if (Math.floorMod(day + nation, CityRules.WAR_EVERY) != 0) continue;
            Cities now = all;
            City from = null, to = null;
            double near = Double.MAX_VALUE;
            for (City a : now.cities()) {
                if (a.nation() != nation || a.wealth() < CityRules.PARTY_FEWEST * VEHICLE_COST) continue;
                City b = now.nearest(a, c -> now.state(nation, c.nation()) == Cities.State.WAR && c.nation() != nation).orElse(null);
                if (b == null) continue;
                double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
                if (d < near) { near = d; from = a; to = b; }
            }
            if (from == null) continue;
            int vehicles = Math.min(CityRules.PARTY_MOST, CityRules.PARTY_FEWEST + from.wealth() / RICH);
            all = all.city(from.index(), c -> c.with(c.wealth() - vehicles * VEHICLE_COST, c.garrison(), c.engines(), c.wall()));
            out.add(new Cities.March(from.index(), to.index(), nation, vehicles, day));
            events.add(new Event(Event.Kind.MARCH, from.index(), to.index(), vehicles));
        }
        return all.withMarches(out);
    }

    private static Cities calm(Cities a, int calm) {
        return new Cities(a.cities(), a.nations(), a.pacts(), a.marches(), calm, a.united(), a.program());
    }

    /** What a city's guards, engines and wall are worth against a war party, in vehicles. */
    public static double strength(City c) {
        return c.garrison() / 6.0 + c.engines() * 0.4 + c.wall() / 50.0;
    }

    /** Works out a war party that nobody saw arrive. */
    public static Result settle(Cities all, Cities.March m, SplittableRandom r) {
        City to = all.cities().get(m.to());
        // The city changed hands on the way, or peace came: they go home.
        if (to.nation() == m.nation() || all.state(m.nation(), to.nation()) != Cities.State.WAR) return new Result(all, List.of());
        // A nation that holds more cities has more behind it, so a war that turns goes on turning and does end.
        long more = all.cities().stream().filter(c -> c.nation() == m.nation()).count() - all.cities().stream().filter(c -> c.nation() == to.nation()).count();
        double might = m.vehicles() * (0.75 + r.nextDouble()) + more;
        return settle(all, m, might > strength(to));
    }

    /**
     * What a war party's assault leaves, however it was fought. Beaten off, it still costs the city guards, an engine
     * and some wall, so the next finds it weaker. Won, the city goes to the nation that sent it, its people, name and
     * buildings with it: a city is never destroyed.
     */
    public static Result settle(Cities all, Cities.March m, boolean won) {
        City to = all.cities().get(m.to());
        List<Event> events = new ArrayList<>();
        if (!won) {
            all = all.city(m.to(), c -> c.with(c.wealth(), c.garrison() - m.vehicles() / 2, c.engines() - 1, c.wall() - 10 * m.vehicles()));
            events.add(new Event(Event.Kind.HELD, m.from(), m.to(), m.vehicles()));
        } else {
            all = all.city(m.to(), c -> c.withNation(m.nation()).with(c.wealth() * SPOILS / 10, m.vehicles(), 1, CityRules.WHOLE / 2));
            events.add(new Event(Event.Kind.FELL, m.from(), m.to(), to.nation()));
            if (all.standing().size() == 1) {
                all = new Cities(all.cities(), all.nations(), all.pacts(), List.of(), 0, 0, all.program());
                events.add(new Event(Event.Kind.UNITED, m.nation(), 0, 0));
            }
        }
        List<Cities.March> rest = new ArrayList<>(all.marches());
        rest.remove(m);
        return new Result(all.withMarches(rest), events);
    }

    /** One nation left, and in time a space program and an empire. */
    private static Cities toSpace(Cities all, boolean allowed, int pace, int site, List<Event> events) {
        if (all.united() < 0 && all.program().stage() == Cities.Stage.NONE) return all;
        int united = all.united() < 0 ? -1 : all.united() + 1;
        Cities.Program p = all.program();
        // Turned off, a program not yet begun waits; one a monolith began goes on.
        if (p.stage() == Cities.Stage.NONE) {
            if (allowed && united >= CityRules.TO_PROGRAM) {
                p = new Cities.Program(Cities.Stage.BUILDING, 0);
                events.add(new Event(Event.Kind.PROGRAM, site, 0, 0));
            }
        } else if (p.stage() == Cities.Stage.BUILDING) {
            p = new Cities.Program(Cities.Stage.BUILDING, p.dawns() + pace);
            if (p.dawns() >= CityRules.TO_SPACE) {
                p = new Cities.Program(Cities.Stage.SPACE, 0);
                events.add(new Event(Event.Kind.SPACE, site, 0, 0));
            }
        }
        return new Cities(all.cities(), all.nations(), all.pacts(), all.marches(), all.calm(), united, p);
    }
}

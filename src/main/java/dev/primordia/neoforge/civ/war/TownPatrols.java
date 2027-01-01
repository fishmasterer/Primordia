package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.Garrisons;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.roam.PatrolRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.roam.Roamer.Purpose;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.RealmBench;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.Safety;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Town patrols (docs/roaming-parties.md, {@link PatrolRules}): troops of a large city's garrison who go round its villages and roads. They
 * come out of that garrison and go back into it. {@link Roamers} moves them and fights for them.
 */
final class TownPatrols {
    private TownPatrols() {}

    /** The day each city's last patrol was over. */
    private static final ServerScoped<Map<UUID, Long>> RESTED = ServerScoped.of(HashMap::new); // memory-only: after a restart a city may send its next one a day early

    /** A place a patrol goes by: a village, or a spot on the road to a city, which it is known by. */
    private record Stop(UUID id, double x, double z) {}

    static PatrolRules.Size size(MinecraftServer server) {
        return Roamers.limits(server) == RoamRules.CONQUEST ? PatrolRules.CONQUEST : PatrolRules.STAGE;
    }

    // ---- setting out ------------------------------------------------------------------------------------------------

    /** At most one sets out at each look, by day: from the least safe of the large cities that can spare the troops. */
    static void setOut(Roamers.Work w) {
        MinecraftServer server = w.server;
        if (dev.primordia.neoforge.clock.WorldClock.isNight(server) || w.out.values().stream().filter(Roamer::guards).count() >= size(server).most()) return;
        RivalCityData.get(server).all().stream().filter(c -> c.level() >= PatrolRules.LEVEL && !c.castle() && Roamers.stands(server, c) && RivalCities.level(server, c.dim()).isPresent() && open(server, c)
                        && w.day - RESTED.get().getOrDefault(c.id(), -100L) > PatrolRules.REST && w.out.values().stream().noneMatch(r -> r.guards() && r.city().equals(c.id()))
                        && PatrolRules.spares(c.guards(w.day), c.resting()) >= size(server).least())
                .min(Comparator.comparingDouble((RivalCity c) -> Safety.of(server, c)).thenComparing(RivalCity::id)).ifPresent(c -> send(w, c));
    }

    /** Whether nobody stands before a city's gates. */
    private static boolean open(MinecraftServer server, RivalCity c) {
        return Sieges.on(server, c.id()).isEmpty() && LordSieges.on(server, c.id()).isEmpty();
    }

    static Roamer send(Roamers.Work w, RivalCity c) {
        PatrolRules.Size size = size(w.server);
        Roster home = Garrisons.home(c), out = Roster.NONE;
        // The least trained go: the best stay on the walls.
        for (int left = Math.max(size.least(), Math.min(PatrolRules.spares(c.guards(w.day), c.resting()), PatrolRules.troops(size, Safety.of(w.server, c)))); left > 0; ) {
            Squad next = home.stacks().stream().filter(s -> s.fit(w.day) > 0).min(Comparator.comparing(Squad::rank).thenComparing(Squad::id)).orElse(null);
            if (next == null) break;
            Roster.Split split = home.take(next.id(), Math.min(left, next.fit(w.day)), w.day);
            if (split.taken().isEmpty()) break;
            out = out.with(split.taken().get());
            left -= split.taken().get().size();
            home = split.left();
        }
        RivalCityData.get(w.server).put(c.withGarrison(Garrisons.of(c, home, w.day)));
        double x = c.x() + 0.5, z = c.z() + 0.5;
        Roamer r = new Roamer(UUID.randomUUID(), Roamer.Kind.GUARDS, c.id(), "", out, new Purpose(Goal.PATROL, c.id(), x, z, w.now), c.dim(), x, z, x, z, 0, w.day, 0, 0, Optional.empty());
        Purpose first = next(w, r, c);
        double[] gate = Gateway.outside(w.server, c, first.x(), first.z());
        Roamers.leaves(r.id(), c.id());
        r = r.at(gate[0], gate[1]).with(first);
        w.out.put(r.id(), r);
        RealmBench.note("a patrol sets out", 1);
        return r;
    }

    // ---- on the road ------------------------------------------------------------------------------------------------

    /** One step of a patrol; null once it is home, or its city is no longer its own to serve. */
    @Nullable
    static Roamer step(Roamers.Work w, Roamer r) {
        MinecraftServer server = w.server;
        RivalCity home = w.city(r.city()).filter(c -> Roamers.stands(server, c)).orElse(null);
        if (home == null) return null;
        if (r.inside(w.now)) return r;
        r = r.withInside(0);
        Goal goal = r.purpose().goal();
        if ((goal == Goal.HOME || goal == Goal.FLEE) && Roamers.at(r, home) && open(server, home)) return home(w, r, home);
        // Whoever is near comes first: robbers and raiders it can beat, and lords it had better not meet.
        PartyWits.Act act = weigh(w, r, home);
        PartyWits.Other foe = act.foe().orElse(null);
        if (act.what() == PartyWits.What.ATTACK) return Roamers.go(w, Roamers.aimed(w, r, Goal.HUNT, foe.id(), foe.x(), foe.z()));
        if (act.what() == PartyWits.What.FLEE) {
            List<double[]> safe = new ArrayList<>();
            for (RivalCity c : Roamers.refuges(w, r)) {
                if (Roamers.at(r, c)) return r.withInside(w.now + RoamRules.STAY).with(new Purpose(Goal.FLEE, c.id(), r.x(), r.z(), w.now));
                safe.add(Roamers.gate(c, r.x(), r.z()));
            }
            double[] to = PartyWits.away(Roamers.other(server, r), List.of(foe), safe);
            return Roamers.go(w, Roamers.aimed(w, r, Goal.FLEE, foe.id(), to[0], to[1]));
        }
        if (open(server, home) && PatrolRules.home(w.day - r.setOut(), r.roster().size(), Roamers.number(server, r), size(server))) {
            double[] gate = Roamers.gate(home, r.x(), r.z());
            return Roamers.go(w, Roamers.aimed(w, r, Goal.HOME, home.id(), gate[0], gate[1]));
        }
        double range = PatrolRules.range(w.gap);
        RivalTribe raided = raided(w, r, home, range).orElse(null);
        if (raided != null) return Roamers.go(w, Roamers.aimed(w, r, Goal.DEFEND, raided.id(), raided.camp().x() + 0.5, raided.camp().z() + 0.5));
        // Robbers somebody saw in its land: it goes to look, and forgets them if they are there no more.
        Roamer at = r;
        Roamers.Trouble seen = w.trouble.stream().filter(t -> t.band().filter(b -> w.out.containsKey(b) && w.out.get(b).dim().equals(at.dim())).isPresent() && Math.hypot(home.x() - t.x(), home.z() - t.z()) <= range)
                .min(Comparator.comparingDouble(t -> at.from(t.x(), t.z()))).orElse(null);
        if (seen != null && r.from(seen.x(), seen.z()) <= RoamRules.THERE) {
            w.trouble.remove(seen);
            seen = null;
        }
        if (seen != null) return Roamers.go(w, Roamers.aimed(w, r, Goal.HUNT, seen.band().orElseThrow(), seen.x(), seen.z()));
        boolean on = goal == Goal.PATROL && r.from(r.purpose().x(), r.purpose().z()) > RoamRules.THERE;
        return Roamers.go(w, on ? r : r.with(next(w, r, home)));
    }

    /** Back in the garrison they came from. */
    @Nullable
    private static Roamer home(Roamers.Work w, Roamer r, RivalCity home) {
        RivalCityData.get(w.server).put(home.withGarrison(Garrisons.with(home, r.roster().stacks())));
        RESTED.get().put(home.id(), w.day);
        RealmBench.note("a patrol comes home, troops", r.roster().size());
        return null;
    }

    private static PartyWits.Act weigh(Roamers.Work w, Roamer r, RivalCity home) {
        double eyes = CityPeople.eyes(w.server, r);
        List<PartyWits.Other> foes = new ArrayList<>(), friends = new ArrayList<>();
        List<UUID> realm = Roamers.realm(w.server, r.city());
        for (Roamer o : w.out.values()) {
            if (o.id().equals(r.id()) || o.caravan() || o.cart() || o.inside(w.now) || !o.dim().equals(r.dim()) || o.from(r.x(), r.z()) > PartyWits.SEES * PartyWits.LOOMS * eyes) continue;
            // Robbers who lie in wait and raiders at their work go nowhere, so nobody has to catch them.
            if (o.band()) foes.add(waits(w, o, o.purpose().goal() == Goal.LURK).seen(eyes));
            else if (Roamers.ours(w.server, realm, o)) friends.add(Roamers.other(w.server, o));
            else if (o.lord() && RealmWars.atWar(w.server, r.city(), o.city())) foes.add(waits(w, o, o.purpose().goal() == Goal.RAID).seen(eyes));
        }
        if (foes.isEmpty()) return PartyWits.NOTHING;
        // It keeps to the land of its city: whoever leaves that has got away.
        return PartyWits.decide(Roamers.other(w.server, r), friends, friends, foes, home.x(), home.z(), PatrolRules.range(w.gap) + PartyWits.SEES, true, r.purpose().goal() == Goal.FLEE, PatrolRules.NERVE,
                f -> !r.purpose().same(Goal.HUNT, f.id()) || w.now - r.purpose().since() <= RoamRules.CHASE);
    }

    private static PartyWits.Other waits(Roamers.Work w, Roamer o, boolean waits) {
        PartyWits.Other x = Roamers.other(w.server, o);
        return new PartyWits.Other(x.id(), x.x(), x.z(), x.strength(), x.pace(), waits, x.looms());
    }

    /** The nearest of the city's villages that a lord is raiding, or about to, if the patrol and the villagers would dare to face them. */
    private static Optional<RivalTribe> raided(Roamers.Work w, Roamer r, RivalCity home, double range) {
        List<Roamer> raiders = w.out.values().stream().filter(o -> o.lord() && !o.inside(w.now) && o.purpose().goal() == Goal.RAID && o.dim().equals(r.dim())).toList();
        if (raiders.isEmpty()) return Optional.empty();
        double own = Roamers.strength(w.server, r);
        return villages(w, home, range).stream().filter(t -> raiders.stream().anyMatch(o -> o.purpose().target().equals(t.id()) && o.from(t.camp().x(), t.camp().z()) <= RoamRules.ALARM
                        && dev.primordia.core.civ.war.UnseenFight.dares(own + LordRaids.folk(t) + coming(w, home, t), Roamers.strength(w.server, o))))
                .min(Comparator.comparingDouble(t -> r.from(t.camp().x(), t.camp().z())));
    }

    /** The lords of its side who are on the way to a village too. */
    private static double coming(Roamers.Work w, RivalCity home, RivalTribe t) {
        List<UUID> realm = Roamers.realm(w.server, home.id());
        return w.out.values().stream().filter(o -> o.lord() && !o.inside(w.now) && o.purpose().same(Goal.DEFEND, t.id()) && Roamers.ours(w.server, realm, o)).mapToDouble(o -> Roamers.strength(w.server, o)).sum();
    }

    private static List<RivalTribe> villages(Roamers.Work w, RivalCity home, double range) {
        return Villages.of(w.server, home.id()).stream().filter(t -> t.camp().dim().equals(home.dim()) && home.distanceTo(t.camp().x(), t.camp().z()) <= range).toList();
    }

    /** Where a patrol goes next: to one of its city's villages, or some way out on the road to a city near by. */
    private static Purpose next(Roamers.Work w, Roamer r, RivalCity home) {
        double range = PatrolRules.range(w.gap);
        List<Stop> stops = new ArrayList<>();
        for (RivalTribe t : villages(w, home, range)) stops.add(new Stop(t.id(), t.camp().x() + 0.5, t.camp().z() + 0.5));
        for (RivalCity c : Roamers.neighbours(w.server, home)) {
            RouteLine.Point out = Roamers.line(w.server, home, c).points().stream().filter(p -> home.distanceTo(p.x(), p.z()) <= Math.min(range, home.distanceTo(c.x(), c.z()) / 2))
                    .max(Comparator.comparingDouble(p -> home.distanceTo(p.x(), p.z()))).orElse(null);
            if (out != null) stops.add(new Stop(c.id(), out.x() + 0.5, out.z() + 0.5));
        }
        if (stops.isEmpty()) return new Purpose(Goal.HOME, home.id(), home.x() + 0.5, home.z() + 0.5, w.now);
        Stop to = stops.get(PatrolRules.next(stops.stream().map(Stop::id).toList(), r.purpose().target(), w.server.overworld().getRandom().nextDouble()));
        return new Purpose(Goal.PATROL, to.id, to.x, to.z, w.now);
    }

    /** Cities a test is done with. */
    static void forget(java.util.Collection<UUID> cities) {
        RESTED.get().keySet().removeAll(cities);
    }
}

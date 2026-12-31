package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.CrossingRules;
import dev.primordia.core.voyage.DriveLicences;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.VoyageGuide;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.voyage.fight.PlaceStrength;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.CrewWork;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The Crossing board's facts, read from what the game already keeps ({@link CrossingRules} says what they mean). It goes to
 * the player with the galaxy map, under {@code Crossing}. Only counts and names of allies are sent, never a star the
 * player's map doesn't show. Nothing is saved.
 */
public final class CrossingBoard {
    private CrossingBoard() {}

    /** For the map: {@code Drive} and its {@code DriveArgs}, {@code Open}, {@code Warps}, {@code Odds}, the stops the map shows as {@code Route}, the stop whose {@code Depot} serves the ship ({@code Embassy}: it is an allied empire that does), {@code Station} where a colony would help, the ships of {@code Allies} beside yours, how many wait at {@code Each} stop, the Gloam's worlds once the Kiln is lit ({@link Kiln#chart}), and {@code Lines} of {@code Id}, {@code Strong}, {@code Says} and {@code Args}. {@code kilnLit}: the Gloam have left the way for this player. */
    static CompoundTag chart(ServerPlayer p, ShipEntity ship, ShipRecord r, boolean kilnLit) {
        Optional<CrossingRules.Trip> trip = trip(p, r);
        CrossingRules.Board b = of(p, ship, r, kilnLit, trip);
        CompoundTag t = write(b);
        Set<Integer> shown = Galaxies.known(p).keySet();
        // Where a colony would save the first wait, if the map shows it: a star nobody holds that has worlds.
        Galaxy g = Galaxies.galaxy(p.server);
        trip.flatMap(way -> way.station(a -> shown.contains(a) && EmpireRealms.empireAt(p.server, a).isEmpty() && !EmpireRealms.land(p.server).containsKey(a)
                && g.star(a).filter(s -> !StarPlanets.roll(g, s).isEmpty()).isPresent())).ifPresent(a -> t.putInt("Station", a));
        ListTag allies = new ListTag();
        for (var e : allies(p).entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putString("Id", e.getKey());
            one.putString("Design", EmpireYards.offers(p.server, e.getKey(), e.getValue()).get(0).encode());
            allies.add(one);
        }
        t.put("Allies", allies);
        Kiln.chart(p, t);
        t.putIntArray("Route", trip.map(CrossingRules.Trip::stars).orElse(List.of()).stream().filter(shown::contains).toList());
        trip.map(CrossingRules.Trip::depot).filter(shown::contains).ifPresent(a -> {
            t.putInt("Depot", a);
            t.putBoolean("Embassy", Voyage.town(p).filter(town -> Depots.atStar(p.server, a, town.id()).isEmpty()).isPresent());
        });
        return t;
    }

    private static CompoundTag write(CrossingRules.Board b) {
        CompoundTag t = new CompoundTag();
        t.putString("Drive", b.drive());
        t.put("DriveArgs", strings(b.driveArgs()));
        t.putBoolean("Open", b.open());
        t.putInt("Warps", b.warps());
        t.putString("Odds", b.odds().id);
        ListTag lines = new ListTag();
        for (CrossingRules.Line l : b.lines()) {
            CompoundTag one = new CompoundTag();
            one.putString("Id", l.id().id);
            one.putBoolean("Strong", l.strong());
            one.putString("Says", l.says());
            one.put("Args", strings(l.args()));
            lines.add(one);
        }
        t.put("Lines", lines);
        t.putInt("Each", FleetRules.INTERCEPTORS);
        return t;
    }

    /** A board for the made-up map of the screenshots: two allies, a fair ship, at war, and a tank that runs dry on the way. */
    static CompoundTag dev(Galaxy g, Star from) {
        Optional<CrossingRules.Trip> trip = CrossingRules.trip(g, from, (int) DriveRange.of(4), 4, 4, 10, Set.of(), CrossingRules.Depots.NONE, a -> g.star(a).filter(g::gloam).isPresent());
        CompoundTag t = write(CrossingRules.board(VoyageGuide.Rift.FITTED, 0, 0, trip, List.of("the Vashti", "the Korrund"),
                new CrossingRules.Fighter(60, 40, List.of(), dev.primordia.core.voyage.ship.ShipClass.B, false, true, true, false), CrossingRules.Gloam.WAR, new CrossingRules.Foes(0, 2, FleetRules.INTERCEPTORS, 6, 0)));
        trip.flatMap(way -> way.station(a -> !g.gloam(g.star(a).orElseThrow()))).ifPresent(a -> t.putInt("Station", a));
        t.putIntArray("Route", trip.map(CrossingRules.Trip::stars).orElse(List.of()));
        return t;
    }

    private static ListTag strings(List<String> all) {
        ListTag l = new ListTag();
        all.forEach(s -> l.add(StringTag.valueOf(s)));
        return l;
    }

    /** @param kilnLit whether the Gloam have left the way for this player */
    private static CrossingRules.Board of(ServerPlayer p, ShipEntity ship, ShipRecord r, boolean kilnLit, Optional<CrossingRules.Trip> trip) {
        Galaxy g = Galaxies.galaxy(p.server);
        Town town = Voyage.town(p).orElse(null);
        List<String> allies = allies(p).values().stream().map(Empire::name).toList();
        CrossingRules.Gloam gloam = kilnLit ? CrossingRules.Gloam.GONE : gloam(p, town);
        VoyageGuide.Rift rift = Voyage.rift(p);
        int need = rift == VoyageGuide.Rift.AT_WAR ? DriveLicences.lastStars(g.size()) : DriveLicences.RIFT.stars();
        return CrossingRules.board(rift, Deeds.count(p, dev.primordia.api.event.DeedEvent.STAR_CHARTED), need, trip, allies, fighter(ship, r),
                gloam, foes(p, g, trip.map(CrossingRules.Trip::stars).orElse(List.of())));
    }

    /** The empires whose ships fly the last trip with this pilot's town ({@link GloamPeace#fleet}). */
    private static Map<String, Empire> allies(ServerPlayer p) {
        Map<String, Empire> out = new LinkedHashMap<>();
        Voyage.town(p).ifPresent(t -> GloamPeace.fleet(p.server, t.id()).forEach(id -> Empires.get(id).ifPresent(e -> out.put(id, e))));
        return out;
    }

    /** The stars where nothing fills this town's tanks: the Gloam's, at war with them ({@link GloamStops#dry}). */
    private static java.util.function.IntPredicate barren(ServerPlayer p, Town town) {
        if (PlanetLife.kilnLit(p) || gloam(p, town) != CrossingRules.Gloam.WAR) return a -> false;
        Galaxy g = Galaxies.galaxy(p.server);
        return a -> g.star(a).filter(g::gloam).isPresent();
    }

    /** The way there from where the player is. */
    static Optional<CrossingRules.Trip> trip(ServerPlayer p, ShipRecord r) {
        ShipStats s = r.stats();
        Town town = Voyage.town(p).orElse(null);
        Set<Integer> colonies = colonies(p, town);
        return CrossingRules.trip(Galaxies.galaxy(p.server), Galaxies.at(p), s.reach(), s.ring(), s.tank(), s.powerMade(), colonies, depots(p, r, town, colonies), barren(p, town));
    }

    /** The way a pilot came to the Kiln, home first and the Kiln's star last, as far as their map can tell: the way their ship would take. */
    static List<Star> came(ServerPlayer p) {
        Galaxy g = Galaxies.galaxy(p.server).core();
        List<Star> out = new ArrayList<>(List.of(g.home()));
        Voyage.Data.get(p.server).ship(p.getUUID()).map(ShipRecord::stats)
                .flatMap(s -> CrossingRules.trip(g, g.home(), s.reach(), s.ring(), s.tank(), s.powerMade(), colonies(p, Voyage.town(p).orElse(null)), CrossingRules.Depots.NONE, a -> false))
                .ifPresentOrElse(t -> t.stars().forEach(a -> g.star(a).ifPresent(out::add)), () -> out.add(g.centre()));
        return out;
    }

    /** The stars where a town has a colony, on a planet of the story or a made one. */
    private static Set<Integer> colonies(ServerPlayer p, Town town) {
        Set<Integer> out = new TreeSet<>();
        if (town == null) return out;
        out.addAll(Homes.partnerStars(p.server, town.id()));
        for (Outpost o : Voyage.Data.get(p.server).outposts(town.id()).values())
            Landings.star(p.server, o.planet()).or(() -> Planets.get(o.planet()).map(Planet::starRole).map(Galaxies.galaxy(p.server)::role)).ifPresent(s -> out.add(s.address()));
        return out;
    }

    /** The stars where a Depot of the town or of an allied one, or an allied empire with the town's Embassy, would serve this ship if it came there today. */
    private static CrossingRules.Depots depots(ServerPlayer p, ShipRecord r, Town town, Set<Integer> colonies) {
        if (town == null || !Deep.on() || Depots.served(p.server, r.owner())) return CrossingRules.Depots.NONE;
        Set<Integer> own = new TreeSet<>(), lent = new TreeSet<>(), stars = new TreeSet<>();
        for (Outpost o : Voyage.Data.get(p.server).allOutposts()) if (o.has(dev.primordia.core.civ.TownBuilding.DEPOT)) Sicknesses.star(p.server, o.planet()).ifPresent(s -> stars.add(s.address()));
        for (int a : stars) Depots.atStar(p.server, a, town.id()).ifPresent(o -> {
            if (o.town().equals(town.id())) own.add(a);
            else if (!colonies.contains(a)) lent.add(a);
        });
        Galaxy g = Galaxies.galaxy(p.server);
        for (int a : EmpireRealms.land(p.server).keySet()) if (!own.contains(a) && !colonies.contains(a) && Depots.embassy(p.server, a, town.id()).isPresent()
                && g.star(a).filter(s -> Deep.layout(p.server, s).bodies().stream().anyMatch(dev.primordia.core.galaxy.SystemLayout.Body::planet)).isPresent()) lent.add(a);
        return new CrossingRules.Depots(own, lent);
    }

    public static CrossingRules.Depots forTestsDepots(ServerPlayer p) {
        Town town = Voyage.town(p).orElse(null);
        return depots(p, Voyage.flown(p).orElseThrow(), town, colonies(p, town));
    }

    /** What the Gloam are to a town. Looking makes nobody meet them: until they do, it is war. */
    private static CrossingRules.Gloam gloam(ServerPlayer p, Town town) {
        String id = Empires.core().map(java.util.Map.Entry::getKey).orElse(null);
        if (id == null) return CrossingRules.Gloam.GONE;
        if (p.server.getWorldData().getDifficulty() == Difficulty.PEACEFUL) return CrossingRules.Gloam.PEACE; // none of their ships fly
        if (town == null) return CrossingRules.Gloam.WAR;
        Side a = Side.town(town.id()), b = Empire.side(id);
        if (!Relations.ledger(p.server).known(a, b)) return CrossingRules.Gloam.WAR;
        Relation rel = Relations.get(p.server, a, b);
        return rel.stance() == Stance.WAR || EmpireFleets.hostile(p.server, town.id(), id) ? CrossingRules.Gloam.WAR : CrossingRules.Gloam.PEACE;
    }

    /** What waits along a way for a town the Gloam fight. */
    private static CrossingRules.Foes foes(ServerPlayer p, Galaxy g, List<Integer> way) {
        List<Star> stops = way.stream().flatMap(a -> g.star(a).stream()).toList();
        boolean border = stops.stream().anyMatch(s -> EmpireLand.bordersGloam(g, s));
        return new CrossingRules.Foes(border ? EmpireRules.GLOAM_RAID : 0, (int) stops.stream().filter(g::gloam).count(), Deep.on() ? Voyage.town(p).map(t -> GloamRaids.rising(p.server, t.id(), FleetRules.INTERCEPTORS)).orElse(FleetRules.INTERCEPTORS) : 0,
                EmpireRules.GLOAM_PARTY, PlaceStrength.GLOAM);
    }

    /** The ship as a dock would send it out: whole, unless it is crippled. */
    private static CrossingRules.Fighter fighter(ShipEntity ship, ShipRecord r) {
        List<CrossingRules.Gun> guns = r.design().belt().stream().distinct().filter(t -> dev.primordia.core.voyage.BeltRules.tool(t).weapon())
                .map(t -> new CrossingRules.Gun(r.design().tool(t), Combat.kind(t))).toList();
        return new CrossingRules.Fighter(ship.wholeHull(), ship.shieldMax(), guns, r.design().shipClass(), r.design().paired(), r.design().has(ShipPart.REPAIR_PACK),
                able(ship, CrewWork.Job.ENGINEER) && able(ship, CrewWork.Job.GUNNER), ship.crippled());
    }

    /** Whether someone good does this job aboard: a creature with pips enough, or a player in its place. */
    private static boolean able(ShipEntity ship, CrewWork.Job job) {
        return Berths.relieved(ship, job) || Berths.pips(ship, job) >= CrossingRules.CREW_PIPS;
    }
}

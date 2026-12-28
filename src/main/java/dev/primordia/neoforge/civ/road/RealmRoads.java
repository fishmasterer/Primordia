package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.road.RoadLine;
import dev.primordia.core.civ.road.RoadNet;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Castles;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Conquest;
import dev.primordia.neoforge.civ.rival.LowCities;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.civ.rival.TradeAgreements;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.tribe.Alliances;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The roads of a rival civilization (docs/roads.md): each dawn a side's crews go on with the roads they have begun, and begin the next that
 * {@link RoadNet} gives while one of them is free. War between a road's two ends, or a siege at one, stops the work on it.
 */
public final class RealmRoads {
    private RealmRoads() {}

    /** Two places no road can be built between, and the day somebody looks again. */
    private static final ServerScoped<Map<String, Long>> BARRED = ServerScoped.of(HashMap::new); // memory-only: a restart just looks once more
    private static final int BARS = 20;
    /** Roads keep this far from a camp, a Totem, a Nest or a city that isn't theirs to go to. */
    private static final int ROOM = 32;
    /** A path whose tribe has its camp further than this from the path's end was drawn before it moved. */
    private static final int MOVED = 40;

    /** A job for each side. */
    static void dawn(MinecraftServer server, List<Runnable> jobs) {
        if (!RivalRoads.enabled() || SharedTestWorld.is(server)) return; // roads would run over other tests' arenas
        Map<UUID, List<RivalCity>> sides = RealmWars.sides(server);
        for (UUID side : sides.keySet()) jobs.add(() -> dawn(server, side, sides));
    }

    private static void dawn(MinecraftServer server, UUID side, Map<UUID, List<RivalCity>> sides) {
        List<RivalCity> cities = sides.get(side).stream().filter(c -> c.placed() && !LowCities.is(c) && RivalActs.free(server, c.id())).toList();
        for (String dim : cities.stream().map(RivalCity::dim).distinct().toList()) dawn(server, side, dim, cities.stream().filter(c -> c.dim().equals(dim)).toList(), sides);
    }

    private static void dawn(MinecraftServer server, UUID side, String dim, List<RivalCity> cities, Map<UUID, List<RivalCity>> sides) {
        ServerLevel level = RivalCities.level(server, dim).orElse(null);
        if (level == null) return;
        Roads.Data d = Roads.Data.get(server);
        List<RivalCity> own = new ArrayList<>(cities);
        for (RivalCity c : cities) for (RivalCity k : Castles.of(server, c.id())) if (k.placed() && k.dim().equals(dim)) own.add(k);
        Set<UUID> ids = new HashSet<>();
        for (RivalCity c : own) ids.add(c.id());

        List<Roads.Road> begun = new ArrayList<>();
        for (Roads.Road r : d.all()) {
            if (!ids.contains(r.builder) || r.finished || RivalRoads.byTraders(server, r) || TownSavedData.get(server).get(r.target).isPresent()) continue;
            if (stale(server, r)) d.roads.remove(r.key());
            else if (r.progress < r.length() && goesOn(server, r)) begun.add(r);
        }
        int crews = RoadNet.crews(cities.size());
        if (begun.size() < crews) next(server, level, side, own, sides).ifPresent(begun::add); // one a day: drawing it is the dear part
        begun.stream().limit(crews).forEach(r -> r.progress = Math.min(r.length(), r.progress + (r.path ? RoadNet.PATH_PACE : RoadNet.PACE)));
        d.setDirty();
    }

    /** A path to a tribe that has moved its camp or is gone, with nothing laid yet. */
    private static boolean stale(MinecraftServer server, Roads.Road r) {
        if (!r.path || r.laid > 0) return false;
        RouteLine.Point end = r.line.points().get(r.line.points().size() - 1);
        return RivalSavedData.get(server).get(r.target).filter(t -> end.dist(new RouteLine.Point(t.camp().x(), t.camp().z())) <= MOVED).isEmpty();
    }

    /** Whether the crew may work on a road: its two ends stand, are at peace with each other, and neither is besieged. */
    static boolean goesOn(MinecraftServer server, Roads.Road r) {
        if (Sieges.on(server, r.builder).isPresent() || Sieges.on(server, r.target).isPresent()) return false;
        if (r.path) return RivalSavedData.get(server).get(r.target).isPresent() && Villages.city(server, r.target).filter(c -> RealmWars.atWar(server, r.builder, c.id())).isEmpty();
        return RivalCityData.get(server).get(r.target).isPresent() && !RealmWars.atWar(server, r.builder, r.target);
    }

    // ---- the next road ----------------------------------------------------------------------------------------------

    private static Optional<Roads.Road> next(MinecraftServer server, ServerLevel level, UUID side, List<RivalCity> own, Map<UUID, List<RivalCity>> sides) {
        Roads.Data d = Roads.Data.get(server);
        String dim = own.get(0).dim();
        long day = WorldClock.day(server);
        List<RoadNet.Place> cities = own.stream().map(RealmRoads::place).toList(), tribes = new ArrayList<>();
        for (RivalCity c : own) for (RivalTribe t : Villages.of(server, c.id())) if (stands(t, dim)) tribes.add(place(t, c.id()));
        Optional<RoadNet.Link> link = RoadNet.next(Civilizations.seat(server, own.get(0).id()), cities, tribes, friends(server, side, own, sides),
                (a, b) -> d.get(a, b).isPresent() || d.get(b, a).isPresent(), (a, b) -> BARRED.get().getOrDefault(pair(a, b), Long.MIN_VALUE) > day, RivalCityData.get(server).rings().wide(1000) / 1000.0);
        if (link.isEmpty()) return Optional.empty();
        Optional<Roads.Road> r = draw(server, level, link.get());
        if (r.isEmpty()) BARRED.get().put(pair(link.get().from(), link.get().to()), day + BARS);
        return r;
    }

    private static String pair(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + " " + b : b + " " + a;
    }

    private static RoadNet.Place place(RivalCity c) {
        return new RoadNet.Place(c.id(), c.x(), c.z(), c.citizens(), null);
    }

    private static RoadNet.Place place(RivalTribe t, UUID home) {
        return new RoadNet.Place(t.id(), t.camp().x(), t.camp().z(), t.members(), home);
    }

    /** Whether a tribe is there to be gone to over land. */
    private static boolean stands(RivalTribe t, String dim) {
        return t.camp().dim().equals(dim) && t.dwelling().buildable() && t.totemStanding() && t.members() > 0;
    }

    /** Whom a side is on good terms with: neighbours at peace, without a grudge or a nemesis between them, free tribes, and tribes allied to a town that is its friend. */
    private static List<RoadNet.Friend> friends(MinecraftServer server, UUID side, List<RivalCity> own, Map<UUID, List<RivalCity>> sides) {
        List<RoadNet.Friend> out = new ArrayList<>();
        String dim = own.get(0).dim();
        RivalCity ours = seat(server, own);
        sides.forEach((other, theirs) -> {
            List<RivalCity> there = theirs.stream().filter(c -> c.placed() && !LowCities.is(c) && c.dim().equals(dim)).toList();
            if (other.equals(side) || there.isEmpty() || Conquest.apart(server, side, other) || RealmWars.atWar(server, ours.id(), there.get(0).id())) return;
            boolean trades = TradeAgreements.between(server, side, other).isPresent();
            RivalCity seat = seat(server, there);
            boolean cold = TradeAgreements.grudge(server, side, other) < 0 || TradeAgreements.grudge(server, other, side) < 0
                    || hates(server, ours, seat) || hates(server, seat, ours);
            if (trades || !cold) out.add(new RoadNet.Friend(there.stream().map(RealmRoads::place).toList(), false, trades));
        });
        Set<UUID> reached = new HashSet<>();
        for (Roads.Road r : Roads.Data.get(server).all()) if (r.path) reached.add(r.target);
        for (RivalTribe t : Villages.onTheirOwn(server)) if (stands(t, dim) && !reached.contains(t.id())) out.add(new RoadNet.Friend(List.of(place(t, null)), true, false));
        for (Town town : TownSavedData.get(server).all()) {
            if (own.stream().noneMatch(c -> !c.castle() && RivalCities.relation(server, c, town) >= Reputation.Band.FRIENDLY.floor())) continue;
            for (RivalTribe t : RivalSavedData.get(server).all())
                if (t.tribe().equals(town.id()) && stands(t, dim) && !reached.contains(t.id()) && Alliances.isAlly(server, t)) out.add(new RoadNet.Friend(List.of(place(t, null)), true, false));
        }
        return out;
    }

    /** Whether a side has the other for its nemesis. Every civilization dislikes every other a little, so their opinion alone says nothing here. */
    private static boolean hates(MinecraftServer server, RivalCity ours, RivalCity theirs) {
        return RivalMinds.nemesis(server, ours.id()).filter(n -> Civilizations.together(server, n, theirs.id())).isPresent();
    }

    private static RivalCity seat(MinecraftServer server, List<RivalCity> cities) {
        return cities.stream().filter(c -> Civilizations.isSeat(server, c.id())).findFirst().orElse(cities.get(0));
    }

    /** Draws a road round everybody's land, joining the roads it comes near; empty if there is no way. */
    private static Optional<Roads.Road> draw(MinecraftServer server, ServerLevel level, RoadNet.Link link) {
        RivalCityData data = RivalCityData.get(server);
        Roads.Data d = Roads.Data.get(server);
        RivalCity from = data.get(link.from()).orElseThrow();
        RouteLine.Point a, b;
        if (link.path()) {
            RivalTribe t = RivalSavedData.get(server).get(link.to()).orElseThrow();
            a = RivalRoads.end(from, t.camp().x(), t.camp().z());
            double far = Math.max(1, Math.hypot(a.x() - t.camp().x(), a.z() - t.camp().z()));
            int out = CampPlan.REACH + 2;
            b = new RouteLine.Point(t.camp().x() + (int) Math.round((a.x() - t.camp().x()) / far * out), t.camp().z() + (int) Math.round((a.z() - t.camp().z()) / far * out));
        } else {
            RivalCity to = data.get(link.to()).orElseThrow();
            a = RivalRoads.end(from, to.x(), to.z());
            b = RivalRoads.end(to, from.x(), from.z());
        }
        RoadLine.Land land = land(server, level, link);
        Optional<List<RouteLine.Point>> way = RoadLine.find(a, b, land);
        if (way.isEmpty()) return Optional.empty();
        List<RouteLine> near = d.all().stream().filter(r -> way.get().stream().anyMatch(p -> r.outside(p.x(), p.z()) <= RouteLine.MERGE)).map(Roads.Road::line).toList();
        RouteLine line = new RouteLine(RouteLine.merge(way.get(), near, p -> !land.closed(p.x(), p.z())));
        if (!line.usable()) return Optional.empty();
        Roads.Road r = d.put(link.from(), link.to(), line);
        r.path = link.path();
        r.drawn = true;
        return Optional.of(r);
    }

    /** Where a road may not go: land anyone but its two ends has claimed, with a chunk to spare, and round every other city, camp, Totem and Nest. */
    private static RoadLine.Land land(MinecraftServer server, ServerLevel level, RoadNet.Link link) {
        String dim = level.dimension().location().toString();
        List<int[]> keepOff = new ArrayList<>();
        for (RivalCity c : RivalCityData.get(server).places())
            if (c.dim().equals(dim) && !c.id().equals(link.from()) && !c.id().equals(link.to())) keepOff.add(new int[]{c.x(), c.z(), c.reach() + 8});
        for (RivalTribe t : RivalSavedData.get(server).all())
            if (t.camp().dim().equals(dim) && !t.id().equals(link.to())) keepOff.add(new int[]{t.camp().x(), t.camp().z(), ROOM});
        TribeSavedData.get(server).all().forEach(t -> {
            if (t.totem() != null && t.totem().dim().equals(dim)) keepOff.add(new int[]{t.totem().x(), t.totem().z(), 2 * ROOM});
        });
        NestLedger.get(server).nests().keySet().forEach(n -> {
            if (n.dimension().equals(level.dimension())) keepOff.add(new int[]{n.pos().getX(), n.pos().getZ(), ROOM});
        });
        var sea = RivalCities.land(level);
        return new RoadLine.Land() {
            @Override
            public boolean closed(int x, int z) {
                for (int[] k : keepOff) if (Math.hypot(k[0] - x, k[1] - z) < k[2]) return true;
                for (int dx = -16; dx <= 16; dx += 16) for (int dz = -16; dz <= 16; dz += 16) {
                    Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), new BlockPos(x + dx, 0, z + dz));
                    if (owner.isPresent() && !owner.get().id().equals(link.from()) && !owner.get().id().equals(link.to())) return true;
                }
                return false;
            }

            @Override
            public boolean sea(int x, int z) {
                return sea.sea(x, z);
            }
        };
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    /** A dawn for the sides of these cities alone. */
    public static void forTestsDawn(MinecraftServer server, Set<UUID> cities) {
        Map<UUID, List<RivalCity>> sides = new java.util.LinkedHashMap<>();
        RealmWars.sides(server).forEach((side, l) -> {
            List<RivalCity> in = l.stream().filter(c -> cities.contains(c.id())).toList();
            if (!in.isEmpty()) sides.put(side, in);
        });
        for (UUID side : sides.keySet()) dawn(server, side, sides);
    }

    /** A path of dirt along a line, with the ground under it surveyed. */
    public static Roads.Road forTestsPath(MinecraftServer server, UUID city, UUID tribe, RouteLine line) {
        Roads.Road r = Roads.lay(server, server.overworld(), city, tribe, line);
        r.path = r.drawn = true;
        return r;
    }
}

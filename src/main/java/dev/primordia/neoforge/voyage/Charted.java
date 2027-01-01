package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.craft.CraftRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ship.Places;
import dev.primordia.core.voyage.ship.Places.Kind;
import dev.primordia.core.voyage.ship.Places.Poi;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The places on a ship's consoles. A player's own places are always there, with the cities they have met and the stations and
 * marks they have found; the Survey scanner adds what else is round the ship. Only what the server already knows of is
 * looked at: no chunk is loaded and no ground searched.
 */
public final class Charted {
    private Charted() {}

    /** What each player's scanner has found, by world and place. */
    private static final ServerScoped<Map<UUID, Set<String>>> scanned = ServerScoped.perPlayer(HashMap::new); // memory-only: scanned again
    /** What each player was shown last. */
    private static final ServerScoped<Map<UUID, VoyagePayloads.Charted>> shown = ServerScoped.perPlayer(HashMap::new); // memory-only: shown again

    static void register() {
        WorldClock.everyPlayer(20, p -> {
            ShipEntity ship = p.getVehicle() instanceof ShipEntity s ? s : p.level().dimension() == Interiors.KEY ? Interiors.body(p.server, Interiors.plotOf(p)).orElse(null) : null;
            if (ship == null) {
                shown.get().remove(p.getUUID());
                return;
            }
            VoyagePayloads.Charted now = new VoyagePayloads.Charted(ship.level().dimension().location(), seen(p, ship));
            if (!now.equals(shown.get().put(p.getUUID(), now))) Net.send(p, now);
        });
    }

    /** What a player's consoles show from where the ship is. */
    public static List<Poi> seen(ServerPlayer p, ShipEntity ship) {
        ServerLevel level = (ServerLevel) ship.level();
        Set<String> found = scanned.get().getOrDefault(p.getUUID(), Set.of());
        List<Poi> out = new ArrayList<>();
        double sight = ship.sight(), own = senses(ship, sight);
        for (Place x : all(p, level, ship))
            if (x.known || found.contains(key(level, x.poi)) || x.poi.from(ship.getX(), ship.getY(), ship.getZ()) <= own) out.add(x.poi);
        return Places.near(out, ship.getX(), ship.getY(), ship.getZ(), sight);
    }

    /** How near a place nobody has met yet shows without the scanner: sharp eyes pick it out, and ears hear it off the ground. 0 for plain ones. */
    private static double senses(ShipEntity ship, double sight) {
        boolean hears = ship.watchers().stream().anyMatch(r -> CraftRules.has(r.abilities(), CraftRules.Sense.ECHO));
        return Places.SCAN * Math.max(sight - 1, hears ? 0.5 : 0);
    }

    /** The scanner sweeps the land round the ship. How many places it found that weren't on the consoles. */
    public static int scan(ServerPlayer p, ShipEntity ship) {
        ServerLevel level = (ServerLevel) ship.level();
        Set<String> found = scanned.get().computeIfAbsent(p.getUUID(), k -> new HashSet<>());
        int n = 0;
        for (Place x : all(p, level, ship))
            if (!x.known && x.poi.from(ship.getX(), ship.getY(), ship.getZ()) <= Places.SCAN * ship.powered().range() * ship.sight() && found.add(key(level, x.poi))) n++;
        return n;
    }

    /** @param known whether it is shown without a scan */
    private record Place(Poi poi, boolean known) {}

    private static String key(ServerLevel level, Poi p) {
        return Voyage.dim(level) + " " + p.kind() + " " + (int) p.x() + " " + (int) p.z();
    }

    private static List<Place> all(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        List<Place> out = new ArrayList<>();
        MinecraftServer server = p.server;
        if (Deep.is(level)) {
            Deep.systemOf(level, ship.position()).ifPresent(star -> Deep.layout(server, star).bodies().forEach(b -> out.add(new Place(new Poi(Kind.SPACE, b.name(), b.x(), b.y(), b.z()), true))));
            return out;
        }
        String here = Voyage.dim(level);
        Voyage.Data d = Voyage.Data.get(server);
        Town town = Voyage.town(p).orElse(null);
        if (town != null) {
            d.pad(town.id()).filter(s -> s.dim().equals(here)).ifPresent(s -> out.add(place(Kind.PAD, "", s.pos(), true)));
            if (town.hall() != null && town.hall().dim().equals(here)) out.add(place(Kind.TOWN, town.name(), new BlockPos(town.hall().x(), town.hall().y(), town.hall().z()), true));
            for (Outpost o : d.outposts(town.id()).values()) if (o.dim().equals(here)) out.add(place(Kind.OUTPOST, "", Outposts.pos(o), true));
        }
        for (GlobalPos nest : NestLedger.ownedBy(server, p.getUUID())) if (nest.dimension() == level.dimension()) out.add(place(Kind.NEST, "", nest.pos(), true));
        for (RivalCity c : RivalCityData.get(server).all())
            if (c.dim().equals(here) && c.x() != RivalCity.UNPLACED) out.add(place(Kind.CITY, c.name(), new BlockPos(c.x(), c.y(), c.z()), c.met()));
        for (RivalTribe r : RivalSavedData.get(server).all()) {
            Tribe.Totem at = r.camp();
            if (at != null && at.dim().equals(here)) out.add(place(Kind.CAMP, r.name(), new BlockPos(at.x(), at.y(), at.z()), false));
        }
        Planets.entryAt(level).ifPresent(planet -> {
            Empires.Data.get(server).site(planet.getKey()).filter(s -> s.dim().equals(here)).ifPresent(s -> out.add(place(Kind.POST, "", s.pos(), true)));
            var life = planet.getValue().life();
            d.waymark(planet.getKey()).ifPresentOrElse(s -> out.add(place(Kind.WAYMARK, "", s.pos(), true)), () -> {
                if (life.hasWaymark()) out.add(place(Kind.WAYMARK, "", new BlockPos(life.waymark().get(0), level.getSeaLevel(), life.waymark().get(1)), false));
            });
        });
        return out;
    }

    private static Place place(Kind kind, String name, BlockPos at, boolean known) {
        return new Place(new Poi(kind, name, at.getX() + 0.5, at.getY(), at.getZ() + 0.5), known);
    }
}

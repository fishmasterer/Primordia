package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.SystemEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.GlobePin;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.FindRules;
import dev.primordia.neoforge.home.HomeFindsWorld;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.voyage.space.DeepPayloads;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The places of a player's own that are marked on the planets' globes ({@link GlobePin}): their town's outposts, the
 * finds their team has used, and at home their Launch Pad, their town and the finds they or their tribe have been at.
 * A find nobody has been to is never told: it stays one of the scan's signals.
 */
public final class Pins {
    private Pins() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((SystemEvent.Arrived e) -> {
            if (e.getEntity() instanceof ServerPlayer p) Net.send(p, new DeepPayloads.Pins(all(p)));
        });
    }

    /** All of a player's pins, by planet. */
    public static CompoundTag all(ServerPlayer p) {
        Map<String, List<GlobePin>> pins = new HashMap<>();
        Voyage.Data data = Voyage.Data.get(p.server);
        Optional<Town> town = Voyage.town(p);
        for (Outpost o : data.allOutposts())
            if (town.isPresent() && o.town().equals(town.get().id())) add(pins, o.planet(), GlobePin.Kind.OUTPOST, o.x(), o.z(), half(o.planet()));
        for (var e : data.teamFinds(Galaxies.team(p)).entrySet()) {
            Optional<PlanetRecipe> r = RuntimePlanets.recipe(p.server, e.getKey()); // a planet someone has been to is kept
            if (r.isEmpty()) continue;
            List<Site> sites = r.get().sites();
            for (int i = 0; i < sites.size(); i++)
                if (e.getValue().contains(FindRules.USED + i)) add(pins, e.getKey(), GlobePin.Kind.FIND, sites.get(i).x(), sites.get(i).z(), half(e.getKey()));
        }
        home(p, town, pins);
        CompoundTag out = new CompoundTag();
        pins.forEach((planet, all) -> out.putIntArray(planet, GlobePin.pack(all)));
        return out;
    }

    private static void home(ServerPlayer p, Optional<Town> town, Map<String, List<GlobePin>> pins) {
        String dim = Jumps.homeDim(p);
        ServerLevel level = Jumps.level(p.server, dim);
        if (level == null) return;
        // The land round your pad is what the ball shows, as when you fly down to it.
        BlockPos middle = Jumps.homePad(p).map(Voyage.Site::pos).orElse(p.server.overworld().getSharedSpawnPos());
        int half = SystemLayout.HOME_HALF;
        if (Jumps.homePad(p).isPresent()) add(pins, SystemLayout.HOME, GlobePin.Kind.PAD, 0, 0, half);
        town.map(Town::hall).filter(h -> h.dim().equals(dim)).ifPresent(h -> add(pins, SystemLayout.HOME, GlobePin.Kind.TOWN, h.x() - middle.getX(), h.z() - middle.getZ(), half));
        for (HomeFindsWorld.Placed f : HomeFindsWorld.visited(p, level)) add(pins, SystemLayout.HOME, GlobePin.Kind.FIND, f.x() - middle.getX(), f.z() - middle.getZ(), half);
    }

    private static double half(String planet) {
        return Deep.half(Planets.get(planet));
    }

    private static void add(Map<String, List<GlobePin>> pins, String planet, GlobePin.Kind kind, double x, double z, double half) {
        GlobePin.at(kind, x, z, half).ifPresent(pin -> pins.computeIfAbsent(planet, k -> new ArrayList<>()).add(pin));
    }
}

package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a town's raised Houses hang over the street: their awnings and bay windows. The citizens who lay streets, kerbs and
 * lamps look for the ground from above, and look past these.
 */
final class Overhangs {
    private Overhangs() {}

    /** The spots are gathered again after this many ticks: nothing about a street is that urgent. */
    private static final int FRESH = 100;

    private record Found(long at, Set<Long> spots) {}

    private static final ServerScoped<Map<String, Found>> FOUND = ServerScoped.of(() -> new HashMap<>()); // memory-only: worked out from the work orders
    private static final ServerScoped<Map<UUID, Set<Long>>> BY_ORDER = ServerScoped.of(() -> new HashMap<>()); // memory-only: an order's blueprint and place never change

    /** Whether a spot is where a building of a town here hangs over ground that isn't its own. */
    static boolean at(ServerLevel level, BlockPos pos) {
        String dim = level.dimension().location().toString();
        long now = level.getGameTime();
        Found f = FOUND.get().get(dim);
        if (f == null || now - f.at() >= FRESH || now < f.at()) FOUND.get().put(dim, f = new Found(now, gather(level, dim)));
        return f.spots().contains(pos.asLong());
    }

    private static Set<Long> gather(ServerLevel level, String dim) {
        Set<Long> out = new HashSet<>();
        Map<UUID, Set<Long>> known = new HashMap<>();
        TownSavedData data = TownSavedData.get(level.getServer());
        for (Town t : data.all()) {
            if (!t.hall().dim().equals(dim)) continue;
            for (TownBuilding.Placed b : data.buildings(t.id())) {
                if (b.kind() != TownBuilding.HOUSE) continue;
                Set<Long> spots = BY_ORDER.get().get(b.order());
                if (spots == null) spots = spots(level, b.order());
                known.put(b.order(), spots);
                out.addAll(spots);
            }
        }
        BY_ORDER.get().clear();
        BY_ORDER.get().putAll(known);
        return out;
    }

    private static Set<Long> spots(ServerLevel level, UUID order) {
        Set<Long> out = new HashSet<>();
        WorkData.get(level.getServer()).board().get(order).filter(o -> BuildingLevels.levelOf(o.blueprint()) > 1).ifPresent(o -> Blueprints.get(o.blueprint()).ifPresent(bp -> {
            for (Blueprint.Placement p : Building.steps(bp, o.turns()))
                if (Math.max(Math.abs(p.x()), Math.abs(p.z())) > CityPlan.PLOT / 2) out.add(Building.posOf(o, p).asLong());
        }));
        return out;
    }
}

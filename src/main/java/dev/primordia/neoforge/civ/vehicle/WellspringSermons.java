package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.Wellsprings.Site;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.WellspringDeals;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Preaching to the few people at a wellspring that a city holds: as at the city ({@link Preaching}), and by the same rules of
 * strength and ease, but once they are all won over the town has the wellspring and not the city.
 */
final class WellspringSermons {
    private WellspringSermons() {}

    private record Key(UUID site, UUID town) {}

    private static final ServerScoped<Map<Key, Map<VehicleEntity, Long>>> heard = ServerScoped.of(LinkedHashMap::new); // memory-only: who preaches where this second
    private static final int SILENT_AFTER = 45;

    /** Why a town can't preach here now, or empty. */
    static Optional<Component> refusal(MinecraftServer server, Site s, Town t) {
        if (!Preaching.enabled()) return Optional.of(Notify.text("civ.errands.no_preaching"));
        Optional<Component> no = WellspringDeals.refusal(server, s, t);
        if (no.isPresent()) return no;
        RivalCity c = RivalCityData.get(server).get(s.who()).orElseThrow();
        String deaf = Preaching.refusal(server, c, t);
        return deaf == null ? Optional.empty() : Optional.of(Notify.text(deaf, c.name()));
    }

    /** A preaching vehicle's second, with no city in earshot. */
    static void hear(ServerLevel level, VehicleEntity v, Town t) {
        MinecraftServer server = level.getServer();
        String dim = level.dimension().location().toString();
        for (Site s : WellspringWorld.Data.get(server).all()) {
            if (!s.dim().equals(dim) || s.distanceTo(v.getBlockX(), v.getBlockZ()) > FleetTuning.now().reach()) continue;
            Optional<Component> no = refusal(server, s, t);
            if (no.isPresent()) {
                if (WellspringWorld.stores() && !t.id().equals(s.who()) && (level.getGameTime() / 20 + v.getId()) % 5 == 0)
                    for (var e : v.getPassengers()) if (e instanceof ServerPlayer p) Notify.bar(p, no.get());
                return;
            }
            heard.get().computeIfAbsent(new Key(s.id(), t.id()), k -> new LinkedHashMap<>()).put(v, level.getGameTime());
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.NOTE, v.getX(), v.getY() + 2, v.getZ(), 2, 0.6, 0.3, 0.6, 1);
            return;
        }
    }

    /** One tick of preaching at every wellspring, and of drifting back where nobody preaches. Only for towns with a member on. */
    static void count(MinecraftServer server) {
        if (!WellspringWorld.stores()) return;
        WellspringWorld.Data d = WellspringWorld.Data.get(server);
        for (Site s : d.all()) {
            for (Town t : TownSavedData.get(server).all()) {
                List<VehicleEntity> by = preachers(new Key(s.id(), t.id()));
                WellspringRules.Claim was = d.claim(s.id(), t.id());
                if (by.isEmpty() && was.swayed() == 0 || !Preaching.anyoneOn(server, t)) continue;
                if (!by.isEmpty() && refusal(server, s, t).isPresent()) by = List.of();
                double strength = 0, ease = 1;
                if (!by.isEmpty()) {
                    RivalCity c = RivalCityData.get(server).get(s.who()).orElseThrow();
                    strength = PreachRules.strength(by.stream().map(v -> v.stats().voice()).toList(), Vehicles.fleet(server, t.id()).purposes().contains(FrameStats.Purpose.MISSIONARY));
                    ease = PreachRules.ease(GrandActs.mood(server, c), c.trait(), Influence.lessRenowned(server, t, c));
                }
                WellspringRules.Claim now = was.preached(strength, ease);
                d.putClaim(s.id(), t.id(), now);
                if (by.isEmpty()) continue;
                ServerLevel level = (ServerLevel) by.get(0).level();
                if (now.won() && WellspringDeals.take(level, s, t, "sway")) {
                    heard.get().keySet().removeIf(k -> k.site().equals(s.id()));
                    break;
                }
                for (UUID m : RivalCities.members(server, t)) {
                    ServerPlayer p = server.getPlayerList().getPlayer(m);
                    if (p != null && p.level() == level && p.distanceToSqr(by.get(0)) <= 48 * 48) Notify.bar(p, Notify.Tone.NEWS, "civ.wellsprings.swaying", now.bars(0).get(Bar.SWAY));
                }
            }
        }
    }

    private static List<VehicleEntity> preachers(Key k) {
        Map<VehicleEntity, Long> all = heard.get().get(k);
        if (all == null) return List.of();
        all.entrySet().removeIf(e -> e.getKey().isRemoved() || e.getKey().level().getGameTime() - e.getValue() > SILENT_AFTER || !Preaching.ready(e.getKey()));
        if (all.isEmpty()) heard.get().remove(k);
        return new ArrayList<>(all.keySet());
    }
}

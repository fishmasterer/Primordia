package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.vehicle.CrewOrders;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Vehicles preaching at rival cities ({@link PreachRules}): a missionary vehicle, parked near a city with someone aboard to
 * work it, wins its citizens over to the town, and they come out to listen. Only rival cities hear it, never a player's town,
 * and only while a member of the preaching town is on. What a town has won is kept in its standing with the city.
 */
public final class Preaching {
    private Preaching() {}

    /** A town's vehicles preaching at a city, by when each was last heard, and how many of the citizens shown listen. */
    private static final class Sermon {
        final UUID town, city;
        final Map<VehicleEntity, Long> heard = new LinkedHashMap<>();
        double share = LEAST_CROWD;

        Sermon(UUID town, UUID city) {
            this.town = town;
            this.city = city;
        }
    }

    private static final ServerScoped<Map<String, Sermon>> sermons = ServerScoped.of(LinkedHashMap::new); // memory-only: who preaches where this second
    /** A vehicle not heard for this many ticks has stopped. */
    private static final int SILENT_AFTER = 45;
    /** The share of the citizens shown that comes out at once; the rest come as they are won over. */
    private static final double LEAST_CROWD = 0.4;
    /** Members of the town this near a preaching vehicle are told how it goes. */
    private static final double TOLD = 48;

    static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.PREACHING);
    }

    // ---- a vehicle, each second -------------------------------------------------------------------------------

    /** Whether a vehicle could preach where it stands: made for it, parked, and with a member or a crew at work aboard. */
    static boolean ready(VehicleEntity v) {
        return v.getDeltaMovement().horizontalDistanceSqr() <= 0.0025 && works(v);
    }

    /** The same on the move. */
    static boolean works(VehicleEntity v) {
        if (v.town() == null || v.stats().voice() <= 0 || v.aloft() || v.knockedOut() || v.refitting()) return false;
        return v.crew().anyMatch(e -> e instanceof ServerPlayer p && !p.isSpectator() && Vehicles.mayUse(p, v))
                || (v.crewMode() == CrewOrders.Mode.WORK || v.trip() != null && v.trip().there) && v.crew().findAny().isPresent();
    }

    /** The nearest city whose people can hear a vehicle: one the town doesn't hold. A crew sent to one preaches at that one. */
    @Nullable
    private static RivalCity inEarshot(ServerLevel level, VehicleEntity v) {
        int reach = FleetTuning.now().reach();
        RivalCity best = null;
        double least = Double.MAX_VALUE;
        for (RivalCity c : Vehicles.citiesNear(level, v.getX(), v.getZ(), reach, v.town())) {
            double edge = Math.max(Math.abs(v.getX() - c.x()), Math.abs(v.getZ() - c.z())) - RivalCityLayout.footprint(c.size());
            if (edge <= reach && v.trip() != null && c.id().equals(v.trip().city)) return c;
            if (edge <= reach && edge < least) {
                best = c;
                least = edge;
            }
        }
        return best;
    }

    static void hear(ServerLevel level, VehicleEntity v) {
        if (!ready(v) || !enabled()) return;
        MinecraftServer server = level.getServer();
        RivalCity c = inEarshot(level, v);
        Town t = TownSavedData.get(server).get(v.town()).orElse(null);
        if (t == null || !anyoneOn(server, t)) return;
        if (c == null) {
            WellspringSermons.hear(level, v, t);
            return;
        }
        long now = level.getGameTime();
        String deaf = refusal(server, c, t);
        if (deaf != null) {
            if ((now / 20 + v.getId()) % 5 == 0) tell(level, t, List.of(v), Notify.Tone.HINT, deaf, c.name());
            return;
        }
        sermons.get().computeIfAbsent(t.id() + "|" + c.id(), k -> new Sermon(t.id(), c.id())).heard.put(v, now);
        show(level, v, c, now);
    }

    /** Why a city won't listen to a town now, as a message key; null if it will. */
    @Nullable
    static String refusal(MinecraftServer server, RivalCity c, Town t) {
        if (!RivalCityData.get(server).atlas(t.id()).contains(c.id())) return "civ.preaching.off_atlas";
        if (Sieges.on(server, c.id()).isPresent()) return "civ.preaching.besieged";
        if (RivalCities.relation(server, c, t) <= RivalCityRules.HOSTILE) return "civ.preaching.hostile";
        long online = TownSavedData.get(server).onlineDays(t.id());
        return RivalCityData.get(server).existing(c.id(), t.id()).filter(s -> drivenOff(s, online)).isPresent() ? "civ.preaching.driven_off_today" : null;
    }

    private static boolean drivenOff(CityStanding s, long online) {
        return s.progress(PreachRules.ROUTE, PreachRules.DRIVEN) == (int) online + 1; // 0 is never
    }

    static boolean anyoneOn(MinecraftServer server, Town t) {
        for (UUID m : RivalCities.members(server, t)) if (server.getPlayerList().getPlayer(m) != null) return true;
        return false;
    }

    /** The music, and one of the crowd showing how it takes it. */
    private static void show(ServerLevel level, VehicleEntity v, RivalCity c, long now) {
        level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getY() + 2, v.getZ(), 2, 0.6, 0.3, 0.6, 1);
        if ((now / 20 + v.getId()) % 4 == 0) {
            var sound = v.design().layout().modules().stream().anyMatch(p -> p.id().endsWith("horn")) ? PrimordiaSounds.TRIBE_HORN : v.stats().voice() > 1 ? PrimordiaSounds.FESTIVAL_BASS : PrimordiaSounds.TRIBE_DRUM;
            level.playSound(null, v.blockPosition(), sound.get(), SoundSource.NEUTRAL, 0.7f, 0.9f + level.random.nextFloat() * 0.2f);
        }
        List<Entity> near = RivalCityWorld.folk(level.getServer(), c.id());
        near.removeIf(e -> e.distanceToSqr(v) > 12 * 12);
        if (near.isEmpty() || !(near.get(level.random.nextInt(near.size())) instanceof CreatureEntity e)) return;
        e.getLookControl().setLookAt(v);
        switch (PreachRules.crowd(GrandActs.mood(level.getServer(), c))) {
            case ANGRY -> level.sendParticles(ParticleTypes.ANGRY_VILLAGER, e.getX(), e.getEyeY() + 0.4, e.getZ(), 1, 0.2, 0.1, 0.2, 0);
            case DANCING -> {
                if (e.onGround()) e.getJumpControl().jump();
                level.sendParticles(ParticleTypes.NOTE, e.getX(), e.getEyeY() + 0.5, e.getZ(), 1, 0.2, 0.1, 0.2, 1);
            }
            case INDIFFERENT -> {}
        }
    }

    /** Where a shown citizen of a city stands to listen; null if it doesn't. */
    @Nullable
    public static BlockPos called(ServerLevel level, UUID city, int index, int shown) {
        for (Sermon s : sermons.get().values()) {
            if (!s.city.equals(city) || index >= Math.ceil(shown * s.share)) continue;
            List<VehicleEntity> all = heard(level, s);
            if (!all.isEmpty()) return all.get(index % all.size()).blockPosition();
        }
        return null;
    }

    private static List<VehicleEntity> heard(ServerLevel level, Sermon s) {
        long now = level.getGameTime();
        s.heard.entrySet().removeIf(e -> now - e.getValue() > SILENT_AFTER || e.getKey().isRemoved() || e.getKey().level() != level || !ready(e.getKey()));
        return new ArrayList<>(s.heard.keySet());
    }

    // ---- the city, each tick of preaching ---------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (server.overworld().getGameTime() % (FleetTuning.now().tickSeconds() * 20L) == 0) count(server);
    }

    /** One tick of preaching everywhere: citizens won over where a town preaches, and drifting back where it doesn't. */
    public static void count(MinecraftServer server) {
        if (!enabled()) return;
        WellspringSermons.count(server);
        RivalCityData data = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all()) {
            if (!anyoneOn(server, t)) continue;
            for (UUID id : data.atlas(t.id())) {
                RivalCity c = data.get(id).orElse(null);
                if (c == null) continue;
                Sermon s = sermons.get().get(t.id() + "|" + c.id());
                CityStanding at = data.existing(c.id(), t.id()).orElse(null);
                if (s == null && (at == null || at.holds() || at.progress(PreachRules.ROUTE, PreachRules.SWAYED) == 0)) continue;
                ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                        net.minecraft.resources.ResourceLocation.parse(c.dim())));
                List<VehicleEntity> preachers = s == null || level == null || at != null && at.holds() ? List.of() : heard(level, s);
                if (preachers.isEmpty()) sermons.get().remove(t.id() + "|" + c.id());
                step(server, level, t, c, s, preachers);
            }
        }
    }

    private static void step(MinecraftServer server, @Nullable ServerLevel level, Town t, RivalCity c, @Nullable Sermon sermon, List<VehicleEntity> preachers) {
        RivalCityData data = RivalCityData.get(server);
        long online = TownSavedData.get(server).onlineDays(t.id());
        CityStanding s = data.standing(c.id(), t.id(), online);
        double mood = GrandActs.mood(server, c);
        var crowd = PreachRules.crowd(mood);
        if (!preachers.isEmpty() && crowd == PreachRules.Crowd.ANGRY && !GrandActs.dark(server, c.id()) && shoutedDown(level, t, c, s, online, preachers)) return;
        s = data.standing(c.id(), t.id(), online);
        int swayed = s.progress(PreachRules.ROUTE, PreachRules.SWAYED);
        double strength = 0, ease = 1;
        if (!preachers.isEmpty()) {
            boolean raised = Vehicles.fleet(server, t.id()).purposes().contains(FrameStats.Purpose.MISSIONARY);
            strength = PreachRules.strength(preachers.stream().map(v -> v.stats().voice()).toList(), raised);
            int renown = Influence.renown(server, t).total();
            ease = PreachRules.ease(mood, c.trait(), Influence.lessRenowned(server, t, c)) * InfluenceRules.outshine(100, Influence.outshone(server, t, c, renown)) / 100;
            if (LineageRules.townMark(t.style()) == LineageRules.Mark.FRIENDLY) ease *= LineageRules.TOWN_MARK;
        }
        int next = PreachRules.after(swayed, strength, ease, PreachRules.entertainment(c),
                PreachRules.room(s.bar(Bar.SWAY), swayed, RivalCities.influenceCap(server, c, t), c.citizens()));
        boolean won = RivalCities.preached(server, c.id(), t.id(), next);
        if (preachers.isEmpty()) return;
        if (won) {
            sermons.get().values().removeIf(x -> x.city.equals(c.id()) && x.town.equals(t.id()));
            return;
        }
        int bar = data.standing(c.id(), t.id(), online).bar(Bar.SWAY);
        sermon.share = LEAST_CROWD + (1 - LEAST_CROWD) * bar / 100;
        String how = next <= swayed ? "civ.preaching.no_further" : switch (crowd) {
            case ANGRY -> "civ.preaching.angry";
            case DANCING -> "civ.preaching.dancing";
            case INDIFFERENT -> "civ.preaching.listening";
        };
        tell(level, t, preachers, Notify.Tone.NEWS, how, c.name(), PreachRules.citizens(bar, c.citizens()), c.citizens());
    }

    /** An angry crowd that has listened long enough drives the town's preachers off for the day, if this is a day it does. */
    private static boolean shoutedDown(ServerLevel level, Town t, RivalCity c, CityStanding s, long online, List<VehicleEntity> preachers) {
        MinecraftServer server = level.getServer();
        int today = (int) online + 1;
        int heard = (s.progress(PreachRules.ROUTE, PreachRules.HEARD_DAY) == today ? s.progress(PreachRules.ROUTE, PreachRules.HEARD) : 0) + FleetTuning.now().tickSeconds();
        CityStanding next = s.withProgress(PreachRules.ROUTE, PreachRules.HEARD_DAY, today).withProgress(PreachRules.ROUTE, PreachRules.HEARD, heard);
        boolean driven = heard >= FleetTuning.now().driveOffSeconds() && PreachRules.drivesOff(t.id(), c.id(), online);
        if (driven) next = next.withProgress(PreachRules.ROUTE, PreachRules.DRIVEN, today);
        RivalCityData.get(server).put(next);
        if (!driven) return false;
        sermons.get().remove(t.id() + "|" + c.id());
        Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.preaching.driven_off", c.name());
        // A crew takes its vehicle home. One with a player aboard is theirs to drive.
        for (VehicleEntity v : preachers) {
            if (v.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer)) continue;
            v.setCrew(CrewOrders.Mode.NONE, null);
            KnockOuts.tow(level, v, "civ.preaching.went_home");
            v.ejectPassengers();
        }
        return true;
    }

    /** Tells the town's members aboard and near by, on the action bar. */
    private static void tell(ServerLevel level, Town t, List<VehicleEntity> by, Notify.Tone tone, String key, Object... args) {
        for (UUID m : RivalCities.members(level.getServer(), t)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(m);
            if (p != null && p.level() == level && by.stream().anyMatch(v -> v.distanceToSqr(p) <= TOLD * TOLD)) Notify.bar(p, tone, key, args);
        }
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Has a vehicle heard now, as its own second would. */
    public static void forTestsHear(ServerLevel level, VehicleEntity v) {
        hear(level, v);
    }
}

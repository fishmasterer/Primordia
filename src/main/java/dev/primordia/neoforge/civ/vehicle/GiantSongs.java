package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.GiantCharm;
import dev.primordia.core.progress.GiantRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Giants among a town's vehicles, as Spore's epic creatures are in this stage (docs/giants-in-civ.md): a wild one goes for any
 * vehicle that comes close, and vehicles that preach can charm one for a while. Then it follows them, spares the town, and fights
 * whom the town fights: a city it besieges, and rival vehicles it has struck. It never goes for a player or a player's town.
 */
public final class GiantSongs {
    private GiantSongs() {}

    /** In blocks: how far a charmed giant looks for someone to fight, how near it keeps to the vehicles, and how near a gate it breaks it. */
    private static final int LOOKS = 32, KEEPS = 10;
    /** Members of the town this near are told how it goes. */
    private static final double TOLD = 64;

    private static final ServerScoped<Map<UUID, GiantCharm>> charms = ServerScoped.of(HashMap::new); // memory-only: a charm lasts 90 seconds
    private static final ServerScoped<Map<UUID, VehicleEntity>> singers = ServerScoped.of(HashMap::new); // memory-only: whom each giant follows

    public static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            // Any player's blow breaks the charm, and so does its own side's.
            if (e.getEntity() instanceof CreatureEntity g && g.isGiant() && town(g) != null && e.getSource().getEntity() instanceof LivingEntity by
                    && (by instanceof ServerPlayer || by instanceof TamableAnimal a && a.getOwnerUUID() != null || spares(g, by))) end(g);
        });
        // A blow it had begun, or a stomp among its own side, does them nothing.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() instanceof CreatureEntity g && g.isGiant() && spares(g, e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e) -> {
            if (e.getLevel().isClientSide() || !(e.getEntity() instanceof CreatureEntity g) || !g.isGiant()) return;
            charms.get().remove(g.getUUID());
            singers.get().remove(g.getUUID());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> {
            charms.get().clear();
            singers.get().clear();
        });
    }

    /** The town a giant is charmed by now, or null. */
    @Nullable
    public static UUID town(Entity giant) {
        if (giant.level().isClientSide || charms.get().isEmpty()) return null;
        GiantCharm c = charms.get().get(giant.getUUID());
        return c != null && c.holds(WorldClock.now(giant.getServer())) ? c.whose() : null;
    }

    /** Whether a charmed giant leaves someone be: the town's people, their companions and its vehicles. */
    public static boolean spares(CreatureEntity giant, Entity other) {
        UUID town = town(giant);
        if (town == null) return false;
        if (other instanceof VehicleEntity v) return town.equals(v.town());
        UUID who = other instanceof ServerPlayer ? other.getUUID() : other instanceof TamableAnimal a ? a.getOwnerUUID() : null;
        MinecraftServer server = giant.getServer();
        return who != null && TownSavedData.get(server).get(town).filter(t -> RivalCities.members(server, t).contains(who)).isPresent();
    }

    // ---- singing ----------------------------------------------------------------------------------------------

    /** A preaching vehicle's second, moving or not: it sings to the nearest giant that hears it. */
    static void sing(ServerLevel level, VehicleEntity v) {
        if (!Preaching.enabled() || !Preaching.works(v) || (level.getGameTime() / 20 + v.getId()) % GiantCharm.EVERY_SECONDS != 0) return;
        MinecraftServer server = level.getServer();
        Town t = TownSavedData.get(server).get(v.town()).orElse(null);
        if (t == null || !Preaching.anyoneOn(server, t)) return;
        int reach = FleetTuning.now().reach();
        CreatureEntity g = level.getEntitiesOfClass(CreatureEntity.class, v.getBoundingBox().inflate(reach), c -> c.isGiant() && !c.roams() && !c.isTame() && c.isAlive() && dev.primordia.neoforge.tribe.TribeGiants.tribe(c) == null && c.distanceTo(v) <= reach)
                .stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(v))).orElse(null);
        if (g == null) return;
        long now = WorldClock.now(server);
        UUID had = town(g);
        GiantCharm next = GiantCharm.sung(charms.get().get(g.getUUID()), t.id(), GiantCharm.song(v.stats().voice()), now);
        charms.get().put(g.getUUID(), next);
        level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getY() + 2, v.getZ(), 2, 0.6, 0.3, 0.6, 1);
        if (next.holds(t.id(), now)) {
            singers.get().put(g.getUUID(), v);
            if (!t.id().equals(had)) {
                calm(g);
                tell(level, t, g, Notify.Tone.NEWS, "civ.giant_songs.charmed", g.getName().getString(), GiantCharm.SECONDS);
            }
        } else tell(level, t, g, Notify.Tone.HINT, "civ.giant_songs.listens", g.getName().getString(), Math.round(100 * next.points() / GiantCharm.NEEDED));
    }

    private static void calm(CreatureEntity g) {
        g.setTarget(null);
        g.setLastHurtByMob(null);
        g.getNavigation().stop();
    }

    private static void end(CreatureEntity g) {
        UUID town = town(g);
        charms.get().remove(g.getUUID());
        singers.get().remove(g.getUUID());
        calm(g);
        if (town != null) TownSavedData.get(g.getServer()).get(town).ifPresent(t -> tell((ServerLevel) g.level(), t, g, Notify.Tone.NEWS, "civ.giant_songs.over", g.getName().getString()));
    }

    // ---- a giant, each second ---------------------------------------------------------------------------------

    public static void second(CreatureEntity g, ServerLevel level) {
        GiantCharm c = charms.get().get(g.getUUID());
        if (c != null && c.whose() != null && !c.holds(WorldClock.now(level.getServer()))) {
            // It stays where it is, wild again.
            charms.get().remove(g.getUUID());
            singers.get().remove(g.getUUID());
            calm(g);
            TownSavedData.get(level.getServer()).get(c.whose()).ifPresent(t -> tell(level, t, g, Notify.Tone.NEWS, "civ.giant_songs.over", g.getName().getString()));
        }
        UUID town = town(g);
        if (town != null && TownSavedData.get(level.getServer()).get(town).filter(t -> Preaching.anyoneOn(level.getServer(), t)).isEmpty()) {
            end(g); // nobody of the town is on
            town = null;
        }
        if (town == null) wild(g, level);
        else charmed(g, level, town);
    }

    /** A wild one goes for a vehicle with someone aboard that comes as close as a person may not. */
    private static void wild(CreatureEntity g, ServerLevel level) {
        if (g.getTarget() instanceof VehicleEntity v && !prey(level, v)) g.setTarget(null);
        if (g.getTarget() != null) return;
        near(g, level, GiantRules.TERRITORY).stream().filter(e -> e instanceof VehicleEntity v && prey(level, v)).findFirst().ifPresent(g::setTarget);
    }

    private static boolean prey(ServerLevel level, VehicleEntity v) {
        if (!v.isAlive() || v.knockedOut() || v.aloft() || v.getPassengers().isEmpty()) return false;
        if (v.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()))) return false;
        if (v.town() == null) return true;
        // A town's own only with one of its members there to do something about it: nobody can set a giant on a crew left at work.
        MinecraftServer server = level.getServer();
        return TownSavedData.get(server).get(v.town()).filter(t -> RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer)
                .anyMatch(p -> p != null && p.level() == level && p.distanceToSqr(v) <= TOLD * TOLD)).isPresent();
    }

    private static void charmed(CreatureEntity g, ServerLevel level, UUID town) {
        level.sendParticles(ParticleTypes.NOTE, g.getX(), g.getY() + g.getBbHeight() + 0.5, g.getZ(), 3, 0.8, 0.2, 0.8, 1);
        Sieges.giantAtGate(level, town, g);
        LivingEntity foe = g.getTarget();
        if (foe == null || !foe(level, town, g, foe)) {
            foe = near(g, level, LOOKS).stream().filter(e -> foe(level, town, g, e)).findFirst().orElse(null);
            g.setTarget(foe);
        }
        VehicleEntity v = singers.get().get(g.getUUID());
        if (foe != null || v == null || v.isRemoved() || v.level() != level) return;
        if (g.distanceTo(v) > KEEPS) g.getNavigation().moveTo(v, 1.1);
        else g.getNavigation().stop();
    }

    /** Whom it fights for a town: whoever the town's bolt throwers may shoot in a siege or a raid, and rival vehicles the town has struck. Never a player's. */
    private static boolean foe(ServerLevel level, UUID town, CreatureEntity g, LivingEntity e) {
        if (!e.isAlive() || e instanceof ServerPlayer || e instanceof VehicleEntity v && v.keeper() != null) return false;
        if (e instanceof VehicleEntity v && RivalRoads.struckBy(v, town)) return !v.knockedOut();
        return Sieges.boltFoe(level, town, g, e);
    }

    private static List<LivingEntity> near(CreatureEntity g, ServerLevel level, double range) {
        List<LivingEntity> out = level.getEntitiesOfClass(LivingEntity.class, g.getBoundingBox().inflate(range), e -> e != g && e.isAlive() && e.distanceTo(g) <= range);
        out.sort(Comparator.comparingDouble(e -> e.distanceToSqr(g)));
        return out;
    }

    // ---- grand acts -------------------------------------------------------------------------------------------

    /** A siege's great blow also falls on the giants there, but for the town's own: it takes this share of a whole one's health. */
    public static void blow(ServerLevel level, net.minecraft.world.phys.AABB area, UUID town, double share) {
        for (CreatureEntity g : level.getEntities(Primordia.CREATURE.get(), c -> c.isGiant() && !c.roams() && c.isAlive() && area.contains(c.position())))
            if (!town.equals(town(g))) g.hurt(level.damageSources().genericKill(), share >= 1 ? Float.MAX_VALUE : (float) (g.getMaxHealth() * share));
    }

    private static void tell(ServerLevel level, Town t, CreatureEntity g, Notify.Tone tone, String key, Object... args) {
        for (UUID m : RivalCities.members(level.getServer(), t)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(m);
            if (p != null && p.level() == level && p.distanceToSqr(g) <= TOLD * TOLD) Notify.bar(p, tone, key, args);
        }
    }
}

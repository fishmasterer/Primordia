package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestTravel;
import dev.primordia.core.nest.NestTravel.Refusal;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.BossRecovery;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.CurlUpPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Travel on the Nests tab ({@link NestTravel} has the rules): the player curls up for a moment and wakes at the other
 * Nest, and the whole pack that follows them. A camp's, town's or colony's Nest is a Nest like any other; its
 * people stay at home. Teammates may go to a Nest they have stood at, unless its owner closed it to them.
 */
public final class NestTravels {
    private NestTravels() {}

    /** How near others must be to see the player lie down (blocks). */
    private static final double SEEN = 64;

    private record Trip(GlobalPos from, GlobalPos to, Vec3 lay, long wakes) {}

    private static final ServerScoped<Map<UUID, Trip>> trips = ServerScoped.perPlayer(HashMap::new); // memory-only: three seconds
    private static final ServerScoped<Map<UUID, Long>> hurtAt = ServerScoped.perPlayer(HashMap::new); // memory-only: ten seconds

    static void register() {
        WorldClock.everyPlayer(20, NestTravels::visit);
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p) tick(p, p.level().getGameTime());
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getNewDamage() > 0) {
                hurtAt.get().put(p.getUUID(), p.level().getGameTime());
                if (trips.get().containsKey(p.getUUID())) stop(p, "nest.travel.broken");
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> trips.get().remove(e.getEntity().getUUID()));
    }

    // ---- where you have been ---------------------------------------------------------------------------------------

    private static boolean inRing(ServerPlayer p, GlobalPos at, NestLedger.Entry e) {
        return at.dimension().equals(p.level().dimension())
                && Math.hypot(at.pos().getX() + 0.5 - p.getX(), at.pos().getZ() + 0.5 - p.getZ()) <= NestLevels.radius(Math.max(1, e.level()));
    }

    /** Remembers the teammates' Nests a player stands at. Their own they settled themselves. */
    public static void visit(ServerPlayer p) {
        for (var e : NestLedger.get(p.server).nests().entrySet()) {
            UUID owner = e.getValue().owner();
            if (owner.equals(p.getUUID()) || !inRing(p, e.getKey(), e.getValue()) || visited(p, e.getKey()) || !Teams.allied(p.server, owner, p.getUUID())) continue;
            NestLedger.yard(p.server, e.getKey()).visitors.add(p.getUUID());
        }
    }

    private static boolean visited(ServerPlayer p, GlobalPos at) {
        NestYard y = NestLedger.get(p.server).peek(at);
        return y != null && y.visitors.contains(p.getUUID());
    }

    private static boolean open(ServerPlayer p, GlobalPos at) {
        NestYard y = NestLedger.get(p.server).peek(at);
        return y == null || !y.closed;
    }

    /** Teammates' Nests {@code p} has stood at, nearest first and this world's before others. */
    static Map<GlobalPos, NestLedger.Entry> teamNests(ServerPlayer p) {
        List<Map.Entry<GlobalPos, NestLedger.Entry>> list = new ArrayList<>();
        for (var e : NestLedger.get(p.server).nests().entrySet())
            if (!e.getValue().owner().equals(p.getUUID()) && visited(p, e.getKey()) && Teams.allied(p.server, e.getValue().owner(), p.getUUID())) list.add(e);
        list.sort(Comparator.<Map.Entry<GlobalPos, NestLedger.Entry>>comparingInt(e -> e.getKey().dimension().equals(p.level().dimension()) ? 0 : 1)
                .thenComparingDouble(e -> e.getKey().pos().distToCenterSqr(p.position())));
        Map<GlobalPos, NestLedger.Entry> out = new java.util.LinkedHashMap<>();
        for (var e : list) out.put(e.getKey(), e.getValue());
        return out;
    }

    /** The owner opens or closes their Nest to teammates who travel. Works at any distance, like Make Home. */
    public static boolean setOpen(ServerPlayer p, GlobalPos at, boolean open) {
        NestLedger.Entry e = NestLedger.get(p.server).nests().get(at);
        if (e == null || !e.owner().equals(p.getUUID())) return false;
        NestLedger.yard(p.server, at).closed = !open;
        return true;
    }

    static boolean isOpen(ServerPlayer p, GlobalPos at) { return open(p, at); }

    // ---- may you go ------------------------------------------------------------------------------------------------

    /** What of the player's own moment keeps them at the Nest at {@code from}: the same for every place they could go. */
    static NestTravel.Traveller traveller(ServerPlayer p, GlobalPos from) {
        NestLedger.Entry e = NestLedger.get(p.server).nests().get(from);
        boolean ring = e != null && inRing(p, from, e) && Teams.allied(p.server, e.owner(), p.getUUID()) && p.isAlive() && !p.isSpectator() && !Forms.isDowned(p);
        return new NestTravel.Traveller(ring, Migrations.migrating(p), Raids.at(from), BossRecovery.fights(p),
                p.level().getGameTime() - hurtAt.get().getOrDefault(p.getUUID(), Long.MIN_VALUE / 2), enemyNear(p));
    }

    /** Why {@code p} can't travel from the Nest at {@code from} to the one at {@code to}, or null. */
    @Nullable
    static Refusal refusal(ServerPlayer p, NestTravel.Traveller who, GlobalPos from, GlobalPos to) {
        NestLedger.Entry e = NestLedger.get(p.server).nests().get(to);
        if (e == null && dev.primordia.neoforge.home.HomeNests.travelSpots(p).contains(to)) // a held empty nest: the player's own to arrive at
            return NestTravel.refusal(who, new NestTravel.Target(false, to.dimension().equals(p.level().dimension()), true, true, true, true, false));
        if (e == null) return Refusal.NO_NEST;
        return NestTravel.refusal(who, new NestTravel.Target(to.equals(from), to.dimension().equals(p.level().dimension()), e.owner().equals(p.getUUID()),
                Teams.allied(p.server, e.owner(), p.getUUID()), open(p, to), visited(p, to), Raids.at(to)));
    }

    /** A monster, a raider, or anything after the player or their pack. */
    /** Whether somebody is in a fight, by what would keep them from travelling. */
    public static boolean fights(ServerPlayer p) {
        return BossRecovery.fights(p) || p.level().getGameTime() - hurtAt.get().getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < NestTravel.HIT_TICKS || enemyNear(p);
    }

    private static boolean enemyNear(ServerPlayer p) {
        double r = NestTravel.ENEMY_RANGE;
        return !p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r), m -> m.isAlive() && m.distanceToSqr(p) <= r * r && !Teams.allied(m, p)
                && (m instanceof Enemy || Raids.isRaider(m) || m.getTarget() != null && Teams.allied(m.getTarget(), p))).isEmpty();
    }

    // ---- the trip --------------------------------------------------------------------------------------------------

    /** "Travel" on the Nests tab open at {@code pos}. True if the player curls up; else the tab comes back and says why. */
    public static boolean start(ServerPlayer p, BlockPos pos, GlobalPos to) {
        GlobalPos from = GlobalPos.of(p.level().dimension(), pos);
        Refusal no = refusal(p, traveller(p, from), from, to);
        if (no != null) {
            Notify.bar(p, Notify.Tone.NOTE, no.key());
            if (p.level().isLoaded(pos) && p.level().getBlockEntity(pos) instanceof NestBlockEntity nest && nest.mayUse(p)) NestList.open(p, nest);
            return false;
        }
        trips.get().put(p.getUUID(), new Trip(from, to, p.position(), p.level().getGameTime() + NestTravel.CURL_TICKS));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, NestTravel.CURL_TICKS, 4, false, false));
        curl(p, NestTravel.CURL_TICKS);
        p.level().playSound(null, p.blockPosition(), SoundEvents.GRASS_STEP, SoundSource.PLAYERS, 0.8f, 0.7f);
        Notify.bar(p, Notify.Tone.NEWS, "nest.travel.curl");
        return true;
    }

    public static boolean travelling(ServerPlayer p) { return trips.get().containsKey(p.getUUID()); }

    /** Runs a player's curl-up (also called by tests, whose mock players don't tick). */
    public static void tick(ServerPlayer p, long now) {
        Trip t = trips.get().get(p.getUUID());
        if (t == null) return;
        if (!p.isAlive() || !p.level().dimension().equals(t.from().dimension()) || p.position().distanceToSqr(t.lay()) > NestTravel.STIR * NestTravel.STIR) {
            stop(p, "nest.travel.stirred");
            return;
        }
        if (now < t.wakes()) {
            if (now % 10 == 0) p.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY(0.6), p.getZ(), 2, 0.4, 0.3, 0.4, 0);
            return;
        }
        // The three seconds may have brought a raid or an enemy.
        Refusal no = refusal(p, traveller(p, t.from()), t.from(), t.to());
        if (no != null) stop(p, no.key());
        else arrive(p, t);
    }

    private static void stop(ServerPlayer p, String why) {
        trips.get().remove(p.getUUID());
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        curl(p, 0);
        Notify.bar(p, Notify.Tone.DANGER, why);
    }

    private static void curl(ServerPlayer p, int ticks) {
        var msg = new CurlUpPayload(p.getId(), ticks);
        for (ServerPlayer o : p.serverLevel().players()) if (o == p || o.distanceToSqr(p) < SEEN * SEEN) Net.send(o, msg);
    }

    private static void arrive(ServerPlayer p, Trip t) {
        ServerLevel level = p.serverLevel();
        BlockPos nest = t.to().pos();
        level.getChunk(nest); // as any teleport loads where it goes
        if (!(level.getBlockEntity(nest) instanceof NestBlockEntity) && !dev.primordia.neoforge.home.HomeNests.travelSpots(p).contains(t.to())) {
            NestLedger.forget(level, nest);
            stop(p, "nest.travel.gone");
            return;
        }
        Vec3 at = landing(level, p, nest);
        if (at == null) {
            stop(p, "nest.travel.no_room");
            return;
        }
        List<CreatureEntity> pack = CreatureMoves.pack(p).stream().filter(c -> c.travelsWithOwner() && !c.isDowned()).toList();
        trips.get().remove(p.getUUID());
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        curl(p, 0);
        level.sendParticles(ParticleTypes.POOF, p.getX(), p.getY(0.5), p.getZ(), 12, 0.3, 0.3, 0.3, 0.02);
        p.teleportTo(level, at.x, at.y, at.z, p.getYRot(), p.getXRot());
        p.resetFallDistance();
        for (CreatureEntity c : pack) {
            // Nobody pulls another player along.
            for (var rider : List.copyOf(c.getPassengers())) if (rider instanceof Player) rider.stopRiding();
            c.rejoin(p);
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, p.getX(), p.getY(0.5), p.getZ(), 10, 0.5, 0.4, 0.5, 0);
        level.playSound(null, p.blockPosition(), SoundEvents.GRASS_PLACE, SoundSource.PLAYERS, 0.8f, 0.9f);
        Notify.bar(p, Notify.Tone.NEWS, pack.isEmpty() ? "nest.travel.woke" : "nest.travel.woke_pack", pack.size());
    }

    /** Room for the player in the ground near the Nest: dry and safe if there is any, else in the water. */
    @Nullable
    private static Vec3 landing(ServerLevel level, ServerPlayer p, BlockPos nest) {
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(nest.offset(-6, -3, -6), nest.offset(6, 4, 6)))
            if (Math.max(Math.abs(b.getX() - nest.getX()), Math.abs(b.getZ() - nest.getZ())) >= 2) spots.add(b.immutable());
        spots.sort(Comparator.comparingDouble(b -> b.distSqr(nest)));
        for (boolean wet : new boolean[] {false, true})
            for (BlockPos b : spots) if (fits(level, p, b, wet)) return Vec3.atBottomCenterOf(b);
        return null;
    }

    private static boolean fits(ServerLevel level, ServerPlayer p, BlockPos b, boolean wet) {
        BlockPos under = b.below();
        var ground = level.getBlockState(under);
        if (wet ? !level.getFluidState(b).is(FluidTags.WATER) : !ground.isFaceSturdy(level, under, net.minecraft.core.Direction.UP) || p.getType().isBlockDangerous(ground)) return false;
        AABB box = p.getBoundingBox().move(Vec3.atBottomCenterOf(b).subtract(p.position()));
        if (!level.noCollision(p, box)) return false;
        return BlockPos.betweenClosedStream(box).allMatch(in -> !p.getType().isBlockDangerous(level.getBlockState(in)) && (wet || level.getFluidState(in).isEmpty()));
    }

    // ---- for tests -------------------------------------------------------------------------------------------------

    /** Ends the wait of a curled-up player now. */
    public static void wakeForTest(ServerPlayer p) { tick(p, Long.MAX_VALUE); }
}

package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.TidePoolLife;
import dev.primordia.core.tidepool.TidePoolLife.Power;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the Tide Pool's newer parts do in the water ({@link TidePoolLife}). The spark gland and the ink sac sit on the
 * first two ability keys (the land ability strip is hidden in the water, so the growth meter shows a two-slot strip
 * instead); the sucker mouth works by touch: swim into the side of anything bigger than you and you ride it, draining
 * growth that counts as meat. None of the three touches another player unless the server's {@code creaturePvp} is on.
 */
public final class WaterPowers {
    private WaterPowers() {}

    /** When each Spawnling last used each power (game time), by power ordinal. Memory only: a recharge, not progress. */
    private static final ServerScoped<Map<UUID, long[]>> used = ServerScoped.perPlayer(HashMap::new); // memory-only: recharge timers
    /** Ticks each Spawnling has held still, and where it was last tick. */
    private static final ServerScoped<Map<UUID, Integer>> still = ServerScoped.perPlayer(HashMap::new); // memory-only: idle counter
    private static final ServerScoped<Map<UUID, Vec3>> lastAt = ServerScoped.perPlayer(HashMap::new); // memory-only: last tick's spot
    /** A sucker ride in progress: what it rides and for how long; and when the sucker may latch again. */
    record Ride(UUID host, int ticks) {}
    private static final ServerScoped<Map<UUID, Ride>> rides = ServerScoped.perPlayer(HashMap::new); // memory-only: a ride lasts 5 seconds
    private static final ServerScoped<Map<UUID, Long>> rideRest = ServerScoped.perPlayer(HashMap::new); // memory-only: rest between rides
    /** Ink clouds in the water. */
    record Cloud(ResourceKey<Level> level, Vec3 at, long until, UUID owner) {}
    private static final ServerScoped<List<Cloud>> clouds = ServerScoped.of(ArrayList::new); // memory-only: clouds last 5 seconds

    /** True while a power deals its damage, so the Spawnling bite cap ({@code TidePool.incomingDamage}) leaves it alone. */
    private static boolean powerHit;

    /** Whether a power is dealing its damage right now (read by {@code TidePool.incomingDamage}). */
    static boolean powerHit() {
        return powerHit;
    }

    /** True while one of a Spawnling's parts, or a Pebbleshell it knocked, does the damage: a kill then feeds it (not the sucker, which feeds as it drains). */
    private static boolean partHit;

    static boolean partHit() {
        return partHit;
    }

    /** Runs {@code hit} as damage by a part: it is not measured as a bite, and a kill is the Spawnling's. */
    static void byPart(Runnable hit) {
        boolean power = powerHit, part = partHit;
        powerHit = partHit = true;
        try {
            hit.run();
        } finally {
            powerHit = power;
            partHit = part;
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(WaterPowers::tick);
        NeoForge.EVENT_BUS.addListener(WaterPowers::levelTick);
        NeoForge.EVENT_BUS.addListener(WaterPowers::loggedOut);
    }

    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent e) {
        UUID id = e.getEntity().getUUID();
        used.get().remove(id);
        still.get().remove(id);
        lastAt.get().remove(id);
        rides.get().remove(id);
        rideRest.get().remove(id);
    }

    /** Ticks this Spawnling has held still (a Leechling leaves an idle player alone). */
    public static int stillTicks(ServerPlayer p) {
        return still.get().getOrDefault(p.getUUID(), 0);
    }

    /** Sets the idle counter (tests). */
    public static void setStillTicks(ServerPlayer p, int ticks) {
        still.get().put(p.getUUID(), ticks);
    }

    private static boolean pvp() {
        return TidePoolLife.touchesPlayers(PrimordiaConfig.creaturePvp());
    }

    private static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !TidePool.isSpawnling(p) || p.isSpectator()) return;
        Vec3 was = lastAt.get().put(p.getUUID(), p.position());
        if (was != null && was.distanceTo(p.position()) < SwimParts.STILL_SPEED) still.get().merge(p.getUUID(), 1, Integer::sum);
        else still.get().put(p.getUUID(), 0);
        sucker(p);
        if (p.tickCount % 10 == 0) glow(p);
    }

    // ---- the keys ----------------------------------------------------------------------------------------------

    /** A Spawnling presses ability key {@code slot}. True if a power fired. */
    public static boolean use(ServerPlayer p, int slot) {
        // The keys no power uses pick a part from an open choice.
        if (slot >= PartOffers.FIRST_KEY && PartOffers.pick(p, slot - PartOffers.FIRST_KEY)) return true;
        Power power = Power.onKey(slot);
        var body = Forms.genome(p).orElse(null);
        if (power == null || body == null || !TidePoolLife.powers(body).contains(power) || Forms.isDowned(p)) return false;
        if (!TidePool.inWater(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "tidepool.powers.only_in_water");
            return false;
        }
        long now = p.level().getGameTime();
        long[] at = used.get().computeIfAbsent(p.getUUID(), k -> new long[]{-100000, -100000});
        if (TidePoolLife.rechargeLeft(power, at[power.ordinal()], now) > 0) return false;
        at[power.ordinal()] = now;
        switch (power) {
            case SPARK -> spark(p);
            case INK -> ink(p);
        }
        return true;
    }

    /** Ticks left on a power for a player (tests). */
    public static int rechargeLeft(ServerPlayer p, Power power) {
        long[] at = used.get().get(p.getUUID());
        return at == null ? 0 : TidePoolLife.rechargeLeft(power, at[power.ordinal()], p.level().getGameTime());
    }

    /** Readies every power at once (tests). */
    public static void recharge(ServerPlayer p) {
        used.get().remove(p.getUUID());
    }

    /**
     * The spark gland's burst: a heart's damage and a 2-second stun to every swimmer within 1.5 blocks, and it knocks a
     * Leechling off your back. Even hunters that fear nothing back off from it.
     */
    static void spark(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        PoolFind.zapped(p, 1.5);
        Vec3 c = p.position().add(0, p.getBbHeight() / 2, 0);
        Leeches.zapOff(p);
        powerHit = partHit = true;
        try {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(TidePoolLife.SPARK_RANGE),
                    e -> e != p && e.position().add(0, e.getBbHeight() / 2, 0).distanceTo(c) <= TidePoolLife.SPARK_RANGE + e.getBbWidth() / 2)) {
                if (e instanceof MicroSwimmer m && !m.isMate()) {
                    if (m.isLatched()) Leeches.letGo(m, false);
                    boolean hunting = m.getTarget() == p;
                    m.hurt(p.damageSources().indirectMagic(p, p), TidePoolLife.SPARK_DAMAGE);
                    m.stun(TidePoolLife.SPARK_STUN);
                    if (hunting) m.drivenOff(p);
                } else if (e instanceof ServerPlayer o && TidePool.isSpawnling(o) && pvp() && !dev.primordia.neoforge.team.Teams.allied(p, o)) {
                    o.hurt(p.damageSources().indirectMagic(p, p), TidePoolLife.SPARK_DAMAGE);
                    o.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, TidePoolLife.SPARK_STUN, 4));
                }
            }
        } finally {
            powerHit = partHit = false;
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 24, 0.6, 0.4, 0.6, 0.3);
        MicroSwimmer.wakeNear(level, c, 8); // a zap is loud: sleepers nearby wake
        level.playSound(null, p.blockPosition(), SoundEvents.BEEHIVE_SHEAR, SoundSource.PLAYERS, 0.5f, 2.0f);
        level.playSound(null, p.blockPosition(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS, 0.7f, 1.6f);
    }

    /** Damage dealt for a Spawnling (a knocked Pebbleshell): credited to them, outside the bite cap. */
    static void hitAs(ServerPlayer by, LivingEntity victim, float amount) {
        byPart(() -> victim.hurt(by != null ? by.damageSources().playerAttack(by) : victim.damageSources().generic(), amount));
    }

    /** The ink sac: a cloud where you are, 2 blocks across, for 5 seconds. */
    static void ink(ServerPlayer p) {
        Vec3 at = p.position().add(0, p.getBbHeight() / 2, 0);
        clouds.get().add(new Cloud(p.level().dimension(), at, p.level().getGameTime() + TidePoolLife.INK_TICKS, p.getUUID()));
        p.serverLevel().sendParticles(ParticleTypes.SQUID_INK, at.x, at.y, at.z, 30, 0.5, 0.4, 0.5, 0.05);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 0.6f, 1.6f);
        // Whatever was on you loses you at once.
        for (MicroSwimmer m : p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(TidePoolLife.INK_RADIUS + 1), m -> m.getTarget() == p))
            m.setTarget(null);
    }

    /** Whether this player is inside an ink cloud of their own (hunters can't see them there). */
    public static boolean hiddenInInk(Player p) {
        for (Cloud c : clouds.get())
            if (c.owner.equals(p.getUUID()) && c.level == p.level().dimension() && p.position().add(0, p.getBbHeight() / 2, 0).distanceTo(c.at) <= TidePoolLife.INK_RADIUS)
                return true;
        return false;
    }

    /** The clouds sting and hide, and fade. */
    private static void levelTick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level) || clouds.get().isEmpty()) return;
        long now = level.getGameTime();
        clouds.get().removeIf(c -> c.level == level.dimension() && now >= c.until);
        for (Cloud c : clouds.get()) {
            if (c.level != level.dimension()) continue;
            if (now % 4 == 0) level.sendParticles(ParticleTypes.SQUID_INK, c.at.x, c.at.y, c.at.z, 4, 0.45, 0.35, 0.45, 0.005);
            if (now % 20 != 0) continue;
            ServerPlayer owner = level.getPlayerByUUID(c.owner) instanceof ServerPlayer sp ? sp : null;
            var box = new net.minecraft.world.phys.AABB(c.at, c.at).inflate(TidePoolLife.INK_RADIUS);
            powerHit = partHit = true;
            try {
                for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, box, v -> v.position().add(0, v.getBbHeight() / 2, 0).distanceTo(c.at) <= TidePoolLife.INK_RADIUS + v.getBbWidth() / 2)) {
                    if (v instanceof MicroSwimmer m && !m.isMate()) {
                        m.hurt(owner != null ? level.damageSources().indirectMagic(owner, owner) : level.damageSources().magic(), TidePoolLife.INK_DAMAGE);
                        if (owner != null && m.getTarget() == owner) m.setTarget(null);
                        m.wary(20);
                    } else if (v instanceof ServerPlayer o && owner != null && o != owner && TidePool.isSpawnling(o) && pvp() && !dev.primordia.neoforge.team.Teams.allied(owner, o)) {
                        o.hurt(level.damageSources().indirectMagic(owner, owner), TidePoolLife.INK_DAMAGE);
                    }
                }
            } finally {
                powerHit = partHit = false;
            }
        }
    }

    /** The spark gland glows brighter as it charges. */
    private static void glow(ServerPlayer p) {
        var body = Forms.genome(p).orElse(null);
        if (body == null || !TidePoolLife.powers(body).contains(Power.SPARK) || !TidePool.inWater(p)) return;
        long[] at = used.get().get(p.getUUID());
        double charge = at == null ? 1 : 1 - (double) TidePoolLife.rechargeLeft(Power.SPARK, at[0], p.level().getGameTime()) / Power.SPARK.recharge;
        if (p.getRandom().nextDouble() < charge * 0.6)
            p.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY() + p.getBbHeight() / 2, p.getZ(), 1, p.getBbWidth() / 2, p.getBbHeight() / 3, p.getBbWidth() / 2, 0.01);
    }

    // ---- the sucker mouth ----------------------------------------------------------------------------------------

    /** Rides and drains, or looks for something bigger to latch onto. */
    private static void sucker(ServerPlayer p) {
        Ride ride = rides.get().get(p.getUUID());
        if (ride != null) {
            ride(p, ride);
            return;
        }
        if (p.tickCount % 4 != 0 || Forms.isDowned(p) || p.isPassenger() || !TidePool.inWater(p)) return;
        var body = Forms.genome(p).orElse(null);
        if (body == null || !TidePoolLife.has(body, SwimParts.SUCKER)) return;
        if (p.level().getGameTime() < rideRest.get().getOrDefault(p.getUUID(), 0L)) return;
        for (LivingEntity host : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(0.1), e -> e != p && e.isAlive())) {
            if (!suckable(p, host)) continue;
            start(p, host);
            return;
        }
    }

    /**
     * Whether a sucker can take hold of this: a swimmer, a fish or a squid bigger than you (or, with creature fighting
     * on, another Spawnling who isn't an ally).
     */
    public static boolean suckable(ServerPlayer p, LivingEntity host) {
        SuckerHost big = bigHost(host);
        boolean weak = big != null && big.weakSpotAt(p.position());
        if (!TidePoolLife.canSuck(host.getBbHeight(), p.getBbHeight(), weak)) return false;
        if (big != null) return big.takesSucker(p);
        if (host instanceof MicroSwimmer m) return !m.isMate() && !m.isPuffed() && !m.isLatched() && m.getPassengers().isEmpty();
        if (host instanceof SuckerHost h) return h.takesSucker(p);
        if (host instanceof net.minecraft.world.entity.animal.AbstractFish || host instanceof net.minecraft.world.entity.animal.Squid)
            return host.getPassengers().isEmpty();
        return host instanceof ServerPlayer o && TidePool.isSpawnling(o) && pvp() && !dev.primordia.neoforge.team.Teams.allied(p, o);
    }

    /** Whether this Spawnling's sucker mouth is ready and would take hold of this, so running into it is no bite. */
    static boolean wouldRide(ServerPlayer p, LivingEntity host) {
        if (rides.get().containsKey(p.getUUID())) return true;
        return Forms.genome(p).filter(g -> TidePoolLife.has(g, SwimParts.SUCKER)).isPresent()
                && p.level().getGameTime() >= rideRest.get().getOrDefault(p.getUUID(), 0L) && suckable(p, host);
    }

    /** Takes hold: rides a swimmer, or clings to a player. */
    public static void start(ServerPlayer p, LivingEntity host) {
        rides.get().put(p.getUUID(), new Ride(host.getUUID(), 0));
        if (!(host instanceof Player)) p.startRiding(host, true);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.5f, 1.6f);
        Notify.bar(p, Notify.Tone.NEWS, "tidepool.powers.sucker_on");
    }

    private static void ride(ServerPlayer p, Ride ride) {
        LivingEntity host = p.serverLevel().getEntity(ride.host) instanceof LivingEntity l ? l : null;
        int t = ride.ticks + 1;
        boolean clinging = host instanceof Player ? host.distanceTo(p) < (host.getBbWidth() + p.getBbWidth()) / 2 + 0.3 : p.getVehicle() == host;
        if (host == null || !host.isAlive() || !clinging || t > TidePoolLife.SUCK_TICKS || Forms.isDowned(p)) {
            stop(p);
            return;
        }
        rides.get().put(p.getUUID(), new Ride(ride.host, t));
        // A ridden swimmer or fish thrashes and bolts to throw you off.
        if (!(host instanceof Player) && bigHost(host) == null && t % 10 == 0) {
            var r = host.getRandom();
            host.setDeltaMovement(host.getDeltaMovement().add((r.nextDouble() - 0.5) * 0.3, (r.nextDouble() - 0.5) * 0.12, (r.nextDouble() - 0.5) * 0.3));
            host.hurtMarked = true;
        }
        int gain = TidePoolLife.suckGain(t);
        if (gain <= 0) return;
        if (host instanceof ServerPlayer o) {
            SpawnlingData od = TidePool.data(o);
            int after = TidePoolLife.drainPlayer(od.growth(), gain);
            if (after == od.growth()) return; // nothing left above their step: no free growth from a friend
            TidePool.set(o, od.withGrowth(after));
            TidePool.syncProgress(o);
        } else if (bigHost(host) instanceof SuckerHost h) h.suckedBy(p, gain);
        else {
            // It is eating, not a free meal: the host loses health for each gain, and a kill this way pays as any kill.
            powerHit = true;
            try {
                host.hurt(p.damageSources().playerAttack(p), TidePoolLife.SUCK_HARM);
            } finally {
                powerHit = false;
            }
        }
        SpawnlingData d = TidePool.data(p);
        DriftFood.growBy(p, gain, TidePoolLife.logsMeat(d.growth(), d.growth() + gain));
        p.serverLevel().sendParticles(ParticleTypes.DAMAGE_INDICATOR, host.getX(), host.getY() + host.getBbHeight() * 0.6, host.getZ(), 1, 0.1, 0.1, 0.1, 0);
    }

    /** Lets go and rests before the next ride. */
    public static void stop(ServerPlayer p) {
        if (rides.get().remove(p.getUUID()) == null) return;
        if (p.isPassenger()) p.stopRiding();
        rideRest.get().put(p.getUUID(), p.level().getGameTime() + TidePoolLife.SUCK_REST);
    }

    /** Whether this Spawnling is riding something with its sucker. */
    public static boolean riding(ServerPlayer p) {
        return rides.get().containsKey(p.getUUID());
    }

    /** The host's own sucker rules, if it has them (the Old One's fight). */
    static SuckerHost bigHost(LivingEntity host) {
        if (host instanceof SuckerHost h) return h;
        return host instanceof MicroSwimmer m ? m.boss() : null;
    }

    /** Something big that a sucker can ride on its own terms (the Old One: its flank, never its weak spots). */
    public interface SuckerHost {
        boolean weakSpotAt(Vec3 where);

        boolean takesSucker(ServerPlayer p);

        void suckedBy(ServerPlayer p, int growth);
    }
}

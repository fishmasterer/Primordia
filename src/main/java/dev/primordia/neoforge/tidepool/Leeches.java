package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.TidePoolLife;
import dev.primordia.neoforge.form.EditorSafety;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The Leechling's latch ({@link TidePoolLife}): it rides a Spawnling's back and drains a little growth every two
 * seconds, never health and never below the step the Spawnling has reached, until it is shaken off by a dash, by
 * brushing a block or weeds at speed, by a zap, or by a friend biting it. At most one rides a Spawnling, and none
 * latches onto one in the Swim Editor or one that has held still for 30 seconds (an idle player loses nothing).
 */
public final class Leeches {
    private Leeches() {}

    /** Whether a Leechling may latch onto this Spawnling now. */
    public static boolean mayLatch(Player p) {
        if (!(p instanceof ServerPlayer sp) || !TidePool.isSpawnling(sp) || !TidePool.inWater(sp) || Forms.isDowned(sp)) return false;
        return TidePoolLife.canLatch(EditorSafety.isSafe(sp), WaterPowers.stillTicks(sp), carried(sp) != null, Forms.genome(sp).orElse(null));
    }

    /** The Leechling riding this Spawnling, or null. */
    public static MicroSwimmer carried(ServerPlayer p) {
        for (MicroSwimmer m : p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(3), m -> p.getUUID().equals(m.latchedTo)))
            return m;
        return null;
    }

    /** A Leechling reaches a Spawnling: it latches on if it may (true), else it backs off for a while. */
    public static boolean latch(MicroSwimmer m, ServerPlayer p) {
        if (m.isLatched()) return false;
        if (!mayLatch(p)) {
            m.wary(TidePoolLife.FEAR_TICKS);
            return false;
        }
        m.latchedTo = p.getUUID();
        m.latchedTicks = 0;
        m.hostLast = p.position();
        m.setTarget(null);
        m.getNavigation().stop();
        m.setNoAi(true);
        m.noPhysics = true;
        place(m, p);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.SLIME_ATTACK, SoundSource.HOSTILE, 0.4f, 1.8f);
        Notify.bar(p, Notify.Tone.DANGER, "tidepool.leech.latched");
        return true;
    }

    /** Each tick of a latched Leechling: follow its host, drain it now and then, and fall off if shaken. */
    static void ride(MicroSwimmer m) {
        ServerPlayer host = m.level().getPlayerByUUID(m.latchedTo) instanceof ServerPlayer sp ? sp : null;
        if (host == null || !host.isAlive() || !TidePool.isSpawnling(host) || !TidePool.inWater(host) || Forms.isDowned(host)
                || m.distanceTo(host) > 3 || EditorSafety.isSafe(host)) {
            letGo(m, false);
            return;
        }
        double speed = m.hostLast == null ? 0 : host.position().distanceTo(m.hostLast);
        m.hostLast = host.position();
        boolean brushing = host.horizontalCollision || SeaDefence.inCover(host);
        if (shakes(m, host, speed, host.isSprinting(), brushing)) return;
        place(m, host);
        if (++m.latchedTicks % TidePoolLife.LEECH_TICKS == 0) drain(host);
    }

    /** Shakes the Leechling off if the host dashed or scraped it at this speed (blocks a tick). True if it fell off. */
    public static boolean shakes(MicroSwimmer m, ServerPlayer host, double speed, boolean sprinting, boolean brushing) {
        if (!m.isLatched() || !TidePoolLife.shakesOff(speed, sprinting, brushing, false)) return false;
        shakeOff(m, host);
        return true;
    }

    /** Sits the Leechling on its host's back. */
    private static void place(MicroSwimmer m, ServerPlayer host) {
        Vec3 back = host.getLookAngle().multiply(1, 0, 1);
        if (back.lengthSqr() < 1e-6) back = new Vec3(0, 0, 1);
        back = back.normalize().scale(-host.getBbWidth() * 0.2);
        m.setDeltaMovement(Vec3.ZERO);
        m.setPos(host.getX() + back.x, host.getY() + host.getBbHeight() * 0.7, host.getZ() + back.z);
        m.setYRot(host.getYRot());
        m.yBodyRot = host.getYRot();
    }

    /** One drain: a growth point, never below the start of the host's step. */
    static void drain(ServerPlayer host) {
        SpawnlingData d = TidePool.data(host);
        int after = TidePoolLife.leechDrain(d.growth());
        if (after >= d.growth()) return;
        TidePool.set(host, d.withGrowth(after));
        TidePool.syncProgress(host);
        host.serverLevel().sendParticles(ParticleTypes.DAMAGE_INDICATOR, host.getX(), host.getY() + host.getBbHeight(), host.getZ(), 1, 0.05, 0.05, 0.05, 0);
    }

    /** Shaken off: it tumbles away, stunned for a moment (an easy meal). */
    public static void shakeOff(MicroSwimmer m, ServerPlayer host) {
        letGo(m, true);
        Vec3 away = m.position().subtract(host.position());
        m.setDeltaMovement(away.lengthSqr() < 1e-6 ? new Vec3(0, 0.1, 0) : away.normalize().scale(0.25));
        m.hurtMarked = true;
        Notify.bar(host, Notify.Tone.NEWS, "tidepool.leech.shaken");
        m.drivenOff(host);
    }

    /** Lets go, stunned or not. */
    public static void letGo(MicroSwimmer m, boolean stunned) {
        if (!m.isLatched()) return;
        m.latchedTo = null;
        m.hostLast = null;
        m.setNoAi(false);
        m.noPhysics = false;
        if (stunned) m.stun(TidePoolLife.LEECH_STUN_TICKS);
        else m.wary(TidePoolLife.FEAR_TICKS);
    }

    /** A zap knocks off the Leechling riding this Spawnling. True if there was one. */
    public static boolean zapOff(ServerPlayer host) {
        MicroSwimmer m = carried(host);
        if (m == null) return false;
        shakeOff(m, host);
        return true;
    }
}

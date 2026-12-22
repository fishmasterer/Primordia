package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * Keeps an apex's fight in its lair ({@link ArenaRules}): it goes no further than {@link ArenaRules#PAST_RING} blocks
 * past its ring, and nobody further out than that can hurt it or count as fighting it, so walking out ends the fight
 * through its recovery. An apex from before lairs were arenas has no ring saved and is left as it was.
 */
public final class LairRing {
    /** Saved in the entity's own persistent data beside its lair: the ring's middle, and how far out it stands. */
    private static final String TAG_MIDDLE = "PrimordiaRingMiddle", TAG_RING = "PrimordiaRing";
    /** With nobody to fight outside its ring, it looks for the way back this often. */
    private static final int BACK_TICKS = 20;
    /** How fast it walks back, of its own speed. */
    private static final double BACK_SPEED = 1.0;
    /** A turned hit is heard and seen no more often than this. */
    private static final int CLANG_TICKS = 8;
    private static final DustParticleOptions GREY = new DustParticleOptions(new Vector3f(0.55f, 0.55f, 0.55f), 1.2f);

    private final CreatureEntity boss;
    private long lastClang;

    LairRing(CreatureEntity boss) {
        this.boss = boss;
    }

    /** Its ring's middle and how far out it stands. */
    public void set(BlockPos middle, int ring) {
        boss.getPersistentData().putLong(TAG_MIDDLE, middle.asLong());
        boss.getPersistentData().putInt(TAG_RING, ring);
    }

    /** How far out its ring stands, or 0 if it has none. */
    public int ring() { return boss.getPersistentData().getInt(TAG_RING); }

    /** Whether it is bound to its ring now. A calmed apex comes to its friends' defence wherever they are. */
    private boolean holds() {
        return boss.isApex() && !boss.level().isClientSide && !boss.isCalm() && boss.recovery().applies() && ring() > 0;
    }

    private Vec3 middle() { return Vec3.atBottomCenterOf(BlockPos.of(boss.getPersistentData().getLong(TAG_MIDDLE))); }

    private boolean out(double x, double z) {
        Vec3 m = middle();
        return ArenaRules.outside(x - m.x, z - m.z, ring());
    }

    /** Whether this spot is outside the fight. */
    public boolean outside(double x, double z) { return holds() && out(x, z); }

    boolean outside(LivingEntity e) { return outside(e.getX(), e.getZ()); }

    /** {@code move} without the part that would carry it further out past the edge. */
    Vec3 hold(Vec3 move) {
        if (move.x == 0 && move.z == 0 || !outside(boss.getX() + move.x, boss.getZ() + move.z)) return move;
        Vec3 m = middle(), off = new Vec3(boss.getX() - m.x, 0, boss.getZ() - m.z).normalize();
        double outward = move.x * off.x + move.z * off.z;
        return outward <= 0 ? move : new Vec3(move.x - off.x * outward, move.y, move.z - off.z * outward);
    }

    /** Every server tick: with nobody left to fight in here, it walks back inside its ring. */
    void tick() {
        if (!Ticks.every(boss, BACK_TICKS) || !holds()) return;
        LivingEntity t = boss.getTarget();
        if (t != null && outside(t)) boss.setTarget(t = null);
        if (t != null || boss.isNoAi() || boss.isLeashed() || boss.isAsleep() || boss.combat().busy() || boss.bossUnstick().leaping()) return;
        Vec3 m = middle();
        double dx = boss.getX() - m.x, dz = boss.getZ() - m.z;
        if (dx * dx + dz * dz > ring() * ring()) boss.getNavigation().moveTo(m.x, m.y, m.z, BACK_SPEED);
    }

    /** Whether this hit comes from too far outside to count. It clangs off, and whoever sent it is told why. */
    boolean turns(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !holds()) return false;
        LivingEntity by = BossRecovery.fighter(source.getEntity());
        if (by == null || !outside(by)) return false;
        long now = boss.level().getGameTime();
        if (now - lastClang >= CLANG_TICKS && boss.level() instanceof ServerLevel level) {
            lastClang = now;
            level.playSound(null, boss.getX(), boss.getY(0.6), boss.getZ(), PrimordiaSounds.CLANG.get(), SoundSource.HOSTILE, 0.5f, 0.6f);
            double w = boss.getBbWidth() * 0.4;
            level.sendParticles(GREY, boss.getX(), boss.getY(0.6), boss.getZ(), 12, w, 0.4, w, 0);
            ServerPlayer p = whoseBlow(by);
            if (p != null) Notify.bar(p, Notify.Tone.NOTE, "entity.lair_ring.too_far");
        }
        return true;
    }

    @Nullable
    private static ServerPlayer whoseBlow(LivingEntity by) {
        return by instanceof ServerPlayer p ? p : by instanceof OwnableEntity o && o.getOwner() instanceof ServerPlayer p ? p : null;
    }
}

package dev.primordia.neoforge.entity;

import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.arena.GroundRules;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Ticks;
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
import java.util.Locale;

/**
 * The ground an apex has taken in its arena (rules in {@link GroundRules}): at the roar that starts a phase it bounds to the next one its
 * arena names, and goes after nobody far from it. Left alone there it shuts its hide and mends, so the fight follows it. Not saved.
 */
public final class BossGround {
    private static final int STEP_TICKS = 10, CLANG_TICKS = 5;
    private static final DustParticleOptions GREY = new DustParticleOptions(new Vector3f(0.55f, 0.55f, 0.55f), 1.2f);

    private final CreatureEntity boss;
    /** The ground it holds, in the world, or null while it fights wherever it is. */
    @Nullable private Vec3 stand;
    /** Where the bound it is making began, or null. */
    @Nullable private Vec3 from;
    private double rise;
    private int bound, boundTicks;
    /** Ticks nobody it minds has been near its ground, and ticks it has been on its way back to it. */
    private int alone, away;
    private long lastClang;

    BossGround(CreatureEntity boss) { this.boss = boss; }

    /** Whether it is in the air on its way to new ground: it makes no move and nothing reaches it. */
    public boolean bounding() { return from != null; }

    /** Where it holds its ground, in the world, or null. */
    @Nullable public Vec3 stand() { return stand; }

    /** Whether nobody has come near its ground for so long that it has shut its hide. */
    public boolean shut() { return stand != null && (from != null || alone >= GroundRules.SHUT_TICKS); }

    /** Whether it has begun to mend. */
    public boolean mends() { return stand != null && from == null && alone >= GroundRules.MEND_TICKS; }

    /** Whether {@code e} is someone it goes after now: anyone at all, until it holds a ground they are far from. */
    boolean minds(LivingEntity e) {
        if (stand == null) return true;
        return from == null && GroundRules.near(e.getX() - stand.x, e.getZ() - stand.z);
    }

    /** Whole again, or the fight is off: it fights wherever it is. */
    void reset() {
        if (from != null) lands(false);
        stand = null;
        alone = away = 0;
    }

    /** A new phase has begun with its roar: it makes for the ground its arena has for that one. */
    void movedOn(int phase) {
        Arena a = boss.arena();
        if (a == null || a.plan() == null || a.befriending() || !boss.isApex() || !boss.isAlive()) return;
        ArenaPlan.Spot s = GroundRules.ground(a.plan(), phase);
        if (s == null) return;
        stand = Vec3.atBottomCenterOf(a.at(s.x(), s.y(), s.z()));
        String key = "progress.arena.ground." + a.land().name().toLowerCase(Locale.ROOT) + "." + phase;
        for (ServerPlayer p : a.players()) Notify.bar(p, Notify.Tone.HINT, key, boss.getName().getString());
        leaps(a);
    }

    private void leaps(Arena a) {
        from = boss.position();
        Vec3 f = a.inPlan(from), t = a.inPlan(stand);
        rise = GroundRules.rise(a.plan(), f.x, f.y, f.z, t.x, t.y, t.z);
        boundTicks = GroundRules.ticks(Math.hypot(t.x - f.x, t.z - f.z));
        bound = 0;
        boss.getNavigation().stop();
        boss.setTarget(null);
        boss.noPhysics = true;
        boss.brain().kit().carried(true);
        boss.playSound(PrimordiaSounds.LEAP.get(), 2.5f, 0.5f);
    }

    private void lands(boolean there) {
        from = null;
        boss.noPhysics = false;
        boss.setDeltaMovement(Vec3.ZERO);
        boss.resetFallDistance();
        boss.brain().kit().carried(false);
        alone = away = 0;
        if (!there || stand == null) return;
        boss.setPos(stand);
        boss.playSound(PrimordiaSounds.STOMP.get(), 3, 0.7f);
        if (boss.arena() != null) boss.arena().slammed(stand, boss.getBbWidth() / 2 + 6);
    }

    /** Every server tick. */
    void tick() {
        if (stand == null) return;
        Arena a = boss.arena();
        if (a == null || a.plan() == null || a.befriending() || !boss.isAlive()) {
            reset();
            return;
        }
        boss.recovery().kept();
        if (from != null) {
            flies();
            return;
        }
        if (!Ticks.every(boss, STEP_TICKS)) return;
        boolean near = false;
        for (ServerPlayer p : a.players()) near |= wanted(p);
        for (CreatureEntity c : a.packs()) near |= wanted(c);
        alone = near ? 0 : alone + STEP_TICKS;
        if (near) {
            away = 0;
            return;
        }
        if (boss.getTarget() != null) boss.setTarget(null);
        double off = Math.hypot(boss.getX() - stand.x, boss.getZ() - stand.z);
        if (off <= GroundRules.BACK || boss.combat().busy() || boss.bossUnstick().leaping()) away = 0;
        else if ((away += STEP_TICKS) >= GroundRules.HOP_TICKS) leaps(a);
        else boss.getNavigation().moveTo(stand.x, stand.y, stand.z, 1.2);
        if (!mends() || alone % 20 != 0) return;
        float most = (float) (GroundRules.ceiling(boss.phase().now()) * boss.getMaxHealth());
        if (boss.getHealth() >= most) return;
        a.healApex(GroundRules.MEND);
        if (boss.getHealth() > most) boss.setHealth(most);
        if (boss.level() instanceof ServerLevel level)
            level.sendParticles(Motes.BOND.type(), boss.getX(), boss.getY(0.8), boss.getZ(), 4, boss.getBbWidth() * 0.4, 0.3, boss.getBbWidth() * 0.4, 0);
    }

    /** Up, in the fight, and near enough to its ground. */
    private boolean wanted(LivingEntity e) {
        return e.isAlive() && !BossRecovery.down(e) && !(e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) && minds(e);
    }

    private void flies() {
        bound++;
        double t = Math.min(1, bound / (double) boundTicks);
        Vec3 at = from.lerp(stand, t);
        boss.getNavigation().stop();
        boss.setDeltaMovement(Vec3.ZERO);
        boss.setPos(at.x, GroundRules.height(from.y, stand.y, rise, t), at.z);
        boss.resetFallDistance();
        float yaw = (float) Math.toDegrees(Math.atan2(-(stand.x - from.x), stand.z - from.z));
        boss.setYRot(yaw);
        boss.setYBodyRot(yaw);
        boss.hasImpulse = true;
        if (t >= 1) lands(true);
    }

    /** Whether a blow does nothing: it is in the air, or shut with nobody near. A clang and grey sparks say so, and whose blow it was is told why. */
    boolean turns(DamageSource source) {
        if (!shut() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        long now = boss.level().getGameTime();
        if (now - lastClang < CLANG_TICKS || !(boss.level() instanceof ServerLevel level)) return true;
        lastClang = now;
        double w = boss.getBbWidth() * 0.35;
        level.playSound(null, boss.getX(), boss.getY(0.6), boss.getZ(), PrimordiaSounds.CLANG.get(), SoundSource.HOSTILE, 0.5f, 0.6f);
        level.sendParticles(GREY, boss.getX(), boss.getY(0.6), boss.getZ(), 14, w, 0.4, w, 0);
        LivingEntity by = BossRecovery.fighter(source.getEntity());
        ServerPlayer p = by instanceof ServerPlayer it ? it : by instanceof OwnableEntity o && o.getOwner() instanceof ServerPlayer it ? it : null;
        if (p != null && from == null) Notify.bar(p, Notify.Tone.NOTE, "entity.ground.shut");
        return true;
    }
}

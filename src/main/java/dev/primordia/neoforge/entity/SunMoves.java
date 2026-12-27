package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Server side: the Sunmane Sovereign's own moves ({@link ApexMoves}): two paws of which the second throws, a leap at
 * whoever stands alone, a run round its target that sets the grass alight, and a blaze that dazzles whoever looks. Not saved.
 */
final class SunMoves {
    /** Ticks a run may bump into something before it ends there. */
    private static final int BUMPS = 3;

    private final CreatureEntity boss;
    /** Ticks until the second paw, or negative. */
    private int swat = -1;
    /** Ticks since it leapt, or negative; from where to where. */
    private int leap = -1;
    private Vec3 from = Vec3.ZERO, to = Vec3.ZERO;
    /** Ticks it has run, or negative; round where, which way, and whom it has met. */
    private int run = -1, bumps;
    private Vec3 round = Vec3.ZERO;
    private int way = 1;
    private final Set<LivingEntity> met = new HashSet<>();
    private final BurningGround grass;

    SunMoves(CreatureEntity boss) {
        this.boss = boss;
        grass = new BurningGround(boss, ApexMoves.FIRE_HALF_WIDTH, ApexMoves.FIRE_LASTS, ApexMoves.HOT_EVERY_TICKS, ApexMoves.FIRE_BURNS);
    }

    boolean strikes(Kind k) {
        switch (k) {
            case SWAT -> {
                swat = ApexMoves.SWAT_GAP_TICKS;
                paw(1);
            }
            case PRIDE -> {
                LivingEntity alone = alone(), t = alone == null ? boss.combat().aim() : alone;
                leap = 0;
                from = boss.position();
                to = t == null ? from : boss.bossUnstick().ring().inside(StalkerMoves.ground(boss.level(), t.position().add(0, 0.5, 0)), boss.getBbWidth() / 2);
                if (t != null) boss.combat().aimAgain(t, 360);
                boss.playSound(PrimordiaSounds.LEAP.get(), 1.3f, 0.8f);
                ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(boss), from, boss.getBbWidth() / 2, boss.getBbWidth() / 2 + 1);
            }
            case GRASS_FIRE -> {
                LivingEntity t = boss.combat().aim();
                run = bumps = 0;
                met.clear();
                round = t == null ? boss.position().add(ahead().scale(ApexMoves.FIRE_MAX)) : t.position();
                way = boss.getRandom().nextBoolean() ? 1 : -1;
                boss.playSound(net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, 1.3f, 0.7f);
            }
            case HIGH_NOON -> {
                blaze();
                boss.combat().strikeDone();
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        grass.tick(level);
        if (swat >= 0) {
            if (now == Kind.SWAT) swats();
            else swat = -1;
        }
        if (leap >= 0) {
            if (now == Kind.PRIDE) leaps();
            else leap = -1;
        }
        if (run >= 0) {
            if (now == Kind.GRASS_FIRE) runs(level);
            else run = -1;
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case PRIDE -> {
                LivingEntity e = alone();
                if (e != null) ApexShow.lasts(boss, 0, ApexFx.WATCHED, Dye.GOLD, e.position());
            }
            case GRASS_FIRE -> {
                if (boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.SPARKS, Dye.FIRE, boss.position().subtract(ahead().scale(boss.getBbWidth() / 2 + 1)), 0.9);
            }
            case HIGH_NOON -> {
                Vec3 mane = mane();
                ApexShow.lasts(boss, 0, ApexFx.SUN, Dye.GOLD, mane, 2);
                ApexShow.lasts(boss, 2, ApexFx.MOTES, Dye.GOLD, boss.position(), boss.getBbWidth() / 2 + 2, 3.5);
            }
            default -> {}
        }
    }

    private Vec3 ahead() {
        double a = Math.toRadians(boss.combat().lockedYaw());
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    /** The middle of its mane. */
    private Vec3 mane() { return boss.position().add(ahead().scale(boss.getBbWidth() * 0.3)).add(0, boss.getBbHeight() * 0.8, 0); }

    // ---- the paws -------------------------------------------------------------------------------------------

    private List<LivingEntity> paw(int side) {
        List<LivingEntity> hit = boss.partMoves().area(Kind.SWAT);
        ApexShow.slash(boss, ApexFx.CLAWS, Dye.GOLD, MoveRules.shape(Kind.SWAT).reach(), 75 * side, -75 * side, 18 * side, 0.5, side > 0 ? 1 : 1.5);
        boss.playSound(PrimordiaSounds.HIT_SWIPE.get(), 1.2f, side > 0 ? 0.9f : 0.65f);
        return hit;
    }

    private void swats() {
        LivingEntity t = boss.combat().aim();
        if (boss.combat().parried()) swat = 0;
        else {
            if (t != null && swat > MoveRules.AIM_LOCK_LIGHT) boss.combat().aimAgain(t, 14);
            if (swat == MoveRules.AIM_LOCK_LIGHT + 2) boss.combat().glint();
            if (--swat > 0) return;
            for (LivingEntity e : paw(-1)) BossPhase.shove(e, boss.position(), ApexMoves.SWAT_THROWS);
            ApexShow.once(boss, ApexFx.WAVE, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2, boss.getBbWidth() / 2 + 3, 6, boss.combat().lockedYaw(), 100, 0.7);
        }
        swat = -1;
        boss.combat().strikeDone();
    }

    // ---- the leap -------------------------------------------------------------------------------------------

    /** Whoever it fights, can reach and stands furthest from the others, or null if nobody is on their own. */
    private @Nullable LivingEntity alone() {
        double far = ApexMoves.PRIDE_MAX;
        List<LivingEntity> all = boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(far, 4, far), e -> boss.partMoves().isFoe(e) && e.distanceTo(boss) <= far);
        int i = ApexMoves.alone(all.stream().map(e -> new double[]{e.getX(), e.getZ()}).toArray(double[][]::new));
        return i < 0 ? null : all.get(i);
    }

    private void leaps() {
        leap++;
        boss.resetFallDistance();
        double r = ApexMoves.PRIDE_RADIUS;
        if (leap % 3 == 1) ApexShow.lasts(boss, 1, ApexFx.TARGET, Dye.EARTH, to, r, ApexMoves.PRIDE_TICKS);
        if (leap <= ApexMoves.PRIDE_TICKS) {
            double u = (double) leap / ApexMoves.PRIDE_TICKS;
            boss.setDeltaMovement(from.lerp(to, u).add(0, 4 * ApexMoves.PRIDE_HEIGHT * u * (1 - u), 0).subtract(boss.position()));
            boss.hasImpulse = true;
            boss.hurtMarked = true;
            return;
        }
        leap = -1;
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        ApexHits.spot(boss, Kind.PRIDE, boss.position(), r);
        ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(boss), boss.position(), r * 0.6, r + 1);
        ApexShow.once(boss, ApexFx.WAVE, ApexShow.ground(boss), boss.position(), boss.getBbWidth() / 2, r + 1, 6, 0, 0, 0.9);
        ApexShow.slash(boss, ApexFx.CLAWS, Dye.GOLD, 1.6, 60, -60, 40, 0.5, 1.2);
        boss.playSound(PrimordiaSounds.STOMP.get(), 1.4f, 0.8f);
        boss.combat().strikeDone();
    }

    // ---- the fire -------------------------------------------------------------------------------------------

    /** One step round, a little nearer to or further from the middle if it began too far off or too close. */
    private void runs(ServerLevel level) {
        Vec3 off = boss.position().subtract(round).multiply(1, 0, 1);
        double r = Math.max(0.5, off.length()), wants = Math.clamp(r, ApexMoves.FIRE_MIN + boss.getBbWidth() / 2, ApexMoves.FIRE_MAX + boss.getBbWidth() / 2);
        double out = Math.clamp(wants - r, -ApexMoves.FIRE_SPEED / 2, ApexMoves.FIRE_SPEED / 2);
        Vec3 away = off.lengthSqr() < 1e-4 ? ahead().scale(-1) : off.normalize();
        Vec3 pace = new Vec3(-away.z * way, 0, away.x * way).scale(ApexMoves.FIRE_SPEED).add(away.scale(out)).normalize().scale(ApexMoves.FIRE_SPEED);
        Vec3 next = boss.position().add(pace.scale(2));
        if (boss.horizontalCollision) bumps++;
        if (++run > ApexMoves.FIRE_TICKS || boss.combat().parried() || bumps > BUMPS || boss.bossUnstick().ring().outside(next.x, next.z)) {
            run = -1;
            boss.combat().strikeDone();
            return;
        }
        boss.combat().heads((float) MoveRules.yawToward(pace.x, pace.z));
        boss.setDeltaMovement(pace.x, boss.getDeltaMovement().y, pace.z);
        boss.hasImpulse = true;
        boss.hurtMarked = true;
        met.addAll(boss.partMoves().area(Kind.GRASS_FIRE, met::contains));
        grass.lights(level, boss.position().subtract(ahead().scale(boss.getBbWidth() / 2)));
        if (run % 8 == 0) boss.playSound(net.minecraft.sounds.SoundEvents.FIRE_AMBIENT, 1.4f, 0.9f);
    }

    // ---- the blaze ------------------------------------------------------------------------------------------

    /** Everyone who looks its way with nothing between them is dazzled. A pack goes by its nose, so only players are. */
    private void blaze() {
        Vec3 mane = mane();
        ApexShow.once(boss, ApexFx.SUNBURST, Dye.GOLD, mane, 7);
        ApexShow.once(boss, ApexFx.FIRE_RING, Dye.FIRE, boss.position(), boss.getBbWidth() / 2 + 1, 0.5, 1.4);
        dev.primordia.neoforge.voice.Voices.say(boss, dev.primordia.core.voice.Voice.Utterance.ROAR);
        if (!(boss.level() instanceof ServerLevel level)) return;
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, boss.getBoundingBox().inflate(ApexMoves.NOON_REACH), boss.partMoves()::isFoe)) {
            if (dazzles(level, p, mane)) p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ApexMoves.DAZZLE_TICKS, 0, false, false, true), boss);
        }
    }

    static boolean dazzles(ServerLevel level, LivingEntity e, Vec3 mane) {
        Vec3 eye = e.getEyePosition(), towards = mane.subtract(eye);
        return towards.length() <= ApexMoves.NOON_REACH && e.getLookAngle().dot(towards.normalize()) >= ApexMoves.NOON_LOOKS
                && level.clip(new ClipContext(eye, mane, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
    }
}

package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Server side: the Miremother's own moves ({@link ApexMoves}): a tongue that draws in, a leap that comes down in its own
 * shadow, bubbles that drift after whoever it fights, and three croaks that only those up on dry ground get out of. Not saved.
 */
final class MireMoves {
    private static final BlockParticleOption MUD = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUD.defaultBlockState());
    /** Paler than the mud it marks. */
    private static final BlockParticleOption MARK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState());
    private static final DustParticleOptions TONGUE = new DustParticleOptions(new Vector3f(0.85f, 0.2f, 0.3f), 1.6f), GAS = new DustParticleOptions(new Vector3f(0.6f, 0.85f, 0.25f), 1.4f);
    /** Blocks over the ground its bubbles float. */
    private static final double FLOATS = 0.9;

    private static final class Bubble {
        Vec3 at;
        int age;

        Bubble(Vec3 at) { this.at = at; }
    }

    private final CreatureEntity boss;
    /** Whom its tongue holds, for how long it has, and what it has lost meanwhile. */
    @Nullable private LivingEntity held;
    private int holds;
    private double lost;
    /** Ticks since it leapt, or negative; from where to where. */
    private int leap = -1;
    private Vec3 from = Vec3.ZERO, spot = Vec3.ZERO;
    private final List<Bubble> bubbles = new ArrayList<>();
    /** Ticks it has been croaking, or negative. */
    private int croak = -1;

    MireMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case TONGUE -> {
                var caught = boss.partMoves().area(Kind.TONGUE, e -> !boss.getSensing().hasLineOfSight(e), 1);
                held = caught.contains(boss.combat().aim()) ? boss.combat().aim() : caught.isEmpty() ? null : caught.get(0);
                holds = 0;
                lost = 0;
                boss.playSound(PrimordiaSounds.SWING.get(), 1.4f, 1.5f);
                if (boss.level() instanceof ServerLevel level) tongue(level, held == null ? ahead(boss.getBbWidth() / 2 + ApexMoves.TONGUE_REACH) : held.position(), 0.25);
                if (held == null) boss.combat().strikeDone();
            }
            case FLOP -> {
                leap = 0;
                from = boss.position();
                LivingEntity t = boss.combat().aim();
                spot = t == null ? from : StalkerMoves.ground(boss.level(), t.position());
                Vec3 to = spot.subtract(from).multiply(1, 0, 1);
                if (to.length() > ApexMoves.FLOP_MAX + 2) spot = StalkerMoves.ground(boss.level(), from.add(to.normalize().scale(ApexMoves.FLOP_MAX + 2)).add(0, 1, 0));
                spot = boss.bossUnstick().ring().inside(spot, boss.getBbWidth() / 2);
                boss.playSound(PrimordiaSounds.LEAP.get(), 1.4f, 0.6f);
            }
            case BUBBLES -> {
                Vec3 mouth = ahead(boss.getBbWidth() / 2 + 0.8);
                double turn = boss.getRandom().nextDouble() * 2 * Math.PI;
                for (int i = 0; i < ApexMoves.BUBBLE_COUNT; i++) {
                    double a = turn + i * 2 * Math.PI / ApexMoves.BUBBLE_COUNT;
                    bubbles.add(new Bubble(mouth.add(Math.cos(a) * 1.3, FLOATS, Math.sin(a) * 1.3)));
                }
                boss.playSound(net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.4f, 0.6f);
                boss.combat().strikeDone();
            }
            case CROAK -> croak = 0;
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (held != null) {
            if (now == Kind.TONGUE && held.isAlive()) draw(level);
            else letGo();
        }
        if (leap >= 0) {
            if (now == Kind.FLOP) fly(level);
            else leap = -1;
        }
        if (croak >= 0) {
            if (now == Kind.CROAK) croaks(level);
            else croak = -1;
        }
        bubbles.removeIf(b -> over(level, b));
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        switch (combat.kind()) {
            case TONGUE -> tongue(level, ahead(boss.getBbWidth() / 2 + ApexMoves.TONGUE_REACH), 0.9);
            case CROAK -> ring(level, boss.position(), boss.getBbWidth() / 2 + ApexMoves.croakReach(0), 28);
            case BUBBLES -> level.sendParticles(GAS, boss.getX(), boss.getY(0.6), boss.getZ(), 4, 0.6, 0.3, 0.6, 0);
            default -> {}
        }
    }

    /** It lost {@code amount} of its health to {@code source}: enough of that and its tongue lets go. */
    void hurt(DamageSource source, float amount) {
        if (held == null || source.getEntity() == null) return;
        lost += amount * (source.getEntity() == held ? ApexMoves.HELD_SHARE : 1);
        if (lost < boss.getMaxHealth() * ApexMoves.HUG_BREAKS) return;
        held = null;
        boss.combat().stun(ApexMoves.TONGUE_STUN_TICKS);
    }

    /** So many blocks along its aim. */
    private Vec3 ahead(double blocks) {
        double a = Math.toRadians(boss.combat().lockedYaw());
        return boss.position().add(-Math.sin(a) * blocks, 0, Math.cos(a) * blocks);
    }

    private static void ring(ServerLevel level, Vec3 at, double r, int n) {
        for (int i = 0; i < n; i++) {
            double a = i * 2 * Math.PI / n;
            level.sendParticles(MARK, at.x + Math.cos(a) * r, at.y + 0.15, at.z + Math.sin(a) * r, 1, 0.04, 0, 0.04, 0);
        }
    }

    // ---- the tongue -----------------------------------------------------------------------------------------

    /** The tongue from its mouth to {@code to}, a bit of it every so many blocks. */
    private void tongue(ServerLevel level, Vec3 to, double every) {
        Vec3 mouth = ahead(boss.getBbWidth() / 2 + 0.2).add(0, boss.getBbHeight() * 0.45, 0), way = to.add(0, 0.7, 0).subtract(mouth);
        double far = way.length();
        for (double s = 0; s <= far; s += every) {
            Vec3 p = mouth.add(way.scale(s / far));
            level.sendParticles(TONGUE, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0);
        }
    }

    private void draw(ServerLevel level) {
        LivingEntity e = held;
        holds++;
        boss.combat().aimAgain(e, 20);
        tongue(level, e.position(), 0.35);
        Vec3 to = boss.position().subtract(e.position()).multiply(1, 0, 1);
        boolean in = to.length() <= (boss.getBbWidth() + e.getBbWidth()) / 2 + 0.4;
        if (!in && holds < ApexMoves.TONGUE_TICKS) {
            AllyMoves.pin(e, 2);
            to = to.normalize().scale(ApexMoves.TONGUE_PULL);
            e.setDeltaMovement(to.x, e.getDeltaMovement().y, to.z);
            e.hurtMarked = true;
            return;
        }
        letGo();
        if (in) {
            e.hurt(boss.damageSources().mobAttack(boss), (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * ApexMoves.GULP));
            boss.playSound(PrimordiaSounds.CRUNCH.get(), 1.2f, 0.6f);
        }
        boss.combat().strikeDone();
    }

    private void letGo() { held = null; }

    // ---- the leap -------------------------------------------------------------------------------------------

    private void fly(ServerLevel level) {
        leap++;
        boss.resetFallDistance();
        double r = boss.getBbWidth() / 2 + ApexMoves.FLOP_RADIUS;
        if (leap % 2 == 0) ring(level, spot, r, 24);
        if (leap <= ApexMoves.FLOP_TICKS) {
            double u = (double) leap / ApexMoves.FLOP_TICKS;
            Vec3 next = from.lerp(spot, u).add(0, 4 * ApexMoves.FLOP_HEIGHT * u * (1 - u), 0), step = next.subtract(boss.position());
            boss.setDeltaMovement(step);
            boss.hasImpulse = true;
            boss.hurtMarked = true;
            if (leap < ApexMoves.FLOP_TICKS) return;
        }
        leap = -1;
        boss.setDeltaMovement(0, -0.5, 0);
        Vec3 at = boss.position();
        ApexHits.spot(boss, Kind.FLOP, at, r);
        double mud = r + ApexMoves.MUD_REACH;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(mud + 1, 1.5, mud + 1), boss.partMoves()::isFoe))
            if (ApexHits.near(e, at, mud) && !Evade.slips(e)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ApexMoves.MUD_TICKS, 1), boss);
        level.sendParticles(MUD, at.x, at.y + 0.3, at.z, 90, mud * 0.5, 0.3, mud * 0.5, 0.2);
        boss.playSound(PrimordiaSounds.STOMP.get(), 1.6f, 0.5f);
        boss.combat().strikeDone();
    }

    // ---- the bubbles ----------------------------------------------------------------------------------------

    /** @return whether it has burst */
    private boolean over(ServerLevel level, Bubble b) {
        b.age++;
        var foes = level.getEntitiesOfClass(LivingEntity.class, new AABB(b.at, b.at).inflate(ApexMoves.BUBBLE_RANGE, 4, ApexMoves.BUBBLE_RANGE), boss.partMoves()::isFoe);
        LivingEntity after = null;
        for (LivingEntity e : foes) {
            double far = far(e, b.at);
            if (e.swinging && far <= ApexMoves.BUBBLE_POPS && e.getLookAngle().dot(b.at.subtract(e.getEyePosition())) > 0) {
                pop(level, b, false);
                return true;
            }
            if (b.age >= ApexMoves.BUBBLE_ARMS_TICKS && far <= ApexMoves.BUBBLE_TOUCH + e.getBbWidth() / 2 && Math.abs(e.getY(0.5) - b.at.y) < 1.5 && !Evade.slips(e)) {
                pop(level, b, true);
                return true;
            }
            if (after == null || far < far(after, b.at)) after = e;
        }
        if (b.age >= ApexMoves.BUBBLE_TICKS) {
            pop(level, b, false);
            return true;
        }
        if (after != null) {
            Vec3 to = after.position().subtract(b.at).multiply(1, 0, 1), next = b.at;
            // They keep out of each other's way, so they come from more than one side.
            if (to.length() > 0.1) next = next.add(to.normalize().scale(ApexMoves.BUBBLE_SPEED));
            for (Bubble o : bubbles) {
                Vec3 off = next.subtract(o.at).multiply(1, 0, 1);
                if (o != b && off.length() < 1.6 && off.length() > 1e-3) next = next.add(off.normalize().scale(0.06));
            }
            next = new Vec3(next.x, next.y + Math.max(-0.1, Math.min(0.1, after.getY() + FLOATS - next.y)), next.z);
            if (level.getBlockState(net.minecraft.core.BlockPos.containing(next)).getCollisionShape(level, net.minecraft.core.BlockPos.containing(next)).isEmpty()) b.at = next;
        }
        if (b.age % 2 == 0) for (int i = 0; i < 5; i++) {
            double a = b.age * 0.3 + i * 2 * Math.PI / 5, y = Math.sin(b.age * 0.2 + i * 2) * 0.35, r = Math.sqrt(0.25 - y * y);
            level.sendParticles(GAS, b.at.x + Math.cos(a) * r, b.at.y + y, b.at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
        return false;
    }

    private static double far(LivingEntity e, Vec3 at) { return Math.hypot(e.getX() - at.x, e.getZ() - at.z); }

    private void pop(ServerLevel level, Bubble b, boolean harms) {
        if (harms) ApexHits.spot(boss, Kind.BUBBLES, b.at.add(0, -FLOATS, 0), ApexMoves.BUBBLE_RADIUS);
        level.sendParticles(GAS, b.at.x, b.at.y, b.at.z, harms ? 40 : 14, harms ? 0.7 : 0.25, 0.3, harms ? 0.7 : 0.25, 0);
        level.playSound(null, b.at.x, b.at.y, b.at.z, net.minecraft.sounds.SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, boss.getSoundSource(), 1.5f, harms ? 0.6f : 1.3f);
    }

    /** How many of its bubbles are about. */
    int bubbles() { return bubbles.size(); }

    // ---- the croaks -----------------------------------------------------------------------------------------

    private void croaks(ServerLevel level) {
        int n = croak++ / ApexMoves.CROAK_EVERY_TICKS;
        double r = boss.getBbWidth() / 2 + ApexMoves.croakReach(n);
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        if (croak % ApexMoves.CROAK_EVERY_TICKS != 0) {
            if (croak % 3 == 0) ring(level, boss.position(), r, (int) (r * 7));
            return;
        }
        ApexHits.land(boss, Kind.CROAK, boss.getBoundingBox().inflate(r, 1, r), boss.position(), e -> ApexHits.near(e, boss.position(), r) && !dry(e));
        for (double s = boss.getBbWidth() / 2 + 0.5; s <= r; s += 1.2) ring(level, boss.position(), s, (int) (s * 6));
        boss.playSound(PrimordiaSounds.HIT_HEAVY.get(), 1.6f, 0.4f + 0.05f * n);
        boss.playSound(net.minecraft.sounds.SoundEvents.FROG_LONG_JUMP, 2, 0.4f);
        if (croak < ApexMoves.CROAKS * ApexMoves.CROAK_EVERY_TICKS) return;
        croak = -1;
        boss.combat().strikeDone();
    }

    /** Whether it stands on firm ground well over the mud. A jump doesn't count. */
    private boolean dry(LivingEntity e) { return StalkerMoves.ground(boss.level(), e.position()).y - StalkerMoves.ground(boss.level(), boss.position()).y >= ApexMoves.CROAK_DRY; }
}

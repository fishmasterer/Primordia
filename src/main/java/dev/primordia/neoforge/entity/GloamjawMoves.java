package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side: Gloamjaw's own moves ({@link ApexMoves}): a light that draws in whoever looks at it, caps that burst
 * underfoot, a strike as narrow as it is long, and three lights in the dark of which one is its own. Not saved.
 */
final class GloamjawMoves {
    private static final DustParticleOptions GLOW = new DustParticleOptions(new Vector3f(0.3f, 1, 0.75f), 1.3f), BIG_GLOW = new DustParticleOptions(new Vector3f(0.45f, 1, 0.8f), 2.4f);
    /** Blocks over the ground its lights hang. */
    private static final double LIGHT_HEIGHT = 1.7;

    /** A cap in the air and then on the ground: where it lies, where it came from, and how long it has been. */
    private static final class Cap {
        final Vec3 at, from;
        int age;

        Cap(Vec3 at, Vec3 from) {
            this.at = at;
            this.from = from;
        }
    }

    private final CreatureEntity boss;
    private final List<Cap> caps = new ArrayList<>();
    /** Caps still to be spat, and ticks until the next. */
    private int toCome, untilNext;
    /** Ticks it has been luring, or negative. */
    private int lure = -1;
    /** Ticks the lights have hung, or negative; where they are, its own first. */
    private int dark = -1;
    private final List<Vec3> lights = new ArrayList<>();
    private boolean hidden;

    GloamjawMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case LURE -> lure = 0;
            case SPORES -> {
                toCome = ApexMoves.CAPS;
                untilNext = 0;
                boss.combat().strikeDone();
            }
            case HOOD -> {
                boss.partMoves().area(Kind.HOOD);
                boss.playSound(PrimordiaSounds.HIT_SWIPE.get(), 1.3f, 0.6f);
                if (boss.level() instanceof ServerLevel level) line(level, 0.35, 2);
                boss.combat().strikeDone();
            }
            case FALSE_LIGHTS -> vanish();
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (toCome > 0 && --untilNext <= 0) spit();
        caps.removeIf(c -> over(level, c));
        if (lure >= 0) {
            if (now == Kind.LURE) lures(level);
            else lure = -1;
        }
        if (dark >= 0) {
            if (now == Kind.FALSE_LIGHTS) hang(level);
            else dark = -1;
        }
        if (hidden && dark < 0) hide(false);
        if (combat.phase() != Phase.TELL || boss.tickCount % 2 != 0) return;
        switch (combat.kind()) {
            case LURE -> level.sendParticles(BIG_GLOW, light().x, light().y, light().z, 3, 0.15, 0.15, 0.15, 0);
            case HOOD -> line(level, 0.8, 1);
            default -> {}
        }
    }

    /** A hit finds it under its own light. */
    void hurt(DamageSource source) {
        if (dark < 0 || source.getEntity() == null) return;
        dark = -1;
        hide(false);
        boss.combat().stun(ApexMoves.FOUND_TICKS);
    }

    /** One step this long along its aim. */
    private Vec3 ahead(double blocks) {
        double yaw = Math.toRadians(boss.combat().lockedYaw());
        return new Vec3(-Math.sin(yaw) * blocks, 0, Math.cos(yaw) * blocks);
    }

    /** Where its strike lands, along the ground. */
    private void line(ServerLevel level, double every, int n) {
        double body = boss.getBbWidth() / 2;
        for (double s = body; s <= body + ApexMoves.HOOD_REACH; s += every) {
            Vec3 p = boss.position().add(ahead(s));
            level.sendParticles(GLOW, p.x, p.y + 0.15, p.z, n, 0.05, 0.05, 0.05, 0);
        }
    }

    // ---- the light ------------------------------------------------------------------------------------------

    private Vec3 light() { return boss.position().add(ahead(boss.getBbWidth() / 2 + 0.4)).add(0, boss.getBbHeight(), 0); }

    /** Whether {@code e} sees its light: near enough, nothing between, and facing it. */
    private boolean looks(LivingEntity e) {
        Vec3 to = boss.position().subtract(e.position()).multiply(1, 0, 1);
        if (to.length() > boss.getBbWidth() / 2 + ApexMoves.LURE_REACH || !boss.getSensing().hasLineOfSight(e)) return false;
        return MoveRules.inCone(e.getYHeadRot(), to.x, to.z, 2 * ApexMoves.LURE_LOOK, 0, 0);
    }

    private void lures(ServerLevel level) {
        Vec3 light = light();
        level.sendParticles(BIG_GLOW, light.x, light.y, light.z, 2, 0.1, 0.1, 0.1, 0);
        if (lure++ % ApexMoves.LURE_EVERY_TICKS == 0) {
            double r = ApexMoves.LURE_REACH;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(r, 3, r), boss.partMoves()::isFoe)) {
                if (Evade.slips(e) || !looks(e)) continue;
                Vec3 to = boss.position().subtract(e.position()).multiply(1, 0, 1);
                for (double s = 0.2; s < 1; s += 0.2) level.sendParticles(GLOW, e.getX() + to.x * s, e.getY(0.8), e.getZ() + to.z * s, 1, 0.05, 0.05, 0.05, 0);
                if (to.length() < (boss.getBbWidth() + e.getBbWidth()) / 2 + 0.6) continue; // up to its jaws, not through them
                to = to.normalize().scale(ApexMoves.LURE_PULL * (e instanceof ServerPlayer p && Evade.isBracing(p) ? 0.5 : 1));
                e.setDeltaMovement(to.x, e.getDeltaMovement().y, to.z);
                e.hurtMarked = true;
            }
            if (lure % (2 * ApexMoves.LURE_EVERY_TICKS) == 1) boss.playSound(PrimordiaSounds.SWING.get(), 0.6f, 0.4f);
        }
        if (lure < ApexMoves.LURE_TICKS) return;
        lure = -1;
        boss.partMoves().area(Kind.LURE);
        boss.playSound(PrimordiaSounds.CRUNCH.get(), 1, 0.8f);
        boss.combat().strikeDone();
    }

    // ---- the caps -------------------------------------------------------------------------------------------

    /** The next cap: the first at whoever it aimed at, the rest round them. */
    private void spit() {
        LivingEntity t = boss.combat().aim() == null ? boss.getTarget() : boss.combat().aim();
        boolean straight = toCome == ApexMoves.CAPS;
        untilNext = ApexMoves.CAP_EVERY_TICKS;
        toCome--;
        if (t == null || !t.isAlive()) {
            toCome = 0;
            return;
        }
        // Spread evenly round them, so there is always a way between.
        double a = (toCome + 0.6 * boss.getRandom().nextDouble()) * 2 * Math.PI / (ApexMoves.CAPS - 1), far = straight ? 0 : ApexMoves.CAP_SCATTER * (0.6 + 0.4 * boss.getRandom().nextDouble());
        caps.add(new Cap(StalkerMoves.ground(boss.level(), t.position().add(Math.cos(a) * far, 0, Math.sin(a) * far)), light()));
        boss.playSound(PrimordiaSounds.SWING.get(), 0.8f, 1.4f);
    }

    /** @return whether it has burst or withered */
    private boolean over(ServerLevel level, Cap c) {
        int lies = ++c.age - ApexMoves.CAP_FLIES_TICKS;
        if (lies < 0) {
            double u = (double) c.age / ApexMoves.CAP_FLIES_TICKS;
            Vec3 p = c.from.lerp(c.at, u);
            level.sendParticles(GLOW, p.x, p.y + 6 * u * (1 - u), p.z, 3, 0.08, 0.08, 0.08, 0);
            return false;
        }
        boolean armed = lies >= ApexMoves.CAP_ARMS_TICKS;
        if (armed && !level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(c.at, c.at).inflate(1.5, 0.6, 1.5),
                e -> boss.partMoves().isFoe(e) && !Evade.slips(e) && ApexHits.near(e, c.at, ApexMoves.CAP_TREAD) && Math.abs(e.getY() - c.at.y) < 0.6).isEmpty()) {
            ApexHits.spot(boss, Kind.SPORES, c.at, ApexMoves.CAP_RADIUS);
            level.sendParticles(BIG_GLOW, c.at.x, c.at.y + 0.5, c.at.z, 30, 0.6, 0.4, 0.6, 0);
            level.sendParticles(ParticleTypes.POOF, c.at.x, c.at.y + 0.4, c.at.z, 10, 0.4, 0.2, 0.4, 0.05);
            level.playSound(null, c.at.x, c.at.y, c.at.z, PrimordiaSounds.HIT_HEAVY.get(), boss.getSoundSource(), 0.7f, 1.5f);
            return true;
        }
        if (c.age % 3 == 0) {
            level.sendParticles(armed ? BIG_GLOW : GLOW, c.at.x, c.at.y + 0.25, c.at.z, 1, 0.05, 0.03, 0.05, 0);
            double a = c.age * 0.4;
            level.sendParticles(GLOW, c.at.x + Math.cos(a) * ApexMoves.CAP_TREAD, c.at.y + 0.1, c.at.z + Math.sin(a) * ApexMoves.CAP_TREAD, 1, 0, 0, 0, 0);
        }
        return lies >= ApexMoves.CAP_LASTS_TICKS;
    }

    // ---- the false lights -----------------------------------------------------------------------------------

    private void hide(boolean on) {
        hidden = on;
        boss.setInvisible(on);
        if (boss.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.SQUID_INK, boss.getX(), boss.getY(0.5), boss.getZ(), 30, 0.6, 0.5, 0.6, 0.05);
        boss.playSound(PrimordiaSounds.SWING.get(), 0.8f, 0.5f);
    }

    /** Hangs its lights round whoever it fights, and goes to stand under one of them, if its body fits there. */
    private void vanish() {
        dark = 0;
        hide(true);
        lights.clear();
        LivingEntity t = boss.combat().aim();
        Vec3 middle = t == null ? boss.position() : t.position(), own = boss.position();
        double turn = boss.getRandom().nextDouble() * 2 * Math.PI, far = boss.getBbWidth() / 2 + ApexMoves.LIGHTS_ROUND;
        for (int i = 0; i < ApexMoves.LIGHTS; i++) {
            double a = turn + i * 2 * Math.PI / ApexMoves.LIGHTS;
            Vec3 at = StalkerMoves.ground(boss.level(), middle.add(Math.cos(a) * far, 0.5, Math.sin(a) * far));
            at = boss.bossUnstick().ring().inside(at, boss.getBbWidth() / 2);
            if (lights.isEmpty() && Math.abs(at.y - middle.y) < 2 && boss.level().noCollision(boss, boss.getDimensions(boss.getPose()).makeBoundingBox(at.add(0, 0.05, 0)))) {
                boss.moveTo(at.x, at.y, at.z, boss.getYRot(), 0);
                own = at;
                lights.add(at);
            } else if (!lights.isEmpty()) lights.add(at);
        }
        if (lights.isEmpty()) lights.add(own);
    }

    private void hang(ServerLevel level) {
        LivingEntity t = boss.combat().aim();
        if (++dark >= ApexMoves.LIGHTS_TICKS || t == null) {
            dark = -1;
            boss.combat().strikeDone();
            return;
        }
        boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
        boss.combat().aimAgain(t, 30);
        for (int i = 0; i < lights.size(); i++) {
            Vec3 at = lights.get(i), across = t.position().subtract(at).multiply(1, 0, 1).normalize();
            double sway = i == 0 ? Math.sin(dark * 0.45) * ApexMoves.LIGHT_SWAYS : 0;
            level.sendParticles(BIG_GLOW, at.x - across.z * sway, at.y + LIGHT_HEIGHT, at.z + across.x * sway, 2, 0.04, 0.04, 0.04, 0);
        }
    }
}

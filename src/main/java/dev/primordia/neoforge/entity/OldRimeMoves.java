package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Server side: Old Rime's own moves ({@link ApexMoves}): a wall of snow pushed ahead, freezing breath, a stomp nobody jumps
 * late, and the ghosts of its herd. The snow and the mammoths are only seen: no block is laid. Not saved.
 */
final class OldRimeMoves {
    /** Blocks over its feet the breath and the herd clear: over a single step, and stopped by anything taller. */
    private static final double OVER = 1.5;

    private final CreatureEntity boss;
    private final March plough;
    /** Ticks it has been breathing, or negative; how often each of them has been chilled. */
    private int breath = -1;
    private final Map<LivingEntity, Integer> chilled = new HashMap<>();
    /** How far the stomp has rolled past its body, or negative; whom it has reached, and who was off the ground as it landed. */
    private double shock = -1;
    private final Set<LivingEntity> passed = new HashSet<>();
    /** How far the herd has run, or negative; from where, which way, and how far each lane is clear. */
    private double run = -1;
    private Vec3 from = Vec3.ZERO, way = Vec3.ZERO;
    private final double[] clear = new double[ApexMoves.HERD_LANES.length];
    private final Set<LivingEntity> trampled = new HashSet<>();

    OldRimeMoves(CreatureEntity boss) {
        this.boss = boss;
        plough = new March(boss, Kind.PLOUGH, ApexMoves.PLOUGH_SPEED, ApexMoves.PLOUGH_TICKS);
    }

    boolean strikes(Kind k) {
        switch (k) {
            case PLOUGH -> {
                plough.starts();
                boss.playSound(PrimordiaSounds.APEX_RIME_PLOUGH.get(), 2, 1);
            }
            case BLAST -> {
                breath = 0;
                chilled.clear();
                boss.playSound(PrimordiaSounds.APEX_RIME_BLAST.get(), 2, 1);
            }
            case HEAVY_STOMP -> {
                shock = 0;
                passed.clear();
                double r = boss.getBbWidth() / 2 + ApexMoves.HEAVY_REACH + 1;
                for (LivingEntity e : boss.level().getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(r), boss.partMoves()::isFoe))
                    if (jumped(e)) passed.add(e);
                ApexShow.once(boss, ApexFx.WAVE, Dye.SNOW, boss.position(), boss.getBbWidth() / 2, r - 1, ApexMoves.HEAVY_REACH / ApexMoves.HEAVY_SPEED, 0, 0, 1.7);
                ApexShow.once(boss, ApexFx.SPLASH, Dye.SNOW, boss.position(), boss.getBbWidth() / 2, boss.getBbWidth() + 0.6);
                boss.playSound(PrimordiaSounds.APEX_RIME_STOMP.get(), 2.5f, 1);
            }
            case HERD -> {
                run = 0;
                trampled.clear();
                from = boss.position();
                double yaw = Math.toRadians(boss.combat().lockedYaw());
                way = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
                for (int i = 0; i < clear.length; i++) {
                    clear[i] = clear(lane(i, 0));
                    ApexShow.once(boss, ApexFx.HERD, Dye.ICE, lane(i, 0), boss.combat().lockedYaw(), 0, clear[i], ApexMoves.HERD_SPEED, ApexMoves.HERD_HALF_WIDTH / 1.2);
                }
                boss.playSound(PrimordiaSounds.APEX_RIME_PLOUGH.get(), 2.5f, 0.85f);
            }
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (plough.on()) push(level);
        if (breath >= 0) {
            if (now == Kind.BLAST) breathe(level);
            else breath = -1;
        }
        if (shock >= 0) {
            if (now == Kind.HEAVY_STOMP) roll(level);
            else shock = -1;
        }
        if (run >= 0) {
            if (now == Kind.HERD) run();
            else run = -1;
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        double body = boss.getBbWidth() / 2;
        switch (combat.kind()) {
            case HEAVY_STOMP -> ApexShow.lasts(boss, 0, ApexFx.REACH, Dye.SNOW, boss.position(), body + ApexMoves.HEAVY_REACH, 0, 0, 0);
            case PLOUGH -> snowbank(0.5);
            case BLAST -> breath(0.15);
            case HERD -> {
                double yaw = Math.toRadians(combat.lockedYaw());
                from = boss.position();
                way = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
                for (int i = 0; i < clear.length; i++) ApexShow.lasts(boss, 1 + i, ApexFx.LANE, Dye.SOUL, lane(i, 0), combat.lockedYaw(), body, ApexMoves.HERD_REACH, ApexMoves.HERD_HALF_WIDTH);
            }
            default -> {}
        }
    }

    // ---- the wall of snow -----------------------------------------------------------------------------------

    /** Whether {@code e} is in the snow it pushes. */
    private boolean inSnow(LivingEntity e) {
        Vec3 ahead = plough.pace().normalize(), d = e.position().subtract(boss.position());
        double along = d.x * ahead.x + d.z * ahead.z, side = Math.abs(d.x * ahead.z - d.z * ahead.x), half = e.getBbWidth() / 2;
        return along > 0 && along - half <= boss.getBbWidth() / 2 + MoveRules.shape(Kind.PLOUGH).reach() && side <= ApexMoves.PLOUGH_HALF_WIDTH + half && Math.abs(d.y) < 2;
    }

    private void push(ServerLevel level) {
        Vec3 pace = plough.pace();
        plough.tick(this::inSnow);
        if (!plough.on()) return;
        if (boss.tickCount % 3 == 0) snowbank(1.7);
        // Whoever is in it goes where it goes.
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(3), boss.partMoves()::isFoe)) {
            if (!inSnow(e) || dev.primordia.neoforge.form.Evade.slips(e)) continue;
            e.setDeltaMovement(pace.x * 1.1, Math.min(0.1, e.getDeltaMovement().y), pace.z * 1.1);
            e.hurtMarked = true;
        }
    }

    private void snowbank(double high) {
        ApexShow.lasts(boss, 0, ApexFx.SNOWBANK, Dye.SNOW, boss.position(), boss.combat().lockedYaw(), boss.getBbWidth() / 2 + 1, ApexMoves.PLOUGH_HALF_WIDTH, high);
    }

    // ---- the breath -----------------------------------------------------------------------------------------

    private void breathe(ServerLevel level) {
        breath++;
        if (breath % 3 == 1) breath(1);
        double r = boss.getBbWidth() / 2, yaw = boss.combat().lockedYaw();
        if (breath % ApexMoves.FROST_EVERY_TICKS == 0) boss.partMoves().area(Kind.BLAST, e -> !open(e));
        if (breath % ApexMoves.CHILL_EVERY_TICKS == 0)
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(r + MoveRules.shape(Kind.BLAST).reach()), boss.partMoves()::isFoe)) {
                if (dev.primordia.neoforge.form.Evade.slips(e) || !open(e)
                        || !MoveRules.hits(Kind.BLAST, yaw, e.getX() - boss.getX(), e.getZ() - boss.getZ(), e.getY() - boss.getY(), r, e.getBbWidth() / 2, e.onGround())) continue;
                int times = chilled.merge(e, 1, Integer::sum);
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, Math.min(times, ApexMoves.CHILL_MOST) - 1));
                e.setTicksFrozen(Math.min(e.getTicksFrozen() + 25, e.getTicksRequiredToFreeze() - 10)); // frost at the edges of what they see, and no harm from it
            }
        if (breath < ApexMoves.BLAST_TICKS) return;
        breath = -1;
        boss.combat().strikeDone();
    }

    /** Whether nothing two blocks high stands between it and {@code e}. */
    private boolean open(LivingEntity e) { return boss.partMoves().ringTo(e.getX() - boss.getX(), e.getZ() - boss.getZ()) >= 1; }

    private void breath(double strong) {
        var shape = MoveRules.shape(Kind.BLAST);
        double r = boss.getBbWidth() / 2;
        ApexShow.lasts(boss, strong < 1 ? 4 : 5, ApexFx.BREATH, Dye.SNOW, boss.position(), boss.combat().lockedYaw(), r, r + shape.reach(), shape.angle(), boss.getBbHeight() * 0.55, strong);
    }

    // ---- the stomp ------------------------------------------------------------------------------------------

    private boolean jumped(LivingEntity e) { return !e.onGround() && e.getY() - boss.getY() > 0.1; }

    private void roll(ServerLevel level) {
        shock = Math.min(shock + ApexMoves.HEAVY_SPEED, ApexMoves.HEAVY_REACH);
        double front = boss.getBbWidth() / 2 + shock;
        // Too heavy to jump now: whoever tries is back on the ground before it gets there.
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(ApexMoves.HEAVY_REACH + 1), boss.partMoves()::isFoe)) {
            if (passed.contains(e) || e.onGround() || e.getY() - boss.getY() > 2.5) continue;
            e.setDeltaMovement(e.getDeltaMovement().x, -0.6, e.getDeltaMovement().z);
            e.hurtMarked = true;
        }
        boss.partMoves().area(Kind.HEAVY_STOMP, e -> Math.hypot(e.getX() - boss.getX(), e.getZ() - boss.getZ()) - e.getBbWidth() / 2 > front || !passed.add(e));
        if (shock < ApexMoves.HEAVY_REACH) return;
        shock = -1;
        boss.combat().strikeDone();
    }

    // ---- the herd -------------------------------------------------------------------------------------------

    private Vec3 right() { return new Vec3(-way.z, 0, way.x); }

    private Vec3 lane(int i, double far) { return from.add(right().scale(ApexMoves.HERD_LANES[i])).add(way.scale(far)); }

    private double clear(Vec3 start) {
        Vec3 at = start.add(0, OVER, 0);
        var hit = boss.level().clip(new ClipContext(at, at.add(way.scale(ApexMoves.HERD_REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss));
        return hit.getType() == HitResult.Type.MISS ? ApexMoves.HERD_REACH : hit.getLocation().distanceTo(at);
    }

    private void run() {
        run += ApexMoves.HERD_SPEED;
        for (int i = 0; i < clear.length; i++) {
            if (run > clear[i]) continue; // it broke up on a stone
            Vec3 at = lane(i, run);
            double wide = ApexMoves.HERD_HALF_WIDTH;
            trampled.addAll(ApexHits.land(boss, Kind.HERD, new AABB(at, at).inflate(wide + 1, 1, wide + 1).expandTowards(0, 1.5, 0), at.subtract(way),
                    e -> !trampled.contains(e) && ApexHits.near(e, at, wide)));
        }
        if (run < ApexMoves.HERD_REACH) return;
        run = -1;
        boss.combat().strikeDone();
    }
}

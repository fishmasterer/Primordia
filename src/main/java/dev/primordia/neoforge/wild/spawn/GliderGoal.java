package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * A wild glider's life (step 6 of the wild spawning design). Every minute or two, or when a plant-eater is frightened,
 * it takes a bout: from a perch it glides down to a lower landing; from the ground it flaps back up to a perch (leaves
 * or a high ledge) nearby; in the Nether, over lava, it rides the heat up and circles before gliding down. Fights,
 * fleeing and sleep come first.
 */
public final class GliderGoal extends Goal {
    /** Ticks between bouts (a random time in between), and the shortest rest after a frightened bout. */
    static final int BOUT_MIN = 1200, BOUT_MAX = 2400, SCARED_REST = 100;
    /** Ticks before looking again when there was nowhere to go. */
    static final int RETRY = 40;
    /** How far a glide lands, how far a perch is searched for, and how close a player frightens a plant-eater. */
    static final int GLIDE_MIN = 4, GLIDE_MAX = 40, CLIMB_RANGE = 12, CLIMB_HIGH = 16, SCARE_RANGE = 10;
    /** How long a climb, a glide and a thermal ride may last. */
    static final int CLIMB_TICKS = 200, GLIDE_TICKS = 400, THERMAL_TICKS = 300;
    /** Thermal flight: how high above the lava field it rises and how wide it circles. */
    static final double THERMAL_RISE = 8, THERMAL_RADIUS = 6, FLAP_SPEED = 0.3;

    public enum Phase { GLIDE, CLIMB, THERMAL }

    private final CreatureEntity c;
    private long nextBout = -1, retryAt;
    @Nullable private Phase phase;
    @Nullable private Vec3 target, centre;
    private int ticks, stuck;
    private double lastDist;
    private boolean glided, done;
    /** For tests: how many bouts were planned, and what the last plan found. */
    private int plans;
    private String lastPlan = "none";

    public GliderGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    /** A wild air-niche creature with a gliding part, awake and free. */
    public static boolean applies(CreatureEntity c) {
        WildMark m = c.wildMark();
        return c.isAlive() && m != null && m.context == Niche.Context.AIR && HerdRhythmGoal.livesFree(c) && c.has(Abilities.GLIDE)
                && c.getTarget() == null && !c.isAsleep() && !c.isInWater() && !c.isDowned() && !c.isPassenger() && !c.isLeashed()
                && !c.impress().active();
    }

    /** Ask for a bout now (tests, and a frightened glider). */
    public void boutNow() { nextBout = retryAt = 0; }

    @Nullable public Phase phase() { return phase; }

    /** For tests: what a bout from here would aim at. */
    public String probe() {
        ServerLevel level = (ServerLevel) c.level();
        BlockPos at = c.blockPosition();
        return "now=" + level.getGameTime() + " nextBout=" + nextBout + " retryAt=" + retryAt + " plans=" + plans + " lastPlan=" + lastPlan
                + " perchHere=" + SpawnProbe.isPerch(level, at, level.getBlockState(at.below())) + " landing=" + landing(level, at, null)
                + " perch=" + perch(level, at) + " at=" + at + " y=" + c.getY() + " below=" + level.getBlockState(at.below()) + " below2=" + level.getBlockState(at.below(2));
    }

    public static GliderGoal of(CreatureEntity c) {
        for (var w : c.goals().getAvailableGoals()) if (w.getGoal() instanceof GliderGoal g) return g;
        throw new IllegalStateException("No glider goal");
    }

    @Override
    public boolean canUse() {
        if (!applies(c) || !c.onGround()) return false;
        long now = c.level().getGameTime();
        if (now < retryAt) return false;
        if (nextBout < 0) nextBout = now + BOUT_MIN / 2 + c.getRandom().nextInt(BOUT_MAX - BOUT_MIN);
        boolean scared = frightened();
        if (now < nextBout && !(scared && now >= nextBout - (BOUT_MIN - SCARED_REST))) return false;
        if (plan(scared ? awayFromThreat() : null)) return true;
        retryAt = now + RETRY;
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        return !done && c.isAlive() && c.getTarget() == null && !c.isInWater();
    }

    /** Picks the bout: a thermal over lava, a glide from a perch, or a climb back up. */
    private boolean plan(@Nullable Vec3 away) {
        boolean ok = planBout(away);
        plans++;
        lastPlan = phase + "@" + c.level().getGameTime() + " from " + c.blockPosition() + (ok ? " to " + target : " found nowhere")
                + " ground=" + c.onGround();
        return ok;
    }

    private boolean planBout(@Nullable Vec3 away) {
        ServerLevel level = (ServerLevel) c.level();
        BlockPos at = c.blockPosition();
        if (level.dimension() == Level.NETHER && lavaBelow(level, at)) {
            phase = Phase.THERMAL;
            centre = c.position();
            return true;
        }
        if (SpawnProbe.isPerch(level, at, level.getBlockState(at.below()))) {
            target = landing(level, at, away);
            phase = Phase.GLIDE;
            return target != null;
        }
        target = perch(level, at);
        phase = Phase.CLIMB;
        return target != null;
    }

    @Override
    public void start() {
        ticks = 0;
        stuck = 0;
        lastDist = Double.MAX_VALUE;
        glided = done = false;
        c.getNavigation().stop();
        if (phase == Phase.GLIDE) c.glideTo(target);
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        ticks++;
        switch (phase) {
            case GLIDE -> {
                if (c.isGliding()) glided = true;
                if ((glided && !c.isGliding()) || ticks > GLIDE_TICKS || (!glided && ticks > 10)) done = true;
            }
            case CLIMB -> {
                if (flapTo(target) || ticks > CLIMB_TICKS) done = true;
            }
            case THERMAL -> {
                double a = ticks * (2 * Math.PI / 100.0);
                Vec3 p = centre.add(Math.cos(a) * THERMAL_RADIUS, THERMAL_RISE, Math.sin(a) * THERMAL_RADIUS);
                flap(p.subtract(c.position()));
                if (ticks > THERMAL_TICKS) { // ride over: glide down to a landing
                    c.setNoGravity(false);
                    target = landing((ServerLevel) c.level(), c.blockPosition(), null);
                    if (target == null) { done = true; return; }
                    phase = Phase.GLIDE;
                    ticks = 0;
                    c.glideTo(target);
                }
            }
        }
    }

    @Override
    public void stop() {
        c.setNoGravity(false);
        c.getNavigation().stop();
        phase = null;
        target = centre = null;
        nextBout = c.level().getGameTime() + BOUT_MIN + c.getRandom().nextInt(BOUT_MAX - BOUT_MIN + 1);
    }

    /** Flaps toward {@code to}, rising above it first; true once there (or stuck against something). */
    private boolean flapTo(Vec3 to) {
        Vec3 d = to.subtract(c.position());
        double dist = d.length();
        if (dist < 0.8) {
            c.setNoGravity(false);
            c.setDeltaMovement(Vec3.ZERO);
            return true;
        }
        stuck = dist > lastDist - 0.02 ? stuck + 1 : 0;
        lastDist = Math.min(lastDist, dist);
        if (stuck > 40) return true;
        // Come in from above, so the edge of the perch block doesn't catch it.
        flap(d.horizontalDistanceSqr() > 0.36 ? to.add(0, 1.2, 0).subtract(c.position()) : d);
        return false;
    }

    private void flap(Vec3 d) {
        c.setNoGravity(true);
        Vec3 v = d.lengthSqr() > FLAP_SPEED * FLAP_SPEED ? d.normalize().scale(FLAP_SPEED) : d;
        c.setDeltaMovement(v);
        c.hurtMarked = true;
        if (d.horizontalDistanceSqr() > 0.01) {
            c.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
            c.yBodyRot = c.getYRot();
        }
        if (ticks % 12 == 1) c.playSound(dev.primordia.neoforge.sound.PrimordiaSounds.WING_BEAT.get(), 0.6f, 1.3f);
    }

    /** A plant-eater with a player close by, or any glider just hurt. */
    private boolean frightened() {
        if (c.hurtTime > 0) return true;
        return c.isWildHerbivore() && c.level().getNearestPlayer(c.getX(), c.getY(), c.getZ(), SCARE_RANGE,
                EntitySelector.NO_CREATIVE_OR_SPECTATOR) != null;
    }

    @Nullable
    private Vec3 awayFromThreat() {
        var p = c.level().getNearestPlayer(c.getX(), c.getY(), c.getZ(), SCARE_RANGE, EntitySelector.NO_CREATIVE_OR_SPECTATOR);
        return p == null ? null : c.position().subtract(p.position()).multiply(1, 0, 1);
    }

    /** A spot to land {@value #GLIDE_MIN}–{@value #GLIDE_MAX} blocks out, at least 3 blocks lower, in open view. */
    @Nullable
    Vec3 landing(ServerLevel level, BlockPos from, @Nullable Vec3 away) {
        var r = c.getRandom();
        for (int i = 0; i < 16; i++) {
            double ang = r.nextDouble() * Math.PI * 2;
            Vec3 dir = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            if (away != null && away.lengthSqr() > 0 && dir.dot(away) <= 0) continue;
            double f = r.nextDouble(), dist = GLIDE_MIN + f * f * (GLIDE_MAX - GLIDE_MIN); // mostly short hops
            int x = from.getX() + (int) Math.round(dir.x * dist), z = from.getZ() + (int) Math.round(dir.z * dist);
            for (int y = from.getY() - 3; y >= from.getY() - GLIDE_MAX; y--) {
                BlockPos p = new BlockPos(x, y, z);
                if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getFluidState(p).isEmpty()) break;
                if (standable(level, p)) {
                    Vec3 to = Vec3.atBottomCenterOf(p);
                    if (clear(level, c.getEyePosition(), to.add(0, 0.5, 0))) return to;
                    break;
                }
            }
        }
        return null;
    }

    /** The nearest perch up to {@value #CLIMB_RANGE} blocks around and 2–{@value #CLIMB_HIGH} above, in open view. */
    @Nullable
    Vec3 perch(ServerLevel level, BlockPos from) {
        Vec3 best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -CLIMB_RANGE; dx <= CLIMB_RANGE; dx++) {
            for (int dz = -CLIMB_RANGE; dz <= CLIMB_RANGE; dz++) {
                double flat = dx * dx + dz * dz;
                if (flat > CLIMB_RANGE * CLIMB_RANGE || flat >= bestD) continue;
                for (int y = from.getY() + CLIMB_HIGH; y >= from.getY() + 2; y--) {
                    BlockPos p = new BlockPos(from.getX() + dx, y, from.getZ() + dz);
                    if (!standable(level, p)) continue;
                    BlockState under = level.getBlockState(p.below());
                    if (!under.is(BlockTags.LEAVES) && !SpawnProbe.isPerch(level, p, under)) break;
                    Vec3 to = Vec3.atBottomCenterOf(p);
                    if (clear(level, c.getEyePosition(), to.add(0, 0.5, 0))) {
                        best = to;
                        bestD = flat;
                    }
                    break;
                }
            }
        }
        return best;
    }

    private static boolean standable(ServerLevel level, BlockPos p) {
        BlockPos below = p.below();
        BlockState ground = level.getBlockState(below);
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                && (ground.isFaceSturdy(level, below, Direction.UP) || ground.is(BlockTags.LEAVES))
                && level.getFluidState(below).isEmpty();
    }

    private boolean clear(ServerLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() == HitResult.Type.MISS;
    }

    /** Lava within 8 blocks around and 16 below: a field the heat rises from. */
    static boolean lavaBelow(ServerLevel level, BlockPos at) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -8; dx <= 8; dx += 2)
            for (int dz = -8; dz <= 8; dz += 2)
                for (int dy = 0; dy >= -16; dy--)
                    if (level.getFluidState(p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz)).is(FluidTags.LAVA)) return true;
        return false;
    }
}

package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.wild.DeepLife;
import dev.primordia.core.wild.DeepLife.Way;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.DeepLives;
import dev.primordia.neoforge.wild.FoodChains;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Life under the roof of a cave (rules in {@link DeepLife}). A dropper climbs up and hangs there until something walks under
 * it: grit falls, and then it does. A roof glider hangs too, and every half minute or so glides down across its hall and flaps up again
 * somewhere else. Fights come first: either lets go of the roof for one.
 */
public final class RoofGoal extends Goal {
    public enum Phase { RISE, HANG, DROP, GLIDE }

    private static final double CLIMB = 0.18, FLAP = 0.3;
    private static final int RISE_TICKS = 200, DROP_TICKS = 60, GLIDE_TICKS = 300;

    private final CreatureEntity c;
    @Nullable private Phase phase;
    @Nullable private Vec3 spot;
    @Nullable private LivingEntity under;
    private long restsTill;
    private int ticks, stuck;
    private boolean struck;

    public RoofGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Nullable public Phase phase() { return phase; }

    @Nullable
    public static RoofGoal of(CreatureEntity c) {
        for (var w : c.goals().getAvailableGoals()) if (w.getGoal() instanceof RoofGoal g) return g;
        return null;
    }

    /** Whether the goal has it off the ground. */
    public static boolean busy(CreatureEntity c) {
        RoofGoal g = of(c);
        return g != null && g.phase != null;
    }

    /** It has hung there long enough (tests). */
    public void hungLong() { ticks = DeepLife.HANGS; }

    /** What it is about, for tests. */
    public String describe() { return phase + " for " + ticks + " at " + c.position() + (spot == null ? "" : " by " + spot); }

    private Way way() { return DeepLives.way(c); }

    private boolean applies() {
        return DeepLife.hangs(way()) && c.isAlive() && c.getTarget() == null && !c.isDowned() && !c.isPassenger() && !c.isLeashed() && !c.isNoAi()
                && !c.impress().active() && !c.isInWater();
    }

    @Override
    public boolean canUse() {
        if (!applies() || !c.onGround() || c.level().getGameTime() < restsTill) return false;
        spot = roof((ServerLevel) c.level());
        if (spot == null) restsTill = c.level().getGameTime() + DeepLife.RESTS;
        return spot != null;
    }

    @Override
    public boolean canContinueToUse() { return phase != null && (applies() || phase == Phase.DROP && c.isAlive()); }

    @Override
    public void start() {
        c.getNavigation().stop();
        go(Phase.RISE);
        // One that has just come into the world was up there all along.
        if (c.tickCount < 100) c.moveTo(spot.x, spot.y, spot.z, c.getYRot(), 0);
    }

    @Override
    public void stop() {
        go(null);
        restsTill = c.level().getGameTime() + DeepLife.RESTS;
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    private void go(@Nullable Phase to) {
        phase = to;
        ticks = stuck = 0;
        struck = false;
        c.setHanging(to == Phase.HANG);
        c.setNoGravity(to == Phase.HANG || to == Phase.RISE);
    }

    @Override
    public void tick() {
        if (phase == null) return; // done; goals are only asked whether they go on every other tick
        ticks++;
        c.fallDistance = 0;
        ServerLevel level = (ServerLevel) c.level();
        switch (phase) {
            case RISE -> rise();
            case HANG -> {
                c.setDeltaMovement(Vec3.ZERO);
                BlockPos over = BlockPos.containing(c.getX(), c.getBoundingBox().maxY + 0.3, c.getZ());
                if (!holds(level, over)) go(Phase.DROP); // what it held on to is gone
                else if (way() == Way.DROP) wait(level, over);
                else if (ticks >= DeepLife.HANGS || c.hurtTime > 0) glide(level);
            }
            case DROP -> drop();
            case GLIDE -> {
                if (ticks > 5 && !c.isGliding() || ticks > GLIDE_TICKS) {
                    go(null);
                    restsTill = c.level().getGameTime() + DeepLife.LANDED;
                }
            }
        }
    }

    private void rise() {
        Vec3 d = spot.subtract(c.position());
        double dist = d.length();
        if (dist < 0.35) {
            c.setPos(spot);
            c.setDeltaMovement(Vec3.ZERO);
            go(Phase.HANG);
            return;
        }
        boolean wings = c.has(Abilities.GLIDE);
        c.setDeltaMovement(d.normalize().scale(Math.min(dist, wings ? FLAP : CLIMB)));
        c.hurtMarked = true;
        if (wings && ticks % 12 == 1) c.playSound(dev.primordia.neoforge.sound.PrimordiaSounds.WING_BEAT.get(), 0.5f, 1.4f);
        if (c.horizontalCollision || c.verticalCollision) stuck++;
        if (stuck > 30 || ticks > RISE_TICKS) go(null);
    }

    /** Watches what goes by under it. Grit falls first. */
    private void wait(ServerLevel level, BlockPos over) {
        if (under == null) {
            if (ticks % 3 != 0) return;
            under = below(level);
            if (under == null) return;
            ticks = 0;
            level.playSound(null, over, SoundEvents.GRAVEL_HIT, SoundSource.HOSTILE, 1, 0.8f);
        }
        if (ticks % 2 == 0) level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, level.getBlockState(over)), c.getX(), c.getY(), c.getZ(), 4, 0.3, 0.1, 0.3, 0);
        if (ticks >= DeepLife.GRIT) go(Phase.DROP);
    }

    private void drop() {
        if (ticks == 1) c.setDeltaMovement(0, -0.7, 0);
        if (!struck && under != null && under.isAlive() && c.getBoundingBox().inflate(0.4, 0.3, 0.4).intersects(under.getBoundingBox())) {
            struck = true;
            c.doHurtTarget(under);
        }
        if (!c.onGround() && ticks < DROP_TICKS) return;
        LivingEntity prey = under;
        under = null;
        go(null);
        if (prey == null || !prey.isAlive()) return;
        if (prey instanceof net.minecraft.world.entity.player.Player || !(prey instanceof CreatureEntity)) c.setTarget(prey);
        else FoodChains.pounce(c, prey);
    }

    /** Somebody right under it that it would take. */
    @Nullable
    private LivingEntity below(ServerLevel level) {
        AABB b = c.getBoundingBox();
        AABB box = new AABB(b.minX, b.minY - DeepLife.ROOM_MOST, b.minZ, b.maxX, b.minY, b.maxZ).inflate(DeepLife.UNDER - c.getBbWidth() / 2, 0, DeepLife.UNDER - c.getBbWidth() / 2);
        LivingEntity best = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != c && e.isAlive()
                && (e instanceof net.minecraft.world.entity.player.Player p ? c.wantsAsPrey(p) : FoodChains.hungry(c) && FoodChains.takes(c, e)))) {
            if (level.clip(new ClipContext(c.position(), e.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c)).getType() != HitResult.Type.MISS) continue;
            if (best == null || e.getY() > best.getY()) best = e;
        }
        return best;
    }

    private void glide(ServerLevel level) {
        Vec3 to = GliderGoal.of(c).landing(level, c.blockPosition(), null);
        if (to == null) {
            ticks = DeepLife.HANGS / 2; // nowhere now: it hangs on a while
            return;
        }
        go(Phase.GLIDE);
        c.glideTo(to);
        c.setDeltaMovement(c.getDeltaMovement().multiply(1, 0, 1)); // off the roof, not into it
    }

    private static boolean holds(ServerLevel level, BlockPos p) { return level.getBlockState(p).isFaceSturdy(level, p, Direction.DOWN); }

    /** Where it would hang: right under the roof, with room below and a clear way up. */
    @Nullable
    private Vec3 roof(ServerLevel level) {
        BlockPos at = c.blockPosition();
        int r = DeepLife.ROOF_WITHIN;
        for (int i = 0; i < 24; i++) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(at.getX() + c.getRandom().nextInt(2 * r + 1) - r, at.getY() + 1, at.getZ() + c.getRandom().nextInt(2 * r + 1) - r);
            if (!level.isLoaded(p) || !level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
            int up = 0;
            while (up <= DeepLife.ROOM_MOST && level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
                p.move(Direction.UP);
                up++;
            }
            if (up > DeepLife.ROOM_MOST || up < DeepLife.ROOM + Math.ceil(c.getBbHeight()) || !holds(level, p)) continue;
            Vec3 to = new Vec3(p.getX() + 0.5, p.getY() - c.getBbHeight() - 0.02, p.getZ() + 0.5);
            if (!level.noCollision(c, c.getDimensions(c.getPose()).makeBoundingBox(to).deflate(0.05))) continue;
            if (level.clip(new ClipContext(c.getEyePosition(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, c)).getType() == HitResult.Type.MISS) return to;
        }
        return null;
    }
}

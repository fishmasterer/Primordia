package dev.primordia.neoforge.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Ground navigation that suits big bodies. Vanilla counts a path node as reached only within about half the body's
 * width, and never takes a straight line past nodes, so a wide creature turns at every node, circles corners and
 * scrapes walls. This one:
 * <ul>
 *   <li>counts a node as reached from further away the wider the body ({@link #reach});</li>
 *   <li>skips ahead along the path, up to {@link #LOOK_AHEAD} nodes, when the whole body can walk there in a straight
 *       line on level ground: nothing in the way, solid ground under every step, nothing it avoids ({@link #clear}).</li>
 * </ul>
 * One that its creature swapped for another (it lives in the water now) hands on whatever it is asked: many goals, vanilla's
 * among them, keep the navigation they were made with, and would steer by one that no longer moves anybody.
 *
 * <p>Small bodies (one block wide or less) behave exactly as vanilla. Pattern from Alex's Mobs' wide ground navigator
 * (written fresh here).
 */
public class WideGroundNavigation extends GroundPathNavigation {
    /** Times as far as usual that a stuck boss looks for a way ({@link BossUnstick}). */
    private static final float FURTHER = 2.5f;

    private float range = 1;

    void lookFurther(boolean on) {
        float to = on ? FURTHER : 1;
        if (range == to) return;
        range = to;
        setMaxVisitedNodesMultiplier(to);
    }

    @Override
    protected net.minecraft.world.level.pathfinder.Path createPath(java.util.Set<net.minecraft.core.BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy, float followRange) {
        return super.createPath(targets, regionOffset, offsetUpward, accuracy, followRange * range);
    }

    /** Bodies wider than this get the wide-body rules. */
    static final float WIDE = 1.0f;
    /** How many nodes ahead a straight line is tried. */
    static final int LOOK_AHEAD = 4;
    /** Spacing of the body checks along a straight line. */
    static final double SWEEP_STEP = 0.5;

    public WideGroundNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    /** The navigation that moves the creature now, if it isn't this one; else null. */
    private PathNavigation successor() {
        PathNavigation now = mob instanceof CreatureEntity c ? c.ownNavigation() : null;
        return now == this ? null : now;
    }

    @Override
    public Path createPath(BlockPos pos, int accuracy) {
        PathNavigation now = successor();
        return now == null ? super.createPath(pos, accuracy) : now.createPath(pos, accuracy);
    }

    @Override
    public Path createPath(Entity entity, int accuracy) {
        PathNavigation now = successor();
        return now == null ? super.createPath(entity, accuracy) : now.createPath(entity, accuracy);
    }

    @Override
    public boolean moveTo(@Nullable Path path, double speed) {
        PathNavigation now = successor();
        return now == null ? super.moveTo(path, speed) : now.moveTo(path, speed);
    }

    @Override
    public void setSpeedModifier(double speed) {
        PathNavigation now = successor();
        if (now == null) super.setSpeedModifier(speed);
        else now.setSpeedModifier(speed);
    }

    @Override
    public boolean isDone() {
        PathNavigation now = successor();
        return now == null ? super.isDone() : now.isDone();
    }

    @Override
    public void stop() {
        PathNavigation now = successor();
        if (now == null) super.stop();
        else now.stop();
    }

    /** How close counts as at a node for a body {@code width} wide: vanilla's, widened to three quarters of the body. */
    public static double reach(float width) {
        double vanilla = width > 0.75f ? width / 2.0f : 0.75f - width / 2.0f;
        return width > WIDE ? Math.max(vanilla, width * 0.75) : vanilla;
    }

    @Override
    protected void followThePath() {
        super.followThePath();
        Path p = this.path;
        float width = mob.getBbWidth();
        if (p == null || p.isDone() || width <= WIDE) return;
        // Reached from further away, as wide as the body.
        Vec3 next = p.getNextEntityPos(mob);
        double r = reach(width);
        if (Math.abs(mob.getX() - next.x) <= r && Math.abs(mob.getZ() - next.z) <= r && Math.abs(mob.getY() - next.y) < 1.0) {
            p.advance();
            if (p.isDone()) return;
        }
        // A straight line past the nodes in between, furthest first.
        int from = p.getNextNodeIndex();
        for (int i = Math.min(from + LOOK_AHEAD, p.getNodeCount() - 1); i > from; i--) {
            Vec3 to = p.getEntityPosAtNode(mob, i);
            if (Math.abs(to.y - mob.getY()) < 0.5 && clear(mob, mob.position(), to)) {
                p.setNextNodeIndex(i);
                return;
            }
        }
    }

    /**
     * Whether the mob's whole body can walk straight from {@code from} to {@code to} on level ground: no block in the
     * way, solid ground under it at every step (no gap to fall into) and no block it avoids (fire, cactus, water).
     */
    public static boolean clear(Mob mob, Vec3 from, Vec3 to) {
        return blocker(mob, from, to) == null;
    }

    /** What stops the straight line from {@code from} to {@code to}, or null if it is clear (for tests and debugging). */
    public static String blocker(Mob mob, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double len = d.horizontalDistance();
        if (len < 1e-3) return null;
        AABB box = mob.getBoundingBox();
        int steps = (int) Math.ceil(len / SWEEP_STEP);
        for (int s = 1; s <= steps; s++) {
            double t = s / (double) steps;
            AABB at = box.move(from.x + d.x * t - mob.getX(), from.y - mob.getY(), from.z + d.z * t - mob.getZ());
            if (!mob.level().noCollision(mob, at)) return "blocked at step " + s + " " + at;
            if (mob.level().noCollision(mob, new AABB(at.minX, at.minY - 0.6, at.minZ, at.maxX, at.minY, at.maxZ)))
                return "no ground at step " + s + " " + at;
            BlockPos under = BlockPos.containing(from.x + d.x * t, from.y, from.z + d.z * t);
            if (mob instanceof CreatureEntity c && !Unstick.safe(c, under)) return "avoided block at " + under.toShortString();
        }
        return null;
    }
}

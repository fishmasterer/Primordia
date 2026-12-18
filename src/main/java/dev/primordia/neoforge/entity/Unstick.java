package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.StuckLadder;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * The pathing recovery service every owned creature, tribe member and worker goes through (pets, pack, tribe,
 * builders, gatherers, guards). When a creature wants to go somewhere and isn't getting there, a
 * {@link StuckLadder} picks ever stronger fixes: aim past the next path node, climb out of a pit
 * (0.16.4 playtest: "my tribe members get stuck in a hole"), hop aside off a snag, find a new path, land further
 * along its path on ground its body fits, and finally give up and rest. Making progress again resets the ladder.
 */
final class Unstick {
    /** Moving less than this between checks counts as standing still. */
    static final double MOVED = 0.25;
    /** A walkable area this small (in standing spots) or no wider than this is a pit. */
    static final int MAX_POCKET = 30, POCKET_REACH = 5;
    /** How far out and up a creature looks for ground to climb onto. */
    static final int EXIT_REACH = 5, CLIMB = 5;
    /** The longest drop a creature walks off on its own. */
    static final int MAX_DROP = 3;
    /** How many path nodes ahead a recovery teleport aims. */
    static final int TELEPORT_NODES = 4;
    /** Sideways and upward push of a hop aside. */
    static final double HOP_SIDE = 0.3, HOP_UP = 0.42;

    private final StuckLadder ladder = new StuckLadder();
    private Vec3 last;
    private int lastNode = -1;

    /** Whether the creature gave up on its current trip (it is resting before it tries again). */
    boolean gaveUp() {
        return ladder.resting();
    }

    void tick(CreatureEntity c) {
        if (!Ticks.every(c, StuckLadder.CHECK_TICKS) || !(c.level() instanceof ServerLevel level)) return;
        Vec3 now = c.position();
        Path path = c.getNavigation().getPath();
        int node = path == null ? -1 : path.getNextNodeIndex();
        boolean moved = last == null || now.subtract(last).horizontalDistance() > MOVED || Math.abs(now.y - last.y) > 0.5
                || (node > lastNode && lastNode >= 0);
        last = now;
        lastNode = node;
        BlockPos goal = goal(c);
        boolean held = c.isPassenger() || c.isLeashed() || c.isOrderedToSit() || c.isDowned() || c.isInWaterOrBubble()
                || c.combat().busy();
        if (goal == null || held) {
            ladder.check(0, 0, true);
            showGaveUp(c);
            return;
        }
        double distance = now.distanceTo(Vec3.atBottomCenterOf(goal));
        switch (ladder.check(goal.asLong(), distance, moved)) {
            case NONE -> {}
            case SKIP_NODE -> {
                if (path != null && path.getNextNodeIndex() < path.getNodeCount() - 1) {
                    path.advance();
                    lastNode = path.getNextNodeIndex(); // our own skip is not progress: don't let it reset the ladder
                }
            }
            case PIT_CHECK -> {
                if (c.onGround() && climbOut(level, c, goal)) ladder.escaped();
            }
            case HOP_ASIDE -> hopAside(c, path, goal);
            case REPATH -> c.getNavigation().recomputePath();
            case TELEPORT -> {
                if (c.getTarget() == null && skipAhead(level, c, path, goal)) ladder.escaped();
            }
            case GIVE_UP -> c.getNavigation().stop();
        }
        showGaveUp(c);
    }

    /** Shows "can't reach" over its head while it rests after giving up, and takes it down once it tries again. */
    private void showGaveUp(CreatureEntity c) {
        var reason = dev.primordia.core.companion.StatusBoard.Reason.CANT_REACH;
        if (gaveUp() != c.hasStatus(reason)) {
            if (gaveUp()) c.setStatus(reason);
            else c.clearStatus(reason);
        }
    }

    /** If every spot it can walk to fits in a small pocket, puts it on the open ground nearest its goal. */
    static boolean climbOut(ServerLevel level, CreatureEntity c, BlockPos goal) {
        Set<BlockPos> pocket = pocket(level, c, c.blockPosition());
        if (pocket == null) return false; // it could walk away: the way is just blocked, not a pit
        BlockPos out = exit(level, c, pocket, goal);
        if (out == null) return false;
        move(level, c, out);
        return true;
    }

    /** A small hop to one side of the way it is heading, alternating sides, to come off a snag. */
    void hopAside(CreatureEntity c, Path path, BlockPos goal) {
        Vec3 to = path != null && !path.isDone() ? Vec3.atBottomCenterOf(path.getNextNodePos()) : Vec3.atBottomCenterOf(goal);
        Vec3 heading = to.subtract(c.position()).multiply(1, 0, 1);
        if (heading.lengthSqr() < 1e-4) heading = Vec3.directionFromRotation(0, c.getYRot());
        heading = heading.normalize();
        double s = ladder.hopLeft() ? 1 : -1;
        Vec3 side = new Vec3(-heading.z * s, 0, heading.x * s);
        c.setDeltaMovement(side.x * HOP_SIDE + heading.x * 0.1, c.onGround() ? HOP_UP : c.getDeltaMovement().y, side.z * HOP_SIDE + heading.z * 0.1);
        c.hasImpulse = true;
    }

    /** Lands it a few nodes further along its path (or near its goal) where its whole body fits. */
    static boolean skipAhead(ServerLevel level, CreatureEntity c, Path path, BlockPos goal) {
        BlockPos aim = goal;
        if (path != null && path.getNodeCount() > 0) {
            int i = Math.min(path.getNextNodeIndex() + TELEPORT_NODES, path.getNodeCount() - 1);
            aim = path.getNodePos(i);
        }
        BlockPos at = landing(level, c, aim, 0);
        if (at == null && !aim.equals(goal)) at = landing(level, c, goal, 0);
        if (at == null) return false;
        move(level, c, at);
        return true;
    }

    /** Puts it at {@code at} with a puff at both ends, and drops its path so its goal paths again from there. */
    static void move(ServerLevel level, CreatureEntity c, BlockPos at) {
        level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.3, c.getZ(), 8, 0.3, 0.2, 0.3, 0.02);
        c.getNavigation().stop();
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, c.getYRot(), c.getXRot());
        level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.3, c.getZ(), 8, 0.3, 0.2, 0.3, 0.02);
    }

    /** Where the creature's current path is meant to end, if that is still some way off. */
    static BlockPos goal(CreatureEntity c) {
        Path p = c.getNavigation().getPath();
        if (p == null) return null;
        BlockPos t = p.getTarget();
        return c.position().distanceTo(Vec3.atBottomCenterOf(t)) > 2.5 ? t : null;
    }

    /**
     * Every standing spot the creature can walk or hop to from {@code start}, or null if that reaches more than
     * {@link #MAX_POCKET} spots or further than {@link #POCKET_REACH} blocks (it is not trapped).
     */
    static Set<BlockPos> pocket(ServerLevel level, CreatureEntity c, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            if (Math.abs(at.getX() - start.getX()) > POCKET_REACH || Math.abs(at.getZ() - start.getZ()) > POCKET_REACH) return null;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos next = step(level, c, at, at.relative(d));
                if (next != null && seen.add(next)) {
                    if (seen.size() > MAX_POCKET) return null;
                    queue.add(next);
                }
            }
        }
        return seen;
    }

    /** Where the creature ends up walking from {@code from} into the column at {@code side}: a hop up, level, or a short drop. */
    static BlockPos step(ServerLevel level, CreatureEntity c, BlockPos from, BlockPos side) {
        if (!fits(level, c, side)) {
            BlockPos up = side.above();
            return fits(level, c, up) && fits(level, c, from.above()) && supported(level, c, up) ? up : null;
        }
        for (int drop = 0; drop <= MAX_DROP; drop++) {
            BlockPos at = side.below(drop);
            if (drop > 0 && !fits(level, c, at)) return null;
            if (supported(level, c, at)) return at;
        }
        return null; // a cliff
    }

    /** The open ground just outside the pocket that lies closest to where the creature was going. */
    static BlockPos exit(ServerLevel level, CreatureEntity c, Set<BlockPos> pocket, BlockPos goal) {
        BlockPos from = c.blockPosition();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-EXIT_REACH, -1, -EXIT_REACH), from.offset(EXIT_REACH, CLIMB, EXIT_REACH))) {
            if (pocket.contains(p) || !fits(level, c, p) || !supported(level, c, p) || !safe(c, p)) continue;
            double d = p.distSqr(goal);
            if (d < bestD) {
                bestD = d;
                best = p.immutable();
            }
        }
        return best;
    }

    /** How far around a teleport target a creature looks for room to land. */
    static final int LAND_REACH = 4, LAND_RISE = 2;

    /**
     * Where a creature teleporting to {@code around} can land: a spot its whole hitbox fits in, with solid ground
     * under it and nothing it would avoid walking into, at least {@code minDist} blocks off the target column and
     * as close to it as possible (a little random, so a pack doesn't land in one heap). Null if there is no room.
     * Minecraft's own follow-teleport checks the box from the creature's old spot and lands it up to half a block
     * off, so wide creatures landed with their bodies in walls and suffocated (0.17 playtest).
     */
    static BlockPos landing(ServerLevel level, CreatureEntity c, BlockPos around, int minDist) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(around.offset(-LAND_REACH, -LAND_RISE, -LAND_REACH), around.offset(LAND_REACH, LAND_RISE, LAND_REACH))) {
            if (Math.max(Math.abs(p.getX() - around.getX()), Math.abs(p.getZ() - around.getZ())) < minDist) continue;
            double d = p.distSqr(around) + c.getRandom().nextDouble() * 2;
            if (d >= bestD || !fits(level, c, p) || !supported(level, c, p) || !safe(c, p)) continue;
            bestD = d;
            best = p.immutable();
        }
        return best;
    }

    /** The creature's hitbox standing at the bottom centre of {@code pos}. */
    static AABB boxAt(CreatureEntity c, BlockPos pos) {
        return c.getBoundingBox().move(pos.getX() + 0.5 - c.getX(), pos.getY() - c.getY(), pos.getZ() + 0.5 - c.getZ());
    }

    static boolean fits(ServerLevel level, CreatureEntity c, BlockPos pos) {
        return level.noCollision(c, boxAt(c, pos));
    }

    /** Something solid under its feet. */
    static boolean supported(ServerLevel level, CreatureEntity c, BlockPos pos) {
        AABB box = boxAt(c, pos);
        return !level.noCollision(c, new AABB(box.minX, box.minY - 0.2, box.minZ, box.maxX, box.minY, box.maxZ));
    }

    /** Not water, lava, fire, cactus or anything else the creature's pathfinding avoids. */
    static boolean safe(CreatureEntity c, BlockPos pos) {
        PathType t = WalkNodeEvaluator.getPathTypeStatic(c, pos);
        return t == PathType.WALKABLE || t == PathType.OPEN || c.getPathfindingMalus(t) == 0;
    }
}

package dev.primordia.neoforge.entity;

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
 * Owned creatures climb out of pits they fall into (0.16.4 playtest: "my tribe members get stuck in a hole").
 * Minecraft's pathfinder only climbs one block at a time, so a creature at the bottom of a hole two or more blocks
 * deep stands still forever, still "walking" towards its job, its chief or its owner. When an owned creature has
 * wanted to go somewhere for a few seconds without moving, and every spot it can walk to from where it stands fits
 * in a small pocket, it scrambles out onto the nearest open ground towards where it was going.
 */
final class Unstick {
    /** Checked once a second; stuck after this many checks in a row without moving. */
    static final int CHECK_EVERY = 20, STUCK_CHECKS = 3;
    /** Less than this far in a second counts as not moving. */
    static final double MOVED = 0.3;
    /** A walkable area this small (in standing spots) or no wider than this is a pit. */
    static final int MAX_POCKET = 30, POCKET_REACH = 5;
    /** How far out and up a creature looks for ground to climb onto. */
    static final int EXIT_REACH = 5, CLIMB = 5;
    /** The longest drop a creature walks off on its own. */
    static final int MAX_DROP = 3;

    private Vec3 last;
    private int stuck;

    void tick(CreatureEntity c) {
        if (c.tickCount % CHECK_EVERY != 0 || !(c.level() instanceof ServerLevel level)) return;
        Vec3 now = c.position();
        boolean moved = last == null || now.subtract(last).horizontalDistance() > MOVED || Math.abs(now.y - last.y) > 0.5;
        last = now;
        BlockPos goal = goal(c);
        if (moved || goal == null || !c.onGround() || c.isInWaterOrBubble() || c.isPassenger() || c.isLeashed()
                || c.isOrderedToSit() || c.isDowned()) {
            stuck = 0;
            return;
        }
        if (++stuck < STUCK_CHECKS) return;
        stuck = 0;
        Set<BlockPos> pocket = pocket(level, c, c.blockPosition());
        if (pocket == null) return; // it could walk away: the way is just blocked, not a pit
        BlockPos out = exit(level, c, pocket, goal);
        if (out == null) return;
        level.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 0.3, c.getZ(), 8, 0.3, 0.2, 0.3, 0.02);
        c.getNavigation().stop(); // the goal paths again from the new spot
        c.moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5, c.getYRot(), c.getXRot());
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

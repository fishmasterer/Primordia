package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.StuckLadder;
import dev.primordia.core.companion.StuckLadder.Step;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The pathing recovery service every owned creature, tribe member and worker goes through (pets, pack, tribe,
 * builders, gatherers, guards). When a creature wants to go somewhere and isn't getting there, a
 * {@link StuckLadder} picks ever stronger fixes: aim past the next path node, climb out of a pit
 * (0.16.4 playtest: "my tribe members get stuck in a hole"), hop aside off a snag, find a new path, land further
 * along its path on ground its body fits, and finally give up and rest. Making progress again resets the ladder.
 */
public final class Unstick {
    /** Moving less than this between checks counts as standing still. */
    static final double MOVED = 0.25;
    /** A walkable area this small (in standing spots) or no wider than this is a pit. */
    static final int MAX_POCKET = 30, POCKET_REACH = 5;
    /**
     * A hole can be larger than a pocket: a trench along a terrace, a sunken square (28 Dec playtest: a dozen citizens in one beside
     * their Totem). This many spots, or this far, and it is open land.
     */
    static final int MAX_HOLE = 160, HOLE_REACH = 14;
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
        tick(c, false);
    }

    /** {@code pitOnly}: for a city's folk, raiders among them, who get help out of a hole and none past a wall. */
    void tick(CreatureEntity c, boolean pitOnly) {
        if (!Ticks.every(c, StuckLadder.CHECK_TICKS) || !(c.level() instanceof ServerLevel level)) return;
        if (c.isDeadOrDying()) return; // it lies there, and isn't stuck on the way it was going
        // A party on the roads is helped along as one, and never while anybody sees one of them: here its lord would be put out of a pit alone.
        if (c.armyFlag() != 0 && dev.primordia.neoforge.civ.war.Roamers.marches(c)) return;
        Vec3 now = c.position();
        Path path = c.getNavigation().getPath();
        int node = path == null ? -1 : path.getNextNodeIndex();
        boolean advanced = node > lastNode && lastNode >= 0;
        boolean moved = last == null || now.subtract(last).horizontalDistance() > MOVED || Math.abs(now.y - last.y) > 0.5 || advanced;
        last = now;
        lastNode = node;
        BlockPos goal = goal(c);
        boolean held = c.isPassenger() || c.isLeashed() || c.isOrderedToSit() || c.isDowned() || c.isInWaterOrBubble()
                || c.combat().busy();
        if (goal == null || held) {
            ladder.check(0, 0, true);
            if (!pitOnly) showGaveUp(c);
            return;
        }
        double distance = now.distanceTo(Vec3.atBottomCenterOf(goal));
        // Walked to the end of a path that stops short of an unreachable goal (inside a building, up on a roof):
        // the goal is out of reach, not the creature stuck. Only a pit gets help; it is never teleported at the goal.
        boolean endOfPartialPath = path != null && path.isDone() && !path.canReach();
        Step step = ladder.check(goal.asLong(), distance, moved, advanced);
        if (endOfPartialPath && step != Step.PIT_CHECK && step != Step.GIVE_UP) step = Step.NONE;
        if (pitOnly) {
            if (step == Step.PIT_CHECK && c.onGround() && climbOut(level, c, goal)) ladder.escaped();
            return;
        }
        // One of a party that snags in a city's gateway hops off it or finds another way, and is never put anywhere: its party doesn't wait for ever (Roamers).
        boolean afoot = c.armyFlag() != 0 && dev.primordia.neoforge.civ.war.Roamers.atGate(c);
        switch (step) {
            case NONE -> {}
            case SKIP_NODE -> {
                if (path != null && path.getNextNodeIndex() < path.getNodeCount() - 1) {
                    path.advance();
                    lastNode = path.getNextNodeIndex(); // our own skip is not progress: don't let it reset the ladder
                }
            }
            case PIT_CHECK -> {
                if (!afoot && c.onGround() && climbOut(level, c, goal)) ladder.escaped();
            }
            case HOP_ASIDE -> hopAside(c, path, goal);
            case REPATH -> c.getNavigation().recomputePath();
            case TELEPORT -> {
                if (!afoot && c.getTarget() == null && skipAhead(level, c, path, goal)) ladder.escaped();
            }
            case GIVE_UP -> c.getNavigation().stop();
        }
        showGaveUp(c);
    }

    /**
     * Shows "can't reach" over its head while it rests after giving up, and takes it down once it tries again. Only over a
     * player's own: nobody can do anything about where another city's folk are going.
     */
    private void showGaveUp(CreatureEntity c) {
        var reason = dev.primordia.core.companion.StatusBoard.Reason.CANT_REACH;
        boolean show = gaveUp() && c.isTame();
        if (show != c.hasStatus(reason)) {
            if (show) c.setStatus(reason);
            else c.clearStatus(reason);
        }
    }

    /** If every spot it can walk to fits in a small pocket, puts it on the open ground nearest its goal. */
    static boolean climbOut(ServerLevel level, CreatureEntity c, BlockPos goal) {
        Set<BlockPos> pocket = pocket(level, c, c.blockPosition());
        BlockPos out = pocket == null ? rim(level, c, goal) : exit(level, c, pocket, goal);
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
        // Never higher than the path itself: a rescue lands on the street, not on the building beside it.
        BlockPos at = landing(level, c, aim, 0, true, aim.getY() + 1);
        if (at == null && !aim.equals(goal)) at = landing(level, c, goal, 0, true, goal.getY() + 1);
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
        return pocket(level, c, start, MAX_POCKET, POCKET_REACH);
    }

    private static Set<BlockPos> pocket(ServerLevel level, CreatureEntity c, BlockPos start, int most, int reach) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            if (Math.abs(at.getX() - start.getX()) > reach || Math.abs(at.getZ() - start.getZ()) > reach) return null;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos next = step(level, c, at, at.relative(d));
                if (next != null && seen.add(next)) {
                    if (seen.size() > most) return null;
                    queue.add(next);
                }
            }
        }
        return seen;
    }

    /**
     * The ground round a hole too large for a pocket, nearest the goal; null if it isn't in one. Only ground two or more up and
     * right beside the hole's floor counts, so a pen, a yard or a room is none: over their walls is no open ground.
     */
    static BlockPos rim(ServerLevel level, CreatureEntity c, BlockPos goal) {
        Set<BlockPos> hole = pocket(level, c, c.blockPosition(), MAX_HOLE, HOLE_REACH);
        if (hole == null) return null; // it could walk away: the way is just blocked
        Set<BlockPos> spots = new HashSet<>();
        for (BlockPos p : hole) for (Direction d : Direction.Plane.HORIZONTAL) for (int up = 2; up <= CLIMB; up++) {
            BlockPos at = p.relative(d).above(up);
            if (!fits(level, c, at) || !supported(level, c, at)) continue;
            if (safe(c, at) && !hole.contains(at)) spots.add(at);
            break;
        }
        List<BlockPos> best = new ArrayList<>(spots);
        best.sort(Comparator.comparingDouble(p -> p.distSqr(goal)));
        return firstOpen(level, c, best);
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

    /**
     * The open ground just outside the pocket that lies closest to where the creature was going. Only ground it can
     * walk on from (see {@link #open}): a wall top or a roof is a pocket of its own, so it is never picked (0.24
     * playtest: city creatures lifted onto roofs walked off the edge and died).
     */
    static BlockPos exit(ServerLevel level, CreatureEntity c, Set<BlockPos> pocket, BlockPos goal) {
        BlockPos from = c.blockPosition();
        List<BlockPos> spots = new ArrayList<>();
        int maxY = Math.max(from.getY(), goal.getY()) + 1; // up out of a hole, not onto the wall beside it
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-EXIT_REACH, -1, -EXIT_REACH), from.offset(EXIT_REACH, CLIMB, EXIT_REACH)))
            if (p.getY() <= maxY && !pocket.contains(p) && fits(level, c, p) && supported(level, c, p) && safe(c, p)) spots.add(p.immutable());
        spots.sort(Comparator.comparingDouble(p -> p.distSqr(goal)));
        return firstOpen(level, c, spots);
    }

    /** How many candidate spots a rescue tests for open ground before it gives up (each test is a small flood fill). */
    static final int OPEN_CHECKS = 12;

    /**
     * Ground the creature can safely be put on: not a ledge. A roof, a wall top or a pillar is a small area that
     * ends in a drop too deep to walk down, so it isn't open. A small room or pit (walled in, not dropping off) is
     * fine: that is where a player standing indoors is.
     */
    public static boolean open(ServerLevel level, CreatureEntity c, BlockPos at) {
        Set<BlockPos> area = pocket(level, c, at);
        if (area == null) return true; // it can walk a long way from here
        for (BlockPos p : area)
            for (Direction d : Direction.Plane.HORIZONTAL)
                if (cliff(level, c, p.relative(d))) return false;
        return true;
    }

    /** Open air the creature could step into with nothing to land on within {@link #MAX_DROP} blocks. */
    static boolean cliff(ServerLevel level, CreatureEntity c, BlockPos side) {
        for (int drop = 0; drop <= MAX_DROP; drop++) {
            BlockPos at = side.below(drop);
            if (!fits(level, c, at)) return false; // a wall or the ground: not a drop
            if (supported(level, c, at)) return false;
        }
        return true;
    }

    /** The first of {@code spots} (best first) that is open ground, testing at most {@link #OPEN_CHECKS}. */
    private static BlockPos firstOpen(ServerLevel level, CreatureEntity c, List<BlockPos> spots) {
        for (int i = 0; i < Math.min(OPEN_CHECKS, spots.size()); i++)
            if (open(level, c, spots.get(i))) return spots.get(i);
        return null;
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
        return landing(level, c, around, minDist, true, Integer.MAX_VALUE);
    }

    /**
     * {@link #landing}, choosing whether the spot must be open ground ({@code openOnly}: not a roof, wall top or
     * ledge it would walk off) and how high it may be ({@code maxY}). Only a call the player asked for (the whistle's
     * call back, coming back after the owner respawns) lands anywhere the body fits, because the player is standing
     * there.
     */
    public static BlockPos landing(ServerLevel level, CreatureEntity c, BlockPos around, int minDist, boolean openOnly, int maxY) {
        List<BlockPos> spots = new ArrayList<>();
        Map<BlockPos, Double> score = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(around.offset(-LAND_REACH, -LAND_RISE, -LAND_REACH), around.offset(LAND_REACH, LAND_RISE, LAND_REACH))) {
            if (p.getY() > maxY) continue;
            if (Math.max(Math.abs(p.getX() - around.getX()), Math.abs(p.getZ() - around.getZ())) < minDist) continue;
            if (!fits(level, c, p) || !supported(level, c, p) || !safe(c, p) || openOnly && onLeaves(level, c, p)) continue;
            BlockPos at = p.immutable();
            spots.add(at);
            score.put(at, at.distSqr(around) + c.getRandom().nextDouble() * 2);
        }
        spots.sort(Comparator.comparingDouble(score::get));
        if (!openOnly) return spots.isEmpty() ? null : spots.get(0);
        return firstOpen(level, c, spots);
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

    /** Whether only leaves hold it up. Joined treetops are wide enough to pass for open ground, and it would fall off them sooner or later. */
    static boolean onLeaves(ServerLevel level, CreatureEntity c, BlockPos pos) {
        AABB box = boxAt(c, pos);
        boolean leaves = false;
        for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.2, box.minZ), BlockPos.containing(box.maxX - 1e-4, box.minY - 0.2, box.maxZ - 1e-4))) {
            var s = level.getBlockState(b);
            if (s.is(net.minecraft.tags.BlockTags.LEAVES)) leaves = true;
            else if (!s.getCollisionShape(level, b).isEmpty()) return false;
        }
        return leaves;
    }

    /** How far under and over a swimming owner a place to swim is looked for, blocks. */
    private static final int SWIM_DOWN = 2, SWIM_UP = 4;

    /** How far off the bottom of the topmost block of water it is put: its eyes out of the water, its feet in it. */
    private static double up(CreatureEntity c, boolean top) { return top ? Math.clamp(0.95 - c.getEyeHeight(), 0.4, 0.87) : 0; }

    /** Where it can swim near {@code around}: at the top of the water, or at any depth for one that breathes it. Null if there is no room. */
    static Vec3 swimming(ServerLevel level, CreatureEntity c, BlockPos around, int minDist) {
        boolean dives = c.elements().body().canStay(dev.primordia.core.dwell.Dwelling.WATER);
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(around.offset(-LAND_REACH, -SWIM_DOWN, -LAND_REACH), around.offset(LAND_REACH, SWIM_UP, LAND_REACH))) {
            if (Math.max(Math.abs(p.getX() - around.getX()), Math.abs(p.getZ() - around.getZ())) < minDist) continue;
            if (!level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) continue;
            boolean top = level.getFluidState(p.above()).isEmpty();
            if (!top && !dives) continue;
            double score = p.distSqr(around) + c.getRandom().nextDouble() * 2;
            if (score >= least) continue;
            Vec3 at = Vec3.atBottomCenterOf(p).add(0, up(c, top && !dives), 0);
            if (!level.noCollision(c, c.getBoundingBox().move(at.subtract(c.position())))) continue;
            least = score;
            best = at;
        }
        return best;
    }

    /** Not water, lava, fire, cactus or anything else the creature's pathfinding avoids. */
    static boolean safe(CreatureEntity c, BlockPos pos) {
        PathType t = WalkNodeEvaluator.getPathTypeStatic(c, pos);
        return t == PathType.WALKABLE || t == PathType.OPEN || c.getPathfindingMalus(t) == 0;
    }
}

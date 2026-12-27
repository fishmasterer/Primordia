package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The way into a camp (docs/tribe-camps.md, "The way in"): where whoever comes for the Totem's food arrives, and the walk
 * from there through the camp's tunnels. A creature's own pathfinding looks only as far as it can see and walks straight
 * at the rock over a hidden Totem, so raiders, thieves and prowlers go from bend to bend along this instead.
 */
public final class CampWay {
    private CampWay() {}

    /** How far off the Totem the way is followed, and how many floor spots at most. */
    static final int RADIUS = 48, MAX_SPOTS = 9000;
    /** How many steps ahead a walker aims. */
    static final int AHEAD = 10;
    /** Open sky over this many of the 25 columns round a spot makes it outside, not the foot of a skylight. */
    static final int OUTSIDE = 15;
    private static final int KEPT = 200;

    /** Every spot from which the Totem can be walked to, nearest first, with the next step towards it and the steps left. */
    public record Way(BlockPos totem, Map<BlockPos, BlockPos> next, Map<BlockPos, Integer> left) {
        /** The spot {@code p} stands on or right beside. */
        Optional<BlockPos> on(BlockPos p) {
            for (int dy : new int[]{0, -1, 1}) if (next.containsKey(p.above(dy))) return Optional.of(p.above(dy));
            for (Direction d : Direction.Plane.HORIZONTAL)
                for (int dy : new int[]{0, -1, 1}) if (next.containsKey(p.relative(d).above(dy))) return Optional.of(p.relative(d).above(dy));
            return Optional.empty();
        }

        /** {@code steps} further on towards the Totem, or as far as the way goes. */
        BlockPos along(BlockPos from, int steps) {
            BlockPos at = from;
            for (int i = 0; i < steps; i++) {
                BlockPos n = next.get(at);
                if (n == null || n.equals(at)) break;
                at = n;
            }
            return at;
        }
    }

    private record Kept(Way way, long at) {}
    private static final ServerScoped<Map<String, Kept>> WAYS = ServerScoped.of(HashMap::new); // memory-only: read from the world again every 10 seconds

    static Way way(ServerLevel level, BlockPos totem) {
        long now = level.getGameTime();
        String key = level.dimension().location() + "@" + totem.asLong();
        Kept have = WAYS.get().get(key);
        if (have != null && now >= have.at() && now - have.at() < KEPT) return have.way();
        WAYS.get().values().removeIf(o -> now - o.at() >= KEPT || now < o.at());
        Way w = look(level, totem);
        WAYS.get().put(key, new Kept(w, now));
        return w;
    }

    /** Reads the world again next time (tests). */
    public static void forget() {
        WAYS.get().clear();
    }

    /** Walks backwards from the Totem: a step into a spot must be one a creature can take, a hop up of one or a drop of three. */
    static Way look(ServerLevel level, BlockPos totem) {
        Map<BlockPos, BlockPos> next = new LinkedHashMap<>();
        Map<BlockPos, Integer> left = new HashMap<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        boolean wet = CampGround.wet(level, totem);
        for (BlockPos p : CampGround.look(level, totem, 2).spots()) {
            if (Math.max(Math.abs(p.getX() - totem.getX()), Math.abs(p.getZ() - totem.getZ())) > 1) continue;
            next.put(p, p);
            left.put(p, 0);
            open.add(p);
        }
        while (!open.isEmpty() && next.size() < MAX_SPOTS) {
            BlockPos at = open.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos side = at.relative(d);
                if (Math.abs(side.getX() - totem.getX()) > RADIUS || Math.abs(side.getZ() - totem.getZ()) > RADIUS || !level.isLoaded(side)) continue;
                for (int dy = -1; dy <= CampGround.MAX_DROP; dy++) {
                    BlockPos from = side.above(dy);
                    if (next.containsKey(from) || !CampGround.standable(level, from, wet) || !steps(level, from, at, dy, wet)) continue;
                    next.put(from, at);
                    left.put(from, left.get(at) + 1);
                    open.add(from);
                }
            }
        }
        return new Way(totem.immutable(), next, left);
    }

    /** Room to go from {@code from} into the column of {@code to}, {@code drop} blocks lower. */
    private static boolean steps(ServerLevel level, BlockPos from, BlockPos to, int drop, boolean wet) {
        if (drop < 0) return CampGround.clear(level, from.above(2), wet);
        for (int y = 2; y <= drop + 1; y++) if (!CampGround.clear(level, to.above(y), wet)) return false;
        return true;
    }

    // ---- arriving -------------------------------------------------------------------------------------------------

    /** Out in the open: most of the ground round it has nothing over it. */
    static boolean outside(ServerLevel level, BlockPos p) {
        if (!sky(level, p)) return false;
        int n = 0;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) if (sky(level, p.offset(dx, 1, dz))) n++;
        return n >= OUTSIDE;
    }

    /** Nothing solid over it: under the open sky, or in the open sea. */
    private static boolean sky(ServerLevel level, BlockPos p) {
        return level.getHeight(level.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) <= p.getY();
    }

    /**
     * Where somebody who comes for the Totem from {@code angle}, {@code dist} blocks off, appears: on the surface there
     * when the Totem can be walked to from it, or lies open on ground too broken to tell. Under cover, else, it is the
     * spot out in the open nearest to it from which there is a way in. A camp with no way in is waited for outside.
     */
    public static BlockPos arrival(ServerLevel level, BlockPos totem, double angle, double dist, Collection<BlockPos> taken) {
        int x = totem.getX() + (int) Math.round(Math.cos(angle) * dist), z = totem.getZ() + (int) Math.round(Math.sin(angle) * dist);
        BlockPos plain = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (!CampGround.covered(level, totem) && Math.abs(plain.getY() - totem.getY()) <= 4) return plain;
        Way way = way(level, totem);
        if (way.on(plain).isPresent()) return plain;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos p : way.next().keySet()) {
            double off = Math.hypot(p.getX() - totem.getX(), p.getZ() - totem.getZ());
            // Never right on top of the camp's people while there is a spot further out.
            double score = Math.hypot(p.getX() - x, p.getZ() - z) + (off < dist / 2 ? 100 : 0) + (taken.contains(p) ? 50 : 0);
            if (score < bestScore && outside(level, p)) {
                bestScore = score;
                best = p;
            }
        }
        return best == null ? plain : best;
    }

    /**
     * Where whoever comes for a Den appears: as {@link #arrival} where its caves lead out under the sky, else on a floor
     * deep in them, nearest to {@code dist} blocks off on that side, never within half of it. Empty for a Den nobody can
     * walk to.
     */
    public static Optional<BlockPos> deepArrival(ServerLevel level, BlockPos den, double angle, double dist, Collection<BlockPos> taken) {
        Way way = way(level, den);
        BlockPos out = arrival(level, den, angle, dist, taken);
        if (way.on(out).isPresent()) return Optional.of(out);
        double x = den.getX() + Math.cos(angle) * dist, z = den.getZ() + Math.sin(angle) * dist;
        return way.next().keySet().stream().filter(p -> Math.hypot(p.getX() - den.getX(), p.getZ() - den.getZ()) >= dist / 2)
                .min(java.util.Comparator.comparingDouble(p -> Math.hypot(p.getX() - x, p.getZ() - z) + (taken.contains(p) ? 50 : 0)));
    }

    /**
     * The mouth of a camp under cover: the first spot under the rock or roof on the shortest way in from outside. Empty
     * for a camp in the open or with no way in.
     */
    public static Optional<BlockPos> mouth(ServerLevel level, BlockPos totem) {
        if (!CampGround.covered(level, totem)) return Optional.empty();
        Way way = way(level, totem);
        for (BlockPos p : way.next().keySet()) {
            if (!outside(level, p)) continue;
            BlockPos at = p;
            for (int i = way.left().get(p); i > 0 && sky(level, at); i--) at = way.next().get(at);
            return Optional.of(at);
        }
        return Optional.empty();
    }

    // ---- walking --------------------------------------------------------------------------------------------------

    /** Walks {@code c} to the Totem: straight there if it knows a path, else on along the way in. */
    public static void approach(ServerLevel level, CreatureEntity c, BlockPos totem, double speed) {
        Vec3 centre = Vec3.atBottomCenterOf(totem);
        if (!CampGround.covered(level, totem) && Math.abs(c.getY() - totem.getY()) <= 4) { // open country: straight at it
            c.getNavigation().moveTo(centre.x, centre.y, centre.z, speed);
            return;
        }
        Path path = c.getNavigation().createPath(totem, 1);
        if (path != null && path.canReach()) {
            c.getNavigation().moveTo(path, speed);
            return;
        }
        Way way = way(level, totem);
        Optional<BlockPos> on = way.on(c.blockPosition());
        Vec3 to = on.map(p -> Vec3.atBottomCenterOf(way.along(p, AHEAD))).orElse(centre);
        c.getNavigation().moveTo(to.x, to.y, to.z, speed);
    }

    /** Walks {@code c} from the camp back out to {@code home}, the way it came in. */
    static void retreat(ServerLevel level, CreatureEntity c, BlockPos totem, BlockPos home, double speed) {
        Way way = way(level, totem);
        BlockPos to = home;
        Optional<BlockPos> from = way.on(home), on = way.on(c.blockPosition());
        if (from.isPresent() && on.isPresent()) {
            int ahead = way.left().get(on.get()) + AHEAD;
            to = way.along(from.get(), Math.max(0, way.left().get(from.get()) - ahead));
        }
        c.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, speed);
    }

    /** Whether {@code c} may pick {@code other} to fight: under cover only somebody it can see, never through the rock. */
    static boolean meets(ServerLevel level, BlockPos totem, CreatureEntity c, net.minecraft.world.entity.LivingEntity other) {
        return !CampGround.covered(level, totem) || c.hasLineOfSight(other);
    }
}

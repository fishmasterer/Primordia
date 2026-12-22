package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.BossStuck;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Unstick;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;

/** Where a big creature is put down: level, open ground away from ravines and cliffs, with a way in and out. */
public final class LairSites {
    private LairSites() {}

    /** Ground this level is taken at once; otherwise the best in reach is used. */
    private static final double LEVEL = 0.9;
    /** How far past the lair itself the ground is looked at. */
    private static final int AROUND = 4;

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /**
     * The levelest ground within {@code reach} blocks of ({@code x}, {@code z}) for a lair {@code radius} blocks wide,
     * nearest first: the first free block above it.
     */
    public static BlockPos near(ServerLevel level, int x, int z, int reach, int radius) {
        BlockPos best = new BlockPos(x, top(level, x, z), z);
        double most = score(level, best, radius);
        for (int ring = 4; ring <= reach && most < LEVEL; ring += 4) {
            for (int dx = -ring; dx <= ring; dx += 4) for (int dz = -ring; dz <= ring; dz += 4) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring || !level.hasChunkAt(new BlockPos(x + dx, 0, z + dz))) continue;
                BlockPos at = new BlockPos(x + dx, top(level, x + dx, z + dz), z + dz);
                double s = score(level, at, radius);
                if (s > most) {
                    most = s;
                    best = at;
                }
            }
        }
        return best;
    }

    /** How level the ground round {@code at} is, up to 1: water counts against it, and a deep drop counts double. */
    public static double score(ServerLevel level, BlockPos at, int radius) {
        int r = radius + AROUND, all = 0;
        double good = 0;
        for (int x = -r; x <= r; x += 2) for (int z = -r; z <= r; z += 2) {
            if (x * x + z * z > r * r) continue;
            all++;
            BlockPos p = at.offset(x, 0, z);
            if (!level.hasChunkAt(p)) continue;
            int dy = top(level, p.getX(), p.getZ()) - at.getY();
            if (dy < -BossStuck.MAX_DROP) good -= 2;
            else if (Math.abs(dy) <= 2 && level.getFluidState(new BlockPos(p.getX(), at.getY() + dy - 1, p.getZ())).isEmpty()) good++;
        }
        return good / all;
    }

    /** Puts a boss down where its whole body fits, as near {@code at} as it can, and makes {@code lair} the place it returns to. */
    public static void settle(ServerLevel level, CreatureEntity boss, BlockPos at, BlockPos lair) {
        BlockPos spot = Unstick.landing(level, boss, at, 0, true, Integer.MAX_VALUE);
        if (spot == null) spot = Unstick.landing(level, boss, at, 0, false, Integer.MAX_VALUE);
        if (spot != null) boss.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, boss.getYRot(), 0);
        boss.bossUnstick().setLair(lair);
    }

    // ---- the Overworld lairs' ring -------------------------------------------------------------------------------

    /** Whether the ring round an Overworld lair has a bone at this spot. */
    static boolean bone(int x, int z) {
        return Math.floorMod(x * 7 + z * 3, 4) == 0;
    }

    /** On the ring of a lair {@code r} blocks wide. */
    static boolean ring(int x, int z, int r) {
        double d = Math.sqrt(x * x + z * z);
        return d > r - 1 && d <= r + 0.5;
    }

    /** One of the four gaps in the ring, five blocks wide so the apex walks through. */
    static boolean gap(int x, int z) {
        return Math.abs(x) <= 2 || Math.abs(z) <= 2;
    }

    /** The middle of a lair already standing near ({@code x}, {@code z}), or null: its ring's bones give it away. */
    @Nullable
    static BlockPos ringNear(ServerLevel level, int x, int z, int reach, int r) {
        for (int ring = 0; ring <= reach; ring += 4)
            for (int dx = -ring; dx <= ring; dx += 4) for (int dz = -ring; dz <= ring; dz += 4) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring || !level.hasChunkAt(new BlockPos(x + dx, 0, z + dz))) continue;
                if (isRing(level, x + dx, z + dz, r)) return new BlockPos(x + dx, top(level, x + dx, z + dz), z + dz);
            }
        return null;
    }

    private static boolean isRing(ServerLevel level, int cx, int cz, int r) {
        int bones = 0, all = 0;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (!ring(x, z, r) || !bone(x, z) || gap(x, z)) continue;
            all++;
            if (level.getBlockState(new BlockPos(cx + x, top(level, cx + x, cz + z) - 1, cz + z)).is(Blocks.BONE_BLOCK)) bones++;
        }
        return bones * 2 >= all;
    }

    /**
     * Opens the gaps in a ring built before it had any. Those also grew a layer each time their apex came back, so
     * everything standing above the floor just inside goes.
     */
    static void openRing(ServerLevel level, BlockPos centre, int r, BlockState stone) {
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (!ring(x, z, r) || !gap(x, z)) continue;
            int px = centre.getX() + x, pz = centre.getZ() + z;
            int inside = top(level, centre.getX() + x - 2 * Integer.signum(Math.abs(x) > 2 ? x : 0), centre.getZ() + z - 2 * Integer.signum(Math.abs(z) > 2 ? z : 0));
            for (int y = top(level, px, pz) - 1; y >= inside; y--) {
                BlockPos p = new BlockPos(px, y, pz);
                if (!level.getBlockState(p).is(Blocks.BONE_BLOCK) && !level.getBlockState(p).is(stone.getBlock())) break;
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    // ---- floors laid on uneven ground ------------------------------------------------------------------------------

    /** How far a floor's edge is stepped into the land round it. */
    private static final int SKIRT = 8;

    /**
     * Steps the land round a flat round floor up and down to meet it, a block at a time, so its edge is neither a wall
     * nor a cliff. {@code floor} is the middle block of the floor. Open sky under an island is left alone, and so are
     * claimed land, containers and anything unbreakable.
     */
    public static void skirt(ServerLevel level, BlockPos floor, int radius, BlockState fill) {
        int r = radius + SKIRT;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d <= radius + 0.5 || d > r) continue;
            int out = (int) Math.ceil(d - radius - 0.5);
            BlockPos column = floor.offset(x, 0, z);
            if (Claims.ownerAt(level.getServer(), level.dimension(), column).isPresent()) continue;
            int ground = top(level, column.getX(), column.getZ()) - 1;
            int low = floor.getY() - out, high = floor.getY() + out;
            if (ground < low && ground > level.getMinBuildHeight() + 1 && low - ground <= SKIRT) {
                for (int y = low; y > ground; y--) {
                    BlockPos p = column.atY(y);
                    if (level.getBlockState(p).canBeReplaced()) level.setBlock(p, fill, 3);
                }
            }
            for (int y = Math.min(ground, high + 2 * SKIRT); y > high; y--) {
                BlockPos p = column.atY(y);
                BlockState s = level.getBlockState(p);
                if (!s.isAir() && s.getDestroySpeed(level, p) >= 0 && !s.hasBlockEntity()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }
}

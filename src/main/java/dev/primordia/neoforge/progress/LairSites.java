package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.BossStuck;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Unstick;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;

/** Where a big creature is put down: level, open ground away from ravines and cliffs, with a way in and out. */
public final class LairSites {
    private LairSites() {}

    /** Ground this level is taken at once; otherwise the best in reach is used. */
    private static final double LEVEL = 0.9;
    /** How far past the lair itself the ground is looked at. */
    private static final int AROUND = 4;
    /** How far under the ground a column is looked at for what people built. */
    private static final int UNDER = 3;

    private static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** The height of the land's top block here, looking through trees and plants. Water counts as land. */
    static int ground(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top(level, x, z) - 1, z);
        while (p.getY() > level.getMinBuildHeight() && growth(level.getBlockState(p))) p.move(0, -1, 0);
        return p.getY();
    }

    /** Air, and what grows on the land. */
    private static boolean growth(BlockState s) {
        return s.getFluidState().isEmpty() && (s.canBeReplaced() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)
                || s.getBlock() instanceof BushBlock || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE));
    }

    /** Whether the land made this block: never anything a player had to craft, strip or plant. */
    static boolean wild(BlockState s) {
        if (s.is(BlockTags.CROPS) || s.is(Tags.Blocks.STRIPPED_LOGS) || s.is(Tags.Blocks.STRIPPED_WOODS)
                || s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT)) return false;
        return s.isAir() || growth(s) || RivalCityWorld.natural(s) || s.is(Blocks.MELON) || s.is(Blocks.PUMPKIN) || s.is(Blocks.COCOA)
                || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.BEE_NEST);
    }

    /** Whether everything from just under the ground here up to the sky is the land's own, with no container among it. */
    public static boolean wild(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, 0, z);
        int high = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
        for (int y = ground(level, x, z) - UNDER; y <= high; y++) {
            BlockState s = level.getBlockState(p.setY(y));
            if (s.hasBlockEntity() || !wild(s)) return false;
        }
        return true;
    }

    /**
     * The levelest ground within {@code reach} blocks of ({@code x}, {@code z}) for a lair {@code radius} blocks wide,
     * nearest first: the first free block above it.
     */
    public static BlockPos near(ServerLevel level, int x, int z, int reach, int radius) {
        return near(level, x, z, reach, radius, false);
    }

    /**
     * As {@link #near(ServerLevel, int, int, int, int)}; with {@code clearing} the trees on it will be felled, so they
     * don't count against it, and what the lair has to leave standing counts double: what people built or claimed, and old bones.
     */
    static BlockPos near(ServerLevel level, int x, int z, int reach, int radius, boolean clearing) {
        java.util.Map<Long, Boolean> seen = new java.util.HashMap<>(); // the spots looked at share most of their ground
        int all = radius + SKIRT;
        BlockPos best = new BlockPos(x, height(level, x, z, clearing), z);
        double most = score(level, best, radius, clearing, seen);
        for (int ring = 4; ring <= reach && most < LEVEL; ring += 4) {
            for (int dx = -ring; dx <= ring; dx += 4) for (int dz = -ring; dz <= ring; dz += 4) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != ring || !level.hasChunksAt(x + dx - all, z + dz - all, x + dx + all, z + dz + all)) continue;
                BlockPos at = new BlockPos(x + dx, height(level, x + dx, z + dz, clearing), z + dz);
                double s = score(level, at, radius, clearing, seen);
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
        return score(level, at, radius, false, new java.util.HashMap<>());
    }

    private static int height(ServerLevel level, int x, int z, boolean clearing) {
        return clearing ? ground(level, x, z) + 1 : top(level, x, z);
    }

    private static double score(ServerLevel level, BlockPos at, int radius, boolean clearing, java.util.Map<Long, Boolean> seen) {
        int r = radius + AROUND, all = 0;
        double good = 0;
        for (int x = -r; x <= r; x += 2) for (int z = -r; z <= r; z += 2) {
            if (x * x + z * z > r * r) continue;
            all++;
            BlockPos p = at.offset(x, 0, z);
            if (!level.hasChunkAt(p)) continue;
            int dy = height(level, p.getX(), p.getZ(), clearing) - at.getY();
            boolean taken = clearing && seen.computeIfAbsent(p.atY(0).asLong(), k -> !wild(level, p.getX(), p.getZ())
                    || Claims.ownerAt(level.getServer(), level.dimension(), p).isPresent());
            if (taken || dy < -BossStuck.MAX_DROP) good -= 2;
            else if (Math.abs(dy) <= 2 && level.getFluidState(new BlockPos(p.getX(), at.getY() + dy - 1, p.getZ())).isEmpty()) good++;
        }
        return good / all;
    }

    /** As below, for a lair with a ring {@code ring} blocks out round {@code middle}: its fight stays in it. */
    public static void settle(ServerLevel level, CreatureEntity boss, BlockPos at, BlockPos lair, BlockPos middle, int ring) {
        settle(level, boss, at, lair);
        boss.bossUnstick().ring().set(middle, ring);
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
    static boolean bone(int x, int z) { return dev.primordia.core.arena.LairDen.bone(x, z); }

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
        int bones = 0, boneSpots = 0, stones = 0, stoneSpots = 0;
        // The small old ring has bones at two spots only, and any skeleton in the land has two bones: its stones must be there as well.
        boolean small = r < dev.primordia.core.companion.ArenaRules.RADIUS;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (!ring(x, z, r) || gap(x, z) || !small && !bone(x, z)) continue;
            boolean bone = bone(x, z);
            if (bone) boneSpots++;
            else stoneSpots++;
            if (!level.hasChunkAt(new BlockPos(cx + x, 0, cz + z))) continue;
            BlockState top = level.getBlockState(new BlockPos(cx + x, top(level, cx + x, cz + z) - 1, cz + z));
            if (bone && top.is(Blocks.BONE_BLOCK)) bones++;
            else if (!bone && Arenas.ringStone(top)) stones++;
        }
        return bones * 2 >= boneSpots && (!small || stones * 2 >= stoneSpots);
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

    /** Takes a small old ring away, down to the floor inside it, for a lair of today's to be built there. */
    static void takeDown(ServerLevel level, BlockPos centre, int r, BlockState stone) {
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (!ring(x, z, r)) continue;
            int px = centre.getX() + x, pz = centre.getZ() + z;
            for (int y = top(level, px, pz) - 1; y >= centre.getY() - 1; y--) {
                BlockPos p = new BlockPos(px, y, pz);
                if (!level.getBlockState(p).is(Blocks.BONE_BLOCK) && !level.getBlockState(p).is(stone.getBlock())) break;
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    // ---- floors laid on uneven ground ------------------------------------------------------------------------------

    /** How far a floor's edge is stepped into the land round it. */
    static final int SKIRT = 8;

    /**
     * Steps the land round a flat round floor up and down to meet it, a block at a time, so its edge is neither a wall
     * nor a cliff. {@code floor} is the middle block of the floor. Open sky under an island is left alone, and so are
     * claimed land, containers and anything unbreakable or built by people. A cliff too high to step is left whole.
     */
    public static void skirt(ServerLevel level, BlockPos floor, int radius, BlockState fill) {
        skirt(level, floor, radius, fill, (x, z) -> taken(level, floor.offset(x, 0, z)));
    }

    /** Whether this column is claimed, or has something people built on top of it. */
    public static boolean taken(ServerLevel level, BlockPos column) {
        if (Claims.ownerAt(level.getServer(), level.dimension(), column).isPresent()) return true;
        BlockState s = level.getBlockState(column.atY(level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1));
        return s.hasBlockEntity() || RivalCityWorld.made(s);
    }

    /** Whether the column this far from the middle is left alone. */
    interface Leave {
        boolean at(int x, int z);
    }

    static void skirt(ServerLevel level, BlockPos floor, int radius, BlockState fill, Leave leave) {
        int r = radius + SKIRT;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d <= radius + 0.5 || d > r || leave.at(x, z)) continue;
            int out = (int) Math.ceil(d - radius - 0.5);
            BlockPos column = floor.offset(x, 0, z);
            int ground = ground(level, column.getX(), column.getZ());
            int low = floor.getY() - out, high = floor.getY() + out;
            if (ground < low && ground > level.getMinBuildHeight() + 1 && low - ground <= SKIRT) {
                for (int y = low; y > ground; y--) {
                    BlockPos p = column.atY(y);
                    if (level.getBlockState(p).canBeReplaced()) level.setBlock(p, fill, 3);
                }
            }
            if (ground <= high || ground > high + 2 * SKIRT) continue;
            // The hill, and any tree on it.
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1; y > high; y--) {
                BlockPos p = column.atY(y);
                BlockState s = level.getBlockState(p);
                if (!s.isAir() && s.getDestroySpeed(level, p) >= 0 && !s.hasBlockEntity()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }
}

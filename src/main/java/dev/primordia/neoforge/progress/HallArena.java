package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.dwell.Burrowing;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * The Nightbellow's lair: a hall hollowed out of the rock of the lush and dripstone caves ({@link ArenaRules}). Its wall is
 * rock and bone with four gaps, and from each a way runs out until it meets a cave. Inside stand six pillars that hold up
 * the roof, and a crack runs across the floor that people can drop into and the apex can't. Built once, and only out of
 * what the ground made: a column with somebody's work or a claim on it stays as it is.
 */
final class HallArena {
    private HallArena() {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int R = ArenaRules.RADIUS;
    /** A hall already there is looked for this far from a map's mark: two of them don't overlap. */
    private static final int LOOK = 32;
    /** Its floor lies between these heights: over the bedrock, and with rock over it even under a sea. */
    private static final int LOWEST = -48, HIGHEST = 12;
    /** Rock this thick round it is made whole where water, lava, gravel or sand would come in. */
    private static final int SHELL = 2;
    /** One floor block in this many is what grows or forms in caves there. */
    private static final int PATCH_EVERY = 4;
    /** Half the width of a way in. */
    private static final int WAY_HALF = 2;
    /** Where lit vines hang from the roof, and the same turned by quarters: the hall is dim and not dark until its owner roars. */
    private static final int VINE_X = 9, VINE_Z = 6;

    // ---- where ----------------------------------------------------------------------------------------------

    /** The height of a lair's floor at this mark. It goes by the biomes, which never change, so it is known before anybody is near. */
    static int floor(ServerLevel level, int x, int z) {
        int best = 0, from = 0, most = 0, run = 0;
        for (int y = LOWEST; y <= HIGHEST; y += 4) {
            var biome = level.getUncachedNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
            if (ApexDesigns.Lair.of(biome) != ApexDesigns.Lair.CAVES) {
                run = 0;
                continue;
            }
            if (run++ == 0) from = y;
            if (run > most) {
                most = run;
                best = (from + y) / 2;
            }
        }
        return most == 0 ? LOWEST / 2 : best;
    }

    /** The middle of a hall already standing near this mark, or null: the bones in its wall give it away. */
    @Nullable
    static BlockPos near(ServerLevel level, int x, int z) {
        BlockPos best = null;
        double nearest = LOOK * LOOK + 1;
        for (int cx = (x - LOOK) >> 4; cx <= (x + LOOK) >> 4; cx++) for (int cz = (z - LOOK) >> 4; cz <= (z + LOOK) >> 4; cz++) {
            if (!level.hasChunk(cx, cz)) continue;
            var chunk = level.getChunk(cx, cz);
            for (int sy = LOWEST >> 4; sy <= (HIGHEST + 4) >> 4; sy++) {
                int section = level.getSectionIndexFromSectionY(sy);
                // Next to no other rock holds bone, so most of it is passed over at once.
                if (section < 0 || section >= chunk.getSectionsCount() || !chunk.getSection(section).maybeHas(s -> s.is(Blocks.BONE_BLOCK))) continue;
                for (BlockPos p : BlockPos.betweenClosed(cx << 4, sy << 4, cz << 4, (cx << 4) + 15, (sy << 4) + 15, (cz << 4) + 15)) {
                    double d = (double) (p.getX() - x) * (p.getX() - x) + (double) (p.getZ() - z) * (p.getZ() - z);
                    if (d >= nearest || !level.getBlockState(p).is(Blocks.BONE_BLOCK) || !stands(level, p)) continue;
                    nearest = d;
                    best = p.above();
                }
            }
        }
        return best;
    }

    private static boolean stands(ServerLevel level, BlockPos floor) {
        int bones = 0, all = 0;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            if (!LairSites.ring(x, z, R) || !LairSites.bone(x, z) || LairSites.gap(x, z)) continue;
            all++;
            if (level.getBlockState(floor.offset(x, 1, z)).is(Blocks.BONE_BLOCK)) bones++;
        }
        return bones * 2 >= all;
    }

    // ---- building -------------------------------------------------------------------------------------------

    /** Hollows out the hall over {@code floor}, the middle block of its floor, and returns its middle: the first free block over that. */
    static BlockPos build(ServerLevel level, BlockPos floor) {
        boolean lush = level.getUncachedNoiseBiome(QuartPos.fromBlock(floor.getX()), QuartPos.fromBlock(floor.getY()), QuartPos.fromBlock(floor.getZ())).is(Biomes.LUSH_CAVES);
        BlockState patch = (lush ? Blocks.MOSS_BLOCK : Blocks.DRIPSTONE_BLOCK).defaultBlockState();
        int out = R + SHELL;
        for (int x = -out; x <= out; x++) for (int z = -out; z <= out; z++) {
            double d = Math.sqrt(x * x + z * z);
            BlockPos column = floor.offset(x, 0, z);
            if (d > out + 0.5 || kept(level, column)) continue;
            int high = ArenaRules.hall(x, z);
            boolean inside = d <= R - 1, gap = LairSites.gap(x, z);
            int low = -(inside ? ArenaRules.crack(x, z) : 0);
            for (int y = low - SHELL; y <= high + SHELL; y++) {
                BlockPos p = column.above(y);
                if (inside ? y > low && y <= high : d <= R + 0.5 && gap && y > 0 && y <= ArenaRules.WAY_HIGH) clear(level, p);
                else if (y == low || d <= R + 0.5 && y > 0 && y <= high) whole(level, p); // the floor, and the wall
                else shut(level, p);
            }
            if (inside && low == 0 && level.getRandom().nextInt(PATCH_EVERY) == 0) level.setBlock(column, patch, QUIET);
            if (!inside && d <= R + 0.5 && !gap && LairSites.bone(x, z))
                for (int y = 1; y <= high; y++) level.setBlock(column.above(y), Blocks.BONE_BLOCK.defaultBlockState(), QUIET);
        }
        if (!kept(level, floor)) level.setBlock(floor, Blocks.BONE_BLOCK.defaultBlockState(), QUIET);
        for (int[] p : ArenaRules.PILLARS) pillar(level, floor.offset(p[0], 0, p[1]), floor);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            way(level, floor, d);
            vines(level, floor, d.getStepX() * VINE_X - d.getStepZ() * VINE_Z, d.getStepZ() * VINE_X + d.getStepX() * VINE_Z);
        }
        return floor.above();
    }

    private static BlockState rock(BlockPos p) { return (p.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(); }

    private static void clear(ServerLevel level, BlockPos p) {
        if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), QUIET);
    }

    /** Makes it a block to stand on or to run into. */
    private static void whole(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (!s.isCollisionShapeFullBlock(level, p) || s.getBlock() instanceof FallingBlock) level.setBlock(p, rock(p), QUIET);
    }

    /** Lets nothing in from here. A cave beside the hall stays open. */
    private static void shut(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (!s.getFluidState().isEmpty() || s.getBlock() instanceof FallingBlock) level.setBlock(p, rock(p), QUIET);
    }

    /** Whether this column is somebody's. */
    private static boolean kept(ServerLevel level, BlockPos column) {
        if (Claims.ownerAt(level.getServer(), level.dimension(), column).isPresent()) return true;
        for (int y = -ArenaRules.CRACK_DEEP - SHELL; y <= ArenaRules.HALL_HIGH + SHELL; y++) {
            BlockState s = level.getBlockState(column.above(y));
            if (s.hasBlockEntity() || !s.is(Blocks.BONE_BLOCK) && !Burrowing.natural(s)) return true;
        }
        return false;
    }

    /** From floor to roof, so it stops a charge and hides whoever stands behind it. */
    private static void pillar(ServerLevel level, BlockPos low, BlockPos floor) {
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) if (kept(level, low.offset(x, 0, z))) return;
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            BlockPos at = low.offset(x, 0, z);
            for (int y = 1; y <= ArenaRules.hall(at.getX() - floor.getX(), at.getZ() - floor.getZ()); y++) level.setBlock(at.above(y), Blocks.DRIPSTONE_BLOCK.defaultBlockState(), QUIET);
        }
    }

    /** A way in through the gap on this side, until it opens into a cave, or meets water, lava or somebody's work. */
    private static void way(ServerLevel level, BlockPos floor, Direction d) {
        Direction side = d.getClockWise();
        for (int out = R + 1; out <= R + ArenaRules.WAY_LONG; out++) {
            BlockPos middle = floor.relative(d, out);
            if (!level.hasChunkAt(middle) || level.getBlockState(middle.above()).isAir() && level.getBlockState(middle.above(2)).isAir() && out > R + SHELL) return;
            for (int s = -WAY_HALF - 1; s <= WAY_HALF + 1; s++) for (int y = 0; y <= ArenaRules.WAY_HIGH + 1; y++) for (int on = 0; on <= 1; on++) {
                BlockPos p = middle.relative(side, s).above(y).relative(d, on);
                BlockState b = level.getBlockState(p);
                if (!b.getFluidState().isEmpty() || b.hasBlockEntity() || !b.is(Blocks.BONE_BLOCK) && !Burrowing.natural(b)
                        || Claims.ownerAt(level.getServer(), level.dimension(), p).isPresent()) return;
            }
            for (int s = -WAY_HALF; s <= WAY_HALF; s++) {
                BlockPos at = middle.relative(side, s);
                whole(level, at);
                for (int y = 1; y <= ArenaRules.WAY_HIGH; y++) clear(level, at.above(y));
                shut(level, at.above(ArenaRules.WAY_HIGH + 1));
            }
        }
    }

    private static void vines(ServerLevel level, BlockPos floor, int x, int z) {
        BlockPos roof = floor.offset(x, ArenaRules.hall(x, z) + 1, z);
        if (kept(level, floor.offset(x, 0, z)) || !level.getBlockState(roof).isFaceSturdy(level, roof, Direction.DOWN)) return;
        level.setBlock(roof.below(), Blocks.CAVE_VINES_PLANT.defaultBlockState().setValue(CaveVines.BERRIES, true), QUIET);
        level.setBlock(roof.below(2), Blocks.CAVE_VINES.defaultBlockState().setValue(CaveVines.BERRIES, true).setValue(net.minecraft.world.level.block.GrowingPlantHeadBlock.AGE, net.minecraft.world.level.block.GrowingPlantHeadBlock.MAX_AGE), QUIET);
    }
}

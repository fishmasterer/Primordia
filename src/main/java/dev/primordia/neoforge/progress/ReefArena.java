package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.ArenaRules;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The Tidecrown Elder's lair: a reef that stands up from the seabed in the open sea ({@link ArenaRules}). A ring of coral and
 * bone reaches the surface, with four gaps to swim through, and inside it are deep water and four sandbars: dry ground
 * for whoever breathes air, and something for the Elder to run itself aground on. Built once, and only out of what the
 * sea made: a column with somebody's work or a claim on it stays as it is.
 */
final class ReefArena {
    private ReefArena() {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int R = ArenaRules.RADIUS, OUT = R + ArenaRules.REEF_SIDE;
    /** One floor block in this many has something growing on it. */
    private static final int GROWS = 5;
    /** The reef is sand this deep, over rock. */
    private static final int SAND = 2;
    private static final BlockState SEA = Blocks.WATER.defaultBlockState();
    private static final Block[] CORAL = {Blocks.BRAIN_CORAL_BLOCK, Blocks.TUBE_CORAL_BLOCK, Blocks.BUBBLE_CORAL_BLOCK, Blocks.HORN_CORAL_BLOCK, Blocks.FIRE_CORAL_BLOCK};
    private static final Block[] GROWTH = {Blocks.BRAIN_CORAL, Blocks.TUBE_CORAL, Blocks.BUBBLE_CORAL_FAN, Blocks.HORN_CORAL_FAN, Blocks.FIRE_CORAL, Blocks.SEAGRASS, Blocks.SEA_PICKLE};

    /** The highest block of water in the open sea. */
    private static int surface(ServerLevel level) { return level.getSeaLevel() - 1; }

    /** The top block of the seabed here, through water and what grows in it; the surface or higher where there is land. */
    private static int bed(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1, z);
        while (p.getY() > level.getMinBuildHeight() && level.getFluidState(p).is(FluidTags.WATER)) p.move(0, -1, 0);
        return p.getY();
    }

    /** The best place for one within {@code reach} blocks: water all round, and not much of it to fill. On the surface. */
    static BlockPos near(ServerLevel level, int x, int z, int reach) {
        BlockPos best = new BlockPos(x, surface(level) + 1, z);
        double most = score(level, x, z);
        for (int dx = -reach; dx <= reach; dx += 8) for (int dz = -reach; dz <= reach; dz += 8) {
            double s = score(level, x + dx, z + dz);
            if (s <= most) continue;
            most = s;
            best = new BlockPos(x + dx, surface(level) + 1, z + dz);
        }
        return best;
    }

    private static double score(ServerLevel level, int x, int z) {
        double good = 0;
        for (int dx = -OUT; dx <= OUT; dx += 5) for (int dz = -OUT; dz <= OUT; dz += 5) {
            if (dx * dx + dz * dz > OUT * OUT || !level.hasChunkAt(new BlockPos(x + dx, 0, z + dz))) continue;
            int deep = surface(level) - bed(level, x + dx, z + dz);
            if (deep < ArenaRules.REEF_LEAST) good -= 1;
            else good += 1 - 0.6 * Math.min(1, (double) deep / ArenaRules.REEF_MOST);
            if (kept(level, new BlockPos(x + dx, surface(level), z + dz), surface(level))) good -= 3;
        }
        return good;
    }

    /** Whether this column is somebody's. */
    private static boolean kept(ServerLevel level, BlockPos column, int top) {
        if (Claims.ownerAt(level.getServer(), level.dimension(), column).isPresent()) return true;
        int bed = bed(level, column.getX(), column.getZ());
        for (int y = Math.max(bed - 1, level.getMinBuildHeight()); y <= Math.max(bed, top) + 3; y++) {
            BlockState s = level.getBlockState(column.atY(y));
            if (s.hasBlockEntity() || RivalCityWorld.made(s)) return true;
        }
        return false;
    }

    /** Builds the reef round {@code site} and returns its middle: the first free block over the water. */
    static BlockPos build(ServerLevel level, BlockPos site) { return build(level, site, surface(level)); }

    /** The same in a sea whose highest block of water is at {@code top}: tests make their own. */
    static BlockPos build(ServerLevel level, BlockPos site, int top) {
        for (int x = -OUT; x <= OUT; x++) for (int z = -OUT; z <= OUT; z++) {
            double d = Math.sqrt(x * x + z * z);
            BlockPos column = new BlockPos(site.getX() + x, top, site.getZ() + z);
            if (d > OUT || !level.hasChunkAt(column) || kept(level, column, top)) continue;
            int floor = top - ArenaRules.REEF_DEEP - Math.max(0, (int) Math.ceil(d - R - 0.5)) * ArenaRules.REEF_FALL;
            boolean inside = d <= R + 0.5;
            fill(level, column, floor, inside);
            if (!inside) continue;
            boolean ring = LairSites.ring(x, z, R) && !LairSites.gap(x, z), bar = ArenaRules.reefBar(x, z);
            if (ring || bar) {
                BlockState s = bar ? Blocks.SAND.defaultBlockState() : LairSites.bone(x, z) ? Blocks.BONE_BLOCK.defaultBlockState() : coral(x, z);
                for (int y = floor + 1; y <= top; y++) level.setBlock(column.atY(y), bar && y < top - 1 ? Blocks.SANDSTONE.defaultBlockState() : s, QUIET);
            } else if (d > 2 && level.getRandom().nextInt(GROWS) == 0) grow(level, column.atY(floor + 1));
        }
        return new BlockPos(site.getX(), top + 1, site.getZ());
    }

    /** Coral in patches of one colour. */
    private static BlockState coral(int x, int z) { return CORAL[Math.floorMod(Math.floorDiv(x + 40, 4) * 3 + Math.floorDiv(z + 40, 4) * 5, CORAL.length)].defaultBlockState(); }

    /** Brings a column's seabed up to {@code floor}; {@code inside} the ring it is dug down to that too, and cleared up to the sky. */
    private static void fill(ServerLevel level, BlockPos column, int floor, boolean inside) {
        int bed = bed(level, column.getX(), column.getZ());
        for (int y = Math.min(bed, floor) + 1; y <= floor; y++)
            level.setBlock(column.atY(y), (y > floor - SAND ? Blocks.SAND : Blocks.SANDSTONE).defaultBlockState(), QUIET);
        if (!inside) return;
        for (int y = floor + 1; y <= Math.max(column.getY(), bed); y++) {
            BlockPos p = column.atY(y);
            level.setBlock(p, y <= column.getY() ? SEA : Blocks.AIR.defaultBlockState(), QUIET);
        }
        if (bed < floor) return;
        BlockPos p = column.atY(floor);
        if (!level.getBlockState(p).is(BlockTags.SAND) && !level.getBlockState(p).is(Blocks.GRAVEL)) level.setBlock(p, Blocks.SAND.defaultBlockState(), QUIET);
        if (level.getBlockState(p.below()).canBeReplaced()) level.setBlock(p.below(), Blocks.SANDSTONE.defaultBlockState(), QUIET);
    }

    private static void grow(ServerLevel level, BlockPos p) {
        BlockState s = GROWTH[level.getRandom().nextInt(GROWTH.length)].defaultBlockState();
        if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED))
            s = s.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
        if (s.is(Blocks.SEA_PICKLE)) s = s.setValue(net.minecraft.world.level.block.SeaPickleBlock.PICKLES, 3);
        if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) level.setBlock(p, s, QUIET);
    }
}

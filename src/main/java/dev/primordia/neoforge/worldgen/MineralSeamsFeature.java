package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.galaxy.PlanetMinerals;
import dev.primordia.core.galaxy.PlanetMinerals.Mineral;
import dev.primordia.core.galaxy.SmallFinds;
import dev.primordia.core.terrain.Rise;
import dev.primordia.neoforge.voyage.Minerals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * The feature {@code primordia:mineral_seams}: a planet's own mineral ({@link PlanetMinerals}) wherever its rock is open
 * to a cave, a cliff's face or deep water. It reads and writes its own chunk only, so that a pruned chunk comes back the
 * same; a wall that opens only onto the next chunk is passed over.
 */
public class MineralSeamsFeature extends Feature<NoneFeatureConfiguration> {
    public MineralSeamsFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        Mineral mineral = Minerals.of(level.getLevel()).orElse(null);
        if (mineral == null) return false;
        BlockState seam = Minerals.set(mineral).seam().get().defaultBlockState();
        RandomSource r = context.random();
        int x0 = context.origin().getX() & ~15, z0 = context.origin().getZ() & ~15, low = level.getMinBuildHeight() + 6;
        int seams = 0, more = barren(level.getLevel()) ? PlanetMinerals.DEAD : 1;
        if (r.nextDouble() < PlanetMinerals.FLOOR) {
            int x = r.nextInt(16), z = r.nextInt(16), top = top(level, x0 + x, z0 + z);
            if (water(level, new BlockPos(x0 + x, top + PlanetMinerals.DEEP, z0 + z)) && lay(level, seam, r, x0, z0, x, top, z)) seams++;
        }
        for (int n = 0, rich = 0; n < PlanetMinerals.RICH_LOOKS && rich < PlanetMinerals.RICH_SEAMS; n++) {
            int x = r.nextInt(16), z = r.nextInt(16), y = low + r.nextInt(PlanetMinerals.RICH - low);
            if (y < top(level, x0 + x, z0 + z) - PlanetMinerals.UNDER && lay(level, seam, r, x0, z0, x, y, z)) rich++;
        }
        for (int n = 0; n < PlanetMinerals.LOOKS * more && seams < PlanetMinerals.SEAMS * more; n++) {
            int x = r.nextInt(16), z = r.nextInt(16), top = top(level, x0 + x, z0 + z) - PlanetMinerals.UNDER;
            if (top <= low) continue;
            int from = r.nextInt(100) < PlanetMinerals.HIGH ? Math.max(low, top - 40) : low;
            if (lay(level, seam, r, x0, z0, x, from + r.nextInt(top - from + 1), z)) seams++;
        }
        return seams > 0;
    }

    static boolean barren(net.minecraft.server.level.ServerLevel level) {
        return level instanceof PlanetLevel made ? made.recipe().life().isNone() : dev.primordia.neoforge.voyage.Planets.at(level).map(p -> p.life().isNone()).orElse(false);
    }

    /** The highest block of the land itself in a column, under any tree and water. */
    private static int top(WorldGenLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
    }

    private static boolean water(WorldGenLevel level, BlockPos pos) {
        return level.getFluidState(pos).is(FluidTags.WATER);
    }

    /** Lays a seam from this block along the open rock. False if the rock isn't open here. */
    private static boolean lay(WorldGenLevel level, BlockState seam, RandomSource r, int x0, int z0, int x, int y, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        if (!fits(level, x0, z0, x, y, z, pos)) return false;
        boolean rich = y < PlanetMinerals.RICH;
        int want = rich ? PlanetMinerals.SEAM + r.nextInt(PlanetMinerals.RICH_SEAM - PlanetMinerals.SEAM + 1) : 2 + r.nextInt(PlanetMinerals.SEAM - 1);
        for (int tries = 0, laid = 0; tries < (rich ? 32 : 16) && laid < want; tries++) {
            if (fits(level, x0, z0, x, y, z, pos)) {
                level.setBlock(pos.set(x0 + x, y, z0 + z), seam, Block.UPDATE_CLIENTS);
                laid++;
            }
            Direction d = Direction.getRandom(r);
            int nx = x + d.getStepX(), ny = y + d.getStepY(), nz = z + d.getStepZ();
            // Along the seam or on to more open rock, never off into the air or the depths of the rock.
            if (!in(nx, nz)) continue;
            if (level.getBlockState(pos.set(x0 + nx, ny, z0 + nz)).is(seam.getBlock()) || fits(level, x0, z0, nx, ny, nz, pos)) {
                x = nx;
                y = ny;
                z = nz;
            }
        }
        return true;
    }

    private static boolean in(int x, int z) {
        return x >= 0 && x < 16 && z >= 0 && z < 16;
    }

    /** Whether a block is the planet's own rock, open on some side, and neither on the ground walked over nor by a pad or a find. */
    private static boolean fits(WorldGenLevel level, int x0, int z0, int x, int y, int z, BlockPos.MutableBlockPos pos) {
        int top = top(level, x0 + x, z0 + z);
        boolean floor = y == top && water(level, pos.set(x0 + x, y + PlanetMinerals.DEEP, z0 + z));
        if (!floor && y > top - PlanetMinerals.UNDER || y <= level.getMinBuildHeight() + 5) return false;
        if (level.getLevel() instanceof PlanetLevel made && Rise.beneath(made.recipe().depth().rises(), x0 + x, y, z0 + z)) return false; // walked over, though it has a roof
        BlockState s = level.getBlockState(pos.set(x0 + x, y, z0 + z));
        if (!s.isSolidRender(level, pos) || s.hasBlockEntity() || s.getDestroySpeed(level, pos) < 0 || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)
                || s.getBlock() instanceof Minerals.SeamBlock) return false;
        boolean open = floor;
        for (Direction d : Direction.values()) {
            int nx = x + d.getStepX(), nz = z + d.getStepZ();
            if (open) break;
            if (!in(nx, nz)) continue;
            BlockState by = level.getBlockState(pos.set(x0 + nx, y + d.getStepY(), z0 + nz));
            open = by.isAir() || by.getFluidState().is(FluidTags.WATER) && !by.isSolid();
        }
        return open && !(level.getLevel() instanceof PlanetLevel made && SmallFinds.keptClear(made.recipe(), x0 + x, z0 + z));
    }
}

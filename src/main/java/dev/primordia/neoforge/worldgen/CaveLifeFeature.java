package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.galaxy.CaveLife;
import dev.primordia.core.galaxy.CaveLife.Garden;
import dev.primordia.core.galaxy.CaveLife.Hang;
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
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.List;

/**
 * The feature {@code primordia:cave_life}: patches of a planet's own cave garden ({@link CaveLife}) on the floors of its
 * caves, with what hangs over them. It reads and writes its own chunk only, so that a pruned chunk comes back the same.
 */
public class CaveLifeFeature extends Feature<NoneFeatureConfiguration> {
    public CaveLifeFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        Mineral mineral = Minerals.of(level.getLevel()).orElse(null);
        if (mineral == null) return false;
        return new Patches(level, context.random(), context.origin(), mineral, MineralSeamsFeature.barren(level.getLevel())).lay();
    }

    /** One chunk's patches. */
    static class Patches {
        final WorldGenLevel level;
        final RandomSource r;
        final int x0, z0, low;
        private final Garden garden;
        private final boolean dead;
        private final BlockState floor, light;
        private final List<Hang> hangs;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        Patches(WorldGenLevel level, RandomSource r, BlockPos origin, Mineral mineral, boolean dead) {
            this(level, r, origin, CaveLife.of(mineral), dead ? CaveLife.deadFloor(mineral) : CaveLife.of(mineral).floor(), dead);
        }

        Patches(WorldGenLevel level, RandomSource r, BlockPos origin, Garden garden, String floor, boolean dead) {
            this.level = level;
            this.r = r;
            this.dead = dead;
            x0 = origin.getX() & ~15;
            z0 = origin.getZ() & ~15;
            low = level.getMinBuildHeight() + 6;
            this.garden = garden;
            this.floor = StampPaintFeature.block(floor);
            light = StampPaintFeature.block(garden.light());
            hangs = dead ? CaveLife.dead(garden) : garden.hangs();
        }

        boolean lay() {
            int laid = 0;
            for (int n = dead ? CaveLife.DEAD_PATCHES : CaveLife.PATCHES; n > 0; n--) {
                int x = r.nextInt(16), z = r.nextInt(16), top = top(x, z) - PlanetMinerals.UNDER;
                if (top <= low) continue;
                int y = floorUnder(x, z, low + r.nextInt(top - low + 1), 24);
                if (y == NONE) continue;
                patch(x, y, z, 2 + r.nextInt(CaveLife.REACH - 1));
                laid++;
            }
            return laid > 0;
        }

        static final int NONE = Integer.MIN_VALUE;

        /** The highest block of the land itself in a column, under any tree and water. */
        int top(int x, int z) {
            return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x0 + x, z0 + z) - 1;
        }

        BlockState at(int x, int y, int z) {
            return level.getBlockState(pos.set(x0 + x, y, z0 + z));
        }

        /** Air, or the still water of a sunk cave. Never magma. */
        private boolean open(BlockState s) {
            return s.isAir() || s.is(Blocks.WATER) && s.getFluidState().isSource();
        }

        /** The floor at or under a height, no more than {@code reach} down, with room over it; {@link #NONE} if there is none. */
        int floorUnder(int x, int z, int from, int reach) {
            for (int y = from; y >= Math.max(low, from - reach); y--)
                if (open(at(x, y + 1, z)) && open(at(x, y + 2, z)) && rock(x, y, z)) return y;
            return NONE;
        }

        /** Whether a block is the planet's own rock, under the ground and clear of a pad or a find. */
        boolean rock(int x, int y, int z) {
            if (level.getLevel() instanceof PlanetLevel made && Rise.beneath(made.recipe().depth().rises(), x0 + x, y, z0 + z)) return false;
            if (y > top(x, z) - PlanetMinerals.UNDER || y < low) return false;
            BlockState s = at(x, y, z);
            return s.isSolidRender(level, pos) && !s.hasBlockEntity() && s.getDestroySpeed(level, pos) >= 0 && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES)
                    && !(s.getBlock() instanceof Minerals.SeamBlock) && !(level.getLevel() instanceof PlanetLevel made && SmallFinds.keptClear(made.recipe(), x0 + x, z0 + z));
        }

        void set(int x, int y, int z, BlockState s) {
            level.setBlock(pos.set(x0 + x, y, z0 + z), s, Block.UPDATE_CLIENTS);
        }

        void patch(int mx, int my, int mz, int reach) {
            for (int x = Math.max(0, mx - reach); x <= Math.min(15, mx + reach); x++) for (int z = Math.max(0, mz - reach); z <= Math.min(15, mz + reach); z++) {
                double far = Math.hypot(x - mx, z - mz);
                if (far > reach + 0.4 || far > reach - 0.8 && r.nextBoolean()) continue;
                int y = floorUnder(x, z, my + 2, 5);
                if (y == NONE) continue;
                if (r.nextDouble() < CaveLife.GLOW) {
                    set(x, y, z, light);
                    continue;
                }
                set(x, y, z, floor);
                if (r.nextDouble() < (dead ? CaveLife.DEAD_GROWN : CaveLife.GROWN)) grow(x, y + 1, z);
                if (r.nextDouble() < (dead ? 0.08 : 0.16)) hang(x, y + 2, z);
            }
        }

        void grow(int x, int y, int z) {
            boolean wet = level.getFluidState(pos.set(x0 + x, y, z0 + z)).is(FluidTags.WATER);
            BlockState plant;
            if (dead || r.nextInt(6) == 0) {
                plant = garden.stands() ? crystal(Direction.UP, wet) : drip(Direction.UP, DripstoneThickness.TIP, wet);
            } else if (wet) {
                plant = StampPaintFeature.block(CaveLife.WET.get(r.nextInt(CaveLife.WET.size())));
                if (plant.hasProperty(SeaPickleBlock.PICKLES)) plant = plant.setValue(SeaPickleBlock.PICKLES, 1 + r.nextInt(4));
            } else plant = StampPaintFeature.block(garden.plants().get(r.nextInt(garden.plants().size())));
            if (plant.canSurvive(level, pos.set(x0 + x, y, z0 + z))) set(x, y, z, plant);
        }

        private static BlockState crystal(Direction way, boolean wet) {
            return Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(AmethystClusterBlock.FACING, way).setValue(AmethystClusterBlock.WATERLOGGED, wet);
        }

        private static BlockState drip(Direction way, DripstoneThickness thick, boolean wet) {
            return Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(PointedDripstoneBlock.TIP_DIRECTION, way).setValue(PointedDripstoneBlock.THICKNESS, thick)
                    .setValue(PointedDripstoneBlock.WATERLOGGED, wet);
        }

        /** Something from the roof over a spot, if there is one within reach and it is rock. */
        private void hang(int x, int from, int z) {
            int roof = from;
            while (roof < from + 14 && open(at(x, roof, z))) roof++;
            if (roof >= from + 14 || !rock(x, roof, z)) return;
            int room = roof - from, y = roof - 1;
            if (room < 2) return;
            boolean wet = level.getFluidState(pos.set(x0 + x, y, z0 + z)).is(FluidTags.WATER);
            Hang h = hangs.get(r.nextInt(hangs.size()));
            if (wet && h.alive()) return;
            int length = Math.min(room - 1, 1 + r.nextInt(5));
            switch (h) {
                case CRYSTAL -> set(x, y, z, crystal(Direction.DOWN, wet));
                case DRIPSTONE -> {
                    if (length >= 2) set(x, y--, z, drip(Direction.DOWN, DripstoneThickness.FRUSTUM, wet));
                    set(x, y, z, drip(Direction.DOWN, DripstoneThickness.TIP, level.getFluidState(pos.set(x0 + x, y, z0 + z)).is(FluidTags.WATER)));
                }
                case BLOSSOM -> set(x, y, z, Blocks.SPORE_BLOSSOM.defaultBlockState());
                case ROOTS -> set(x, y, z, Blocks.HANGING_ROOTS.defaultBlockState());
                case BERRIES, VINES -> {
                    boolean berries = h == Hang.BERRIES;
                    for (int i = 1; i <= length; i++, y--) {
                        boolean tip = i == length;
                        BlockState s = (berries ? tip ? Blocks.CAVE_VINES : Blocks.CAVE_VINES_PLANT : tip ? Blocks.WEEPING_VINES : Blocks.WEEPING_VINES_PLANT).defaultBlockState();
                        if (berries) s = s.setValue(CaveVines.BERRIES, r.nextInt(4) == 0);
                        // Grown as far as it will: a chunk nobody touches should not be changed by its plants.
                        if (s.hasProperty(BlockStateProperties.AGE_25)) s = s.setValue(BlockStateProperties.AGE_25, 25);
                        set(x, y, z, s);
                    }
                }
            }
        }
    }
}

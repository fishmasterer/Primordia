package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.terrain.StampField;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.Optional;

/**
 * The feature {@code primordia:stamp_paint}: once a chunk's ground is shaped, lays each stamp's own blocks on it and
 * stands lava or water in the bowls that hold some (docs/planet-terrain-plan.md, layer 2, stamp materials). A planet's
 * biome places it once a chunk, first of all its features, so plants and ores come after and sit on the new blocks.
 *
 * <p>It reads the planet's terrain script out of the world's own generator, so the blocks always lie on the very
 * stamps that shaped the ground. In a world with no terrain script it does nothing. A script with a dressing, as rolled
 * planets have, is laid by {@link PlanetDresser} instead.
 */
public class StampPaintFeature extends Feature<NoneFeatureConfiguration> {
    public StampPaintFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    /**
     * The terrain script function a world's generator shapes its ground with, if it has one. A short walk of the
     * generator's depth function, done once a chunk.
     */
    public static Optional<TerrainScriptFunction> script(RandomState random) {
        TerrainScriptFunction[] found = new TerrainScriptFunction[1];
        random.router().depth().mapAll(f -> {
            if (f instanceof TerrainScriptFunction t) found[0] = t;
            return f;
        });
        return Optional.ofNullable(found[0]);
    }

    /** A block by its id; stone for an id no block has, so a typo shows up as stone and not as a hole. */
    static BlockState block(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        Block b = key == null ? Blocks.STONE : BuiltInRegistries.BLOCK.getOptional(key).orElse(Blocks.STONE);
        return b.defaultBlockState();
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ServerLevel server = level.getLevel();
        Optional<TerrainScriptFunction> script = script(server.getChunkSource().randomState());
        if (script.isEmpty()) return false;
        int x0 = context.origin().getX() & ~15, z0 = context.origin().getZ() & ~15;
        if (script.get().dress().isPresent()) {
            new PlanetDresser(level, context.chunkGenerator(), server.getChunkSource().randomState(), script.get(), x0 >> 4, z0 >> 4).dress();
            return true;
        }
        boolean any = false;
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
            any |= column(level, script.get().field(), script.get()::plainGround, x0 + dx, z0 + dz, Heightmap.Types.OCEAN_FLOOR_WG);
        }
        return any;
    }

    /** The plain ground's height at a spot. */
    @FunctionalInterface
    public interface Plain {
        double at(int x, int z);
    }

    /**
     * Paints and fills one column. Only rock is repainted (never air, a fluid or bedrock), and a fluid only goes into
     * air, from the ground up to its level.
     *
     * @param heights the height map that finds the ground under any sea: OCEAN_FLOOR_WG while a chunk is being made
     */
    public static boolean column(WorldGenLevel level, StampField field, Plain plain, int x, int z, Heightmap.Types heights) {
        StampField.Painted paint = field.paint(x, z);
        StampField.Filled fill = field.fill(x, z);
        if (paint == null && fill == null) return false;
        int top = level.getHeight(heights, x, z) - 1;
        if (top <= level.getMinBuildHeight()) return false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, top, z);
        boolean changed = false;
        if (paint != null) {
            BlockState state = block(paint.block());
            // Down from the surface through the stamp's depth of rock. Air on the way (an overhang, a cave mouth) is
            // passed over and does not use the depth up.
            int painted = 0;
            for (int y = top; painted < paint.depth() && y > top - paint.depth() - 8 && y > level.getMinBuildHeight(); y--) {
                pos.setY(y);
                BlockState there = level.getBlockState(pos);
                if (there.isAir() || !there.getFluidState().isEmpty() || there.is(Blocks.BEDROCK)) continue;
                level.setBlock(pos, state, Block.UPDATE_CLIENTS);
                painted++;
                changed = true;
            }
        }
        return changed | fill(level, fill, plain, x, z);
    }

    /** Stands a bowl's lava or water in one column. */
    static boolean fill(WorldGenLevel level, StampField.Filled fill, Plain plain, int x, int z) {
        if (fill == null) return false;
        BlockState fluid = block(fill.block());
        int surface = (int) Math.floor(plain.at((int) fill.centreX(), (int) fill.centreZ()) + fill.above());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, surface, z);
        boolean changed = false;
        // Down from the fluid's level to the ground: only open air is filled, and ground above the level stays dry.
        for (int y = Math.min(surface, level.getMaxBuildHeight() - 1); y > level.getMinBuildHeight() && y > surface - 96; y--) {
            pos.setY(y);
            if (!level.getBlockState(pos).isAir()) break;
            level.setBlock(pos, fluid, Block.UPDATE_CLIENTS);
            changed = true;
        }
        return changed;
    }
}

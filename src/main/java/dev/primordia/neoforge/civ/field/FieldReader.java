package dev.primordia.neoforge.civ.field;

import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.terrain.StampField;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.Tags;

/** Reads what a square of the map is like, for its battlefield. From the world's noise, so nothing has to be loaded and nothing built there counts. */
final class FieldReader {
    private FieldReader() {}

    private static final int STEP = 32;

    static FieldPlace read(ServerLevel level, int squareX, int squareZ) {
        var chunks = level.getChunkSource();
        var generator = chunks.getGenerator();
        var random = chunks.randomState();
        int[] lands = new int[FieldLand.values().length];
        int n = 0, sea = 0, wet = 0, dry = 0;
        double woods = 0, sum = 0, squares = 0;
        for (int i = STEP / 2; i < FieldRules.SQUARE; i += STEP) for (int j = STEP / 2; j < FieldRules.SQUARE; j += STEP) {
            int x = squareX * FieldRules.SQUARE + i, z = squareZ * FieldRules.SQUARE + j;
            int y = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
            Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler());
            n++;
            if (biome.is(BiomeTags.IS_OCEAN)) {
                sea++;
                continue;
            }
            if (biome.is(BiomeTags.IS_BEACH)) sea++;
            else if (biome.is(BiomeTags.IS_RIVER) || y < generator.getSeaLevel()) wet++;
            if (biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_JUNGLE)) woods++;
            else if (biome.is(BiomeTags.IS_SAVANNA) || biome.is(Tags.Biomes.IS_SWAMP)) woods += 0.5;
            lands[land(biome, new BlockPos(x, y, z)).ordinal()]++;
            dry++;
            sum += y;
            squares += (double) y * y;
        }
        FieldLand most = FieldLand.MEADOW;
        for (FieldLand l : FieldLand.values()) if (lands[l.ordinal()] > lands[most.ordinal()]) most = l;
        // A coast where the sea takes a good part of the square, unless the land is of a kind that should show.
        if (sea * 6 >= n && (most == FieldLand.MEADOW || most == FieldLand.FOREST)) most = FieldLand.COAST;
        double spread = dry == 0 ? 0 : Math.sqrt(Math.max(0, squares / dry - sum / dry * (sum / dry)));
        long seed = StampField.mix(level.getSeed() ^ StampField.mix(squareX * 0xC2B2AE3D27D4EB4FL + 1) ^ StampField.mix(squareZ * 0xD6E8FEB86659FD93L + 2));
        return new FieldPlace(most, Math.min(1, spread / 14), wet + sea > 0, dry == 0 ? 0 : woods / dry, seed);
    }

    private static FieldLand land(Holder<Biome> b, BlockPos at) {
        if (b.is(BiomeTags.IS_BADLANDS)) return FieldLand.BADLANDS;
        if (b.is(Tags.Biomes.IS_DESERT)) return FieldLand.DESERT;
        if (b.is(Tags.Biomes.IS_SWAMP)) return FieldLand.SWAMP;
        if (b.is(BiomeTags.IS_JUNGLE)) return FieldLand.JUNGLE;
        if (b.is(BiomeTags.IS_SAVANNA)) return FieldLand.SAVANNA;
        if (b.is(Tags.Biomes.IS_SNOWY) || b.value().coldEnoughToSnow(at)) return FieldLand.SNOW;
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA)) return FieldLand.FOREST;
        return FieldLand.MEADOW;
    }
}

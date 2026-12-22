package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.terrain.TerrainScript;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.List;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.stream.Stream;

/**
 * The biomes of a rolled planet with regions: one for each ({@link dev.primordia.core.terrain.Region}), from its floor
 * to its sky. They differ only in the colours a client is told to give them ({@link PlanetAir}), so the planet's
 * creatures, ores and caves are the same in all of them.
 */
public final class RegionBiomes extends BiomeSource {
    static final MapCodec<RegionBiomes> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Biome.CODEC.listOf().fieldOf("biomes").forGetter(s -> s.biomes),
            TerrainScriptFunction.SCRIPT.codec().fieldOf("script").forGetter(s -> s.script)
    ).apply(i, RegionBiomes::new));

    private static final int SLOTS = 4096;

    private final List<Holder<Biome>> biomes;
    private final TerrainScript script;
    private final Ground ground;
    private final DressingField dress;
    /** Columns lately asked for, as a chunk asks for each one at a hundred heights: the column, then its region, then a 1. */
    private final AtomicLongArray known = new AtomicLongArray(SLOTS);

    /** @param biomes the planet's own ground's, then each region's */
    RegionBiomes(List<Holder<Biome>> biomes, TerrainScript script) {
        if (biomes.size() != script.regions().size() + 1) throw new IllegalArgumentException(biomes.size() + " biomes for " + script.regions().size() + " regions");
        this.biomes = List.copyOf(biomes);
        this.script = script;
        this.ground = new Ground(script);
        this.dress = new DressingField(ground.field());
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return biomes.stream();
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        return biomes.get(region(x, z));
    }

    /** Which region a {@code rolled_*} biome is for: 0 for the planet's own ground, and for any other biome. */
    public static int regionOf(Holder<Biome> biome) {
        String name = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
        for (int i = 1; i <= dev.primordia.core.terrain.Region.MOST; i++) if (name.startsWith("rolled_") && name.endsWith("_" + (i + 1))) return i;
        return 0;
    }

    /** Which region a column is in, by its place in four-block steps: 0 for the planet's own ground. */
    int region(int x, int z) {
        long column = (x & 0xFFFFFFL) << 24 | z & 0xFFFFFFL;
        int slot = (z & 63) << 6 | x & 63;
        long held = known.get(slot);
        if ((held & 1) == 0 || held >>> 8 != column) {
            int bx = QuartPos.toBlock(x) + 2, bz = QuartPos.toBlock(z) + 2;
            held = column << 8 | (long) dress.region(bx, bz, ground.height(bx, bz)) << 1 | 1;
            known.set(slot, held);
        }
        return (int) (held >>> 1 & 127);
    }
}

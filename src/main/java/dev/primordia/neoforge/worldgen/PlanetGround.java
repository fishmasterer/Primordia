package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.terrain.PlanetDepth;
import dev.primordia.core.terrain.TerrainScript;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.ArrayList;
import java.util.List;

import static net.minecraft.world.level.levelgen.DensityFunctions.add;
import static net.minecraft.world.level.levelgen.DensityFunctions.constant;
import static net.minecraft.world.level.levelgen.DensityFunctions.max;
import static net.minecraft.world.level.levelgen.DensityFunctions.min;
import static net.minecraft.world.level.levelgen.DensityFunctions.mul;
import static net.minecraft.world.level.levelgen.DensityFunctions.noise;
import static net.minecraft.world.level.levelgen.DensityFunctions.yClampedGradient;

/**
 * Builds a planet's generator in code from its {@link PlanetRecipe}: the same shape of ground the story planets' data
 * files describe (docs/planet-terrain-plan.md), with nothing registered and nothing written to a data pack.
 *
 * <p>What it borrows is already in every world: the game's cave functions, and Hush's four noises, which are only
 * patterns. The planet's own seed ({@link PlanetLevel#getSeed}) turns them into ground no other planet has.
 *
 * <p>A planet's biome may only place features that stay inside their own chunk, or a pruned chunk would not come back
 * the same. Ores here are the noise-placed veins for that reason.
 */
public final class PlanetGround {
    private PlanetGround() {}

    static final int MIN_Y = -64, HEIGHT = 384;

    /** The dimension a planet's level is built from: a dimension type that suits it and its own generator. */
    public static LevelStem stem(RegistryAccess access, PlanetRecipe r) {
        ResourceLocation archetype = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, r.archetype());
        // An archetype may bring a dimension type of its own; the rest go by whether the planet has air.
        ResourceLocation air = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, r.airless() ? "planet_airless" : "planet_air");
        var types = access.lookupOrThrow(Registries.DIMENSION_TYPE);
        var type = types.get(ResourceKey.create(Registries.DIMENSION_TYPE, archetype)).orElseGet(() -> types.getOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, air)));
        return new LevelStem(type, new NoiseBasedChunkGenerator(biomes(access, r), Holder.direct(settings(access, r))));
    }

    /** The biome of a planet's own ground, then one for each of its regions; just the first if it has none, or its archetype has no biomes for them. */
    static List<ResourceLocation> biomeIds(RegistryAccess access, PlanetRecipe r) {
        var registry = access.registryOrThrow(Registries.BIOME);
        List<ResourceLocation> out = new ArrayList<>(List.of(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, r.archetype())));
        for (int i = 0; i < r.script().regions().size(); i++) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, r.archetype() + "_" + (i + 2));
            if (!registry.containsKey(id)) return out.subList(0, 1);
            out.add(id);
        }
        return out;
    }

    private static BiomeSource biomes(RegistryAccess access, PlanetRecipe r) {
        var lookup = access.lookupOrThrow(Registries.BIOME);
        List<Holder<Biome>> biomes = new ArrayList<>();
        for (ResourceLocation id : biomeIds(access, r)) biomes.add(lookup.getOrThrow(ResourceKey.create(Registries.BIOME, id)));
        return biomes.size() == 1 ? new FixedBiomeSource(biomes.getFirst()) : new RegionBiomes(biomes, r.script());
    }

    public static NoiseGeneratorSettings settings(RegistryAccess access, PlanetRecipe r) {
        PlanetRecipe.Palette p = r.palette();
        return new NoiseGeneratorSettings(NoiseSettings.create(MIN_Y, HEIGHT, 1, 2), block(p.rock()), block(r.fluid()), router(access, r),
                surface(p), List.of(), r.seaLevel(), true, false, true, false);
    }

    private static BlockState block(String id) {
        return StampPaintFeature.block(id);
    }

    private static SurfaceRules.RuleSource surface(PlanetRecipe.Palette p) {
        return SurfaceRules.sequence(
                SurfaceRules.ifTrue(SurfaceRules.verticalGradient("minecraft:bedrock_floor", VerticalAnchor.bottom(), VerticalAnchor.aboveBottom(5)),
                        SurfaceRules.state(net.minecraft.world.level.block.Blocks.BEDROCK.defaultBlockState())),
                SurfaceRules.ifTrue(SurfaceRules.ON_FLOOR, SurfaceRules.state(block(p.surface()))),
                SurfaceRules.ifTrue(SurfaceRules.UNDER_FLOOR, SurfaceRules.state(block(p.under()))));
    }

    private static NoiseRouter router(RegistryAccess access, PlanetRecipe r) {
        HolderGetter<NormalNoise.NoiseParameters> noises = access.lookupOrThrow(Registries.NOISE);
        PlanetRecipe.Ground g = r.ground();
        TerrainScript script = r.script();

        // The ground's height, in the game's offset units: ground at y = 128 + 128 * offset.
        DensityFunction plain = add(constant((g.height() - 128) / 128), add(
                mul(constant(g.swell() / 128), noise(hush(noises, "base"), 1, 0)),
                mul(constant(g.hills() / 128), noise(hush(noises, "hills"), 1, 0))));
        DensityFunction offset = DensityFunctions.cache2d(new TerrainScriptFunction(plain, new DensityFunction.NoiseHolder(hush(noises, "stamps")), script));
        DensityFunction depth = add(offset, yClampedGradient(-64, 320, 1.5, -1.5));

        // Solid ground with rough edges, but level and closed on a landing pad.
        DensityFunction open = DensityFunctions.cache2d(new OpenGroundFunction(script.pads()));
        DensityFunction closed = mul(constant(10), add(constant(1), mul(constant(-1), open)));
        DensityFunction solid = add(mul(constant(16), depth), mul(open, mul(constant(g.rough()), noise(hush(noises, "rough"), 1, 1))));

        // The game's caves, as Hush has them, bent by the planet's own numbers; one with none has them unbent.
        PlanetDepth.Caves c = r.depth().caves();
        DensityFunction entrances = bent(c.mouths(), add(cave(access, "entrances"), closed));
        DensityFunction layer = mul(constant(4), noise(minecraft(noises, "cave_layer"), 1, 8).square());
        DensityFunction cheese = add(layer, add(add(constant(0.27 + c.halls()), noise(minecraft(noises, "cave_cheese"), c.wide(), 2 / 3.0 * c.tall())).clamp(-1, 1),
                add(constant(1.5), mul(constant(-0.64), solid)).clamp(0, 0.5)));
        DensityFunction pillars = cave(access, "pillars");
        DensityFunction under = max(
                min(min(cheese, entrances), bent(c.tunnels(), add(cave(access, "spaghetti_2d"), cave(access, "spaghetti_roughness_function")))),
                DensityFunctions.rangeChoice(pillars, -1000000, 0.03, constant(-1000000), pillars));
        DensityFunction rock = DensityFunctions.rangeChoice(solid, -1000000, 1.5625, min(solid, mul(constant(5), entrances)), under);
        DensityFunction shape = mul(constant(0.64), DensityFunctions.interpolated(DensityFunctions.blendDensity(slide(rock)))).squeeze();
        DensityFunction density = min(shape, bent(c.threads(), add(cave(access, "noodle"), closed)));
        // Land over the land, exact to the block, and never hollowed by the caves.
        if (!r.depth().rises().isEmpty()) density = max(density, new RiseFunction(r.depth().rises()));

        // Ore veins are the game's own, placed by noise.
        NoiseRouter home = access.registryOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).noiseRouter();
        DensityFunction none = DensityFunctions.zero();
        return new NoiseRouter(none, none, none, none, none, none, none, none, depth, none, slide(mul(constant(16), depth)), density,
                home.veinToggle(), home.veinRidged(), home.veinGap());
    }

    private static DensityFunction bent(double by, DensityFunction f) {
        return by == 0 ? f : add(constant(by), f);
    }

    /** Fades the ground out at the top of the world and closes it at the bottom, with the overworld's numbers. */
    private static DensityFunction slide(DensityFunction f) {
        DensityFunction top = add(constant(0.078125), f);
        DensityFunction faded = add(constant(-0.078125), mul(yClampedGradient(240, 256, 1, 0), top));
        return add(constant(0.1171875), mul(yClampedGradient(-64, -40, 0, 1), add(constant(-0.1171875), faded)));
    }

    private static Holder<NormalNoise.NoiseParameters> hush(HolderGetter<NormalNoise.NoiseParameters> noises, String name) {
        return noises.getOrThrow(ResourceKey.create(Registries.NOISE, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hush/" + name)));
    }

    private static Holder<NormalNoise.NoiseParameters> minecraft(HolderGetter<NormalNoise.NoiseParameters> noises, String name) {
        return noises.getOrThrow(ResourceKey.create(Registries.NOISE, ResourceLocation.withDefaultNamespace(name)));
    }

    private static DensityFunction cave(RegistryAccess access, String name) {
        return new DensityFunctions.HolderHolder(access.lookupOrThrow(Registries.DENSITY_FUNCTION)
                .getOrThrow(ResourceKey.create(Registries.DENSITY_FUNCTION, ResourceLocation.withDefaultNamespace("overworld/caves/" + name))));
    }
}

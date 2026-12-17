package dev.primordia.neoforge.test;

import dev.primordia.core.wild.spawn.Habitats;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Wild spawning from habitat files: the files load, every biome keeps its four species, the probe finds ground. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WildSpawnGameTests {
    private WildSpawnGameTests() {}

    /** Shipped habitat files load with no problems, and overworld and Nether biomes each get land slots 0 to 3. */
    @GameTest(template = "floor")
    public static void habitatsLoadAndKeepFourSpecies(GameTestHelper helper) {
        var report = ContentPipeline.INSTANCE.report("habitats").orElseThrow();
        helper.assertTrue(report.ok(), "Habitat problems: " + report.problems());
        helper.assertTrue(Habitats.REGISTRY.contains("primordia:overworld_fallback")
                && Habitats.REGISTRY.contains("primordia:nether_fallback"), "Fallbacks missing: " + Habitats.REGISTRY.ids());
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for (String id : List.of("minecraft:plains", "minecraft:jungle", "minecraft:deep_ocean", "minecraft:nether_wastes",
                "minecraft:soul_sand_valley")) {
            var holder = biomes.getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(id)));
            var r = Habitats.resolve(SpawnProbe.biomeId(holder), SpawnProbe.biomeTags(holder));
            var slots = r.niches().stream().filter(n -> n.context() == Niche.Context.LAND).map(Niche::slot).sorted().toList();
            helper.assertTrue(slots.equals(List.of(0, 1, 2, 3)), id + " land slots " + slots + " from " + r.sources());
        }
        helper.succeed();
    }

    /** The probe finds the floor as a land point, and a pool as water and surface points. */
    @GameTest(template = "floor")
    public static void probeFindsGroundAndWater(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        for (int y = 1; y <= 2; y++) { // a two-deep pool walled with glass on the stone floor
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    if (dx != 0 || dz != 0) helper.setBlock(new BlockPos(3 + dx, y, 3 + dz), Blocks.GLASS);
            helper.setBlock(new BlockPos(3, y, 3), Blocks.WATER);
        }
        var points = SpawnProbe.points(helper.getLevel(), at.getX(), at.getZ(), at.getY() - 4, at.getY() + 4);
        helper.assertTrue(points.stream().anyMatch(p -> p.context() == Niche.Context.LAND), "No land point in " + points);
        BlockPos pool = helper.absolutePos(new BlockPos(3, 1, 3));
        var water = SpawnProbe.points(helper.getLevel(), pool.getX(), pool.getZ(), pool.getY() - 6, pool.getY() + 4);
        helper.assertTrue(water.stream().anyMatch(p -> p.context() == Niche.Context.SURFACE), "No surface point in " + water);
        helper.assertTrue(water.stream().anyMatch(p -> p.context() == Niche.Context.WATER && p.depth() >= 2), "No water point in " + water);
        helper.succeed();
    }
}

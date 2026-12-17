package dev.primordia.neoforge.test;

import dev.primordia.core.wild.spawn.Habitats;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.core.wild.spawn.SpawnRules;
import dev.primordia.core.wild.spawn.SpawnerRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import dev.primordia.neoforge.wild.spawn.WildMark;
import dev.primordia.neoforge.wild.spawn.WildSpawner;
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
        for (String id : List.of("minecraft:plains", "minecraft:jungle", "minecraft:birch_forest", "minecraft:badlands",
                "minecraft:snowy_taiga", "minecraft:swamp", "minecraft:windswept_hills", "minecraft:nether_wastes",
                "minecraft:soul_sand_valley", "minecraft:crimson_forest")) {
            var holder = biomes.getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(id)));
            var r = dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(helper.getLevel(), holder);
            var slots = r.niches().stream().filter(n -> n.context() == Niche.Context.LAND && n.slot() >= 0).map(Niche::slot).sorted().toList();
            helper.assertTrue(slots.equals(List.of(0, 1, 2, 3)), id + " keeps its four species, slots " + slots + " from " + r.sources());
        }
        for (String id : List.of("minecraft:mushroom_fields", "minecraft:deep_dark")) {
            var holder = biomes.getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(id)));
            helper.assertTrue(dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(helper.getLevel(), holder).niches().isEmpty(), id + " stays empty");
        }
        var plains = dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(helper.getLevel(),
                biomes.getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.parse("minecraft:plains"))));
        helper.assertTrue(plains.niches().stream().anyMatch(n -> n.id().equals("pale_crawlers") && n.slot() < 0),
                "Caves add their own crawlers under the plains");
        var soul = Habitats.resolve("minecraft:soul_sand_valley", t -> t.equals("minecraft:is_nether"));
        helper.assertTrue(soul.density() == 0.5, "Soul sand valley is sparse: " + soul.density());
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

    static Niche landNiche(int herd) {
        return new Niche("test_grazers", 1, Niche.Context.LAND, Niche.Bucket.COMMON, 1, herd, herd, java.util.Set.of(), java.util.Set.of(),
                Niche.Where.ANY, Niche.Rhythm.DIURNAL, Niche.Body.ANY);
    }

    static List<CreatureEntity> herdAt(GameTestHelper helper, BlockPos rel, int size, long seed) {
        BlockPos at = helper.absolutePos(rel);
        var point = SpawnProbe.points(helper.getLevel(), at.getX(), at.getZ(), at.getY() - 2, at.getY() + 2).stream()
                .filter(p -> p.context() == Niche.Context.LAND).findFirst().orElseThrow();
        var herd = WildSpawner.spawnHerd(helper.getLevel(), new SpawnRules.Pick(landNiche(size), point, size),
                new BlockPos(at.getX(), point.y(), at.getZ()), seed);
        herd.forEach(c -> c.setNoAi(true));
        return herd;
    }

    /** The spawner refills land: a herd of one species, all marked with one herd id, its third member the alpha. */
    @GameTest(template = "floor")
    public static void spawnerPlacesAMarkedHerd(GameTestHelper helper) {
        var herd = herdAt(helper, new BlockPos(3, 1, 3), 3, 12345);
        helper.assertTrue(herd.size() == 3, "Herd size " + herd.size());
        long id = herd.get(0).wildMark().herd;
        for (var c : herd) {
            helper.assertTrue(c.wildMark() != null && c.wildMark().herd == id && c.wildMark().niche.equals("test_grazers"), "Every member is marked");
            helper.assertTrue(c.genome().get().id().equals(herd.get(0).genome().get().id()), "A herd is one species");
        }
        helper.assertTrue(herd.get(2).isAlpha(), "The third member leads as alpha");
        herd.forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** Herds are counted per herd, and the land cap stops a pass once four are close. */
    @GameTest(template = "floor")
    public static void herdCapHolds(GameTestHelper helper) {
        List<CreatureEntity> all = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) all.addAll(herdAt(helper, new BlockPos(1 + (i % 2) * 4, 1, 1 + (i / 2) * 4), 1, 1000 + i));
        BlockPos c = helper.absolutePos(new BlockPos(3, 1, 3));
        var census = WildSpawner.census(helper.getLevel(), c.getX(), c.getZ());
        helper.assertTrue(census.herds.getOrDefault(Niche.Context.LAND, 0) >= 4, "Counted herds " + census.herds);
        helper.assertTrue(census.creatures >= 4, "Counted creatures " + census.creatures);
        helper.assertFalse(SpawnerRules.hasRoom(Niche.Context.LAND, census.herds, census.creatures, 1.0, SpawnerRules.Config.DEFAULT),
                "No room for a fifth land herd");
        helper.assertTrue(SpawnerRules.hasRoom(Niche.Context.WATER, census.herds, census.creatures, 1.0, SpawnerRules.Config.DEFAULT),
                "Water schools are counted apart");
        all.forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    /** A day-old herd with nobody near goes; owned, nest, remembered and fighting creatures stay. */
    @GameTest(template = "floor", batch = "wild_despawn")
    public static void farHerdRemovedKeepersStay(GameTestHelper helper) {
        var level = helper.getLevel();
        // Mock players from finished tests in earlier batches stay in the level; this batch runs alone, so clear them.
        for (var p : List.copyOf(level.players()))
            if (p.getGameProfile().getName().equals("test-mock-player")) p.discard();
        long old = level.getGameTime() - SpawnerRules.DAY_TICKS - 100;
        var herd = herdAt(helper, new BlockPos(3, 1, 3), 3, 777);
        for (var c : herd) c.setWildMark(new WildMark(777, "test_grazers", Niche.Context.LAND, old));
        helper.assertTrue(WildSpawner.shouldDespawn(herd.get(0), level), "An old herd with nobody near is removed: kept "
                + WildSpawner.keepReason(herd.get(0), level) + ", nearest " + level.getNearestPlayer(herd.get(0), -1.0)
                + ", age " + (level.getGameTime() - herd.get(0).wildMark().spawnedAt));
        helper.assertTrue(WildSpawner.shouldDespawn(herd.get(2), level), "Its alpha rotates out with it");
        CreatureEntity fresh = herd.get(1);
        fresh.setWildMark(new WildMark(777, "test_grazers", Niche.Context.LAND, level.getGameTime()));
        helper.assertFalse(WildSpawner.shouldDespawn(fresh, level), "A fresh herd waits for the far timer");
        for (int i = 0; i < SpawnerRules.FAR_TICKS; i++) WildSpawner.shouldDespawn(fresh, level);
        helper.assertTrue(WildSpawner.shouldDespawn(fresh, level), "Nobody within 96 blocks for 30 seconds removes it");

        CreatureEntity nest = herdAt(helper, new BlockPos(1, 1, 5), 1, 778).get(0);
        nest.setWildMark(new WildMark(778, "x", Niche.Context.LAND, old));
        nest.setHomeNest(nest.blockPosition());
        helper.assertFalse(WildSpawner.shouldDespawn(nest, level), "Nest members are never removed");
        CreatureEntity remembered = herdAt(helper, new BlockPos(5, 1, 5), 1, 779).get(0);
        remembered.setWildMark(new WildMark(779, "x", Niche.Context.LAND, old));
        remembered.remember();
        helper.assertFalse(WildSpawner.shouldDespawn(remembered, level), "A creature someone fed is kept for a while");
        CreatureEntity owned = herdAt(helper, new BlockPos(5, 1, 1), 1, 780).get(0);
        owned.setWildMark(new WildMark(780, "x", Niche.Context.LAND, old));
        owned.setTame(true, false);
        helper.assertFalse(WildSpawner.shouldDespawn(owned, level), "Owned creatures are never removed");
        herd.forEach(net.minecraft.world.entity.Entity::discard);
        nest.discard();
        remembered.discard();
        owned.discard();
        helper.succeed();
    }

    /** Existing worlds: plain wild creatures saved before the spawner get the mark; nest members don't. */
    @GameTest(template = "floor")
    public static void oldWorldWildlifeDrains(GameTestHelper helper) {
        var level = helper.getLevel();
        CreatureEntity plain = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        CreatureEntity nest = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(4, 1, 4));
        nest.setHomeNest(nest.blockPosition());
        for (CreatureEntity c : List.of(plain, nest)) {
            c.setNoAi(true);
            var tag = new net.minecraft.nbt.CompoundTag();
            c.saveWithoutId(tag);
            tag.remove("WildSpawnVersion");
            tag.remove("WildSpawn");
            tag.putBoolean("PersistenceRequired", false); // the test helper pins what it spawns; natural wildlife isn't
            CreatureEntity loaded = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
            loaded.load(tag);
            helper.assertTrue((loaded.wildMark() != null) == (c == plain),
                    (c == plain ? "An old plain wild creature should drain" : "An old nest member should stay") + ", mark " + loaded.wildMark());
            c.discard();
        }
        helper.succeed();
    }
}

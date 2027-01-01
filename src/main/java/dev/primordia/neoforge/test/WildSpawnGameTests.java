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
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import net.minecraft.world.phys.Vec3;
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

    /** Wild creatures get a colour morph within their species, and keep it through a save. */
    @GameTest(template = "floor")
    public static void wildCreaturesVaryInColour(GameTestHelper helper) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        c.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(c.blockPosition()), net.minecraft.world.entity.MobSpawnType.NATURAL, null);
        int v = c.colourVariant();
        helper.assertTrue(v >= 0, "A wild spawn gets a colour variant");
        var tag = new net.minecraft.nbt.CompoundTag();
        c.saveWithoutId(tag);
        CreatureEntity copy = Primordia.CREATURE.get().create(helper.getLevel());
        copy.load(tag);
        helper.assertTrue(copy.colourVariant() == v, "The variant survives a save: " + copy.colourVariant() + " vs " + v);
        var old = tag.copy();
        old.getCompound(dev.primordia.neoforge.entity.CreatureRecord.KEY).remove("colour_variant");
        CreatureEntity older = Primordia.CREATURE.get().create(helper.getLevel());
        older.load(old);
        helper.assertTrue(older.colourVariant() >= 0, "A wild creature saved before colour variation gets one on load");
        c.discard();
        helper.succeed();
    }

    /** Every slot-less land niche gets its own species with the diet the niche asks for (logged as a roster). */
    @GameTest(template = "floor")
    public static void nicheSpeciesKeepTheirDiet(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var roster = new StringBuilder();
        java.util.Set<java.util.UUID> ids = new java.util.HashSet<>();
        int count = 0;
        for (String id : List.of("minecraft:plains", "minecraft:forest", "minecraft:jungle", "minecraft:desert", "minecraft:snowy_plains",
                "minecraft:swamp", "minecraft:beach", "minecraft:nether_wastes", "minecraft:crimson_forest", "minecraft:warped_forest",
                "minecraft:basalt_deltas")) {
            var holder = biomes.getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(id)));
            for (Niche n : dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(helper.getLevel(), holder).niches()) {
                if (n.slot() >= 0 || n.context() != Niche.Context.LAND) continue;
                var g = dev.primordia.neoforge.progress.WildSpawns.designForNiche(helper.getLevel(), id, holder, n);
                String diet = dev.primordia.core.progress.Diet.of(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).id();
                helper.assertTrue(n.body().diet().isEmpty() || n.body().diet().contains(diet), id + " " + n.id() + " wants " + n.body().diet() + ", got " + diet);
                ids.add(g.id());
                count++;
                roster.append(String.format("%n  %s / %s: %s, %s, %d parts", id, n.id(), g.name(), diet, g.parts().size()));
            }
        }
        helper.assertTrue(ids.size() == count, "Each niche in each biome is its own species");
        org.slf4j.LoggerFactory.getLogger("primordia").info("Wild niche species roster:{}", roster);
        helper.succeed();
    }

    /**
     * Newcomers (habitat files {@code newcomers_*}) live in every world, begun before their parts or since, and are the same there. Each
     * wears its part by the draw, on a kind of animal it suits, and can walk. Nobody's species are picked from among them, so an old
     * world's apexes ask for the friends they always did.
     */
    @GameTest(template = "floor")
    public static void newcomersComeToOldWorlds(GameTestHelper helper) {
        var level = helper.getLevel();
        var parts = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        java.util.Map<String, String> seen = new java.util.TreeMap<>();
        long number = 1469598103934665603L, shapes = 1469598103934665603L;
        boolean was = dev.primordia.neoforge.progress.WildLooks.era() > 0;
        try {
            for (var biome : level.registryAccess().registryOrThrow(Registries.BIOME).holders().sorted(java.util.Comparator.comparing(h -> h.key().location().toString())).toList()) {
                String id = SpawnProbe.biomeId(biome);
                var all = dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(level, biome).niches();
                var newcomers = all.stream().filter(Niche::newcomer).toList();
                if (newcomers.isEmpty()) continue;
                for (long world : new long[]{42, 7, -7788123L}) {
                    java.util.Set<java.util.UUID> others = new java.util.HashSet<>();
                    for (int i = 0; i < 4; i++) others.add(dev.primordia.neoforge.progress.WildSpawns.designFor(world, id, biome, i).id());
                    for (Niche n : all) if (!n.newcomer()) others.add(dev.primordia.neoforge.progress.WildSpawns.designForNiche(world, id, biome, n).id());
                    for (Niche n : newcomers) {
                        String who = id + " " + n.id() + " in world " + world;
                        dev.primordia.neoforge.progress.WildLooks.force(false);
                        var g = dev.primordia.neoforge.progress.WildSpawns.designForNiche(world, id, biome, n);
                        dev.primordia.neoforge.progress.WildLooks.force(true);
                        helper.assertTrue(g.equals(dev.primordia.neoforge.progress.WildSpawns.designForNiche(world, id, biome, n)), who + " is the same in an old world and a new one");
                        helper.assertTrue(others.add(g.id()), who + " is a species of its own");
                        var worn = g.parts().stream().map(dev.primordia.core.genome.PartPlacement::partId).toList();
                        helper.assertTrue(worn.containsAll(n.body().parts()), who + " wears its part: " + worn);
                        helper.assertTrue(worn.stream().noneMatch(p -> dev.primordia.core.progress.MobParts.isMobs(p, parts)), who + " has no mob's part: " + worn);
                        helper.assertTrue(dev.primordia.core.wild.WildDesigns.valid(g, parts) && dev.primordia.core.part.StatCalculator.profile(g, parts).canMove(), who + " is a whole animal that walks: " + worn);
                        helper.assertTrue(n.body().parts().isEmpty() || n.body().parts().get(0).contains("wing_") || dev.primordia.core.wild.WildDesigns.faceSuits(g, parts), who + " is an animal its mouth belongs to: " + worn);
                        String diet = dev.primordia.core.progress.Diet.of(g, parts).id();
                        helper.assertTrue(n.body().diet().isEmpty() || n.body().diet().contains(diet), who + " eats " + diet);
                        String kit = worn.stream().filter(p -> p.contains("kit_home_")).findFirst().orElse("none");
                        seen.merge(n.id(), kit.replaceAll(".*home_", ""), (a, b) -> a.contains(b) ? a : a + " " + b);
                        if (n.since() >= 3) {
                            // A newcomer of 0.50.0 is one of its body shapes, in a body that shape wears.
                            var plan = dev.primordia.core.wild.BodyPlan.ALL.stream().filter(b -> b.name().equals(n.body().plans().get(0))).findFirst().orElseThrow();
                            helper.assertTrue(dev.primordia.core.wild.BodyPlan.ALL.indexOf(plan) >= dev.primordia.core.wild.BodyPlan.FIRST && dev.primordia.core.wild.WildDesigns.kitsOf(plan).contains(kit), who + " is a " + plan.name() + ": " + worn);
                            for (char c : (who + g.id() + g.name() + worn + g.paint().base()).toCharArray()) shapes = (shapes ^ c) * 1099511628211L;
                        } else {
                            for (char c : (who + g.id() + g.name() + worn + g.paint().base()).toCharArray()) number = (number ^ c) * 1099511628211L;
                        }
                    }
                }
                var ids = new java.util.HashSet<java.util.UUID>();
                for (Niche n : newcomers) ids.add(dev.primordia.neoforge.progress.WildSpawns.designForNiche(level, id, biome, n).id());
                for (var land : dev.primordia.neoforge.progress.ApexDesigns.Lair.values())
                    for (var kin : dev.primordia.neoforge.progress.ApexKin.of(level, biome, land)) helper.assertTrue(!ids.contains(kin.id()), id + ": an apex asks for no newcomer");
            }
        } finally {
            dev.primordia.neoforge.progress.WildLooks.force(was);
        }
        org.slf4j.LoggerFactory.getLogger("primordia").info("Newcomers, by body: {}, number {}, shapes {}", seen, Long.toHexString(number), Long.toHexString(shapes));
        helper.assertTrue(seen.keySet().equals(java.util.Set.of("bill_dabblers", "sand_probers", "wide_gapers", "horn_bills", "stag_jaws", "bark_sippers", "great_wings", "flower_wings",
                "tail_raisers", "tall_standers", "hump_backs", "two_leg_tyrants")), "Newcomers: " + seen);
        // Worlds have them since 0.50.0. If this fails they would get others: mend what changed them, and do not write the number anew.
        helper.assertTrue(Long.toHexString(number).equals("141ff5b401024bb1"), "The newcomers are as they were: " + Long.toHexString(number));
        helper.assertTrue(Long.toHexString(shapes).equals("b55b92719fb3bc7c"), "The newcomers of the new shapes are as they were: " + Long.toHexString(shapes));
        helper.succeed();
    }

    /** The spawner puts a herd of newcomers down in an old world, in the body its niche says. */
    @GameTest(template = "floor")
    public static void newcomersSpawnInHerds(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3));
        var point = SpawnProbe.points(level, at.getX(), at.getZ(), at.getY() - 2, at.getY() + 2).stream().filter(p -> p.context() == Niche.Context.LAND).findFirst().orElseThrow();
        Niche n = Habitats.REGISTRY.all().get("primordia:newcomers_floral").niches().get(0);
        boolean was = dev.primordia.neoforge.progress.WildLooks.era() > 0;
        List<CreatureEntity> herd;
        try {
            dev.primordia.neoforge.progress.WildLooks.force(false);
            herd = WildSpawner.spawnHerd(level, new SpawnRules.Pick(n, point, 3), new BlockPos(at.getX(), point.y(), at.getZ()), 4242);
        } finally {
            dev.primordia.neoforge.progress.WildLooks.force(was);
        }
        herd.forEach(c -> c.setNoAi(true));
        helper.assertTrue(!herd.isEmpty(), "A herd came");
        for (var c : herd) {
            helper.assertTrue(c.wildMark().niche.equals("flower_wings") && c.genome().orElseThrow().id().equals(herd.get(0).genome().orElseThrow().id()), "One species, marked");
            helper.assertTrue(c.genome().orElseThrow().parts().stream().anyMatch(p -> p.partId().equals("primordia:wing_insect")), "With insect wings");
            helper.assertTrue(dev.primordia.neoforge.species.SpeciesRegistry.get(level.getServer()).find(c.genome().orElseThrow().id().toString()).isPresent(), "The journal can name it");
        }
        herd.forEach(net.minecraft.world.entity.Entity::discard);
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
            if (List.of("test-mock-player", "test-survivor").contains(p.getGameProfile().getName())) p.discard();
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
            // As if saved before the spawner: no mark, and the record says so (the v0 shape is in the save corpus).
            var rec = tag.getCompound(dev.primordia.neoforge.entity.CreatureRecord.KEY);
            var wild = rec.getCompound("wild");
            wild.remove("mark");
            wild.putBoolean("pre_spawner", true);
            rec.put("wild", wild);
            tag.putBoolean("PersistenceRequired", false); // the test helper pins what it spawns; natural wildlife isn't
            CreatureEntity loaded = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
            loaded.load(tag);
            helper.assertTrue((loaded.wildMark() != null) == (c == plain),
                    (c == plain ? "An old plain wild creature should drain" : "An old nest member should stay") + ", mark " + loaded.wildMark());
            c.discard();
        }
        helper.succeed();
    }

    /** A live (AI on) diurnal herd of {@code n}, marked so it has a herd id. */
    static List<CreatureEntity> liveHerd(GameTestHelper helper, int n, long id, long dayTime) {
        HerdRhythmGoal.TEST_DAY_TIME.get().put(id, dayTime);
        List<CreatureEntity> out = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            CreatureEntity c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(1 + i, 2, 1));
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
            // Of a cave: a land herd walks out of a camp or city, and other tests leave some standing near their spots.
            c.setWildMark(new WildMark(id, "test", Niche.Context.CAVE, helper.getLevel().getGameTime(), Niche.Rhythm.DIURNAL));
            c.setHealth(c.getMaxHealth());
            out.add(c);
        }
        return out;
    }

    /** At midnight a diurnal herd lies down, one sentry stays up; a walking player close by wakes them all. */
    @GameTest(template = "floor", batch = "rhythm_night", timeoutTicks = 200)
    public static void herdSleepsWithASentry(GameTestHelper helper) {
        var herd = liveHerd(helper, 3, 4242, 18000);
        helper.succeedWhen(() -> {
            long resting = herd.stream().filter(c -> c.activity() == dev.primordia.core.anim.Activity.REST).count();
            helper.assertTrue(resting == 2, "Two sleep and one keeps watch, resting " + resting);
            helper.assertTrue(herd.stream().allMatch(CreatureEntity::isAsleep) == false, "The sentry is awake");
        });
    }

    /** A fight overrides the rhythm: a sleeper given a target gets up. */
    @GameTest(template = "floor", batch = "rhythm_night", timeoutTicks = 200)
    public static void fightOverridesSleep(GameTestHelper helper) {
        var herd = liveHerd(helper, 2, 4343, 18000);
        boolean[] slept = new boolean[1];
        helper.onEachTick(() -> {
            if (!slept[0] && herd.stream().anyMatch(CreatureEntity::isAsleep)) {
                slept[0] = true;
                // Only now: with it there from the start, one of them now and then went for it before it lay down.
                var prey = helper.spawn(net.minecraft.world.entity.EntityType.CHICKEN, new BlockPos(5, 2, 5));
                herd.forEach(c -> c.setTarget(prey));
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(slept[0], "The herd should fall asleep first: " + herd.stream().map(c -> HerdRhythmGoal.of(c).map(HerdRhythmGoal::describe).orElse("") + ", awake for "
                    + (c.awakeUntil() - helper.getLevel().getGameTime()) + running(c)).toList());
            helper.assertTrue(herd.stream().noneMatch(CreatureEntity::isAsleep), "A creature in a fight is awake");
        });
    }

    /** A croucher slips past a sleeper; a walker close by wakes the whole herd, which stays up while alert. */
    @GameTest(template = "floor", batch = "rhythm_night", timeoutTicks = 200)
    public static void walkerWakesSleepers(GameTestHelper helper) {
        var herd = liveHerd(helper, 2, 4444, 18000);
        boolean[] done = new boolean[1];
        helper.onEachTick(() -> {
            if (done[0]) return;
            var sleeper = herd.stream().filter(CreatureEntity::isAsleep).findFirst();
            if (sleeper.isEmpty()) return;
            done[0] = true;
            var goal = HerdRhythmGoal.of(sleeper.get()).orElseThrow();
            helper.assertFalse(goal.disturb(3, true), "A crouching player slips past a sleeper");
            helper.assertTrue(goal.disturb(3, false), "A walker this close is noticed");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(done[0], "The herd should fall asleep first");
            helper.assertTrue(herd.stream().allMatch(c -> c.awakeUntil() > helper.getLevel().getGameTime()), "Everyone is awake");
            helper.assertTrue(herd.stream().noneMatch(CreatureEntity::isAsleep), "Nobody lies back down while alert");
        });
    }

    /** Around noon a herd walks to water to drink. */
    @GameTest(template = "floor", batch = "rhythm_noon", timeoutTicks = 400)
    public static void herdWalksToWaterAtNoon(GameTestHelper helper) {
        // Water that other tests left near by would be nearer. This one runs alone, so nobody misses it.
        BlockPos mid = helper.absolutePos(new BlockPos(1, 2, 1));
        int r = dev.primordia.core.wild.spawn.HerdRhythm.DRINK_RANGE + 1;
        for (BlockPos at : BlockPos.betweenClosed(mid.offset(-r, -4, -r), mid.offset(r, 2, r)))
            if (helper.getLevel().getFluidState(at).is(net.minecraft.tags.FluidTags.WATER)) helper.getLevel().setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        helper.setBlock(new BlockPos(5, 1, 5), net.minecraft.world.level.block.Blocks.WATER);
        var herd = liveHerd(helper, 1, 4545, 6000);
        BlockPos water = helper.absolutePos(new BlockPos(5, 1, 5));
        helper.succeedWhen(() -> helper.assertTrue(herd.get(0).distanceToSqr(Vec3.atCenterOf(water)) < 3 * 3,
                "Should be by the water, at " + herd.get(0).blockPosition() + ", goal " + HerdRhythmGoal.of(herd.get(0)).map(HerdRhythmGoal::describe).orElse("none")
                + ", running " + herd.get(0).goals().getAvailableGoals().stream().filter(w -> w.isRunning()).map(w -> w.getGoal().getClass().getSimpleName()).toList()));
    }

    // ---- the wild food chain ------------------------------------------------------------------------------

    /** One marked wild creature of {@code preset}, in herd {@code id}, living a morning (the foraging phase). */
    static CreatureEntity wildOne(GameTestHelper helper, String preset, long id, BlockPos at) {
        HerdRhythmGoal.TEST_DAY_TIME.get().put(id, 2000L);
        CreatureEntity c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), at);
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get(preset).apply(java.util.UUID.randomUUID()));
        c.setWildMark(new WildMark(id, "test", Niche.Context.LAND, helper.getLevel().getGameTime(), Niche.Rhythm.DIURNAL));
        c.setHealth(c.getMaxHealth());
        return c;
    }

    /** What a creature's AI is doing, for failure messages. */
    static String running(CreatureEntity c) {
        return ", running " + c.goals().getAvailableGoals().stream().filter(w -> w.isRunning()).map(w -> w.getGoal().getClass().getSimpleName()).toList()
                + ", target " + c.getTarget() + ", path " + (c.getNavigation().isDone() ? "none" : "to " + c.getNavigation().getTargetPos());
    }

    /** Animals other tests left in the arenas near by are prey too. The hunters' tests each run alone, on cleared ground. */
    /** {@link #clearPrey}, for the other food chain tests. */
    static void clearPreyForTests(GameTestHelper helper) {
        clearPrey(helper);
    }

    private static void clearPrey(GameTestHelper helper) {
        for (var e : helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(3, 1, 3))).inflate(64))) e.discard();
    }

    /** A meat-eater goes for a wary player and not for a King of creatures, unless its species is Hostile to them (docs/crowns.md). */
    @GameTest(template = "floor", batch = "food_chain_king")
    public static void aHunterSparesAKing(GameTestHelper helper) {
        clearPrey(helper);
        CreatureEntity hunter = wildOne(helper, "hexapod", 5301, new BlockPos(2, 2, 2));
        hunter.setNoAi(true);
        net.minecraft.server.level.ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(hunter.getX() + 2, hunter.getY(), hunter.getZ());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
        String species = dev.primordia.neoforge.social.Social.species(hunter);
        dev.primordia.neoforge.faction.Relations.changeStanding(p, species, -30);
        helper.assertTrue(hunter.bandFor(p) == dev.primordia.core.social.Reputation.Band.WARY && hunter.attacksOnSight(p), "It attacks someone it is wary of: " + hunter.bandFor(p));
        var d = dev.primordia.neoforge.data.Evolution.get(p);
        dev.primordia.neoforge.data.Evolution.set(p, d.withGoals(d.goals().withHunts(d.goals().hunts().withCrown("KINDRED"))));
        helper.assertTrue(!hunter.attacksOnSight(p), "but not a king");
        dev.primordia.neoforge.faction.Relations.changeStanding(p, species, -60);
        helper.assertTrue(hunter.attacksOnSight(p), "unless its species is Hostile to them: " + hunter.bandFor(p));
        hunter.discard();
        helper.succeed();
    }

    /** Who a hunter picks: never its own herd, pets or unmarked creatures, and the hurt one before the healthy one. */
    @GameTest(template = "floor", batch = "food_chain_pick")
    public static void hunterPicksTheWeakest(GameTestHelper helper) {
        clearPrey(helper);
        CreatureEntity hunter = wildOne(helper, "hexapod", 5101, new BlockPos(1, 2, 1));
        CreatureEntity packmate = wildOne(helper, "hexapod", 5101, new BlockPos(2, 2, 1));
        CreatureEntity healthy = wildOne(helper, "starter", 5102, new BlockPos(4, 2, 4));
        CreatureEntity hurt = wildOne(helper, "starter", 5102, new BlockPos(5, 2, 5));
        CreatureEntity pet = wildOne(helper, "starter", 5103, new BlockPos(3, 2, 5));
        for (CreatureEntity c : List.of(hunter, packmate, healthy, hurt, pet)) c.setNoAi(true);
        pet.setTame(true, false);
        pet.setHealth(1);
        packmate.setHealth(1);
        hurt.setHealth(hurt.getMaxHealth() * 0.3f);
        helper.assertTrue(hunter.diet() == dev.primordia.core.progress.Diet.CARNIVORE, "The hunter eats meat: " + hunter.diet());
        helper.assertFalse(dev.primordia.neoforge.wild.FoodChains.hungry(hunter), "A hunter that has just spawned isn't hungry yet");
        dev.primordia.neoforge.wild.FoodChains.starve(hunter);
        helper.assertTrue(dev.primordia.neoforge.wild.FoodChains.hungry(hunter), "Starved, it is hungry");
        helper.assertFalse(dev.primordia.neoforge.wild.FoodChains.hungry(healthy), "A creature that isn't a carnivore never hunts: " + healthy.diet());
        net.minecraft.world.entity.LivingEntity pick = dev.primordia.neoforge.wild.FoodChains.pickPrey(hunter);
        helper.assertTrue(pick == hurt, "It goes for the hurt one, picked " + (pick == null ? "nothing" : pick == healthy ? "the healthy one"
                : pick == pet ? "the pet" : pick == packmate ? "its packmate"
                : "another creature, " + pick.getHealth() + " health, " + (int) pick.distanceTo(hunter) + " blocks off"));
        helper.succeed();
    }

    /** A hungry hunter creeps up on an animal that can't get away, catches it, eats, and is then no longer hungry. */
    @GameTest(template = "floor", batch = "food_chain_stalk", timeoutTicks = 600)
    public static void hungryHunterStalksAndEats(GameTestHelper helper) {
        clearPrey(helper);
        CreatureEntity hunter = wildOne(helper, "hexapod", 5201, new BlockPos(1, 2, 1));
        CreatureEntity prey = wildOne(helper, "starter", 5202, new BlockPos(6, 2, 6));
        prey.setNoAi(true);
        prey.setHealth(1);
        dev.primordia.neoforge.wild.FoodChains.starve(hunter);
        boolean[] stalked = new boolean[1];
        helper.onEachTick(() -> {
            var goal = hunter.goals().getAvailableGoals().stream().filter(w -> w.isRunning() && w.getGoal() instanceof dev.primordia.neoforge.wild.HuntGoal)
                    .map(w -> (dev.primordia.neoforge.wild.HuntGoal) w.getGoal()).findFirst();
            if (goal.isPresent() && goal.get().stalking() == prey) stalked[0] = true;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stalked[0], "The hunter should stalk first, hungry " + dev.primordia.neoforge.wild.FoodChains.hungry(hunter)
                    + ", would pick " + (dev.primordia.neoforge.wild.FoodChains.pickPrey(hunter) == prey));
            helper.assertTrue(!prey.isAlive(), "The prey should be caught, health " + prey.getHealth() + ", hunter target " + hunter.getTarget()
                    + " at " + hunter.blockPosition());
            helper.assertTrue(hunter.foodChain().prey() == null && !dev.primordia.neoforge.wild.FoodChains.hungry(hunter), "Fed, it stops hunting");
        });
    }

    /** The alarm: the herd runs from the hunter as one, and its alpha turns to face it. */
    @GameTest(template = "floor", batch = "food_chain_herd", timeoutTicks = 200)
    public static void herdRunsAndTheAlphaStands(GameTestHelper helper) {
        clearPrey(helper);
        CreatureEntity hunter = wildOne(helper, "hexapod", 5301, new BlockPos(1, 2, 1));
        hunter.setNoAi(true);
        List<CreatureEntity> herd = List.of(wildOne(helper, "starter", 5302, new BlockPos(2, 2, 2)),
                wildOne(helper, "starter", 5302, new BlockPos(3, 2, 2)), wildOne(helper, "starter", 5302, new BlockPos(2, 2, 3)));
        CreatureEntity alpha = herd.get(0);
        alpha.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        double[] before = herd.stream().mapToDouble(c -> c.distanceTo(hunter)).toArray();
        dev.primordia.neoforge.wild.FoodChains.alarm(herd.get(1), hunter);
        helper.assertTrue(alpha.getTarget() == hunter, "The alpha faces the hunter");
        helper.assertTrue(alpha.foodChain().threat() == null, "The alpha isn't running");
        helper.assertTrue(herd.get(1).foodChain().threat() == hunter && herd.get(2).foodChain().threat() == hunter, "The others know what to run from");
        helper.assertTrue(hunter.foodChain().threat() == null, "A call doesn't scare the hunter itself");
        // The test floor is a small walled box, so the two can't both be far off at one moment, and how far each
        // gets depends on who took the corner: each has to have run and put some distance behind it at some point.
        double[] furthest = before.clone();
        boolean[] ran = new boolean[3];
        helper.onEachTick(() -> {
            for (int i = 1; i < 3; i++) {
                furthest[i] = Math.max(furthest[i], herd.get(i).distanceTo(hunter));
                if (herd.get(i).goals().getAvailableGoals().stream().anyMatch(w -> w.isRunning() && w.getGoal() instanceof dev.primordia.neoforge.wild.HerdFleeGoal))
                    ran[i] = true;
            }
        });
        helper.succeedWhen(() -> {
            for (int i = 1; i < 3; i++)
                helper.assertTrue(ran[i] && furthest[i] > before[i] + 1, "Herd member " + i + " should have run (" + ran[i] + "), was " + before[i]
                        + " away and got no further than " + furthest[i]);
        });
    }

    // ---- towards players: the warning and curiosity ----------------------------------------------------------

    /** A survival mock player standing at {@code at}, whose standing with {@code c}'s species is {@code standing}. */
    static net.minecraft.server.level.ServerPlayer visitor(GameTestHelper helper, CreatureEntity c, BlockPos at, int standing) {
        var p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 v = helper.absoluteVec(Vec3.atBottomCenterOf(at));
        p.moveTo(v.x, v.y, v.z);
        if (standing != 0) dev.primordia.neoforge.faction.Relations.changeStanding(p, dev.primordia.neoforge.social.Social.species(c), standing);
        return p;
    }

    static <T extends net.minecraft.world.entity.ai.goal.Goal> T goal(CreatureEntity c, Class<T> type) {
        return c.goals().getAvailableGoals().stream().map(w -> w.getGoal()).filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    /** A Wary meat-eater warns a player who stays in its range, and only then turns on them. */
    @GameTest(template = "floor", batch = "approach", timeoutTicks = 300)
    public static void waryHunterWarnsThenAttacks(GameTestHelper helper) {
        CreatureEntity c = wildOne(helper, "hexapod", 5401, new BlockPos(1, 2, 1));
        var p = visitor(helper, c, new BlockPos(5, 2, 1), -20);
        helper.assertTrue(c.warnsBeforeAttacking(p), "Wary and 4 blocks off, it owes a warning: band " + dev.primordia.neoforge.social.Social.band(p, c));
        var warn = goal(c, dev.primordia.neoforge.social.WarnGoal.class);
        boolean[] warned = new boolean[1];
        helper.onEachTick(() -> {
            if (warn.warning() == p) {
                warned[0] = true;
                helper.assertTrue(c.getTarget() == null, "No attack during the warning");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(warned[0], "It should warn first");
            helper.assertTrue(c.getTarget() == p && c.provokedBy(p), "Ignored, it attacks: target " + c.getTarget());
        });
    }

    /** Back out of its range during the warning and it stands down without attacking. */
    @GameTest(template = "floor", batch = "approach", timeoutTicks = 300)
    public static void backingAwayEndsTheWarning(GameTestHelper helper) {
        CreatureEntity c = wildOne(helper, "hexapod", 5501, new BlockPos(1, 2, 1));
        var p = visitor(helper, c, new BlockPos(5, 2, 1), -20);
        var warn = goal(c, dev.primordia.neoforge.social.WarnGoal.class);
        boolean[] warned = new boolean[1];
        helper.onEachTick(() -> {
            if (!warned[0] && warn.warning() == p) {
                warned[0] = true;
                Vec3 far = helper.absoluteVec(new Vec3(1.5, 2, 13.5)); // well outside a Wary species' range
                p.moveTo(far.x, far.y, far.z);
            }
            helper.assertTrue(c.getTarget() == null, "It never attacks someone who backed away");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(warned[0], "It should warn first");
            helper.assertTrue(warn.warning() == null && !c.provokedBy(p), "It stands down");
        });
    }

    /** A species that is Hostile to you gives no warning. */
    @GameTest(template = "floor", batch = "approach")
    public static void hostileSpeciesGivesNoWarning(GameTestHelper helper) {
        CreatureEntity c = wildOne(helper, "hexapod", 5601, new BlockPos(1, 2, 1));
        c.setNoAi(true);
        var p = visitor(helper, c, new BlockPos(5, 2, 1), -80);
        helper.assertTrue(c.attacksOnSight(p), "Hostile and close: a threat");
        helper.assertFalse(c.warnsBeforeAttacking(p), "No warning for someone its kind hates");
        helper.succeed();
    }

    /** Sneaking and holding out its food let you closer to a shy plant-eater; sprinting keeps you further off. */
    @GameTest(template = "floor", batch = "approach")
    public static void howYouApproachChangesTheDistance(GameTestHelper helper) {
        CreatureEntity c = wildOne(helper, "starter", 5701, new BlockPos(1, 2, 1));
        c.setNoAi(true);
        var p = visitor(helper, c, new BlockPos(5, 2, 1), 0);
        float plain = c.fleeDistance(p);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(
                c.diet().eatsPlants() ? net.minecraft.world.item.Items.APPLE : net.minecraft.world.item.Items.BEEF));
        float offering = c.fleeDistance(p);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        p.setShiftKeyDown(true);
        float sneaking = c.fleeDistance(p);
        p.setShiftKeyDown(false);
        p.setSprinting(true);
        float sprinting = c.fleeDistance(p);
        if (c.isWildHerbivore()) {
            helper.assertTrue(plain > 0 && offering < plain && sneaking < plain && sprinting > plain,
                    "plain " + plain + ", offering " + offering + ", sneaking " + sneaking + ", sprinting " + sprinting);
        } else {
            helper.assertTrue(plain == 0, "Only plant-eaters shy away at Neutral, got " + plain + " for a " + c.diet());
        }
        helper.succeed();
    }

    /** A curious creature walks over to a calm player, and after standing by them a while has sniffed them. */
    @GameTest(template = "floor", batch = "approach", timeoutTicks = 400)
    public static void curiousCreatureComesToLook(GameTestHelper helper) {
        helper.getLevel().setDayTime(6000); // by night a meat-eater turns on a stranger instead, and an earlier test may have left it night
        // Curiosity is fixed by the animal's id: spawn until one is of the curious kind.
        CreatureEntity c = wildOne(helper, "hexapod", 5801, new BlockPos(1, 2, 1));
        while (!dev.primordia.core.social.Approach.curious(c.getUUID().getLeastSignificantBits())) {
            c.discard();
            c = wildOne(helper, "hexapod", 5801, new BlockPos(1, 2, 1));
        }
        CreatureEntity curious = c;
        var p = visitor(helper, c, new BlockPos(5, 2, 5), 0);
        int before = dev.primordia.neoforge.faction.Relations.standing(p, dev.primordia.neoforge.social.Social.species(curious));
        helper.assertTrue(dev.primordia.neoforge.social.CuriousGoal.interestedIn(curious, p), "A calm Neutral player is worth a look");
        double[] nearest = {Double.MAX_VALUE};
        helper.onEachTick(() -> nearest[0] = Math.min(nearest[0], dev.primordia.neoforge.social.CuriousGoal.gap(curious, p)));
        helper.succeedWhen(() -> {
            String doing = ", nearest " + nearest[0] + " blocks" + running(curious) + ", blocker '" + goal(curious, dev.primordia.neoforge.social.CuriousGoal.class).blocker(p) + "'";
            helper.assertTrue(nearest[0] < 4, "It should come over" + doing);
            int now = dev.primordia.neoforge.faction.Relations.standing(p, dev.primordia.neoforge.social.Social.species(curious));
            helper.assertTrue(now == before + dev.primordia.core.social.Approach.SNIFF_STANDING, "Sniffed: standing " + before + " to " + now + doing);
        });
    }

    /** One sniff a day for each species, and never for a player its kind is Wary of. */
    @GameTest(template = "floor", batch = "approach")
    public static void sniffPaysOnceADay(GameTestHelper helper) {
        CreatureEntity c = wildOne(helper, "hexapod", 5901, new BlockPos(1, 2, 1));
        c.setNoAi(true);
        var p = visitor(helper, c, new BlockPos(3, 2, 1), 0);
        helper.assertTrue(dev.primordia.neoforge.social.CuriousGoal.sniff(c, p), "The first sniff of the day pays");
        helper.assertFalse(dev.primordia.neoforge.social.CuriousGoal.sniff(c, p), "The second doesn't");
        var wary = visitor(helper, c, new BlockPos(3, 2, 2), -20);
        helper.assertFalse(dev.primordia.neoforge.social.CuriousGoal.interestedIn(c, wary), "It doesn't come to look at someone its kind is Wary of");
        helper.succeed();
    }

    // ---- family and herd life -------------------------------------------------------------------------------

    /** A herd's young one that has fallen behind trots back to the grown member nearest it. */
    @GameTest(template = "floor", batch = "herd_life", timeoutTicks = 300)
    public static void youngKeepsToItsGuardian(GameTestHelper helper) {
        CreatureEntity adult = wildOne(helper, "starter", 6101, new BlockPos(1, 2, 1));
        adult.setNoAi(true);
        CreatureEntity young = wildOne(helper, "starter", 6101, new BlockPos(5, 2, 5));
        young.hatchYoung(dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS);
        helper.assertTrue(young.isBaby() && young.distanceTo(adult) > dev.primordia.core.wild.HerdLife.TOO_FAR, "The young one starts behind");
        helper.assertTrue(dev.primordia.neoforge.wild.HerdLives.guardian(young, 24) == adult, "The grown one is its guardian");
        helper.succeedWhen(() -> helper.assertTrue(young.distanceTo(adult) < 3.5, "It should be back beside its guardian, at "
                + young.distanceTo(adult) + running(young)));
    }

    /** Hurt a herd's young one and the grown members beside it turn on you without a warning, plant-eaters too. */
    @GameTest(template = "floor", batch = "herd_life")
    public static void hurtYoungBringsTheHerd(GameTestHelper helper) {
        CreatureEntity a = wildOne(helper, "starter", 6201, new BlockPos(1, 2, 1));
        CreatureEntity b = wildOne(helper, "starter", 6201, new BlockPos(2, 2, 1));
        CreatureEntity young = wildOne(helper, "starter", 6201, new BlockPos(2, 2, 2));
        CreatureEntity stranger = wildOne(helper, "starter", 6202, new BlockPos(3, 2, 3));
        for (CreatureEntity c : List.of(a, b, young, stranger)) c.setNoAi(true);
        young.hatchYoung(dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS);
        var p = visitor(helper, a, new BlockPos(4, 2, 2), 0);
        helper.assertTrue(dev.primordia.neoforge.wild.HerdLives.youngHurt(a, p) == 0, "Hurting a grown one calls nobody this way");
        young.hurt(helper.getLevel().damageSources().playerAttack(p), 1f);
        helper.assertTrue(a.getTarget() == p && b.getTarget() == p, "Both grown members turn on whoever hurt their young: " + a.getTarget() + ", " + b.getTarget());
        helper.assertTrue(a.provokedBy(p), "And they give no warning first");
        helper.assertTrue(stranger.getTarget() == null && young.getTarget() == null, "Another herd doesn't join in, nor does the young one");
        helper.succeed();
    }

    /** A herd that loses its alpha scatters from the killer, and a day later its strongest grown member leads it. */
    @GameTest(template = "floor", batch = "herd_life", timeoutTicks = 200)
    public static void herdFindsANewAlpha(GameTestHelper helper) {
        CreatureEntity alpha = wildOne(helper, "starter", 6301, new BlockPos(1, 2, 1));
        alpha.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        CreatureEntity grown = wildOne(helper, "starter", 6301, new BlockPos(3, 2, 1));
        CreatureEntity young = wildOne(helper, "starter", 6301, new BlockPos(3, 2, 3));
        young.hatchYoung(dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS);
        CreatureEntity killer = wildOne(helper, "hexapod", 6302, new BlockPos(5, 2, 5));
        killer.setNoAi(true);
        alpha.hurt(helper.getLevel().damageSources().mobAttack(killer), 10000f);
        helper.assertFalse(alpha.isAlive(), "The alpha is dead");
        helper.assertTrue(grown.foodChain().threat() == killer && young.foodChain().threat() == killer, "The herd scatters from the killer");
        helper.assertTrue(grown.foodChain().heir() && !young.foodChain().heir(), "The grown member is next in line, never the young one");
        helper.assertFalse(grown.isAlpha(), "Not yet: it takes a day");
        grown.foodChain().crownNow();
        helper.succeedWhen(() -> helper.assertTrue(grown.isAlpha() && !grown.foodChain().heir(), "Its day come, it leads the herd"));
    }

    // ---- what single creatures remember of you ----------------------------------------------------------------

    /** Feeding one animal wins its trust: it alone lets you closer and lets itself be petted; its herd mate doesn't. */
    @GameTest(template = "floor", batch = "memory")
    public static void fedAnimalTrustsYou(GameTestHelper helper) {
        CreatureEntity fed = wildOne(helper, "starter", 7101, new BlockPos(1, 2, 1));
        CreatureEntity other = wildOne(helper, "starter", 7101, new BlockPos(1, 2, 3));
        fed.setNoAi(true);
        other.setNoAi(true);
        var p = visitor(helper, fed, new BlockPos(4, 2, 2), 0);
        helper.assertFalse(dev.primordia.neoforge.social.Memories.pet(p, fed), "A stranger isn't let near enough to pet it");
        helper.assertTrue(fed.foodChain().threat() == p, "It shies from the hand");
        dev.primordia.neoforge.social.Memories.note(fed, p, dev.primordia.core.social.Memory.FED);
        dev.primordia.neoforge.social.Memories.note(fed, p, dev.primordia.core.social.Memory.FED);
        helper.assertTrue(dev.primordia.core.social.Memory.feeling(fed.memoryOf(p)) == dev.primordia.core.social.Memory.Feeling.TRUSTS, "Two meals: it trusts you, " + fed.memoryOf(p));
        helper.assertTrue(fed.bandFor(p) == dev.primordia.core.social.Reputation.Band.FRIENDLY && other.bandFor(p) == dev.primordia.core.social.Reputation.Band.NEUTRAL,
                "It treats you as Friendly, its herd mate as before: " + fed.bandFor(p) + ", " + other.bandFor(p));
        helper.assertTrue(fed.fleeDistance(p) == 0 && (!other.isWildHerbivore() || other.fleeDistance(p) > 0), "It no longer shies away from you");
        int before = fed.memoryOf(p);
        helper.assertTrue(dev.primordia.neoforge.social.Memories.pet(p, fed), "Now it lets you pet it");
        helper.assertTrue(fed.foodChain().threat() == null, "Petting settles its fright");
        helper.assertTrue(fed.memoryOf(p) == before + dev.primordia.core.social.Memory.PETTED, "And it trusts you a little more");
        dev.primordia.neoforge.social.Memories.pet(p, fed);
        helper.assertTrue(fed.memoryOf(p) == before + dev.primordia.core.social.Memory.PETTED, "A second pat straight after adds nothing");
        helper.succeed();
    }

    /** Hit one animal and it fears you, its herd saw it, and all of that is saved with each of them. */
    @GameTest(template = "floor", batch = "memory")
    public static void hitAnimalFearsYouAndTheHerdSaw(GameTestHelper helper) {
        CreatureEntity hit = wildOne(helper, "hexapod", 7201, new BlockPos(1, 2, 1));
        CreatureEntity witness = wildOne(helper, "hexapod", 7201, new BlockPos(3, 2, 1));
        CreatureEntity stranger = wildOne(helper, "hexapod", 7202, new BlockPos(3, 2, 3));
        for (CreatureEntity c : List.of(hit, witness, stranger)) c.setNoAi(true);
        var p = visitor(helper, hit, new BlockPos(5, 2, 5), 0);
        hit.hurt(helper.getLevel().damageSources().playerAttack(p), 1f);
        helper.assertTrue(hit.memoryOf(p) == dev.primordia.core.social.Memory.HIT, "The one you hit remembers: " + hit.memoryOf(p));
        helper.assertTrue(witness.memoryOf(p) == dev.primordia.core.social.Memory.SAW_HIT, "Its herd mate saw: " + witness.memoryOf(p));
        helper.assertTrue(stranger.memoryOf(p) == 0, "Another herd has no stake in it");
        helper.assertTrue(hit.bandFor(p).ordinal() < witness.bandFor(p).ordinal(), "It treats you worse than the rest of its kind does");
        var tag = new net.minecraft.nbt.CompoundTag();
        hit.saveWithoutId(tag);
        CreatureEntity loaded = dev.primordia.neoforge.Primordia.CREATURE.get().create(helper.getLevel());
        loaded.load(tag);
        helper.assertTrue(loaded.memoryOf(p) == dev.primordia.core.social.Memory.HIT, "It still remembers after a save and load: " + loaded.memoryOf(p));
        loaded.discard();
        helper.succeed();
    }

    /** Only those that keep away or run are afraid: an apex or an alpha that was hit is angry, and its memory never calms it. */
    @GameTest(template = "floor", batch = "memory")
    public static void onlyThoseThatRunAreAfraid(GameTestHelper helper) {
        CreatureEntity hit = wildOne(helper, "hexapod", 7211, new BlockPos(1, 2, 1)), alpha = wildOne(helper, "hexapod", 7212, new BlockPos(3, 2, 1)), apex = wildOne(helper, "hexapod", 7213, new BlockPos(3, 2, 3));
        for (CreatureEntity c : List.of(hit, alpha, apex)) c.setNoAi(true);
        alpha.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        var p = visitor(helper, hit, new BlockPos(5, 2, 5), 0);
        var before = apex.bandFor(p);
        for (CreatureEntity c : List.of(hit, alpha, apex)) dev.primordia.neoforge.social.Memories.note(c, p, dev.primordia.core.social.Memory.HIT);
        dev.primordia.neoforge.wild.FoodChains.spook(hit, p);
        dev.primordia.neoforge.wild.FoodChains.spook(apex, p);
        helper.assertTrue(dev.primordia.neoforge.social.Memories.shies(hit, p), "The one that runs is afraid");
        helper.assertFalse(dev.primordia.neoforge.social.Memories.shies(alpha, p) || dev.primordia.neoforge.social.Memories.shies(apex, p), "Neither an alpha nor an apex ever is");
        helper.assertTrue(apex.bandFor(p).ordinal() <= before.ordinal() && apex.fleeDistance(p) == 0, "Hitting an apex never makes it milder or shy: " + apex.bandFor(p));
        helper.succeed();
    }

    /** Food left on the ground: the animal walks over and eats it, and remembers who threw it. */
    @GameTest(template = "floor", batch = "memory", timeoutTicks = 400)
    public static void eatsFoodLeftForIt(GameTestHelper helper) {
        CreatureEntity c = wildOne(helper, "hexapod", 7301, new BlockPos(1, 2, 1));
        var p = visitor(helper, c, new BlockPos(5, 2, 1), 40); // a friend: a hunter may go for a stranger instead of the food
        dev.primordia.neoforge.wild.FoodChains.starve(c);
        Vec3 at = helper.absoluteVec(new Vec3(4.5, 2, 4.5));
        var item = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), at.x, at.y, at.z,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BEEF, 2));
        item.setThrower(p);
        item.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(item);
        // It holds still until the food has lain long enough to be eaten, so it can't have strolled out of sight of it by its first look.
        c.setNoAi(true);
        helper.runAfterDelay(dev.primordia.neoforge.social.EatOfferingGoal.MIN_AGE + 5, () -> c.setNoAi(false));
        helper.succeedWhen(() -> {
            helper.assertTrue(item.getItem().getCount() == 1, "It should eat one of the two, left " + item.getItem().getCount() + running(c));
            helper.assertTrue(c.memoryOf(p) == dev.primordia.core.social.Memory.OFFERING, "It remembers who left it: " + c.memoryOf(p));
            helper.assertFalse(dev.primordia.neoforge.wild.FoodChains.hungry(c), "Meat takes the edge off a hunter's hunger");
        });
    }

    // ---- pack tactics ---------------------------------------------------------------------------------------

    /** A badly hurt companion in a fight drops its target and comes back to its owner; told to Hunt, it fights on. */
    @GameTest(template = "floor", batch = "pack_tactics", timeoutTicks = 300)
    public static void hurtCompanionFallsBack(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 v = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        p.moveTo(v.x, v.y, v.z);
        CreatureEntity pet = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(5, 2, 5));
        pet.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        pet.tame(p);
        CreatureEntity foe = wildOne(helper, "starter", 8101, new BlockPos(5, 2, 3));
        foe.setNoAi(true);
        pet.setTarget(foe);
        pet.setHealth(pet.getMaxHealth() * 0.2f);
        var retreat = goal(pet, dev.primordia.neoforge.entity.RetreatGoal.class);
        pet.setOrder(dev.primordia.core.companion.Order.HUNT);
        helper.assertFalse(retreat.canUse(), "Told to Hunt, it fights to the end");
        pet.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        helper.succeedWhen(() -> {
            helper.assertTrue(pet.getTarget() == null, "It should drop the fight" + running(pet));
            helper.assertTrue(pet.distanceTo(p) < 4.5, "And come back to its owner, at " + pet.distanceTo(p) + running(pet));
        });
    }

    /** With a packmate already on the target, the second companion goes round instead of crowding its front. */
    @GameTest(template = "floor", batch = "pack_tactics", timeoutTicks = 200)
    public static void secondCompanionGoesRound(GameTestHelper helper) {
        goesRound(helper, 0);
    }

    /** The same when it starts a little to the first one's side: it still takes the side that is free. */
    @GameTest(template = "floor", batch = "pack_tactics_side", timeoutTicks = 200)
    public static void secondCompanionTakesTheFreeSide(GameTestHelper helper) {
        goesRound(helper, -0.4);
    }

    private static void goesRound(GameTestHelper helper, double aside) {
        var p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        // The owner stands in the test, well away from the foe: a companion whose owner is far off teleports to them.
        Vec3 v = helper.absoluteVec(new Vec3(5.5, 2, 6.5));
        p.moveTo(v.x, v.y, v.z);
        CreatureEntity first = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(1, 2, 4));
        CreatureEntity second = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(3, 2, 6));
        for (CreatureEntity pet : List.of(first, second)) {
            pet.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
            pet.tame(p);
        }
        second.setPos(second.getX() + aside, second.getY(), second.getZ());
        // Well clear of the wall behind it, so there is a way round.
        CreatureEntity foe = wildOne(helper, "starter", 8301, new BlockPos(3, 2, 4));
        foe.setNoAi(true);
        foe.setYRot(0);
        foe.yBodyRot = 0; // facing +z, at the second companion
        first.setNoAi(true); // holds the foe's front without killing it
        first.setTarget(foe);
        second.setTarget(foe);
        helper.assertTrue(dev.primordia.core.companion.MoveRules.zone(foe.yBodyRot, second.getX() - foe.getX(), second.getZ() - foe.getZ())
                == dev.primordia.core.companion.MoveRules.Zone.FRONT, "The second companion starts in front of the foe");
        helper.succeedWhen(() -> helper.assertTrue(dev.primordia.core.companion.MoveRules.zone(foe.yBodyRot, second.getX() - foe.getX(), second.getZ() - foe.getZ())
                != dev.primordia.core.companion.MoveRules.Zone.FRONT, "It should have gone round to the side or rear, at " + second.position().subtract(foe.position()) + running(second)));
    }

    /** Losing wildlife breaks away from the fight once; hurt again straight after, it has to fight. An alpha never runs. */
    @GameTest(template = "floor", batch = "pack_tactics")
    public static void losingWildlifeBreaksAwayOnce(GameTestHelper helper) {
        CreatureEntity c = wildOne(helper, "hexapod", 8201, new BlockPos(1, 2, 1));
        CreatureEntity alpha = wildOne(helper, "hexapod", 8202, new BlockPos(1, 2, 4));
        alpha.setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
        CreatureEntity winner = wildOne(helper, "hexapod", 8203, new BlockPos(4, 2, 2));
        for (CreatureEntity e : List.of(c, alpha, winner)) e.setNoAi(true);
        c.setTarget(winner);
        helper.assertFalse(dev.primordia.neoforge.wild.FoodChains.maybeBreakAway(c, winner), "At full health it fights");
        c.setHealth(c.getMaxHealth() * 0.2f);
        helper.assertTrue(dev.primordia.neoforge.wild.FoodChains.maybeBreakAway(c, winner), "Badly hurt, it breaks away");
        helper.assertTrue(c.getTarget() == null && c.foodChain().threat() == winner, "It drops its target and runs from the winner");
        helper.assertFalse(dev.primordia.neoforge.wild.FoodChains.maybeBreakAway(c, winner), "Caught again at once, it has to fight");
        alpha.setHealth(alpha.getMaxHealth() * 0.2f);
        helper.assertFalse(dev.primordia.neoforge.wild.FoodChains.maybeBreakAway(alpha, winner), "An alpha never runs");
        helper.succeed();
    }

    /** A head up on its neck is out of the hitbox, and can be aimed at and shot all the same; the air over its back can't. */
    @GameTest(template = "floor", batch = "pack_tactics")
    public static void aHeadOnItsNeckCanBeHit(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        CreatureEntity c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        c.setNoAi(true);
        c.setGenome(dev.primordia.core.part.HomeBodies.wear(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()),
                "primordia:kit_home_strider", dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
        var head = c.headBox();
        helper.assertTrue(head != null, "A deer's head is on a neck");
        var at = head.getCenter();
        helper.assertTrue(at.y > c.getBoundingBox().maxY, "Its head is over its hitbox: " + at + " " + c.getBoundingBox());
        var from = at.add(2, 0, 0);
        var to = at.add(-2, 0, 0);
        var near = new net.minecraft.world.phys.AABB(from, to).inflate(1);
        var aimed = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(p, from, to, near, e -> e == c, 100);
        helper.assertTrue(aimed != null && aimed.getEntity() == c, "Aimed at, the head is hit");
        var shot = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(c.level(), p, from, to, near, e -> e == c, 0);
        helper.assertTrue(shot != null && shot.getEntity() == c, "And so it is by a shot");
        var tail = c.position().subtract(at).multiply(1, 0, 1).scale(1.5);
        helper.assertTrue(net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(c.level(), p, from.add(tail), to.add(tail), near.expandTowards(tail), e -> e == c, 0) == null,
                "As high over its tail there is nothing to hit");
        helper.succeed();
    }

    /** A blow from among the plants lands on who is behind them: through grass on anybody, through a crop on who fights, and never through a wall. */
    @GameTest(template = "floor", batch = "pack_tactics")
    public static void aBlowGoesThroughPlants(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
        CreatureEntity c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        c.setNoAi(true);
        var to = c.getBoundingBox().getCenter();
        BlockPos plant = at.offset(-1, 0, 0);
        double y = plant.getY() + 0.4; // as low as a small body's eyes
        var eye = new net.minecraft.world.phys.Vec3(plant.getX() - 0.8, y, to.z);
        p.moveTo(eye.x, y - p.getEyeHeight(), eye.z);
        java.util.function.Predicate<net.minecraft.world.entity.Entity> nobody = e -> false;
        java.util.function.Function<java.util.function.Predicate<net.minecraft.world.entity.Entity>, net.minecraft.world.entity.Entity> struck = spared -> {
            var way = new net.minecraft.world.phys.Vec3(1, 0, 0);
            var first = level.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(way.scale(4)), net.minecraft.world.level.ClipContext.Block.OUTLINE,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            var hit = dev.primordia.neoforge.util.ThroughPlants.struck(p, eye, way, 4, first, spared);
            return hit == null ? null : hit.getEntity();
        };
        int still = net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE;
        var wheat = net.minecraft.world.level.block.Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7);
        level.setBlock(plant, net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState(), still);
        helper.assertTrue(struck.apply(nobody) == c, "Through grass it is struck");
        helper.assertTrue(struck.apply(e -> e == c) == null, "A friend isn't");
        level.setBlock(plant, wheat, still);
        helper.assertTrue(struck.apply(nobody) == null, "Who harvests doesn't strike a peaceful creature behind the wheat");
        c.setAggressive(true);
        helper.assertTrue(struck.apply(nobody) == c, "One that fights is struck through wheat");
        level.setBlock(plant, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), still);
        helper.assertTrue(struck.apply(nobody) == null, "Not through stone");
        level.setBlock(plant, wheat, still);
        level.setBlock(plant.west(), wheat, still); // the eyes are in wheat too
        helper.assertTrue(struck.apply(nobody) == c, "And from inside it");
        for (BlockPos b : new BlockPos[]{plant, plant.west()}) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), still);
        helper.succeed();
    }

    // ---- your own creatures fit through doors ---------------------------------------------------------------

    /** The same body is too wide for a door while wild and slim enough once it is yours; turned wild again, wide again. */
    @GameTest(template = "floor", batch = "doors")
    public static void ownedCreaturesAreDoorWidth(GameTestHelper helper) {
        var p = TestPlayers.mock(helper);
        CreatureEntity c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(3, 2, 3));
        c.setNoAi(true);
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        float wild = c.getBbWidth();
        helper.assertTrue(wild > 1.0f, "Wild, this body is wider than a block: " + wild);
        c.tame(p);
        helper.assertTrue(c.getBbWidth() <= (float) dev.primordia.core.anim.BodyFit.MAX_WIDTH + 1e-4f, "Yours, it fits past an open door: " + c.getBbWidth());
        helper.assertTrue(Math.abs(c.getBbWidth() / 2 + c.getPickRadius() - 0.45f) < 1e-4f, "As wide to aim at as before: " + c.getPickRadius());
        helper.assertTrue(Math.abs(c.getHitbox().getXsize() - 0.9) < 1e-4, "And as wide to hit: " + c.getHitbox().getXsize());
        c.setSquadMarks(1);
        helper.assertTrue(Math.abs(c.getBbWidth() - 0.9f) < 1e-4f && c.getPickRadius() == 0, "A soldier keeps its width: " + c.getBbWidth());
        c.setSquadMarks(0);
        c.setTame(false, false);
        helper.assertTrue(c.getBbWidth() == wild, "Wild again, it has its real width back: " + c.getBbWidth());
        helper.succeed();
    }

    /** A rival tribe's member is door width too once it is marked as one; plain wildlife beside it is not. */
    @GameTest(template = "floor", batch = "doors", timeoutTicks = 100)
    public static void rivalMembersAreDoorWidth(GameTestHelper helper) {
        CreatureEntity rival = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(2, 2, 2));
        CreatureEntity wild = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(4, 2, 4));
        for (CreatureEntity c : List.of(rival, wild)) {
            c.setNoAi(true);
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        }
        rival.getPersistentData().putUUID("PrimordiaRival", java.util.UUID.randomUUID()); // RivalCamps' member tag
        helper.succeedWhen(() -> {
            helper.assertTrue(rival.isDoorWidth() && rival.getBbWidth() <= (float) dev.primordia.core.anim.BodyFit.CREATURE_DOOR_WIDTH + 1e-4f,
                    "A rival tribe's member fits a one-block door: " + rival.getBbWidth());
            helper.assertTrue(!wild.isDoorWidth() && wild.getBbWidth() > 1.0f, "Wildlife keeps its real width: " + wild.getBbWidth());
        });
    }

    /** A companion walks through a one-block doorway in a wall to the other side. */
    @GameTest(template = "floor", batch = "doors", timeoutTicks = 300)
    public static void companionWalksThroughADoorway(GameTestHelper helper) { walksThrough(helper, false); }

    /** And past a door that stands open in it. */
    @GameTest(template = "floor", batch = "doors", timeoutTicks = 300)
    public static void companionWalksPastAnOpenDoor(GameTestHelper helper) { walksThrough(helper, true); }

    private static void walksThrough(GameTestHelper helper, boolean door) {
        if (door) {
            var open = net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.SOUTH)
                    .setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true);
            helper.setBlock(new BlockPos(3, 2, 3), open);
            helper.setBlock(new BlockPos(3, 3, 3), open.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
        for (int x = 0; x <= 6; x++)
            for (int y = 2; y <= 3; y++)
                if (x != 3) helper.setBlock(new BlockPos(x, y, 3), net.minecraft.world.level.block.Blocks.STONE);
        var p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 v = helper.absoluteVec(new Vec3(3.5, 2, 5.5));
        p.moveTo(v.x, v.y, v.z);
        CreatureEntity pet = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(3, 2, 1));
        pet.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(java.util.UUID.randomUUID()));
        pet.tame(p);
        double wall = helper.absoluteVec(new Vec3(0, 0, 4)).z;
        helper.onEachTick(() -> {
            if (pet.getNavigation().isDone()) pet.getNavigation().moveTo(v.x, v.y, v.z, 1.0);
        });
        helper.succeedWhen(() -> helper.assertTrue(pet.getZ() > wall, "It should be through the doorway, at z " + (pet.getZ() - wall + 4)
                + " of the test" + running(pet)));
    }

    // ---- step 5: swimmers -----------------------------------------------------------------------------------

    static Niche waterNiche(int herd) {
        return new Niche("test_school", -1, Niche.Context.WATER, Niche.Bucket.COMMON, 1, herd, herd, java.util.Set.of(), java.util.Set.of(),
                Niche.Where.ANY, Niche.Rhythm.DIURNAL, new Niche.Body(List.of(), List.of("swimmer"), List.of(), "amphibious", 0));
    }

    /** A glass-walled pool on the floor: x and z 1 to 4, two deep. */
    static void pool(GameTestHelper helper) {
        for (int y = 2; y <= 3; y++)
            for (int x = 0; x <= 5; x++)
                for (int z = 0; z <= 5; z++)
                    helper.setBlock(new BlockPos(x, y, z), x == 0 || x == 5 || z == 0 || z == 5
                            ? net.minecraft.world.level.block.Blocks.GLASS : net.minecraft.world.level.block.Blocks.WATER);
    }

    static List<CreatureEntity> schoolIn(GameTestHelper helper, int size, long seed) {
        BlockPos at = helper.absolutePos(new BlockPos(2, 2, 2));
        var point = SpawnProbe.points(helper.getLevel(), at.getX(), at.getZ(), at.getY() - 2, at.getY() + 3).stream()
                .filter(p -> p.context() == Niche.Context.WATER).findFirst().orElseThrow();
        return WildSpawner.spawnHerd(helper.getLevel(), new SpawnRules.Pick(waterNiche(size), point, size),
                new BlockPos(at.getX(), point.y(), at.getZ()), seed);
    }

    /** A school is a swimmer with a swim part, moves amphibiously, and stays in its water. */
    @GameTest(template = "floor", timeoutTicks = 300)
    public static void schoolStaysInWater(GameTestHelper helper) {
        pool(helper);
        var school = schoolIn(helper, 3, 9191);
        helper.assertTrue(school.size() == 3, "School size " + school.size());
        for (var c : school) {
            helper.assertTrue(c.isAquatic() && c.isAmphibious(), "A school member is aquatic and amphibious");
            helper.assertTrue(c.has(dev.primordia.core.companion.Abilities.SWIM), "A school member can swim");
            helper.assertTrue(c.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation,
                    "Amphibious pathfinding");
        }
        helper.runAfterDelay(240, () -> {
            for (var c : school) helper.assertTrue(c.isAlive() && c.isInWater(), "Still in the water after 240 ticks: " + c.blockPosition());
            helper.succeed();
        });
    }

    /** By day a school in deep water lives under the surface, not at it, and goes up and down. By night it settles on the bottom, so the day is set. */
    @GameTest(template = "floor", batch = "school_by_day", timeoutTicks = 3600)
    public static void aSchoolLivesBelowTheSurface(GameTestHelper helper) {
        var level = helper.getLevel();
        long time = level.getDayTime();
        level.setDayTime(6000);
        // The game counts a thunderstorm as night, and a school settles on the bottom through one: 3 minutes without.
        level.setWeatherParameters(24000, 0, false, false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        int top = 7;
        for (int y = 2; y <= top; y++)
            for (int x = 0; x <= 6; x++)
                for (int z = 0; z <= 6; z++)
                    helper.setBlock(new BlockPos(x, y, z), x == 0 || x == 6 || z == 0 || z == 6
                            ? net.minecraft.world.level.block.Blocks.GLASS : net.minecraft.world.level.block.Blocks.WATER);
        var school = schoolIn(helper, 3, 9191);
        double surface = helper.absoluteVec(new Vec3(0, top + 0.9, 0)).y;
        int[] seen = new int[2]; // looks, and those with a back out of the water
        double[] range = {Double.MAX_VALUE, -Double.MAX_VALUE};
        helper.onEachTick(() -> {
            for (var c : school) {
                seen[0]++;
                if (c.getBoundingBox().maxY > surface) seen[1]++;
                range[0] = Math.min(range[0], c.getY());
                range[1] = Math.max(range[1], c.getY());
            }
        });
        // Each picks a new depth by chance every few seconds, so a school can keep to one for a while: it has 45 s at least, and up to 3 minutes to be seen to change.
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick < 900 || tick < 3500 && range[1] - range[0] <= 1.5) return;
            level.setDayTime(time);
            String how = seen[1] + " of " + seen[0] + " looks at the surface, over " + (range[1] - range[0]) + " blocks, at " + level.getDayTime() + (level.isNight() ? " by night" : " by day")
                    + school.stream().map(c -> ", " + c.blockPosition().toShortString() + " after " + c.getTarget() + (dev.primordia.neoforge.wild.spawn.WaterLifeGoal.applies(c) ? "" : " kept from its life in the water")).collect(java.util.stream.Collectors.joining());
            helper.assertTrue(seen[1] < seen[0] / 3, "A school keeps under the surface: " + how);
            helper.assertTrue(range[1] - range[0] > 1.5, "It goes up and down: " + how);
            helper.succeed();
        });
    }

    /** A swimmer washed onto the bank goes back in. */
    @GameTest(template = "floor", timeoutTicks = 300)
    public static void beachedSwimmerReturns(GameTestHelper helper) {
        for (int y = 2; y <= 3; y++) // a pool on one side, open floor on the other
            for (int x = 0; x <= 3; x++)
                for (int z = 0; z <= 6; z++)
                    helper.setBlock(new BlockPos(x, y, z), x == 0 || z == 0 || z == 6 || (x == 3 && y == 3)
                            ? net.minecraft.world.level.block.Blocks.GLASS : x == 3 ? net.minecraft.world.level.block.Blocks.AIR
                            : net.minecraft.world.level.block.Blocks.WATER);
        var school = schoolIn(helper, 1, 9292);
        CreatureEntity c = school.get(0);
        c.moveTo(helper.absoluteVec(new Vec3(5.5, 2, 3.5)));
        helper.succeedWhen(() -> helper.assertTrue(c.isInWater(), "Back in the water, at " + c.blockPosition()));
    }

    /** A wader crosses a river two blocks wide without getting stuck. */
    @GameTest(template = "floor", timeoutTicks = 300)
    public static void waderCrossesARiver(GameTestHelper helper) {
        for (int z = 1; z <= 5; z++) {
            helper.setBlock(new BlockPos(3, 1, z), net.minecraft.world.level.block.Blocks.WATER);
            helper.setBlock(new BlockPos(4, 1, z), net.minecraft.world.level.block.Blocks.WATER);
        }
        CreatureEntity c = helper.spawn(dev.primordia.neoforge.Primordia.CREATURE.get(), new BlockPos(1, 2, 3));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()));
        WildMark mark = new WildMark(9393, "test_wader", Niche.Context.LAND, helper.getLevel().getGameTime(), Niche.Rhythm.DIURNAL);
        mark.amphibious = true;
        c.setWildMark(mark);
        c.goals().removeAllGoals(g -> g instanceof HerdRhythmGoal); // this test does the walking: its herd rhythm would call it back to graze
        helper.assertTrue(c.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation, "Waders path through water");
        BlockPos goal = helper.absolutePos(new BlockPos(6, 2, 3));
        helper.onEachTick(() -> {
            if (c.getNavigation().isDone()) c.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0);
        });
        helper.succeedWhen(() -> helper.assertTrue(c.getX() > helper.absoluteVec(new Vec3(5.2, 0, 0)).x,
                "Across the river, at " + c.blockPosition()));
    }

    // ---- Step 6: gliders -------------------------------------------------------------------------------------

    private static CreatureEntity glider(GameTestHelper helper, BlockPos at) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), at);
        var g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        var wings = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:wing_membrane").orElseThrow();
        c.setGenome(dev.primordia.core.genome.GenomeEdits.addPart(g, wings));
        c.setWildMark(new WildMark(9494, "test_gliders", Niche.Context.AIR, helper.getLevel().getGameTime(), Niche.Rhythm.DIURNAL));
        return c;
    }

    private static String gliderState(CreatureEntity c) {
        return "applies=" + dev.primordia.neoforge.wild.spawn.GliderGoal.applies(c) + " asleep=" + c.isAsleep() + " target=" + c.getTarget()
                + " ground=" + c.onGround() + " free=" + HerdRhythmGoal.livesFree(c) + " phase=" + dev.primordia.neoforge.wild.spawn.GliderGoal.of(c).phase() + " " + dev.primordia.neoforge.wild.spawn.GliderGoal.of(c).probe()
                + " running=" + c.goals().getAvailableGoals().stream().filter(w -> w.isRunning()).map(w -> w.getGoal().getClass().getSimpleName() + "@" + w.getPriority()).toList();
    }

    private static final net.minecraft.world.level.block.state.BlockState LEAVES =
            Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);

    /** The floor arena has a barrier roof at y 5: gliders need the sky open above it. */
    private static void openRoof(GameTestHelper helper) {
        for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) helper.setBlock(new BlockPos(x, 5, z), Blocks.AIR);
    }

    /** A glider on a leafy perch takes a bout: it glides off and lands somewhere else. */
    @GameTest(template = "floor", batch = "wild_glide", timeoutTicks = 300)
    public static void gliderLeavesItsPerch(GameTestHelper helper) {
        openRoof(helper);
        // A walled yard keeps the glide inside this test's arena (the landing must be in view).
        for (int i = 0; i <= 6; i++) for (int y = 2; y <= 8; y++) {
            helper.setBlock(new BlockPos(i, y, 0), Blocks.STONE);
            helper.setBlock(new BlockPos(i, y, 6), Blocks.STONE);
            helper.setBlock(new BlockPos(0, y, i), Blocks.STONE);
            helper.setBlock(new BlockPos(6, y, i), Blocks.STONE);
        }
        for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(1, y, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(1, 5, 1), LEAVES);
        CreatureEntity c = glider(helper, new BlockPos(1, 6, 1));
        helper.assertTrue(c.has(dev.primordia.core.companion.Abilities.GLIDE), "The glider has wings");
        BlockPos start = c.blockPosition();
        boolean[] glided = new boolean[1];
        // A bout looks at a few random spots, and few of those lie in so small a yard: it looks again until one does.
        helper.onEachTick(() -> {
            if (c.isGliding()) glided[0] = true;
            if (!glided[0]) dev.primordia.neoforge.wild.spawn.GliderGoal.of(c).boutNow();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(glided[0], "Never glided off the perch: " + gliderState(c));
            helper.assertTrue(c.onGround() && !c.isGliding() && !c.blockPosition().equals(start), "Not landed off the perch, at " + c.blockPosition());
        });
    }

    /** A grounded glider flaps back up to a perch nearby. */
    @GameTest(template = "floor", batch = "wild_glide", timeoutTicks = 300)
    public static void gliderRegainsAPerch(GameTestHelper helper) {
        openRoof(helper);
        helper.setBlock(new BlockPos(5, 4, 5), LEAVES);
        CreatureEntity c = glider(helper, new BlockPos(1, 2, 1));
        dev.primordia.neoforge.wild.spawn.GliderGoal.of(c).boutNow();
        BlockPos perch = helper.absolutePos(new BlockPos(5, 5, 5));
        helper.succeedWhen(() -> helper.assertTrue(c.blockPosition().equals(perch) && !c.isNoGravity(),
                "Not on the perch, at " + c.blockPosition() + ": " + gliderState(c)));
    }
}

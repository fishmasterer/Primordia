package dev.primordia.neoforge.test;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.SeaLife;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.wild.FoodChains;
import dev.primordia.neoforge.wild.SeaMeals;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import dev.primordia.neoforge.wild.spawn.WildMark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** In-game checks for life in the open sea (docs/habitats.md, "Life in the sea"). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class OpenSeaGameTests {
    private OpenSeaGameTests() {}

    private static final int R = 9, DEEP = 9;

    private static void fill(GameTestHelper helper, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) helper.getLevel().setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** A basin high over the arena with nothing else alive near it. Returns the middle of its floor, in the water. */
    private static BlockPos sea(GameTestHelper helper) { return sea(helper, helper.absolutePos(new BlockPos(3, 60, 3))); }

    private static BlockPos sea(GameTestHelper helper, BlockPos bed) {
        for (Mob m : helper.getLevel().getEntitiesOfClass(Mob.class, new AABB(bed).inflate(64))) m.discard();
        fill(helper, bed.offset(-R - 1, 0, -R - 1), bed.offset(R + 1, DEEP, R + 1), Blocks.STONE.defaultBlockState());
        fill(helper, bed.offset(-R, 1, -R), bed.offset(R, DEEP, R), Blocks.WATER.defaultBlockState());
        return bed.above();
    }

    private static void drain(GameTestHelper helper, BlockPos floor) {
        for (Mob m : helper.getLevel().getEntitiesOfClass(Mob.class, new AABB(floor).inflate(R + 8))) m.discard();
        fill(helper, floor.offset(-R - 1, -1, -R - 1), floor.offset(R + 1, DEEP - 1, R + 1), Blocks.AIR.defaultBlockState());
    }

    private static CreatureEntity one(GameTestHelper helper, String preset, long herd, String niche, BlockPos at) {
        HerdRhythmGoal.TEST_DAY_TIME.get().put(herd, 2000L);
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        Genome g = Presets.ALL.get(preset).apply(new UUID(herd, 1));
        for (String part : new String[]{"fin_tail", "gill_slits"}) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        c.setGenome(g);
        c.moveTo(Vec3.atBottomCenterOf(at));
        WildMark mark = new WildMark(herd, niche, Niche.Context.WATER, helper.getLevel().getGameTime(), Niche.Rhythm.DIURNAL);
        mark.amphibious = true;
        c.setWildMark(mark);
        c.setDwelling(Dwelling.WATER);
        helper.getLevel().addFreshEntity(c);
        c.setHealth(c.getMaxHealth());
        return c;
    }

    /** Every new kind is built as its niche says: its diet, a swim part, the parts it always wears. */
    @GameTest(template = "floor", batch = "open_sea_kinds")
    public static void everyKindIsBuiltForItsLife(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        List<String> seen = new ArrayList<>();
        for (var key : List.of(Biomes.WARM_OCEAN, Biomes.COLD_OCEAN, Biomes.DEEP_OCEAN, Biomes.BEACH, Biomes.RIVER)) {
            var biome = biomes.getHolderOrThrow(key);
            String id = key.location().toString();
            var here = dev.primordia.core.wild.spawn.Habitats.resolve(id, dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeTags(biome));
            for (Niche n : here.niches()) {
                boolean wader = n.id().equals("tide_waders");
                if (!wader && SeaLife.of(n.id()) == SeaLife.Way.SCHOOL && !n.id().equals("glow_hunters")) continue;
                seen.add(n.id());
                Genome g = WildSpawns.designForNiche(4242, id, biome, n);
                var parts = g.parts().stream().map(dev.primordia.core.genome.PartPlacement::partId).toList();
                Diet diet = Diet.of(g, PartDataLoader.INSTANCE);
                helper.assertTrue(n.body().diet().isEmpty() || n.body().diet().contains(diet.id()), n.id() + " in " + id + " eats " + diet.id());
                helper.assertTrue(parts.containsAll(n.body().parts()), n.id() + " wears " + n.body().parts() + ": " + parts);
                var can = dev.primordia.core.part.StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities();
                helper.assertTrue(wader ? can.contains(Abilities.GILLS) : can.contains(Abilities.SWIM), n.id() + " is fit for the water: " + can);
            }
        }
        for (String kind : List.of("kelp_grazers", "reef_pickers", "shellers", "lurkers", "sea_pack", "glow_hunters", "drifters", "tide_waders"))
            helper.assertTrue(seen.contains(kind), "Somewhere there are " + kind);
        helper.succeed();
    }

    /** A hungry hunter goes for a school of kelp grazers: they ball up and circle, their alpha turns on it, and one is caught in the end. */
    @GameTest(template = "floor", batch = "open_sea_hunt", timeoutTicks = 1200)
    public static void aHunterTakesAKelpGrazerAndTheSchoolBallsUp(GameTestHelper helper) {
        BlockPos floor = sea(helper);
        List<CreatureEntity> school = new ArrayList<>();
        for (int i = 0; i < 5; i++) school.add(one(helper, "starter", 8102, "kelp_grazers", floor.offset(3 + i % 2, 3 + i % 3, i - 2)));
        CreatureEntity hunter = one(helper, "hexapod", 8101, "reef_hunter", floor.offset(-6, 3, 0));
        school.forEach(c -> c.setHealth(2));
        helper.assertTrue(FoodChains.inChain(school.getFirst()) && hunter.diet() == Diet.CARNIVORE, "All in the food chain");
        FoodChains.starve(hunter);
        helper.assertTrue(school.contains(FoodChains.pickPrey(hunter)), "It picks one of them");
        boolean[] balled = new boolean[1];
        helper.onEachTick(() -> {
            var in = school.stream().filter(c -> c.isAlive() && c.foodChain().balled()).toList();
            if (in.size() < 3) return;
            Vec3 mid = in.stream().map(CreatureEntity::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / in.size());
            balled[0] |= in.stream().allMatch(c -> c.position().distanceTo(mid) < 4);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(balled[0], "The school balls up");
            // This fails only after many other tests have run in the same world, never alone, so the message says what held the hunter back.
            helper.assertTrue(school.stream().anyMatch(c -> !c.isAlive()), "One is caught" + WildSpawnGameTests.running(hunter) + ", hungry " + FoodChains.hungry(hunter)
                    + ", phase " + HerdRhythmGoal.phaseOf(hunter) + ", would pick " + FoodChains.pickPrey(hunter) + ", vanilla life " + FoodChains.vanillaLife());
            helper.assertTrue(!FoodChains.hungry(hunter), "And it has eaten");
            drain(helper, floor);
        });
    }

    /** A sheller closes when bitten, and a lurker stays where it lies until something comes close. */
    @GameTest(template = "floor", batch = "open_sea_ways", timeoutTicks = 400)
    public static void aLurkerWaitsAndAShellerCloses(GameTestHelper helper) {
        BlockPos floor = sea(helper);
        CreatureEntity lurker = one(helper, "hexapod", 8201, "lurkers", floor.offset(-6, 0, 0));
        CreatureEntity prey = one(helper, "starter", 8202, "kelp_grazers", floor.offset(6, 0, 0));
        prey.setNoAi(true);
        FoodChains.starve(lurker);
        // A sheller closes at the first bite and takes little of the next.
        CreatureEntity sheller = one(helper, "starter", 8203, "shellers", floor.offset(0, 0, 7));
        sheller.setNoAi(true);
        helper.assertTrue(FoodChains.lands(sheller, lurker) == 1 && FoodChains.lands(sheller, lurker) == SeaLife.CLOSED, "Closed after the first");
        sheller.discard();
        Vec3 lay = lurker.position();
        helper.runAfterDelay(100, () -> {
            helper.assertTrue(lurker.position().distanceTo(lay) < 4 && prey.isAlive() && lurker.getTarget() == null, "It lies in wait: " + lurker.position().distanceTo(lay));
            prey.moveTo(lurker.position().add(4, 0, 0));
            prey.setHealth(1);
        });
        helper.runAfterDelay(101, () -> helper.succeedWhen(() -> {
            helper.assertTrue(!prey.isAlive(), "It lunges at what comes by" + WildSpawnGameTests.running(lurker));
            drain(helper, floor);
        }));
    }

    /** Three of a pack spread round a grazer before one of them strikes. */
    @GameTest(template = "floor", batch = "open_sea_pack", timeoutTicks = 900)
    public static void aPackGoesRoundItsPrey(GameTestHelper helper) {
        BlockPos floor = sea(helper);
        List<CreatureEntity> pack = new ArrayList<>();
        for (int i = 0; i < 3; i++) pack.add(one(helper, "hexapod", 8301, "sea_pack", floor.offset(-8, 3, i - 1)));
        CreatureEntity prey = one(helper, "starter", 8302, "kelp_grazers", floor.offset(0, 3, 0));
        prey.setNoAi(true);
        prey.setHealth(1);
        pack.forEach(FoodChains::starve);
        double[] widest = new double[1];
        helper.onEachTick(() -> {
            if (!prey.isAlive()) return;
            for (CreatureEntity a : pack) for (CreatureEntity b : pack) widest[0] = Math.max(widest[0], a.distanceTo(b));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!prey.isAlive(), "They catch it" + WildSpawnGameTests.running(pack.getFirst()));
            helper.assertTrue(widest[0] > 6, "They spread out first: " + widest[0]);
            drain(helper, floor);
        });
    }

    /** The worldgen patch lays shells on a sea floor, under water. */
    @GameTest(template = "floor", batch = "open_sea_beds")
    public static void shellBedsLieOnTheSeaFloor(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos floor = sea(helper);
        var patch = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shell_bed"));
        for (int i = 0; i < 5; i++) patch.place(level, level.getChunkSource().getGenerator(), level.getRandom(), floor);
        long beds = BlockPos.betweenClosedStream(floor.offset(-R, 0, -R), floor.offset(R, DEEP - 2, R)).filter(p -> level.getBlockState(p).is(SeaMeals.SHELL_BED.get())
                && level.getBlockState(p).getValue(BlockStateProperties.WATERLOGGED) && p.getY() == floor.getY()).count();
        helper.assertTrue(beds >= 3, "Beds laid: " + beds);
        drain(helper, floor);
        helper.succeed();
    }

    /** A plant-eater bites off kelp and seagrass, and only a mouth that bites opens a shell bed, which fills again. */
    @GameTest(template = "floor", batch = "open_sea_meals")
    public static void theSeaFeedsAPlayer(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos floor = sea(helper);
        ServerPlayer grazer = player(helper, floor, "mouth_grazer"), biter = player(helper, floor, "mouth_fangs");
        BlockPos kelp = floor.east(), bed = floor.west();
        level.setBlock(kelp, Blocks.KELP_PLANT.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(kelp.above(), Blocks.KELP.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlockAndUpdate(bed, SeaMeals.SHELL_BED.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        helper.assertTrue(!SeaMeals.eat(biter, kelp) && SeaMeals.eat(grazer, kelp) && grazer.getFoodData().getFoodLevel() == 10 + SeaLife.PLANT_MEAL, "Kelp is a plant-eater's");
        helper.assertTrue(!level.getBlockState(kelp.above()).is(Blocks.KELP) && !level.getBlockState(kelp).isAir(), "Only its tip goes");
        helper.assertTrue(!SeaMeals.eat(grazer, bed) && SeaMeals.eat(biter, bed) && biter.getFoodData().getFoodLevel() == 10 + SeaLife.SHELL_MEAL, "Shells are a biter's");
        helper.assertTrue(!SeaMeals.ShellBed.full(level.getBlockState(bed)) && !SeaMeals.eat(biter, bed), "Eaten out");
        helper.assertTrue(level.getBlockTicks().hasScheduledTick(bed, SeaMeals.SHELL_BED.get()), "It will fill again");
        level.getBlockState(bed).tick(level, bed, level.getRandom());
        helper.assertTrue(SeaMeals.ShellBed.full(level.getBlockState(bed)), "And does");
        drain(helper, floor);
        helper.succeed();
    }

    /** Makes the land between two columns another biome, all the way up. */
    private static void biome(GameTestHelper helper, BlockPos from, BlockPos to, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> key) {
        var level = helper.getLevel();
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(key);
        for (int x = from.getX() >> 4; x <= to.getX() >> 4; x++) for (int z = from.getZ() >> 4; z <= to.getZ() >> 4; z++)
            level.getChunk(x, z).fillBiomesFromNoise((a, b, c, s) -> biome, level.getChunkSource().randomState().sampler());
    }

    /** Off a coast the water runs along it. It carries a swimmer, a school rides it at dusk, and going along counts as a migration. */
    @GameTest(template = "floor", batch = "open_sea_current")
    public static void aSchoolRidesTheCurrentAtDusk(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos here = helper.absolutePos(new BlockPos(3, 0, 3));
        // Sea to the east from a chunk's edge, and the basin 28 blocks off that coast.
        int coast = (here.getX() >> 4) * 16;
        var was = level.getBiome(here).unwrapKey().orElseThrow();
        BlockPos near = new BlockPos(coast, 0, here.getZ() - 80), far = new BlockPos(coast + 111, 0, here.getZ() + 80);
        biome(helper, near, far, Biomes.OCEAN);
        long time = level.getDayTime();
        BlockPos floor = sea(helper, new BlockPos(coast + 28, level.getSeaLevel() - DEEP - 1, here.getZ()));
        BlockPos mid = floor.above(4);
        try {
            Vec3 way = dev.primordia.neoforge.wild.SeaCurrents.at(level, mid);
            helper.assertTrue(way != null && Math.abs(way.z) > 0.9, "It runs along the coast: " + way);
            helper.assertTrue(dev.primordia.neoforge.wild.SeaCurrents.at(level, mid.above(30)) == null, "Not in the air");
            List<CreatureEntity> school = new ArrayList<>();
            for (int i = 0; i < 3; i++) school.add(one(helper, "starter", 8401, "kelp_grazers", mid.offset(i - 1, 0, 0)));
            ServerPlayer p = player(helper, mid, "mouth_grazer");
            level.setDayTime(6000);
            helper.assertTrue(dev.primordia.neoforge.wild.SeaCurrents.next(school.getFirst()) == null, "At noon it goes nowhere");
            level.setDayTime(12500);
            Vec3 next = dev.primordia.neoforge.wild.SeaCurrents.next(school.getFirst());
            helper.assertTrue(next != null && next.subtract(school.getFirst().position()).normalize().dot(way) > 0.99, "At dusk it swims along it: " + next);
            Vec3 before = school.getFirst().getDeltaMovement();
            dev.primordia.neoforge.wild.SeaCurrents.carry(school.getFirst());
            helper.assertTrue(school.getFirst().getDeltaMovement().subtract(before).dot(way) > 0.01, "And is carried");
            int counted = 0;
            for (int i = 0; i < 3 * dev.primordia.core.wild.Currents.CHECKS; i++) if (dev.primordia.neoforge.wild.SeaCurrents.with(p)) counted++;
            helper.assertTrue(counted == 1, "A swimmer that goes along has migrated, once: " + counted);
        } finally {
            level.setDayTime(time);
            drain(helper, floor);
            biome(helper, near, far, was);
        }
        helper.succeed();
    }

    /** Quills fly on under water, but only half as far. */
    @GameTest(template = "floor", batch = "open_sea_shot", timeoutTicks = 200)
    public static void aShotGoesHalfAsFarInWater(GameTestHelper helper) {
        BlockPos floor = sea(helper);
        CreatureEntity by = one(helper, "starter", 8501, "reef_hunter", floor.offset(-8, 4, 0));
        by.setNoAi(true);
        var shot = dev.primordia.core.companion.Shot.QUILLS;
        Vec3 from = by.getEyePosition();
        dev.primordia.neoforge.form.SpitGlob.launch(by, shot, from.add(20, 0, 0), 4);
        double[] far = new double[1];
        helper.onEachTick(() -> {
            for (var g : helper.getLevel().getEntitiesOfClass(dev.primordia.neoforge.form.SpitGlob.class, new AABB(floor).inflate(R + 8))) far[0] = Math.max(far[0], g.position().distanceTo(from));
        });
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(far[0] > shot.range / 2.0 - 3 && far[0] < shot.range / 2.0 + 4, "Half of " + shot.range + ": " + far[0]);
            drain(helper, floor);
            helper.succeed();
        });
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos at, String mouth) {
        ServerPlayer p = TestPlayers.survival(helper);
        p.setGameMode(GameType.SURVIVAL);
        TestPlayers.ready(p);
        Genome g = Presets.ALL.get("starter").apply(p.getUUID());
        g = g.withParts(g.parts().stream().filter(x -> !x.partId().contains("mouth")).toList());
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + mouth).orElseThrow())));
        p.moveTo(Vec3.atBottomCenterOf(at));
        p.getFoodData().setFoodLevel(10);
        return p;
    }

    // ---- the Drifting Giant ---------------------------------------------------------------------------------

    private static CreatureEntity driftingGiant(GameTestHelper helper, BlockPos at) {
        CreatureEntity g = dev.primordia.neoforge.progress.Giants.spawnInSea(helper.getLevel(), at);
        helper.assertTrue(g != null && g.isGiant() && g.isAquatic() && g.isAlive(), "A giant of the drifters");
        return g;
    }

    private static net.minecraft.server.level.ServerPlayer swimmer(GameTestHelper helper, Vec3 at) {
        var p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(at);
        return p;
    }

    /** It swims its loop, and lets a swimmer beside it be. */
    @GameTest(template = "floor", batch = "drifting_giant_calm", timeoutTicks = 300)
    public static void aDriftingGiantLetsYouSwimBeside(GameTestHelper helper) {
        BlockPos floor = sea(helper), at = floor.above(3);
        CreatureEntity g = driftingGiant(helper, at);
        var p = swimmer(helper, Vec3.atCenterOf(at.offset(5, 0, 0)));
        Vec3 from = g.position();
        double[] far = {0};
        helper.onEachTick(() -> far[0] = Math.max(far[0], g.position().distanceTo(from)));
        helper.runAfterDelay(160, () -> {
            helper.assertTrue(g.getTarget() == null && !g.attacksOnSight(p) && p.getHealth() == p.getMaxHealth(), "It has nothing against them");
            helper.assertTrue(g.isInWater(), "It keeps to the water");
            helper.assertTrue(dev.primordia.neoforge.wild.FoodChains.inChain(g) == false, "It neither hunts nor is hunted");
            drain(helper, floor);
            helper.succeed();
        });
    }

    /** Hurt, it turns on whoever did it: it sweeps its tail and never stomps or throws earth, and at half health the wave comes twice. */
    @GameTest(template = "floor", batch = "drifting_giant_fight", timeoutTicks = 900)
    public static void aDriftingGiantFightsWithItsTail(GameTestHelper helper) {
        BlockPos floor = sea(helper), at = floor.above(3);
        CreatureEntity g = driftingGiant(helper, at);
        var p = swimmer(helper, Vec3.atCenterOf(at.offset(5, 0, 0)));
        java.util.Set<dev.primordia.core.companion.MoveRules.Kind> made = new java.util.HashSet<>();
        boolean[] half = {false};
        helper.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            p.setAirSupply(p.getMaxAirSupply());
            if (!p.isAlive()) return;
            p.moveTo(Vec3.atCenterOf(at.offset(5, 0, 0)));
            if (helper.getTick() % 40 == 5) g.hurt(helper.getLevel().damageSources().playerAttack(p), 2);
            if (g.brain().lastMove() != null) made.add(g.brain().lastMove());
            if (!half[0] && made.contains(dev.primordia.core.companion.MoveRules.Kind.TAIL_WAVE)) {
                half[0] = true;
                g.setHealth(g.getMaxHealth() * 0.45f);
                made.clear();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(half[0] && made.contains(dev.primordia.core.companion.MoveRules.Kind.TAIL_WAVE), "It sweeps, before half health and after: " + made + " " + g.getTarget());
            helper.assertTrue(made.stream().noneMatch(k -> k == dev.primordia.core.companion.MoveRules.Kind.STOMP || k == dev.primordia.core.companion.MoveRules.Kind.EARTH), "No stomps, no earth: " + made);
            drain(helper, floor);
        });
    }

    /** It lets be whoever gets out of the water. */
    @GameTest(template = "floor", batch = "drifting_giant_shore", timeoutTicks = 800)
    public static void aDriftingGiantDoesNotFollowAshore(GameTestHelper helper) {
        BlockPos floor = sea(helper);
        CreatureEntity g = driftingGiant(helper, floor.above(3));
        var p = swimmer(helper, Vec3.atBottomCenterOf(floor.offset(R + 1, DEEP, R + 1)));
        g.hurt(helper.getLevel().damageSources().playerAttack(p), 2);
        g.setTarget(p);
        helper.runAfterDelay(dev.primordia.core.progress.GiantRules.LETS_BE_TICKS + 60, () -> {
            helper.assertTrue(g.getTarget() == null && g.isInWater(), "It has let them be: " + g.getTarget() + " " + g.position().subtract(Vec3.atCenterOf(floor)));
            drain(helper, floor);
            helper.succeed();
        });
    }

    /** While a friend still swims it neither ends the fight nor heals, whoever hurt it most: it goes for the friend. */
    @GameTest(template = "floor", batch = "drifting_giant_friend", timeoutTicks = 800)
    public static void aDriftingGiantTurnsToWhoStillSwims(GameTestHelper helper) {
        BlockPos floor = sea(helper);
        CreatureEntity g = driftingGiant(helper, floor.above(3));
        helper.assertTrue(g.getMaxHealth() == (float) dev.primordia.core.progress.GiantRules.SEA_HEALTH, "Its own health: " + g.getMaxHealth());
        g.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(0.01);
        var ashore = swimmer(helper, Vec3.atBottomCenterOf(floor.offset(R + 1, DEEP, R + 1)));
        var swims = swimmer(helper, Vec3.atCenterOf(floor.offset(-5, 3, 0)));
        g.hurt(helper.getLevel().damageSources().playerAttack(swims), 4);
        helper.runAfterDelay(15, () -> g.hurt(helper.getLevel().damageSources().playerAttack(ashore), 60));
        float[] low = {0};
        helper.runAfterDelay(20, () -> low[0] = g.getHealth());
        helper.onEachTick(() -> {
            ashore.moveTo(Vec3.atBottomCenterOf(floor.offset(R + 1, DEEP, R + 1)));
            swims.moveTo(Vec3.atCenterOf(floor.offset(-5, 3, 0)));
            swims.baseTick(); // nobody ticks a mock player, so it would never know that it is in the water
            swims.setHealth(swims.getMaxHealth());
            swims.setAirSupply(swims.getMaxAirSupply());
            if (helper.getTick() % 100 == 50) g.hurt(helper.getLevel().damageSources().playerAttack(swims), 1);
        });
        helper.runAfterDelay(dev.primordia.core.progress.GiantRules.LETS_BE_TICKS + 80, () -> {
            helper.assertTrue(g.getTarget() == swims, "It goes for the one in the water: " + g.getTarget());
            helper.assertTrue(g.getHealth() <= low[0], "And is not whole again: " + low[0] + " to " + g.getHealth());
            drain(helper, floor);
            helper.succeed();
        });
    }

    /** Its wave reaches whoever dives under it. */
    @GameTest(template = "floor", batch = "drifting_giant_under", timeoutTicks = 900)
    public static void theWaveOfADriftingGiantIsAWall(GameTestHelper helper) {
        BlockPos floor = sea(helper), at = floor.above(5);
        CreatureEntity g = driftingGiant(helper, at);
        g.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        // The mock player can't be hurt, so one of its pack is under it.
        CreatureEntity p = Primordia.CREATURE.get().create(helper.getLevel());
        p.setGenome(Presets.ALL.get("starter").apply(new UUID(7, 7)));
        p.tame(swimmer(helper, Vec3.atBottomCenterOf(floor.offset(-R, 0, -R))));
        p.setNoAi(true);
        p.moveTo(Vec3.atBottomCenterOf(floor.offset(6, 0, 0)));
        helper.getLevel().addFreshEntity(p);
        boolean[] caught = {false};
        helper.onEachTick(() -> {
            g.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, g.getYRot(), g.getXRot());
            if (g.combatKind() == dev.primordia.core.companion.MoveRules.Kind.TAIL_WAVE && g.combatPhase() == dev.primordia.core.companion.MoveRules.Phase.STRIKE) caught[0] |= p.getHealth() < p.getMaxHealth();
            else p.setHealth(p.getMaxHealth());
            p.setAirSupply(p.getMaxAirSupply());
            p.moveTo(Vec3.atBottomCenterOf(floor.offset(6, 0, 0)));
            if (helper.getTick() % 40 == 5) g.hurt(helper.getLevel().damageSources().mobAttack(p), 1);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(caught[0], "Not caught yet: " + g.brain().lastMove() + ", " + (g.getY() - p.getY()) + " under it");
            drain(helper, floor);
        });
    }
}

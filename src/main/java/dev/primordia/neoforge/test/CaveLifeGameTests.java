package dev.primordia.neoforge.test;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.CaveGardens;
import dev.primordia.core.wild.DeepLife;
import dev.primordia.core.wild.spawn.Habitats;
import dev.primordia.core.wild.spawn.HerdRhythm;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.Burrowing;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.wild.CaveMeals;
import dev.primordia.neoforge.wild.DeepLives;
import dev.primordia.neoforge.wild.FoodChains;
import dev.primordia.neoforge.wild.spawn.RoofGoal;
import dev.primordia.neoforge.wild.spawn.WildMark;
import dev.primordia.neoforge.worldgen.CaveGardensFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** In-game checks for life in the caves (docs/habitats.md, "Life in the Deep"). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CaveLifeGameTests {
    private CaveLifeGameTests() {}

    /** Half as wide as a cave of the tests is, how high, and how much rock is over it. */
    static final int R = 11, TALL = 7, ROOF = 14;

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** A dark cave high over the arena, in a block of stone with nothing else alive near it. Returns the block over the middle of its floor. */
    static BlockPos cave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rock = helper.absolutePos(new BlockPos(3, 60, 3));
        BlockPos floor = new BlockPos((rock.getX() & ~15) + 8, rock.getY(), (rock.getZ() & ~15) + 8);
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(floor).inflate(64), e -> !(e instanceof ServerPlayer))) e.discard();
        fill(level, floor.offset(-R - 2, -3, -R - 2), floor.offset(R + 2, TALL + ROOF, R + 2), Blocks.STONE.defaultBlockState());
        fill(level, floor.offset(-R, 1, -R), floor.offset(R, TALL, R), Blocks.AIR.defaultBlockState());
        dark(level, floor);
        return floor.above();
    }

    /** Waits for the daylight to go out of a new cave. Light is worked out on a thread of its own, and on a busy machine a whole test can be over before it. */
    private static void dark(ServerLevel level, BlockPos floor) {
        List<java.util.concurrent.CompletableFuture<?>> done = new java.util.ArrayList<>();
        for (int x = (floor.getX() - R - 2) >> 4; x <= (floor.getX() + R + 2) >> 4; x++) for (int z = (floor.getZ() - R - 2) >> 4; z <= (floor.getZ() + R + 2) >> 4; z++)
            done.add(level.getChunkSource().getLightEngine().waitForPendingTasks(x, z));
        level.getChunkSource().getLightEngine().tryScheduleUpdate();
        level.getServer().managedBlock(() -> done.stream().allMatch(java.util.concurrent.CompletableFuture::isDone));
    }

    static void clear(GameTestHelper helper, BlockPos floor) {
        ServerLevel level = helper.getLevel();
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(floor).inflate(R + 16), e -> !(e instanceof ServerPlayer))) e.discard();
        fill(level, floor.offset(-R - 2, -4, -R - 2), floor.offset(R + 2, TALL + ROOF, R + 2), Blocks.AIR.defaultBlockState());
    }

    static ServerPlayer player(GameTestHelper helper, BlockPos at, String mouth) {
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

    /** A plain cave gets a pale mat with grubs in it, only on its own rock, and none at all where somebody has built. */
    @GameTest(template = "floor", batch = "cave_gardens")
    public static void gardensGrowInCavesNobodyBuiltIn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = cave(helper);
        long nests = 0, mats = 0;
        for (long seed = 0; seed < 60; seed++) CaveGardensFeature.lay(level, RandomSource.create(seed), floor);
        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-R, -1, -R), floor.offset(R, TALL, R))) {
            BlockState s = level.getBlockState(p);
            if (s.is(CaveMeals.GRUB_NEST.get())) nests++;
            if (s.is(Blocks.MYCELIUM)) {
                mats++;
                helper.assertTrue(p.getY() == floor.getY() - 1, "On the floor: " + p);
            }
        }
        helper.assertTrue(mats > 30 && nests > 0, "A mat with grubs in it: " + mats + ", " + nests);

        floor = cave(helper);
        for (int x = -R; x <= R; x += 2) for (int z = -R; z <= R; z += 2) level.setBlock(floor.offset(x, 0, z), Blocks.OAK_PLANKS.defaultBlockState(), 2);
        for (long seed = 0; seed < 60; seed++) CaveGardensFeature.lay(level, RandomSource.create(seed), floor);
        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-R, -1, -R), floor.offset(R, TALL, R)))
            helper.assertTrue(!level.getBlockState(p).is(Blocks.MYCELIUM), "Not where somebody lives: " + p);
        clear(helper, floor);
        helper.succeed();
    }

    /** A plant-eater bites off a garden, which is bare until it grows back, and a mouth that bites opens a grub nest. */
    @GameTest(template = "floor", batch = "cave_meals", timeoutTicks = 200)
    public static void theDeepFeedsAPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = cave(helper), mat = floor.east(2).below(), nest = floor.west(2);
        ServerPlayer grazer = player(helper, floor, "mouth_grazer"), biter = player(helper, floor, "mouth_fangs");
        level.setBlockAndUpdate(mat, Blocks.MYCELIUM.defaultBlockState());
        level.setBlockAndUpdate(mat.above(), Blocks.BROWN_MUSHROOM.defaultBlockState());
        level.setBlockAndUpdate(nest, CaveMeals.GRUB_NEST.get().defaultBlockState());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(CaveMeals.garden(level, mat), "It is dark in there")).thenExecute(() -> {
            helper.assertTrue(!CaveMeals.eat(biter, mat.above()) && CaveMeals.eat(grazer, mat.above()), "Fungus is a plant-eater's");
            helper.assertTrue(grazer.getFoodData().getFoodLevel() == 10 + CaveGardens.GARDEN_MEAL, "It feeds: " + grazer.getFoodData().getFoodLevel());
            helper.assertTrue(level.getBlockState(mat).is(CaveMeals.GRAZED.get()) && level.getBlockState(mat.above()).isAir(), "Bare after a bite");
            helper.assertTrue(!CaveMeals.eat(grazer, mat) && level.getBlockTicks().hasScheduledTick(mat, CaveMeals.GRAZED.get()), "Till it grows back");
            level.getBlockState(mat).tick(level, mat, level.getRandom());
            helper.assertTrue(level.getBlockState(mat).is(Blocks.MYCELIUM), "As it was: " + level.getBlockState(mat));

            helper.assertTrue(!CaveMeals.eat(grazer, nest) && CaveMeals.eat(biter, nest), "Grubs are a biter's");
            helper.assertTrue(biter.getFoodData().getFoodLevel() == 10 + CaveGardens.GRUB_MEAL, "They feed: " + biter.getFoodData().getFoodLevel());
            helper.assertTrue(!CaveMeals.GrubNest.full(level.getBlockState(nest)) && !CaveMeals.eat(biter, nest), "Dug out");
            level.getBlockState(nest).tick(level, nest, level.getRandom());
            helper.assertTrue(CaveMeals.GrubNest.full(level.getBlockState(nest)), "And full again after a day");
            clear(helper, floor);
        }).thenSucceed();
    }

    // ---- the five kinds ----------------------------------------------------------------------------------------------

    private static Niche niche(String id) {
        return Habitats.resolve("minecraft:plains", "minecraft:is_overworld"::equals).niches().stream().filter(n -> n.id().equals(id)).findFirst().orElseThrow();
    }

    /** One of a kind, built as its niche says for this world. */
    private static CreatureEntity one(GameTestHelper helper, String kind, long herd, BlockPos at) {
        ServerLevel level = helper.getLevel();
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setGenome(WildSpawns.designForNiche(4242, "minecraft:plains", level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS), niche(kind)));
        c.moveTo(Vec3.atBottomCenterOf(at));
        // A clock on which it forages now, and all through the longest of these tests: a rest is short enough to fall between two looks.
        long id = herd;
        while (!foragesFor(level, id, 2400)) id += 1000;
        c.setWildMark(new WildMark(id, kind, Niche.Context.CAVE, level.getGameTime(), Niche.Rhythm.RESTLESS));
        c.setDwelling(Dwelling.UNDERGROUND);
        c.setPersistenceRequired(); // or it goes, as wild ones do, half a minute on with no player near
        level.addFreshEntity(c);
        c.setHealth(c.getMaxHealth());
        return c;
    }

    private static boolean foragesFor(ServerLevel level, long herd, int ticks) {
        for (int t = 0; t <= ticks; t += 400)
            if (HerdRhythm.phase(Niche.Rhythm.RESTLESS, 0, level.getGameTime() + t, herd) != HerdRhythm.Phase.FORAGE) return false;
        return true;
    }

    /** Every kind is built as its niche says, in every biome's caves. */
    @GameTest(template = "floor", batch = "cave_kinds")
    public static void everyCaveKindIsBuiltForItsLife(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for (var key : List.of(Biomes.PLAINS, Biomes.LUSH_CAVES, Biomes.DRIPSTONE_CAVES, Biomes.TAIGA, Biomes.DESERT))
            for (String kind : List.of("mat_grazers", "grub_diggers", "ceiling_droppers", "blind_hunters", "roof_gliders"))
                for (long world = 1; world < 6; world++) {
                    Genome g = WildSpawns.designForNiche(world, key.location().toString(), biomes.getHolderOrThrow(key), niche(kind));
                    Diet diet = Diet.of(g, PartDataLoader.INSTANCE);
                    helper.assertTrue(niche(kind).body().diet().isEmpty() || niche(kind).body().diet().contains(diet.id()), kind + " eats " + diet.id());
                    boolean eyes = g.parts().stream().anyMatch(p -> PartDataLoader.INSTANCE.get(p.partId()).map(d -> d.slot().is(PartSlot.EYES)).orElse(false));
                    helper.assertTrue(eyes != kind.equals("blind_hunters"), kind + " has eyes: " + eyes);
                    if (kind.equals("roof_gliders")) helper.assertTrue(StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities().contains(Abilities.GLIDE), "It has wings");
                }
        helper.succeed();
    }

    /** A herd eats what grows round it, and with that bare it moves on to the next garden. */
    @GameTest(template = "floor", batch = "cave_herd", timeoutTicks = 2400)
    public static void aHerdMovesOnToTheNextGarden(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = cave(helper), here = floor.offset(-9, -1, -9), there = floor.offset(9, -1, 9);
        level.setBlockAndUpdate(here, Blocks.MYCELIUM.defaultBlockState());
        for (int i = 0; i < 3; i++) level.setBlockAndUpdate(there.offset(-i, 0, 0), Blocks.MYCELIUM.defaultBlockState());
        CreatureEntity[] of = new CreatureEntity[1];
        helper.startSequence().thenWaitUntil(() -> // a cave this new keeps its daylight a while, and nothing in the light is a garden
                helper.assertTrue(CaveMeals.garden(level, here) && CaveMeals.garden(level, there), "Dark enough for both gardens")
        ).thenExecute(() -> of[0] = one(helper, "mat_grazers", 71, here.above().east())).thenWaitUntil(() -> {
            CreatureEntity c = of[0];
            if (level.getBlockState(here).is(CaveMeals.GRAZED.get()) && c.foodChain().deep.next() == null) c.foodChain().deep.starve();
            helper.assertTrue(level.getBlockState(here).is(CaveMeals.GRAZED.get()), "The first is eaten bare" + WildSpawnGameTests.running(c));
            helper.assertTrue(c.blockPosition().distManhattan(there) < 9, "It goes to the next, " + c.getBbWidth() + " wide: " + c.blockPosition() + WildSpawnGameTests.running(c) + " of " + there + ", " + c.foodChain().deep.next());
            clear(helper, floor);
        }).thenSucceed();
    }

    /** A digger opens a grub nest, and makes for a crack in the rock when something is after it. */
    @GameTest(template = "floor", batch = "cave_diggers", timeoutTicks = 900)
    public static void aDiggerEatsGrubsAndHidesInACrack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = cave(helper), nest = floor.offset(-4, 0, 0), crack = floor.offset(R + 1, 0, 0);
        level.setBlockAndUpdate(nest, CaveMeals.GRUB_NEST.get().defaultBlockState());
        for (BlockPos p : List.of(crack, crack.above())) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        CreatureEntity c = one(helper, "grub_diggers", 72, floor);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!CaveMeals.GrubNest.full(level.getBlockState(nest)), "It digs up the nest" + WildSpawnGameTests.running(c)))
                .thenExecute(() -> {
                    helper.assertTrue(!FoodChains.hungry(c), "It hunts nothing");
                    c.getNavigation().stop();
                    c.moveTo(Vec3.atBottomCenterOf(crack.west(5)));
                    CreatureEntity hunter = one(helper, "blind_hunters", 73, floor.west(3));
                    hunter.setNoAi(true);
                    FoodChains.spook(c, hunter);
                }).thenWaitUntil(() -> {
                    helper.assertTrue(DeepLives.crack(level, c.blockPosition()), "In the crack: " + c.blockPosition() + " of " + crack + ", " + c.getBbWidth() + " wide, " + c.getBbHeight() + " high" + WildSpawnGameTests.running(c));
                    clear(helper, floor);
                }).thenSucceed();
    }

    /** A dropper hangs from the roof, and comes down on what walks under it. */
    @GameTest(template = "floor", batch = "cave_droppers", timeoutTicks = 600)
    public static void aDropperFallsOnWhatWalksUnder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = cave(helper);
        CreatureEntity c = one(helper, "ceiling_droppers", 74, floor), prey = one(helper, "grub_diggers", 75, floor.offset(-R + 1, 0, -R + 1));
        prey.setNoAi(true);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(c.isHanging() && c.isNoGravity() && c.getY() > floor.getY() + 3, "It hangs: " + c.position() + WildSpawnGameTests.running(c));
        }).thenExecute(() -> {
            FoodChains.starve(c);
            prey.moveTo(c.getX(), floor.getY(), c.getZ());
        }).thenWaitUntil(() -> {
            helper.assertTrue(prey.getHealth() < prey.getMaxHealth(), "It drops on it: " + c.position() + ", " + RoofGoal.of(c).phase());
            helper.assertTrue(!c.isNoGravity() && !c.isHanging(), "And has let go");
            clear(helper, floor);
        }).thenSucceed();
    }

    /** Roof gliders hang in a hall, glide down across it and go up again. */
    @GameTest(template = "floor", batch = "cave_gliders", timeoutTicks = 2400)
    public static void roofGlidersGlideFromRoofToRoof(GameTestHelper helper) {
        BlockPos floor = cave(helper);
        CreatureEntity c = one(helper, "roof_gliders", 76, floor);
        Set<RoofGoal.Phase> seen = new HashSet<>();
        int[] hung = {0};
        helper.onEachTick(() -> {
            var now = RoofGoal.of(c).phase();
            if (now == RoofGoal.Phase.HANG && seen.add(now)) RoofGoal.of(c).hungLong();
            if (now == RoofGoal.Phase.GLIDE) seen.add(now);
            if (now == RoofGoal.Phase.HANG && seen.contains(RoofGoal.Phase.GLIDE)) hung[0]++;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(hung[0] > 10, "Hangs, glides and hangs again: " + seen + ", " + RoofGoal.of(c).describe());
            clear(helper, floor);
        });
    }

    /** A blind hunter goes for whoever it hears, and loses them when they keep still. */
    @GameTest(template = "floor", batch = "cave_blind", timeoutTicks = 400)
    public static void aBlindHunterGoesByItsEars(GameTestHelper helper) {
        BlockPos floor = cave(helper);
        CreatureEntity c = one(helper, "blind_hunters", 77, floor.offset(-9, 0, 0));
        ServerPlayer p = player(helper, floor.offset(3, 0, 0), "mouth_fangs");
        c.setNoAi(true);
        p.setKnownMovement(new Vec3(0.2, 0, 0));
        helper.assertTrue(!DeepLives.hears(c, p) && !c.attacksOnSight(p), "A walk 12 blocks off isn't heard");
        p.setSprinting(true);
        helper.assertTrue(DeepLives.hears(c, p) && c.attacksOnSight(p), "A sprint is: " + c.wantsAsPrey(p));
        p.setSprinting(false);
        p.moveTo(Vec3.atBottomCenterOf(floor.offset(-4, 0, 0)));
        helper.assertTrue(c.attacksOnSight(p), "A walk is from nearer by");
        p.setShiftKeyDown(true);
        p.setPose(net.minecraft.world.entity.Pose.CROUCHING);
        helper.assertTrue(!c.attacksOnSight(p), "A crouch never is");
        p.setShiftKeyDown(false);
        p.setPose(net.minecraft.world.entity.Pose.STANDING);
        p.setKnownMovement(Vec3.ZERO);
        helper.assertTrue(!c.attacksOnSight(p), "Nor is standing still");
        c.setNoAi(false);
        c.setTarget(p);
        helper.onEachTick(() -> p.moveTo(c.getX() + (c.getX() > floor.getX() ? -6 : 6), floor.getY(), floor.getZ()));
        helper.succeedWhen(() -> {
            helper.assertTrue(c.tickCount > DeepLife.FORGETS && c.getTarget() == null, "It loses who keeps still: " + c.getTarget());
            clear(helper, floor);
        });
    }

    // ---- burrowing ---------------------------------------------------------------------------------------------------

    /** Claws push a tunnel as wide as their owner through soft ground: never through stone, nor near what somebody built. */
    @GameTest(template = "floor", batch = "burrow", timeoutTicks = 200)
    public static void clawsBurrowThroughSoftGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = cave(helper);
        ServerPlayer p = player(helper, floor, "mouth_fangs");
        fill(level, floor.offset(1, 0, -4), floor.offset(8, 2, 4), Blocks.DIRT.defaultBlockState());
        fill(level, floor.offset(1, 3, -4), floor.offset(8, 3, 4), Blocks.SAND.defaultBlockState());
        fill(level, floor.offset(1, 2, 0), floor.offset(1, 2, 0), Blocks.SAND.defaultBlockState());
        level.setBlockAndUpdate(floor.offset(4, 0, 0), Blocks.STONE.defaultBlockState());
        p.setYRot(-90);
        p.setXRot(0);
        Burrowing.hold(p, true);
        helper.onEachTick(() -> { if (helper.getTick() < 36) Burrowing.tick(p); }); // nobody ticks a player of a test
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(!level.getBlockState(floor.east()).isAir(), "Without claws nothing gives");
            var form = dev.primordia.neoforge.form.Forms.genome(p).orElseThrow();
            dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(GenomeEdits.addPart(form, PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow())));
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(level.getBlockState(floor.east()).isAir() && level.getBlockState(floor.east().above()).isAir(), "A block in half a second, as high as it is");
            helper.assertTrue(!level.getBlockState(floor.east().south()).isAir() && !level.getBlockState(floor.east().north()).isAir(), "And no wider");
            helper.assertTrue(level.getBlockState(floor.offset(1, 2, 0)).is(Blocks.SANDSTONE), "Sand over it is packed: " + level.getBlockState(floor.offset(1, 2, 0)));
            Burrowing.hold(p, false);
            p.moveTo(Vec3.atBottomCenterOf(floor.east()));
            helper.assertTrue(Burrowing.dig(p) == null && level.getBlockState(floor.east(2)).isAir(), "On it goes");
            p.moveTo(Vec3.atBottomCenterOf(floor.east(2)));
            helper.assertTrue(Burrowing.dig(p) == null, "And on");
            p.moveTo(Vec3.atBottomCenterOf(floor.east(3)));
            helper.assertTrue(Burrowing.dig(p) == Burrowing.No.HARD, "Stone holds");
            level.setBlockAndUpdate(floor.offset(4, 0, 0), Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(floor.offset(7, 1, 1), Blocks.OAK_PLANKS.defaultBlockState());
            helper.assertTrue(Burrowing.dig(p) == Burrowing.No.BUILT && !level.getBlockState(floor.offset(4, 0, 0)).isAir(), "Not near a wall somebody made");
            level.setBlockAndUpdate(floor.offset(7, 1, 1), Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(floor.offset(4, 0, 1), Blocks.WATER.defaultBlockState());
            helper.assertTrue(Burrowing.dig(p) == Burrowing.No.FLUID, "Nor into water");
            level.setBlockAndUpdate(floor.offset(4, 0, 1), Blocks.DIRT.defaultBlockState());
            p.setXRot(45);
            fill(level, floor.offset(3, -1, -1), floor.offset(6, -1, 1), Blocks.DIRT.defaultBlockState());
            helper.assertTrue(Burrowing.dig(p) == null && level.getBlockState(floor.offset(4, -1, 0)).isAir() && level.getBlockState(floor.offset(4, 1, 0)).isAir(), "Looking down it slopes down, with head room");
            clear(helper, floor);
            helper.succeed();
        });
    }
}

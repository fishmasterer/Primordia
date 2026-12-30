package dev.primordia.neoforge.test;

import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.nest.NestLevels;
import dev.primordia.core.nest.NestPlace;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.NestKeeping;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.nest.NestCare;
import dev.primordia.neoforge.nest.NestJobs;
import dev.primordia.neoforge.nest.NestPlaces;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.tribe.TribePaint;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In-game checks for a home in any layer (docs/nest.md): the Reef Nest on the seabed and the Den in the rock. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class NestPlaceGameTests {
    private NestPlaceGameTests() {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static void fill(ServerLevel level, BlockPos from, BlockPos to, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) level.setBlock(p, s, QUIET);
    }

    /** A basin of water high over the arena, {@code r} blocks to each side and six deep; its bed is at the returned height. */
    private static BlockPos sea(GameTestHelper helper, int r) {
        ServerLevel level = helper.getLevel();
        BlockPos bed = helper.absolutePos(new BlockPos(3, 60, 3));
        for (Entity e : level.getEntitiesOfClass(Entity.class, new AABB(bed).inflate(r + 32), e -> !(e instanceof ServerPlayer))) e.discard();
        fill(level, bed.offset(-r - 1, 0, -r - 1), bed.offset(r + 1, 6, r + 1), Blocks.STONE.defaultBlockState());
        fill(level, bed.offset(-r, 1, -r), bed.offset(r, 6, r), Blocks.WATER.defaultBlockState());
        return bed;
    }

    private static void drain(GameTestHelper helper, BlockPos bed, int r) {
        for (Entity e : helper.getLevel().getEntitiesOfClass(Entity.class, new AABB(bed).inflate(r + 8), e -> !(e instanceof ServerPlayer))) e.discard();
        fill(helper.getLevel(), bed.offset(-r - 1, 0, -r - 1), bed.offset(r + 1, 6, r + 1), Blocks.AIR.defaultBlockState());
    }

    private static ServerPlayer owner(GameTestHelper helper, BlockPos at) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(Vec3.atBottomCenterOf(at));
        NestBlock.hatch(p);
        return p;
    }

    private static NestBlockEntity nest(GameTestHelper helper, ServerPlayer p, BlockPos at) {
        BlockState s = Primordia.NEST.get().defaultBlockState().setValue(NestBlock.WATERLOGGED, helper.getLevel().getFluidState(at).is(FluidTags.WATER));
        helper.getLevel().setBlockAndUpdate(at, s);
        NestBlockEntity nest = (NestBlockEntity) helper.getLevel().getBlockEntity(at);
        nest.claim(p);
        Nests.setHome(p, nest);
        nest.lookRound();
        return nest;
    }

    private static CreatureEntity creature(GameTestHelper helper, ServerPlayer p, BlockPos at, String... parts) {
        Genome g = NestWorkGameTests.worker(p.getUUID());
        for (String part : parts) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + part).orElseThrow());
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        c.setGenome(g);
        c.moveTo(Vec3.atBottomCenterOf(at));
        helper.getLevel().addFreshEntity(c);
        c.tame(p);
        c.setHealth(c.getMaxHealth());
        return c;
    }

    /** On the seabed a Nest is a Reef Nest: it looks it, holds water, asks for what the sea has, and brings its owner back in the water. */
    @GameTest(template = "floor", batch = "nest_reef", timeoutTicks = 100)
    public static void aNestOnTheSeabedIsAReefNest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos bed = sea(helper, 8), at = bed.above();
        ServerPlayer p = owner(helper, bed.above(3));
        NestBlockEntity nest = nest(helper, p, at);
        helper.assertTrue(nest.place() == Dwelling.WATER, "A Reef Nest: " + nest.place());
        helper.assertTrue(level.getBlockState(at).getValue(NestBlock.LOOK) == NestBlock.Look.REEF && level.getFluidState(at).is(FluidTags.WATER), "Of coral, with water in it");
        var spot = Nests.freeSpot(level, nest);
        helper.assertTrue(spot != null && level.getFluidState(spot).is(FluidTags.WATER), "Its owner comes back in the water: " + spot);

        // An old Nest kept a pocket of air: it lets the water in.
        level.setBlock(at, level.getBlockState(at).setValue(NestBlock.WATERLOGGED, false).setValue(NestBlock.LOOK, NestBlock.Look.LAND), QUIET);
        nest.lookRound();
        helper.assertTrue(level.getFluidState(at).is(FluidTags.WATER) && nest.owner() != null, "An old one lets the water in and stays its owner's");

        // Who can't breathe there can't live there.
        CreatureEntity walker = creature(helper, p, at.above(2)), diver = creature(helper, p, at.above(2), "gill_slits");
        helper.assertTrue(NestKeeping.settle(nest, walker) != null && nest.residents().isEmpty(), "One with lungs only is turned away");
        helper.assertTrue(NestKeeping.settle(nest, diver) == null && diver.livesInWater(), "One with gills moves in and swims");

        for (int l = 2; l <= NestLevels.MAX; l++) for (var c : NestLevels.items(l, nest.place())) {
            var id = net.minecraft.resources.ResourceLocation.parse(c.item());
            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id), "Level " + l + " asks for a real item: " + id);
        }

        // Drained, it is a Nest on land again.
        fill(level, at.above(), at.above(5), Blocks.AIR.defaultBlockState());
        nest.lookRound();
        helper.assertTrue(nest.place() == Dwelling.LAND && level.getBlockState(at).getValue(NestBlock.LOOK) == NestBlock.Look.LAND, "Drained, it is on land");
        drain(helper, bed, 8);
        helper.succeed();
    }

    /** A gilled Gatherer picks the kelp round a Reef Nest, leaves its foot to grow, and the food is the Nest's. */
    @GameTest(template = "floor", batch = "nest_reef_gather", timeoutTicks = 1600)
    public static void aReefGathererPicksKelp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        level.setDayTime(1000);
        BlockPos bed = sea(helper, 8), at = bed.above(), foot = bed.offset(4, 1, 0);
        ServerPlayer p = owner(helper, bed.above(7));
        p.getFoodData().setFoodLevel(20);
        NestBlockEntity nest = nest(helper, p, at);
        nest.setNestLevel(2);
        for (int y = 0; y < 3; y++) level.setBlock(foot.above(y), Blocks.KELP_PLANT.defaultBlockState(), QUIET);
        level.setBlock(foot.above(3), Blocks.KELP.defaultBlockState(), QUIET);
        level.setBlockAndUpdate(at.west(2), TribePaint.KELP_BED.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        CreatureEntity c = creature(helper, p, at.above(2), "gill_slits");
        helper.assertTrue(NestKeeping.settle(nest, c) == null && NestJobs.pin(nest, c.getUUID(), Roles.GATHERER), "Lives and gathers there");
        helper.succeedWhen(() -> {
            helper.assertTrue(nest.food() > 0, "Kelp feeds the Nest");
            helper.assertTrue(!level.getBlockState(foot.above(3)).is(Blocks.KELP) && level.getBlockState(foot).is(Blocks.KELP) || level.getBlockState(foot).is(Blocks.KELP_PLANT), "Its foot still stands");
            helper.assertTrue(NestCare.look(nest).beds() == 1, "The Kelp Bed counts: " + NestCare.look(nest).beds());
            helper.assertTrue(c.isInWater() && c.getHealth() == c.getMaxHealth(), "It never went short of breath");
            drain(helper, bed, 8);
        });
    }

    /** Raiders of a Reef Nest come through the water, and leave when it ends. */
    @GameTest(template = "floor", batch = "nest_reef_raid", timeoutTicks = 100)
    public static void raidersOfAReefNestSwim(GameTestHelper helper) {
        int r = 34;
        BlockPos bed = sea(helper, r);
        helper.getLevel().setDayTime(1000);
        ServerPlayer p = owner(helper, bed.above(3));
        NestBlockEntity nest = nest(helper, p, bed.above());
        Genome g = GenomeEdits.addPart(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), PartDataLoader.INSTANCE.get("primordia:gill_slits").orElseThrow());
        Raids.Raid raid = Raids.start(p, nest, "test:raider", "Raider", g, 0);
        Raids.tickAll(p.server);
        helper.assertTrue(raid.spawned(), "They come");
        for (CreatureEntity c : raid.raiders) helper.assertTrue(c.livesInWater() && helper.getLevel().getFluidState(c.blockPosition()).is(FluidTags.WATER), "In the water: " + c.blockPosition());
        raid.raiders.forEach(c -> c.kill());
        Raids.tickAll(p.server);
        helper.assertTrue(raid.outcome == Raids.Outcome.DEFENDED && raid.pests.stream().noneMatch(Entity::isAlive), "Beaten off");
        drain(helper, bed, r);
        helper.succeed();
    }

    /** In the dark under rock a Nest is a Den, where only who sees in the dark or has a light works at full speed. Under planks it isn't. */
    @GameTest(template = "floor", batch = "nest_den", timeoutTicks = 300)
    public static void aNestInTheRockIsADen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(3, 60, 3)), at = floor.above();
        fill(level, floor.offset(-8, 0, -8), floor.offset(8, 9, 8), Blocks.STONE.defaultBlockState());
        fill(level, floor.offset(-5, 1, -5), floor.offset(5, 3, 5), Blocks.AIR.defaultBlockState());
        TestLight.openSky(level, floor.offset(-8, 0, -8), floor.offset(8, 9, 8)); // a floor left up there would count as rock over the planks
        TestLight.settle(level, floor.offset(-8, 0, -8), floor.offset(8, 0, 8));
        ServerPlayer p = owner(helper, at.east(2));
        NestBlockEntity nest = nest(helper, p, at);
        CreatureEntity c = creature(helper, p, at.south(2));
        c.setNoAi(true);
        helper.startSequence().thenWaitUntil(() -> { // once the light has settled
            nest.lookRound();
            helper.assertTrue(nest.place() == Dwelling.UNDERGROUND, "A Den: " + nest.place());
        }).thenExecute(() -> {
            helper.assertTrue(level.getBlockState(at).getValue(NestBlock.LOOK) == NestBlock.Look.DEN, "It looks it");
            helper.assertTrue(NestKeeping.settle(nest, c) == null, "Anyone can live there");
            double dark = NestPlaces.sight(level, nest, c);
            helper.assertTrue(dark == (c.elements().body().seesInDark() ? 1 : NestPlace.IN_THE_DARK), "Unlit, work goes by its eyes: " + dark);
            level.setBlockAndUpdate(at.offset(1, 1, 0), Blocks.GLOWSTONE.defaultBlockState());
        }).thenWaitUntil(() -> helper.assertTrue(NestPlaces.sight(level, nest, c) == 1, "Lit, it goes at full speed"))
                .thenExecute(() -> {
                    fill(level, floor.offset(-8, 5, -8), floor.offset(8, 9, 8), Blocks.AIR.defaultBlockState());
                    fill(level, floor.offset(-8, 4, -8), floor.offset(8, 4, 8), Blocks.OAK_PLANKS.defaultBlockState());
                    nest.lookRound();
                    helper.assertTrue(nest.place() == Dwelling.LAND, "Under a plank roof it is a Nest on land: " + nest.place());
                    c.discard();
                    fill(level, floor.offset(-8, 0, -8), floor.offset(8, 9, 8), Blocks.AIR.defaultBlockState());
                }).thenSucceed();
    }

    /** Raiders of a Den come along its tunnel, never through the rock from above. */
    @GameTest(template = "floor", batch = "nest_den_raid", timeoutTicks = 300)
    public static void raidersOfADenComeUpTheTunnel(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(3, 60, 3)), at = floor.above();
        fill(level, floor.offset(-7, 0, -7), floor.offset(36, 9, 7), Blocks.STONE.defaultBlockState());
        fill(level, floor.offset(-3, 1, -3), floor.offset(3, 3, 3), Blocks.AIR.defaultBlockState());
        fill(level, floor.offset(4, 1, -1), floor.offset(34, 3, 1), Blocks.AIR.defaultBlockState());
        TestLight.settle(level, floor.offset(-7, 0, -7), floor.offset(36, 0, 7));
        ServerPlayer p = owner(helper, at.south(2));
        NestBlockEntity nest = nest(helper, p, at);
        helper.startSequence().thenWaitUntil(() -> {
            nest.lookRound();
            helper.assertTrue(nest.place() == Dwelling.UNDERGROUND, "A Den: " + nest.place());
        }).thenExecute(() -> {
            Raids.Raid raid = Raids.start(p, nest, "test:raider", "Raider", Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), 0);
            Raids.tickAll(p.server);
            helper.assertTrue(raid.spawned(), "They come");
            for (CreatureEntity c : raid.raiders) helper.assertTrue(c.getY() < floor.getY() + 4 && c.getX() - at.getX() >= 10, "In the tunnel: " + c.blockPosition());
            raid.raiders.forEach(c -> c.kill());
            Raids.tickAll(p.server);
            fill(level, floor.offset(-7, 0, -7), floor.offset(36, 9, 7), Blocks.AIR.defaultBlockState());
        }).thenSucceed();
    }

    /** A Den goes from level 1 to 5 on what the caves hold, with rock overhead the whole way. */
    @GameTest(template = "floor", batch = "nest_den_grows", timeoutTicks = 300)
    public static void aDenReachesItsLastLevelUnderRock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(3, 60, 3)), at = floor.above();
        fill(level, floor.offset(-8, 0, -8), floor.offset(8, 9, 8), Blocks.STONE.defaultBlockState());
        fill(level, floor.offset(-5, 1, -5), floor.offset(5, 3, 5), Blocks.AIR.defaultBlockState());
        TestLight.settle(level, floor.offset(-8, 0, -8), floor.offset(8, 0, 8));
        ServerPlayer p = owner(helper, at.east(2));
        dev.primordia.neoforge.dwell.PlayerElements.bear(p, Dwelling.UNDERGROUND);
        NestBlockEntity nest = nest(helper, p, at);
        helper.startSequence().thenWaitUntil(() -> {
            nest.lookRound();
            helper.assertTrue(nest.place() == Dwelling.UNDERGROUND, "A Den: " + nest.place());
        }).thenExecute(() -> {
            dev.primordia.neoforge.progress.Progression.giveDna(p, 20000, "a test");
            helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).level() == 5, "Level 5, not " + dev.primordia.neoforge.data.Evolution.get(p).level());
            level.setBlockAndUpdate(at.offset(3, 0, 3), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "moss_bed")).defaultBlockState());
            for (String kind : new String[]{"test:a", "test:b", "test:c"}) dev.primordia.neoforge.data.Journals.befriended(p, kind, kind);
            dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.BEAST, "Mat grazer", "alpha");
            for (int i = 0; i < 3; i++) dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.FOSSILS);
            dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.MIGRATIONS);
            dev.primordia.neoforge.data.Journals.tally(p, dev.primordia.core.journal.JournalExtras.BORN_FRIENDS);
            nest.yard().forTestsDid(5, 1, 1);
            for (int next = 2; next <= dev.primordia.core.nest.NestLevels.MAX; next++) {
                for (var cost : dev.primordia.core.nest.NestLevels.items(next, Dwelling.UNDERGROUND))
                    p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(cost.item())), cost.count()));
                String why = dev.primordia.neoforge.nest.NestUpgrades.upgrade(p, nest);
                helper.assertTrue(why.isEmpty() && nest.nestLevel() == next, "Level " + next + ": " + why);
                nest.lookRound();
                helper.assertTrue(nest.place() == Dwelling.UNDERGROUND, "Still a Den at level " + next);
            }
            fill(level, floor.offset(-8, 0, -8), floor.offset(8, 9, 8), Blocks.AIR.defaultBlockState());
        }).thenSucceed();
    }
}

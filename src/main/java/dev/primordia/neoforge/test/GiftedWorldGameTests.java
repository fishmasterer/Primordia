package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What each kind of world is good for and its hardship (docs/world-gifts.md). Each test holds the ground round it as one kind, so each has a batch of its own. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GiftedWorldGameTests {
    private GiftedWorldGameTests() {}

    private static final BlockPos MID = new BlockPos(3, 2, 3);

    /** A tribe that another test left may claim this ground at any moment, and then a stranger can't build or break on it. */
    private static void unclaimed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x <= 6; x += 6) for (int z = 0; z <= 6; z += 6) {
            BlockPos at = helper.absolutePos(new BlockPos(x, 2, z));
            Claims.ownerAt(level.getServer(), level.dimension(), at).ifPresent(o -> Claims.unclaim(level.getServer(), Claims.chunk(level.dimension(), at), o));
        }
    }

    private static void hold(GameTestHelper helper, WorldGifts w, boolean hard) {
        unclaimed(helper);
        GiftedWorlds.forTestsHold(helper.getLevel(), w, helper.absolutePos(MID), hard);
    }

    private static void done(GameTestHelper helper) {
        GiftedWorlds.forTestsLetGo(helper.getLevel());
        helper.succeed();
    }

    private static FurnaceBlockEntity furnace(GameTestHelper helper, BlockPos at, int coal) {
        helper.setBlock(at, Blocks.FURNACE);
        FurnaceBlockEntity f = helper.getBlockEntity(at);
        f.setItem(0, new ItemStack(Items.RAW_IRON, 8));
        if (coal > 0) f.setItem(1, new ItemStack(Items.COAL, coal));
        return f;
    }

    /** A survival player with this in hand uses it on the top of a block. */
    private static void use(GameTestHelper helper, ServerPlayer p, ItemStack s, BlockPos on) {
        BlockPos at = helper.absolutePos(on);
        p.setItemInHand(InteractionHand.MAIN_HAND, s);
        p.moveTo(at.getX() + 0.5, at.getY() + 3, at.getZ() + 0.5);
        p.gameMode.useItemOn(p, helper.getLevel(), s, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false));
    }

    private static int buds(GameTestHelper helper, BlockPos budding) {
        helper.setBlock(budding, Blocks.BUDDING_AMETHYST);
        for (Direction d : Direction.values()) helper.setBlock(budding.relative(d), Blocks.AIR);
        ServerLevel level = helper.getLevel();
        RandomSource random = RandomSource.create(5);
        for (int i = 0; i < 12; i++) level.getBlockState(helper.absolutePos(budding)).randomTick(level, helper.absolutePos(budding), random);
        int n = 0;
        for (Direction d : Direction.values()) {
            BlockState s = helper.getBlockState(budding.relative(d));
            if (s.getBlock() instanceof AmethystClusterBlock) n += s.is(Blocks.SMALL_AMETHYST_BUD) ? 1 : s.is(Blocks.MEDIUM_AMETHYST_BUD) ? 2 : s.is(Blocks.LARGE_AMETHYST_BUD) ? 3 : 4;
        }
        return n;
    }

    @GameTest(template = "floor", batch = "gifted_moon", timeoutTicks = 200)
    public static void aMoonGrowsCrystalsAndNothingBurns(GameTestHelper helper) {
        BlockPos crystal = new BlockPos(3, 4, 3);
        GiftedWorlds.forTestsLetGo(helper.getLevel());
        int home = buds(helper, crystal);
        hold(helper, WorldGifts.MOON, true);
        int here = buds(helper, crystal);
        helper.assertTrue(here >= 2 * Math.max(1, home), "Amethyst grows several times as fast: " + here + ", at home " + home);
        ServerPlayer p = TestPlayers.survival(helper);
        use(helper, p, new ItemStack(Items.CAMPFIRE), new BlockPos(1, 1, 1));
        helper.assertTrue(helper.getBlockState(new BlockPos(1, 2, 1)).is(Blocks.CAMPFIRE) && !helper.getBlockState(new BlockPos(1, 2, 1)).getValue(CampfireBlock.LIT), "A campfire is put down unlit");
        use(helper, p, new ItemStack(Items.FLINT_AND_STEEL), new BlockPos(1, 2, 1));
        helper.assertFalse(helper.getBlockState(new BlockPos(1, 2, 1)).getValue(CampfireBlock.LIT), "And can't be lit");
        BlockPos at = new BlockPos(5, 2, 5);
        FurnaceBlockEntity f = furnace(helper, at, 4);
        helper.startSequence().thenIdle(30).thenExecute(() -> {
            helper.assertTrue(f.getItem(1).getCount() == 4 && !helper.getBlockState(at).getValue(AbstractFurnaceBlock.LIT), "No fuel burns");
            hold(helper, WorldGifts.MOON, false);
        }).thenIdle(5).thenExecute(() -> {
            helper.assertTrue(f.getItem(1).getCount() == 3 && helper.getBlockState(at).getValue(AbstractFurnaceBlock.LIT), "Settled, it burns");
            done(helper);
        });
    }

    @GameTest(template = "floor", batch = "gifted_volcano", timeoutTicks = 200)
    public static void aVolcanoHeatsFurnacesAndDriesWater(GameTestHelper helper) {
        hold(helper, WorldGifts.VOLCANO, true);
        ServerPlayer p = TestPlayers.survival(helper);
        BlockPos pour = new BlockPos(1, 2, 1), at = new BlockPos(5, 2, 5), cold = new BlockPos(5, 2, 1);
        ItemStack bucket = new ItemStack(Items.WATER_BUCKET);
        helper.assertTrue(((BucketItem) Items.WATER_BUCKET).emptyContents(p, helper.getLevel(), helper.absolutePos(pour), null, bucket) && helper.getBlockState(pour).isAir(), "Water dries up");
        helper.setBlock(at.below(), Blocks.MAGMA_BLOCK);
        FurnaceBlockEntity f = furnace(helper, at, 0), other = furnace(helper, cold, 0);
        helper.startSequence().thenIdle(60).thenExecute(() -> {
            helper.assertTrue(f.getItem(2).is(Items.IRON_INGOT) && f.getItem(2).getCount() == 1, "One ingot in under 3 seconds, with no fuel: " + f.getItem(2));
            helper.assertTrue(helper.getBlockState(at).getValue(AbstractFurnaceBlock.LIT), "And it is seen to burn");
            helper.assertTrue(other.getItem(2).isEmpty() && !helper.getBlockState(cold).getValue(AbstractFurnaceBlock.LIT), "One on plain ground needs fuel");
            f.setItem(0, ItemStack.EMPTY);
            hold(helper, WorldGifts.VOLCANO, false);
            ((BucketItem) Items.WATER_BUCKET).emptyContents(p, helper.getLevel(), helper.absolutePos(pour), null, bucket);
            helper.assertTrue(helper.getBlockState(pour).is(Blocks.WATER), "Settled, water stays");
            helper.setBlock(pour, Blocks.AIR);
        }).thenIdle(25).thenExecute(() -> {
            helper.assertFalse(helper.getBlockState(at).getValue(AbstractFurnaceBlock.LIT), "Empty, it goes out");
            done(helper);
        });
    }

    @GameTest(template = "floor", batch = "gifted_dunes", timeoutTicks = 400)
    public static void aDuneSeaBakesSandAndDriesFarmland(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        level.setDayTime(6000);
        hold(helper, WorldGifts.DUNES, true);
        ServerPlayer p = TestPlayers.survival(helper);
        BlockPos sand = new BlockPos(1, 2, 1), clay = new BlockPos(3, 2, 1), shade = new BlockPos(5, 2, 1), farm = new BlockPos(1, 2, 5), natural = new BlockPos(3, 2, 3);
        helper.setBlock(shade.above(2), Blocks.STONE);
        helper.setBlock(natural, Blocks.SAND);
        use(helper, p, new ItemStack(Items.SAND), sand.below());
        use(helper, p, new ItemStack(Items.CLAY), clay.below());
        use(helper, p, new ItemStack(Items.SAND), shade.below());
        BlockState wet = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        helper.setBlock(farm, wet);
        helper.setBlock(farm.offset(3, 0, 0), Blocks.WATER);
        level.getBlockState(helper.absolutePos(farm)).randomTick(level, helper.absolutePos(farm), level.random);
        helper.assertTrue(helper.getBlockState(farm).getValue(FarmBlock.MOISTURE) == 6, "Water 3 blocks off doesn't keep it wet");
        helper.setBlock(farm.offset(0, 0, 1), Blocks.WATER);
        level.getBlockState(helper.absolutePos(farm)).randomTick(level, helper.absolutePos(farm), level.random);
        helper.assertTrue(helper.getBlockState(farm).getValue(FarmBlock.MOISTURE) == 7, "Water that touches it does");
        helper.setBlock(farm.offset(0, 0, 1), Blocks.AIR);
        hold(helper, WorldGifts.DUNES, false);
        helper.assertFalse(GiftedWorlds.dry(level, helper.absolutePos(farm)), "Settled, it is as at home");
        helper.setBlock(farm.offset(3, 0, 0), Blocks.AIR);
        hold(helper, WorldGifts.DUNES, true);
        helper.setBlock(sand, Blocks.AIR);
        helper.setBlock(clay, Blocks.AIR);
        use(helper, p, new ItemStack(Items.SAND), sand.below()); // what was laid is forgotten when the ground is held anew
        use(helper, p, new ItemStack(Items.CLAY), clay.below());
        helper.startSequence().thenIdle(240).thenExecute(() -> {
            helper.assertTrue(helper.getBlockState(sand).is(Blocks.GLASS), "Sand laid in the sun is glass: " + helper.getBlockState(sand));
            helper.assertTrue(helper.getBlockState(clay).is(Blocks.TERRACOTTA), "And clay terracotta");
            helper.assertTrue(helper.getBlockState(shade).is(Blocks.SAND) && helper.getBlockState(natural).is(Blocks.SAND), "Not in the shade, nor sand that was there");
            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            unclaimed(helper);
            p.gameMode.destroyBlock(helper.absolutePos(sand));
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(sand)).inflate(1), i -> i.getItem().is(Items.GLASS)).size() == 1, "The glass comes away whole: " + helper.getBlockState(sand) + ", " + level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(MID)).inflate(9)).stream().map(i -> i.getItem() + " at " + i.position()).toList() + ", " + p.gameMode.getGameModeForPlayer());
            done(helper);
        });
    }

    @GameTest(template = "floor", batch = "gifted_islands", timeoutTicks = 200)
    public static void anArchipelagoGrowsCoralAndSaltsCrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        hold(helper, WorldGifts.ISLANDS, true);
        BlockPos wheat = new BlockPos(1, 3, 1), coral = new BlockPos(4, 2, 4);
        helper.setBlock(wheat.below(), Blocks.FARMLAND);
        helper.setBlock(wheat, Blocks.WHEAT);
        ItemStack meal = new ItemStack(Items.BONE_MEAL, 8);
        BlockPos at = helper.absolutePos(wheat);
        // Open sky and a roof both count once the light has been worked out, which takes as long as the machine needs: a count of ticks was
        // too few on a busy one, at the start as well as under the roof (PR 1433).
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.canSeeSky(at), "The wheat is not under the open sky yet")).thenExecute(() -> {
            for (int i = 0; i < 200; i++) level.getBlockState(at).randomTick(level, at, level.random);
            BoneMealItem.applyBonemeal(meal, level, at, null);
            helper.assertTrue(helper.getBlockState(wheat).getValue(CropBlock.AGE) == 0 && meal.getCount() == 8, "Salt wind stops wheat, and the bone meal is kept");
            helper.setBlock(wheat.above(2), Blocks.STONE);
            for (int x = 2; x <= 5; x++) for (int z = 2; z <= 5; z++) helper.setBlock(new BlockPos(x, 2, z), Blocks.WATER);
            helper.setBlock(coral, Blocks.BRAIN_CORAL_BLOCK);
            helper.assertTrue(GiftedWorlds.fast(level, at, Blocks.KELP) && GiftedWorlds.fast(level, at, Blocks.SUGAR_CANE) && !GiftedWorlds.fast(level, at, Blocks.BUDDING_AMETHYST), "Kelp and sugar cane grow fast");
        }).thenWaitUntil(() -> helper.assertFalse(level.canSeeSky(at), "The roof's shade has not reached the wheat")).thenExecute(() -> {
            BoneMealItem.applyBonemeal(meal, level, at, null);
            helper.assertTrue(helper.getBlockState(wheat).getValue(CropBlock.AGE) > 0 && meal.getCount() == 7, "Under a roof it grows");
            helper.assertTrue(BoneMealItem.applyBonemeal(meal, level, helper.absolutePos(coral), null) && meal.getCount() == 6, "Coral takes bone meal");
            int n = 0;
            for (int x = 2; x <= 5; x++) for (int z = 2; z <= 5; z++) if (helper.getBlockState(new BlockPos(x, 2, z)).is(BlockTags.CORAL_BLOCKS)) n++;
            helper.assertTrue(n > 1 && n <= 1 + WorldGifts.CORALS, "And spreads: " + n);
            done(helper);
        });
    }

    private static int hole(GameTestHelper helper) {
        for (BlockPos b : BlockPos.betweenClosed(0, 2, 0, 6, 8, 6)) helper.setBlock(b, Blocks.STONE);
        ServerLevel level = helper.getLevel();
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 5.5, 3.5));
        PrimedTnt tnt = new PrimedTnt(level, at.x, at.y, at.z, null);
        level.explode(tnt, at.x, at.y, at.z, 3, Level.ExplosionInteraction.TNT);
        int n = 0;
        for (BlockPos b : BlockPos.betweenClosed(0, 2, 0, 6, 8, 6)) if (helper.getBlockState(b).isAir()) n++;
        for (BlockPos b : BlockPos.betweenClosed(0, 2, 0, 6, 8, 6)) helper.setBlock(b, Blocks.AIR);
        level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(MID)).inflate(8)).forEach(ItemEntity::discard);
        return n;
    }

    @GameTest(template = "floor", batch = "gifted_mesa", timeoutTicks = 100)
    public static void aMesaBreaksWideAndStuntsTrees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        GiftedWorlds.forTestsLetGo(level);
        int home = hole(helper);
        hold(helper, WorldGifts.MESA, true);
        int here = hole(helper);
        helper.assertTrue(home > 0 && here >= 3 * home, "A far wider hole: " + here + " blocks, at home " + home);
        BlockPos tree = new BlockPos(3, 3, 3), at = helper.absolutePos(tree);
        helper.setBlock(tree.below(), Blocks.DIRT);
        helper.setBlock(tree, Blocks.OAK_SAPLING);
        ItemStack meal = new ItemStack(Items.BONE_MEAL, 4);
        for (int i = 0; i < 40; i++) BoneMealItem.applyBonemeal(meal, level, at, null);
        for (int i = 0; i < 400; i++) level.getBlockState(at).randomTick(level, at, level.random);
        helper.assertTrue(helper.getBlockState(tree).is(Blocks.OAK_SAPLING) && meal.getCount() == 4, "The sapling stays one, and the bone meal is kept");
        done(helper);
    }

    @GameTest(template = "floor", batch = "gifted_karst", timeoutTicks = 200)
    public static void aSinkholeGrowsCropsInTheDark(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        hold(helper, WorldGifts.KARST, true);
        for (BlockPos b : BlockPos.betweenClosed(0, 2, 0, 4, 5, 4)) helper.setBlock(b, Blocks.STONE);
        for (BlockPos b : BlockPos.betweenClosed(1, 3, 1, 3, 4, 3)) helper.setBlock(b, Blocks.AIR);
        for (BlockPos b : BlockPos.betweenClosed(1, 2, 1, 3, 2, 3)) helper.setBlock(b, Blocks.FARMLAND);
        FurnaceBlockEntity f = furnace(helper, new BlockPos(6, 2, 6), 2);
        BlockPos mid = new BlockPos(2, 3, 2), at = helper.absolutePos(mid);
        // As long as the light takes to be worked out: ten ticks were too few on a busy machine (PR 1433). It must still come to full dark.
        // The furnace is looked at first, once it has lit its coal: waiting for the light burnt 188 ticks of it once (PR 1447).
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            int lit = level.getBlockEntity(f.getBlockPos()).saveWithoutMetadata(level.registryAccess()).getInt("BurnTime");
            helper.assertTrue(lit > 700 && lit <= 800, "Coal burns half as long in the damp: " + lit);
        }).thenWaitUntil(() -> helper.assertTrue(level.getMaxLocalRawBrightness(at) == 0, "It is dark: " + level.getMaxLocalRawBrightness(at))).thenExecute(() -> {
            helper.assertTrue(level.getMaxLocalRawBrightness(at) == 0, "It is dark: " + level.getMaxLocalRawBrightness(at));
            helper.assertTrue(Blocks.WHEAT.defaultBlockState().canSurvive(level, at), "Wheat stands in the dark");
            for (BlockPos b : BlockPos.betweenClosed(1, 3, 1, 3, 3, 3)) helper.setBlock(b, Blocks.WHEAT);
            for (int i = 0; i < 300; i++) level.getBlockState(at).randomTick(level, at, level.random);
            helper.assertTrue(helper.getBlockState(mid).getValue(CropBlock.AGE) > 0, "And grows");
            helper.setBlock(mid, Blocks.WHEAT);
            ItemStack meal = new ItemStack(Items.BONE_MEAL, 4);
            BoneMealItem.applyBonemeal(meal, level, at, null);
            for (BlockPos b : BlockPos.betweenClosed(1, 3, 1, 3, 3, 3)) helper.assertTrue(helper.getBlockState(b).getValue(CropBlock.AGE) > 0, "One bone meal feeds them all, at " + b);
            helper.assertTrue(meal.getCount() == 3, "For the price of one");
            done(helper);
        });
    }

    @GameTest(template = "floor", batch = "gifted_ice", timeoutTicks = 200)
    public static void anIceShelfFreezesWaterAndPacksIce(GameTestHelper helper) {
        hold(helper, WorldGifts.ICE, true);
        BlockPos pour = new BlockPos(1, 2, 1), under = new BlockPos(5, 2, 1), piston = new BlockPos(2, 2, 5);
        for (BlockPos b : new BlockPos[]{pour, under}) for (Direction d : Direction.Plane.HORIZONTAL) helper.setBlock(b.relative(d), Blocks.STONE);
        helper.setBlock(under.above(2), Blocks.STONE);
        helper.setBlock(pour, Blocks.WATER);
        helper.setBlock(under, Blocks.WATER);
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(DirectionalBlock.FACING, Direction.EAST));
        helper.setBlock(piston.east(), Blocks.ICE);
        helper.setBlock(piston.west(), Blocks.REDSTONE_BLOCK);
        helper.startSequence().thenIdle(80).thenExecute(() -> {
            helper.assertTrue(helper.getBlockState(pour).is(Blocks.ICE), "Water in the open freezes: " + helper.getBlockState(pour));
            helper.assertTrue(helper.getBlockState(under).is(Blocks.WATER), "Not under a roof");
            helper.assertTrue(helper.getBlockState(piston.east(2)).is(Blocks.PACKED_ICE), "A piston packs ice: " + helper.getBlockState(piston.east(2)));
            helper.assertTrue(GiftedWorlds.hard(helper.getLevel(), helper.absolutePos(pour), WorldGifts.ICE), "Crops need a roof here too");
            done(helper);
        });
    }

    @GameTest(template = "floor", batch = "gifted_highlands", timeoutTicks = 200)
    public static void theHighlandsBrewFastAndBreedNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        hold(helper, WorldGifts.HIGHLANDS, true);
        BlockPos at = new BlockPos(1, 2, 1);
        helper.setBlock(at, Blocks.BREWING_STAND);
        BrewingStandBlockEntity stand = helper.getBlockEntity(at);
        stand.setItem(0, PotionContents.createItemStack(Items.POTION, Potions.WATER));
        stand.setItem(3, new ItemStack(Items.NETHER_WART));
        Cow a = helper.spawn(EntityType.COW, new BlockPos(4, 2, 4)), b = helper.spawn(EntityType.COW, new BlockPos(5, 2, 5));
        AABB near = new AABB(helper.absolutePos(MID)).inflate(8);
        a.spawnChildFromBreeding(level, b);
        helper.assertTrue(level.getEntitiesOfClass(Cow.class, near).size() == 2, "No calf is born");
        hold(helper, WorldGifts.HIGHLANDS, false);
        a.spawnChildFromBreeding(level, b);
        helper.assertTrue(level.getEntitiesOfClass(Cow.class, near).size() == 3, "One is once it is Settled");
        helper.startSequence().thenIdle(110).thenExecute(() -> {
            helper.assertTrue(stand.getItem(0).get(net.minecraft.core.component.DataComponents.POTION_CONTENTS).is(Potions.AWKWARD), "Brewed in 5 seconds with no blaze powder: " + stand.getItem(0));
            done(helper);
        });
    }

    /** On a planet of its own: the kind comes from its recipe, the hardship from its level, and the gift from a colony. */
    @GameTest(template = "floor", batch = "gifted_planet", timeoutTicks = 60000)
    public static void aPlanetKnowsWhatItIsGoodFor(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var recipe = RuntimePlanetGameTests.look("Glow woods", "gifts", 5, dev.primordia.core.galaxy.PlanetRecipe.Life.NONE).ofKind(WorldGifts.VOLCANO.mineral.world);
        ServerLevel level = dev.primordia.neoforge.worldgen.RuntimePlanets.make(server, recipe);
        String planet = dev.primordia.neoforge.voyage.Planets.entryAt(level).orElseThrow().getKey();
        BlockPos at = new BlockPos(0, 80, 0);
        helper.assertTrue(GiftedWorlds.hard(level, at, WorldGifts.VOLCANO) && !GiftedWorlds.hard(level, at, WorldGifts.MOON), "A Barren volcano world has its hardship and no other");
        helper.assertFalse(GiftedWorlds.gift(level, at, WorldGifts.VOLCANO), "And no gift without a colony");
        var data = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
        var colony = dev.primordia.core.voyage.Outpost.found(java.util.UUID.randomUUID(), planet, level.dimension().location().toString(), 20, 80, 0, 1);
        data.putOutpost(colony);
        dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, planet, 2);
        GiftedWorlds.forTestsLetGo(level); // looked up anew, as it is every five seconds
        helper.assertTrue(GiftedWorlds.gift(level, at, WorldGifts.VOLCANO) && !GiftedWorlds.gift(level, at.offset(-40, 0, 0), WorldGifts.VOLCANO), "Within 48 blocks of a colony it has");
        helper.assertFalse(GiftedWorlds.hard(level, at, WorldGifts.VOLCANO), "Settled, the hardship is gone");
        data.forTestsRemoveOutpost(colony.town(), colony.key());
        GiftedWorlds.forTestsLetGo(level);
        var id = recipe.id();
        dev.primordia.neoforge.worldgen.RuntimePlanets.drop(server, id);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.worldgen.RuntimePlanets.isOpen(id) && !dev.primordia.neoforge.worldgen.RuntimePlanets.isFiling(id), "Waiting for the planet to close")).thenSucceed();
    }
}

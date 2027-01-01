package dev.primordia.neoforge.test;

import net.minecraft.network.chat.Component;
import dev.primordia.neoforge.progress.Prompts;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.civ.CivLessons;
import dev.primordia.neoforge.civ.CivHints;
import dev.primordia.core.civ.CivTopics;
import dev.primordia.core.civ.CivLesson;
import dev.primordia.neoforge.civ.Arrivals;
import dev.primordia.neoforge.civ.Homes;
import dev.primordia.neoforge.civ.Townsfolk;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityOffers;
import dev.primordia.core.civ.rival.CityPrice;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownFounding;
import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.Offers;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.civ.TownHallBlock;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.Roles;
import net.minecraft.world.item.ItemStack;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.List;
import java.util.UUID;

/** Founding a town at a Town Hall: the Tribe to Civilization step. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TownGameTests {
    private TownGameTests() {}

    private static final BlockPos TOTEM = new BlockPos(4, 1, 4), HALL = new BlockPos(2, 1, 2);

    /** A chief in the tribe stage with a tribe of {@code members} on its 5x5 land. The tribe stage is not finished yet. */
    /** A town starts with money; this leaves it none. */
    static void emptyFund(net.minecraft.server.MinecraftServer server, UUID town) {
        dev.primordia.neoforge.money.Money.charge(server, town, dev.primordia.neoforge.money.Money.fund(server, town), "debug");
    }

    static Tribe chief(GameTestHelper helper, ServerPlayer p) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        NestBlock.hatch(p);
        EvolutionData d = Evolution.get(p).addDna(DnaRewards.nextLevelDna(DnaRewards.MAX_LEVEL - 1));
        Evolution.set(p, d.withGoals(d.goals().withApexDealt()));
        Stages.checkCreatureGoal(p);
        Stages.enter(p, Stage.TRIBE);

        var server = p.server;
        var dim = helper.getLevel().dimension();
        BlockPos totem = helper.absolutePos(TOTEM);
        // Other tests' claims can land near as the test grid shifts; free the town-sized land first.
        for (int dx = -64; dx <= 64; dx += 16) for (int dz = -64; dz <= 64; dz += 16) {
            BlockPos b = totem.offset(dx, 0, dz);
            Claims.ownerAt(server, dim, b).ifPresent(o -> Claims.unclaim(server, Claims.chunk(dim, b), o));
        }
        String dimId = dim.location().toString();
        Tribe t = Tribe.found(UUID.randomUUID(), p.getUUID(), "Oak Tribe", new Tribe.Totem(dimId, totem.getX(), totem.getY(), totem.getZ()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 0, 0, 0);
        t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), t.members(), t.dens(), t.larders(),
                TribeRules.HUTS_TO_GROW_CLAIM, t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter());
        TribeSavedData.get(server).put(t);
        OwnershipData.get(server).putSettlement(new dev.primordia.core.ownership.Settlement(t.id(), t.name(), t.id(), Optional.of(p.getUUID()),
                dimId, totem.getX(), totem.getY(), totem.getZ()));
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        for (ChunkRef c : TribeRules.claimChunks(dimId, totem.getX(), totem.getZ(), t.claimRadius())) Claims.claim(server, c, land, 0, p.getUUID());
        // A test that fails never reaches its own cleanUp. Its town and cities then stayed in the world, later tests' rings took
        // those cities for their own, and each of them failed in its turn with "No value present".
        final Tribe made = t;
        helper.testInfo.addListener(new net.minecraft.gametest.framework.GameTestListener() {
            @Override public void testStructureLoaded(net.minecraft.gametest.framework.GameTestInfo info) {}
            @Override public void testPassed(net.minecraft.gametest.framework.GameTestInfo info, net.minecraft.gametest.framework.GameTestRunner runner) {}
            @Override public void testFailed(net.minecraft.gametest.framework.GameTestInfo info, net.minecraft.gametest.framework.GameTestRunner runner) { forget(server, made); }
            @Override public void testAddedForRerun(net.minecraft.gametest.framework.GameTestInfo old, net.minecraft.gametest.framework.GameTestInfo now, net.minecraft.gametest.framework.GameTestRunner runner) {}
        });
        return t;
    }

    static TownHallBlockEntity hall(GameTestHelper helper, ServerPlayer p) {
        helper.setBlock(HALL, Primordia.TOWN_HALL.get().defaultBlockState());
        TownHallBlockEntity h = (TownHallBlockEntity) helper.getBlockEntity(HALL);
        h.setPlacer(p.getUUID());
        return h;
    }

    /**
     * The centre of the first plot east of the test's Hall, with the plot cleared first. The plot lies beyond the test's
     * own floor, where an earlier test's blocks may still stand: which test that is changes whenever a test is added, and
     * a block in the way refuses the building ({@code TownBuilding.Refusal.BLOCKED}).
     */
    static BlockPos plotGround(GameTestHelper helper) {
        BlockPos ground = helper.absolutePos(HALL).offset(14, 0, 7);
        var level = helper.getLevel();
        for (BlockPos b : BlockPos.betweenClosed(ground.offset(-5, 0, -5), ground.offset(5, 12, 5)))
            if (!level.getBlockState(b).isAir()) level.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
        return ground;
    }

    static void cleanUp(GameTestHelper helper, Tribe t) {
        SaveCorpusWriter.snapshot(helper.getLevel().getServer()); // no-op unless writing the save corpus
        forget(helper.getLevel().getServer(), t);
    }

    /** Takes a test's tribe, its town and its cities out of the world. Safe to call twice. */
    static void forget(net.minecraft.server.MinecraftServer server, Tribe t) {
        Claims.releaseAll(server, new Claimant(Claimant.SETTLEMENT, t.id()));
        TribeSavedData.get(server).remove(t.id());
        TownSavedData.get(server).remove(t.id());
        dev.primordia.neoforge.civ.Roles.Data.get(server).forget(t.id()); // its stewards and saved homes
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        // Test towns' rings go too, so no test city is ever laid over the test grid.
        // Charter cities too, and both before the town: forgetting the town drops its lists.
        var signals = dev.primordia.neoforge.civ.travel.SignalPosts.Data.get(server);
        List<UUID> cities = new java.util.ArrayList<>(rivals.atlas(t.id()));
        cities.addAll(rivals.charters(t.id()));
        for (UUID city : cities) { signals.remove(city); dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(server, city); }
        rivals.forgetTown(t.id());
        dev.primordia.neoforge.civ.war.GuardPosts.Data.get(server).forgetTown(t.id());
        dev.primordia.neoforge.civ.war.TownRaids.forTestsForget(server, t.id());
        signals.remove(t.id());
        dev.primordia.neoforge.civ.Spire.Data.get(server).forget(t.id());
        dev.primordia.neoforge.civ.Skyfall.Data.get(server).forget(t.id());
        dev.primordia.neoforge.civ.JobBoards.Data.get(server).forgetTown(t.id());
        dev.primordia.neoforge.civ.Cheer.Data.get(server).forget(t.id());
        dev.primordia.neoforge.civ.Crews.forget(server, t.id());
        dev.primordia.neoforge.civ.rival.Robbery.forTestsForget(server, t.id());
        dev.primordia.neoforge.civ.travel.Waystations.Data.get(server).forgetTown(t.id());
        dev.primordia.neoforge.civ.road.Roads.Data.get(server).forgetTown(t.id());
        dev.primordia.neoforge.civ.road.Shaping.Data.get(server).forgetTown(t.id());
        dev.primordia.neoforge.civ.act.GrandActs.forget(server, t.id());
        for (var siege : dev.primordia.neoforge.civ.war.Sieges.Data.get(server).all())
            if (siege.town.equals(t.id())) dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, siege.city);
    }

    /** 0.23.0: Job Boards take the tribe's own role tools, and old Guard Posts give theirs back; Minecraft's tools still work. */
    @GameTest(template = "floor", batch = "town_found")
    public static void boardsAndPostsTakeTribeTools(GameTestHelper helper) {
        java.util.function.Function<String, net.minecraft.world.item.ItemStack> tool =
                id -> new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.tribe.TribeHuts.tool(id));
        helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.tool(tool.apply("tribe_basket")).orElseThrow() == dev.primordia.core.civ.JobBoardRules.Tool.HOE, "Basket: gatherer");
        helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.tool(tool.apply("tribe_spear")).orElseThrow() == dev.primordia.core.civ.JobBoardRules.Tool.SWORD, "Spear: hunter");
        helper.assertTrue(dev.primordia.core.civ.JobBoardRules.role(dev.primordia.neoforge.civ.JobBoards.tool(tool.apply("tribe_mallet")).orElseThrow()).equals(dev.primordia.core.sim.Roles.BUILDER), "Mallet: builder");
        helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.tool(tool.apply("trade_tally")).orElseThrow() == dev.primordia.core.civ.JobBoardRules.Tool.EMERALD, "Trade Tally: trader");
        helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.tool(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HOE)).orElseThrow() == dev.primordia.core.civ.JobBoardRules.Tool.HOE, "A Minecraft hoe still works");
        helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.tool(tool.apply("tribe_shield")).isEmpty(), "A shield sets no job");
        var shield = dev.primordia.neoforge.civ.war.GuardPostBlock.Hung.TRIBE_SHIELD;
        var bow = dev.primordia.neoforge.civ.war.GuardPostBlock.Hung.TRIBE_BOW;
        helper.assertTrue(shield.weapon() && bow.weapon() && !dev.primordia.neoforge.civ.war.GuardPostBlock.Hung.BALLISTA.weapon(), "Shields and bows left on posts are weapons to give back, an engine is not");
        helper.assertTrue(shield.item().is(dev.primordia.neoforge.tribe.TribeHuts.tool("tribe_shield")) && bow.item().is(dev.primordia.neoforge.tribe.TribeHuts.tool("tribe_bow")), "Each goes back as the tool it was");
        // Every role tool can be crafted.
        var recipes = helper.getLevel().getServer().getRecipeManager();
        for (String id : java.util.List.of("tribe_basket", "tribe_spear", "tribe_mallet", "tribe_shield", "tribe_bow", "trade_tally", "tribe_pack"))
            helper.assertTrue(recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id)).isPresent(), "A recipe for " + id);
        helper.succeed();
    }

    /** Totems of earlier tests stay standing, and a town's land skips a chunk with a stranger's Totem: take them out of the way. */
    private static void clearTotemsAround(GameTestHelper helper) {
        BlockPos own = helper.absolutePos(TOTEM);
        var lo = new net.minecraft.world.level.ChunkPos(own.offset(-64, 0, -64));
        var hi = new net.minecraft.world.level.ChunkPos(own.offset(64, 0, 64));
        for (int x = lo.x; x <= hi.x; x++) for (int z = lo.z; z <= hi.z; z++) {
            if (!helper.getLevel().hasChunk(x, z)) continue;
            for (var be : List.copyOf(helper.getLevel().getChunk(x, z).getBlockEntities().values()))
                if (be instanceof dev.primordia.neoforge.tribe.TotemBlockEntity && !be.getBlockPos().equals(own)) helper.getLevel().removeBlockEntity(be.getBlockPos());
        }
    }

    @GameTest(template = "floor", batch = "town_found")
    public static void foundingATown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        TribeGameTests.ownNestsAround(helper, p);
        clearTotemsAround(helper);
        TownHallBlockEntity hall = hall(helper, p);

        helper.assertTrue(Towns.foundingRefusal(p, hall).equals(Optional.of(TownFounding.Refusal.GATE)), "Refused before the tribe stage is done");
        helper.assertTrue(Towns.found(p, hall, "Oakmere").isEmpty() && Stages.current(p).equals(Stage.TRIBE), "Nothing founded, still a tribe");

        Stages.completeCurrent(p); // what the tribe's town gate does once all rivals are won with 14 members
        helper.assertTrue(Stages.current(p).equals(Stage.TRIBE) && Towns.readyToFound(p), "Finishing the tribe stage only unlocks the town");
        helper.assertTrue(Towns.foundingRefusal(p, hall).isEmpty(), "Every rule met: " + Towns.foundingRefusal(p, hall));

        Optional<Town> founded = Towns.found(p, hall, "Oakmere");
        helper.assertTrue(founded.isPresent(), "Founded");
        Town town = founded.get();
        helper.assertTrue(Stages.current(p).equals(Stage.CIVILIZATION), "Now in the civilization stage: " + Stages.current(p));
        helper.assertTrue(dev.primordia.neoforge.civ.FoundingScene.forTestsWatches(p) && !p.hurt(p.damageSources().cactus(), 1), "The founder sees it happen, and nothing hurts them meanwhile");
        helper.assertTrue(p.getInventory().contains(dev.primordia.neoforge.civ.rival.Atlas.stack()), "An Atlas comes with the Hall");
        helper.assertTrue(town.id().equals(tribe.id()) && town.name().equals("Oakmere"), "The town is the tribe's settlement, renamed");
        helper.assertTrue(TribeSavedData.get(p.server).get(tribe.id()).isPresent() && dev.primordia.neoforge.tribe.Tribes.leadsTribe(p),
                "The tribe stays: its members are the citizens and keep working");
        helper.assertTrue(OwnershipData.get(p.server).settlement(tribe.id()).map(s -> s.name().equals("Oakmere")).orElse(false), "The settlement took the town's name");
        helper.assertTrue(helper.getBlockState(HALL).getValue(TownHallBlock.FOUNDED) && hall.town().filter(tribe.id()::equals).isPresent(), "The Hall is founded");

        BlockPos ring = helper.absolutePos(TOTEM).offset(3 * 16, 0, 0);
        helper.assertTrue(Claims.ownerAt(p.server, helper.getLevel().dimension(), ring)
                .filter(new Claimant(Claimant.SETTLEMENT, tribe.id())::equals).isPresent(), "The land grew to 7x7 chunks: held by "
                        + Claims.ownerAt(p.server, helper.getLevel().dimension(), ring) + ", standing there " + helper.getLevel().getChunkAt(ring).getBlockEntities().keySet());
        helper.assertTrue(Towns.foundingRefusal(p, hall).isPresent() && Towns.found(p, hall, "Again").isEmpty(), "One town per tribe");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Nests and creature storage design, step 5: a new town's Hall goes beside the tribe's Totem. */
    @GameTest(template = "floor", batch = "town_found")
    public static void aNewHallGoesBesideTheTotem(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        BlockPos totem = helper.absolutePos(TOTEM);
        helper.assertTrue(Towns.besideTotem(helper.getLevel(), tribe, helper.absolutePos(HALL)), "Two blocks off, on its ground");
        helper.assertTrue(Towns.besideTotem(helper.getLevel(), tribe, totem.offset(1, -1, 0)), "On the ground of the Nest it stands on");
        helper.assertTrue(!Towns.besideTotem(helper.getLevel(), tribe, totem.offset(3, 0, 0)), "Three blocks off is too far");
        helper.assertTrue(!Towns.besideTotem(helper.getLevel(), tribe, totem.above()), "Not up on the Totem");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_found")
    public static void theHallMustStandOnTribeLand(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        Claims.unclaim(p.server, Claims.chunk(helper.getLevel().dimension(), hall.getBlockPos()), new Claimant(Claimant.SETTLEMENT, tribe.id()));
        helper.assertTrue(Towns.foundingRefusal(p, hall).equals(Optional.of(TownFounding.Refusal.OUTSIDE_LAND)), "Refused off tribe land");
        helper.assertTrue(Stages.current(p).equals(Stage.TRIBE), "Still a tribe");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_chest", timeoutTicks = 200)
    public static void townChestTurnsItemsIntoGoodsUpToTheDailyCap(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Tribe grown = tribe;
        for (int i = 0; i < 6; i++) grown = grown.join(UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, TribeRules.MAX_MEMBERS);
        TribeSavedData.get(p.server).put(grown);
        int citizens = grown.population();
        Stages.completeCurrent(p);
        helper.assertTrue(Towns.found(p, hall(helper, p), "Chestwick").isPresent(), "Founded");
        helper.assertTrue(p.getInventory().countItem(Primordia.TOWN_CHEST_ITEM.get()) == 1, "A Town Chest comes with the Hall");

        BlockPos at = new BlockPos(3, 1, 5);
        helper.setBlock(at, Primordia.TOWN_CHEST.get().defaultBlockState());
        var chest = (dev.primordia.neoforge.civ.TownChestBlockEntity) helper.getBlockEntity(at);
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 10));
        chest.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 20));
        chest.setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 5));
        // 0.24.6 playtest ("confusing what can be put in"): only goods and food go in, and the screen's page says so.
        var dirt = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT);
        helper.assertTrue(!chest.canPlaceItem(0, dirt) && chest.canPlaceItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG))
                && chest.canPlaceItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD))
                && chest.canPlaceItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD)), "The chest takes goods and food, not dirt");
        var panel = dev.primordia.neoforge.civ.TownChests.panel(p, chest);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        panel.write(buf);
        var read = dev.primordia.neoforge.civ.TownChestPanel.read(buf);
        helper.assertTrue(read.equals(panel) && panel.town().equals("Chestwick") && panel.goods().size() == 3 && !panel.next().isEmpty(),
                "The chest's page names its town, today's three goods and the next level's cost: " + panel);
        var menu = new dev.primordia.neoforge.civ.TownChestMenu(0, p.getInventory(), chest, panel);
        helper.assertTrue(!menu.getSlot(3).mayPlace(dirt) && menu.slots.size() == 27 + 36, "Its slots refuse what it won't take");
        menu.removed(p);
        int matCap = dev.primordia.core.civ.TownGoods.dailyCap(dev.primordia.core.sim.Resource.MATERIALS, citizens);
        int moneyCap = dev.primordia.core.civ.TownGoods.dailyCap(dev.primordia.core.sim.Resource.WEALTH, citizens);
        int over = dev.primordia.core.civ.TownGoods.overflowCap(dev.primordia.core.sim.Resource.MATERIALS, citizens, 1);

        long fund = dev.primordia.neoforge.money.Money.fund(p.server, tribe.id());
        int most = dev.primordia.core.civ.TownGoods.dailyCap(dev.primordia.core.sim.Resource.WEALTH, dev.primordia.neoforge.civ.TownChests.capCitizens(p.server, tribe.id()), 1, dev.primordia.neoforge.civ.Moods.pay(p.server, tribe.id()));
        helper.runAfterDelay(45, () -> {
            var ledger = TownSavedData.get(p.server).ledger(tribe.id());
            long mats = ledger.amount(dev.primordia.core.sim.Resource.MATERIALS), money = dev.primordia.neoforge.money.Money.fund(p.server, tribe.id());
            // 10 logs: 8 fill the 32 cap; the quarter band takes logs 4 at a time, so the last 2 wait.
            helper.assertTrue(matCap == 32 && over == citizens && mats == 32, "Logs filled the cap " + matCap + ": " + mats);
            helper.assertTrue(chest.getItem(0).getCount() == 2, "The last 2 logs wait for a whole quarter-value lot: " + chest.getItem(0).getCount());
            // Emeralds make 50 each for the fund, up to an emerald a citizen (more in a happy town); past it a quarter.
            int full = Math.min(20, (most + 49) / 50), quarter = (20 - full) / 4;
            helper.assertTrue(moneyCap == 50 * citizens && money - fund == (full + quarter) * 50 && ledger.amount(dev.primordia.core.sim.Resource.WEALTH) == 0,
                    "Emeralds became money in the fund, under the cap " + most + ": " + fund + " -> " + money + ", " + chest.getItem(1).getCount());
            helper.assertTrue(chest.getItem(2).getCount() == 5, "Dirt is worth nothing and stays");
            var hud = dev.primordia.neoforge.tribe.TribeHud.build(p);
            helper.assertTrue(hud.shown() && hud.goods().size() == 2 && hud.goods().get(0).amount() == mats
                    && hud.goods().get(0).cap() == matCap, "The HUD strip carries the town's goods: " + hud.goods());
            var goals = dev.primordia.neoforge.progress.LoopGoals.goals(p);
            helper.assertTrue(goals.size() == 1 && goals.get(0).text().startsWith("Ring"), "With the first house paid for, the tracker says ring the bell: " + goals);
            var round = TownSavedData.readLedger(TownSavedData.writeLedger(tribe.id(), ledger));
            helper.assertTrue(round.equals(ledger), "The ledger saves and loads");
            for (int i = 0; i < 3; i++) chest.setItem(i, net.minecraft.world.item.ItemStack.EMPTY); // or the next town founded near takes these logs in as its own
            cleanUp(helper, tribe);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "town_bell")
    public static void ringingTheBellRaisesTheTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Bellford").isPresent(), "Founded");
        var data = TownSavedData.get(p.server);
        helper.assertTrue(data.get(tribe.id()).orElseThrow().level() == 0, "A new town is level 0");

        p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SPRUCE_LOG, 16));
        helper.assertTrue(!Towns.ring(p, hall), "No materials in the stockpile yet: the bell refuses");
        helper.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.SPRUCE_LOG) == 16, "Nothing was taken");

        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 25, 0));
        helper.assertTrue(Towns.ring(p, hall), "Any 16 logs and 20 materials ring the town to level 1");
        helper.assertTrue(data.get(tribe.id()).orElseThrow().level() == 1, "Level 1");
        helper.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.SPRUCE_LOG) == 0, "The logs were spent");
        helper.assertTrue(data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == 5, "20 materials were spent");
        helper.assertTrue(Towns.size(p.server, data.get(tribe.id()).orElseThrow()) == dev.primordia.core.civ.CitySize.VILLAGE, "Still a village");
        var round = dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(tribe.id()).orElseThrow();
        helper.assertTrue(round.level() == 1, "The level is kept");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A first city is introduced one thing at a time, and each new thing waits for the player, not for a clock. */
    @GameTest(template = "floor", batch = "town_hints")
    public static void aFirstCityIsIntroducedOneThingAtATime(GameTestHelper helper) {
        CivHints.reset();
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Hintwick").isPresent(), "Founded");
        helper.assertTrue(CivHints.waiting(p) == 0, "Its card says what came along, and no toast does: " + CivHints.waiting(p));
        helper.assertTrue(Journals.get(p).extras().isUnread(CivTopics.key("town_carried")), "The page of the same is marked as new");
        var data = TownSavedData.get(p.server);
        Runnable step = () -> CivLessons.step(p, data.get(tribe.id()).orElseThrow());
        java.util.function.Supplier<String> says = () -> dev.primordia.neoforge.progress.LoopGoals.goals(p).get(0).text();

        step.run();
        CivLessons.brought(p, 40);
        helper.assertTrue(CivLessons.done(p, CivLesson.WELLSPRING) && CivHints.waiting(p) == 1, "The first load home ends the first lesson, with one toast");
        CivLessons.brought(p, 40);
        helper.assertTrue(CivHints.waiting(p) == 1, "And only the first");
        helper.assertTrue(CivHints.showNext(p) && !CivHints.showNext(p), "It shows once");
        helper.assertTrue(CivLessons.open(p, CivLesson.TOWN) && !CivLessons.walks(p, CivLesson.TOWN), "The town's lesson is next, and its page has nothing to walk through yet");
        helper.assertTrue(says.get().startsWith("Fill a Town Chest"), "It starts at the chest: " + says.get());

        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 60, 0));
        p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SPRUCE_LOG, 16));
        helper.assertTrue(Towns.ring(p, hall), "Level 1");
        helper.assertTrue(says.get().startsWith("Build a House"), "After level 1 the tracker says what to build: " + says.get());
        CivHints.check(p);
        helper.assertTrue(CivHints.waiting(p) == 0, "And no hint repeats it");
        var south = dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST;
        data.addBuilding(tribe.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, new dev.primordia.core.civ.CityPlan.Plot(south, 0, 1), UUID.randomUUID(), true));
        helper.assertTrue(says.get().startsWith("Put a Works beside a House"), "Then what earns: " + says.get());
        helper.assertTrue(!CivHints.introduce(p), "No larger system while a lesson is open");
        data.addBuilding(tribe.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.WORKS, new dev.primordia.core.civ.CityPlan.Plot(south, 0, 0), UUID.randomUUID(), true));
        helper.assertTrue(CivLessons.walks(p, CivLesson.TOWN), "Now Your town has something to walk through");
        helper.assertTrue(dev.primordia.neoforge.civ.TownSheets.view(p, data.get(tribe.id()).orElseThrow()).getInt("Walk") == 400, "Its screen is told to, and what a House beside a Works pays");
        CivLessons.walked(p, CivLesson.TOWN);
        helper.assertTrue(!dev.primordia.neoforge.civ.TownSheets.view(p, data.get(tribe.id()).orElseThrow()).contains("Walk") && dev.primordia.neoforge.civ.TownSheets.view(p, data.get(tribe.id()).orElseThrow()).getBoolean("Learning"), "Not twice, and the rest still says later");
        helper.assertTrue(dev.primordia.neoforge.civ.TownWalk.due(p, data.get(tribe.id()).orElseThrow()), "The next dawn's pay is shown over the Hall");
        step.run();
        helper.assertTrue(!CivLessons.walks(p, CivLesson.TOWN) && !CivLessons.done(p, CivLesson.TOWN), "Once is enough, and the lesson waits for the dawn");
        data.tickOnlineDay(tribe.id());
        step.run();
        helper.assertTrue(CivLessons.done(p, CivLesson.TOWN) && CivHints.waiting(p) == 1, "Dawn pays, and that ends it");
        helper.assertTrue(!dev.primordia.neoforge.civ.TownWalk.due(p, data.get(tribe.id()).orElseThrow()) && !dev.primordia.neoforge.civ.TownSheets.view(p, data.get(tribe.id()).orElseThrow()).contains("Learning"), "No later dawn is shown, and nothing on the screen says later");

        CivLessons.drove(p, CivLesson.DRIVE - 1);
        step.run();
        helper.assertTrue(!CivLessons.done(p, CivLesson.VEHICLE), "Not driven far enough");
        CivLessons.drove(p, 5);
        step.run();
        helper.assertTrue(CivLessons.done(p, CivLesson.VEHICLE), "A drive ends the third");
        UUID city = UUID.randomUUID();
        CivLessons.pick(p, city, Bar.FORCE);
        CivLessons.pick(p, city, Bar.TRADE);
        helper.assertTrue(CivLessons.picked(p, city).orElseThrow() == Bar.TRADE, "A way can be picked again");

        // With no lesson open the larger systems come, and each waits until the last one's page was read.
        Journals.update(p, j -> j.learn(CivLesson.CITY.mark()));
        helper.assertTrue(CivHints.introduce(p) && Prompts.met(p, "crews"), "The first building brings crews in");
        helper.assertTrue(!CivHints.introduce(p) && !Prompts.met(p, "townsfolk"), "The next waits while that page is new");
        helper.assertTrue(says.get().startsWith("New in your Journal"), "The tracker says so: " + says.get());
        Journals.update(p, j -> j.withExtras(j.extras().read(CivTopics.key("crews"))));
        helper.assertTrue(CivHints.introduce(p) && Prompts.met(p, "townsfolk"), "Once read, who comes to live in an empty House");

        // A first city won is the next thing to see to, and it goes ahead of the town's own systems again.
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(p.server);
        BlockPos at = helper.absolutePos(HALL).offset(300, 0, 0);
        var won = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Gatewick", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.MERCHANT, p.level().dimension().location().toString(),
                at.getX(), at.getY(), at.getZ(), 2, 2, 24, List.of(dev.primordia.core.civ.TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        rivals.put(won);
        rivals.addToAtlas(tribe.id(), won.id());
        helper.assertTrue(CivLessons.open(p).isEmpty(), "Nothing before it is won");
        rivals.put(rivals.standing(won.id(), tribe.id(), 0).won(new dev.primordia.core.civ.rival.CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 60));
        helper.assertTrue(CivLessons.open(p, CivLesson.GOVERN) && says.get().startsWith("Gatewick builds nothing by itself"), "The way to it: " + says.get());
        p.moveTo(at.getX(), at.getY(), at.getZ(), 0, 0);
        helper.assertTrue(says.get().startsWith("Gatewick can't build yet"), "A village has no wards, so a hero is all it takes: " + says.get());
        var grown = won;
        for (var b : List.of(dev.primordia.core.civ.TownBuilding.WORKS, dev.primordia.core.civ.TownBuilding.BARRACKS, dev.primordia.core.civ.TownBuilding.PLAYHOUSE, dev.primordia.core.civ.TownBuilding.MARKET)) grown = grown.withBuilding(b, grown.stock());
        rivals.put(grown);
        helper.assertTrue(says.get().startsWith("Use Gatewick's Hall: place a building"), "And what to do in one with wards: " + says.get() + ", " + grown.size());
        dev.primordia.neoforge.civ.rival.CityLooks.forTestsRuins(p.server, won.id());
        helper.assertTrue(says.get().startsWith("Gatewick can't build yet"), "Only what it takes while it lies in ruins: " + says.get());
        dev.primordia.neoforge.civ.rival.CityLooks.forTestsOld(p.server, won.id());
        helper.assertTrue(says.get().startsWith("Use Gatewick's Hall"), "And both once it is put up again: " + says.get());
        rivals.put(won);
        step.run();
        helper.assertTrue(!CivLessons.done(p, CivLesson.GOVERN) && !CivLessons.townDone(p.server, tribe.id(), CivLesson.GOVERN) && CivLessons.busy(p.server, tribe.id()), "Holding it is not running it");

        // Then its neighbour's ruler comes, and what they said they do.
        Journals.update(p, j -> j.learn(CivLesson.GOVERN.mark()));
        helper.assertTrue(CivLessons.open(p, CivLesson.ROUTE), "Nobody could come, so the next goes ahead: " + CivLessons.open(p));
        var neighbour = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Oldmoor", UUID.randomUUID(), 0, dev.primordia.core.civ.rival.RivalTrait.MERCHANT, won.dim(),
                at.getX() + 200, at.getY(), at.getZ(), 2, 2, 24, List.of(dev.primordia.core.civ.TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        rivals.put(neighbour);
        rivals.addToAtlas(tribe.id(), neighbour.id());
        java.util.function.Consumer<Boolean> dawn = met -> {
            data.tickOnlineDay(tribe.id());
            dev.primordia.neoforge.civ.rival.RivalPlans.newDay(p.server, data.get(tribe.id()).orElseThrow(), new dev.primordia.neoforge.civ.rival.RivalPlans.Ready(true, met),
                    (s, m, size, storm) -> dev.primordia.neoforge.civ.rival.RivalMoves.Done.COULD_NOT_GO);
        };
        helper.assertTrue(CivLessons.open(p).isEmpty(), "Nothing until they come");
        dawn.accept(false);
        helper.assertTrue(CivLessons.open(p, CivLesson.RULER) && says.get().startsWith("Hear "), "The ruler comes: " + says.get());
        CivLessons.heard(p, won.id());
        helper.assertTrue(CivLessons.open(p, CivLesson.RULER), "Somebody else's words don't count");
        CivLessons.heard(p, neighbour.id());
        step.run();
        helper.assertTrue(CivLessons.done(p, CivLesson.RULER) && CivLessons.open(p).isEmpty(), "Heard");
        dawn.accept(true);
        helper.assertTrue(CivLessons.open(p, CivLesson.HOLD) && says.get().contains("Gatewick"), "Their move is announced: " + says.get());
        dawn.accept(true);
        step.run();
        helper.assertTrue(CivLessons.done(p, CivLesson.HOLD), "Over, and so is the lesson");

        // Then goods that go without them, and a boat where there is water.
        helper.assertTrue(CivLessons.open(p, CivLesson.ROUTE) && says.get().startsWith("Open a trade route with Gatewick"), "A route: " + says.get());
        CivLessons.carried(p.server, data.get(tribe.id()).orElseThrow(), at);
        helper.assertTrue(CivLessons.done(p, CivLesson.ROUTE) && Prompts.met(p, "routes"), "A crew's load ends it");
        helper.assertTrue(CivLessons.open(p).filter(l -> l != CivLesson.SAIL).isEmpty(), "Only a shore comes next: " + CivLessons.open(p));
        CivLessons.landed(p, data.get(tribe.id()).orElseThrow(), CivLesson.LANDING - 1);
        helper.assertTrue(!CivLessons.done(p, CivLesson.SAIL), "Back at the same shore is no landing");
        CivLessons.landed(p, data.get(tribe.id()).orElseThrow(), CivLesson.LANDING);
        helper.assertTrue(CivLessons.done(p, CivLesson.SAIL), "Another shore is");
        CivLessons.flew(p, data.get(tribe.id()).orElseThrow(), CivLesson.FLIGHT - 1);
        helper.assertTrue(!CivLessons.done(p, CivLesson.FLY), "A hop is no flight");
        CivLessons.flew(p, data.get(tribe.id()).orElseThrow(), CivLesson.FLIGHT);
        helper.assertTrue(CivLessons.done(p, CivLesson.FLY), "A flight is");
        dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(p.server, neighbour.id());
        dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(p.server, won.id());
        rivals.forgetTown(tribe.id());
        CivHints.reset();
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_blueprint")
    public static void aHouseBuiltByHandBecomesTheTownsPlan(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Copyby").isPresent(), "Founded");
        var data = TownSavedData.get(p.server);
        var level = helper.getLevel();
        var H = dev.primordia.core.civ.TownBuilding.HOUSE;
        BlockPos hallAt = helper.absolutePos(HALL), plot = hallAt.offset(14, 0, 7);
        p.moveTo(plot.getX() + 0.5, plot.getY(), plot.getZ() + 0.5);
        helper.assertTrue(dev.primordia.neoforge.civ.OwnPlans.copy(p, H).isEmpty(), "Nothing is built there yet");

        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-4, -1, -4), plot.offset(4, -1, 4))) level.setBlockAndUpdate(b, Blocks.DIRT.defaultBlockState());
        // Four walls of brick, one block of diamond in them.
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-2, 0, -2), plot.offset(2, 2, 2)))
            if (Math.abs(b.getX() - plot.getX()) == 2 || Math.abs(b.getZ() - plot.getZ()) == 2) level.setBlockAndUpdate(b, Blocks.BRICKS.defaultBlockState());
        level.setBlockAndUpdate(plot.offset(2, 1, 0), Blocks.DIAMOND_BLOCK.defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.OwnPlans.copy(p, H).isEmpty(), "A House needs a bed");
        BlockPos foot = plot.offset(0, 0, 1);
        level.setBlockAndUpdate(foot, Blocks.RED_BED.defaultBlockState());
        level.setBlockAndUpdate(foot.north(), Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var plan = dev.primordia.neoforge.civ.OwnPlans.copy(p, H);
        helper.assertTrue(plan.isPresent(), "Copied");
        var cost = plan.get().blueprint().cost();
        helper.assertTrue(cost.getOrDefault("minecraft:bricks", 0) == 47 && cost.getOrDefault("minecraft:red_bed", 0) == 1 && !cost.containsKey("minecraft:diamond_block"),
                "The bricks and the bed, not the diamonds: " + cost);

        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 31, 0));
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, plot).isEmpty(), "The first one stands in the way on its own plot");
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-2, 0, -2), plot.offset(2, 2, 2))) level.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
        var order = dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, plot);
        helper.assertTrue(order.isPresent() && order.get().blueprint().equals(plan.get().id()), "The next House is raised to it");
        helper.assertTrue(data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == 1, "For a House's price");
        var bp = dev.primordia.neoforge.work.Blueprints.get(order.get().blueprint()).orElseThrow();
        dev.primordia.neoforge.work.Building.placeAll(level, bp, new BlockPos(order.get().x(), order.get().y(), order.get().z()), order.get().turns());
        helper.assertTrue(level.getBlockState(plot.offset(2, 0, 2)).is(Blocks.BRICKS) && level.getBlockState(plot.offset(-2, 2, -2)).is(Blocks.BRICKS), "Its walls stand");
        helper.assertTrue(BlockPos.betweenClosedStream(plot.offset(-3, 0, -3), plot.offset(3, 3, 3)).filter(b -> level.getBlockState(b).is(Blocks.RED_BED)).count() == 2, "With a whole bed");
        for (var step : dev.primordia.neoforge.work.Building.steps(bp, order.get().turns()))
            helper.assertTrue(dev.primordia.neoforge.work.Building.settled(level, order.get(), step), "Builders have nothing left to do: " + step);

        // The town's own House has its doors and beds too: their halves went missing when they were set one at a time.
        var usual = dev.primordia.neoforge.work.Blueprints.get(H.blueprint()).orElseThrow();
        BlockPos up = plot.above(20);
        dev.primordia.neoforge.work.Building.placeAll(level, usual, up, 0);
        long halves = usual.cells().stream().filter(c -> c.id().endsWith("_door") || c.id().endsWith("_bed")).count();
        helper.assertTrue(halves > 0 && BlockPos.betweenClosedStream(up.offset(-7, 0, -7), up.offset(7, 7, 7)).map(level::getBlockState)
                .filter(b -> b.getBlock() instanceof net.minecraft.world.level.block.BedBlock || b.getBlock() instanceof net.minecraft.world.level.block.DoorBlock).count() == 2 * halves, "Doors and beds stand whole");
        for (BlockPos b : BlockPos.betweenClosed(up.offset(-7, 0, -7), up.offset(7, 7, 7))) level.setBlock(b, Blocks.AIR.defaultBlockState(), 18);

        helper.assertTrue(dev.primordia.neoforge.civ.OwnPlans.drop(p, H) && dev.primordia.neoforge.civ.OwnPlans.of(p.server, tribe.id()).isEmpty(), "Back to the town's look");
        helper.assertTrue(dev.primordia.neoforge.work.Blueprints.get(order.get().blueprint()).isPresent(), "What was started keeps its plan");
        // The tree beside a new building comes down with its leaves; a log post somebody put up stays.
        BlockPos tree = plot.offset(-5, 0, 0), post = plot.offset(-5, 0, 3);
        level.setBlockAndUpdate(tree.below(), Blocks.DIRT.defaultBlockState());
        level.setBlockAndUpdate(post.below(), Blocks.DIRT.defaultBlockState());
        for (int y = 0; y < 5; y++) level.setBlockAndUpdate(tree.above(y), Blocks.OAK_LOG.defaultBlockState());
        for (BlockPos b : BlockPos.betweenClosed(tree.offset(-1, 5, -1), tree.offset(1, 5, 1))) level.setBlock(b, Blocks.OAK_LEAVES.defaultBlockState(), 18);
        level.setBlockAndUpdate(post, Blocks.OAK_LOG.defaultBlockState());
        var standing = data.buildings(tribe.id());
        int felled = dev.primordia.neoforge.civ.TownClearing.round(level, data.get(tribe.id()).orElseThrow(), standing.get(standing.size() - 1), plot.getY(), standing);
        helper.assertTrue(felled == 5 && level.getBlockState(tree).isAir() && level.getBlockState(tree.above(5)).isAir(), "The tree is felled whole: " + felled);
        helper.assertTrue(level.getBlockState(post).is(Blocks.OAK_LOG), "The post stands");
        level.setBlockAndUpdate(post, Blocks.AIR.defaultBlockState());

        // A Temple has a gold block of its own, which is no leave to build one of gold.
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-3, 0, -3), plot.offset(3, 3, 3))) level.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-2, 0, -2), plot.offset(2, 2, 2)))
            level.setBlockAndUpdate(b, (Math.abs(b.getX() - plot.getX()) == 2 || Math.abs(b.getZ() - plot.getZ()) == 2 ? Blocks.BRICKS : Blocks.GOLD_BLOCK).defaultBlockState());
        var temple = dev.primordia.neoforge.civ.OwnPlans.copy(p, dev.primordia.core.civ.TownBuilding.TEMPLE);
        int gold = temple.map(t -> t.blueprint().cost().getOrDefault("minecraft:gold_block", 0)).orElse(-1);
        helper.assertTrue(gold >= 1 && gold <= 4, "No more gold than the town's own Temple has: " + gold);
        dev.primordia.neoforge.civ.OwnPlans.drop(p, dev.primordia.core.civ.TownBuilding.TEMPLE);
        helper.assertTrue(dev.primordia.neoforge.work.Blueprints.get(temple.get().id()).isEmpty(), "A plan nothing uses is let go");
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-3, 0, -3), plot.offset(3, 3, 3))) level.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Playtest 26 Dec: a Hall could go down on choppy ground without a word, and a tree on a plot stopped its building. */
    @GameTest(template = "floor", batch = "town_site")
    public static void roughGroundIsWarnedOfAndTreesMakeWay(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(HALL);
        int reach = dev.primordia.core.civ.CityPlan.edge(dev.primordia.core.civ.CitySize.CITY.rings);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.HashMap<>();
        java.util.function.BiConsumer<BlockPos, net.minecraft.world.level.block.state.BlockState> set = (b, s) -> {
            was.putIfAbsent(b.immutable(), level.getBlockState(b));
            level.setBlock(b, s, 2 | 16);
        };
        // Level soil all round, and open sky over it.
        for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
            BlockPos ground = at.offset(x, -1, z);
            for (int y = 1; y <= 26; y++) if (!level.getBlockState(ground.above(y)).isAir()) set.accept(ground.above(y), Blocks.AIR.defaultBlockState());
            set.accept(ground, Blocks.DIRT.defaultBlockState());
        }
        var flat = dev.primordia.neoforge.civ.TownSites.survey(level, at);
        helper.assertTrue(flat.usable() == flat.plots() && flat.plots() > 50 && !flat.rough(), "Level ground is good: " + flat);
        // Pillars of soil four high on every third column.
        List<BlockPos> chop = new java.util.ArrayList<>();
        for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++)
            if (Math.floorMod(x + z, 3) == 0 && Math.max(Math.abs(x), Math.abs(z)) > 10) for (int y = 0; y < 4; y++) chop.add(at.offset(x, y, z));
        for (BlockPos b : chop) set.accept(b, Blocks.DIRT.defaultBlockState());
        var choppy = dev.primordia.neoforge.civ.TownSites.survey(level, at);
        helper.assertTrue(choppy.rough() && choppy.usable() == 0, "Choppy ground is rough: " + choppy);

        // The first use warns, a held button changes nothing, and using it again places the Hall.
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 2.5);
        var item = new net.minecraft.world.item.ItemStack(Primordia.TOWN_HALL_ITEM.get());
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, item);
        Runnable use = () -> item.useOn(new net.minecraft.world.item.context.UseOnContext(p, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(at.getBottomCenter(), net.minecraft.core.Direction.UP, at.below(), false)));
        java.util.function.BooleanSupplier stands = () -> level.getBlockState(at).is(Primordia.TOWN_HALL.get());
        use.run();
        helper.assertTrue(!stands.getAsBoolean() && item.getCount() == 1, "Warned, not placed");
        use.run();
        helper.assertFalse(stands.getAsBoolean(), "The same press doesn't confirm");
        helper.runAfterDelay(15, () -> {
            use.run();
            helper.assertTrue(stands.getAsBoolean(), "Asked again, it goes down");
            for (BlockPos b : chop) level.setBlock(b, Blocks.AIR.defaultBlockState(), 2 | 16);
            helper.assertTrue(Towns.found(p, (TownHallBlockEntity) level.getBlockEntity(at), "Woodby").isPresent(), "Founded");
            var data = TownSavedData.get(p.server);
            data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 200, 0));
            var H = dev.primordia.core.civ.TownBuilding.HOUSE;
            BlockPos plot = at.offset(14, 0, 7);
            java.util.function.Consumer<BlockPos> tree = foot -> {
                for (int y = 0; y < 5; y++) set.accept(foot.above(y), Blocks.OAK_LOG.defaultBlockState());
                for (BlockPos b : BlockPos.betweenClosed(foot.offset(-1, 5, -1), foot.offset(1, 5, 1))) set.accept(b.immutable(), Blocks.OAK_LEAVES.defaultBlockState());
            };
            tree.accept(plot);
            set.accept(plot.offset(1, 2, 0), Blocks.OAK_PLANKS.defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, plot).isEmpty() && level.getBlockState(plot).is(Blocks.OAK_LOG), "A tree with something built on it stays");
            set.accept(plot.offset(1, 2, 0), Blocks.AIR.defaultBlockState());
            var order = dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, plot);
            helper.assertTrue(order.isPresent() && order.get().y() == plot.getY(), "A tree is no reason to refuse a House");
            helper.assertTrue(level.getBlockState(plot).isAir() && level.getBlockState(plot.above(5)).isAir(), "It is felled");
            // One that touches the finished building goes too: the building is the town's own.
            tree.accept(plot.offset(-4, 0, 0));
            set.accept(plot.offset(-3, 1, 0), Blocks.BRICKS.defaultBlockState());
            var built = data.buildings(tribe.id());
            helper.assertTrue(dev.primordia.neoforge.civ.TownClearing.round(level, data.get(tribe.id()).orElseThrow(), built.get(0), plot.getY(), built) == 5, "A tree against its wall is felled");

            // From the planner, a building stands on the ground, tree or no tree.
            BlockPos other = at.offset(-14, 0, 7);
            tree.accept(other);
            var cell = dev.primordia.core.civ.CityPlan.plotAt(-14, 7, 2).orElseThrow();
            dev.primordia.neoforge.civ.Planner.act(p, at, "", "place", H.id + " " + cell.quarter() + " " + cell.ex() + " " + cell.ez());
            var stood = data.buildings(tribe.id());
            helper.assertTrue(stood.size() == 2, "The planner places the second House");
            int y = dev.primordia.neoforge.work.WorkData.get(p.server).board().get(stood.get(1).order()).orElseThrow().y();
            helper.assertTrue(y == at.getY(), "On the ground, not under it: " + (y - at.getY()));

            level.setBlock(at, Blocks.AIR.defaultBlockState(), 2 | 16);
            was.forEach((b, s) -> level.setBlock(b, s, 2 | 16));
            cleanUp(helper, tribe);
            helper.succeed();
        });
    }

    // A batch of its own: a third test in town_blueprint lays an arena's barrier wall across the others' plots.
    @GameTest(template = "floor", batch = "town_hand_built")
    public static void aHouseBuiltByHandCountsAsATownBuilding(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Handby").isPresent(), "Founded");
        var data = TownSavedData.get(p.server);
        var level = helper.getLevel();
        var H = dev.primordia.core.civ.TownBuilding.HOUSE;
        BlockPos hallAt = helper.absolutePos(HALL), plot = hallAt.offset(14, 0, 7);
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-4, -1, -4), plot.offset(4, -1, 4))) level.setBlockAndUpdate(b, Blocks.DIRT.defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, plot) == dev.primordia.neoforge.civ.HandBuilts.Result.NOT_HERE,
                "Without a bed there is nothing to count, and the blueprint plans as usual");

        // A box of bricks three high with a bed inside: a roof, but no door yet.
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-2, 0, -2), plot.offset(2, 3, 2)))
            if (Math.abs(b.getX() - plot.getX()) == 2 || Math.abs(b.getZ() - plot.getZ()) == 2 || b.getY() == plot.getY() + 3)
                level.setBlockAndUpdate(b, Blocks.BRICKS.defaultBlockState());
        BlockPos foot = plot.offset(0, 0, 1);
        level.setBlockAndUpdate(foot, Blocks.RED_BED.defaultBlockState());
        level.setBlockAndUpdate(foot.north(), Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, plot) == dev.primordia.neoforge.civ.HandBuilts.Result.REFUSED
                && data.buildings(tribe.id()).isEmpty(), "No door, no House");
        BlockPos door = plot.offset(0, 0, -2);
        level.setBlockAndUpdate(door, Blocks.OAK_DOOR.defaultBlockState());
        level.setBlockAndUpdate(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        long materials = data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, foot) == dev.primordia.neoforge.civ.HandBuilts.Result.COUNTED, "With a door it counts");
        var built = data.buildings(tribe.id());
        helper.assertTrue(built.size() == 1 && built.get(0).kind() == H, "One House: " + built);
        helper.assertTrue(data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == materials, "Its blocks are its materials: the stockpile pays none");
        var order = dev.primordia.neoforge.work.WorkData.get(p.server).board().get(built.get(0).order()).orElseThrow();
        helper.assertTrue(order.status() == dev.primordia.core.work.WorkOrder.Status.DONE, "Builders have nothing to do: " + order.status());
        var blocks = dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(order);
        helper.assertTrue(blocks.size() > 40 && blocks.stream().noneMatch(b -> level.getBlockState(b).isAir()), "Its copy lies on its own blocks: " + blocks.size());
        dev.primordia.neoforge.civ.TownBuildings.checkFinished(p.server);
        helper.assertTrue(data.buildings(tribe.id()).get(0).done(), "And it stands finished");
        helper.assertTrue(dev.primordia.neoforge.civ.HandBuilts.count(p, level, H, foot) == dev.primordia.neoforge.civ.HandBuilts.Result.NOT_HERE, "A plot counts once");

        // A brick knocked out sends the builders back to put it where it was.
        level.setBlockAndUpdate(plot.offset(2, 1, 0), Blocks.AIR.defaultBlockState());
        dev.primordia.neoforge.civ.TownBuildings.checkIntact(p.server);
        helper.assertTrue(order.status().open(), "Reopened to mend: " + order.status());
        order.retire(); // an open order left behind would stand in the way of another test's building on this spot
        dev.primordia.neoforge.work.WorkData.get(p.server).setDirty();
        for (BlockPos b : BlockPos.betweenClosed(plot.offset(-3, 0, -3), plot.offset(3, 4, 3))) level.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A lamp the roof never held falls off a House. It isn't mended for that, or its builders would have no time for anything else. */
    @GameTest(template = "floor", batch = "town_blueprint")
    public static void aFallenLampIsNoDamage(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(4, 40, 4)); // over the arenas, where nothing else stands
        var bp = dev.primordia.neoforge.work.Blueprints.get("primordia:town_form/house_oak").orElseThrow();
        var order = new dev.primordia.core.work.WorkOrder(java.util.UUID.randomUUID(), dev.primordia.core.ownership.Owner.settlement(java.util.UUID.randomUUID()),
                "primordia:town_form/house_oak", level.dimension().location().toString(), at.getX(), at.getY(), at.getZ(), 0, true);
        dev.primordia.neoforge.work.Building.placeAll(level, bp, at, 0);
        helper.runAfterDelay(5, () -> {
            var air = dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(order).stream().filter(b -> level.getBlockState(b).isAir()).toList();
            helper.assertTrue(air.size() == 1, "Its lamp has fallen, and nothing else: " + air);
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.gone(level, order) == 0, "That is no damage");
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 18);
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.gone(level, order) == 2, "A hole in its floor is, and then the lamp is tried again");
            for (BlockPos b : dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(order)) level.setBlock(b, Blocks.AIR.defaultBlockState(), 18);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "town_blueprint")
    public static void aBlueprintPlansAHouseOnAPlot(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Plotsby").isPresent(), "Founded");
        var data = TownSavedData.get(p.server);
        var H = dev.primordia.core.civ.TownBuilding.HOUSE;
        BlockPos hallAt = helper.absolutePos(HALL);
        BlockPos ground = plotGround(helper);

        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, helper.getLevel(), H, ground).isEmpty(), "Empty stockpile: refused");
        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 31, 0));
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, helper.getLevel(), H, hallAt.offset(19, 0, 7)).isEmpty(), "A street is not a plot");
        var order = dev.primordia.neoforge.civ.TownBuildings.place(p, helper.getLevel(), H, ground);
        helper.assertTrue(order.isPresent(), "A house on the first plot is planned");
        helper.assertTrue(order.get().free() && order.get().blueprint().startsWith("primordia:town_form/house_"), "A free order for the town house, in its timber form");
        helper.assertTrue(data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == 1, "30 materials were paid");
        var placed = data.buildings(tribe.id());
        helper.assertTrue(placed.size() == 1 && placed.get(0).plot().ex() == 1 && placed.get(0).plot().ez() == 0, "The plot is recorded");
        BlockPos o = new BlockPos(order.get().x(), order.get().y(), order.get().z());
        helper.assertTrue(o.equals(hallAt.offset(14, 0, 7)), "The house stands on the plot's centre");

        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 30, 0));
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, helper.getLevel(), H, ground.offset(1, 0, 1)).isEmpty(), "The plot is taken");
        var round = TownSavedData.get(p.server).buildings(tribe.id());
        helper.assertTrue(round.size() == 1 && !round.get(0).done(), "Still one building, not done");

        order.get().cancel();
        dev.primordia.neoforge.civ.TownBuildings.checkFinished(p.server);
        helper.assertTrue(data.buildings(tribe.id()).isEmpty(), "A cancelled order frees the plot");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /**
     * Town buildings follow the tribe huts' damage rule: a missing block sends the builders back, and with a quarter
     * gone the building stops counting until it is repaired.
     */
    @GameTest(template = "floor", batch = "town_wrecked")
    public static void aWreckedBuildingStopsCountingUntilRepaired(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Mendham").isPresent(), "Founded");
        var data = TownSavedData.get(p.server);
        var level = helper.getLevel();
        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 30, 0));
        var order = dev.primordia.neoforge.civ.TownBuildings.place(p, level, dev.primordia.core.civ.TownBuilding.HOUSE, plotGround(helper)).orElseThrow();
        List<BlockPos> blocks = dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(order);
        var planks = Blocks.OAK_PLANKS.defaultBlockState();
        Runnable raise = () -> {
            for (BlockPos b : blocks) level.setBlockAndUpdate(b, planks);
            order.next(List.of(), step -> true); // nothing left to do: the order is done
            dev.primordia.neoforge.civ.TownBuildings.checkFinished(p.server);
        };
        java.util.function.Supplier<dev.primordia.core.civ.TownBuilding.Placed> house = () -> data.buildings(tribe.id()).get(0);
        raise.run();
        helper.assertTrue(house.get().done() && dev.primordia.core.civ.TownEffects.extraCitizens(data.buildings(tribe.id())) == 4, "The House stands and counts");

        dev.primordia.neoforge.civ.TownBuildings.checkIntact(p.server);
        helper.assertTrue(order.status() == dev.primordia.core.work.WorkOrder.Status.DONE, "An intact building is left alone");
        level.setBlockAndUpdate(blocks.get(0), Blocks.AIR.defaultBlockState());
        dev.primordia.neoforge.civ.TownBuildings.checkIntact(p.server);
        helper.assertTrue(order.status().open() && house.get().done(), "One block gone: the builders patch it and it still counts");

        raise.run();
        int wreck = (int) Math.ceil(blocks.size() * dev.primordia.neoforge.tribe.TribeHuts.WRECKED_SHARE);
        for (int i = 0; i < wreck; i++) level.setBlockAndUpdate(blocks.get(i), Blocks.AIR.defaultBlockState());
        dev.primordia.neoforge.civ.TownBuildings.checkIntact(p.server);
        helper.assertTrue(!house.get().done() && house.get().repairing() && order.status().open(), "A quarter gone: it is wrecked and under repair");
        helper.assertTrue(dev.primordia.core.civ.TownEffects.extraCitizens(data.buildings(tribe.id())) == 0, "and its citizens no longer count");
        helper.assertTrue(data.buildings(tribe.id()).size() == 1, "It keeps its plot");

        raise.run();
        helper.assertTrue(house.get().done() && !house.get().repairing(), "Repaired, it counts again");
        helper.assertTrue(dev.primordia.core.civ.TownEffects.extraCitizens(data.buildings(tribe.id())) == 4, "with its citizens");
        for (BlockPos b : blocks) level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
        order.reopen();
        order.cancel();
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** The leader packs a building up with the Town Blueprint and places it again for nothing. */
    @GameTest(template = "floor", batch = "town_move")
    public static void aBuildingIsPackedUpAndPlacedAgain(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Moveley").isPresent(), "Founded");
        var data = TownSavedData.get(p.server);
        var level = helper.getLevel();
        var H = dev.primordia.core.civ.TownBuilding.HOUSE;
        BlockPos ground = plotGround(helper);
        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 30, 0));
        var order = dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, ground).orElseThrow();
        var bp = dev.primordia.neoforge.work.Blueprints.get(order.blueprint()).orElseThrow();
        dev.primordia.neoforge.work.Building.placeAll(level, bp, new BlockPos(order.x(), order.y(), order.z()), order.turns());
        order.next(List.of(), step -> true);
        dev.primordia.neoforge.civ.TownBuildings.checkFinished(p.server);
        helper.assertTrue(data.buildings(tribe.id()).get(0).done(), "The House stands");
        List<BlockPos> blocks = dev.primordia.neoforge.tribe.TribeHuts.hutBlocks(order);

        var blueprint = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.civ.TownBuildings.TOWN_BLUEPRINT.get());
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.packUp(p, level, ground.offset(1, 0, 1), blueprint), "Packed up from anywhere on its plot");
        helper.assertTrue(data.buildings(tribe.id()).isEmpty(), "Its plot is free");
        helper.assertTrue(blocks.stream().allMatch(b -> level.getBlockState(b).isAir()), "No block is left behind");
        helper.assertTrue("house".equals(blueprint.get(dev.primordia.neoforge.civ.TownBuildings.PACKED.get())), "The blueprint carries the House");
        helper.assertTrue(order.status() == dev.primordia.core.work.WorkOrder.Status.CANCELLED, "The old order is closed");

        helper.assertTrue(data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == 0, "The stockpile is empty");
        var again = dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, ground, true);
        helper.assertTrue(again.isPresent(), "Placed again for nothing");
        var placed = data.buildings(tribe.id()).get(0);
        helper.assertTrue(!placed.done() && placed.repairing(), "It goes up as a repair");
        again.get().retire();
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Playtest 19 Dec: a planned building can be turned before placing and its plan cancelled for a full refund. */
    @GameTest(template = "floor", batch = "town_turn")
    public static void aPlanIsTurnedAndCancelled(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        helper.assertTrue(Towns.found(p, hall, "Turnbury").isPresent(), "Founded");
        var data = TownSavedData.get(p.server);
        var level = helper.getLevel();
        var H = dev.primordia.core.civ.TownBuilding.HOUSE;
        BlockPos ground = plotGround(helper);
        data.putLedger(tribe.id(), data.ledger(tribe.id()).takeIn(dev.primordia.core.sim.Resource.MATERIALS, 30, 0));
        long before = data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        var blueprint = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.civ.TownBuildings.TOWN_BLUEPRINT.get());
        dev.primordia.neoforge.civ.TownBuildings.turnClick(p, blueprint);
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.turnOf(blueprint) == 1, "Sneak-use on an empty plot turns the blueprint");
        var plainPlaced = dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, ground, false, 0);
        helper.assertTrue(plainPlaced.isPresent(), "A House is planned on the plot");
        var plain = plainPlaced.get();
        int facing = plain.turns();
        plain.retire();
        dev.primordia.neoforge.civ.TownBuildings.checkFinished(p.server);
        data.putLedger(tribe.id(), data.ledger(tribe.id()).receive(dev.primordia.core.sim.Resource.MATERIALS, H.materials));
        var turnedPlaced = dev.primordia.neoforge.civ.TownBuildings.place(p, level, H, ground, false, dev.primordia.neoforge.civ.TownBuildings.turnOf(blueprint));
        helper.assertTrue(turnedPlaced.isPresent(), "The turned House is planned on the plot");
        var order = turnedPlaced.get();
        helper.assertTrue(order.turns() == Math.floorMod(facing + 1, 4), "It goes up a quarter turned: " + order.turns() + " vs " + facing);
        helper.assertTrue(data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == before - H.materials, "Paid for");
        helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.cancel(p, level, ground.offset(1, 0, 1), blueprint), "Cancelled from its plot");
        helper.assertTrue(data.buildings(tribe.id()).isEmpty(), "Its plot is free");
        helper.assertTrue(order.status() == dev.primordia.core.work.WorkOrder.Status.CANCELLED, "The order is closed");
        helper.assertTrue(data.ledger(tribe.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == before, "The stockpile is paid back");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A town from before one money: its wealth goes into its fund once, at 50 each, and its materials stay. */
    @GameTest(template = "floor", batch = "town_old_treasury")
    public static void anOldTownsWealthBecomesMoneyOnce(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID id = UUID.randomUUID();
        var old = new net.minecraft.nbt.CompoundTag();
        old.putUUID("Town", id);
        old.putLong("Materials", 40);
        old.putLong("Wealth", 12);
        old.putLong("Day", 3);
        old.putInt("WealthToday", 7);
        var ledger = TownSavedData.readLedger(old);
        helper.assertTrue(ledger.amount(dev.primordia.core.sim.Resource.WEALTH) == 12 && ledger.moneyToday() == 0, "An old save still reads: " + ledger);
        TownSavedData data = TownSavedData.get(server);
        BlockPos at = helper.absolutePos(new BlockPos(8, 1, 8));
        data.put(new Town(id, UUID.randomUUID(), "Oldhoard", new Town.Hall(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()), dev.primordia.core.civ.TownStyle.parse(""), 10, 0, 1));
        data.putLedger(id, ledger);
        dev.primordia.neoforge.civ.TownStores.fold(server);
        dev.primordia.neoforge.civ.TownStores.fold(server);
        boolean ok = dev.primordia.neoforge.money.Money.fund(server, id) == 600 && data.ledger(id).amount(dev.primordia.core.sim.Resource.WEALTH) == 0
                && data.ledger(id).amount(dev.primordia.core.sim.Resource.MATERIALS) == 40;
        String is = dev.primordia.neoforge.money.Money.fund(server, id) + ", " + data.ledger(id);
        data.remove(id);
        dev.primordia.neoforge.money.Money.forget(server, UUID.randomUUID(), id);
        helper.assertTrue(ok, "12 wealth is 600 in the fund, once, and the materials stay: " + is);
        helper.succeed();
    }

    /** A big building aimed into a free ward fills exactly that ward, facing its avenue or the outside, in the town's wood. */
    @GameTest(template = "floor", batch = "town_blueprint")
    public static void aWardBuildingFillsItsWard(GameTestHelper helper) {
        for (String id : dev.primordia.core.civ.TownForms.all().keySet())
            helper.assertTrue(dev.primordia.neoforge.work.Blueprints.get(id).isPresent(), "Form loaded: " + id);
        helper.assertTrue(dev.primordia.neoforge.work.Blueprints.ids().stream().noneMatch(i -> i.startsWith(dev.primordia.core.civ.TownForms.PREFIX)),
                "Forms are kept off the Building Plans list");
        BlockPos hall = helper.absolutePos(HALL);
        for (var w : dev.primordia.core.civ.CityGrid.WARDS) {
            var plot = dev.primordia.core.civ.CityPlan.plotAt(w.x0() + 10, w.z0() + 3, 4).orElseThrow();
            var site = dev.primordia.neoforge.civ.TownBuildings.site(hall, plot, dev.primordia.core.civ.TownBuilding.WORKSHOP, "spruce", 4, q -> false, hall.getY());
            helper.assertTrue(site.ward() && site.blueprint().equals(dev.primordia.core.civ.TownForms.form(dev.primordia.core.civ.TownBuilding.WORKSHOP, "spruce", true, plot).id()),
                    "A Workshop fills ward " + w.id());
            var bp = dev.primordia.neoforge.work.Blueprints.get(site.blueprint()).orElseThrow();
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (BlockPos c : dev.primordia.neoforge.tribe.TribeHuts.footprint(bp, site.origin(), site.turns())) {
                minX = Math.min(minX, c.getX()); maxX = Math.max(maxX, c.getX());
                minZ = Math.min(minZ, c.getZ()); maxZ = Math.max(maxZ, c.getZ());
            }
            helper.assertTrue(minX == hall.getX() + w.x0() && minZ == hall.getZ() + w.z0() && maxX == minX + 13 && maxZ == minZ + 13,
                    "Ward " + w.id() + " is filled exactly: " + minX + "," + minZ + " to " + maxX + "," + maxZ);
            var house = dev.primordia.neoforge.civ.TownBuildings.site(hall, plot, dev.primordia.core.civ.TownBuilding.HOUSE, "spruce", 4, q -> false, hall.getY());
            helper.assertTrue(!house.ward() && house.size() == 7, "A house takes one plot");
            var full = dev.primordia.neoforge.civ.TownBuildings.site(hall, plot, dev.primordia.core.civ.TownBuilding.GRANARY, "spruce", 4,
                    q -> q.equals(plot.ward().get().get(3)), hall.getY());
            helper.assertTrue(!full.ward(), "A ward with a house in it takes a small Granary on the aimed plot");
            var village = dev.primordia.neoforge.civ.TownBuildings.site(hall, plot, dev.primordia.core.civ.TownBuilding.GRANARY, "spruce", 2, q -> false, hall.getY());
            helper.assertTrue(!village.ward(), "A village has no wards");
        }
        helper.succeed();
    }

    /** A neighbouring city whose people have a body, whose people may come to live in a town. */
    private static dev.primordia.core.civ.rival.RivalCity seller(GameTestHelper helper, Town town) {
        var server = helper.getLevel().getServer();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var c = data.get(dealers(helper, town).get(0)).orElseThrow();
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(body, body.name());
        c = c.withSpecies(body.id());
        data.put(c);
        return c;
    }

    private static dev.primordia.core.civ.TownBuilding.Placed put(UUID town, net.minecraft.server.MinecraftServer server, dev.primordia.core.civ.TownBuilding kind, dev.primordia.core.civ.CityPlan.Plot plot, int level) {
        var b = new dev.primordia.core.civ.TownBuilding.Placed(kind, plot, UUID.randomUUID(), true).atLevel(level);
        TownSavedData.get(server).addBuilding(town, b);
        return b;
    }

    /** People come to live in a town's empty Houses by themselves, some at each dawn, and those of a city it holds are of that city's kind. */
    @GameTest(template = "floor", batch = "town_folk", timeoutTicks = 200)
    public static void newcomersFillTheHouses(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Kinford").orElseThrow();
        var server = p.server;
        UUID id = tribe.id();
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        BlockPos ground = plotGround(helper);
        var plot = dev.primordia.neoforge.civ.TownBuildings.plotAt(helper.absolutePos(HALL), ground, dev.primordia.core.civ.CitySize.CITY.rings).orElseThrow();
        for (BlockPos b : BlockPos.betweenClosed(ground.offset(-9, -1, -9), ground.offset(9, 4, 9)))
            helper.getLevel().setBlock(b, (b.getY() < ground.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2 | 16);
        dev.primordia.neoforge.tribe.Tribes.storeFood(server, id, 100);
        helper.assertTrue(Arrivals.stop(server, town).equals(Optional.of(dev.primordia.core.civ.folk.Newcomers.Stop.HOUSES)), "Nobody comes to a town with no House");
        put(id, server, dev.primordia.core.civ.TownBuilding.HOUSE, plot, 1);
        int food = tribes.get(id).orElseThrow().food();
        dev.primordia.neoforge.tribe.Tribes.takeFood(server, id, food);
        helper.assertTrue(Arrivals.stop(server, town).equals(Optional.of(dev.primordia.core.civ.folk.Newcomers.Stop.FOOD)) && Arrivals.expected(server, town) == 0, "Nor to one with nothing to eat");
        dev.primordia.neoforge.tribe.Tribes.storeFood(server, id, food);
        int dawn = Arrivals.expected(server, town), full = tribes.get(id).orElseThrow().population();
        helper.assertTrue(dawn > 0 && dawn <= 4, "Some come at the next dawn: " + dawn);
        Arrivals.dawn(server, town);
        helper.assertTrue(Townsfolk.of(server, id).coming() == dawn && tribes.get(id).orElseThrow().population() == full, "They are on their way");
        helper.assertTrue(Arrivals.tick(server, town) == dawn && Townsfolk.of(server, id).waiting().isEmpty(), "and walk in");
        Tribe t = tribes.get(id).orElseThrow();
        helper.assertTrue(t.living(plot.key()) == dawn && t.members().stream().filter(dev.primordia.core.tribe.TribeMember::newcomer).count() == dawn, "They live in the House: " + t.members());
        var saved = dev.primordia.neoforge.tribe.TribeSavedData.load(tribes.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        helper.assertTrue(saved.get(id).orElseThrow().members().equals(t.members()), "A save keeps them, and that they came by themselves");

        var city = seller(helper, town);
        Arrivals.expect(server, town, Optional.of(city.id()), 9);
        helper.assertTrue(Arrivals.tick(server, town) == 4 - dawn && Townsfolk.of(server, id).coming() == 5 + dawn, "As many as there are places for, the others wait");
        t = tribes.get(id).orElseThrow();
        for (var m : t.members()) if (Townsfolk.of(server, id).person(m.id()).city().isPresent())
            helper.assertTrue(helper.getLevel().getEntity(m.id()) instanceof dev.primordia.neoforge.entity.CreatureEntity c && !c.isBaby() && c.genome().orElseThrow().id().equals(city.species()), "Grown, and of their city's kind");
        helper.assertTrue(Arrivals.expected(server, town) == 0, "Nobody sets out for a full town");

        // The player's own creature can always have a place in a House.
        tribes.put(t.join(UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.COMPANION, dev.primordia.neoforge.tribe.Tribes.maxMembers(server, id) + 5));
        tribes.get(id).orElseThrow().members().stream().filter(m -> !m.kin()).findFirst().ifPresent(friend -> {
            helper.assertTrue(Homes.move(server, id, friend.id(), plot.key()) && tribes.get(id).orElseThrow().living(plot.key()) == 4, "One of the townsfolk makes place for it");
        });
        for (var m : tribes.get(id).orElseThrow().members()) if (m.newcomer()) helper.getLevel().getEntity(m.id()).discard();
        TownSavedData.get(server).removeBuilding(id, TownSavedData.get(server).buildings(id).get(0).order());
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Five days at a job teach it, a town's best buildings help the work that belongs to them, and its own troops only keep it as big as it was. */
    @GameTest(template = "floor", batch = "town_folk", timeoutTicks = 200)
    public static void workTeachesAndGoodBuildingsHelp(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Kinford").orElseThrow();
        var server = p.server;
        UUID id = tribe.id();
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        var plots = dev.primordia.core.civ.CityPlan.plots(4);
        dev.primordia.neoforge.tribe.Tribes.storeFood(server, id, 100);
        tribes.put(tribes.get(id).orElseThrow().join(UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, 14));
        UUID one = tribes.get(id).orElseThrow().members().getLast().id();
        tribes.put(tribes.get(id).orElseThrow().withRole(one, "gatherer"));
        for (int i = 0; i < 4; i++) Arrivals.dawn(server, town);
        helper.assertTrue(Townsfolk.gift(server, id, one).isEmpty(), "Four days are not enough");
        Arrivals.dawn(server, town);
        helper.assertTrue(Townsfolk.gift(server, id, one).equals("gatherer"), "Five teach it");

        Tribe t = tribes.get(id).orElseThrow();
        var granary = put(id, server, dev.primordia.core.civ.TownBuilding.GRANARY, plots.get(0), 2);
        helper.assertTrue(Townsfolk.fed(server, t) == 0, "A Granary at level 2 feeds nobody");
        TownSavedData.get(server).putBuilding(id, granary.atLevel(3));
        int gather = (int) t.members().stream().filter(m -> dev.primordia.core.civ.folk.Trade.FEED.jobs.contains(m.role())).count();
        helper.assertTrue(gather > 0 && Townsfolk.fed(server, t) == Math.min(4, gather), "At level 3 up to four who bring food in feed themselves");
        put(id, server, dev.primordia.core.civ.TownBuilding.MARKET, plots.get(1), 3);
        int fund = dev.primordia.neoforge.money.Money.fund(server, id);
        Arrivals.dawn(server, town);
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, id) == fund + dev.primordia.core.civ.folk.Trade.STALL_MONEY, "A Market's stalls pay every day");

        // Two Houses: their people change places, and a House that is moved keeps its name.
        var a = put(id, server, dev.primordia.core.civ.TownBuilding.HOUSE, plots.get(2), 1);
        var b = put(id, server, dev.primordia.core.civ.TownBuilding.HOUSE, plots.get(3), 1);
        helper.assertTrue(Homes.move(server, id, one, a.plot().key()) && Homes.swap(server, id, a.plot().key(), b.plot().key()), "They change");
        helper.assertTrue(tribes.get(id).orElseThrow().find(one).orElseThrow().home().equals(b.plot().key()), "It lives in the other House now");
        TownSavedData.get(server).removeBuilding(id, b.order());
        Arrivals.tick(server, town);
        helper.assertTrue(tribes.get(id).orElseThrow().find(one).orElseThrow().home().equals(a.plot().key()), "Whoever loses their House finds another");
        for (var x : List.copyOf(TownSavedData.get(server).buildings(id))) TownSavedData.get(server).removeBuilding(id, x.order());
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A world where families were bought: their people stay, keep their trade and their House its name, and what a Rooted one gave stays with the town. */
    @GameTest(template = "floor", batch = "town_folk", timeoutTicks = 200)
    public static void familiesOfAnOlderWorldBecomeTownsfolk(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Kinford").orElseThrow();
        var server = p.server;
        UUID id = tribe.id(), city = seller(helper, town).id();
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        var plot = dev.primordia.core.civ.CityPlan.plots(4).get(0);
        put(id, server, dev.primordia.core.civ.TownBuilding.HOUSE, plot, 2);
        tribes.put(tribes.get(id).orElseThrow().moveIn(UUID.randomUUID(), plot.key(), 30));
        UUID one = tribes.get(id).orElseThrow().members().getLast().id();
        String family = "{Trade: \"miner\", Wants: [\"works\"], Step: \"ROOTED\", Days: 0, Name: \"clay\", Nth: 2, City: \"" + city + "\", Young: 1b, Owed: 1b}";
        net.minecraft.nbt.CompoundTag old;
        try {
            old = net.minecraft.nbt.TagParser.parseTag("{DataVersion: 1, Towns: {\"" + id + "\": {Homes: {\"" + plot.key() + "\": " + family + "}, Coming: [{At: 5L, Family: " + family + "}], Cities: {\"" + city + "\": {Day: 1L, Sold: 0, Order: 400, Families: []}}}}}");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
        Townsfolk.forTestsLoad(server, id, old);
        helper.assertTrue(Townsfolk.of(server, id).coming() == 4 && Townsfolk.of(server, id).ordered(), "Those on the road are still coming, and the order ended");
        Arrivals.tick(server, town);
        Townsfolk.Of now = Townsfolk.of(server, id);
        helper.assertTrue(now.person(one).city().equals(Optional.of(city)) && Townsfolk.gift(server, id, one).equals("miner"), "Its people keep their kind and their trade: " + now);
        // Once they have it, it isn't the House's any more: a hatchling of the town's own who moves in is of its own kind.
        tribes.put(tribes.get(id).orElseThrow().join(UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, 30));
        UUID own = tribes.get(id).orElseThrow().members().getLast().id();
        tribes.put(tribes.get(id).orElseThrow().withHome(own, plot.key()));
        Tribe after = tribes.get(id).orElseThrow();
        helper.assertTrue(Townsfolk.body(server, after, after.find(own).orElseThrow()).equals(Optional.ofNullable(after.copy().body())) && now.person(own).city().isEmpty(), "The old city's kind doesn't stay with the House");
        helper.assertTrue(now.names().get(plot.key()).equals(new dev.primordia.core.civ.crew.HouseNames.Name("clay", 2)), "The House keeps its name");
        helper.assertTrue(now.kept().equals(List.of(dev.primordia.core.civ.folk.Trade.DIG)) && !now.ordered(), "The town keeps what it gave, and was told about the order");
        for (var m : tribes.get(id).orElseThrow().members()) if (m.newcomer() && helper.getLevel().getEntity(m.id()) != null) helper.getLevel().getEntity(m.id()).discard();
        TownSavedData.get(server).removeBuilding(id, TownSavedData.get(server).buildings(id).get(0).order());
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A hungry city's people tell the truth, the third makes its numbers known, and asks to come home with you. */
    @GameTest(template = "floor", batch = "town_folk", timeoutTicks = 200)
    public static void aCrowdTalksAndSomeAskToCome(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Kinford").orElseThrow();
        var server = p.server;
        UUID id = tribe.id();
        dev.primordia.neoforge.tribe.Tribes.storeFood(server, id, 100);
        TownSavedData.get(server).addBuilding(id, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, dev.primordia.core.civ.CityPlan.plots(4).get(0), UUID.randomUUID(), true));
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var city = seller(helper, town).withStock(dev.primordia.core.sim.Stockpile.EMPTY);
        data.put(city);
        List<net.minecraft.world.entity.Entity> people = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            var one = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX() + i, p.getY(), p.getZ());
            helper.getLevel().addFreshEntity(one);
            one.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, city.id());
            one.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, i == 3 ? "chief" : "citizen");
            one.getPersistentData().putInt(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_INDEX, i);
            people.add(one);
        }
        java.util.function.IntPredicate use = i -> dev.primordia.neoforge.civ.rival.CityCrowd.use(p, people.get(i));
        java.util.function.BooleanSupplier known = () -> dev.primordia.neoforge.civ.rival.RivalCities.progress(server, city.id(), id, dev.primordia.core.civ.rival.CrowdTalk.ROUTE, dev.primordia.core.civ.rival.CrowdTalk.UNTIL) > 0;
        int fund = dev.primordia.neoforge.money.Money.fund(server, id), relation = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, town);
        helper.assertFalse(use.test(3), "The chief has a screen of its own");
        helper.assertTrue(use.test(0) && use.test(0) && use.test(1) && use.test(1), "They talk");
        java.util.function.IntConsumer join = i -> dev.primordia.neoforge.civ.rival.CityTalk.act(p, people.get(i).getId(), dev.primordia.neoforge.civ.rival.CityFolk.JOIN);
        join.accept(1);
        helper.assertTrue(!known.getAsBoolean() && Townsfolk.of(server, id).waiting().isEmpty(), "Two people are not enough, however often they are asked");
        use.test(2);
        helper.assertTrue(known.getAsBoolean() && Townsfolk.of(server, id).waiting().isEmpty(), "The third makes it known, and only asks");
        join.accept(0);
        helper.assertTrue(Townsfolk.of(server, id).waiting().isEmpty(), "The others didn't ask");
        join.accept(2);
        helper.assertTrue(Townsfolk.of(server, id).coming() >= 2 && dev.primordia.neoforge.money.Money.fund(server, id) == fund, "Some come along, for nothing");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, town) == relation - dev.primordia.core.civ.rival.CrowdTalk.LEFT, "Its city thinks less of the town");
        join.accept(2);
        helper.assertTrue(Townsfolk.of(server, id).waiting().size() == 1, "Only once");
        people.forEach(net.minecraft.world.entity.Entity::discard);
        TownSavedData.get(server).removeBuilding(id, TownSavedData.get(server).buildings(id).get(0).order());
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A complete Trade ward has a market every third day: a city brings its own good, once. */
    @GameTest(template = "floor", batch = "town_folk", timeoutTicks = 200)
    public static void aTradeWardHasMarketDays(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Kinford").orElseThrow();
        var server = p.server;
        UUID id = tribe.id();
        dev.primordia.neoforge.tribe.Tribes.storeFood(server, id, 100);
        TownSavedData.get(server).addBuilding(id, new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, dev.primordia.core.civ.CityPlan.plots(4).get(0), UUID.randomUUID(), true));
        seller(helper, town);
        var ward = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 2, 0);
        dev.primordia.neoforge.civ.TownWards.set(server, id, dev.primordia.core.civ.WardPlan.NONE.with(ward, new dev.primordia.core.civ.WardPlan.Ward(dev.primordia.core.civ.WardPlan.Purpose.TRADE, false)));
        var market = new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, ward, UUID.randomUUID(), true, true);
        TownSavedData.get(server).addBuilding(id, market);
        var overworld = server.overworld();
        long was = overworld.getDayTime(), day = (was / 72_000 + 1) * 72_000;
        BlockPos square = Towns.hallOf(town);
        var cities = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var sold = cities.atlas(id).stream().map(c -> cities.get(c).orElseThrow().speciality()).toList(); // the cities take turns
        java.util.function.Supplier<List<net.minecraft.world.entity.item.ItemEntity>> goods = () -> helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(square).inflate(4),
                e -> sold.contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).toString()));
        overworld.setDayTime(day + 24_100);
        Arrivals.dawn(server, town);
        helper.assertTrue(goods.get().isEmpty(), "No market the day after");
        overworld.setDayTime(day + 100);
        Arrivals.dawn(server, town);
        int brought = goods.get().stream().mapToInt(e -> e.getItem().getCount()).sum();
        overworld.setDayTime(was);
        helper.assertTrue(brought == 8 || brought == 16, "A lot of one city's good on market day: " + brought + " of " + sold);
        goods.get().forEach(net.minecraft.world.entity.Entity::discard);
        TownSavedData.get(server).removeBuilding(id, market.order());
        dev.primordia.neoforge.civ.TownWards.set(server, id, dev.primordia.core.civ.WardPlan.NONE);
        TownSavedData.get(server).removeBuilding(id, TownSavedData.get(server).buildings(id).get(0).order());
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_effects")
    public static void finishedBuildingsRaiseTheCapsAndStreetsAreLaid(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        Town town = Towns.found(p, hall, "Capford").orElseThrow();
        var data = TownSavedData.get(p.server);
        var server = p.server;
        int food = dev.primordia.neoforge.tribe.Tribes.foodCap(server, dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(tribe.id()).orElseThrow());

        var plotA = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 0);
        var plotB = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_EAST, 1, 1);
        data.addBuilding(tribe.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.HOUSE, plotA, UUID.randomUUID(), false));
        helper.assertTrue(dev.primordia.neoforge.tribe.Tribes.maxMembers(server, tribe.id()) == dev.primordia.core.tribe.TribeRules.MAX_MEMBERS, "A house going up adds nothing");
        var house = data.buildings(tribe.id()).get(0);
        data.putBuilding(tribe.id(), house.finished());
        data.addBuilding(tribe.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.GRANARY, plotB, UUID.randomUUID(), true));
        int max = dev.primordia.neoforge.tribe.Tribes.maxMembers(server, tribe.id());
        helper.assertTrue(max == dev.primordia.core.tribe.TribeRules.MAX_MEMBERS + 4, "A finished house adds 4 to the ceiling");
        Tribe t = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(tribe.id()).orElseThrow();
        helper.assertTrue(t.cap(max) == t.cap(dev.primordia.core.tribe.TribeRules.MAX_MEMBERS) + 4, "The population cap is 4 higher");
        helper.assertTrue(dev.primordia.neoforge.tribe.Tribes.foodCap(server, t) == 2 * food, "The granary doubles the food store");
        helper.assertTrue(dev.primordia.neoforge.tribe.Tribes.storeFood(server, tribe.id(), 3 * food) == 2 * food - t.food(), "Food fills to the doubled cap");
        helper.assertTrue(Towns.sizeState(server, town).districts() == 1, "One district named and built");

        BlockPos street = HALL.offset(11, -1, 0);
        helper.setBlock(street, Blocks.GRASS_BLOCK);
        helper.setBlock(street.above(), Blocks.SHORT_GRASS);
        BlockPos planks = HALL.offset(11, -1, 1);
        helper.setBlock(planks, Blocks.OAK_PLANKS);
        for (int y = 1; y < 8; y++) { helper.setBlock(street.above(y + 1), Blocks.AIR); helper.setBlock(planks.above(y), Blocks.AIR); }
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        tribes.put(tribes.get(tribe.id()).orElseThrow().join(UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, max));
        dev.primordia.neoforge.civ.TownStreetLayer.layFor(server, town, 400);
        helper.assertBlockPresent(Blocks.DIRT_PATH, street);
        helper.assertBlockPresent(Blocks.AIR, street.above());
        helper.assertBlockPresent(Blocks.OAK_PLANKS, planks);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_posts")
    public static void aClaimPostOnFarmlandPaysEachDay(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        TownHallBlockEntity hall = hall(helper, p);
        Town town = Towns.found(p, hall, "Postby").orElseThrow();
        helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.civ.ClaimPosts.CLAIM_POST_ITEM.get()) == 1, "The first Claim Post is free");
        var server = p.server;
        var data = TownSavedData.get(server);
        BlockPos plain = helper.absolutePos(new BlockPos(2, 1, 12));
        helper.assertTrue(dev.primordia.neoforge.civ.ClaimPosts.place(p, helper.getLevel(), plain).isEmpty(), "Plain ground is no node");

        for (int x = 9; x <= 13; x++) for (int z = 9; z <= 12; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.FARMLAND);
            helper.setBlock(new BlockPos(x, 1, z), Blocks.AIR);
        }
        BlockPos at = helper.absolutePos(new BlockPos(11, 1, 13));
        var post = dev.primordia.neoforge.civ.ClaimPosts.place(p, helper.getLevel(), at);
        helper.assertTrue(post.isPresent() && post.get().kind() == dev.primordia.core.civ.ClaimNodes.Kind.FARMLAND, "20 farmland is a field node");
        helper.assertTrue(dev.primordia.neoforge.civ.ClaimPosts.place(p, helper.getLevel(), at.offset(4, 0, 0)).isEmpty(), "Too close to the first post");

        emptyFund(server, tribe.id());
        helper.assertTrue(!dev.primordia.neoforge.civ.ClaimPosts.pay(server, town), "No money for the upkeep: nothing paid");
        dev.primordia.neoforge.money.Money.earnFund(server, tribe.id(), 150, "debug");
        int food = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(tribe.id()).orElseThrow().food();
        helper.assertTrue(dev.primordia.neoforge.civ.ClaimPosts.pay(server, town), "Upkeep paid");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, tribe.id()) == 100, "50 credits upkeep");
        int now = dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(tribe.id()).orElseThrow().food();
        helper.assertTrue(now == food + 4 || now == dev.primordia.neoforge.tribe.Tribes.foodCap(server, dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(tribe.id()).orElseThrow()),
                "The field fed the tribe 4 food (" + food + " -> " + now + ")");

        for (int i = 0; i < 5; i++) data.tickOnlineDay(tribe.id());
        helper.assertTrue(dev.primordia.core.civ.ClaimNodes.active(data.posts(tribe.id()), data.onlineDays(tribe.id())) == 0, "Unvisited for 5 online days, it fades");
        dev.primordia.neoforge.civ.ClaimPosts.removed(server, helper.getLevel(), at);
        helper.assertTrue(data.posts(tribe.id()).isEmpty(), "Breaking the post removes it");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_rivals", timeoutTicks = 200)
    public static void aNewTownGetsARingOfRivalCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        // A ring reuses cities already in its bands, and earlier tests' towns (test spots are random each run) leave
        // cities that were built or met. Start from no cities in reach, so this ring is all new ones.
        for (var c : java.util.List.copyOf(data.all()))
            if (c.dim().equals(town.hall().dim()) && c.distanceTo(town.hall().x(), town.hall().z())
                    < data.rings().edge() + dev.primordia.core.civ.rival.RivalCityRules.CITY_SPACING)
                dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(server, c.id());

        java.util.List<UUID> ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        helper.assertTrue(ring.size() == 7, "7 cities for a solo town: " + ring.size());
        int[] perBand = new int[3];
        java.util.List<dev.primordia.core.civ.rival.RivalCity> cities = new java.util.ArrayList<>();
        for (UUID id : ring) {
            var c = data.get(id).orElseThrow();
            cities.add(c);
            var band = data.rings().at(c.distanceTo(town.hall().x(), town.hall().z())).orElseThrow();
            perBand[data.rings().bands().indexOf(band)]++;
            // A city another town's ring made keeps its own level; a new one starts at its band's.
            helper.assertTrue(c.level() >= c.ringLevel(), "A city never starts below its ring level");
            helper.assertTrue(!c.placed() && !c.met() && c.wants().size() == 3, "Not built yet, not met, with a board");
        }
        helper.assertTrue(java.util.Arrays.equals(perBand, new int[]{3, 2, 2}), "3 near, 2 middle, 2 far: " + java.util.Arrays.toString(perBand));
        for (var a : cities) for (var b : cities)
            helper.assertTrue(a == b || Math.hypot(a.x() - b.x(), a.z() - b.z()) >= dev.primordia.core.civ.rival.RivalCityRules.CITY_SPACING, "Cities keep apart");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).equals(ring), "The ring is made once");

        // A friend who lives here adds two more, but not before they have come to Civilization themselves.
        UUID friend = UUID.randomUUID();
        var roles = dev.primordia.neoforge.civ.Roles.Data.get(server);
        roles.forTestsSettle(friend, town.id());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.members(server, town).contains(friend) && dev.primordia.neoforge.civ.rival.RivalCities.forTestsGrown(server, town) == 1, "A friend in an earlier stage lives here and doesn't count");
        roles.grew(friend);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.forTestsGrown(server, town) == 2, "In Civilization they do");
        helper.assertTrue(dev.primordia.neoforge.civ.Roles.Data.FACTORY.deserializer().apply(roles.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess()).grown(friend), "And that is saved");
        roles.forTestsUnsettle(friend);

        // Meeting: a member near a city meets it.
        var near = cities.get(0);
        Vec3 home = p.position();
        p.moveTo(near.x() + 0.5, 80, near.z() + 0.5);
        data.put(near.at(near.x(), 79, near.z())); // it stands: nobody is met on bare ground
        dev.primordia.neoforge.civ.rival.RivalCities.meet(p);
        data.put(data.get(near.id()).orElseThrow().at(near.x(), dev.primordia.core.civ.rival.RivalCity.UNPLACED, near.z()));
        p.moveTo(home);
        helper.assertTrue(data.get(near.id()).orElseThrow().met() && data.existing(near.id(), town.id()).orElseThrow().met(), "Met");

        // Another town holds the second city: loyalty can reach 100 but it won't join without war.
        var held = cities.get(1);
        UUID other = UUID.randomUUID();
        data.put(dev.primordia.core.civ.rival.CityStanding.fresh(held.id(), other, 0).withLoyalty(100)
                .withHeld(Optional.of(new dev.primordia.core.civ.rival.CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.KINDRED, 0, true, true))));
        dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, held.id(), town.id(), dev.primordia.core.civ.rival.Bar.SWAY, 95, "test");
        dev.primordia.neoforge.civ.rival.RivalCities.addLoyalty(server, held.id(), town.id(), 20, dev.primordia.core.civ.rival.LoyaltySource.FEAST);
        helper.assertTrue(!data.existing(held.id(), town.id()).orElseThrow().holds(), "Held by another town, so it doesn't join");
        data.forgetTown(other);

        // A Feast past 100 wins the near city as Kindred, and it pays tribute each day.
        dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, near.id(), town.id(), dev.primordia.core.civ.rival.Bar.SWAY, 95, "test");
        int got = dev.primordia.neoforge.civ.rival.RivalCities.addLoyalty(server, near.id(), town.id(), 20, dev.primordia.core.civ.rival.LoyaltySource.FEAST);
        var s = data.existing(near.id(), town.id()).orElseThrow();
        helper.assertTrue(got > 0 && s.holds() && s.held().orElseThrow().kind() == dev.primordia.core.civ.rival.HeldKind.KINDRED, "Joined as Kindred");
        long before = TownSavedData.get(server).ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        int purse = dev.primordia.neoforge.money.Money.fund(server, town.id());
        TownSavedData.get(server).tickOnlineDay(town.id());
        dev.primordia.neoforge.civ.rival.RivalCities.newDay(server);
        // The ring's traits are random, and a Merchant city pays more.
        double ways = dev.primordia.core.civ.TownIncome.ways(near.trait() == dev.primordia.core.civ.rival.RivalTrait.MERCHANT, false);
        int due = dev.primordia.core.civ.TownIncome.paid((int) Math.round(ways * dev.primordia.core.civ.TownIncome.city(dev.primordia.core.civ.rival.HeldKind.KINDRED, near.level(), 1, 0)),
                dev.primordia.neoforge.civ.Moods.payWithoutParty(server, town));
        helper.assertTrue(due > 0 && dev.primordia.neoforge.money.Money.fund(server, town.id()) == purse + due, "And money into the fund: " + due);
        long after = TownSavedData.get(server).ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        long expect = dev.primordia.core.civ.rival.CityWays.tribute(dev.primordia.core.civ.rival.RivalCityRules.tribute(
                dev.primordia.core.civ.rival.HeldKind.KINDRED, near.level(), 1, 0), near.trait()).get(dev.primordia.core.sim.Resource.MATERIALS);
        helper.assertTrue(after - before == expect, "Tribute paid: " + (after - before) + " of " + expect);

        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_atlas", timeoutTicks = 200)
    public static void theAtlasShowsRumoursUntilACityIsMet(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Atlas.view(p).isEmpty(), "No town, no Atlas");
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);

        var view = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow();
        helper.assertTrue(view.town().equals("Oakmere") && view.hallX() == town.hall().x() && view.cities().size() == 7, "The town's 7 cities");
        for (int i = 0; i < view.cities().size(); i++) {
            var c = view.cities().get(i);
            var real = data.get(ring.get(i)).orElseThrow(); // the Atlas lists the ring in order
            helper.assertTrue(!c.met() && c.size().isEmpty() && c.card().size() == 1, "Rumoured: a name and a ring only");
            helper.assertTrue(Math.hypot(c.x() - real.x(), c.z() - real.z()) <= c.ring() / 2.0, "The ring holds the city");
        }
        for (var c : view.cities()) helper.assertTrue(Math.hypot(c.x() - view.hallX(), c.z() - view.hallZ()) + c.ring() / 2.0 <= view.radius(), "The map reaches every ring");

        var first = data.get(ring.get(0)).orElseThrow();
        Vec3 home = p.position();
        p.moveTo(first.x() + 0.5, 80, first.z() + 0.5);
        data.put(first.at(first.x(), 79, first.z())); // it stands: nobody is met on bare ground
        dev.primordia.neoforge.civ.rival.RivalCities.meet(p);
        data.put(data.get(first.id()).orElseThrow().at(first.x(), dev.primordia.core.civ.rival.RivalCity.UNPLACED, first.z()));
        p.moveTo(home);
        var met = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow().cities().stream().filter(c -> c.name().equals(first.name())).findFirst().orElseThrow();
        helper.assertTrue(met.met() && met.x() == first.x() && met.z() == first.z() && !met.size().isEmpty(), "Met: its exact spot and size");
        helper.assertTrue(met.loyaltyCap() == 100 && met.bars().equals(dev.primordia.core.civ.rival.Bars.NONE) && met.feeling().get(0).startsWith("Standing: ") && met.progress().size() > 3 && met.card().size() > 6, "And its card");
        helper.assertTrue(met.card().stream().anyMatch(l -> l.startsWith("Food: ")) && met.card().stream().anyMatch(l -> l.startsWith("Garrison: ")),
                "Someone was just there, so the card has its true numbers: " + met.card());
        helper.assertTrue(view.sheet().stream().anyMatch(l -> l.startsWith("Order: ")) && view.sheet().stream().anyMatch(l -> l.startsWith("Garrison: ")), "The town has a sheet of its own: " + view.sheet());
        var routes = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow().routes();
        helper.assertTrue(routes.size() == 1 && routes.get(0).city().equals(first.name()) && !routes.get(0).open()
                && routes.get(0).lines().get(0).startsWith("No route yet"), "The Trade page lists the met city and how to open a route: " + routes);

        data.addNode(town.id(), new dev.primordia.neoforge.civ.rival.RivalCityData.Node(town.hall().dim(), town.hall().x() + 40, town.hall().z(), "farmland"));
        var after = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow();
        helper.assertTrue(after.nodes().size() == 1 && after.nodes().get(0).kind().equals("Farmland"), "Surveyed nodes are marked: " + after.nodes());

        // Borders: the town's own land, and the one city it has met; six rumours give nothing away.
        helper.assertTrue(after.realms().size() == 2 && after.realms().get(0).x() == view.hallX() && after.realms().get(1).x() == first.x()
                && after.realms().get(0).nation() != after.realms().get(1).nation(), "Two nations: " + after.realms());

        // Close by: who leads it and what wins it, but only of a city the town has met.
        var close = dev.primordia.neoforge.civ.rival.AtlasPlaces.view(p, first.x(), first.z()).orElseThrow();
        helper.assertTrue(!close.leader().isBlank() && close.title().contains(" of ") && close.body().isPresent() && close.dress() != 0 && close.steps().size() == 3
                && close.steps().get(0).equals("Open a route at its market") && close.guards().endsWith("guards") && close.goods().startsWith("Sells "), "Its leader stands beside it: " + close);
        // The first look goes round its three places, once, and the way picked is kept.
        for (var l : dev.primordia.core.civ.CivLesson.values()) if (l != dev.primordia.core.civ.CivLesson.CITY) Journals.update(p, j -> j.learn(l.mark()));
        java.util.function.Supplier<dev.primordia.neoforge.network.AtlasPlacePayload> look = () -> dev.primordia.neoforge.civ.rival.AtlasPlaces.view(p, first.x(), first.z()).orElseThrow();
        helper.assertTrue(look.get().walk() && look.get().pick().isEmpty(), "The first look at a city goes round it");
        dev.primordia.neoforge.civ.rival.AtlasPlaces.walked(p);
        dev.primordia.neoforge.civ.rival.AtlasPlaces.pick(p, first.x(), first.z(), "SWAY");
        dev.primordia.neoforge.civ.rival.AtlasPlaces.pick(p, first.x(), first.z(), "nonsense");
        helper.assertTrue(!look.get().walk() && look.get().pick().filter(b -> b == Bar.SWAY).isPresent(), "Only once, and the way picked is kept: " + look.get().pick());
        var rumour = data.get(ring.get(1)).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.rival.AtlasPlaces.view(p, rumour.x(), rumour.z()).isEmpty(), "A rumoured city's true spot tells nothing");
        var sent = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.AtlasPlacePayload.STREAM_CODEC.encode(sent, close);
        var came = dev.primordia.neoforge.network.AtlasPlacePayload.STREAM_CODEC.decode(sent);
        helper.assertTrue(came.leader().equals(close.leader()) && came.body().isPresent() && came.dress() == close.dress() && came.steps().equals(close.steps()) && came.doors().equals(close.doors()) && close.doors().isPresent() && came.walk() == close.walk() && came.pick().equals(close.pick()) && sent.readableBytes() == 0, "It arrives whole");
        data.put(data.standing(first.id(), town.id(), 0).won(new dev.primordia.core.civ.rival.CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 60));
        var won = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow().realms();
        helper.assertTrue(won.size() == 2 && won.get(0).nation() == won.get(1).nation() && won.get(0).colour() == won.get(1).colour(), "A city won joins the town's nation: " + won);

        // Land: what members have seen is painted, it survives a save, and a view with it goes over the network whole.
        helper.assertTrue(dev.primordia.neoforge.civ.rival.AtlasLands.look(p) > 0, "The land round the player is read");
        var seen = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow();
        byte here = seen.land().at(p.getBlockX(), p.getBlockZ());
        helper.assertTrue(dev.primordia.core.civ.rival.AtlasLand.kind(here) != null && !dev.primordia.core.civ.rival.AtlasLand.guess(here), "The ground underfoot is on the map as it is");
        helper.assertTrue(dev.primordia.core.civ.rival.AtlasLand.kind(seen.land().at(view.hallX() + view.radius() - 4, view.hallZ() + view.radius() - 4)) == null, "The far corner is still blank");
        helper.assertTrue(Math.abs(seen.land().high(p.getBlockX(), p.getBlockZ()) - p.getBlockY()) < 40, "And as high as it is: " + seen.land().high(p.getBlockX(), p.getBlockZ()) + " at " + p.getBlockY());
        var lands = dev.primordia.neoforge.civ.rival.AtlasLands.Data.get(server);
        var saved = lands.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        var again = dev.primordia.neoforge.civ.rival.AtlasLands.Data.FACTORY.deserializer().apply(saved.copy(), server.registryAccess()).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        helper.assertTrue(again.equals(saved), "The land comes back from a save");
        var old = saved.copy();
        var plain = old.getCompound("Towns").getCompound(town.id().toString());
        plain.remove("Heights");
        var loaded = dev.primordia.neoforge.civ.rival.AtlasLands.Data.FACTORY.deserializer().apply(old, server.registryAccess()).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess())
                .getCompound("Towns").getCompound(town.id().toString());
        helper.assertTrue(plain.getByteArray("Cells").length > 0 && java.util.Arrays.equals(loaded.getByteArray("Cells"), plain.getByteArray("Cells")), "So does land from before heights were kept");
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.OpenAtlasPayload.STREAM_CODEC.encode(buf, seen);
        var got = dev.primordia.neoforge.network.OpenAtlasPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(got.land().same(seen.land()) && got.realms().equals(seen.realms()) && got.sheet().equals(seen.sheet()) && buf.readableBytes() == 0, "The Atlas arrives whole");

        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Lords, robbers and sieges are on the Atlas when the town can know of them, and a city it hasn't met is not named. */
    @GameTest(template = "floor", batch = "town_atlas_sight", timeoutTicks = 200)
    public static void theAtlasShowsLordsAndSieges(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        var met = data.get(ring.get(0)).orElseThrow();
        var stranger = data.get(ring.get(1)).orElseThrow();
        data.put(data.standing(met.id(), town.id(), 0).metNow());
        int hx = town.hall().x(), hz = town.hall().z();
        java.util.Set<java.util.UUID> both = java.util.Set.of(met.id(), stranger.id());
        try {
            var lord = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, met.id(), hx + 60, hz);
            var other = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, stranger.id(), hx - 60, hz);
            // One goes to a city the town knows, the other to one it doesn't.
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, lord.with(new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.HOME, met.id(), met.x(), met.z(), 0)));
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, other.with(new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.HOME, stranger.id(), stranger.x(), stranger.z(), 0)));
            var sight = dev.primordia.neoforge.civ.war.WorldSight.of(server, town);
            var known = sight.parties().stream().filter(s -> s.x() == hx + 60).findFirst().orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("Nobody seen: " + sight));
            var unknown = sight.parties().stream().filter(s -> s.x() == hx - 60).findFirst().orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No stranger seen: " + sight));
            helper.assertTrue(known.name().contains(met.name()) && known.line().contains(met.name()) && known.troops() > 0 && known.toX() == met.x(), "A lord of a city it has met, and where they go: " + known);
            helper.assertTrue(!unknown.name().contains(stranger.name()) && !unknown.line().contains(stranger.name()) && unknown.troops() > 0, "A stranger's city is not named: " + unknown);
            helper.assertTrue(!known.way() && !unknown.way() && Math.hypot(unknown.toX() - unknown.x(), unknown.toZ() - unknown.z()) <= 25, "Nor is it told where that lies: " + unknown);
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, lord.with(new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.BESIEGE, met.id(), met.x(), met.z(), 0)));
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, other.with(new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.BESIEGE, stranger.id(), stranger.x(), stranger.z(), 0)));
            var ways = dev.primordia.neoforge.civ.war.WorldSight.of(server, town).parties().stream().filter(dev.primordia.neoforge.civ.war.WorldSight.Seen::way).toList();
            helper.assertTrue(ways.size() == 1 && ways.get(0).x() == hx + 60 && ways.get(0).toX() == met.x(), "The way of one who attacks is drawn, if the town knows the place: " + ways);
            // An army that marches on the town is on the map wherever it is.
            data.put(data.get(met.id()).orElseThrow().withRoster(data.get(met.id()).orElseThrow().roster().withArmy(Optional.of(new dev.primordia.core.civ.rival.CityArmy(java.util.UUID.randomUUID(), town.id(), java.util.List.of(), false, hx + 900, hz)))));
            var march = dev.primordia.neoforge.civ.war.WorldSight.of(server, town).parties().stream().filter(s -> s.x() == hx + 900).findFirst().orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No raiders"));
            helper.assertTrue(march.way() && march.toX() == hx && march.name().contains(met.name()) && march.line().contains("Oakmere"), "Raiders on their way: " + march);
            data.put(data.get(met.id()).orElseThrow().withRoster(data.get(met.id()).orElseThrow().roster().withArmy(Optional.empty())));
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, lord.at(hx + 5000, hz));
            helper.assertTrue(dev.primordia.neoforge.civ.war.WorldSight.of(server, town).parties().stream().noneMatch(s -> s.name().equals(known.name())), "Nobody sees that far");

            var plan = java.util.List.of(dev.primordia.core.civ.war.CampWork.TOWER);
            dev.primordia.neoforge.civ.war.LordSieges.forTestsCamp(server, new dev.primordia.neoforge.civ.war.LordSieges.Camp(met.id(), stranger.id(), plan, 1, 0, 0, 0));
            var siege = dev.primordia.neoforge.civ.war.WorldSight.of(server, town).sieges();
            helper.assertTrue(siege.size() == 1 && siege.get(0).x() == met.x() && siege.get(0).line().contains(met.name()) && !siege.get(0).line().contains(stranger.name()), "It hears of the siege, by somebody it hasn't met: " + siege);
            var view = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow();
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            dev.primordia.neoforge.network.OpenAtlasPayload.STREAM_CODEC.encode(buf, view);
            helper.assertTrue(dev.primordia.neoforge.network.OpenAtlasPayload.STREAM_CODEC.decode(buf).war().sight().equals(view.war().sight()) && buf.readableBytes() == 0, "And it all arrives");
            dev.primordia.neoforge.civ.war.LordSieges.forTestsForget(server, both);
            dev.primordia.neoforge.civ.war.LordSieges.forTestsCamp(server, new dev.primordia.neoforge.civ.war.LordSieges.Camp(stranger.id(), met.id(), plan, 1, 0, 0, 0));
            helper.assertTrue(dev.primordia.neoforge.civ.war.WorldSight.of(server, town).sieges().isEmpty(), "Nothing of a siege at a city it hasn't met");
        } finally {
            dev.primordia.neoforge.civ.war.LordSieges.forTestsForget(server, both);
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, both);
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** Whoever is heard at night and not seen is on the Atlas as somebody, and about how many; once in sight they are who they are. */
    @GameTest(template = "floor", batch = "town_atlas_heard", timeoutTicks = 200)
    public static void theAtlasShowsWhoIsOnlyHeard(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var met = data.get(dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0)).orElseThrow();
        data.put(data.standing(met.id(), town.id(), 0).metNow());
        var was = p.position();
        int x = town.hall().x(), z = town.hall().z() + 1_500; // far from the Hall, which sees for itself
        var body = dev.primordia.neoforge.form.Forms.genome(p);
        try {
            p.setPos(x + 0.5, p.getY(), z + 0.5);
            var lord = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, met.id(), x + 55, z);
            java.util.function.Supplier<List<dev.primordia.neoforge.civ.war.WorldSight.Seen>> there = () -> dev.primordia.neoforge.civ.war.WorldSight.of(server, town).parties().stream().filter(s -> Math.abs(s.z() - z) < 3 && Math.abs(s.x() - x) < 60).toList();
            SkillGameTests.atNight(helper.getLevel(), () -> {
                dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID())));
                helper.assertTrue(there.get().isEmpty(), "Without ears nobody knows of them: " + there.get());
                dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(SkillGameTests.with(p, "ears_round")));
                var heard = there.get();
                helper.assertTrue(heard.size() == 1 && heard.get(0).kind() == dev.primordia.neoforge.civ.war.WorldSight.Kind.HEARD && !heard.get(0).name().contains(met.name()) && !heard.get(0).line().contains(met.name())
                        && heard.get(0).line().startsWith("Heard, not seen") && heard.get(0).troops() == 0 && !heard.get(0).way(), "With ears somebody is there: " + heard);
                dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, lord.at(x + 20, z));
                var seen = there.get();
                helper.assertTrue(seen.size() == 1 && seen.get(0).kind() == dev.primordia.neoforge.civ.war.WorldSight.Kind.LORD && seen.get(0).name().contains(met.name()), "And nearer by it is their lord: " + seen);
            });
        } finally {
            dev.primordia.neoforge.form.Forms.set(p, body);
            p.setPos(was);
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, java.util.Set.of(met.id()));
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_trade", timeoutTicks = 200)
    public static void aTradeRouteCarriesCratesByGrade(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        var city = data.get(cityId).orElseThrow();
        // A known board and a neutral trait, so the numbers are the rules' own.
        city = city.withWants(java.util.List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather"), "minecraft:clay_ball", city.wantsDay());
        data.put(new dev.primordia.core.civ.rival.RivalCity(city.id(), city.name(), city.species(), city.colour(), dev.primordia.core.civ.rival.RivalTrait.BUILDER,
                city.dim(), city.x(), city.y(), city.z(), city.ringLevel(), city.level(), city.citizens(), city.buildings(), city.stock(),
                0, -1, city.wants(), city.speciality(), city.wantsDay(), city.lastDay(), city.met()));
        // The ring takes in cities that earlier tests left standing, and a day passed since has stocked their shelves for other wants.
        dev.primordia.neoforge.civ.rival.Markets.forTestsForget(server, cityId);
        var towns = TownSavedData.get(server);
        boolean mercantile = town.style() == dev.primordia.core.civ.TownStyle.MERCANTILE;
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 500, "debug");
        long wealth = dev.primordia.neoforge.money.Money.fund(server, town.id());

        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, cityId, town, "minecraft:wheat").isEmpty(), "No route, no delivery");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, cityId), "The route opens");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == wealth - (mercantile ? 0 : 250), "For 250 credits, free if Mercantile");
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, cityId), "Once");
        var book = dev.primordia.neoforge.civ.rival.TradeRoutes.book(server, data.get(cityId).orElseThrow(), town);
        helper.assertTrue(book.get(0).startsWith("Route: ") && book.stream().anyMatch(l -> l.startsWith("Deliver: "))
                && book.stream().anyMatch(l -> l.startsWith("Contracts kept: ")), "The Atlas's Trade page keeps the route's details: " + book);

        int purse = dev.primordia.neoforge.money.Money.fund(server, town.id()), standing = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, data.get(cityId).orElseThrow(), town);
        var d = dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, cityId, town, "minecraft:wheat").orElseThrow();
        helper.assertTrue(d.paid() > 0 && dev.primordia.neoforge.money.Money.fund(server, town.id()) == purse + d.paid(), "The city pays the town's fund for it: " + d.paid());
        helper.assertTrue(d.worth().band() == dev.primordia.core.civ.rival.PriceBand.SHORT && d.loyaltyGained() == Math.round(dev.primordia.core.civ.rival.TradeRace.hundredths(9, 1, standing) / 100f), "A wanted crate by Spore's sum, got " + d.loyaltyGained());
        int perDay = dev.primordia.neoforge.civ.rival.TradeRoutes.grade(server, cityId, town).perDay;
        for (int k = 1; k < perDay; k++) dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, cityId, town, "minecraft:string");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, cityId, town, "minecraft:wheat").isEmpty(), "The day's deliveries are used up");

        // A ride on road raises the grade; a crew from the Market carries the next day's crates.
        dev.primordia.neoforge.civ.rival.TradeRoutes.arriveForTest(p, town, cityId, 100, 95, 0);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.grade(server, cityId, town) == dev.primordia.core.civ.rival.TradeRoute.Grade.ROAD, "A road now");
        towns.tickOnlineDay(town.id());
        var plot = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 1, 0);
        towns.addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, plot, UUID.randomUUID(), true));
        BlockPos origin = dev.primordia.neoforge.civ.TownBuildings.origin(new BlockPos(town.hall().x(), town.hall().y(), town.hall().z()), plot, town.hall().y());
        helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(origin.above());
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        chest.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SAND, 20));
        int before = data.standing(cityId, town.id(), towns.onlineDays(town.id())).footing();
        int made = dev.primordia.neoforge.civ.rival.TradeRoutes.crews(server, town);
        int after = data.standing(cityId, town.id(), towns.onlineDays(town.id())).footing();
        helper.assertTrue(made == 2, "Two crates on a road: " + made);
        helper.assertTrue(chest.getItem(1).getCount() == 4 && chest.getItem(0).getCount() == 48, "The wanted sand first, then cobblestone");
        // Sand (wanted) is worth 9 and cobblestone 6, whatever the city's ways, and a little more as it thinks better of the town.
        int sum = Math.round(dev.primordia.core.civ.rival.TradeRace.hundredths(15, 1, dev.primordia.neoforge.civ.rival.RivalCities.relation(server, data.get(cityId).orElseThrow(), town)) / 100f);
        helper.assertTrue(Math.abs(after - before - sum) <= 2, "Two crates count as what they are worth: " + (after - before));
        helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.AIR.defaultBlockState());

        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A saved tribe's offers wait at the Town Hall: a gift goes to the stores, a champion joins the citizens. */
    @GameTest(template = "floor", batch = "town_offers", timeoutTicks = 200)
    public static void aSavedTribesOffersAreAnsweredAtTheHall(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        var hallBe = hall(helper, p);
        Town a = Towns.found(p, hallBe, "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        try {
            var rivals = dev.primordia.neoforge.tribe.RivalSavedData.get(server).all().stream().filter(r -> r.tribe().equals(a.id())).toList();
            var from = rivals.isEmpty() ? dev.primordia.neoforge.tribe.Rivals.appearAll(server, TribeSavedData.get(server).get(a.id()).orElseThrow()).get(0) : rivals.get(0);
            var M = dev.primordia.core.sim.Resource.MATERIALS;
            var gift = dev.primordia.neoforge.tribe.TribeOffers.forTestsSend(server, a, from, 1, 0.0);
            helper.assertTrue(gift.kind() == dev.primordia.core.tribe.TribeThanks.Kind.MATERIALS && gift.amount() == 24, "One save: a gift of materials: " + gift);
            var view = dev.primordia.neoforge.tribe.TribeOffers.view(p, hallBe.getBlockPos()).orElseThrow();
            helper.assertTrue(view.offers().size() == 1 && view.refusal().isEmpty() && view.offers().get(0).blocked().isEmpty(), "The leader can answer it");
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            dev.primordia.neoforge.network.OpenOffersPayload.STREAM_CODEC.encode(buf, view);
            helper.assertTrue(dev.primordia.neoforge.network.OpenOffersPayload.STREAM_CODEC.decode(buf).equals(view), "The offers survive the network");
            // The Hall's action carries an id, which is longer than a town's name may be.
            var act = new dev.primordia.neoforge.network.TownHallActionPayload(hallBe.getBlockPos(), dev.primordia.neoforge.network.TownHallActionPayload.OFFER_ACCEPT, gift.id().toString());
            var abuf = io.netty.buffer.Unpooled.buffer();
            dev.primordia.neoforge.network.TownHallActionPayload.STREAM_CODEC.encode(abuf, act);
            helper.assertTrue(dev.primordia.neoforge.network.TownHallActionPayload.STREAM_CODEC.decode(abuf).equals(act), "An offer's id fits the Hall's action");

            ServerPlayer stranger = TestPlayers.mock(helper);
            helper.assertFalse(dev.primordia.neoforge.tribe.TribeOffers.accept(stranger, gift.id()), "Nobody outside the town answers it");
            long before = towns.ledger(a.id()).amount(M);
            p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
            Towns.action(p, hallBe.getBlockPos(), act.action(), act.text());
            helper.assertTrue(towns.ledger(a.id()).amount(M) == before + 24 && dev.primordia.neoforge.tribe.TribeOffers.waiting(server, a.id()) == 0,
                    "Accepted: the materials are in the stores");

            var sent = dev.primordia.neoforge.tribe.TribeOffers.forTestsSend(server, a, from, 2, 0.0);
            helper.assertTrue(sent.kind() == dev.primordia.core.tribe.TribeThanks.Kind.CHAMPION, "Two saves: it may send a champion");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeOffers.decline(p, sent.id()) && dev.primordia.neoforge.tribe.TribeOffers.waiting(server, a.id()) == 0,
                    "Declined with thanks");
            var champ = dev.primordia.neoforge.tribe.TribeOffers.forTestsSend(server, a, from, 2, 0.0);
            int pop = TribeSavedData.get(server).get(a.id()).orElseThrow().population();
            String blocked = dev.primordia.neoforge.tribe.TribeOffers.view(p, hallBe.getBlockPos()).orElseThrow().offers().get(0).blocked();
            helper.assertTrue(blocked.isEmpty(), "The champion can come: " + blocked);
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeOffers.accept(p, champ.id()), "The champion is accepted");
            var after = TribeSavedData.get(server).get(a.id()).orElseThrow();
            helper.assertTrue(after.population() == pop + 1, "It joins the citizens: " + after.population());
            var saved = dev.primordia.neoforge.tribe.TribeOffers.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess());
            var back = dev.primordia.neoforge.tribe.TribeOffers.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
            helper.assertTrue(back.saves(from.id()) == 2, "What it remembers is saved");
        } finally {
            dev.primordia.neoforge.tribe.TribeOffers.forTestsForget(server, a);
            dev.primordia.neoforge.tribe.RivalSavedData.get(server).forgetTribe(a.id()); // before any camp is built on the test grid
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A wellspring: a Claim Post takes a free one without a survey; a city's is guarded, and beating the guards frees it. */
    @GameTest(template = "floor", batch = "town_wellspring", timeoutTicks = 200)
    public static void aWellspringIsTakenByAPostAndFreedFromACityByForce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        String dim = helper.getLevel().dimension().location().toString();
        BlockPos at = p.blockPosition();
        var site = dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsAdd(server, dim, at.getX(), at.getZ(), dev.primordia.core.civ.Wellsprings.Kind.GOLD);
        try {
            var city = dev.primordia.neoforge.civ.rival.RivalCityData.get(server)
                    .get(dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, a).get(0)).orElseThrow();
            // A city holds it: no post goes there, and its guards stand when a town's member is near.
            dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsPut(server, site.eyedBy(city.id(), 0).heldByCity(0));
            helper.assertTrue(dev.primordia.neoforge.civ.ClaimPosts.place(p, helper.getLevel(), at.offset(3, 0, 0)).isEmpty(), "A city's wellspring takes no post");
            var saved = dev.primordia.neoforge.civ.rival.WellspringWorld.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess());
            var back = dev.primordia.neoforge.civ.rival.WellspringWorld.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
            helper.assertTrue(back.all().stream().anyMatch(s -> s.id().equals(site.id()) && s.state() == dev.primordia.core.civ.Wellsprings.State.CITY
                    && city.id().equals(s.who())), "It saves with its holder");
            int before = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, a);
            dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsStep(server, site.id());
            var guards = dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsGuards(site.id());
            helper.assertTrue(guards.size() == dev.primordia.core.civ.Wellsprings.GUARDS, "Its guards stand: " + guards.size());
            for (var g : java.util.List.copyOf(guards)) g.kill();
            dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsStep(server, site.id());
            var freed = dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsGet(server, site.id()).orElseThrow();
            helper.assertTrue(freed.state() == dev.primordia.core.civ.Wellsprings.State.FREE && !freed.openTo(city.id(), dev.primordia.neoforge.clock.WorldClock.day(server)),
                    "Beaten: free, and the city stays away");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, a) < before, "The city remembers");

            // Free: the town's post takes it, as the wellspring's kind, and it pays up to the rich yield.
            var post = dev.primordia.neoforge.civ.ClaimPosts.place(p, helper.getLevel(), at.offset(3, 0, 0)).orElseThrow();
            var ours = dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsGet(server, site.id()).orElseThrow();
            helper.assertTrue(ours.state() == dev.primordia.core.civ.Wellsprings.State.TOWN && a.id().equals(ours.who()) && post.id().equals(ours.post())
                    && post.kind() == dev.primordia.core.civ.ClaimNodes.Kind.CROSSING, "The post holds the wellspring");
            // It fills its store at dawn and pays nothing by itself, unless the server has that turned off.
            dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsPut(server, ours.withStore(10));
            long wealth = dev.primordia.neoforge.money.Money.fund(server, a.id());
            dev.primordia.neoforge.civ.rival.WellspringWorld.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, a.id()) == wealth && dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsGet(server, site.id()).orElseThrow().store()
                    == dev.primordia.core.civ.WellspringRules.refilled(10), "Its store fills, and it pays nothing until someone fetches it");
            try {
                dev.primordia.neoforge.PrimordiaConfig.WELLSPRING_STORES.set(false);
                dev.primordia.neoforge.civ.rival.WellspringWorld.newDay(server);
                helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, a.id()) == wealth + dev.primordia.core.civ.rival.RivalCityRules.worth(dev.primordia.core.civ.Wellsprings.bonus(
                        dev.primordia.core.civ.ClaimNodes.dailyYield(post.kind(), 0))), "With stores off it pays the bonus over the post's own yield");
            } finally {
                dev.primordia.neoforge.PrimordiaConfig.WELLSPRING_STORES.set(true);
            }
            var view = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow();
            helper.assertTrue(view.springs().stream().anyMatch(s -> s.state().equals("yours") && s.x() == site.x()), "The Atlas shows it as yours");
            towns.removePost(a.id(), post.id());
            dev.primordia.neoforge.civ.rival.WellspringWorld.postRemoved(server, post.id());
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsGet(server, site.id()).orElseThrow().state()
                    == dev.primordia.core.civ.Wellsprings.State.FREE, "The post gone, it is free again");
        } finally {
            dev.primordia.neoforge.civ.rival.WellspringWorld.forTestsForget(server, site.id());
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Earthworks pave a route's line at dawn, deck a stream on the way, and the finished road counts as a Road. */
    @GameTest(template = "floor", batch = "town_roads", timeoutTicks = 200)
    public static void earthworksPaveTheRouteLineAndDeckAStream(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        var cities = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        cities.put(withTrait(cities.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER));
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 500, "debug");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, cityId), "The route opens");
        // A strip of grass with a stream across it, and the route's line along it.
        for (int x = 0; x < 7; x++) for (int z = 1; z < 6; z++) {
            helper.setBlock(new BlockPos(x, 0, z), x == 3 ? Blocks.WATER : Blocks.GRASS_BLOCK);
            for (int y = 1; y < 12; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        helper.setBlock(new BlockPos(5, 1, 3), Blocks.SHORT_GRASS);
        BlockPos a = helper.absolutePos(new BlockPos(0, 0, 3));
        var line = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(a.getX(), a.getZ()),
                new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 3, a.getZ()), new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 6, a.getZ())));
        var road = dev.primordia.neoforge.civ.road.Roads.lay(server, helper.getLevel(), town.id(), cityId, line);
        helper.assertTrue(road.length() == 7 && road.plan().reach() == 7, "Surveyed: 7 columns, a stream the crew can deck: " + road.plan());
        towns.putLedger(town.id(), towns.ledger(town.id()).receive(dev.primordia.core.sim.Resource.MATERIALS, 10));
        dev.primordia.neoforge.civ.road.Roads.forTestsCrew = 1;
        try {
            long had = towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
            dev.primordia.neoforge.civ.road.Roads.dawn(server, town);
            long spent = had - towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
            helper.assertTrue(road.progress() == 7 && spent == 4, "One citizen paves it at dawn for 4 materials: " + road.progress() + ", " + spent + " " + road.plan());
            dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, helper.getLevel(), town, road, 100);
            helper.assertBlockPresent(Blocks.DIRT_PATH, new BlockPos(1, 0, 3));
            helper.assertBlockPresent(Blocks.DIRT_PATH, new BlockPos(5, 0, 2));
            helper.assertBlockPresent(Blocks.DIRT_PATH, new BlockPos(6, 0, 4));
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(3, 0, 3));
            helper.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(3, 0, 1));
            helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, 1, 3));
            helper.assertTrue(road.finished() && dev.primordia.neoforge.civ.rival.TradeRoutes.grade(server, cityId, town)
                    == dev.primordia.core.civ.rival.TradeRoute.Grade.ROAD, "Paved end to end: the route is a Road");
            helper.assertTrue(dev.primordia.neoforge.civ.road.Roads.ledgerLine(server, town).orElse("").contains("is paved"), "The ledger says so");
            var view = dev.primordia.neoforge.civ.rival.Atlas.view(p).orElseThrow();
            helper.assertTrue(view.roads().size() == 1 && view.roads().get(0).paved() == view.roads().get(0).xs().size(), "The Atlas draws it paved");
        } finally {
            dev.primordia.neoforge.civ.road.Roads.forTestsCrew = -1;
        }
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 0; y < 12; y++) helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : Blocks.AIR);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** 0.39.0 playtest: a road off a hill ended in the air. Its old bridge is taken down and laid again to the ground. */
    @GameTest(template = "floor", batch = "town_road_bridge", timeoutTicks = 200)
    public static void aBridgeThatEndedInTheAirIsBroughtDown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Trestleby").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        BlockPos o = new BlockPos(town.hall().x() + 400, 100, town.hall().z());
        for (int cx = o.getX() - 8 >> 4; cx <= o.getX() + 68 >> 4; cx++) for (int cz = o.getZ() - 8 >> 4; cz <= o.getZ() + 8 >> 4; cz++) level.getChunk(cx, cz);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> had = new java.util.HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(o.offset(-6, -1, -7), o.offset(66, 20, 7))) {
            had.put(at.immutable(), level.getBlockState(at));
            int top = at.getX() - o.getX() < 10 ? 112 : 100;
            level.setBlock(at, (at.getY() > top ? Blocks.AIR : at.getY() == top ? Blocks.GRASS_BLOCK : Blocks.STONE).defaultBlockState(), 2);
        }
        try {
            var line = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(o.getX(), o.getZ()),
                    new dev.primordia.core.civ.road.RouteLine.Point(o.getX() + 30, o.getZ()), new dev.primordia.core.civ.road.RouteLine.Point(o.getX() + 59, o.getZ())));
            var road = dev.primordia.neoforge.civ.road.Roads.lay(server, level, town.id(), UUID.randomUUID(), line);
            // As it was laid: three planks wide between fences, level to its end, in the air.
            for (int x = 10; x < 60; x++) for (int z = -2; z <= 2; z++) {
                level.setBlock(o.offset(x, 11, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
                if (Math.abs(z) == 2) level.setBlock(o.offset(x, 12, z), Blocks.SPRUCE_FENCE.defaultBlockState(), 2);
                if (z == 0 && x % 8 == 0) for (int y = 1; y < 11; y++) level.setBlock(o.offset(x, y, z), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
            }
            dev.primordia.neoforge.civ.road.RoadLayer.forTestsFromBefore(road, 10);
            for (int i = 0; i < 4; i++) dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, road, 100);
            for (int x = 20; x < 60; x++) for (int z = -2; z <= 2; z++) for (int y = 11; y <= 12; y++)
                helper.assertTrue(level.getBlockState(o.offset(x, y, z)).isAir(), "The old deck and rails are gone: " + x + " " + y + " " + z + " " + level.getBlockState(o.offset(x, y, z)));
            int last = 112;
            for (int x = 1; x < 60; x++) {
                int y = 0;
                for (int yy = 114; yy >= 100 && y == 0; yy--) if (level.getBlockState(new BlockPos(o.getX() + x, yy, o.getZ())).isSolidRender(level, o)
                        || level.getBlockState(new BlockPos(o.getX() + x, yy, o.getZ())).is(Blocks.DIRT_PATH)) y = yy;
                helper.assertTrue(y > 0 && last - y <= 1 && last - y >= 0, "Down a step at a time: " + last + " to " + y + " at " + x);
                last = y;
            }
            helper.assertTrue(last == 100, "And it ends on the ground: " + last);
            // Wide enough for any vehicle: nothing stands on its seven columns, and a railing does beside them.
            for (int x = 12; x < 28; x++) {
                int y = 0;
                for (int yy = 112; yy >= 100 && y == 0; yy--) if (level.getBlockState(new BlockPos(o.getX() + x, yy, o.getZ())).isSolidRender(level, o)) y = yy;
                for (int z = -3; z <= 3; z++) helper.assertTrue(!level.getBlockState(new BlockPos(o.getX() + x, y, o.getZ() + z)).isAir()
                        && level.getBlockState(new BlockPos(o.getX() + x, y + 2, o.getZ() + z)).isAir(), "Clear across at " + x + " " + z);
                for (int z : new int[]{-4, 4}) helper.assertTrue(!level.getBlockState(new BlockPos(o.getX() + x, y + 1, o.getZ() + z)).isAir(), "A railing at " + x + " " + z);
            }
        } finally {
            had.forEach((at, s) -> level.setBlock(at, s, 2));
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** 0.39.0 playtest: a bridge's supports went all the way down a ravine. They hold on to its walls now, and the old ones are gone. */
    @GameTest(template = "floor", batch = "town_ravine", timeoutTicks = 200)
    public static void aRavineBridgeIsBracedFromItsWalls(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Gorgeby").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        BlockPos o = new BlockPos(town.hall().x() + 400, 100, town.hall().z());
        for (int cx = o.getX() - 8 >> 4; cx <= o.getX() + 48 >> 4; cx++) for (int cz = o.getZ() - 8 >> 4; cz <= o.getZ() + 8 >> 4; cz++) level.getChunk(cx, cz);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> had = new java.util.HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(o.offset(-6, -1, -7), o.offset(46, 32, 7))) {
            had.put(at.immutable(), level.getBlockState(at));
            int x = at.getX() - o.getX(), top = x < 10 || x > 27 ? 125 : 100;
            level.setBlock(at, (at.getY() > top ? Blocks.AIR : at.getY() == top ? Blocks.GRASS_BLOCK : Blocks.STONE).defaultBlockState(), 2);
        }
        try {
            var line = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(o.getX(), o.getZ()),
                    new dev.primordia.core.civ.road.RouteLine.Point(o.getX() + 20, o.getZ()), new dev.primordia.core.civ.road.RouteLine.Point(o.getX() + 39, o.getZ())));
            var road = dev.primordia.neoforge.civ.road.Roads.lay(server, level, town.id(), UUID.randomUUID(), line);
            // As it was laid: narrow, with piers to the bottom.
            for (int x = 10; x < 28; x++) for (int z = -2; z <= 2; z++) {
                level.setBlock(o.offset(x, 24, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
                if (Math.abs(z) == 2) level.setBlock(o.offset(x, 25, z), Blocks.SPRUCE_FENCE.defaultBlockState(), 2);
                if (z == 0 && x % 8 == 0) for (int y = 1; y < 24; y++) level.setBlock(o.offset(x, y, z), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
            }
            dev.primordia.neoforge.civ.road.RoadLayer.forTestsFromBefore(road, 10);
            for (int i = 0; i < 4; i++) dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, road, 100);
            for (int x = 10; x < 28; x++) {
                helper.assertTrue(!level.getBlockState(o.offset(x, 24, 3)).isAir() && !level.getBlockState(o.offset(x, 24, -3)).isAir(), "A wide deck over the ravine at " + x);
                for (int z = -6; z <= 6; z++) for (int y = 1; y < 15; y++)
                    helper.assertTrue(level.getBlockState(o.offset(x, y, z)).isAir(), "Nothing goes down to the bottom: " + x + " " + y + " " + z + " " + level.getBlockState(o.offset(x, y, z)));
            }
            for (int x : new int[]{10, 27}) for (int z : new int[]{-3, 3})
                helper.assertTrue(level.getBlockState(o.offset(x, 17, z)).is(net.minecraft.tags.BlockTags.LOGS), "A brace springs from the wall at " + x + " " + z);
            // Griefing it gives nothing, whatever way it goes, and the crew puts it all back the next day.
            var item = net.minecraft.world.entity.item.ItemEntity.class;
            var box = new net.minecraft.world.phys.AABB(o).inflate(60, 40, 20);
            var silk = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_AXE);
            silk.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH), 1);
            java.util.function.Consumer<BlockPos> broken = at -> {
                var state = level.getBlockState(at);
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                net.minecraft.world.level.block.Block.dropResources(state, level, at, null, p, silk);
            };
            java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> stood = new java.util.HashMap<>();
            for (BlockPos at : BlockPos.betweenClosed(o.offset(10, 15, -6), o.offset(27, 28, 6))) if (!level.getBlockState(at).isAir()) stood.put(at.immutable(), level.getBlockState(at));
            helper.assertTrue(stood.values().stream().anyMatch(s -> s.is(Blocks.LANTERN)), "It has lanterns");
            for (int x = 10; x < 18; x++) for (int z = -6; z <= 6; z++) for (int y = 15; y <= 28; y++) if (!level.getBlockState(o.offset(x, y, z)).isAir()) broken.accept(o.offset(x, y, z));
            level.explode(null, o.getX() + 23.5, o.getY() + 26, o.getZ() + 0.5, 6, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
            helper.assertTrue(level.getBlockState(o.offset(23, 24, 0)).isAir(), "Blown up");
            helper.assertTrue(level.getEntitiesOfClass(item, box).isEmpty(), "A broken bridge gives nothing: " + level.getEntitiesOfClass(item, box).stream().map(i -> i.getItem().toString()).toList());
            dev.primordia.neoforge.civ.road.RoadLayer.forTestsNextDay(road);
            dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, Optional.empty(), road, 100);
            stood.forEach((at, s) -> helper.assertTrue(level.getBlockState(at).is(s.getBlock()), "Put back at " + at.subtract(o) + ": " + s + ", not " + level.getBlockState(at)));
            broken.accept(o.offset(12, 24, 0));
            helper.assertTrue(level.getEntitiesOfClass(item, box).isEmpty(), "Nor does what was put back");
            // A plank a player puts in the hole is theirs, and comes back to them.
            BlockPos hole = o.offset(12, 24, 0);
            var snap = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, hole);
            level.setBlock(hole, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            net.neoforged.neoforge.event.EventHooks.onBlockPlace(p, snap, net.minecraft.core.Direction.UP);
            broken.accept(hole);
            var theirs = level.getEntitiesOfClass(item, box);
            helper.assertTrue(theirs.size() == 1 && theirs.get(0).getItem().is(net.minecraft.world.item.Items.OAK_PLANKS), "A player's own plank drops: " + theirs);
            theirs.forEach(net.minecraft.world.entity.Entity::discard);
        } finally {
            had.forEach((at, s) -> level.setBlock(at, s, 2));
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Nor is there a way round it: a piston, a post knocked from under a lantern, or gravel that falls. A player's own block beside them drops. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void aCrewsBlockGivesNothingHoweverItGoes(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos piston = new BlockPos(1, 2, 1), post = new BlockPos(5, 2, 1), gravel = new BlockPos(5, 5, 4);
        java.util.function.BiConsumer<BlockPos, net.minecraft.world.level.block.state.BlockState> crew = (at, s) -> {
            level.setBlock(helper.absolutePos(at), s, 2);
            dev.primordia.neoforge.civ.road.CrewWork.forTestsMark(level, helper.absolutePos(at));
        };
        // Pushed along by a piston: a crew's plank, with a player's behind it, which ends up where the crew's was.
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(net.minecraft.world.level.block.piston.PistonBaseBlock.FACING, net.minecraft.core.Direction.EAST));
        helper.setBlock(piston.east(), Blocks.BIRCH_PLANKS);
        crew.accept(piston.east(2), Blocks.SPRUCE_PLANKS.defaultBlockState());
        helper.setBlock(piston.west(), Blocks.REDSTONE_BLOCK);
        crew.accept(post, Blocks.SPRUCE_FENCE.defaultBlockState());
        crew.accept(post.above(), Blocks.LANTERN.defaultBlockState());
        crew.accept(gravel, Blocks.GRAVEL.defaultBlockState());
        level.scheduleTick(helper.absolutePos(gravel), Blocks.GRAVEL, 1);
        helper.startSequence().thenIdle(30).thenExecute(() -> {
            helper.assertBlockPresent(Blocks.SPRUCE_PLANKS, piston.east(3));
            helper.assertBlockPresent(Blocks.GRAVEL, new BlockPos(gravel.getX(), 2, gravel.getZ()));
            for (BlockPos at : new BlockPos[]{piston.east(3), post, new BlockPos(gravel.getX(), 2, gravel.getZ())}) level.destroyBlock(helper.absolutePos(at), true);
        }).thenIdle(5).thenExecute(() -> {
            helper.assertBlockNotPresent(Blocks.LANTERN, post.above());
            helper.assertEntityNotPresent(net.minecraft.world.entity.EntityType.ITEM);
            level.destroyBlock(helper.absolutePos(piston.east(2)), true);
        }).thenIdle(2).thenExecute(() -> helper.assertItemEntityPresent(net.minecraft.world.item.Items.BIRCH_PLANKS, piston.east(2), 3)).thenSucceed();
    }

    /**
     * A Shaper's Hall's order: paid once, one a day, worked by the crew at dawn, on the town's own bare ground alone. What
     * is built, a street and a neighbour's land stay. With the Hall, a road's tunnel can be paid for, and gets its frames.
     */
    @GameTest(template = "floor", batch = "town_shaper", timeoutTicks = 200)
    public static void shapersHallShapesTheTownsOwnGround(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Moundham").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var towns = TownSavedData.get(server);
        var materials = dev.primordia.core.sim.Resource.MATERIALS;
        towns.putLedger(town.id(), towns.ledger(town.id()).receive(materials, 300));
        // Beyond the town's streets, still on its land: grass on stone, a mound, a plank on the grass and a gravel road.
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, town.id());
        int off = dev.primordia.core.civ.CityPlan.edge(dev.primordia.core.civ.CitySize.VILLAGE.rings) + 4;
        BlockPos o = new BlockPos(hall.getX() + off, 100, hall.getZ() + 2);
        BlockPos from = o.offset(-2, 0, -2), to = o.offset(9, 0, 9);
        for (int cx = from.getX() - 24 >> 4; cx <= to.getX() + 24 >> 4; cx++) for (int cz = from.getZ() - 24 >> 4; cz <= to.getZ() + 24 >> 4; cz++) level.getChunk(cx, cz);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> had = new java.util.HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(from.below(12), to.above(8))) {
            had.put(at.immutable(), level.getBlockState(at));
            level.setBlock(at, at.getY() > 100 ? Blocks.AIR.defaultBlockState() : at.getY() == 100 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
        }
        try {
            for (int x = 2; x <= 3; x++) for (int z = 2; z <= 3; z++) {
                level.setBlock(o.offset(x, 0, z), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(o.offset(x, 1, z), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(o.offset(x, 2, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            }
            level.setBlock(o.offset(5, 1, 5), Blocks.OAK_PLANKS.defaultBlockState(), 2);
            p.moveTo(o.getX() + 0.5, 103, o.getZ() - 1.5);
            for (int[] c : new int[][]{{0, 0}, {5, 5}, {0, 5}, {5, 0}}) helper.assertTrue(dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), o.offset(c[0], 0, c[1]))
                    .filter(land::equals).isPresent(), "The site is the town's own land");
            var flat = dev.primordia.core.civ.road.ShapeRules.Choice.FIRST;
            dev.primordia.neoforge.civ.road.Shaping.forTestsMark(p, o, o.offset(5, 0, 5), flat);
            helper.assertFalse(dev.primordia.neoforge.civ.road.Shaping.forTestsOrder(p), "No order without a Shaper's Hall");
            towns.addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.SHAPER,
                    new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_WEST, 1, 0), UUID.randomUUID(), true));
            dev.primordia.neoforge.civ.road.Shaping.forTestsMark(p, o, o.offset(5, 0, 5), flat);
            long stock = towns.ledger(town.id()).amount(materials);
            helper.assertTrue(dev.primordia.neoforge.civ.road.Shaping.forTestsOrder(p), "Ordered");
            helper.assertTrue(stock - towns.ledger(town.id()).amount(materials) == 1, "Eight blocks of mound for one material: " + (stock - towns.ledger(town.id()).amount(materials)));
            dev.primordia.neoforge.civ.road.Shaping.forTestsWork(server, town.id());
            helper.assertTrue(level.getBlockState(o.offset(2, 2, 2)).is(Blocks.GRASS_BLOCK), "Nothing moves before dawn");
            dev.primordia.neoforge.civ.road.Roads.forTestsCrew = 1;
            dev.primordia.neoforge.civ.road.Roads.dawn(server, town);
            dev.primordia.neoforge.civ.road.Shaping.forTestsWork(server, town.id());
            for (int x = 2; x <= 3; x++) for (int z = 2; z <= 3; z++)
                helper.assertTrue(level.getBlockState(o.offset(x, 0, z)).is(Blocks.GRASS_BLOCK) && level.getBlockState(o.offset(x, 1, z)).isAir(), "The mound is gone and its grass kept");
            helper.assertTrue(level.getBlockState(o.offset(5, 1, 5)).is(Blocks.OAK_PLANKS), "What was built stays");
            helper.assertTrue(dev.primordia.neoforge.civ.road.Shaping.forTestsProgress(server, town.id()).isEmpty(), "The order is done");

            var up = dev.primordia.core.civ.road.ShapeRules.Choice.of(3); // Raise by 2
            dev.primordia.neoforge.civ.road.Shaping.forTestsMark(p, o, o.offset(5, 0, 5), up);
            helper.assertFalse(dev.primordia.neoforge.civ.road.Shaping.forTestsOrder(p), "One order a day");
            dev.primordia.neoforge.civ.road.Shaping.forTestsNextDay(server, town.id());
            helper.assertTrue(dev.primordia.neoforge.civ.road.Shaping.forTestsOrder(p), "The next day it takes another");
            int columns = dev.primordia.neoforge.civ.road.Shaping.forTestsProgress(server, town.id()).orElseThrow()[1];
            helper.assertTrue(columns == 35, "All but the column with the plank: " + columns);
            level.setBlock(o.offset(1, 1, 1), Blocks.TORCH.defaultBlockState(), 2); // put there since the order
            dev.primordia.neoforge.civ.road.Roads.dawn(server, town);
            dev.primordia.neoforge.civ.road.Shaping.forTestsWork(server, town.id());
            helper.assertTrue(level.getBlockState(o.offset(0, 2, 0)).is(Blocks.GRASS_BLOCK) && level.getBlockState(o.offset(0, 1, 0)).is(Blocks.STONE), "Raised two on stone");
            helper.assertTrue(level.getBlockState(o.offset(1, 1, 1)).is(Blocks.TORCH), "What was put there since stays");
            helper.assertTrue(level.getBlockState(o.offset(5, 0, 5)).is(Blocks.GRASS_BLOCK), "And so does the ground under the plank");
            helper.assertTrue(level.getBlockState(o.offset(6, 1, 3)).isAir(), "Nothing past the corners");

            // The town's own square is never shaped, whatever it is made of, nor is anybody else's land.
            dev.primordia.neoforge.civ.road.Shaping.forTestsNextDay(server, town.id());
            stock = towns.ledger(town.id()).amount(materials);
            dev.primordia.neoforge.civ.road.Shaping.forTestsMark(p, hall.offset(2, 0, 2), hall.offset(3, 0, 3), up);
            helper.assertFalse(dev.primordia.neoforge.civ.road.Shaping.forTestsOrder(p), "Not the square");
            var other = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, UUID.randomUUID());
            var chunk = dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), o.offset(2, 0, 2));
            helper.assertTrue(dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), o.offset(2, 0, 2)).filter(land::equals).isPresent(), "The town holds that chunk");
            dev.primordia.neoforge.claim.Claims.unclaim(server, chunk, land);
            dev.primordia.neoforge.claim.Claims.claim(server, chunk, other, 10, null);
            try {
                dev.primordia.neoforge.civ.road.Shaping.forTestsMark(p, o.offset(2, 0, 2), o.offset(2, 0, 2), up);
                helper.assertFalse(dev.primordia.neoforge.civ.road.Shaping.forTestsOrder(p), "Not another town's land");
            } finally {
                dev.primordia.neoforge.claim.Claims.unclaim(server, chunk, other);
                dev.primordia.neoforge.claim.Claims.claim(server, chunk, land, 99, null);
            }
            helper.assertTrue(towns.ledger(town.id()).amount(materials) == stock, "A refused order costs nothing");
        } finally {
            dev.primordia.neoforge.civ.road.Roads.forTestsCrew = -1;
            had.forEach((at, s) -> level.setBlock(at, s, 2));
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A hill too big to cut stops a road until the town has a Shaper's Hall; the tunnel is paid at the marker and framed. */
    @GameTest(template = "floor", batch = "town_tunnel", timeoutTicks = 200)
    public static void shapersHallPaysForATunnel(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Delve").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        var materials = dev.primordia.core.sim.Resource.MATERIALS;
        towns.putLedger(town.id(), towns.ledger(town.id()).receive(materials, 300));
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        // Grass, and from x = 2 a hill twelve high.
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 0; y < 16; y++)
            helper.setBlock(new BlockPos(x, y, z), x < 2 ? y == 0 ? Blocks.GRASS_BLOCK : Blocks.AIR : y < 12 ? Blocks.STONE : y == 12 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        BlockPos a = helper.absolutePos(new BlockPos(0, 0, 3));
        var line = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(a.getX(), a.getZ()),
                new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 3, a.getZ()), new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 6, a.getZ())));
        try {
            var road = dev.primordia.neoforge.civ.road.Roads.lay(server, helper.getLevel(), town.id(), cityId, line);
            var stop = road.plan().stop().orElseThrow();
            helper.assertTrue(stop.kind() == dev.primordia.core.civ.road.RoadRules.StopKind.TUNNEL && stop.length() == 5, "A hill too big to cut: " + stop);
            dev.primordia.neoforge.civ.road.RoadLayer.forTestsPaved(road, road.plan().reach());
            dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, helper.getLevel(), town, road, 100);
            BlockPos marker = dev.primordia.neoforge.civ.road.Roads.forTestsMarker(road).orElseThrow();
            long stock = towns.ledger(town.id()).amount(materials);
            dev.primordia.neoforge.civ.road.Roads.forTestsMarkerUsed(p, marker);
            helper.assertTrue(towns.ledger(town.id()).amount(materials) == stock && road.plan().stop().isPresent(), "No tunnel without a Shaper's Hall");
            towns.addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.SHAPER,
                    new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_WEST, 1, 0), UUID.randomUUID(), true));
            dev.primordia.neoforge.civ.road.Roads.forTestsMarkerUsed(p, marker);
            long paid = stock - towns.ledger(town.id()).amount(materials);
            helper.assertTrue(paid == dev.primordia.core.civ.road.ShapeRules.tunnelPrice(5).orElseThrow() && road.plan().reach() == 7, "Paid: " + paid + ", " + road.plan());
            dev.primordia.neoforge.civ.road.RoadLayer.forTestsPaved(road, 7);
            dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, helper.getLevel(), town, road, 100);
            // A road climbs a block as it meets a rise, so the tunnel's floor is one up.
            helper.assertBlockPresent(Blocks.DIRT_PATH, new BlockPos(5, 1, 3));
            for (int y = 2; y <= 4; y++) helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, y, 3));
            helper.assertBlockPresent(Blocks.GRASS_BLOCK, new BlockPos(5, 12, 3));
            helper.assertBlockPresent(Blocks.SPRUCE_LOG, new BlockPos(4, 2, 0));
            helper.assertBlockPresent(Blocks.SPRUCE_LOG, new BlockPos(4, 2, 6));
            helper.assertBlockPresent(Blocks.SPRUCE_PLANKS, new BlockPos(4, 6, 3));
        } finally {
            for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 0; y < 16; y++) helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : Blocks.AIR);
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Robbers stop caravans to other teams' towns too: beat them and the crate reaches that town's Market. */
    @GameTest(template = "floor", batch = "town_robbery_town", timeoutTicks = 200)
    public static void robbersHoldACaravanBoundForAnotherTeamsTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 48, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MERCANTILE, 1, 0);
        towns.put(b);
        var plot = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 1, 0);
        towns.addBuilding(b.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, plot, UUID.randomUUID(), true));
        BlockPos origin = dev.primordia.neoforge.civ.TownBuildings.origin(new BlockPos(b.hall().x(), b.hall().y(), b.hall().z()), plot, b.hall().y());
        helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(origin.above());
        try {
            dev.primordia.neoforge.civ.Diplomacy.meet(server, a.id(), b.id());
            helper.assertTrue(dev.primordia.neoforge.civ.TownTrade.open(p, b.id()), "Oakmere opens a route to Rivalton");
            var robber = dev.primordia.neoforge.civ.rival.RivalCityData.get(server)
                    .get(dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, a).get(0)).orElseThrow();
            var held = dev.primordia.neoforge.civ.rival.Robbery.forTestsMarkTown(server, a, b, robber, "minecraft:glass", p.blockPosition());
            helper.assertTrue(held.toTown() && held.city().equals(b.id()), "Held on the road to a town: " + held);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Robbery.holds(server, a.id(), b.id()), "Its crews carry nothing there until it's settled");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Robbery.line(server, a).orElse("").contains("Rivalton"), "The ledger names the town: "
                    + dev.primordia.neoforge.civ.rival.Robbery.line(server, a));
            var saved = dev.primordia.neoforge.civ.rival.Robbery.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess());
            var back = dev.primordia.neoforge.civ.rival.Robbery.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
            helper.assertTrue(back.of(a.id()).map(dev.primordia.neoforge.civ.rival.Robbery.Ambush::toTown).orElse(false), "It saves as a town route");

            dev.primordia.neoforge.civ.rival.Robbery.forTestsStep(server, a);
            var robbers = dev.primordia.neoforge.civ.rival.Robbery.forTestsRobbers(a.id());
            helper.assertTrue(!robbers.isEmpty(), "The robbers spring");
            for (var r : java.util.List.copyOf(robbers)) r.kill();
            dev.primordia.neoforge.civ.rival.Robbery.forTestsStep(server, a);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Robbery.Data.get(server).of(a.id()).isEmpty(), "Settled");
            int glass = 0;
            for (int i = 0; i < chest.getContainerSize(); i++) if (chest.getItem(i).is(net.minecraft.world.item.Items.GLASS)) glass += chest.getItem(i).getCount();
            helper.assertTrue(glass == dev.primordia.core.civ.PlayerTrade.CRATE, "The crate reached Rivalton's Market: " + glass);
        } finally {
            helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.AIR.defaultBlockState());
            dev.primordia.neoforge.civ.rival.Robbery.Data.get(server).forgetTown(a.id());
            towns.remove(b.id());
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Holes in a paved road are mended once a day, no crew works a claim that isn't its town's, and a broken ride draws no line. */
    @GameTest(template = "floor", batch = "town_roads_claims", timeoutTicks = 200)
    public static void roadCrewsLeaveClaimsAloneAndMendHoles(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        for (int x = 0; x < 7; x++) for (int z = 1; z < 6; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            for (int y = 1; y < 12; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        BlockPos a = helper.absolutePos(new BlockPos(0, 0, 3));
        var line = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(a.getX(), a.getZ()),
                new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 3, a.getZ()), new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 6, a.getZ())));
        // Crews wait at a column until the land beside it is loaded, and the arena may lie at the edge of its chunk.
        for (int dx = -16; dx <= 16; dx += 16) for (int dz = -16; dz <= 16; dz += 16) level.getChunkAt(a.offset(dx, 0, dz));
        // The arena is the town's own land here, so a road built by someone else is on another's claim.
        UUID stranger = UUID.randomUUID();
        helper.assertTrue(dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), a).map(o -> o.id().equals(town.id())).orElse(false), "The town owns the ground");
        var theirs = dev.primordia.neoforge.civ.road.Roads.lay(server, level, stranger, cityId, line);
        dev.primordia.neoforge.civ.road.RoadLayer.forTestsPaved(theirs, 7);
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, java.util.Optional.empty(), theirs, 100);
        helper.assertTrue(theirs.laid() == 7, "Their road's books go on");
        for (int x = 0; x < 7; x++) helper.assertBlockPresent(Blocks.GRASS_BLOCK, new BlockPos(x, 0, 3));
        dev.primordia.neoforge.civ.road.Roads.Data.get(server).forgetTown(stranger);
        // A city paving toward the town stops at the town's land too.
        var partner = dev.primordia.neoforge.civ.road.Roads.lay(server, level, cityId, town.id(), line.reversed());
        dev.primordia.neoforge.civ.road.RoadLayer.forTestsPaved(partner, 7);
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, java.util.Optional.empty(), partner, 100);
        for (int x = 0; x < 7; x++) helper.assertBlockPresent(Blocks.GRASS_BLOCK, new BlockPos(x, 0, 3));
        dev.primordia.neoforge.civ.road.Roads.Data.get(server).forgetTown(cityId);

        TownSavedData.get(server).putLedger(town.id(), TownSavedData.get(server).ledger(town.id()).receive(dev.primordia.core.sim.Resource.MATERIALS, 10));
        long stock = TownSavedData.get(server).ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        var ours = dev.primordia.neoforge.civ.road.Roads.lay(server, level, town.id(), cityId, line);
        dev.primordia.neoforge.civ.road.RoadLayer.forTestsPaved(ours, 7);
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, ours, 100);
        helper.assertBlockPresent(Blocks.DIRT_PATH, new BlockPos(3, 0, 3));
        helper.setBlock(new BlockPos(3, 0, 3), Blocks.AIR);
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, ours, 100);
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 0, 3));
        dev.primordia.neoforge.civ.road.RoadLayer.forTestsNextDay(ours);
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, ours, 100);
        helper.assertBlockPresent(Blocks.DIRT_PATH, new BlockPos(3, 0, 3));
        helper.assertTrue(TownSavedData.get(server).ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == stock - 1, "Mending it took a material");
        // A player's planks over the road stay as they are, with nothing filled in under them.
        helper.setBlock(new BlockPos(3, 0, 3), Blocks.AIR);
        helper.setBlock(new BlockPos(3, 2, 3), Blocks.OAK_PLANKS);
        dev.primordia.neoforge.civ.road.RoadLayer.forTestsNextDay(ours);
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, ours, 100);
        helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 0, 3));
        dev.primordia.neoforge.civ.road.Roads.Data.get(server).forgetTown(town.id());

        // A rise too steep to follow: the marker is put back when broken, and one payment pays for one stop.
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 0; y < 12; y++)
            helper.setBlock(new BlockPos(x, y, z), y == 0 || y <= 5 && x >= 4 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        var steep = dev.primordia.neoforge.civ.road.Roads.lay(server, level, town.id(), cityId, line);
        dev.primordia.neoforge.civ.road.RoadLayer.forTestsPaved(steep, steep.plan().reach());
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, steep, 100);
        BlockPos marker = dev.primordia.neoforge.civ.road.Roads.forTestsMarker(steep).orElseThrow();
        var markerBlock = dev.primordia.neoforge.civ.road.RoadBlocks.ROAD_MARKER.get();
        helper.assertTrue(level.getBlockState(marker).is(markerBlock), "A marker stands");
        level.setBlockAndUpdate(marker, Blocks.AIR.defaultBlockState());
        dev.primordia.neoforge.civ.road.RoadLayer.layRoad(server, level, town, steep, 100);
        marker = dev.primordia.neoforge.civ.road.Roads.forTestsMarker(steep).orElseThrow();
        helper.assertTrue(level.getBlockState(marker).is(markerBlock), "Broken, it is put back");
        TownSavedData.get(server).putLedger(town.id(), TownSavedData.get(server).ledger(town.id()).receive(dev.primordia.core.sim.Resource.MATERIALS, 200));
        stock = TownSavedData.get(server).ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        dev.primordia.neoforge.civ.road.Roads.forTestsMarkerUsed(p, marker);
        long after = TownSavedData.get(server).ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        dev.primordia.neoforge.civ.road.Roads.forTestsMarkerUsed(p, marker);
        helper.assertTrue(after < stock && after == TownSavedData.get(server).ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS),
                "Paid once: " + stock + ", " + after);
        helper.assertTrue(!level.getBlockState(marker).is(markerBlock) && steep.plan().reach() == 7, "The marker goes and the crew can cut through");
        dev.primordia.neoforge.civ.road.Roads.Data.get(server).forgetTown(town.id());

        // A ride draws a line; one broken by a jump far off draws none.
        BlockPos at = p.blockPosition();
        dev.primordia.neoforge.civ.road.Roads.rideHome(p);
        dev.primordia.neoforge.civ.road.Roads.rideStep(p);
        p.moveTo(at.getX() + 0.5 + 40, at.getY(), at.getZ() + 0.5);
        dev.primordia.neoforge.civ.road.Roads.rideStep(p);
        p.moveTo(at.getX() + 0.5 + 400, at.getY(), at.getZ() + 0.5);
        dev.primordia.neoforge.civ.road.Roads.rideStep(p);
        dev.primordia.neoforge.civ.road.Roads.arrived(p, town, cityId, "Here");
        helper.assertTrue(dev.primordia.neoforge.civ.road.Roads.line(server, town.id(), cityId).isEmpty(), "A leap is no ride");
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        dev.primordia.neoforge.civ.road.Roads.rideHome(p);
        dev.primordia.neoforge.civ.road.Roads.rideStep(p);
        for (int far = 20; far <= 60; far += 20) {
            p.moveTo(at.getX() + 0.5 + far, at.getY(), at.getZ() + 0.5);
            dev.primordia.neoforge.civ.road.Roads.rideStep(p);
        }
        dev.primordia.neoforge.civ.road.Roads.arrived(p, town, cityId, "Here");
        helper.assertTrue(dev.primordia.neoforge.civ.road.Roads.line(server, town.id(), cityId).isPresent(), "A ride there is");
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);

        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 0; y < 12; y++) helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : Blocks.AIR);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_outposts", timeoutTicks = 200)
    public static void waystationsGrowAndCaravansWalkTheRoad(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var towns = TownSavedData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        var cities = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        cities.put(withTrait(cities.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER));
        towns.putLedger(town.id(), towns.ledger(town.id()).receive(dev.primordia.core.sim.Resource.WEALTH, 10)
                .receive(dev.primordia.core.sim.Resource.MATERIALS, 200));
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, cityId), "The route opens");
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
            for (int y = 1; y < 12; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        BlockPos a = helper.absolutePos(new BlockPos(0, 0, 3));
        var line = new dev.primordia.core.civ.road.RouteLine(java.util.List.of(new dev.primordia.core.civ.road.RouteLine.Point(a.getX(), a.getZ()),
                new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 3, a.getZ()), new dev.primordia.core.civ.road.RouteLine.Point(a.getX() + 6, a.getZ())));
        dev.primordia.neoforge.civ.road.Roads.lay(server, level, town.id(), cityId, line);
        BlockPos post = helper.absolutePos(new BlockPos(3, 1, 5));
        level.setBlockAndUpdate(post, dev.primordia.neoforge.civ.travel.Waystations.WAYSTATION.get().defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.travel.Waystations.forTestsPlaced(p, post), "The Waystation stands");
        var stone = new dev.primordia.neoforge.civ.Spire.Stone(level.dimension().location().toString(), post);
        var posts = dev.primordia.neoforge.civ.travel.Waystations.Data.get(server);
        // Five a day: a city counts seven from one town.
        for (int i = 0; i < 20; i++) {
            if (i > 0 && i % 5 == 0) towns.tickOnlineDay(town.id());
            dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, cityId, town, i % 2 == 0 ? "minecraft:sand" : "minecraft:oak_log", 1000);
        }
        helper.assertTrue(posts.crates(stone) == 20 && posts.stage(stone) == dev.primordia.core.civ.road.WaystationRules.Stage.REST_STOP,
                "20 crates passed: a rest stop (" + posts.crates(stone) + ", " + posts.stage(stone) + ")");
        dev.primordia.neoforge.civ.road.Outposts.forTestsPass(server);
        // The test floor is walled with barriers, so only what fits inside it is checked; the rest is left to the barriers.
        helper.assertTrue(posts.built(stone) == 1 && level.getBlockState(post.offset(3, 0, 1)).is(Blocks.SPRUCE_FENCE)
                && !level.getBlockState(post.offset(2, 0, -3)).is(Blocks.OAK_FENCE), "Its lean-to is built, and nothing on the road");

        // The day's caravan walks the road in the morning, where the timetable has it: a trader of the town's body.
        var tribes = TribeSavedData.get(server);
        var tr = tribes.get(town.id()).orElseThrow();
        tribes.put(tr.withCopy(new ChiefCopy(dev.primordia.neoforge.form.Forms.genome(p).orElseThrow(), Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED)));
        long was = level.getDayTime();
        level.setDayTime(was - Math.floorMod(was, 24000L) + 3000);
        try {
            dev.primordia.neoforge.civ.road.RoadCaravans.forTestsTick(server);
            var shown = dev.primordia.neoforge.civ.road.RoadCaravans.forTestsShown(town.id(), cityId);
            helper.assertTrue(shown.isPresent() && dev.primordia.neoforge.civ.road.RoadCaravans.isCaravanOf(shown.get(), town.id()),
                    "A member nearby sees the town's caravan on the road");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Robbery.forTestsFoe(server, town, shown.get()), "Robbers would go for the cart");
            level.setDayTime(was - Math.floorMod(was, 24000L) + 13000);
            dev.primordia.neoforge.civ.road.RoadCaravans.forTestsTick(server);
            helper.assertTrue(dev.primordia.neoforge.civ.road.RoadCaravans.forTestsShown(town.id(), cityId).isEmpty() && shown.get().isRemoved(), "Gone by dusk");
        } finally {
            level.setDayTime(was);
        }

        // 60 crates and 40 materials: an outpost, whose Signal Post joins the town's network.
        for (int i = 0; i < 40; i++) {
            if (i % 5 == 0) towns.tickOnlineDay(town.id());
            dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, cityId, town, i % 2 == 0 ? "minecraft:sand" : "minecraft:oak_log", 1000);
        }
        long m = towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        helper.assertTrue(dev.primordia.neoforge.civ.travel.Waystations.forTestsRaise(p, post)
                && posts.stage(stone) == dev.primordia.core.civ.road.WaystationRules.Stage.OUTPOST
                && towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == m - 40, "Raised to an outpost for 40 materials");
        dev.primordia.neoforge.civ.road.Outposts.forTestsPass(server);
        helper.assertTrue(posts.built(stone) == 2, "Its palisade, tower and stall are built");
        helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.network(server, town).stream()
                .anyMatch(sp -> sp.land().equals(dev.primordia.neoforge.civ.road.Outposts.land(stone))), "Its Signal Post links to the town's");
        helper.assertTrue(dev.primordia.neoforge.civ.road.RoadCaravans.rest(server, town.id(), cityId) >= 0, "Caravans rest here");

        dev.primordia.neoforge.civ.travel.SignalPosts.Data.get(server).remove(dev.primordia.neoforge.civ.road.Outposts.land(stone));
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) for (int y = 0; y <= 6; y++) {
            BlockPos at = post.offset(x, y, z);
            var st = level.getBlockState(at);
            if (st.is(Blocks.CAMPFIRE) || st.is(Blocks.RED_BED) || st.is(Blocks.SPRUCE_FENCE) || st.is(Blocks.SPRUCE_SLAB) || st.is(Blocks.OAK_FENCE)
                    || st.is(Blocks.COBBLESTONE) || st.is(Blocks.SPRUCE_LOG) || st.is(Blocks.SPRUCE_PLANKS) || st.is(Blocks.LADDER) || st.is(Blocks.BARREL)
                    || st.is(Blocks.RED_WOOL) || st.is(dev.primordia.neoforge.civ.travel.SignalPosts.SIGNAL_POST.get()))
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        }
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) for (int y = 0; y < 12; y++) helper.setBlock(new BlockPos(x, y, z), y == 0 ? Blocks.STONE : Blocks.AIR);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_robbery", timeoutTicks = 200)
    public static void robbersHoldACaravanAndWaystationsGuardTheRoad(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        UUID cityId = ring.get(0), robberId = ring.get(1);
        BlockPos h = helper.absolutePos(HALL);
        // The route runs 600 blocks south to a Builder city; the robbers' city stands to the west and hates the town.
        var city = data.get(cityId).orElseThrow();
        city = city.withWants(java.util.List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather"), "minecraft:clay_ball", city.wantsDay());
        data.put(withTrait(city, dev.primordia.core.civ.rival.RivalTrait.BUILDER).at(h.getX(), h.getY(), h.getZ() + 600));
        data.put(data.get(robberId).orElseThrow().at(h.getX() - 400, h.getY(), h.getZ()));
        city = data.get(cityId).orElseThrow();
        var robber = data.get(robberId).orElseThrow();
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 500, "debug");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, cityId), "The route opens");
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, robberId, town.id(), -200, "a test grudge");

        // A Market with a crate in its chest: at dawn the robbers stop the caravan and take the crate.
        var plot = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 1, 0);
        towns.addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, plot, UUID.randomUUID(), true));
        BlockPos origin = dev.primordia.neoforge.civ.TownBuildings.origin(new BlockPos(town.hall().x(), town.hall().y(), town.hall().z()), plot, town.hall().y());
        helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(origin.above());
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SAND, 32));
        dev.primordia.neoforge.civ.rival.Robbery.forTestsForce = true;
        try {
            int made = dev.primordia.neoforge.civ.rival.TradeRoutes.crews(server, town);
            var held = dev.primordia.neoforge.civ.rival.Robbery.Data.get(server).of(town.id());
            helper.assertTrue(held.isPresent() && held.get().city().equals(cityId) && held.get().robber().equals(robberId), "The least-liked city robs the route: " + held);
            helper.assertTrue(made == 0 && chest.getItem(0).getCount() == 16, "The caravan is held with its crate, and carries nothing else: " + made);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Robbery.line(server, town).orElse("").contains("hold a crate"), "The ledger names the ambush");

            // Ride out to it: the robbers spring, and beating them sends the crate on.
            dev.primordia.neoforge.civ.rival.Robbery.forTestsMark(server, town, city, robber, "minecraft:sand", p.blockPosition());
            dev.primordia.neoforge.civ.rival.Robbery.forTestsStep(server, town);
            var robbers = dev.primordia.neoforge.civ.rival.Robbery.forTestsRobbers(town.id());
            helper.assertTrue(robbers.size() >= 3, "3 or 4 robbers: " + robbers.size());
            helper.assertTrue(robbers.stream().allMatch(dev.primordia.neoforge.civ.rival.Robbery::isRobber), "Tagged as robbers");
            int before = data.standing(cityId, town.id(), towns.onlineDays(town.id())).footing();
            for (var r : java.util.List.copyOf(robbers)) r.kill();
            dev.primordia.neoforge.civ.rival.Robbery.forTestsStep(server, town);
            int after = data.standing(cityId, town.id(), towns.onlineDays(town.id())).footing();
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Robbery.Data.get(server).of(town.id()).isEmpty(), "Settled");
            helper.assertTrue(after > before && dev.primordia.neoforge.civ.rival.TradeRoutes.doneToday(server, cityId, town.id()) == 1, "The crate got through: " + before + " -> " + after);

            // Waystations every 200 blocks along the road guard it: no more robbery, and each costs 20 materials.
            double length = dev.primordia.neoforge.civ.travel.Waystations.length(server, town, city);
            for (double at = 250; dev.primordia.neoforge.civ.travel.Waystations.gap(server, town, city).isPresent() && at < length + 200; at += 200) {
                towns.putLedger(town.id(), towns.ledger(town.id()).receive(dev.primordia.core.sim.Resource.MATERIALS, 20));
                long m = towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
                helper.assertTrue(dev.primordia.neoforge.civ.travel.Waystations.forTestsPlaced(p, dev.primordia.neoforge.civ.travel.Waystations.point(server, town, city, at)), "Placed");
                helper.assertTrue(towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == m - 20, "Paid for");
            }
            helper.assertTrue(dev.primordia.neoforge.civ.travel.Waystations.gap(server, town, city).isEmpty(), "Guarded end to end");
            towns.tickOnlineDay(town.id());
            dev.primordia.neoforge.civ.rival.Robbery.forTestsDawn(server, town, dev.primordia.neoforge.civ.rival.TradeRoutes.marketStores(server, town));
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Robbery.Data.get(server).of(town.id()).isEmpty(), "A guarded road isn't robbed");

            // With no materials, a Waystation won't stand.
            towns.putLedger(town.id(), towns.ledger(town.id()).spend(java.util.Map.of(dev.primordia.core.sim.Resource.MATERIALS,
                    towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS))));
            helper.assertTrue(!dev.primordia.neoforge.civ.travel.Waystations.forTestsPlaced(p, p.blockPosition().above(3)), "Too poor to build one");
        } finally {
            dev.primordia.neoforge.civ.rival.Robbery.forTestsForce = false;
        }
        helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.AIR.defaultBlockState());
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_caravan", timeoutTicks = 200)
    public static void aCartThatKnowsTheRoadCarriesMoreFromItsHold(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        var city = data.get(cityId).orElseThrow();
        city = city.withWants(java.util.List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather"), "minecraft:clay_ball", city.wantsDay());
        data.put(withTrait(city, dev.primordia.core.civ.rival.RivalTrait.BUILDER));
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 500, "debug");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, cityId), "The route opens");

        var plot = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 1, 0);
        towns.addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, plot, UUID.randomUUID(), true));
        BlockPos origin = dev.primordia.neoforge.civ.TownBuildings.origin(new BlockPos(town.hall().x(), town.hall().y(), town.hall().z()), plot, town.hall().y());
        helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(origin.above());
        chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));

        // A cart of the town, ridden to the city: it learns the road.
        var cart = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(helper.getLevel(), origin.above().east(2),
                dev.primordia.core.civ.vehicle.VehicleDesign.of("Cart", dev.primordia.core.civ.vehicle.VehiclePart.CART,
                        java.util.List.of(dev.primordia.core.civ.vehicle.VehiclePart.WHEELS, dev.primordia.core.civ.vehicle.VehiclePart.CARGO_CRATE),
                        dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT), town.id(), 0);
        try {
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Caravans.parked(server, town, cityId).isEmpty(), "A cart that doesn't know the road isn't crewed");
            p.startRiding(cart, true);
            dev.primordia.neoforge.civ.rival.TradeRoutes.arriveForTest(p, town, cityId, 0, 0, 0);
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Caravans.route(cart).filter(cityId::equals).isPresent(), "Riding it to the city teaches it the road");
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Caravans.parked(server, town, cityId).isEmpty(), "Not crewed while someone rides it");
            p.stopRiding();
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Caravans.parked(server, town, cityId).isPresent(), "Parked at the Market, it's crewed");

            // The road's crates a day, and 1 more for the cart: from its hold first (sand, wanted), then the Market's chest.
            cart.hold().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SAND, 16));
            towns.tickOnlineDay(town.id());
            int made = dev.primordia.neoforge.civ.rival.TradeRoutes.crews(server, town);
            int perDay = dev.primordia.neoforge.civ.rival.TradeRoutes.grade(server, cityId, town).perDay;
            helper.assertTrue(made == perDay + 1, "The grade's " + perDay + " + the cart's 1: " + made);
            helper.assertTrue(cart.hold().getItem(0).isEmpty() && chest.getItem(0).getCount() == 64 - 16 * (made - 1), "The hold's sand, then the chest's cobblestone");
        } finally {
            cart.discard();
            helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.AIR.defaultBlockState());
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** What a city pays follows what it has: crates push a price down, days bring it back, trouble pushes it up, and a chief tells of it. */
    @GameTest(template = "floor", batch = "town_trade", timeoutTicks = 200)
    public static void aCitysPricesFollowWhatItHas(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        UUID id = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        var city = withTrait(data.get(id).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).withWants(java.util.List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather"), "minecraft:clay_ball", 0)
                .at(town.hall().x() + 400, 64, town.hall().z());
        data.put(city);
        // The ring takes in cities that earlier tests left standing, and a day passed since has stocked their shelves for other wants.
        dev.primordia.neoforge.civ.rival.Markets.forTestsForget(server, id);
        dev.primordia.neoforge.civ.rival.CityPeople.forTestsPlain(id);
        long today = dev.primordia.neoforge.clock.WorldClock.day(server), online = TownSavedData.get(server).onlineDays(town.id());
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 5_000, "debug");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, id), "The route opens");
        java.util.function.Function<String, dev.primordia.core.civ.rival.PriceBand> band = item -> dev.primordia.neoforge.civ.rival.CityMarket.of(server, data.get(id).orElseThrow(), town.id()).band(item);
        helper.assertTrue(band.apply("minecraft:wheat") == dev.primordia.core.civ.rival.PriceBand.SHORT && band.apply("minecraft:clay_ball") == dev.primordia.core.civ.rival.PriceBand.PLENTY && band.apply("minecraft:string") == dev.primordia.core.civ.rival.PriceBand.FAIR,
                "Short of its wants, plenty of what it sells");
        long food = data.get(id).orElseThrow().amount(dev.primordia.core.sim.Resource.FOOD);
        double had = dev.primordia.neoforge.civ.rival.Markets.stock(server, city, "minecraft:wheat");
        int first = dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, id, town, "minecraft:wheat", 100).orElseThrow().paid();
        dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, id, town, "minecraft:wheat", 100);
        int third = dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, id, town, "minecraft:wheat", 100).orElseThrow().paid();
        java.util.function.ToIntFunction<String> pays = item -> dev.primordia.neoforge.civ.rival.CityMarket.of(server, data.get(id).orElseThrow(), town.id()).pays(item);
        helper.assertTrue(first > third && pays.applyAsInt("minecraft:wheat") < third && band.apply("minecraft:sand") == dev.primordia.core.civ.rival.PriceBand.SHORT, "The third crate of wheat pays less, and sand as much as ever: " + first + ", " + third);
        helper.assertTrue(data.get(id).orElseThrow().amount(dev.primordia.core.sim.Resource.FOOD) == food + 3 * dev.primordia.core.civ.rival.CityPrices.CRATE_FOOD, "What it is fed goes in its store");

        // Its own speciality is paid for and wins nothing.
        var own = dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, id, town, "minecraft:clay_ball", 100).orElseThrow();
        helper.assertTrue(own.paid() > 0 && own.loyaltyGained() == 0, "What it sells itself adds nothing to Trade: " + own);

        // A town's crews take what pays most: sand now, and of two alike the first by name.
        var store = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CLAY_BALL, 16),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 16), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SAND, 16));
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.pick(server, java.util.List.of(store), id, town).equals(Optional.of("minecraft:sand")), "Sand pays the most");

        // It is kept, and used up day by day.
        var registries = helper.getLevel().registryAccess();
        var markets = dev.primordia.neoforge.civ.rival.Markets.Data.get(server).save(new net.minecraft.nbt.CompoundTag(), registries);
        double now = dev.primordia.neoforge.civ.rival.Markets.stock(server, city, "minecraft:wheat");
        helper.assertTrue(Math.abs(now - had - 3) < 1e-6 && Math.abs(markets.getCompound("Cities").getCompound(id.toString()).getCompound("Stock").getDouble("minecraft:wheat") - now) < 1e-6,
                "Three crates more on its shelves, and saved: " + had + ", " + now);
        double need = dev.primordia.core.civ.rival.CityGoods.need(city.citizens());
        double left = dev.primordia.core.civ.rival.CityGoods.after(now, had, need, dev.primordia.core.civ.rival.CityGoods.uses(city.citizens()) * 0.6, 40).stock();
        helper.assertTrue(left < now && left - had < 1, "Used up in weeks: " + left);

        // Trouble moves it, and a chief of any met city tells the town.
        data.put(data.standing(id, town.id(), online).metNow());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityMarket.news(server, town).isEmpty(), "Nothing to tell: " + dev.primordia.neoforge.civ.rival.CityMarket.news(server, town));
        dev.primordia.neoforge.civ.rival.RivalCities.defeated(server, id, 0, today + 1);
        helper.assertTrue(band.apply("minecraft:cod") == dev.primordia.core.civ.rival.PriceBand.SHORT && band.apply("minecraft:string") == dev.primordia.core.civ.rival.PriceBand.FAIR, "A beaten city pays well for food only");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityMarket.news(server, town).equals(Optional.of(dev.primordia.core.civ.rival.CityPrices.news(dev.primordia.core.civ.rival.CityPrices.Event.RAIDED, city.name()))), "And word gets round: " + dev.primordia.neoforge.civ.rival.CityMarket.news(server, town));
        String dim = helper.getLevel().dimension().location().toString();
        BlockPos banner = new BlockPos(city.x(), 64, city.z() - 60);
        dev.primordia.neoforge.civ.war.Sieges.forTestsDeclared(server, id, UUID.randomUUID(), dim, banner);
        helper.assertTrue(band.apply("minecraft:string") == dev.primordia.core.civ.rival.PriceBand.SHORT, "Besieged by another town it pays well for anything");
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, id);
        dev.primordia.neoforge.civ.war.Sieges.forTestsDeclared(server, id, town.id(), dim, banner);
        helper.assertTrue(band.apply("minecraft:string") == dev.primordia.core.civ.rival.PriceBand.FAIR && dev.primordia.neoforge.civ.rival.CityMarket.news(server, town).isEmpty(), "But never to those who besiege it");
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, id);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A city taken by force that has had enough rebels one day in four, unless it is guarded, besieged or somebody of the town is there. */
    @GameTest(template = "floor", batch = "town_revolt", timeoutTicks = 200)
    public static void aCityTakenByForceMayRebel(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        UUID id = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        // Far from every other city, its neighbours in the ring too: a robbery counts for the nearest one.
        var held = withTrait(data.get(id).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).at(town.hall().x() - 90000, 64, town.hall().z());
        var guarded = held.withGarrison(held.roster().garrison());
        var bare = held.withGarrison(java.util.List.of());
        data.put(bare);
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, id, town.id(), dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 50);
        var low = data.existing(id, town.id()).orElseThrow().withLoyalty(20);
        data.put(low);
        long from = TownSavedData.get(server).onlineDays(town.id()) + 1;
        java.util.function.BiFunction<dev.primordia.core.civ.rival.RivalCity, dev.primordia.core.civ.rival.CityStanding, Integer> days = (c, s) -> {
            int rose = 0;
            for (long d = from; d < from + 200; d++) if (!dev.primordia.neoforge.civ.rival.RivalCities.forTestsKeep(server, c, town, s, d).holds()) rose++;
            return rose;
        };
        int rose = days.apply(bare, low);
        helper.assertTrue(rose > 25 && rose < 75, "About one day in four: " + rose + " of 200");
        helper.assertTrue(days.apply(bare, low.withLoyalty(60)) == 0, "Never while it is content");
        helper.assertTrue(guarded.guards(dev.primordia.neoforge.clock.WorldClock.day(server)) >= dev.primordia.core.civ.war.HeldRules.needs(guarded.citizens()) && days.apply(guarded, low) == 0, "Never with enough troops there");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.forTestsKeep(server, guarded, town, low, from).loyalty() < 20, "But they don't make it any more loyal");
        dev.primordia.neoforge.civ.war.Sieges.forTestsDeclared(server, id, UUID.randomUUID(), helper.getLevel().dimension().location().toString(), new BlockPos(bare.x(), 64, bare.z() - 60));
        helper.assertTrue(days.apply(bare, low) == 0, "Never while it is besieged");
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, id);
        var here = bare.at(p.blockPosition().getX(), p.blockPosition().getY(), p.blockPosition().getZ());
        data.put(here);
        helper.assertTrue(days.apply(here, low) == 0, "Never while somebody of the town is there");
        // Robberies on the roads of a city with nobody on guard cost it loyalty, once its new town has had time to send some.
        data.put(bare);
        var well = low.withLoyalty(60);
        java.util.function.LongUnaryOperator keeps = d -> dev.primordia.neoforge.civ.rival.RivalCities.forTestsKeep(server, bare, town, well, d).loyalty();
        long later = from + 5, calm = keeps.applyAsLong(later), soon = keeps.applyAsLong(from);
        for (int i = 0; i < 5; i++) dev.primordia.neoforge.civ.rival.Safety.robbed(server, bare.dim(), bare.x(), bare.z()); // at its door: a robbery counts for the nearest city, and the ring may have put another within 90 blocks
        helper.assertTrue(keeps.applyAsLong(later) == calm - 2 && keeps.applyAsLong(from) == soon, "An unsafe city turns from its town, but not in its first days: " + calm + ", " + keeps.applyAsLong(later));
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** The market keeper sells what its city has, cheaper once the city is yours. Its wards put citizens to work by day. */
    @GameTest(template = "floor", batch = "town_living_cities", timeoutTicks = 200)
    public static void aWonCityHasAMarketAndCitizensAtWork(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        var city = data.get(cityId).orElseThrow();
        city = city.withWants(city.wants(), "minecraft:clay_ball", city.wantsDay());
        BlockPos centre = helper.absolutePos(new BlockPos(1, 1, 1));
        data.put(withTrait(city, dev.primordia.core.civ.rival.RivalTrait.MARTIAL).at(centre.getX(), centre.getY(), centre.getZ()));
        city = data.get(cityId).orElseThrow();
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.KeeperMarket.buy(p, city, town), "Nothing for nothing");
        dev.primordia.neoforge.money.Money.earn(p, 1_000, "test");
        // It sells what it has and no more, each crate dearer than the last, and the money goes into its keeper's purse.
        final var asked = city;
        dev.primordia.neoforge.civ.rival.CityPeople.forTestsPlain(cityId);
        java.util.function.IntSupplier price = () -> dev.primordia.neoforge.civ.rival.CityMarket.of(server, data.get(cityId).orElseThrow(), town.id()).asks(town).orElse(0);
        dev.primordia.neoforge.civ.rival.Markets.forTestsStock(server, asked, "minecraft:clay_ball", 3.5);
        int cost = 0, bought = 0, last = 0, till = dev.primordia.neoforge.civ.rival.Markets.purse(server, asked);
        for (int i = 0; i < 5; i++) {
            int asks = price.getAsInt();
            if (!dev.primordia.neoforge.civ.rival.KeeperMarket.buy(p, data.get(cityId).orElseThrow(), town)) break;
            helper.assertTrue(asks >= last, "No crate is cheaper than the one before: " + last + ", " + asks);
            last = asks;
            cost += asks;
            bought++;
        }
        helper.assertTrue(bought == 3 && dev.primordia.neoforge.money.Money.balance(p) == 1_000 - cost, "3 crates for " + cost + ", then it has none: " + bought + ", " + dev.primordia.neoforge.money.Money.balance(p) + " left");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Markets.purse(server, asked) == till + cost, "The keeper has the money");
        helper.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.CLAY_BALL) == 48, "3 crates of 16 clay");
        dev.primordia.neoforge.civ.rival.Markets.forTestsStock(server, asked, "minecraft:clay_ball", 5);
        int dear = price.getAsInt();
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, cityId, town.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 80);
        helper.assertTrue(price.getAsInt() < dear, "A Partner's keeper adds nothing to the price: " + price.getAsInt() + " after " + dear);
        dev.primordia.neoforge.money.Money.pay(p, dev.primordia.neoforge.money.Money.balance(p) - 100, "test");

        // Its keeper changes emeralds, for the purse and never for an item.
        p.teleportTo(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5);
        var keeper = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(keeper); // tagged once it stands: city folk nobody placed are sent away as they join
        keeper.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, cityId);
        keeper.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "keeper");
        p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 30));
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), dev.primordia.neoforge.civ.rival.CityTalk.CHANGE);
        helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == 1_600 && p.getInventory().countItem(net.minecraft.world.item.Items.EMERALD) == 0, "Thirty emeralds change: " + dev.primordia.neoforge.money.Money.balance(p));
        java.util.function.Supplier<dev.primordia.neoforge.network.MarketTradePayload> offer = () -> dev.primordia.neoforge.civ.rival.MarketDesk.forTestsOffer(p, data.get(cityId).orElseThrow(), town, keeper.getId(), java.util.Map.of("minecraft:clay_ball", 1));
        int asks = offer.get().costs();
        dev.primordia.neoforge.civ.rival.MarketDesk.trade(p, offer.get());
        helper.assertTrue(asks > 0 && dev.primordia.neoforge.money.Money.balance(p) == 1_600 - asks, "And its market sells a crate for " + asks);
        // Under siege nobody there trades, not even on a screen that was already open (playtest 23 Dec).
        int purse = dev.primordia.neoforge.money.Money.balance(p);
        var open = offer.get();
        dev.primordia.neoforge.civ.war.Sieges.forTestsDeclared(server, cityId, town.id(), helper.getLevel().dimension().location().toString(), centre.offset(0, 0, -60));
        dev.primordia.neoforge.civ.rival.MarketDesk.trade(p, open);
        helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == purse, "A besieged city's keeper sells nothing");
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, cityId);
        dev.primordia.neoforge.civ.rival.MarketDesk.trade(p, offer.get());
        helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) < purse, "And sells again once the siege is over");
        keeper.discard();

        // By day the Martial city's barracks, drill yards and workshop are worked.
        helper.getLevel().setDayTime(1000);
        dev.primordia.neoforge.civ.rival.RivalCityWorld.forTestsShowWorkers(helper.getLevel(), data.get(cityId).orElseThrow(), dev.primordia.core.civ.CitySize.CITY);
        var workers = dev.primordia.neoforge.civ.rival.RivalCityWorld.forTestsWorkers(server, cityId);
        dev.primordia.neoforge.civ.rival.RivalCityWorld.forTestsHide(server, cityId);
        helper.assertTrue(workers.size() >= 4 && workers.stream().anyMatch(n -> n.startsWith("Soldier of ")) && workers.stream().anyMatch(n -> n.startsWith("Smith of ")),
                "Soldiers and a smith at work: " + workers);

        // Held and built, it has a citizen's request each day: fill it in person for loyalty and a lot of clay.
        data.setShown(cityId, 0, dev.primordia.core.civ.CitySize.CITY.ordinal() + 1);
        var today = dev.primordia.neoforge.civ.rival.CityRequests.today(server, data.get(cityId).orElseThrow(), town).orElseThrow();
        var ask = today.request().ask();
        long before = data.standing(cityId, town.id(), towns.onlineDays(town.id())).footing();
        int clay = p.getInventory().countItem(net.minecraft.world.item.Items.CLAY_BALL);
        var wrong = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64);
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.CityRequests.fill(p, data.get(cityId).orElseThrow(), town, today, wrong) && wrong.getCount() == 64,
                "The wrong thing isn't taken");
        var right = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.parse(ask.item())), ask.count());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityRequests.fill(p, data.get(cityId).orElseThrow(), town, today, right) && right.isEmpty(),
                "The " + today.request().job() + "'s request is filled");
        helper.assertTrue(data.standing(cityId, town.id(), towns.onlineDays(town.id())).footing() >= Math.min(100, before + 1)
                && p.getInventory().countItem(net.minecraft.world.item.Items.CLAY_BALL) == clay + 16, "Loyalty and 16 clay");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityRequests.today(server, data.get(cityId).orElseThrow(), town).isEmpty(), "Closed for today");
        towns.tickOnlineDay(town.id());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityRequests.today(server, data.get(cityId).orElseThrow(), town).isPresent(), "A new one tomorrow");
        data.setShown(cityId, 0, 0);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** In a city nobody holds, whoever is at work helps a town in their own way: a small job, a candle, the market. */
    @GameTest(template = "floor", batch = "town_dealings", timeoutTicks = 200)
    public static void aCitysWorkersTalk(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Askham").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var city = data.get(dealers(helper, town).get(0)).orElseThrow();
        data.setShown(city.id(), 0, dev.primordia.core.civ.CitySize.CITY.ordinal() + 1);
        java.util.function.IntSupplier relation = () -> dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, town);
        java.util.Map<String, net.minecraft.world.entity.Entity> people = new java.util.LinkedHashMap<>();
        for (var job : dev.primordia.neoforge.civ.rival.RivalCityWorld.jobs(server, city, dev.primordia.core.civ.CitySize.CITY)) {
            var one = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
            helper.getLevel().addFreshEntity(one); // tagged once it stands: city folk nobody placed are sent away as they join
            one.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, city.id());
            one.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "worker:" + job.getKey());
            people.put(job.getKey(), one);
        }
        java.util.function.BiConsumer<String, String> press = (ward, act) -> dev.primordia.neoforge.civ.rival.CityTalk.act(p, people.get(ward).getId(), act);

        // One of them wants help today. It is theirs alone, and it takes what they asked for.
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityRequests.today(server, city, town).isEmpty(), "The Hall lists only a held city's requests");
        var want = dev.primordia.neoforge.civ.rival.CityRequests.wanted(server, city, town).orElseThrow();
        var ask = want.request().ask();
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(ask.item()));
        int start = relation.getAsInt();
        press.accept(want.ward(), dev.primordia.neoforge.civ.rival.CityFolk.GIVE);
        helper.assertTrue(relation.getAsInt() == start, "Nothing for nothing");
        p.getInventory().add(new net.minecraft.world.item.ItemStack(item, ask.count()));
        String other = people.keySet().stream().filter(w -> !w.equals(want.ward())).findFirst().orElseThrow();
        press.accept(other, dev.primordia.neoforge.civ.rival.CityFolk.GIVE);
        helper.assertTrue(relation.getAsInt() == start && p.getInventory().countItem(item) == ask.count(), "Somebody else doesn't take it");
        press.accept(want.ward(), dev.primordia.neoforge.civ.rival.CityFolk.GIVE);
        helper.assertTrue(relation.getAsInt() >= start + dev.primordia.core.civ.rival.RequestRules.STANDING, "The one who asked is glad of it");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityRequests.wanted(server, city, town).isEmpty(), "One a day");

        // A shrine takes one candle a day from a town.
        var jobs = dev.primordia.neoforge.civ.rival.RivalCityWorld.jobs(server, city, dev.primordia.core.civ.CitySize.CITY);
        jobs.stream().filter(j -> j.getValue().equals("Shrine keeper")).findFirst().ifPresent(j -> {
            p.getInventory().clearContent();
            p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RED_CANDLE, 3));
            int before = relation.getAsInt();
            press.accept(j.getKey(), dev.primordia.neoforge.civ.rival.CityFolk.CANDLE);
            press.accept(j.getKey(), dev.primordia.neoforge.civ.rival.CityFolk.CANDLE);
            helper.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.RED_CANDLE) == 2 && relation.getAsInt() >= before + dev.primordia.core.civ.rival.FolkTalk.GOODWILL
                    && p.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION), "One candle, a blessing and a little goodwill");
        });
        helper.assertTrue(jobs.stream().anyMatch(j -> j.getValue().equals("Shrine keeper")), "A Builder city has a shrine: " + jobs);
        for (String ward : people.keySet()) for (String act : List.of(dev.primordia.neoforge.civ.rival.CityFolk.NEWS, dev.primordia.neoforge.civ.rival.CityFolk.WAY, dev.primordia.neoforge.civ.rival.CityFolk.MARKET,
                dev.primordia.neoforge.civ.rival.CityFolk.HIRE, dev.primordia.neoforge.civ.rival.CityFolk.CRATE, dev.primordia.neoforge.civ.rival.CityFolk.BACK)) press.accept(ward, act);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.progress(server, city.id(), town.id(), dev.primordia.core.civ.rival.CrowdTalk.ROUTE, dev.primordia.core.civ.rival.CrowdTalk.UNTIL) > 0,
                "Three workers' news and the town knows the city");
        // Its captain, priest and market keeper have jobs of their own, and each remembers who did them.
        var keeper = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(keeper);
        keeper.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "keeper");
        java.util.Map<dev.primordia.core.civ.rival.Voice.Role, net.minecraft.world.entity.Entity> voices = new java.util.EnumMap<>(dev.primordia.core.civ.rival.Voice.Role.class);
        dev.primordia.core.civ.rival.VoiceJobs.seats(jobs.stream().map(java.util.Map.Entry::getValue).toList()).forEach((i, r) -> voices.put(r, people.get(jobs.get(i).getKey())));
        voices.put(dev.primordia.core.civ.rival.Voice.Role.KEEPER, keeper);
        helper.assertTrue(voices.size() == 3, "All three are to be met: " + voices.keySet());
        var brought = java.util.EnumSet.noneOf(dev.primordia.core.civ.rival.VoiceJobs.Kind.class);
        for (int round = 0; round < 12 && brought.size() < 2; round++) {
            for (var v : voices.entrySet()) {
                var r = v.getKey();
                keeper.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, city.id());
                var job = dev.primordia.neoforge.civ.rival.CityVoices.job(server, city, town, r).orElse(null);
                if (job == null) continue;
                int was = dev.primordia.neoforge.civ.rival.CityVoices.opinion(server, city, town, r), fund = dev.primordia.neoforge.money.Money.fund(server, town.id());
                p.getInventory().clearContent();
                if (job.kind() == dev.primordia.core.civ.rival.VoiceJobs.Kind.BRING) {
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, v.getValue().getId(), dev.primordia.neoforge.civ.rival.CityVoices.GIVE);
                    helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund, "Nothing is paid for nothing");
                    var goods = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(job.item()));
                    for (int left = job.count(); left > 0; left -= goods.getDefaultMaxStackSize())
                        p.getInventory().add(new net.minecraft.world.item.ItemStack(goods, Math.min(left, goods.getDefaultMaxStackSize())));
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, v.getValue().getId(), dev.primordia.neoforge.civ.rival.CityVoices.GIVE);
                    helper.assertTrue(p.getInventory().countItem(goods) == 0, "All of it is handed over");
                } else {
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, v.getValue().getId(), dev.primordia.neoforge.civ.rival.CityVoices.TAKE);
                    var to = dev.primordia.neoforge.civ.rival.CityVoices.carries(server, city, town, r).orElseThrow();
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), dev.primordia.neoforge.civ.rival.CityVoices.HAND);
                    helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund, "It isn't for anyone here");
                    keeper.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, to.id());
                    dev.primordia.neoforge.civ.rival.CityTalk.act(p, keeper.getId(), dev.primordia.neoforge.civ.rival.CityVoices.HAND);
                    helper.assertTrue(dev.primordia.neoforge.civ.rival.CityVoices.carries(server, city, town, r).isEmpty(), "It has arrived");
                }
                brought.add(job.kind());
                helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) > fund && dev.primordia.neoforge.civ.rival.CityVoices.opinion(server, city, town, r) > was, r + " pays, and thinks better of the town");
                helper.assertTrue(dev.primordia.neoforge.civ.rival.CityVoices.job(server, city, town, r).isEmpty(), "One job at a time");
                helper.assertTrue(dev.primordia.neoforge.civ.war.Recruits.view(p, city.id(), false).voices().stream().filter(x -> x.id().equals(r.id())) // a village offers fewer
                        .allMatch(x -> x.standing() == dev.primordia.neoforge.civ.rival.CityVoices.opinion(server, city, town, r)), "And offers troops by what they think");
            }
            for (int d = 0; d < 3; d++) TownSavedData.get(server).tickOnlineDay(town.id());
        }
        helper.assertTrue(brought.size() == 2, "Goods and messages both came up: " + brought);
        keeper.discard();
        people.values().forEach(net.minecraft.world.entity.Entity::discard);
        data.setShown(city.id(), 0, 0);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Two cities of a town's ring, met, near each other and with nothing of their own to do: the first strong, the second weak. */
    private static List<UUID> dealers(GameTestHelper helper, Town town) {
        var server = helper.getLevel().getServer();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        BlockPos h = helper.absolutePos(HALL);
        for (int i = 0; i < atlas.size(); i++) {
            var c = withTrait(data.get(atlas.get(i)).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER);
            c = c.grown(c.level(), i == 0 ? 80 : 12, c.buildings(), dev.primordia.core.sim.Stockpile.EMPTY.add(dev.primordia.core.sim.Resource.WEALTH, 100)).mustered();
            data.put(i < 2 ? c.at(h.getX() + 300 + 300 * i, h.getY(), h.getZ()) : c);
            data.put(data.standing(atlas.get(i), town.id(), 0).metNow());
        }
        return atlas;
    }

    /** Gifts, words, a pact, a paid raid and stopping trade, each at the chief of a rival city (exact Civilization, step 3). */
    @GameTest(template = "floor", batch = "town_dealings", timeoutTicks = 200)
    public static void aChiefDealsWithATown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var W = dev.primordia.core.sim.Resource.WEALTH;
        List<UUID> atlas = dealers(helper, town);
        var strong = data.get(atlas.get(0)).orElseThrow();
        var weak = data.get(atlas.get(1)).orElseThrow();
        java.util.function.ToIntFunction<dev.primordia.core.civ.rival.RivalCity> relation = c -> dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c, town);

        // A gift comes from the giver's purse, once a day.
        int gift = CityDealings.gifts().get(2), start = relation.applyAsInt(strong);
        helper.assertTrue(Dealings.gift(p, strong, town, 2).isEmpty() && relation.applyAsInt(strong) == start, "No money, no gift");
        dev.primordia.neoforge.money.Money.earn(p, gift * 2, "test");
        helper.assertTrue(Dealings.gift(p, strong, town, 2).isPresent() && dev.primordia.neoforge.money.Money.balance(p) == gift && relation.applyAsInt(strong) == start + 40, "The large gift: +40");
        helper.assertTrue(Dealings.gift(p, strong, town, 0).isEmpty() && dev.primordia.neoforge.money.Money.balance(p) == gift, "One gift a day");
        // By the buttons on the chief's own screen, while it stands near.
        var stand = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(stand); // tagged once it stands: city folk nobody placed are sent away as they join
        stand.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, strong.id());
        stand.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "chief");
        for (String page : List.of(dev.primordia.neoforge.civ.rival.CityTalk.GIFT, dev.primordia.neoforge.civ.rival.CityTalk.BARGAIN, dev.primordia.neoforge.civ.rival.CityTalk.HIRE,
                dev.primordia.neoforge.civ.rival.CityTalk.BACK, dev.primordia.neoforge.civ.rival.CityTalk.ROUTE)) dev.primordia.neoforge.civ.rival.CityTalk.act(p, stand.getId(), page);
        helper.assertTrue(relation.applyAsInt(strong) == start + 40 && dev.primordia.neoforge.money.Money.balance(p) == gift, "Looking through its pages does nothing");
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, stand.getId(), dev.primordia.neoforge.civ.rival.CityTalk.KIND);
        stand.discard();
        helper.assertTrue(relation.applyAsInt(strong) == start + 50, "A kind word: +10");
        // By letter from the Atlas: only to a city you have met, and nothing that takes a visit.
        int letter = dev.primordia.neoforge.civ.rival.CityTalk.LETTER, weakAt = relation.applyAsInt(weak);
        String to = dev.primordia.neoforge.civ.rival.CityTalk.to(weak.x(), weak.z());
        var cityData = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var stood = cityData.standing(weak.id(), town.id(), 0);
        cityData.put(dev.primordia.core.civ.rival.CityStanding.fresh(weak.id(), town.id(), 0));
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, letter, to);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, letter, dev.primordia.neoforge.civ.rival.CityTalk.HARD);
        helper.assertTrue(relation.applyAsInt(weak) == weakAt, "No letters to a city you have not met");
        cityData.put(stood.metNow());
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, letter, to);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, letter, dev.primordia.neoforge.civ.rival.CityTalk.BARGAIN);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, letter, dev.primordia.neoforge.civ.rival.CityTalk.KIND);
        helper.assertTrue(relation.applyAsInt(weak) == weakAt + 10, "A kind word by letter: +10, now " + relation.applyAsInt(weak) + " from " + weakAt);
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, weak.id(), town.id(), -10, "test");
        cityData.put(stood);
        helper.assertTrue(Dealings.word(p, strong, town, false).isEmpty(), "One word a day");

        // A pact, bargained for: a treaty stands, and the other city takes it as war.
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, strong.id(), town.id(), 100, "test");
        int fund = dev.primordia.neoforge.money.Money.fund(server, town.id());
        helper.assertTrue(CivilizationGameTests.war(p, strong, town, weak) && dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund, "A friend goes to war for nothing");
        helper.assertTrue(data.existing(strong.id(), town.id()).orElseThrow().treaty() && Dealings.pact(server, strong.id(), town.id()).filter(o -> o.id().equals(weak.id())).isPresent(), "A pact against the weak city");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Opinions.of(server, weak.id(), town.id()) <= -40, "which counts it as our war");
        long today = dev.primordia.neoforge.clock.WorldClock.day(server);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalActs.act(server, data.get(strong.id()).orElseThrow(), today), "At war, it acts");
        helper.assertTrue(data.get(weak.id()).orElseThrow().amount(W) == 80, "and raids the weak city: " + data.get(weak.id()).orElseThrow().amount(W));

        // Breaking it costs money and 50 relation.
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), CityDealings.breakCost(), "test");
        fund = dev.primordia.neoforge.money.Money.fund(server, town.id());
        int before = relation.applyAsInt(strong);
        helper.assertTrue(Dealings.breakPact(p, strong, town).isPresent() && dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund - CityDealings.breakCost(), "Breaking it is paid for");
        helper.assertTrue(relation.applyAsInt(strong) <= before - 50 + 10 && !data.existing(strong.id(), town.id()).orElseThrow().treaty() && Dealings.pact(server, strong.id(), town.id()).isEmpty(), "and remembered");

        // A paid raid goes at dawn; one that can't gives the money back.
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, strong.id(), town.id(), 100, "test");
        int price = CityDealings.tribute(strong.level());
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), price * 2, "test");
        fund = dev.primordia.neoforge.money.Money.fund(server, town.id());
        helper.assertTrue(Dealings.hire(p, strong, town, weak.id()).isPresent() && dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund - price, "The raid is paid for");
        helper.assertTrue(Dealings.hire(p, strong, town, weak.id()).isEmpty(), "Once at a time");
        Dealings.forTestsHiredRaids(server);
        helper.assertTrue(data.get(weak.id()).orElseThrow().amount(W) == 64, "A fifth of its stores go: " + data.get(weak.id()).orElseThrow().amount(W));
        helper.assertTrue(Dealings.hire(p, strong, town, weak.id()).isPresent(), "Paid again");
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, weak.id(), town.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 100);
        Dealings.forTestsHiredRaids(server);
        helper.assertTrue(data.get(weak.id()).orElseThrow().amount(W) == 64 && dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund - price, "A city a town holds is never raided for pay: the money comes back");

        // Trade stopped: crews stay home and nothing robs them; started again, they go.
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 2500, "debug");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, strong.id()) && Dealings.trade(p, strong, town, true).isPresent() && Dealings.paused(server, strong.id(), town.id()), "Trade stops");
        helper.assertTrue(Dealings.trade(p, strong, town, true).isEmpty() && Dealings.trade(p, strong, town, false).isPresent() && !Dealings.paused(server, strong.id(), town.id()), "and starts again");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A city of this test's own, far from every other test's ring, so tests running beside it never share it. */
    private static dev.primordia.core.civ.rival.RivalCity ownCity(GameTestHelper helper, Town town, dev.primordia.core.civ.rival.RivalCity like,
                                                                 dev.primordia.core.civ.rival.RivalTrait trait, int i) {
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(helper.getLevel().getServer());
        BlockPos h = helper.absolutePos(HALL);
        var c = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), like.name() + " " + i, like.species(), like.colour(), trait, like.dim(),
                h.getX() + 40000 + i * 1000, h.getY(), h.getZ(), 1, 1, like.citizens(), like.buildings(), like.stock(), 0, -1,
                like.wants(), like.speciality(), 0, 0, true);
        data.put(c);
        data.addToAtlas(town.id(), c.id());
        data.put(data.standing(c.id(), town.id(), 0).metNow());
        return c;
    }

    /** A chief's favour in its city's own way, its news, and a held city's chief giving for nothing (playtest 24 Dec). */
    @GameTest(template = "floor", batch = "town_favours", timeoutTicks = 200)
    public static void aChiefGrantsFavours(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Kindmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var like = data.get(dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0)).orElseThrow();
        var merchant = ownCity(helper, town, like, dev.primordia.core.civ.rival.RivalTrait.MERCHANT, 0);
        var builder = ownCity(helper, town, like, dev.primordia.core.civ.rival.RivalTrait.BUILDER, 1);
        var martial = ownCity(helper, town, like, dev.primordia.core.civ.rival.RivalTrait.MARTIAL, 2);
        var hermit = ownCity(helper, town, like, dev.primordia.core.civ.rival.RivalTrait.HERMIT, 3);
        var held = ownCity(helper, town, like, dev.primordia.core.civ.rival.RivalTrait.MERCHANT, 4);
        java.util.function.ToIntFunction<dev.primordia.core.civ.rival.RivalCity> relation = c -> dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c, town);
        java.util.function.BiConsumer<dev.primordia.core.civ.rival.RivalCity, Integer> setRelation = (c, to) ->
                dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, c.id(), town.id(), to - relation.applyAsInt(c), "test");

        // A Merchant chief lends coin, only once it thinks well of the town, and not again for three days.
        setRelation.accept(merchant, 20);
        int fund = dev.primordia.neoforge.money.Money.fund(server, town.id());
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.Favours.ask(p, merchant, town) && dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund, "No favour from a chief that isn't warm");
        setRelation.accept(merchant, 60);
        int purse = dev.primordia.core.civ.rival.ChiefFavours.purse(merchant.level(), false);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Favours.ask(p, merchant, town) && dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund + purse, "A warm Merchant pays the fund " + purse);
        helper.assertTrue(relation.applyAsInt(merchant) == 60 - dev.primordia.core.civ.rival.ChiefFavours.COST, "Asking spends a little goodwill");
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.Favours.ask(p, merchant, town), "Not again the same day");
        for (int i = 0; i < dev.primordia.core.civ.rival.ChiefFavours.REST_DAYS; i++) towns.tickOnlineDay(town.id());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Favours.refusal(server, merchant, town).isEmpty(), "Three days on, it may be asked again");

        // A close Builder chief sends materials, by the button on its own screen.
        setRelation.accept(builder, 90);
        long materials = towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
        var stand = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(stand);
        stand.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, builder.id());
        stand.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "chief");
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, stand.getId(), dev.primordia.neoforge.civ.rival.CityTalk.NEWS);
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, stand.getId(), dev.primordia.neoforge.civ.rival.CityTalk.FAVOUR);
        stand.discard();
        helper.assertTrue(towns.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == materials + dev.primordia.core.civ.rival.ChiefFavours.masons(true),
                "A close Builder sends " + dev.primordia.core.civ.rival.ChiefFavours.masons(true) + " materials");

        // A Martial chief's soldiers meet the next raid on the road, once.
        setRelation.accept(martial, 50);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Favours.ask(p, martial, town), "A warm Martial chief lends soldiers");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Favours.meetRaid(server, town, "Raiders") == dev.primordia.core.civ.rival.ChiefFavours.soldiers(false), "They stop two raiders");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Favours.meetRaid(server, town, "Raiders") == 0, "and go home");

        // A Hermit chief tells where the nearest city is that the town hasn't found.
        setRelation.accept(hermit, 50);
        data.put(dev.primordia.core.civ.rival.CityStanding.fresh(builder.id(), town.id(), 0));
        var unmet = dev.primordia.neoforge.civ.rival.Favours.unmet(server, town);
        helper.assertTrue(!unmet.isEmpty(), "A city the town hasn't found: " + dev.primordia.neoforge.civ.rival.Favours.refusal(server, hermit, town));
        var nearest = unmet.get(0);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Favours.ask(p, hermit, town) && data.existing(nearest.id(), town.id()).orElseThrow().met(), "The Hermit puts the nearest on the Atlas");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Favours.refusal(server, hermit, town).isPresent(), "and then rests");

        // News: an opening in the chief's voice, then what it heard.
        List<String> news = dev.primordia.neoforge.civ.rival.Favours.news(server, merchant, town);
        helper.assertTrue(news.size() >= 2 && news.get(0).equals(dev.primordia.core.civ.rival.ChiefFavours.newsOpening(dev.primordia.core.civ.rival.RivalTrait.MERCHANT)), "News: " + news);

        // A held city's chief gives at full strength and for nothing, however it once felt.
        setRelation.accept(held, -20);
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, held.id(), town.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 100);
        var heldNow = data.get(held.id()).orElseThrow();
        var why = dev.primordia.neoforge.civ.rival.Favours.refusal(server, heldNow, town);
        fund = dev.primordia.neoforge.money.Money.fund(server, town.id());
        int large = dev.primordia.core.civ.rival.ChiefFavours.purse(heldNow.level(), true);
        boolean asked = dev.primordia.neoforge.civ.rival.Favours.ask(p, heldNow, town);
        int now = dev.primordia.neoforge.money.Money.fund(server, town.id());
        helper.assertTrue(asked && now == fund + large, "A held " + heldNow.trait() + " pays the large sum " + large + ": " + why + ", " + fund + " to " + now);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A town makes a trade agreement with a ruler, by asking or by an offer: visits to a city it holds pay its fund, and an attack ends it. */
    @GameTest(template = "floor", batch = "town_dealings", timeoutTicks = 200)
    public static void aTownMakesATradeAgreement(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        List<UUID> atlas = dealers(helper, town);
        for (UUID id : atlas) dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server).putNemesis(id, null, 100, 1);
        var ruler = data.get(dev.primordia.neoforge.civ.rival.Civilizations.seat(server, atlas.get(0))).orElseThrow();
        var h = helper.absolutePos(HALL);
        ruler = ruler.at(h.getX() + 300, h.getY(), h.getZ());
        data.put(ruler);
        UUID side = dev.primordia.neoforge.civ.rival.TradeAgreements.land(server, ruler.id());
        java.util.function.ToIntFunction<dev.primordia.core.civ.rival.RivalCity> relation = c -> dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c, town);

        // Too much richer than the town, it says no and why; as rich, it says yes.
        for (var c : data.all()) if (dev.primordia.neoforge.civ.rival.Civilizations.together(server, c.id(), side) || c.id().equals(ruler.id())) data.put(c.grown(5, c.citizens(), c.buildings(), c.stock()));
        var rich = data.get(ruler.id()).orElseThrow();
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, rich.id(), town.id(), 60, "test");
        var no = dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsRefusal(p, rich, town);
        helper.assertTrue(no.isPresent() && dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsAsk(p, rich, town).isEmpty(), "Refused, with the reason: " + no);
        for (UUID id : atlas) data.put(data.get(id).map(c -> c.grown(1, c.citizens(), c.buildings(), c.stock())).orElseThrow());
        ruler = data.get(ruler.id()).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsAsk(p, ruler, town).filter(r -> r == dev.primordia.core.civ.rival.ChiefTalk.Reply.TRADES).isPresent(),
                "It agrees: " + dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsRefusal(p, ruler, town));
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsBetween(server, town.id(), side), "It stands");

        // The town fights it after all.
        int before = relation.applyAsInt(ruler);
        Dealings.forTestsAttacked(server, ruler.id(), town.id());
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsBetween(server, town.id(), side) && relation.applyAsInt(ruler) <= before - 50, "Broken, for 50: " + before + " to " + relation.applyAsInt(ruler));

        // Later it comes with an offer of its own.
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, ruler.id(), town.id(), 60, "test");
        dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsDawn(server, java.util.Set.of(ruler.id()), town.id(), () -> 0);
        var offer = Offers.open(server, town).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("It offers one"));
        helper.assertTrue(offer.kind() == CityOffers.Kind.TRADE && offer.by().id().equals(ruler.id()), "An offer: " + offer);
        Dealings.dawn(server, town, false);
        offer = Offers.open(server, town).orElseThrow();
        helper.assertTrue(offer.left() == CityOffers.days() - 1, "It waits");
        before = relation.applyAsInt(ruler);
        helper.assertTrue(Offers.answer(p, offer, town, Offers.Answer.BARGAIN).isEmpty() && Offers.answer(p, offer, town, Offers.Answer.REFUSE).isPresent() && relation.applyAsInt(ruler) == before && Offers.open(server, town).isEmpty(), "A no costs nothing");
        dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsDawn(server, java.util.Set.of(ruler.id()), town.id(), () -> 0);
        helper.assertTrue(Offers.answer(p, Offers.open(server, town).orElseThrow(), town, Offers.Answer.ACCEPT).isPresent() && dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsBetween(server, side, town.id()), "Accepted");

        // A caravan of its side comes to a city the town holds.
        UUID held = atlas.stream().filter(id -> !dev.primordia.neoforge.civ.rival.TradeAgreements.land(server, id).equals(side) && !dev.primordia.neoforge.civ.rival.FreeCities.is(server, id)).findFirst().orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, held, town.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 100), "A city of its own");
        var caravan = dev.primordia.neoforge.civ.war.Roamers.forTestsCaravan(server, ruler.id(), held, ruler.x(), ruler.z(), Map.of());
        int fund = dev.primordia.neoforge.money.Money.fund(server, town.id());
        dev.primordia.neoforge.civ.rival.Caravans.arrive(server, caravan, data.get(held).orElseThrow());
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == fund + dev.primordia.core.civ.CivTuning.money(100), "100 for the visit: " + (dev.primordia.neoforge.money.Money.fund(server, town.id()) - fund));
        dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, java.util.Set.copyOf(atlas));
        dev.primordia.neoforge.civ.rival.TradeAgreements.forTestsForget(server, java.util.Set.of(side, town.id()));
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Cities come with offers of their own, and are pleased when the town fights their enemy. */
    @GameTest(template = "floor", batch = "town_dealings", timeoutTicks = 200)
    public static void citiesComeToATownWithOffers(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        dev.primordia.neoforge.money.Money.forget(p.server, p.getUUID(), town.id()); // from an empty fund
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var acts = dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server);
        var towns = TownSavedData.get(server);
        List<UUID> atlas = dealers(helper, town);
        var friend = data.get(atlas.get(0)).orElseThrow();
        var foe = data.get(atlas.get(1)).orElseThrow();
        for (UUID id : atlas) acts.putNemesis(id, null, 100, 1);
        java.util.function.ToIntFunction<dev.primordia.core.civ.rival.RivalCity> relation = c -> dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c, town);

        // A pact against a city both dislike: only once the town has a second city.
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, foe.id(), town.id(), -40, "test");
        acts.putNemesis(friend.id(), foe.id(), 100, 1);
        Offers.forTestsAsk(server, town);
        helper.assertTrue(Offers.open(server, town).isEmpty(), "Nobody offers a town with one city a pact");
        UUID held = atlas.stream().skip(2).filter(id -> !dev.primordia.neoforge.civ.rival.FreeCities.is(server, id)).findFirst().orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, held, town.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 100), "A second city");
        Offers.forTestsAsk(server, town);
        var offer = Offers.open(server, town).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("It offers a pact"));
        helper.assertTrue(offer.kind() == CityOffers.Kind.PACT && offer.by().id().equals(friend.id()) && offer.about().id().equals(foe.id()), "Against its enemy: " + offer);
        Dealings.dawn(server, town, true);
        helper.assertTrue(Offers.open(server, town).orElseThrow().left() == CityOffers.days() - 1 && Dealings.demand(server, town.id()).isEmpty(), "It waits, and nobody else asks for anything");
        int before = relation.applyAsInt(friend);
        helper.assertTrue(Offers.answer(p, offer, town, Offers.Answer.ACCEPT).isEmpty(), "An old copy of it is no longer good");
        helper.assertTrue(Offers.answer(p, Offers.open(server, town).orElseThrow(), town, Offers.Answer.ACCEPT).filter(r -> r == dev.primordia.core.civ.rival.ChiefTalk.Reply.PACT).isPresent(), "Accepted");
        helper.assertTrue(Dealings.pact(server, friend.id(), town.id()).filter(o -> o.id().equals(foe.id())).isPresent() && Offers.open(server, town).isEmpty()
                && dev.primordia.neoforge.money.Money.fund(server, town.id()) == Dealings.pactPays(server), "The pact stands and is paid for");
        // The town has declared war on its enemy by it.
        helper.assertTrue(relation.applyAsInt(friend) == before + 15, "Which pleases it: " + before + " to " + relation.applyAsInt(friend));
        for (int i = 0; i < 5; i++) towns.tickOnlineDay(town.id());
        helper.assertTrue(relation.applyAsInt(friend) == before, "For five days");
        for (int i = 0; i < 5; i++) towns.tickOnlineDay(town.id());

        // The foe dislikes the town, and wants it to stop trading with its enemy.
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 2500, "debug");
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, friend.id(), town.id(), 60, "test");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, friend.id()), "A trade route");
        Offers.forTestsAsk(server, town);
        offer = Offers.open(server, town).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("It wants the trade stopped"));
        helper.assertTrue(offer.kind() == CityOffers.Kind.STOP && offer.by().id().equals(foe.id()) && offer.about().id().equals(friend.id()), "With its enemy: " + offer);
        int at = relation.applyAsInt(foe);
        helper.assertTrue(Offers.answer(p, offer, town, Offers.Answer.REFUSE).isPresent() && relation.applyAsInt(foe) == at - 10, "Refused: -10");
        Offers.forTestsAsk(server, town);
        helper.assertTrue(Offers.open(server, town).isEmpty(), "It doesn't ask again at once");
        for (int i = 0; i < 6; i++) towns.tickOnlineDay(town.id());
        Offers.forTestsAsk(server, town);
        at = relation.applyAsInt(foe);
        // By letter, as a demand for tribute is answered.
        int letter = dev.primordia.neoforge.civ.rival.CityTalk.LETTER;
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, letter, dev.primordia.neoforge.civ.rival.CityTalk.to(foe.x(), foe.z()));
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, letter, dev.primordia.neoforge.civ.rival.CityTalk.YES);
        helper.assertTrue(Dealings.paused(server, friend.id(), town.id()) && relation.applyAsInt(foe) == at + 10, "Trade stops: +10, now " + relation.applyAsInt(foe) + " from " + at);
        helper.assertTrue(Dealings.trade(p, friend, town, false).isPresent() && relation.applyAsInt(foe) == at + 10 - 30, "Trading again so soon breaks a promise: " + relation.applyAsInt(foe));

        // Left unanswered, it counts as a no.
        for (int i = 0; i < 6; i++) towns.tickOnlineDay(town.id());
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, foe.id(), town.id(), -30 - relation.applyAsInt(foe), "test");
        Offers.forTestsAsk(server, town);
        helper.assertTrue(Offers.open(server, town).isPresent(), "It asks once more");
        at = relation.applyAsInt(foe);
        for (int i = 0; i < CityOffers.days(); i++) Dealings.dawn(server, town, false);
        helper.assertTrue(Offers.open(server, town).isEmpty() && relation.applyAsInt(foe) == at - 10, "No answer is a no: " + at + " to " + relation.applyAsInt(foe));
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A hostile, stronger city demands tribute; the last cities surrender, but for one another town stands by. */
    @GameTest(template = "floor", batch = "town_dealings", timeoutTicks = 200)
    public static void tributeIsDemandedAndTheLastCitiesSurrender(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        dev.primordia.neoforge.money.Money.forget(p.server, p.getUUID(), town.id()); // from an empty fund
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        List<UUID> atlas = dealers(helper, town);
        var strong = data.get(atlas.get(0)).orElseThrow();
        java.util.function.IntSupplier relation = () -> dev.primordia.neoforge.civ.rival.RivalCities.relation(server, strong, town);

        Dealings.dawn(server, town, true);
        helper.assertTrue(Dealings.demand(server, town.id()).isEmpty(), "Nobody hostile, no demand");
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, strong.id(), town.id(), -70, "test");
        Dealings.dawn(server, town, false);
        helper.assertTrue(Dealings.demand(server, town.id()).isEmpty(), "None with raids off");
        Dealings.dawn(server, town, true);
        helper.assertTrue(Dealings.demand(server, town.id()).filter(c -> c.id().equals(strong.id())).isPresent(), "The strong city demands tribute");
        helper.assertTrue(Dealings.payTribute(p, strong, town).isEmpty(), "It takes money to pay");
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), CityDealings.tribute(strong.level()), "test");
        helper.assertTrue(Dealings.payTribute(p, strong, town).isPresent() && dev.primordia.neoforge.money.Money.fund(server, town.id()) == 0 && Dealings.truce(server, strong.id(), town.id()), "Paid, it leaves the town be");
        Dealings.dawn(server, town, true);
        helper.assertTrue(Dealings.demand(server, town.id()).isEmpty(), "and asks for nothing");
        for (int i = 0; i < 3; i++) towns.tickOnlineDay(town.id());
        helper.assertTrue(!Dealings.truce(server, strong.id(), town.id()), "for three days");
        Dealings.dawn(server, town, true);
        int was = relation.getAsInt();
        for (int i = 0; i < CityDealings.demandDays(); i++) {
            helper.assertTrue(Dealings.demand(server, town.id()).isPresent(), "It waits for its answer on day " + i);
            Dealings.dawn(server, town, true);
        }
        helper.assertTrue(Dealings.demand(server, town.id()).isEmpty() && relation.getAsInt() == Math.max(-100, was - 10), "No answer is a no: " + was + " to " + relation.getAsInt());
        Dealings.dawn(server, town, true);
        helper.assertTrue(Dealings.demand(server, town.id()).isEmpty(), "It asked once");

        // Surrender: three quarters held, most of them by influence.
        List<UUID> ring = new java.util.ArrayList<>(atlas);
        ring.removeIf(id -> dev.primordia.neoforge.civ.rival.FreeCities.is(server, id));
        int need = (int) Math.ceil(ring.size() * 0.75);
        helper.assertTrue(ring.size() - need >= 1, "Some cities are left over: " + ring.size());
        for (int i = 0; i < need; i++) dev.primordia.neoforge.civ.rival.RivalCities.join(server, ring.get(i), town.id(),
                i == 0 ? dev.primordia.core.civ.rival.HeldKind.PARTNER : dev.primordia.core.civ.rival.HeldKind.KINDRED, 100);
        UUID last = ring.get(ring.size() - 1), friend = UUID.randomUUID();
        data.put(data.standing(last, friend, 0).withTreaty(true));
        for (int i = 0; i < 4; i++) {
            towns.tickOnlineDay(town.id());
            dev.primordia.neoforge.civ.rival.RivalCities.forTestsMopUp(server, town);
        }
        helper.assertTrue(!data.standing(last, town.id(), 0).holds(), "A city another town stands by doesn't surrender");
        data.put(data.standing(last, friend, 0).withTreaty(false));
        dev.primordia.neoforge.civ.rival.RivalCities.forTestsMopUp(server, town);
        var s = data.standing(last, town.id(), 0);
        helper.assertTrue(s.held().filter(h -> h.kind() == dev.primordia.core.civ.rival.HeldKind.JOINED).isPresent(), "Alone, it does");
        helper.assertTrue(Dealings.mark(s) == dev.primordia.core.civ.SpireRules.Mark.LANTERN, "under the banner of the route used most");
        data.forgetTown(friend);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_trade_deals", timeoutTicks = 200)
    public static void tradeContractsLeadToAnOffer(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        dev.primordia.neoforge.money.Money.forget(p.server, p.getUUID(), town.id()); // from an empty fund
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        var city = data.get(cityId).orElseThrow();
        city = city.withWants(java.util.List.of("minecraft:wheat", "minecraft:sand", "minecraft:leather"), "minecraft:clay_ball", city.wantsDay());
        // A Builder: a Hermit would refuse the route at a neutral relation, and other traits change the numbers.
        city = new dev.primordia.core.civ.rival.RivalCity(city.id(), city.name(), city.species(), city.colour(), dev.primordia.core.civ.rival.RivalTrait.BUILDER,
                city.dim(), city.x(), city.y(), city.z(), city.ringLevel(), city.level(), city.citizens(), city.buildings(), city.stock(),
                0, -1, city.wants(), city.speciality(), city.wantsDay(), city.lastDay(), city.met());
        data.put(city);
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 10000, "debug");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.open(p, cityId), "The route opens");
        dev.primordia.neoforge.civ.rival.TradeRoutes.arriveForTest(p, town, cityId, 100, 0, 100); // a rail: 3 a day

        dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, cityId, town.id(), dev.primordia.core.civ.rival.Bar.TRADE, 30, "test");
        dev.primordia.neoforge.civ.rival.TradeDeals.dayPass(server, town);
        var c1 = dev.primordia.neoforge.civ.rival.TradeDeals.current(server, cityId, town.id()).orElseThrow();
        helper.assertTrue(c1.tier() == 1 && c1.item().equals("minecraft:wheat") && c1.need() == 48, "At 25: a bulk order of wheat");
        for (int k = 0; k < 3; k++) dev.primordia.neoforge.civ.rival.TradeRoutes.deliver(server, cityId, town, "minecraft:wheat");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeDeals.done(server, cityId, town.id(), 1)
                && dev.primordia.neoforge.civ.rival.TradeDeals.current(server, cityId, town.id()).isEmpty(), "Three crates keep it");

        // Buying it: not before the Trade bar is full, one offer a day, and a refusal costs nothing.
        var before = dev.primordia.neoforge.money.Money.fund(server, town.id());
        dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, cityId, town.id(), Bar.TRADE, 99, "test");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeDeals.offerRefusal(p, city, town, 1).equals(Optional.of(CityPrice.Refusal.NOT_FULL)), "Not for sale at 99");
        dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, cityId, town.id(), Bar.TRADE, 100, "test");
        helper.assertTrue(!data.existing(cityId, town.id()).orElseThrow().holds(), "A full Trade bar alone doesn't win it");
        emptyFund(server, town.id());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeDeals.offer(p, city, town, 4).isEmpty(), "Nor does an offer nobody can pay");
        int purse = CityPrice.offers().get(4);
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), purse, "test");
        // A city this large is at the most any goes for, so the lowest offer is far too low.
        city = city.grown(10, city.citizens(), java.util.Collections.nCopies(30, dev.primordia.core.civ.TownBuilding.HOUSE), city.stock()).mustered();
        data.put(city);
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), CityPrice.offers().get(4) - purse + 1, "test");
        int held = dev.primordia.neoforge.money.Money.fund(server, town.id());
        int relation = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, town);
        // The table: five sums, and never the price.
        var ruler = new net.minecraft.world.entity.decoration.ArmorStand(helper.getLevel(), p.getX(), p.getY(), p.getZ());
        helper.getLevel().addFreshEntity(ruler);
        ruler.getPersistentData().putUUID(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_CITY, cityId);
        ruler.getPersistentData().putString(dev.primordia.neoforge.civ.rival.RivalCityWorld.TAG_ROLE, "chief");
        var table = dev.primordia.neoforge.civ.rival.CityTalk.offers(p, city, town, ruler, null);
        helper.assertTrue(table.no().isEmpty() && table.refused() == -1 && table.hint() == -1 && table.fund() == held && table.offers().equals(CityPrice.offers()) && !table.sold(), "Any of the five can be offered: " + table);
        var bytes = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
        dev.primordia.neoforge.network.CityOfferPayload.STREAM_CODEC.encode(bytes, table);
        helper.assertTrue(dev.primordia.neoforge.network.CityOfferPayload.STREAM_CODEC.decode(bytes).equals(table) && bytes.readableBytes() == 0, "It arrives as it was sent");
        var talk = new dev.primordia.neoforge.network.CityTalkPayload(1, "c", net.minecraft.network.chat.Component.literal("t"), net.minecraft.network.chat.Component.literal("s"), List.of(), List.of(), 34, List.of("+20 a gift"),
                Optional.of(new dev.primordia.neoforge.network.CityTalkPayload.Seat("Illi", "Ruler", city.name(), "City, level 3.")), List.of(new dev.primordia.neoforge.network.CityTalkPayload.Tile("gift", "gift:1", "2,000", "+20", "Standing goes from 34 to 54.", "Give 2,000", true)));
        dev.primordia.neoforge.network.CityTalkPayload.STREAM_CODEC.encode(bytes, talk);
        helper.assertTrue(dev.primordia.neoforge.network.CityTalkPayload.STREAM_CODEC.decode(bytes).equals(talk) && bytes.readableBytes() == 0, "And so does a talk with a ruler");
        dev.primordia.neoforge.civ.rival.CityTalk.act(p, ruler.getId(), dev.primordia.neoforge.civ.rival.CityTalk.PRICE);
        helper.assertTrue(data.existing(cityId, town.id()).orElseThrow().bar(Bar.TRADE) == 100, "Sitting down costs nothing");
        var low = dev.primordia.neoforge.civ.rival.TradeDeals.offer(p, city, town, 0).orElseThrow();
        table = dev.primordia.neoforge.civ.rival.CityTalk.offers(p, city, town, ruler, low);
        helper.assertTrue(table.refused() == 0 && !table.no().isEmpty() && table.mood() == dev.primordia.neoforge.network.CityOfferPayload.REFUSED, "The refusal is on the table, and why there is no second offer yet");
        helper.assertTrue(low == CityPrice.Answer.INSULT, "The least offer for a great city is an insult: " + low);
        var s = data.existing(cityId, town.id()).orElseThrow();
        helper.assertTrue(!s.holds() && s.bar(Bar.TRADE) == 50 && dev.primordia.neoforge.money.Money.fund(server, town.id()) == held, "Refused: no money gone, but the bar falls to 50");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, town) == Math.max(-100, relation - 30), "But it thinks less of the town");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeDeals.offerRefusal(p, city, town, 1).equals(Optional.of(CityPrice.Refusal.NOT_FULL)), "It has to be won back before the next offer");
        // A sale that can't go through gives the money back: this city left the world's records.
        var gone = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), city.name(), city.species(), city.colour(), city.trait(), city.dim(), city.x(), city.y(), city.z(),
                city.ringLevel(), city.level(), city.citizens(), city.buildings(), city.stock(), 0, -1, city.wants(), city.speciality(), city.wantsDay(), city.lastDay(), city.met());
        dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, gone.id(), town.id(), Bar.TRADE, 100, "test");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeDeals.offerRefusal(p, gone, town, 1).isEmpty()
                && dev.primordia.neoforge.civ.rival.TradeDeals.offer(p, gone, town, 4).isEmpty(), "It can't join, so there is no sale");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == held, "And the fund has its money back");
        data.forgetCity(gone.id());
        dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, cityId, town.id(), Bar.TRADE, 100, "test");
        int price = CityPrice.offers().get(4);
        relation = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, town);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeDeals.offer(p, city, town, 4).orElseThrow()== CityPrice.Answer.GENEROUS, "The highest offer buys it");
        ruler.discard();
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, town) >= Math.min(100, relation + 60), "And 16,000 over the price is remembered");
        s = data.existing(cityId, town.id()).orElseThrow();
        helper.assertTrue(s.held().map(h -> h.kind() == dev.primordia.core.civ.rival.HeldKind.PARTNER).orElse(false) && s.loyalty() == 100, "It joins as a Partner");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == held - price && before > 0, "And the town's fund, which the crates had started, paid the price");

        dev.primordia.neoforge.money.Money.forget(server, p.getUUID(), town.id());
        cleanUp(helper, tribe);
        helper.succeed();
    }
    /** A guard wears what its town hands it, by smaller numbers than a player's, and wears it down (vanilla bridges, idea 9). */
    @GameTest(template = "floor", batch = "town_guards", timeoutTicks = 200)
    public static void guardsWearGivenGear(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Ironmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(5, 1, 1));
        helper.setBlock(new BlockPos(5, 1, 1), dev.primordia.neoforge.civ.war.GuardPosts.GUARD_POST.get().defaultBlockState());
        var plot = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_WEST, 1, 0);
        TownSavedData.get(server).addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.BARRACKS, plot, UUID.randomUUID(), true));
        dev.primordia.neoforge.civ.war.GuardPosts.placed(p, at);
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 1));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        c.setNoAi(true);
        Tribe now = TribeSavedData.get(server).get(tribe.id()).orElseThrow();
        List<dev.primordia.core.tribe.TribeMember> members = new java.util.ArrayList<>(now.members());
        members.add(new dev.primordia.core.tribe.TribeMember(c.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, dev.primordia.core.sim.Roles.GUARD, members.size() + 1));
        TribeSavedData.get(server).put(new Tribe(now.id(), now.chief(), now.name(), now.totem(), now.copy(), now.food(), members, now.dens(), now.larders(),
                now.claimRadius(), now.freeHatched(), now.nextFreeHatch(), now.starvingDays(), now.foundedDay(), now.joinCounter()));
        dev.primordia.neoforge.civ.war.GuardPosts.forTestsMan(level, town);
        helper.assertTrue(dev.primordia.neoforge.vanilla.GuardGearing.mayGear(p, c), "Your own town's guard takes gear");

        var A = net.minecraft.world.entity.ai.attributes.Attributes.ARMOR;
        var D = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        double body = c.getAttribute(A).getBaseValue(), attack = c.getAttributeValue(D);
        dev.primordia.neoforge.vanilla.GuardGearing.give(p, c, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET), net.minecraft.world.entity.EquipmentSlot.HEAD);
        dev.primordia.neoforge.vanilla.GuardGearing.give(p, c, new ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE), net.minecraft.world.entity.EquipmentSlot.CHEST);
        helper.assertTrue(dev.primordia.neoforge.vanilla.GuardGearing.slotFor(new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD)) == null, "It takes no sword");
        p.moveTo(at.getX() + 0.5, at.getY() + 40, at.getZ() + 0.5); // out of reach of the sword, also when the town's own sweep comes first
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD)); // from before
        double want = body + dev.primordia.core.civ.war.GuardGear.armourBonus(body, 8);
        helper.runAfterDelay(2, () -> { // the items' own modifiers land on the guard's next tick
        helper.assertTrue(Math.abs(c.getAttributeValue(A) - want) < 1e-6, "Diamond counts as iron, half against the body: " + c.getAttributeValue(A) + " not " + want);
        helper.assertTrue(c.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS) < 1e-6, "and no toughness");
        dev.primordia.neoforge.civ.war.GuardPosts.forTestsMan(level, town);
        helper.assertTrue(c.getMainHandItem().is(net.minecraft.world.item.Items.DIAMOND_SWORD), "With nobody near to take it, an old sword stays in its hand");
        helper.assertTrue(Math.abs(c.getAttributeValue(D) - attack) < 1e-6, "and adds nothing: " + c.getAttributeValue(D) + " from " + attack);
        p.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        dev.primordia.neoforge.civ.war.GuardPosts.forTestsMan(level, town);
        helper.assertTrue(c.getMainHandItem().isEmpty() && p.getInventory().countItem(net.minecraft.world.item.Items.DIAMOND_SWORD) == 1, "Someone of the town comes near and has it back");
        helper.assertTrue(Math.abs(c.getAttributeValue(A) - want) < 1e-6, "and a guard sweep keeps it so");

        var zombie = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        zombie.setNoAi(true);
        c.invulnerableTime = 0;
        c.hurt(level.damageSources().mobAttack(zombie), 2);
        helper.assertTrue(c.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).getDamageValue() == 3, "Each blow wears it by 3");

        ServerPlayer other = TestPlayers.mock(helper);
        helper.assertFalse(dev.primordia.neoforge.vanilla.GuardGearing.mayGear(other, c), "Someone else's guard takes nothing from you");
        helper.succeed();
        });
    }

    /** Guard posts need a Barracks; a guard fights with its body alone and gives back old weapons; a downed guard gets up once. */
    @GameTest(template = "floor", batch = "town_guards", timeoutTicks = 200)
    public static void guardPostsHoldBareGuards(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var towns = TownSavedData.get(server);
        var posts = dev.primordia.neoforge.civ.war.GuardPosts.Data.get(server);
        dev.primordia.neoforge.civ.war.Garrisons.forTestsLand(town.id(), ""); // the floor is plains: this is about the common troops
        BlockPos at = helper.absolutePos(new BlockPos(5, 1, 1));
        helper.setBlock(new BlockPos(5, 1, 1), dev.primordia.neoforge.civ.war.GuardPosts.GUARD_POST.get().defaultBlockState());

        dev.primordia.neoforge.civ.war.GuardPosts.placed(p, at);
        helper.assertTrue(posts.of(town.id()).isEmpty(), "No Barracks, no guard posts");
        var plot = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.SOUTH_WEST, 1, 0);
        towns.addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.BARRACKS, plot, UUID.randomUUID(), true));
        helper.assertTrue(dev.primordia.neoforge.civ.war.GuardPosts.cap(server, town) == 4, "A Barracks gives 4 posts");
        dev.primordia.neoforge.civ.war.GuardPosts.placed(p, at);
        helper.assertTrue(posts.of(town.id()).size() == 1, "With a Barracks the post counts");

        // A shield hung on it before posts stopped taking weapons goes back to someone of the town.
        level.setBlockAndUpdate(at, level.getBlockState(at).setValue(dev.primordia.neoforge.civ.war.GuardPostBlock.HUNG, dev.primordia.neoforge.civ.war.GuardPostBlock.Hung.SHIELD));
        p.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);

        // A tribe guard takes the post.
        dev.primordia.neoforge.entity.CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 1));
        c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        Tribe now = TribeSavedData.get(server).get(tribe.id()).orElseThrow();
        java.util.List<dev.primordia.core.tribe.TribeMember> members = new java.util.ArrayList<>(now.members());
        members.add(new dev.primordia.core.tribe.TribeMember(c.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, dev.primordia.core.sim.Roles.GUARD, members.size() + 1));
        now = new Tribe(now.id(), now.chief(), now.name(), now.totem(), now.copy(), now.food(), members, now.dens(), now.larders(),
                now.claimRadius(), now.freeHatched(), now.nextFreeHatch(), now.starvingDays(), now.foundedDay(), now.joinCounter());
        TribeSavedData.get(server).put(now);
        dev.primordia.neoforge.civ.war.GuardPosts.forTestsMan(level, town);
        helper.assertTrue(c.work.job() == dev.primordia.core.work.Job.GUARD && c.work.post().filter(at::equals).isPresent(), "The guard holds the post");
        helper.assertTrue(dev.primordia.neoforge.civ.war.GuardPosts.kitOf(c).orElse(null) == dev.primordia.core.civ.war.GuardRules.Kit.WARDEN, "as a Warden, which its species' first troop is: " + dev.primordia.neoforge.civ.war.GuardPosts.kitOf(c));
        helper.assertTrue(level.getBlockState(at).getValue(dev.primordia.neoforge.civ.war.GuardPostBlock.HUNG) == dev.primordia.neoforge.civ.war.GuardPostBlock.Hung.NONE
                && p.getInventory().countItem(net.minecraft.world.item.Items.SHIELD) == 1, "The old shield is back in hand");
        helper.assertTrue(c.tribeTool().isEmpty() && c.getMainHandItem().isEmpty(), "and the guard holds nothing");

        // The first fall of the night downs it; it gets up once, at half health.
        c.hurt(level.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(c.isAlive() && c.isDowned(), "A posted guard goes down instead of dying");
        dev.primordia.neoforge.civ.war.GuardPosts.forTestsMan(level, town);
        helper.assertTrue(dev.primordia.neoforge.civ.war.GuardPosts.waitingToGetUp(c.getUUID()), "and waits to get up");
        dev.primordia.neoforge.civ.war.GuardPosts.getUpNow(c.getUUID());
        dev.primordia.neoforge.civ.war.GuardPosts.forTestsTick(server);
        helper.assertTrue(!c.isDowned() && Math.abs(c.getHealth() - c.getMaxHealth() * 0.5) < 1, "Up again at half health: " + c.getHealth());
        // It is a citizen on guard duty and no troop of the garrison, so its next fall that night is its last (docs/squads.md).
        helper.assertTrue(!dev.primordia.neoforge.civ.war.GuardPosts.goesDown(c), "A citizen on guard goes down only once a night");
        c.invulnerableTime = 0;
        c.hurt(level.damageSources().generic(), Float.MAX_VALUE);
        helper.assertTrue(!c.isAlive(), "and the next fall kills it");

        // The bell sounds the alarm.
        helper.assertTrue(!dev.primordia.neoforge.civ.war.GuardPosts.alarmed(server, town.id()), "No alarm yet");
        dev.primordia.neoforge.civ.war.GuardPosts.soundAlarm(server, town.id());
        helper.assertTrue(dev.primordia.neoforge.civ.war.GuardPosts.alarmed(server, town.id()), "The bell rings the alarm");

        // Breaking the post frees its place.
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        helper.assertTrue(posts.of(town.id()).isEmpty(), "A broken post is forgotten");
        c.discard();
        cleanUp(helper, tribe);
        helper.succeed();
    }
    /** A siege on a village: declare, sound the assault, beat three waves in the square, the chief, the bell; it joins Occupied. */
    @GameTest(template = "floor", batch = "town_siege", timeoutTicks = 200)
    public static void aSiegeTakesACity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        // The city stands here as a bare village (no wall, nothing to build), its plaza on the test floor.
        BlockPos centre = helper.absolutePos(new BlockPos(3, 0, 3));
        var city = data.get(cityId).orElseThrow();
        city = withTrait(city, dev.primordia.core.civ.rival.RivalTrait.BUILDER) // no trait twist: the plain siege
                .grown(1, 4, java.util.List.of(), dev.primordia.core.sim.Stockpile.EMPTY.add(dev.primordia.core.sim.Resource.WEALTH, 100)).mustered()
                .at(centre.getX(), centre.getY(), centre.getZ());
        data.put(city);
        data.setShown(cityId, 0, 0);

        BlockPos banner = helper.absolutePos(new BlockPos(1, 1, 6));
        helper.setBlock(new BlockPos(1, 1, 6), dev.primordia.neoforge.civ.war.Sieges.WAR_BANNER.get().defaultBlockState());
        // A city under treaty: the first banner only warns. A second one means it.
        data.put(data.standing(cityId, town.id(), 0).withTreaty(true));
        helper.assertTrue(!dev.primordia.neoforge.civ.war.Sieges.declare(p, banner, true) && data.existing(cityId, town.id()).orElseThrow().treaty(), "Asked first, with the treaty still whole");
        helper.assertTrue(Roles.sure(p, "siege:" + cityId, net.minecraft.network.chat.Component.empty()) && !Roles.sure(p, "siege:" + cityId, net.minecraft.network.chat.Component.empty()), "Meant the second time, and asked again for the next");
        data.put(data.standing(cityId, town.id(), 0).withTreaty(false));
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.declare(p, banner, true), "Declared by day near the city");
        helper.assertTrue(!dev.primordia.neoforge.civ.war.Sieges.declare(p, banner, true), "Not twice");
        int meter = dev.primordia.neoforge.civ.rival.Opinions.of(server, cityId, town.id());
        helper.assertTrue(meter <= dev.primordia.core.civ.war.SiegeRules.DECLARE_CITY, "Declaring drops the relation to -40: " + meter);

        // The town's own signal opens it, by day: on foot once the camp has stood two minutes.
        p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 0.5);
        dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
        helper.assertTrue(!dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).orElseThrow().fighting(), "Night opens nothing by itself");
        helper.assertTrue(!dev.primordia.neoforge.civ.war.Storm.forTestsSound(p, banner), "Not with nothing ready in a camp just made");
        dev.primordia.neoforge.civ.war.Storm.forTestsCamped(server, cityId, 2400);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Storm.forTestsSound(p, banner), "The assault is sounded");
        dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, false);
        var siege = dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).orElseThrow();
        helper.assertTrue(siege.phase() == dev.primordia.core.civ.war.SiegeRules.Phase.OPEN, "Open at the signal");
        int garrison = dev.primordia.neoforge.civ.war.Sieges.forTestsGarrison(cityId);
        var guards = dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, cityId);
        helper.assertTrue(garrison > 0 && guards.size() == SiegeGameTests.militiaToo(garrison), "The garrison and its militia stand: " + guards.size() + " of " + garrison);

        // Nobody dies: guards go down.
        for (var g : guards) { g.invulnerableTime = 0; g.hurt(level.damageSources().playerAttack(p), 1000); }
        helper.assertTrue(guards.stream().allMatch(g -> g.isAlive() && g.isDowned()), "Beaten guards go down, alive");

        // Beaten to the last of them: Occupied, and what becomes of it is for the town to say.
        long wealth = dev.primordia.neoforge.money.Money.fund(server, town.id());
        dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, false);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).isEmpty(), "The siege is won");
        var s = data.existing(cityId, town.id()).orElseThrow();
        helper.assertTrue(s.held().map(h -> h.kind() == dev.primordia.core.civ.rival.HeldKind.OCCUPIED).orElse(false) && s.loyalty() == 50 && data.race(cityId).leads().isEmpty(),
                "It joins as Occupied at 50, and the race for it begins again");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == wealth, "Nothing is taken until then");
        int purse = dev.primordia.neoforge.civ.rival.Markets.purse(server, data.get(cityId).orElseThrow());
        helper.assertTrue(dev.primordia.neoforge.civ.war.HeldCities.forTestsDecide(p, cityId, town.id(), dev.primordia.core.civ.war.HeldRules.Spoils.PILLAGE)
                && !dev.primordia.neoforge.civ.war.HeldCities.forTestsDecide(p, cityId, town.id(), dev.primordia.core.civ.war.HeldRules.Spoils.DEVASTATE), "It is pillaged, once");
        helper.assertTrue(purse > 0 && data.existing(cityId, town.id()).orElseThrow().loyalty() == 35, "Which costs it loyalty: " + purse);
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == wealth + 1000 + purse,
                "A fifth of its treasure: " + wealth + " -> " + dev.primordia.neoforge.money.Money.fund(server, town.id())
                        + ", city has " + data.get(cityId).map(x -> x.amount(dev.primordia.core.sim.Resource.WEALTH)).orElse(-1L));
        helper.assertTrue(s.noVisitorsUntil() > towns.onlineDays(town.id()), "No visitors for a while");
        helper.assertTrue(!level.getBlockState(banner).is(dev.primordia.neoforge.civ.war.Sieges.WAR_BANNER.get()), "The banner comes down");
        helper.assertTrue(guards.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "The garrison stands down");
        helper.assertTrue(dev.primordia.neoforge.claim.Claims.relation(server, p.getUUID(),
                dev.primordia.neoforge.civ.rival.RivalCityWorld.claimant(cityId)) == dev.primordia.core.claim.Relation.MEMBER,
                "The occupier may work the city's land (guard posts)");

        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** After a failed assault the siege goes on while the banner stands; knocking it down ends the siege. */
    @GameTest(template = "floor", batch = "town_siege_dawn", timeoutTicks = 200)
    public static void aSiegeGoesOnWhileTheBannerStands(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        BlockPos centre = helper.absolutePos(new BlockPos(3, 0, 3));
        data.put(withTrait(data.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).grown(1, 4, java.util.List.of(), dev.primordia.core.sim.Stockpile.EMPTY).mustered()
                .at(centre.getX(), centre.getY(), centre.getZ()));
        data.setShown(cityId, 0, 0);
        BlockPos banner = helper.absolutePos(new BlockPos(1, 1, 6));
        helper.setBlock(new BlockPos(1, 1, 6), dev.primordia.neoforge.civ.war.Sieges.WAR_BANNER.get().defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.declare(p, banner, true), "Declared");
        // Some fall, and then nobody of the town is there any more.
        p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 0.5);
        for (int i = 0; i < 2; i++) SiegeGameTests.fight(server, cityId);
        var siege = dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).orElseThrow();
        var one = dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, cityId).getFirst();
        one.invulnerableTime = 0;
        one.hurt(level.damageSources().playerAttack(p), 100000);
        SiegeGameTests.fight(server, cityId);
        helper.assertTrue(siege.fighting() && siege.meter() > 0, "One of them is beaten: " + siege.meter());
        p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 400.5);
        for (int i = 0; i < 125 && siege.fighting(); i++) SiegeGameTests.fight(server, cityId);
        helper.assertTrue(siege.phase() == dev.primordia.core.civ.war.SiegeRules.Phase.DECLARED && siege.meter() == 0,
                "With nobody there it is called off, and the camp stands: " + siege.meter());
        helper.setBlock(new BlockPos(1, 1, 6), Blocks.AIR);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).isEmpty(), "The banner down ends it");
        helper.assertTrue(!dev.primordia.neoforge.civ.war.Sieges.declare(p, banner, false), "No declaring at night");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A besieged city's allies send relief, unless a treaty or holding them keeps them out. */
    @GameTest(template = "floor", batch = "town_relief", timeoutTicks = 200)
    public static void alliesSendReliefUnlessATreatyKeepsThemOut(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        UUID aId = ring.get(0), bId = ring.get(1);
        BlockPos h = helper.absolutePos(new BlockPos(1, 1, 1));
        data.put(withTrait(data.get(aId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).at(h.getX() + 3000, h.getY(), h.getZ()));
        data.put(withTrait(data.get(bId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.MERCHANT).at(h.getX() + 3150, h.getY(), h.getZ()));
        var a = data.get(aId).orElseThrow();
        boolean kin = a.species().equals(data.get(bId).orElseThrow().species());
        var acts = dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server);
        try {
            if (!kin) helper.assertTrue(dev.primordia.neoforge.civ.war.Relief.senders(server, a, town.id()).isEmpty(), "Strangers send nothing");
            acts.forTestsPartner(bId, aId);
            var senders = dev.primordia.neoforge.civ.war.Relief.senders(server, a, town.id());
            helper.assertTrue(senders.size() == 1 && senders.get(0).city().id().equals(bId) && senders.get(0).count() >= 1,
                    "Its trade partner sends relief: " + senders);
            long online = TownSavedData.get(server).onlineDays(town.id());
            data.put(data.standing(bId, town.id(), online).withTreaty(true));
            helper.assertTrue(dev.primordia.neoforge.civ.war.Relief.senders(server, a, town.id()).isEmpty(), "A treaty with the partner keeps it out");
            data.put(data.standing(bId, town.id(), online).withTreaty(false));
            dev.primordia.neoforge.civ.rival.RivalCities.join(server, bId, town.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 80);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Relief.senders(server, a, town.id()).isEmpty(), "So does holding it");
        } finally {
            acts.forget(aId);
            acts.forget(bId);
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Streets follow the ground a block at a time with a slab on each step, bridge water and clear trees. */
    @GameTest(template = "floor", batch = "town_streets", timeoutTicks = 200)
    public static void streetsStepBridgeAndClearTrees(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Rivermouth").orElseThrow();
        var server = p.server;
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        tribes.put(tribes.get(tribe.id()).orElseThrow().join(UUID.randomUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN,
                dev.primordia.neoforge.tribe.Tribes.maxMembers(server, tribe.id())));
        // The east avenue, off the plaza: level grass, a one-block rise, then water.
        BlockPos a = HALL.offset(11, -1, 0), b = HALL.offset(12, -1, 0), w = HALL.offset(13, -1, 0), tree = HALL.offset(11, -1, -1);
        for (BlockPos c : List.of(a, b, w, tree)) for (int y = 1; y < 10; y++) helper.setBlock(c.above(y), Blocks.AIR);
        helper.setBlock(a, Blocks.GRASS_BLOCK);
        helper.setBlock(b, Blocks.DIRT);
        helper.setBlock(b.above(), Blocks.GRASS_BLOCK);
        for (BlockPos side : List.of(w.below(), w.east(), w.north(), w.south())) helper.setBlock(side, Blocks.STONE);
        helper.setBlock(w, Blocks.WATER);
        helper.setBlock(tree, Blocks.GRASS_BLOCK);
        helper.setBlock(tree.above(1), Blocks.OAK_LOG);
        helper.setBlock(tree.above(2), Blocks.OAK_LOG);
        helper.setBlock(tree.above(3), Blocks.OAK_LEAVES);

        dev.primordia.neoforge.civ.TownStreetLayer.layFor(server, town, 400);
        helper.assertBlockPresent(Blocks.DIRT_PATH, a);
        helper.assertBlockPresent(Blocks.DIRT_PATH, b.above());
        helper.assertBlockPresent(Blocks.OAK_SLAB, a.above());
        helper.assertBlockPresent(Blocks.OAK_PLANKS, w);
        helper.assertBlockPresent(Blocks.DIRT_PATH, tree);
        helper.assertBlockPresent(Blocks.AIR, tree.above(1));
        helper.assertBlockPresent(Blocks.AIR, tree.above(2));
        cleanUp(helper, tribe);
        helper.succeed();
    }
    /** A column of your town's wall stands on a footing of stone down to the ground, and leaves a player's block. */
    @GameTest(template = "floor", batch = "town_wall", timeoutTicks = 100)
    public static void townWallIsFootedAndSparesYourBlocks(GameTestHelper helper) {
        var level = helper.getLevel();
        int g = 2; // the Hall's ground layer, relative
        var column = new dev.primordia.core.civ.TownWall.Column(0, 0, List.of(
                new dev.primordia.core.civ.TownWall.Spot(0, 1, 0, "cobblestone"),
                new dev.primordia.core.civ.TownWall.Spot(0, 2, 0, "oak_log[axis=y]"),
                new dev.primordia.core.civ.TownWall.Spot(0, 3, 0, "oak_fence")));
        BlockPos wet = new BlockPos(1, g, 1), mine = new BlockPos(3, g, 1);
        for (BlockPos c : List.of(wet, mine)) for (int y = 1 - g; y <= 8; y++) helper.setBlock(c.above(y), Blocks.AIR);
        for (BlockPos c : List.of(wet, mine)) helper.setBlock(c.below(g), Blocks.STONE);
        helper.setBlock(wet, Blocks.WATER);
        helper.setBlock(mine.below(1), Blocks.GRASS_BLOCK);
        helper.setBlock(mine, Blocks.GRASS_BLOCK);
        helper.setBlock(mine.above(1), Blocks.OAK_PLANKS);
        helper.setBlock(mine.above(2), Blocks.SHORT_GRASS);
        dev.primordia.core.civ.CityKit.Mix stone = (x, y, z) -> "cobblestone";

        helper.assertTrue(dev.primordia.neoforge.civ.TownWallLayer.layColumn(level, helper.absolutePos(wet), column, java.util.Map.of(), 0, stone), "The column in water changed");
        helper.assertBlockPresent(Blocks.COBBLESTONE, wet.below(1));
        helper.assertBlockPresent(Blocks.COBBLESTONE, wet);
        helper.assertBlockPresent(Blocks.OAK_LOG, wet.above(2));
        helper.assertBlockPresent(Blocks.OAK_FENCE, wet.above(3));
        helper.assertTrue(dev.primordia.neoforge.civ.TownWallLayer.layColumn(level, helper.absolutePos(mine), column, java.util.Map.of(), 0, stone), "Your column changed around your block");
        helper.assertBlockPresent(Blocks.OAK_PLANKS, mine.above(1));
        helper.assertBlockPresent(Blocks.OAK_LOG, mine.above(2));
        helper.assertBlockPresent(Blocks.OAK_FENCE, mine.above(3));
        helper.assertFalse(dev.primordia.neoforge.civ.TownWallLayer.layColumn(level, helper.absolutePos(wet), column, java.util.Map.of(), 0, stone), "A finished column is left alone");
        helper.succeed();
    }

    /** An empty ward's field: grass is tilled and sown, a channel floods only where water can't spill, planks are left. */
    @GameTest(template = "floor", batch = "town_gardens", timeoutTicks = 100)
    public static void emptyWardFieldsAreSownWhereTheGroundAllows(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos crop = new BlockPos(1, 1, 1), water = new BlockPos(3, 1, 1), spill = new BlockPos(5, 1, 1), planks = new BlockPos(7, 1, 1);
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 2; z++) {
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            helper.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK);
            for (int y = 2; y <= 3; y++) helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        helper.setBlock(spill.east(), Blocks.AIR);
        helper.setBlock(planks, Blocks.OAK_PLANKS);
        helper.setBlock(crop.above(), Blocks.SHORT_GRASS);
        var sow = new dev.primordia.core.civ.TownGardens.Cell(0, 0, "carrots");
        var flood = new dev.primordia.core.civ.TownGardens.Cell(0, 0, null);
        helper.assertTrue(dev.primordia.neoforge.civ.TownGardenLayer.plantOne(level, helper.absolutePos(crop), sow), "Grass is sown");
        helper.assertBlockPresent(Blocks.FARMLAND, crop);
        helper.assertBlockPresent(Blocks.CARROTS, crop.above());
        helper.assertTrue(dev.primordia.neoforge.civ.TownGardenLayer.plantOne(level, helper.absolutePos(water), flood), "A held channel floods");
        helper.assertBlockPresent(Blocks.WATER, water);
        helper.assertFalse(dev.primordia.neoforge.civ.TownGardenLayer.plantOne(level, helper.absolutePos(spill), flood), "A channel that would spill stays dry");
        helper.assertFalse(dev.primordia.neoforge.civ.TownGardenLayer.plantOne(level, helper.absolutePos(planks), sow), "Your planks are left");
        helper.assertFalse(dev.primordia.neoforge.civ.TownGardenLayer.plantOne(level, helper.absolutePos(crop), sow), "A sown cell is done");
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeHuts.clearable(level.getBlockState(helper.absolutePos(crop)))
                && dev.primordia.neoforge.tribe.TribeHuts.clearable(level.getBlockState(helper.absolutePos(crop.above()))), "A building clears a field");
        helper.succeed();
    }

    static dev.primordia.core.civ.rival.RivalCity withTrait(dev.primordia.core.civ.rival.RivalCity c, dev.primordia.core.civ.rival.RivalTrait trait) {
        return new dev.primordia.core.civ.rival.RivalCity(c.id(), c.name(), c.species(), c.colour(), trait, c.dim(), c.x(), c.y(), c.z(),
                c.ringLevel(), c.level(), c.citizens(), c.buildings(), c.stock(), 0, -1, c.wants(), c.speciality(), c.wantsDay(), c.lastDay(), c.met());
    }

    /** Each trait defends its way: a Merchant hires guards and pays you to leave, and a Devout city has a second bell. */
    @GameTest(template = "floor", batch = "town_siege_traits", timeoutTicks = 200)
    public static void citiesDefendByTheirTrait(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        BlockPos centre = helper.absolutePos(new BlockPos(3, 0, 3));
        BlockPos banner = helper.absolutePos(new BlockPos(1, 1, 6));
        var W = dev.primordia.core.sim.Resource.WEALTH;
        java.util.function.BiFunction<Integer, dev.primordia.core.civ.rival.RivalTrait, UUID> besiege = (i, trait) -> {
            UUID id = ring.get(i);
            // One city at a time on the test floor: the ones before are moved far off.
            for (int k = 0; k < i; k++) data.get(ring.get(k)).ifPresent(o -> data.put(o.at(o.x() + 20000, o.y(), o.z())));
            data.put(withTrait(data.get(id).orElseThrow(), trait).grown(1, 4, List.of(), dev.primordia.core.sim.Stockpile.EMPTY.add(W, 100)).mustered()
                    .at(centre.getX(), centre.getY(), centre.getZ()));
            data.setShown(id, 0, 0);
            helper.setBlock(new BlockPos(1, 1, 6), dev.primordia.neoforge.civ.war.Sieges.WAR_BANNER.get().defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.declare(p, banner, true), "Declared on a " + trait);
            p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 0.5);
            for (int k = 0; k < 2; k++) SiegeGameTests.fight(server, id);
            return id;
        };

        // A Merchant hires 2 guards (20 wealth), and at half meter pays a fifth of its wealth for you to leave.
        UUID merchant = besiege.apply(0, dev.primordia.core.civ.rival.RivalTrait.MERCHANT);
        int base = dev.primordia.core.civ.war.SiegeRules.defending(data.get(merchant).orElseThrow().guards(dev.primordia.neoforge.clock.WorldClock.day(server)), 0);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.forTestsGarrison(merchant) == base + 2
                && data.get(merchant).orElseThrow().amount(W) == 80, "Two hired guards, for 20 wealth: " + (dev.primordia.neoforge.civ.war.Sieges.forTestsGarrison(merchant) - base) + " for what leaves " + data.get(merchant).orElseThrow().amount(W));
        helper.assertTrue(!dev.primordia.neoforge.civ.war.Sieges.forTestsTakePayoff(p, banner), "No offer before half of them are beaten");
        var bought = dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, merchant);
        for (var g : bought.subList(0, (bought.size() + 1) / 2)) { g.invulnerableTime = 0; g.hurt(level.damageSources().playerAttack(p), 1000); }
        SiegeGameTests.fight(server, merchant);
        long wealth = dev.primordia.neoforge.money.Money.fund(server, town.id());
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.forTestsTakePayoff(p, banner), "The pay-off is taken");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == wealth + 800 && dev.primordia.neoforge.civ.war.Sieges.on(server, merchant).isEmpty()
                && !data.existing(merchant, town.id()).map(dev.primordia.core.civ.rival.CityStanding::holds).orElse(false), "800 credits, the siege over, the city not won");

        // A Devout city rings its second bell once a third are beaten. It gives heart to those who stand; nobody gets up.
        UUID devout = besiege.apply(1, dev.primordia.core.civ.rival.RivalTrait.DEVOUT);
        var guards = dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, devout);
        var beaten = guards.subList(0, (guards.size() + 2) / 3);
        for (var g : beaten) { g.invulnerableTime = 0; g.hurt(level.damageSources().playerAttack(p), 1000); }
        SiegeGameTests.fight(server, devout);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Storm.forTestsSecondBell(devout) && beaten.stream().allMatch(dev.primordia.neoforge.entity.CreatureEntity::isDowned), "The second bell rings, and whoever is down stays down");
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, devout);

        // A Martial city keeps everybody on its walls: a sally is for the camp, before the assault.
        UUID martial = besiege.apply(2, dev.primordia.core.civ.rival.RivalTrait.MARTIAL);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, martial).size() == SiegeGameTests.militiaToo(dev.primordia.neoforge.civ.war.Sieges.forTestsGarrison(martial)), "Nobody is out for the banner");
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, martial);
        helper.setBlock(new BlockPos(1, 1, 6), Blocks.AIR);

        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A rival city that dislikes the town sends a messenger, then raiders at dusk: beaten off, then a lost raid, then one met by the guards alone. */
    @GameTest(template = "floor", batch = "town_raids", timeoutTicks = 200)
    public static void citiesRaidTheTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var raids = dev.primordia.neoforge.civ.war.TownRaids.Data.get(server);
        var W = dev.primordia.core.sim.Resource.WEALTH;
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        UUID cityId = atlas.get(0);
        BlockPos h = helper.absolutePos(HALL);
        // The city stands well away to the east; it hates the town. The rest of the ring is neutral.
        data.put(withTrait(data.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).at(h.getX() + 400, h.getY(), h.getZ()));
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, cityId, town.id(), -60, "test");
        emptyFund(server, town.id());
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 5000, "debug");

        // Before day 3 nothing happens; the day before, a messenger.
        dev.primordia.neoforge.civ.war.TownRaids.forTestsPlan(server, town, true);
        helper.assertTrue(raids.of(town.id()).announced().isEmpty(), "No raid before its warning");
        while (towns.onlineDays(town.id()) < dev.primordia.core.civ.war.TownRaidRules.FIRST_DAY - 1) towns.tickOnlineDay(town.id());
        dev.primordia.neoforge.civ.war.TownRaids.forTestsPlan(server, town, false);
        helper.assertTrue(raids.of(town.id()).announced().filter(cityId::equals).isPresent(), "The city that hates you announces a raid");

        // Dusk on the day: with the chief home, raiders come.
        towns.tickOnlineDay(town.id());
        dev.primordia.neoforge.civ.war.TownRaids.forTestsPlan(server, town, false);
        helper.assertTrue(dev.primordia.neoforge.civ.war.TownRaids.raidOn(town.id()).isEmpty(), "Not by day");
        p.moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5);
        dev.primordia.neoforge.civ.war.TownRaids.forTestsPlan(server, town, true);
        var army = dev.primordia.neoforge.civ.war.RivalArmies.of(data.get(cityId).orElseThrow()).orElseThrow();
        int sent = dev.primordia.neoforge.civ.war.RivalArmies.number(server, army.id());
        helper.assertTrue(sent >= dev.primordia.core.civ.war.TownRaidRules.MIN_RAIDERS && dev.primordia.neoforge.civ.war.TownRaids.raidOn(town.id()).isEmpty(), "Its army is on its way, and the raid waits for it: " + sent);
        dev.primordia.neoforge.civ.war.RivalArmies.forTestsMove(server, army.id(), h.getX() + 70, h.getZ());
        dev.primordia.neoforge.civ.war.TownRaids.forTestsPlan(server, town, true);
        var raiders = dev.primordia.neoforge.civ.war.TownRaids.forTestsRaiders(town.id());
        helper.assertTrue(raiders.size() >= dev.primordia.core.civ.war.TownRaidRules.MIN_RAIDERS && raiders.size() <= sent, "Raiders come: " + raiders.size());
        helper.assertTrue(raiders.stream().allMatch(r -> r.distanceToSqr(h.getX(), r.getY(), h.getZ()) >= 15 * 15), "From well outside the town");
        // Beaten off: every raider killed.
        for (var r : raiders) r.kill();
        dev.primordia.neoforge.civ.war.TownRaids.forTestsStep(server, town.id(), true);
        helper.assertTrue(dev.primordia.neoforge.civ.war.TownRaids.raidOn(town.id()).isEmpty(), "The raid is beaten");
        helper.assertTrue(data.get(cityId).orElseThrow().roster().army().filter(a -> a.home()).isPresent()
                && dev.primordia.neoforge.civ.war.RivalArmies.number(server, army.id()) == sent - raiders.size(), "What is left of the army goes home without them");
        var plan = raids.of(town.id());
        long online = towns.onlineDays(town.id());
        helper.assertTrue(plan.announced().isEmpty() && plan.next >= online + 3 && plan.next <= online + 5, "The next raid is 3 to 5 days on: " + plan.next);
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == 5000, "Nothing taken");

        // A lost raid: a raider holds the square while the chief stands off.
        var city = data.get(cityId).orElseThrow();
        var raid = dev.primordia.neoforge.civ.war.TownRaids.start(server, town, city).orElseThrow();
        var r0 = dev.primordia.neoforge.civ.war.TownRaids.forTestsRaiders(town.id()).get(0);
        r0.moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 1.5);
        p.moveTo(h.getX() + 30.5, h.getY(), h.getZ() + 0.5);
        dev.primordia.neoforge.civ.war.TownRaids.forTestsStep(server, town.id(), true);
        helper.assertTrue(raid.meter > 0, "The square fills with no defender in it");
        p.moveTo(h.getX() + 1.5, h.getY(), h.getZ() + 0.5);
        double held = raid.meter;
        dev.primordia.neoforge.civ.war.TownRaids.forTestsStep(server, town.id(), true);
        helper.assertTrue(raid.meter == held, "A defender in the square stops it: " + held + " -> " + raid.meter);
        p.moveTo(h.getX() + 30.5, h.getY(), h.getZ() + 0.5);
        long stock = city.amount(W);
        raid.meter = 0.9999;
        dev.primordia.neoforge.civ.war.TownRaids.forTestsStep(server, town.id(), true);
        helper.assertTrue(dev.primordia.neoforge.civ.war.TownRaids.raidOn(town.id()).isEmpty(), "The raid ends");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == 4000, "A fifth is carried off: " + dev.primordia.neoforge.money.Money.fund(server, town.id()));
        helper.assertTrue(data.get(cityId).orElseThrow().amount(W) == stock + 20, "to the raiding city");
        helper.assertTrue(raids.of(town.id()).adaptation == dev.primordia.core.civ.war.TownRaidRules.BEATEN, "Next raids are weaker for a while");
        helper.assertTrue(r0.isRemoved(), "The raiders leave");

        // Away from home: the guards settle it by numbers (none here, so it is lost).
        p.moveTo(h.getX() + 500.5, h.getY(), h.getZ() + 0.5);
        helper.assertTrue(dev.primordia.neoforge.civ.war.TownRaids.start(server, town, city).isEmpty(), "No raiders come with nobody home");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == 3200, "The unguarded town loses a fifth again: " + dev.primordia.neoforge.money.Money.fund(server, town.id()));

        // A raid beaten with a member striking a raider pays; the first one, which nobody of the town fought, paid nothing.
        p.moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5);
        dev.primordia.neoforge.civ.war.TownRaids.start(server, town, city).orElseThrow();
        var last = dev.primordia.neoforge.civ.war.TownRaids.forTestsRaiders(town.id());
        last.get(0).hurt(helper.getLevel().damageSources().playerAttack(p), 1);
        for (var r : last) r.kill();
        int pays = dev.primordia.core.civ.TownIncome.raidBeaten(dev.primordia.neoforge.civ.TownSheets.beforeWages(server, town));
        dev.primordia.neoforge.civ.war.TownRaids.forTestsStep(server, town.id(), true);
        helper.assertTrue(pays >= 100 && dev.primordia.neoforge.money.Money.fund(server, town.id()) == 3200 + pays, "It pays a tenth of a dawn, 100 at least: " + pays + ", fund " + dev.primordia.neoforge.money.Money.fund(server, town.id()));

        // A town's tribe no longer gets the old Totem raids.
        helper.assertTrue(dev.primordia.neoforge.tribe.RivalRaids.raidOn(tribe.id()).isEmpty(), "No tribe raid");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Rivals act on their own: a Martial city calls a raid on a weaker town and raids a held city; a Merchant trades; a Devout festival pulls. */
    @GameTest(template = "floor", batch = "rival_acts", timeoutTicks = 200)
    public static void rivalsActOnTheirOwn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var W = dev.primordia.core.sim.Resource.WEALTH;
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        helper.assertTrue(atlas.size() >= 4, "A ring of at least 4: " + atlas.size());
        BlockPos h = helper.absolutePos(HALL);
        var stock = dev.primordia.core.sim.Stockpile.EMPTY.add(W, 100);
        java.util.function.BiFunction<Integer, dev.primordia.core.civ.rival.RivalTrait, dev.primordia.core.civ.rival.RivalCity> place = (i, trait) -> {
            var c = withTrait(data.get(atlas.get(i)).orElseThrow(), trait);
            c = c.grown(c.level(), trait == dev.primordia.core.civ.rival.RivalTrait.MARTIAL ? 80 : 12, c.buildings(), stock).mustered();
            int[][] at = {{150, 0}, {200, 100}, {300, 100}, {200, 180}};
            c = c.at(h.getX() + at[i][0], h.getY(), h.getZ() + at[i][1]);
            data.put(c);
            return c;
        };
        var martial = place.apply(0, dev.primordia.core.civ.rival.RivalTrait.MARTIAL);
        var held = place.apply(1, dev.primordia.core.civ.rival.RivalTrait.BUILDER);
        var merchant = place.apply(2, dev.primordia.core.civ.rival.RivalTrait.MERCHANT);
        var devout = place.apply(3, dev.primordia.core.civ.rival.RivalTrait.DEVOUT);
        for (UUID id : atlas) data.standing(id, town.id(), 0);
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, held.id(), town.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 60);
        dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, martial.id(), town.id(), -30, "test");
        while (towns.onlineDays(town.id()) < 3) towns.tickOnlineDay(town.id());
        long today = dev.primordia.neoforge.clock.WorldClock.day(server);

        dev.primordia.neoforge.PrimordiaConfig.RIVAL_AIMS.set(false); // by trait alone; RivalAimGameTests has the rest
        try {
            // Martial: the town is weaker and disliked, so a raid is called for tomorrow.
            dev.primordia.neoforge.civ.war.TownRaids.forTestsSummon = true;
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, martial.id(), town.id()); // players are raided only in a war
            dev.primordia.neoforge.civ.war.TownSides.forTestsAway(server, town.id(), 0);
            boolean acted = dev.primordia.neoforge.civ.rival.RivalActs.act(server, martial, today);
            dev.primordia.neoforge.civ.war.TownRaids.forTestsSummon = false;
            helper.assertTrue(acted, "The Martial city acts: hostile " + dev.primordia.neoforge.PrimordiaConfig.hostileAllowed(server)
                    + " relation " + dev.primordia.neoforge.civ.rival.RivalCities.relation(server, martial, town) + " placed " + martial.placed()
                    + " strength " + martial.strength() + " town " + tribe.population());
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownRaids.Data.get(server).of(town.id()).announced().filter(martial.id()::equals).isPresent(),
                    "It calls a raid on the weaker town");
            helper.assertTrue(!dev.primordia.neoforge.civ.rival.RivalActs.act(server, martial, today + 1), "Not again for 3 days");
            // Its raid on your held city, with no guards there: a fifth of the stock and 10 loyalty.
            dev.primordia.neoforge.civ.rival.RivalActs.raidCity(server, martial, held);
            helper.assertTrue(data.get(held.id()).orElseThrow().amount(W) == 80, "A fifth of the held city's stock goes");
            helper.assertTrue(data.get(martial.id()).orElseThrow().amount(W) == 120, "to the raider");
            helper.assertTrue(data.existing(held.id(), town.id()).orElseThrow().loyalty() == 50, "and 10 loyalty: "
                    + data.existing(held.id(), town.id()).orElseThrow().loyalty());

            // Merchant: a route to the nearest free city that isn't a Hermit; its first want is filled today.
            dev.primordia.neoforge.civ.rival.RivalActs.act(server, merchant, today);
            var partner = dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server).partner(merchant.id());
            helper.assertTrue(partner.isPresent() && !partner.get().equals(held.id()), "A route to a free city");
            var pc = data.get(partner.get()).orElseThrow();
            var load = dev.primordia.neoforge.civ.rival.Markets.load(server, merchant.id(), pc.id());
            helper.assertTrue(load.isEmpty(), "Goods go by the caravans that choose their road, not a day's load");
            helper.assertTrue(data.get(merchant.id()).orElseThrow().amount(W) > 100, "Trade pays the Merchant");

            // Devout: its festival pulls 3 from your held city nearby (no Temple of yours covers it).
            int before = data.existing(held.id(), town.id()).orElseThrow().loyalty();
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalActs.act(server, devout, today), "The Devout city holds a festival");
            helper.assertTrue(data.existing(held.id(), town.id()).orElseThrow().loyalty() == before - 3, "The held city loses 3 loyalty");
        } finally {
            dev.primordia.neoforge.PrimordiaConfig.RIVAL_AIMS.set(true);
            dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, java.util.Set.of(town.id(), martial.id()));
        }
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A strong city announces it will absorb a weaker one; on the day it does, the town courting it can't win it alone, and winning the absorber brings it along. */
    @GameTest(template = "floor", batch = "rival_absorb", timeoutTicks = 200)
    public static void citiesAbsorbWeakerCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var acts = dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server);
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        BlockPos h = helper.absolutePos(HALL);
        // These two are far from the cities of the tests that run beside this one: a weak one of theirs that is nearer would be the target. The other ring cities are elsewhere.
        int far = h.getX() - 60000;
        for (int i = 2; i < atlas.size(); i++) data.put(data.get(atlas.get(i)).orElseThrow().at(h.getX() + 20000 + i * 1000, h.getY(), h.getZ()));
        var big = withTrait(data.get(atlas.get(0)).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER);
        big = big.grown(big.level(), 80, big.buildings(), big.stock()).mustered().at(far, h.getY(), h.getZ());
        var small = withTrait(data.get(atlas.get(1)).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER);
        small = small.grown(small.level(), 4, java.util.List.of(), small.stock()).mustered().at(far + 100, h.getY(), h.getZ());
        data.put(big);
        data.put(small);
        dev.primordia.neoforge.civ.rival.RivalCities.setLoyalty(server, small.id(), town.id(), 30, "test");
        long today = dev.primordia.neoforge.clock.WorldClock.day(server);
        dev.primordia.neoforge.civ.rival.RivalActs.act(server, big, today);
        helper.assertTrue(acts.pending(big.id()).isEmpty(), "Nobody grows while the town has no other city");
        acts.forget(big.id());
        for (int i = 2; i < 5; i++) dev.primordia.neoforge.civ.rival.RivalCities.join(server, atlas.get(i), town.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 100);
        int relation = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, big, town);

        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalActs.act(server, big, today), "The strong city announces it");
        helper.assertTrue(acts.pending(big.id()).filter(small.id()::equals).isPresent(), "It targets the weak neighbour");
        dev.primordia.neoforge.civ.rival.RivalActs.act(server, big, today + 1);
        helper.assertTrue(acts.absorbedBy(small.id()).isEmpty(), "Not before the day");
        dev.primordia.neoforge.civ.rival.RivalActs.act(server, big, today + 2);
        helper.assertTrue(acts.absorbedBy(small.id()).filter(big.id()::equals).isPresent(), "Absorbed on the day");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, big, town) == relation - 10,
                "The courting town takes it badly: " + relation + " -> " + dev.primordia.neoforge.civ.rival.RivalCities.relation(server, big, town));
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.RivalCities.join(server, small.id(), town.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 100),
                "It can't join the town on its own");
        helper.assertTrue(!dev.primordia.neoforge.civ.rival.RivalActs.act(server, small, today + 5), "An absorbed city doesn't act");

        // Winning the absorber brings it along.
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, big.id(), town.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 100),
                "The absorber joins");
        helper.assertTrue(data.existing(small.id(), town.id()).map(dev.primordia.core.civ.rival.CityStanding::holds).orElse(false),
                "and its absorbed city with it");
        helper.assertTrue(acts.absorbedBy(small.id()).isEmpty(), "which answers to the town now");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Won cities get a governor: it keeps loyalty, works to its focus, and an Occupied city waits out its unrest first. */
    @GameTest(template = "floor", batch = "governors", timeoutTicks = 200)
    public static void governorsRunWonCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var M = dev.primordia.core.sim.Resource.MATERIALS;
        var W = dev.primordia.core.sim.Resource.WEALTH;
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        UUID joined = atlas.get(0), occupied = atlas.get(1);
        for (UUID id : atlas) data.standing(id, town.id(), 0);
        // Hermit cities' ways add nothing, so the governor's own numbers show whatever traits the seed gave.
        var HERMIT = dev.primordia.core.civ.rival.RivalTrait.HERMIT;
        for (UUID id : List.of(joined, occupied)) data.put(data.get(id).orElseThrow().withTrait(HERMIT));
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, joined, town.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 60);
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, occupied, town.id(), dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 50);
        java.util.function.Function<UUID, Integer> loyalty = id -> data.existing(id, town.id()).orElseThrow().loyalty();

        // Day 1: the joined city's governor keeps +5 (Grow: its materials stay to build); the occupied city is in unrest.
        long cityM = data.get(joined).orElseThrow().amount(M);
        long townM = towns.ledger(town.id()).amount(M), townW = dev.primordia.neoforge.money.Money.fund(server, town.id());
        towns.tickOnlineDay(town.id());
        dev.primordia.neoforge.civ.rival.RivalCities.newDay(server);
        helper.assertTrue(loyalty.apply(joined) == 65, "A governor keeps +5: " + loyalty.apply(joined));
        helper.assertTrue(loyalty.apply(occupied) == 46, "No governor in unrest: " + loyalty.apply(occupied));
        helper.assertTrue(data.get(joined).orElseThrow().amount(M) > cityM, "Grow: the city raises materials for itself");
        helper.assertTrue(towns.ledger(town.id()).amount(M) > townM, "and the town still gets its tribute");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) > townW, "The money still comes home");

        // Sneak-use at the Hall: Grow -> Defend -> Trade.
        var jc = data.get(joined).orElseThrow();
        p.setShiftKeyDown(true);
        dev.primordia.neoforge.civ.rival.Governors.forTestsHallUsed(p, jc, town, towns.onlineDays(town.id()));
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.defends(server, joined, town), "Defend focus");
        dev.primordia.neoforge.civ.rival.Governors.forTestsHallUsed(p, jc, town, towns.onlineDays(town.id()));
        p.setShiftKeyDown(false);
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.focus(data.existing(joined, town.id()).orElseThrow())
                == dev.primordia.core.civ.rival.GovernorRules.Focus.TRADE, "Trade focus");

        // Day 2 is still unrest (-4); on day 3 the occupied city gets its governor (-4 + 5).
        towns.tickOnlineDay(town.id());
        dev.primordia.neoforge.civ.rival.RivalCities.newDay(server);
        towns.tickOnlineDay(town.id());
        dev.primordia.neoforge.civ.rival.RivalCities.newDay(server);
        helper.assertTrue(loyalty.apply(occupied) == 43, "Unrest for 2 days, then on day 3 its governor steadies it: " + loyalty.apply(occupied));

        // A held city's ways: the leader pays to change them from the Other towns menu.
        var MERCHANT = dev.primordia.core.civ.rival.RivalTrait.MERCHANT;
        int cost = dev.primordia.core.civ.rival.CityWays.cost(data.get(joined).orElseThrow().level());
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 25000, "debug");
        var menu = dev.primordia.neoforge.civ.TownsMenu.view(p, joined.toString(), true).orElseThrow();
        var card = menu.entries().stream().filter(e -> e.id().equals(joined.toString())).findFirst().orElseThrow();
        helper.assertTrue(card.actions().stream().anyMatch(x -> x.id().equals("ways:merchant") && x.enabled())
                && card.actions().stream().noneMatch(x -> x.id().equals("ways:hermit")), "The chooser offers Merchant: " + card.actions());
        ServerPlayer stranger = TestPlayers.mock(helper);
        helper.assertFalse(dev.primordia.neoforge.civ.rival.Governors.changeWays(stranger, joined, MERCHANT), "Nobody outside the town changes it");
        int was = loyalty.apply(joined);
        long wealth = dev.primordia.neoforge.money.Money.fund(server, town.id());
        var built = data.get(joined).orElseThrow().founded(); // whatever the seed made it
        helper.assertTrue(dev.primordia.neoforge.civ.TownsMenu.act(p, joined.toString(), "ways:merchant"), "The leader makes it a Merchant city");
        var changed = data.get(joined).orElseThrow();
        helper.assertTrue(changed.trait() == MERCHANT && changed.founded() == built, "Its ways change, its streets stay: " + changed.trait() + " " + changed.founded());
        helper.assertTrue(loyalty.apply(joined) == was && dev.primordia.neoforge.money.Money.fund(server, town.id()) == wealth, "The first choice is free");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityData.readCity(dev.primordia.neoforge.civ.rival.RivalCityData.write(changed)).equals(changed),
                "A changed city saves and loads");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.waysRefusal(server, p.getUUID(), town, changed, dev.primordia.core.civ.rival.RivalTrait.BUILDER)
                .filter(r -> r == dev.primordia.core.civ.rival.CityWays.Refusal.REST).isPresent(), "Then its ways rest");
        for (int i = 0; i < dev.primordia.core.civ.rival.CityWays.REST_DAYS; i++) towns.tickOnlineDay(town.id());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.changeWays(p, joined, dev.primordia.core.civ.rival.RivalTrait.BUILDER)
                && loyalty.apply(joined) == was - dev.primordia.core.civ.rival.CityWays.LOYALTY_DIP && dev.primordia.neoforge.money.Money.fund(server, town.id()) == wealth - cost, "A later change costs money and loyalty");
        // The occupied city, governed now, becomes Martial and beats off raids itself; any further would make it rebel.
        helper.assertFalse(dev.primordia.neoforge.civ.rival.Governors.defends(server, occupied, town), "A Hermit city needs your guards");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.changeWays(p, occupied, dev.primordia.core.civ.rival.RivalTrait.MARTIAL)
                && dev.primordia.neoforge.civ.rival.Governors.defends(server, occupied, town), "A Martial city holds on its own");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** The Town Hall ledger lists the cities the town holds, and sets a governor's focus from home. */
    @GameTest(template = "floor", batch = "ledger", timeoutTicks = 200)
    public static void theHallLedgerListsHeldCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        var hallBe = hall(helper, p);
        Town town = Towns.found(p, hallBe, "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        UUID a = atlas.get(0), b = atlas.get(1);
        data.standing(a, town.id(), 0);
        data.standing(b, town.id(), 0);
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, a, town.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 60);
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, b, town.id(), dev.primordia.core.civ.rival.HeldKind.OCCUPIED, 50);
        var ledger = dev.primordia.neoforge.civ.rival.Governors.ledger(server, town);
        helper.assertTrue(ledger.size() == 2, "Both held cities listed: " + ledger.size());
        var ja = ledger.stream().filter(h -> h.id().equals(a.toString())).findFirst().orElseThrow();
        var ob = ledger.stream().filter(h -> h.id().equals(b.toString())).findFirst().orElseThrow();
        helper.assertTrue(ja.focus().equals("Grow") && ja.loyalty() == 60 && ja.note().isEmpty(), "The joined city: Grow, loyalty 60");
        helper.assertTrue(ob.focus().isEmpty() && ob.note().startsWith("Unrest"), "The occupied city: no governor yet, in unrest: " + ob.note());
        // Through the network codec and back.
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        var msg = new dev.primordia.neoforge.network.OpenTownHallPayload(hallBe.getBlockPos(), true, "Oakmere", "", "", "", 1, 0, 0, 0,
                List.of(), 0, List.of(), 0, "", "", List.of(), "", ledger, 2);
        dev.primordia.neoforge.network.OpenTownHallPayload.STREAM_CODEC.encode(buf, msg);
        helper.assertTrue(dev.primordia.neoforge.network.OpenTownHallPayload.STREAM_CODEC.decode(buf).equals(msg), "The ledger survives the network");
        // Setting the focus from the Hall.
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 3)));
        Towns.action(p, hallBe.getBlockPos(), dev.primordia.neoforge.network.TownHallActionPayload.FOCUS, a.toString());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.focus(data.existing(a, town.id()).orElseThrow())
                == dev.primordia.core.civ.rival.GovernorRules.Focus.DEFEND, "Focus set from home");
        Towns.action(p, hallBe.getBlockPos(), dev.primordia.neoforge.network.TownHallActionPayload.FOCUS, b.toString());
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.focus(data.existing(b, town.id()).orElseThrow())
                == dev.primordia.core.civ.rival.GovernorRules.Focus.GROW, "No focus to set without a governor");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Signal Posts: one at home and one in a held city link once a Road route runs between them, and carry you across. */
    @GameTest(template = "floor", batch = "signal_posts", timeoutTicks = 200)
    public static void signalPostsLinkYourCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        UUID city = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        data.standing(city, town.id(), 0);
        // The city's land: one chunk claimed for it beside the test floor.
        BlockPos home = helper.absolutePos(new BlockPos(5, 1, 1));
        BlockPos away = home.offset(160, 0, 0);
        var dim = level.dimension();
        Claims.claim(server, Claims.chunk(dim, away), dev.primordia.neoforge.civ.rival.RivalCityWorld.claimant(city), 0, null);
        level.setBlockAndUpdate(away.below(), Blocks.STONE.defaultBlockState());

        // Home: placed on the town's land.
        level.setBlockAndUpdate(home, dev.primordia.neoforge.civ.travel.SignalPosts.SIGNAL_POST.get().defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.placed(p, home), "A post at home");
        helper.assertTrue(!dev.primordia.neoforge.civ.travel.SignalPosts.placed(p, home.above()), "Only one at home");
        // Not on a city you don't hold.
        level.setBlockAndUpdate(away, dev.primordia.neoforge.civ.travel.SignalPosts.SIGNAL_POST.get().defaultBlockState());
        helper.assertTrue(!dev.primordia.neoforge.civ.travel.SignalPosts.placed(p, away), "Not in a city you don't hold");
        dev.primordia.neoforge.civ.rival.RivalCities.join(server, city, town.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 60);
        helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.placed(p, away), "Then in the city you hold");

        // Unlinked until a Road route runs.
        helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.network(server, town).size() == 1, "Not linked yet");
        dev.primordia.neoforge.civ.rival.RivalCities.putProgress(server, city, town.id(), "trade", dev.primordia.core.civ.rival.TradeRoute.GRADE, 1);
        helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.network(server, town).size() == 2, "Linked by a Road");

        // Pick, ring, and a hit breaks it.
        p.moveTo(home.getX() + 0.5, home.getY() + 1, home.getZ() + 1.5);
        p.setShiftKeyDown(true);
        dev.primordia.neoforge.civ.travel.SignalPosts.forTestsUse(p, home);
        helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.forTestsChanneling(p.getUUID()), "Ringing");
        dev.primordia.neoforge.civ.travel.SignalPosts.forTestsHurt(p.getUUID());
        dev.primordia.neoforge.civ.travel.SignalPosts.forTestsTick(server);
        helper.assertTrue(!dev.primordia.neoforge.civ.travel.SignalPosts.forTestsChanneling(p.getUUID()), "A hit breaks it");
        // Ring again and arrive.
        dev.primordia.neoforge.civ.travel.SignalPosts.forTestsUse(p, home);
        dev.primordia.neoforge.civ.travel.SignalPosts.forTestsFinish(server, p.getUUID());
        p.setShiftKeyDown(false);
        helper.assertTrue(p.blockPosition().equals(away.above()), "Arrived at the city's post: " + p.blockPosition() + " vs " + away.above());

        level.removeBlock(away, false);
        level.removeBlock(home, false);
        helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.Data.get(server).of(city).isEmpty(), "Breaking a post forgets it");
        Claims.releaseAll(server, dev.primordia.neoforge.civ.rival.RivalCityWorld.claimant(city));
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A level 3 town is granted a Charter; on a far Claim Post it founds a city of its own, held as Chartered and kept off the Atlas. */
    @GameTest(template = "floor", batch = "charters", timeoutTicks = 300)
    public static void chartersFoundYourOwnCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        int ring = atlas.size();
        BlockPos h = helper.absolutePos(HALL);
        // Every ring city far off, so the site is clear.
        for (int i = 0; i < atlas.size(); i++) data.put(data.get(atlas.get(i)).orElseThrow().at(h.getX() + 30000 + i * 1000, h.getY(), h.getZ()));

        helper.assertTrue(dev.primordia.neoforge.civ.Charters.giveOwed(p, town) == 0, "None at level 0");
        town = town.withLevel(3);
        towns.put(town);
        helper.assertTrue(dev.primordia.neoforge.civ.Charters.giveOwed(p, town) == 1, "One at level 3");
        helper.assertTrue(dev.primordia.neoforge.civ.Charters.giveOwed(p, town) == 0, "Only once");

        // A Claim Post 300 blocks out, its ground loaded.
        BlockPos post = new BlockPos(h.getX() + 300, h.getY(), h.getZ());
        int max = dev.primordia.core.civ.rival.RivalCityLayout.maxFootprint() + 2;
        for (int cx = (post.getX() - max) >> 4; cx <= (post.getX() + max) >> 4; cx++)
            for (int cz = (post.getZ() - max) >> 4; cz <= (post.getZ() + max) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
        // Level ground there, so the test doesn't hang on whatever terrain the test world has at that spot, nor on what another test built: all that is looked at, which is all a city may grow to.
        int half = max;
        for (int x = -half; x <= half; x++)
            for (int z = -half; z <= half; z++) {
                for (int y = 0; y <= 16; y++) level.setBlock(post.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                for (int y = 1; y <= 4; y++) level.setBlock(post.offset(x, -y, z), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(post.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            }
        BlockPos near = new BlockPos(h.getX() + 100, h.getY(), h.getZ());
        for (BlockPos at : List.of(post, near)) {
            level.setBlockAndUpdate(at, dev.primordia.neoforge.civ.ClaimPosts.CLAIM_POST.get().defaultBlockState());
            towns.putPost(town.id(), new dev.primordia.core.civ.ClaimNodes.Post(UUID.randomUUID(), level.dimension().location().toString(),
                    at.getX(), at.getY(), at.getZ(), dev.primordia.core.civ.ClaimNodes.Kind.FARMLAND, 0, false));
        }
        helper.assertTrue(dev.primordia.neoforge.civ.Charters.found(p, level, near).isEmpty(), "Not near the Hall");
        var founded = dev.primordia.neoforge.civ.Charters.found(p, level, post);
        helper.assertTrue(founded.isPresent(), "Founded: " + dev.primordia.neoforge.civ.Charters.lastRefusal);
        var city = founded.orElseThrow();
        UUID id = city.id();
        helper.assertTrue(city.placed(), "Laid at once: " + city.y());
        helper.assertTrue(level.getBlockState(new BlockPos(post.getX(), city.y() + 1, post.getZ())).is(dev.primordia.neoforge.civ.rival.RivalCityWorld.RIVAL_HALL.get()),
                "Its Hall stands on the post's place");
        var s = data.existing(id, town.id()).orElseThrow();
        helper.assertTrue(s.held().map(x -> x.kind() == dev.primordia.core.civ.rival.HeldKind.CHARTERED).orElse(false) && s.loyalty() == 100, "Held as Chartered");
        helper.assertTrue(!data.atlas(town.id()).contains(id) && data.atlas(town.id()).size() == ring && data.charters(town.id()).contains(id),
                "Kept off the Atlas");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Governors.ledger(server, town).stream().anyMatch(x -> x.id().equals(id.toString())),
                "In the Hall's ledger");
        helper.assertTrue(towns.posts(town.id()).stream().noneMatch(x -> x.x() == post.getX() && x.z() == post.getZ()), "The Claim Post made way");
        helper.assertTrue(dev.primordia.neoforge.claim.Claims.relation(server, p.getUUID(), dev.primordia.neoforge.civ.rival.RivalCityWorld.claimant(id))
                == dev.primordia.core.claim.Relation.MEMBER, "Its land is yours to work");
        dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        helper.assertTrue(!data.atlas(town.id()).contains(id), "A new ring never takes it in");
        for (int cx = (post.getX() - max) >> 4; cx <= (post.getX() + max) >> 4; cx++)
            for (int cz = (post.getZ() - max) >> 4; cz <= (post.getZ() + max) >> 4; cz++) level.setChunkForced(cx, cz, false);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_union", timeoutTicks = 100)
    public static void alliesOfferAUnionAndItEndsTheStage(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        BlockPos h = helper.absolutePos(HALL);
        for (int i = 0; i < atlas.size(); i++) data.put(data.get(atlas.get(i)).orElseThrow().at(h.getX() + 30000 + i * 1000, h.getY(), h.getZ()));
        List<UUID> free = atlas.stream().filter(id -> !dev.primordia.neoforge.civ.rival.FreeCities.is(server, id)).toList();
        for (int i = 0; i < 3; i++)
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, free.get(i), town.id(), dev.primordia.core.civ.rival.HeldKind.PARTNER, 100), "Joins " + i);
        for (int i = 3; i < free.size() - 1; i++) data.put(data.standing(free.get(i), town.id(), 0).withTreaty(true));
        helper.assertFalse(dev.primordia.neoforge.civ.Union.offered(server, town), "One city is no ally: no offer");
        data.put(data.standing(free.get(free.size() - 1), town.id(), 0).withTreaty(true));
        helper.assertFalse(dev.primordia.neoforge.civ.Union.offered(server, town), "A treaty alone isn't enough: each must be Friendly");
        for (UUID id : free) dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, id, town.id(), 200, "test");
        helper.assertTrue(dev.primordia.neoforge.civ.Union.offered(server, town), "All allied: they offer a union");
        dev.primordia.neoforge.civ.Union.dawn(server, town);
        helper.assertTrue(dev.primordia.neoforge.civ.TownsMenu.view(p, "").orElseThrow().header().stream().anyMatch(a -> a.id().equals("unite:offer")), "The Towns page has the offer");
        helper.assertFalse(dev.primordia.neoforge.civ.TownsMenu.act(p, "offer", "unite") || dev.primordia.neoforge.civ.Spire.raised(server, town.id()), "It asks first");
        helper.assertTrue(dev.primordia.neoforge.civ.TownsMenu.act(p, "yes", "unite"), "Then it is made");
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.raised(server, town.id()) && dev.primordia.neoforge.stage.Transitions.has(p, dev.primordia.neoforge.civ.Spire.RAISED), "The stage is over, with no Spire");
        for (int i = 0; i < free.size(); i++) helper.assertTrue(data.existing(free.get(i), town.id()).map(dev.primordia.core.civ.rival.CityStanding::holds).orElse(false) == i < 3
                && (i < 3 || dev.primordia.neoforge.civ.rival.Dealings.treaty(server, free.get(i), town.id())), "Every ally stays an ally, and none joins: " + i);
        helper.assertTrue(dev.primordia.neoforge.civ.Endings.of(server, town.id()).equals(java.util.Optional.of(dev.primordia.core.civ.Ending.UNION)) && !dev.primordia.neoforge.civ.Endings.old(server, town.id()), "Kept as a union");
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.count(server, town).allied() == free.size() - 3, "Their own banners hang with the rest");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.CityMoments.forTestsOffered(p), "The leader is shown the end of the stage");
        helper.assertTrue(dev.primordia.neoforge.civ.Skyfall.Data.get(server).pending(town.id()), "A star will fall");
        helper.assertFalse(dev.primordia.neoforge.civ.Union.press(p), "Once only");
        gifts(helper, town, 3 * 4 + (free.size() - 3));
        var empires = dev.primordia.neoforge.voyage.EmpireRealms.realms(server).keySet().stream().filter(e -> dev.primordia.neoforge.voyage.Empires.get(e).isPresent()).limit(2).toList();
        for (String e : empires) dev.primordia.neoforge.voyage.Sanctuaries.forTestsMeet(p, town.id(), e);
        var first = dev.primordia.neoforge.voyage.Standing.forTestsMemories(server, town.id(), empires.get(0)).get(dev.primordia.core.voyage.EmpireDeeds.UNION_ENDED);
        helper.assertTrue(first != null && first.value() >= dev.primordia.core.voyage.EndingGifts.WARMER, "The first empire has heard of the union: " + first);
        helper.assertFalse(dev.primordia.neoforge.voyage.Standing.forTestsMemories(server, town.id(), empires.get(1)).containsKey(dev.primordia.core.voyage.EmpireDeeds.UNION_ENDED), "The next has not");
        dev.primordia.neoforge.civ.Spire.Data.get(server).forget(town.id());
        dev.primordia.neoforge.civ.Skyfall.Data.get(server).forget(town.id());
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** The dawn's goods from a town's cities: none without a Launch Pad, and then so many. */
    private static void gifts(GameTestHelper helper, Town town, int items) {
        var server = helper.getLevel().getServer();
        var V = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
        java.util.function.IntSupplier lies = () -> V.depot(town.id()).values().stream().mapToInt(Integer::intValue).sum();
        int before = lies.getAsInt();
        dev.primordia.neoforge.voyage.EndingGifts.dawn(server);
        helper.assertTrue(lies.getAsInt() == before, "No pad, no goods");
        V.setPad(town.id(), new dev.primordia.neoforge.voyage.Voyage.Site(town.hall().dim(), new BlockPos(town.hall().x(), town.hall().y(), town.hall().z())));
        dev.primordia.neoforge.voyage.EndingGifts.dawn(server);
        helper.assertTrue(lies.getAsInt() - before == items, "The cities send " + items + ": " + V.depot(town.id()));
        dev.primordia.neoforge.voyage.EndingGifts.forTestsClear(server, town.id());
    }

    @GameTest(template = "floor", batch = "town_spire", timeoutTicks = 100)
    public static void theSpireHangsBannersAndTheLeaderRaisesTheLast(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        List<UUID> atlas = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town);
        BlockPos h = helper.absolutePos(HALL);
        for (int i = 0; i < atlas.size(); i++) data.put(data.get(atlas.get(i)).orElseThrow().at(h.getX() + 30000 + i * 1000, h.getY(), h.getZ()));

        var bp = dev.primordia.neoforge.work.Blueprints.get(dev.primordia.core.civ.TownBuilding.SPIRE.blueprint()).orElseThrow();
        helper.assertTrue(bp.cells().stream().anyMatch(c -> c.block().equals("primordia:spire_stone")), "The Spire's blueprint holds the stone");
        BlockPos stone = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlockAndUpdate(stone, dev.primordia.neoforge.civ.Spire.SPIRE_STONE.get().defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.Data.get(server).stone(town.id()).map(s -> s.pos().equals(stone)).orElse(false),
                "The stone knows its town");
        var count = dev.primordia.neoforge.civ.Spire.count(server, town);
        helper.assertTrue(count.atlas() == atlas.size() && count.banners() == 0, "Nothing yet: " + count.line());
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.goal(server, town).text().startsWith("Unite your Atlas"), "The goal is to unite the Atlas");

        // All but one city joins, by trade, influence and force.
        var kinds = List.of(dev.primordia.core.civ.rival.HeldKind.PARTNER, dev.primordia.core.civ.rival.HeldKind.KINDRED,
                dev.primordia.core.civ.rival.HeldKind.OCCUPIED);
        for (int i = 0; i < atlas.size() - 1; i++)
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, atlas.get(i), town.id(), kinds.get(i % 3), 100), "Joins " + i);
        dev.primordia.neoforge.civ.Spire.forTestsUse(p, stone);
        helper.assertTrue(!dev.primordia.neoforge.civ.Spire.raised(server, town.id()), "Not raised on an unbuilt Spire");

        TownSavedData.get(server).addBuilding(town.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.SPIRE,
                new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 2, 2), UUID.randomUUID(), true));
        dev.primordia.neoforge.civ.Spire.sync(level, town, stone);
        var hooks = dev.primordia.core.civ.SpireRules.hooks();
        BlockPos first = stone.offset(hooks.get(0).dx(), hooks.get(0).dy(), hooks.get(0).dz());
        helper.assertTrue(level.getBlockEntity(first) instanceof net.minecraft.world.level.block.entity.BannerBlockEntity b
                        && b.getPatterns().layers().stream().anyMatch(l -> l.pattern().is(net.minecraft.world.level.block.entity.BannerPatterns.CIRCLE_MIDDLE)),
                "A won-by-trade city's banner carries a coin");
        BlockPos last = stone.offset(hooks.get(atlas.size() - 1).dx(), hooks.get(atlas.size() - 1).dy(), hooks.get(atlas.size() - 1).dz());
        helper.assertTrue(level.getBlockState(last).isAir(), "The city still out has an empty hook");
        dev.primordia.neoforge.civ.Spire.forTestsUse(p, stone);
        helper.assertTrue(!dev.primordia.neoforge.civ.Spire.raised(server, town.id()), "Not raised with a city out");

        helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, atlas.get(atlas.size() - 1), town.id(),
                dev.primordia.core.civ.rival.HeldKind.JOINED, 100), "The last joins");
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.count(server, town).full(), "Full");
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.goal(server, town).text().startsWith("Raise the last banner"), "The goal says to raise it");
        dev.primordia.neoforge.civ.Spire.forTestsUse(p, stone);
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.raised(server, town.id()), "The leader raised the last banner");
        helper.assertTrue(dev.primordia.neoforge.civ.Endings.of(server, town.id()).equals(java.util.Optional.of(dev.primordia.core.civ.Ending.EVERY_CITY)), "Won one by one");
        gifts(helper, town, Math.min(24, 4 * dev.primordia.neoforge.civ.Spire.count(server, town).banners()));
        helper.assertTrue(dev.primordia.neoforge.civ.Endings.colour(server, town) == (net.minecraft.world.item.DyeColor.byName(dev.primordia.neoforge.civ.TownLooks.now(server, town).colour(), net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF), "The light on the Spire is the town's colour");
        helper.assertTrue(level.getBlockState(last).getBlock() instanceof net.minecraft.world.level.block.WallBannerBlock, "Its banner hangs");
        helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(p, dev.primordia.neoforge.civ.Spire.RAISED), "The advancement");
        helper.assertTrue(dev.primordia.neoforge.civ.Skyfall.Data.get(server).pending(town.id()), "A star will fall");
        helper.assertTrue(dev.primordia.neoforge.civ.Skyfall.goal(p, town.id()).map(g -> g.text().startsWith("Watch the sky")).orElse(false),
                "The goal says to watch for the star");

        // A city leaving later takes its banner down but never undoes the ending.
        data.forgetCity(atlas.get(0));
        dev.primordia.neoforge.civ.Spire.sync(level, town, stone);
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.raised(server, town.id()), "It latches");

        for (var hk : hooks) level.setBlockAndUpdate(stone.offset(hk.dx(), hk.dy(), hk.dz()), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(stone, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.Spire.Data.get(server).stone(town.id()).isEmpty(), "Breaking the stone forgets it");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_skyfall", timeoutTicks = 100)
    public static void aStarFallsAndItsCoreIsBoundToTheTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        // Open ground well past the town's land, loaded.
        BlockPos h = helper.absolutePos(HALL);
        int x = h.getX() + 400, z = h.getZ();
        for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
            for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
        // Bare earth there, whatever an earlier test left standing.
        BlockPos ground = new BlockPos(x, h.getY() - 1, z);
        for (BlockPos b : BlockPos.betweenClosed(ground.offset(-8, -3, -8), ground.offset(8, 40, 8)))
            level.setBlock(b, (b.getY() <= ground.getY() ? net.minecraft.world.level.block.Blocks.DIRT : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState(), 2);

        BlockPos core = dev.primordia.neoforge.civ.Skyfall.forTestsLand(level, town.id(), ground);
        helper.assertTrue(level.getBlockState(core).is(dev.primordia.neoforge.civ.Skyfall.STAR_CORE.get()), "The core lies in the crater");
        helper.assertTrue(core.getY() < ground.getY(), "Below the old ground: " + core + " vs " + ground);
        helper.assertTrue(dev.primordia.neoforge.civ.Skyfall.Data.get(server).core(town.id()).map(s -> s.pos().equals(core)).orElse(false), "Saved");
        helper.assertTrue(level.getBlockState(ground).isAir(), "The ground there is dug out");

        ServerPlayer stranger = TestPlayers.mock(helper);
        dev.primordia.neoforge.civ.Skyfall.forTestsUse(stranger, core);
        helper.assertTrue(stranger.getInventory().items.stream().noneMatch(s -> s.is(dev.primordia.neoforge.civ.Skyfall.STAR_CORE_ITEM.get())),
                "A stranger gets nothing");
        dev.primordia.neoforge.civ.Skyfall.forTestsUse(p, core);
        dev.primordia.neoforge.civ.Skyfall.forTestsUse(p, core);
        var cores = p.getInventory().items.stream().filter(s -> s.is(dev.primordia.neoforge.civ.Skyfall.STAR_CORE_ITEM.get())).toList();
        helper.assertTrue(cores.size() == 1 && cores.get(0).get(dev.primordia.neoforge.civ.Skyfall.BOUND.get()).town().equals(town.id()),
                "A member takes one core, bound to the town");
        // Leaving Civilization leaves a mark, as every stage does: with no other city won, the grey one.
        var left = dev.primordia.neoforge.stage.Lineage.journalRows(p).getLast();
        helper.assertTrue(left.id().equals(Stage.CIVILIZATION) && left.mark().equals("Settler") && left.gifts().stream().anyMatch(q -> q.kind() == dev.primordia.core.lineage.YourPast.Kind.POINTS),
                "The Civilization mark: " + left);
        helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(p, dev.primordia.neoforge.civ.Skyfall.TAKEN), "The advancement");

        level.setBlockAndUpdate(core, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
            for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) level.setChunkForced(cx, cz, false);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_whistle", timeoutTicks = 100)
    public static void theWhistleOrdersYourGuards(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var W = dev.primordia.core.civ.war.WhistleRules.Order.FOLLOW;
        dev.primordia.neoforge.civ.war.WhistleOrders.forTestsClear();

        // Eight guards of the tribe, near the player.
        Tribe now = TribeSavedData.get(server).get(tribe.id()).orElseThrow();
        java.util.List<dev.primordia.core.tribe.TribeMember> members = new java.util.ArrayList<>(now.members());
        java.util.List<dev.primordia.neoforge.entity.CreatureEntity> guards = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            dev.primordia.neoforge.entity.CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 4, 1, 3 + i / 4));
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
            guards.add(c);
            members.add(new dev.primordia.core.tribe.TribeMember(c.getUUID(), dev.primordia.core.tribe.TribeMember.Kind.KIN, dev.primordia.core.sim.Roles.GUARD, members.size() + 1));
        }
        now = new Tribe(now.id(), now.chief(), now.name(), now.totem(), now.copy(), now.food(), members, now.dens(), now.larders(),
                now.claimRadius(), now.freeHatched(), now.nextFreeHatch(), now.starvingDays(), now.foundedDay(), now.joinCounter());
        TribeSavedData.get(server).put(now);
        dev.primordia.neoforge.civ.war.GuardPosts.forTestsMan(level, town);
        var post = guards.get(0).work.post().orElseThrow();

        helper.assertTrue(dev.primordia.neoforge.civ.war.WhistleOrders.give(p, W) == 0, "No whistle in hand, no order");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(Primordia.BONE_WHISTLE.get()));
        helper.assertTrue(dev.primordia.neoforge.civ.war.WhistleOrders.give(p, W) == 6, "Follow takes the war party of 6");
        long following = guards.stream().filter(c -> dev.primordia.neoforge.civ.war.WhistleOrders.of(c).isPresent()).count();
        helper.assertTrue(following == 6, "Six follow: " + following);
        var f = guards.stream().filter(c -> dev.primordia.neoforge.civ.war.WhistleOrders.of(c).isPresent()).findFirst().orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.war.WhistleOrders.anchor(f).orElseThrow().equals(p.blockPosition())
                && dev.primordia.neoforge.civ.war.GuardPosts.leash(f) == 12, "A follower is anchored on you, 12 blocks out");

        helper.assertTrue(dev.primordia.neoforge.civ.war.WhistleOrders.give(p, dev.primordia.core.civ.war.WhistleRules.Order.HOLD) == 8, "Hold reaches all 8");
        var g = guards.get(7);
        helper.assertTrue(dev.primordia.neoforge.civ.war.WhistleOrders.anchor(g).orElseThrow().equals(g.blockPosition())
                && dev.primordia.neoforge.civ.war.GuardPosts.leash(g) == 4, "A holder stands where it is");

        helper.assertTrue(dev.primordia.neoforge.civ.war.WhistleOrders.give(p, dev.primordia.core.civ.war.WhistleRules.Order.POSTS) == 8, "Back to posts");
        helper.assertTrue(guards.stream().noneMatch(c -> dev.primordia.neoforge.civ.war.WhistleOrders.of(c).isPresent())
                && dev.primordia.neoforge.civ.war.WhistleOrders.anchor(guards.get(0)).orElseThrow().equals(post), "Each back on its post");

        dev.primordia.neoforge.civ.war.WhistleOrders.forTestsClear();
        guards.forEach(net.minecraft.world.entity.Entity::discard);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** Each tool hung on a board asks for one hand at its job, and a number held in an older world goes up by one. */
    @GameTest(template = "floor", batch = "town_jobs", timeoutTicks = 100)
    public static void aToolOnAJobBoardAsksForOneHand(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var work = dev.primordia.neoforge.tribe.TribeWorkData.get(server);
        java.util.function.Supplier<dev.primordia.core.tribe.TribeWork> now = () -> work.of(TribeSavedData.get(server).get(tribe.id()).orElseThrow());
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 0));
        helper.setBlock(new BlockPos(4, 1, 0), dev.primordia.neoforge.civ.JobBoards.JOB_BOARD.get().defaultBlockState());
        String G = dev.primordia.core.sim.Roles.GATHERER;

        helper.assertTrue(!dev.primordia.neoforge.civ.JobBoards.governs(server, town.id()), "No board yet");
        dev.primordia.neoforge.civ.JobBoards.forTestsPlaced(p, at);
        helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.governs(server, town.id()), "A board on town land counts");
        java.util.function.ToIntFunction<String> asked = job -> dev.primordia.core.civ.crew.CrewSeats.asked(
                dev.primordia.neoforge.civ.Crews.asks(server, town.id(), now.get(), TribeSavedData.get(server).get(town.id()).orElseThrow().larders()), job);
        java.util.Map<String, Integer> before = new java.util.HashMap<>();
        for (String job : dev.primordia.core.job.JobCatalogue.tribeIds()) before.put(job, asked.applyAsInt(job));
        work.put(now.get().withChiefTarget(G, 2)); // a number from an older world

        var hoe = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HOE);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, hoe);
        helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.forTestsHang(p, at, p.getMainHandItem()), "The hoe hangs");
        helper.assertTrue(now.get().target(G) == 3 && now.get().locked().contains(G), "The hoe adds a gatherer's seat and locks it: " + now.get().targets());
        helper.assertTrue(p.getMainHandItem().isEmpty(), "The hoe is on the board");
        // A board holds six tools (job system step 7): a pickaxe is a Miner now, a note block a Crier.
        for (var item : java.util.List.of(net.minecraft.world.item.Items.IRON_PICKAXE, net.minecraft.world.item.Items.NOTE_BLOCK,
                net.minecraft.world.item.Items.IRON_SWORD, net.minecraft.world.item.Items.IRON_AXE, net.minecraft.world.item.Items.EMERALD))
            helper.assertTrue(dev.primordia.neoforge.civ.JobBoards.forTestsHang(p, at, new net.minecraft.world.item.ItemStack(item)), "Six tools to a board: " + item);
        helper.assertTrue(!dev.primordia.neoforge.civ.JobBoards.forTestsHang(p, at, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_HOE)),
                "but no seventh");
        var six = now.get();
        for (String job : java.util.List.of(dev.primordia.core.job.JobCatalogue.MINER, dev.primordia.core.job.JobCatalogue.CRIER,
                dev.primordia.core.sim.Roles.BUILDER, dev.primordia.core.sim.Roles.HUNTER, dev.primordia.core.sim.Roles.TRADER))
            helper.assertTrue(asked.applyAsInt(job) == before.get(job) + 1 && !six.locked().contains(job), "One more asked for per tool, and nothing held: " + job);
        helper.assertTrue(dev.primordia.neoforge.tribe.TribeRoles.rows(server, town.id()).stream().anyMatch(r -> r.role().equals(dev.primordia.core.job.JobCatalogue.MINER) && r.unlocked()),
                "A town shows its own jobs, open");
        for (int i = 0; i < 5; i++) dev.primordia.neoforge.civ.JobBoards.forTestsTake(p, at); // the last tools hung come down first
        helper.assertTrue(asked.applyAsInt(dev.primordia.core.job.JobCatalogue.MINER) == before.get(dev.primordia.core.job.JobCatalogue.MINER),
                "Taking a tool down takes its seat away");

        dev.primordia.neoforge.civ.JobBoards.forTestsTake(p, at);
        helper.assertTrue(p.getInventory().items.stream().anyMatch(s -> s.is(net.minecraft.world.item.Items.DIAMOND_HOE)), "The same diamond hoe comes back");
        helper.assertTrue(now.get().target(G) == 2, "Back to the two gatherers the tab set");

        helper.setBlock(new BlockPos(4, 1, 0), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.assertTrue(!dev.primordia.neoforge.civ.JobBoards.governs(server, town.id()), "Breaking the board forgets it");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** An old world's Cheer pays its town once, by what its levels to come asked, and its leader hears of it once. */
    @GameTest(template = "floor", batch = "town_cheer", timeoutTicks = 100)
    public static void oldCheerIsPaidIntoTheFundOnce(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        var data = dev.primordia.neoforge.civ.Cheer.Data.get(server);
        int before = dev.primordia.neoforge.money.Money.fund(server, town.id());
        UUID gone = UUID.randomUUID();
        towns.put(town.withLevel(4));
        data.bank(town.id(), 100);
        data.bank(gone, 50);
        dev.primordia.neoforge.civ.Cheer.fold(server);
        dev.primordia.neoforge.civ.Cheer.fold(server);
        int paid = dev.primordia.neoforge.money.Money.fund(server, town.id()) - before;
        helper.assertTrue(paid == 4_900, "The 70 that level 5 would have asked, at 70 each, once: " + paid);
        helper.assertTrue(data.of(town.id()) == 0 && data.of(gone) == 0 && data.untold(gone) == 0, "The bank is empty");
        var saved = data.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess());
        var back = dev.primordia.neoforge.civ.Cheer.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
        helper.assertTrue(back.untold(town.id()) == 4_900, "A leader who was away is still told after a restart");
        dev.primordia.neoforge.civ.Cheer.tell(p);
        helper.assertTrue(data.untold(town.id()) == 0, "Told once");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_roles", timeoutTicks = 100)
    public static void aLeaderNamesStewardsWhoBuildAndCanSucceedThem(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        ServerPlayer b = TestPlayers.mock(helper), c = TestPlayers.mock(helper);
        for (ServerPlayer x : List.of(b, c)) {
            dev.primordia.neoforge.team.Teams.offer(p, x);
            dev.primordia.neoforge.team.Teams.offer(x, p);
            dev.primordia.neoforge.team.Teams.trust(p, x.getUUID()); // past their guest time: this is about ranks
        }
        var BUILD = dev.primordia.core.civ.TownRoles.Act.BUILD;
        var LEAD = dev.primordia.core.civ.TownRoles.Act.LEAD;
        try {
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.members(server, town).size() == 3, "Three in the team");
            helper.assertTrue(Roles.may(server, town, p.getUUID(), BUILD) && Roles.may(server, town, p.getUUID(), LEAD), "The leader may all");
            helper.assertTrue(!Roles.may(server, town, b.getUUID(), BUILD) && Roles.townFor(b, BUILD).isEmpty(), "A citizen of three may not build");
            helper.assertTrue(TownBuildings.planOf(b).isEmpty(), "and holds no plan");

            helper.assertTrue(Roles.toggleSteward(p, b.getUUID()), "The leader names a steward");
            helper.assertTrue(Roles.may(server, town, b.getUUID(), BUILD) && !Roles.may(server, town, b.getUUID(), LEAD), "A steward builds but doesn't lead");
            helper.assertTrue(TownBuildings.planOf(b).isPresent(), "and holds the plan");
            helper.assertFalse(Roles.toggleSteward(p, c.getUUID()), "One steward for three members");
            helper.assertFalse(Roles.toggleSteward(b, c.getUUID()), "Only the leader names stewards");

            var Offices = dev.primordia.core.civ.TownRoles.Office.values(); // Marshal, Envoy, Treasurer
            var BANNER = dev.primordia.core.civ.TownRoles.Act.WAR_BANNER;
            var WORD = dev.primordia.core.civ.TownRoles.Act.BREAK_WORD;
            helper.assertTrue(!Roles.may(server, town, b.getUUID(), WORD) && Roles.may(server, town, p.getUUID(), WORD), "A steward can't break the town's word");
            helper.assertFalse(Roles.toggleOffice(b, Offices[0], c.getUUID()) || Roles.toggleOffice(p, Offices[0], p.getUUID()), "Only the leader gives offices, and takes none");
            helper.assertTrue(Roles.toggleOffice(p, Offices[0], c.getUUID()) && Roles.may(server, town, c.getUUID(), BANNER), "The Marshal plants banners");
            helper.assertFalse(dev.primordia.neoforge.money.Money.spends(c, town.id()) || Roles.may(server, town, c.getUUID(), BUILD) || Roles.may(server, town, c.getUUID(), WORD), "and does nothing else");
            helper.assertTrue(Roles.toggleOffice(p, Offices[2], c.getUUID()) && dev.primordia.neoforge.money.Money.spends(c, town.id())
                    && !dev.primordia.neoforge.money.Money.paysOut(c, town.id()), "The Treasurer spends the fund, and pays none of it out");
            helper.assertTrue(Roles.toggleOffice(p, Offices[1], b.getUUID()) && Roles.may(server, town, b.getUUID(), WORD), "The Envoy speaks for the town");
            helper.assertTrue(Roles.toggleOffice(p, Offices[2], c.getUUID()) && !dev.primordia.neoforge.money.Money.spends(c, town.id()), "An office is taken back");

            Roles.transfer(server, TownSavedData.get(server).get(town.id()).orElseThrow(), b.getUUID());
            Town after = TownSavedData.get(server).get(town.id()).orElseThrow();
            helper.assertTrue(after.leader().equals(b.getUUID()) && TribeSavedData.get(server).get(town.id()).orElseThrow().chief().equals(b.getUUID()),
                    "The steward takes the seat, town and tribe");
            helper.assertTrue(Roles.rank(server, after, p.getUUID()) == dev.primordia.core.civ.TownRoles.Rank.STEWARD, "The old leader is a steward");
            helper.assertTrue(Roles.Data.get(server).offices(town.id()).equals(java.util.Map.of(Offices[0], c.getUUID())), "The new leader's office is free, the Marshal's kept");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, c.getUUID()).map(t -> t.id().equals(town.id())).orElse(false),
                    "The team is still the town");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(b);
            dev.primordia.neoforge.team.Teams.leave(c);
            Roles.Data.get(server).forget(town.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_diplomacy", timeoutTicks = 100)
    public static void twoTeamsTownsMeetNameRivalsAndAlly(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        ServerPlayer q = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        TownSavedData.get(server).put(b);
        try {
            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.denounce(p, b.id()), "Unmet towns can't be named rivals");
            dev.primordia.neoforge.civ.Diplomacy.meet(server, a.id(), b.id());
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.mode(server, a.id()) == dev.primordia.core.civ.TownDiplomacy.Mode.PEACEFUL,
                    "New towns are Peaceful");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.denounce(p, b.id()) && dev.primordia.neoforge.civ.Diplomacy.denounced(server, a.id(), b.id()),
                    "Met: named rival");
            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.setMode(q, dev.primordia.core.civ.TownDiplomacy.Mode.OPEN),
                    "A town named rival can't switch to dodge");
            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.ally(q, a.id()), "No alliance with a rival");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.withdraw(p, b.id()), "Rivalry withdrawn");

            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.ally(p, b.id()), "An alliance needs meter 70");
            dev.primordia.neoforge.civ.Diplomacy.change(server, a.id(), b.id(), 75);
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.ally(p, b.id()), "An offer");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.relation(server, a.id(), b.id()).stance() != dev.primordia.core.faction.Stance.ALLIED,
                    "Not allied until both agree");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.ally(q, a.id()), "The other leader accepts");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.relation(server, a.id(), b.id()).stance() == dev.primordia.core.faction.Stance.ALLIED
                    && dev.primordia.neoforge.civ.Diplomacy.allies(server, a.id()).stream().anyMatch(t -> t.id().equals(b.id())), "Allied");
            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.denounce(p, b.id()), "An ally can't be named rival");

            // Allies are welcome through the town's doors; its chests stay shut unless the leader opens them (audit problem 7).
            var dim = helper.getLevel().dimension();
            BlockPos land = new BlockPos(tribe.totem().x(), tribe.totem().y(), tribe.totem().z());
            helper.assertTrue(Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.USE)
                    && !Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.OPEN_CONTAINERS)
                    && !Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.BREAK), "An ally uses doors, not chests");
            helper.assertFalse(dev.primordia.neoforge.tribe.Tribes.friendly(server, q.getUUID(), new Claimant(Claimant.SETTLEMENT, a.id())),
                    "And doesn't live there: the Hall, the Totem and the stores are the town's own");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.setAllyChests(p, true)
                    && Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.OPEN_CONTAINERS)
                    && !Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.BREAK), "The leader may open the chests to allies");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.setAllyChests(p, false)
                    && !Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.OPEN_CONTAINERS), "And shut them again");

            // An ally under attack calls for help: for the day, the town's own Signal Post leads to the ally's Hall and back.
            BlockPos post = helper.absolutePos(new BlockPos(5, 1, 1));
            helper.getLevel().setBlockAndUpdate(post, dev.primordia.neoforge.civ.travel.SignalPosts.SIGNAL_POST.get().defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.placed(p, post), "A post at home");
            BlockPos near = helper.absolutePos(new BlockPos(1, 1, 5));
            TownSavedData.get(server).put(new Town(b.id(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), near.getX(), near.getY(), near.getZ()),
                    dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0));
            p.setShiftKeyDown(true);
            dev.primordia.neoforge.civ.travel.SignalPosts.forTestsUse(p, post);
            helper.assertFalse(dev.primordia.neoforge.civ.travel.SignalPosts.forTestsChanneling(p.getUUID()), "No way to an ally at peace");
            dev.primordia.neoforge.civ.Diplomacy.callAllies(server, b.id(), "civ.diplomacy.ally_raided", "Rivalton");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.calling(server, a.id()).size() == 1
                    && dev.primordia.neoforge.civ.Diplomacy.calling(server, b.id()).isEmpty(), "The call reaches the ally, for today");
            dev.primordia.neoforge.civ.travel.SignalPosts.forTestsUse(p, post);
            helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.forTestsChanneling(p.getUUID()), "The post rings for the ally's Hall");
            dev.primordia.neoforge.civ.travel.SignalPosts.forTestsFinish(server, p.getUUID());
            helper.assertTrue(p.blockPosition().distManhattan(near) <= 7 && !p.blockPosition().equals(post.above()), "Arrives by the ally's Hall: " + p.blockPosition());
            helper.assertTrue(dev.primordia.neoforge.civ.travel.SignalPosts.goBack(p), "The way back is open");
            dev.primordia.neoforge.civ.travel.SignalPosts.forTestsFinish(server, p.getUUID());
            helper.assertTrue(p.blockPosition().equals(post.above()), "Back at the post they rang");
            helper.assertFalse(dev.primordia.neoforge.civ.travel.SignalPosts.goBack(p), "Once");
            p.setShiftKeyDown(false);
            dev.primordia.neoforge.civ.Diplomacy.forTestsNoCalls();
            dev.primordia.neoforge.civ.travel.SignalPosts.Data.get(server).remove(a.id());
            helper.getLevel().removeBlock(post, false);

            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.setMode(p, dev.primordia.core.civ.TownDiplomacy.Mode.OPEN), "Open asked");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.mode(server, a.id()) == dev.primordia.core.civ.TownDiplomacy.Mode.PEACEFUL, "Not yet");
            for (int i = 0; i < dev.primordia.core.civ.TownDiplomacy.MODE_DELAY_DAYS; i++) TownSavedData.get(server).tickOnlineDay(a.id());
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.mode(server, a.id()) == dev.primordia.core.civ.TownDiplomacy.Mode.OPEN,
                    "Open after 3 online days");
        } finally {
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(a.id());
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(b.id());
            dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(a.id()));
            dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(b.id()));
            TownSavedData.get(server).remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** Teams and alliances, option C: teammates may each lead a town, and those towns are allied while they share a team. */
    @GameTest(template = "floor", batch = "team_towns", timeoutTicks = 100)
    public static void teammatesTownsAreAlliedFromTheStart(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        ServerPlayer q = TestPlayers.mock(helper), r = TestPlayers.mock(helper), s = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Matesby", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, a.foundedDay() + 1);
        Town c = new Town(UUID.randomUUID(), s.getUUID(), "Farwar", new Town.Hall(a.hall().dim(), a.hall().x() + 800, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, a.foundedDay() + 2);
        TownSavedData.get(server).put(b);
        TownSavedData.get(server).put(c);
        var sideA = dev.primordia.core.faction.Side.town(a.id());
        var sideB = dev.primordia.core.faction.Side.town(b.id());
        var sideC = dev.primordia.core.faction.Side.town(c.id());
        var allied = dev.primordia.core.faction.Stance.ALLIED;
        try {
            // Rivals first, so the handshake has something to settle.
            dev.primordia.neoforge.civ.Diplomacy.meet(server, a.id(), b.id());
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.denounce(p, b.id()), "Strangers' towns can be named rival");
            helper.assertFalse(dev.primordia.neoforge.civ.TeamTowns.bonded(server, a.id(), b.id()), "No team, no bond");

            dev.primordia.neoforge.team.Teams.offer(p, q);
            helper.assertTrue(dev.primordia.neoforge.team.Teams.offer(q, p) == dev.primordia.core.team.TeamRoster.Result.JOINED, "Two leaders team up");
            dev.primordia.neoforge.team.Teams.offer(p, r);
            helper.assertTrue(dev.primordia.neoforge.team.Teams.offer(r, p) == dev.primordia.core.team.TeamRoster.Result.JOINED, "And a teammate who leads nothing");

            helper.assertTrue(TownSavedData.get(server).ledBy(p.getUUID()).isPresent() && TownSavedData.get(server).ledBy(q.getUUID()).isPresent(),
                    "Both keep their towns");
            helper.assertTrue(dev.primordia.neoforge.civ.TeamTowns.bonded(server, a.id(), b.id())
                    && dev.primordia.neoforge.civ.Diplomacy.relation(server, a.id(), b.id()).stance() == allied
                    && dev.primordia.neoforge.civ.Diplomacy.allies(server, b.id()).stream().anyMatch(t -> t.id().equals(a.id())), "Teammates' towns are allied");
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.saved(server, sideA, sideB).stance() == dev.primordia.core.faction.Stance.NEUTRAL,
                    "Nothing is written to the ledger");
            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.denounced(server, a.id(), b.id()), "The old rivalry is dropped");
            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.denounce(p, b.id()), "A teammate's town can't be named rival");
            helper.assertFalse(dev.primordia.neoforge.civ.Diplomacy.endAlliance(q, a.id()), "Nor can the alliance be ended");
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.refusal(server, a, b, null).filter(x -> x.contains("team")).isPresent(),
                    "Nor war declared: " + dev.primordia.neoforge.civ.war.TownWars.refusal(server, a, b, null));

            // Each leader lives in their own town; the teammate who leads none lives in the oldest.
            var inA = dev.primordia.neoforge.civ.rival.RivalCities.members(server, a);
            var inB = dev.primordia.neoforge.civ.rival.RivalCities.members(server, b);
            helper.assertTrue(inA.equals(List.of(p.getUUID(), r.getUUID())) && inB.equals(List.of(q.getUUID())), "Who lives where: " + inA + " and " + inB);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, r.getUUID()).filter(t -> t.id().equals(a.id())).isPresent()
                    && dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, q.getUUID()).filter(t -> t.id().equals(b.id())).isPresent(), "And townOf agrees");
            helper.assertFalse(dev.primordia.neoforge.civ.Roles.may(server, b, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.LEAD)
                    || dev.primordia.neoforge.civ.Roles.may(server, a, q.getUUID(), dev.primordia.core.civ.TownRoles.Act.BUILD), "One leader has no rank in the other's town");

            // The team menu says where each member lives, and what leaving would cost them (audit problem 4).
            helper.assertTrue(dev.primordia.neoforge.team.Teams.home(server, p.getUUID()).equals("leads Oakmere")
                    && dev.primordia.neoforge.team.Teams.home(server, q.getUUID()).equals("leads Matesby")
                    && dev.primordia.neoforge.team.Teams.home(server, r.getUUID()).equals("lives in Oakmere"), "Where each lives: "
                    + dev.primordia.neoforge.team.Teams.home(server, r.getUUID()));
            var rLoses = dev.primordia.neoforge.team.Teams.loses(server, r.getUUID());
            var qLoses = dev.primordia.neoforge.team.Teams.loses(server, q.getUUID());
            helper.assertTrue(rLoses.size() == 2 && rLoses.get(1).startsWith("A home in Oakmere"), "A follower is warned they lose their town: " + rLoses);
            helper.assertTrue(qLoses.size() == 2 && qLoses.get(1).startsWith("Matesby's alliance with Oakmere"), "A leader is warned of the alliance: " + qLoses);
            helper.assertTrue(dev.primordia.neoforge.team.Teams.info(r).members().stream().allMatch(m -> !m.loses().isEmpty() && m.state().contains("Oakmere") != m.state().contains("Matesby")),
                    "And the menu carries both");

            // Towns at war can't end up on one team.
            dev.primordia.neoforge.civ.Diplomacy.meet(server, a.id(), c.id());
            dev.primordia.neoforge.faction.Relations.restore(server, sideA, sideC, new dev.primordia.core.faction.Relation(-40, dev.primordia.core.faction.Stance.WAR, 0, 0, 0));
            helper.assertTrue(dev.primordia.neoforge.team.Teams.offer(q, s) == dev.primordia.core.team.TeamRoster.Result.AT_WAR
                    && dev.primordia.neoforge.team.Teams.offer(s, r) == dev.primordia.core.team.TeamRoster.Result.AT_WAR, "No handshake across a war");

            // The bond lasts as long as the team does.
            dev.primordia.neoforge.team.Teams.leave(q);
            helper.assertFalse(dev.primordia.neoforge.civ.TeamTowns.bonded(server, a.id(), b.id())
                    || dev.primordia.neoforge.civ.Diplomacy.relation(server, a.id(), b.id()).stance() == allied, "Parted, the towns stand as the ledger has them");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.members(server, a).equals(List.of(p.getUUID(), r.getUUID())), "The rest stay in their town");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(q);
            dev.primordia.neoforge.team.Teams.leave(r);
            dev.primordia.neoforge.team.Teams.leave(p);
            for (Town t : List.of(a, b, c)) {
                dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(t.id());
                dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(t.id()));
            }
            TownSavedData.get(server).remove(b.id());
            TownSavedData.get(server).remove(c.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /**
     * Teams and alliances, option C, the later step: a town has a saved member list. A teammate picks which teammate's
     * town they live in, and leaving a team is not leaving a town. Only the one a leader removes loses their home.
     */
    @GameTest(template = "floor", batch = "town_residents", timeoutTicks = 100)
    public static void aHomeIsSavedAndOutlivesTheTeam(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        ServerPlayer q = TestPlayers.mock(helper), r = TestPlayers.mock(helper), s = TestPlayers.mock(helper), u = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Matesby", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, a.foundedDay() + 1);
        TownSavedData.get(server).put(b);
        var roles = dev.primordia.neoforge.civ.Roles.Data.get(server);
        java.util.function.BiPredicate<ServerPlayer, Town> livesIn = (who, t) ->
                dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, who.getUUID()).filter(x -> x.id().equals(t.id())).isPresent()
                        && dev.primordia.neoforge.civ.rival.RivalCities.members(server, t).contains(who.getUUID());
        var landB = new Claimant(Claimant.SETTLEMENT, b.id());
        try {
            for (ServerPlayer mate : List.of(q, r, s, u)) {
                dev.primordia.neoforge.team.Teams.offer(p, mate);
                helper.assertTrue(dev.primordia.neoforge.team.Teams.offer(mate, p) == dev.primordia.core.team.TeamRoster.Result.JOINED, "Teamed up");
                if (mate == r) helper.assertTrue(dev.primordia.neoforge.civ.Residents.moveRefusal(server, r.getUUID(), q.getUUID()).equals(Optional.of("civ.residents.guest"))
                        && dev.primordia.neoforge.civ.Residents.homes(server, List.of(r.getUUID())).isEmpty(), "A guest saves no home, and has none to keep");
                dev.primordia.neoforge.team.Teams.trust(p, mate.getUUID());
            }
            // Nobody has chosen: those who lead none live in the team's oldest town, and nothing is saved.
            helper.assertTrue(livesIn.test(r, a) && livesIn.test(s, a) && livesIn.test(u, a) && roles.home(r.getUUID()).isEmpty(), "The old rule is the fallback");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.members(server, b).equals(List.of(q.getUUID())), "The younger town has its leader");

            // A teammate picks the other town. The menu offers it on that leader's row only.
            helper.assertTrue(dev.primordia.neoforge.civ.Residents.moveRefusal(server, r.getUUID(), p.getUUID()).equals(Optional.of("civ.residents.already"))
                    && dev.primordia.neoforge.civ.Residents.moveRefusal(server, p.getUUID(), q.getUUID()).equals(Optional.of("civ.residents.lead_own"))
                    && dev.primordia.neoforge.civ.Residents.moveRefusal(server, r.getUUID(), s.getUUID()).equals(Optional.of("civ.residents.no_town")),
                    "Only to a town a teammate leads, and not the one you are in");
            var offered = dev.primordia.neoforge.team.Teams.info(r).members().stream().filter(m -> !m.move().isEmpty()).toList();
            helper.assertTrue(offered.size() == 1 && offered.get(0).id().equals(q.getUUID()) && offered.get(0).move().equals("Matesby"), "Live here: " + offered);
            helper.assertTrue(dev.primordia.neoforge.civ.Residents.moveTo(r, q.getUUID()), "They move");
            helper.assertTrue(livesIn.test(r, b) && !dev.primordia.neoforge.civ.rival.RivalCities.members(server, a).contains(r.getUUID())
                    && dev.primordia.neoforge.team.Teams.home(server, r.getUUID()).equals("lives in Matesby"), "And live in the town they chose");
            helper.assertTrue(dev.primordia.neoforge.team.Teams.info(r).members().stream().filter(m -> !m.move().isEmpty()).map(m -> m.move()).toList().equals(List.of("Oakmere")),
                    "They can move back");

            // The list is saved, and loads again.
            var again = dev.primordia.neoforge.civ.Roles.Data.FACTORY.deserializer().apply(roles.save(new net.minecraft.nbt.CompoundTag(), helper.getLevel().registryAccess()),
                    helper.getLevel().registryAccess());
            helper.assertTrue(again.home(r.getUUID()).equals(Optional.of(b.id())) && again.residents(b.id()).equals(List.of(r.getUUID())), "Saved");

            // Leaving a team is not leaving a town: they keep the home, with a member's rights on its land and none of the team's.
            var rLoses = dev.primordia.neoforge.team.Teams.loses(server, r.getUUID(), true);
            helper.assertTrue(rLoses.stream().anyMatch(l -> l.startsWith("Not the home in Matesby"))
                    && dev.primordia.neoforge.team.Teams.loses(server, r.getUUID(), false).stream().anyMatch(l -> l.startsWith("A home in Matesby")),
                    "Leaving keeps the home, being removed does not: " + rLoses);
            dev.primordia.neoforge.team.Teams.leave(r);
            helper.assertTrue(livesIn.test(r, b) && !dev.primordia.neoforge.team.Teams.allied(server, r.getUUID(), q.getUUID()), "Off the team, still at home");
            helper.assertTrue(dev.primordia.neoforge.tribe.Tribes.friendly(server, r.getUUID(), landB)
                    && !dev.primordia.neoforge.tribe.Tribes.friendly(server, r.getUUID(), new Claimant(Claimant.SETTLEMENT, a.id())), "A friend on that town's land only");
            dev.primordia.neoforge.team.Teams.leave(s);
            helper.assertTrue(livesIn.test(s, a) && roles.home(s.getUUID()).equals(Optional.of(a.id())), "One who never chose keeps the home they had");

            // The town's leader can turn out a resident who is no teammate; a teammate goes through the team.
            helper.assertFalse(dev.primordia.neoforge.civ.Residents.remove(p, u.getUUID()), "A teammate is not removed this way");
            helper.assertFalse(dev.primordia.neoforge.civ.Residents.remove(p, r.getUUID()), "Nor another town's resident");
            helper.assertTrue(dev.primordia.neoforge.civ.Residents.remove(q, r.getUUID())
                    && dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, r.getUUID()).isEmpty()
                    && !dev.primordia.neoforge.tribe.Tribes.friendly(server, r.getUUID(), landB), "Removed from the town, they have no home");
            helper.assertTrue(dev.primordia.neoforge.civ.Residents.leave(s) && dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, s.getUUID()).isEmpty()
                    && !dev.primordia.neoforge.civ.Residents.leave(s), "A resident may give up their home themselves");

            // Removed from the team by its leader, a player loses a home on the team's land.
            dev.primordia.neoforge.team.Teams.kick(p, u.getUUID());
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, u.getUUID()).isEmpty() && roles.home(u.getUUID()).isEmpty(), "Out of the team and the town");

            // A town's leader leaving the team takes nobody's home: a follower stays in the town, and on the team.
            ServerPlayer v = TestPlayers.mock(helper);
            dev.primordia.neoforge.team.Teams.offer(p, v);
            dev.primordia.neoforge.team.Teams.offer(v, p);
            dev.primordia.neoforge.team.Teams.trust(p, v.getUUID());
            helper.assertTrue(livesIn.test(v, a), "A new follower lives in the oldest town");
            dev.primordia.neoforge.team.Teams.leave(p);
            helper.assertTrue(livesIn.test(v, a) && dev.primordia.neoforge.team.Teams.allied(server, v.getUUID(), q.getUUID())
                    && !dev.primordia.neoforge.team.Teams.allied(server, v.getUUID(), p.getUUID()), "Their town's leader left; they keep the town and the team");
            dev.primordia.neoforge.team.Teams.leave(v);

            // A town that is forgotten takes its list with it.
            roles.forget(b.id());
            helper.assertTrue(roles.residents(b.id()).isEmpty(), "A town that is gone keeps no list");
        } finally {
            for (ServerPlayer x : List.of(q, r, s, u, p)) dev.primordia.neoforge.team.Teams.leave(x);
            for (Town t : List.of(a, b)) {
                dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(t.id());
                dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(t.id()));
                roles.forget(t.id());
            }
            TownSavedData.get(server).remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** Audit problem 6: only the leader brings in a new player, who is a guest on the team's land for a day online. */
    @GameTest(template = "floor", batch = "team_guests", timeoutTicks = 100)
    public static void aNewcomerIsAGuestOnTheTeamsLandForADay(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        ServerPlayer q = TestPlayers.mock(helper), r = TestPlayers.mock(helper);
        var dim = helper.getLevel().dimension();
        BlockPos land = new BlockPos(tribe.totem().x(), tribe.totem().y(), tribe.totem().z());
        try {
            dev.primordia.neoforge.team.Teams.offer(p, q);
            helper.assertTrue(dev.primordia.neoforge.team.Teams.offer(q, p) == dev.primordia.core.team.TeamRoster.Result.JOINED, "A handshake with the leader");
            helper.assertTrue(dev.primordia.neoforge.team.Teams.isGuest(server, q.getUUID()) && !dev.primordia.neoforge.team.Teams.isGuest(server, p.getUUID()),
                    "The newcomer starts as a guest, the leader doesn't");
            helper.assertTrue(dev.primordia.neoforge.team.Teams.allied(p, q)
                    && dev.primordia.neoforge.civ.rival.RivalCities.members(server, a).contains(q.getUUID()), "A teammate and a citizen all the same");
            helper.assertTrue(Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.USE), "Doors open to a guest");
            for (var act : List.of(dev.primordia.core.claim.ClaimAction.BREAK, dev.primordia.core.claim.ClaimAction.PLACE, dev.primordia.core.claim.ClaimAction.OPEN_CONTAINERS))
                helper.assertFalse(Claims.may(q, dim, land, act), "Not for a guest: " + act);
            helper.assertTrue(Claims.may(p, dim, land, dev.primordia.core.claim.ClaimAction.BREAK), "The leader's own land is theirs");
            helper.assertFalse(dev.primordia.neoforge.civ.Roles.may(server, a, q.getUUID(), dev.primordia.core.civ.TownRoles.Act.FUND), "A guest holds no rank in the town");

            // Only the leader brings in a new player.
            helper.assertTrue(dev.primordia.neoforge.team.Teams.offer(q, r) == dev.primordia.core.team.TeamRoster.Result.NOT_LEADER
                    && dev.primordia.neoforge.team.Teams.offer(r, q) == dev.primordia.core.team.TeamRoster.Result.ASK_LEADER
                    && !dev.primordia.neoforge.team.Teams.allied(q, r), "A member's handshake brings nobody in");

            // The guest's own online time runs out, a step at a time.
            dev.primordia.neoforge.team.Teams.forTestsGuestTime(server, q.getUUID(), 2 * 1200);
            dev.primordia.neoforge.team.Teams.guestTime(q);
            helper.assertTrue(dev.primordia.neoforge.team.Teams.isGuest(server, q.getUUID()), "Still a guest with time left");
            dev.primordia.neoforge.team.Teams.guestTime(q);
            helper.assertFalse(dev.primordia.neoforge.team.Teams.isGuest(server, q.getUUID()), "A full member after a day online");
            helper.assertTrue(Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.BREAK)
                    && Claims.may(q, dim, land, dev.primordia.core.claim.ClaimAction.OPEN_CONTAINERS)
                    && dev.primordia.neoforge.civ.Roles.may(server, a, q.getUUID(), dev.primordia.core.civ.TownRoles.Act.FUND), "Then the land and the town open up");

            // Or the leader ends the wait.
            dev.primordia.neoforge.team.Teams.forTestsGuestTime(server, q.getUUID(), dev.primordia.neoforge.team.Teams.GUEST_TICKS);
            helper.assertFalse(dev.primordia.neoforge.team.Teams.trust(q, q.getUUID()), "A guest can't end their own wait");
            helper.assertTrue(dev.primordia.neoforge.team.Teams.trust(p, q.getUUID()) && !dev.primordia.neoforge.team.Teams.isGuest(server, q.getUUID()),
                    "The leader's word ends it");

            // Leaving forgets it.
            dev.primordia.neoforge.team.Teams.forTestsGuestTime(server, q.getUUID(), dev.primordia.neoforge.team.Teams.GUEST_TICKS);
            dev.primordia.neoforge.team.Teams.leave(q);
            helper.assertFalse(dev.primordia.neoforge.team.Teams.isGuest(server, q.getUUID()), "No guest time without a team");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(q);
            dev.primordia.neoforge.team.Teams.leave(p);
            dev.primordia.neoforge.team.Teams.forTestsGuestTime(server, q.getUUID(), 0);
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    // Vanilla scoreboard teams are shared by every mock player (they all have one name), so this runs alone.
    @GameTest(template = "floor", batch = "team_scoreboard_town", timeoutTicks = 100)
    public static void scoreboardTeammatesLiveInTheTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town founded = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        // Every mock player is on the one scoreboard team, other tests' town leaders too: make this the team's oldest town.
        Town a = new Town(founded.id(), founded.leader(), founded.name(), founded.hall(), founded.style(), founded.citizensAtFounding(), Long.MIN_VALUE, founded.level());
        TownSavedData.get(server).put(a);
        ServerPlayer r = TestPlayers.mock(helper);
        var board = helper.getLevel().getScoreboard();
        var team = board.getPlayerTeam("primordia_town_test") != null ? board.getPlayerTeam("primordia_town_test") : board.addPlayerTeam("primordia_town_test");
        dev.primordia.neoforge.team.Teams.setScoreboardModeForTest(true);
        try {
            helper.assertFalse(dev.primordia.neoforge.civ.rival.RivalCities.members(server, a).contains(r.getUUID()), "No scoreboard team yet");
            board.addPlayerToTeam(p.getScoreboardName(), team);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, r.getUUID()).filter(t -> t.id().equals(a.id())).isPresent(),
                    "A scoreboard teammate is shown the town");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.members(server, a).contains(r.getUUID()), "And lives in it");
            // Every mock player has the one name, so earlier tests' players count too: name them a steward rather than lean on a town of two.
            helper.assertTrue(dev.primordia.neoforge.civ.Roles.toggleSteward(p, r.getUUID())
                    && dev.primordia.neoforge.civ.Roles.may(server, a, r.getUUID(), dev.primordia.core.civ.TownRoles.Act.BUILD), "So the leader can name them a steward, and the town's acts are open to them");
        } finally {
            dev.primordia.neoforge.team.Teams.setScoreboardModeForTest(null);
            board.removePlayerTeam(team);
            dev.primordia.neoforge.civ.Roles.Data.get(server).forget(a.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "tribe_rivalry", timeoutTicks = 100)
    public static void twoPlayerTribesMeetBefriendAndChallenge(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        var server = p.server;
        var tribes = dev.primordia.neoforge.tribe.TribeSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Tribe other = Tribe.found(UUID.randomUUID(), q.getUUID(), "Reed Tribe",
                new Tribe.Totem(tribe.totem().dim(), tribe.totem().x() + 6, tribe.totem().y(), tribe.totem().z()),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), StageGoals.Style.KINDRED), 100, 0, 0);
        tribes.put(other);
        try {
            dev.primordia.neoforge.tribe.TribeRivalry.visit(p, other.id());
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRivalry.met(server, tribe.id(), other.id()), "The chiefs' tribes met at the Totem");
            var row = dev.primordia.neoforge.tribe.Tribes.tabs(p, tribes.get(tribe.id()).orElseThrow()).rivals().stream()
                    .filter(r -> r.name().equals("Reed Tribe")).findFirst();
            helper.assertTrue(row.isPresent(), "The met tribe shows on the Totem's Rivals tab");
            helper.assertTrue(row.get().bonds().startsWith("Friends at") && row.get().meter() < 70, "Its card shows the way to friendship: " + row.get().bonds());
            helper.assertFalse(dev.primordia.neoforge.tribe.TribeRivalry.friend(p, other.id()), "Friendship needs the meter at 70");
            dev.primordia.neoforge.faction.Relations.change(server, dev.primordia.core.faction.Side.tribe(tribe.id()), dev.primordia.core.faction.Side.tribe(other.id()), 75);
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRivalry.friend(p, other.id()) && dev.primordia.neoforge.tribe.TribeRivalry.friend(q, tribe.id()),
                    "Offered and accepted");
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.allied(server, dev.primordia.core.faction.Side.tribe(tribe.id()),
                    dev.primordia.core.faction.Side.tribe(other.id())), "Friends");
            helper.assertTrue(dev.primordia.neoforge.tribe.Tribes.tabs(p, tribes.get(tribe.id()).orElseThrow()).rivals().stream()
                    .anyMatch(r -> r.name().equals("Reed Tribe") && r.bonds().equals("Friends") && r.meter() >= 70), "The card shows them as friends");

            p.moveTo(other.totem().x() + 2.5, other.totem().y(), other.totem().z() + 0.5);
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRivalry.challenge(p, other.id()), "A challenge at their Totem");
            helper.assertFalse(dev.primordia.neoforge.tribe.TribeRivalry.blow(p, q, 1000), "No blows before it is accepted");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRivalry.accept(q), "Accepted");
            int food = tribes.get(other.id()).orElseThrow().food();
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRivalry.blow(p, q, 5) && q.getHealth() == q.getMaxHealth(), "A blow, nobody hurt");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRivalry.blow(p, q, 1000), "Worn out");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRivalry.challenge(other.id()).isEmpty()
                    && tribes.get(other.id()).orElseThrow().food() == food - food / 10, "The loser gives a tenth of its food (" + tribes.get(other.id()).orElseThrow().food() + ")");

            // Both found towns (a town keeps its tribe's id): friendship carries over as an alliance.
            Town ta = new Town(tribe.id(), p.getUUID(), "Oakmere", new Town.Hall(tribe.totem().dim(), tribe.totem().x(), tribe.totem().y(), tribe.totem().z()),
                    dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
            Town tb = new Town(other.id(), q.getUUID(), "Reedton", new Town.Hall(tribe.totem().dim(), tribe.totem().x() + 400, tribe.totem().y(), tribe.totem().z()),
                    dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
            TownSavedData.get(server).put(tb);
            TownSavedData.get(server).put(ta);
            dev.primordia.neoforge.tribe.TribeRivalry.carryOver(server, ta);
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.allied(server, dev.primordia.core.faction.Side.town(ta.id()), dev.primordia.core.faction.Side.town(tb.id()))
                    && dev.primordia.neoforge.civ.Diplomacy.met(server, ta.id(), tb.id()), "The towns start as allies");
        } finally {
            dev.primordia.neoforge.tribe.TribeRivalry.forTestsClear();
            for (UUID id : List.of(tribe.id(), other.id())) {
                dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.tribe(id));
                dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(id));
                dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(id);
                TownSavedData.get(server).remove(id);
            }
            tribes.remove(other.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_war", timeoutTicks = 100)
    public static void openRivalTownsCanGoToWarOnlyWithTheSwitchOn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        try {
            dev.primordia.neoforge.civ.Diplomacy.meet(server, a.id(), b.id());
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.setMode(p, dev.primordia.core.civ.TownDiplomacy.Mode.OPEN)
                    && dev.primordia.neoforge.civ.Diplomacy.setMode(q, dev.primordia.core.civ.TownDiplomacy.Mode.OPEN), "Both ask to be Open");
            for (int i = 0; i < dev.primordia.core.civ.TownDiplomacy.MODE_DELAY_DAYS; i++) { towns.tickOnlineDay(a.id()); towns.tickOnlineDay(b.id()); }
            long today = dev.primordia.neoforge.clock.WorldClock.day(server);
            dev.primordia.neoforge.civ.Diplomacy.forTestsRivalSince(server, a.id(), b.id(), today - 1);

            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = false;
            helper.assertFalse(dev.primordia.neoforge.civ.war.TownWars.declareTribute(p, b.id()), "No war with the server switch off");
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = true;
            helper.assertFalse(dev.primordia.neoforge.civ.war.TownWars.declareTribute(q, a.id()), "Rivalton never named Oakmere rival");
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.declareTribute(p, b.id()), "Oakmere declares war for tribute");
            helper.assertTrue(dev.primordia.neoforge.faction.Relations.atWar(server, dev.primordia.core.faction.Side.town(a.id()), dev.primordia.core.faction.Side.town(b.id()))
                    && dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).map(w -> w.aim() == dev.primordia.core.civ.TownDiplomacy.Aim.TRIBUTE).orElse(false),
                    "At war, with the aim kept");
            // A siege on Rivalton: declared by day near its Hall, then the tribute aim settles it.
            helper.assertFalse(dev.primordia.neoforge.civ.war.PlayerSieges.declare(p, b.id(), true), "Too far from their Hall");
            p.moveTo(b.hall().x() + 20.5, b.hall().y(), b.hall().z() + 0.5);
            helper.assertFalse(dev.primordia.neoforge.civ.war.PlayerSieges.declare(p, b.id(), true), "Not on the day the war was declared");
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.peace(q, a.id()), "Rivalton offers peace");
            helper.assertFalse(dev.primordia.neoforge.civ.war.TownWars.peace(p, b.id()), "Accepting waits out the stance cooldown");
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isPresent(), "Still at war until it passes");

            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, a.id(), b.id(), null, today - 1);
            helper.assertFalse(dev.primordia.neoforge.civ.war.PlayerSieges.declare(p, b.id(), false), "Not by night");
            helper.assertTrue(dev.primordia.neoforge.civ.TownsMenu.view(p, b.id().toString()).orElseThrow().entries().stream().filter(e -> e.id().equals(b.id().toString()))
                    .allMatch(e -> e.actions().stream().anyMatch(x -> x.id().equals(dev.primordia.neoforge.civ.TownsMenu.SIEGE))
                            && e.actions().stream().anyMatch(x -> x.id().equals(dev.primordia.neoforge.civ.TownsMenu.PEACE))), "The menu offers the siege and peace");
            helper.assertTrue(dev.primordia.neoforge.civ.war.PlayerSieges.declare(p, b.id(), true), "A siege is set");
            dev.primordia.neoforge.civ.war.PlayerSieges.dusk(server);
            helper.assertTrue(dev.primordia.neoforge.civ.war.PlayerSieges.pending(server, b.id()).isPresent() && dev.primordia.neoforge.civ.war.PlayerSieges.active(server, b.id()).isEmpty(), "No defender was on at midday: it waits");
            dev.primordia.neoforge.money.Money.earnFund(server, b.id(), 2500, "debug");
            long mine = dev.primordia.neoforge.money.Money.fund(server, a.id());
            dev.primordia.neoforge.civ.war.PlayerSieges.finish(server, a.id(), b.id(), true, false);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, a.id()) == mine + 500 && dev.primordia.neoforge.money.Money.fund(server, b.id()) == 2000, "A fifth of their money");
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isEmpty() && dev.primordia.neoforge.civ.Diplomacy.inTruce(server, a.id(), b.id())
                    && !dev.primordia.neoforge.faction.Relations.atWar(server, dev.primordia.core.faction.Side.town(a.id()), dev.primordia.core.faction.Side.town(b.id())),
                    "One siege ends the war in a truce");
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, a.id(), b.id(), null, today - 1);
            helper.assertFalse(dev.primordia.neoforge.civ.war.PlayerSieges.declare(p, b.id(), true), "Safe days after a lost siege");
            q.hurt(q.damageSources().generic(), 3);
            dev.primordia.neoforge.civ.war.PlayerSieges.knockOut(server, q, new BlockPos(b.hall().x(), b.hall().y(), b.hall().z()));
            helper.assertTrue(q.getHealth() == q.getMaxHealth(), "Knocked out: up again, whole");

            // The switch goes off: no war has any effect at once, and the day takes it off the record.
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = false;
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.between(server, a.id(), b.id()).isEmpty(), "Off means off at once");
            dev.primordia.neoforge.civ.war.TownWars.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isEmpty(), "And the war is over");

            // Declared and never fought: the attacker pays a tenth.
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, b.id());
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = true;
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, a.id(), b.id(), null, today - dev.primordia.core.civ.TownDiplomacy.QUIET_WAR_DAYS);
            dev.primordia.neoforge.money.Money.charge(server, a.id(), dev.primordia.neoforge.money.Money.fund(server, a.id()) - 500, "debug");
            helper.assertFalse(dev.primordia.neoforge.money.Money.payOut(p, p, 100), "The fund can't be put away in a war");
            dev.primordia.neoforge.civ.war.TownWars.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, a.id()) == 450 && dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isEmpty(), "A quiet war costs its attacker");

            // Kept from fighting by the defender's safe days: nothing to pay.
            dev.primordia.neoforge.civ.war.PlayerSieges.finish(server, UUID.randomUUID(), b.id(), true, false);
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, a.id(), b.id(), null, today - dev.primordia.core.civ.TownDiplomacy.QUIET_WAR_DAYS);
            dev.primordia.neoforge.civ.war.TownWars.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, a.id()) == 450 && dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isEmpty(), "Barred from fighting, it ends free");

            // Going to space ends it too, and is no free way out: the leader is told once, and the town pays a tenth, though it was the one attacked.
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, b.id(), a.id(), null, today - 1);
            long theirs = dev.primordia.neoforge.money.Money.fund(server, b.id());
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.padWarning(p, a).isPresent() && dev.primordia.neoforge.civ.war.TownWars.padWarning(p, a).isEmpty(), "Its leader is warned once");
            dev.primordia.neoforge.civ.war.TownWars.padPlaced(server, a.id());
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, a.id()) == 405 && dev.primordia.neoforge.money.Money.fund(server, b.id()) == theirs + 45
                    && dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isEmpty(), "A Launch Pad ends the war and pays for it");
        } finally {
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = null;
            dev.primordia.neoforge.civ.war.TownWars.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, b.id());
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(a.id());
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(b.id());
            dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(a.id()));
            dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(b.id()));
            towns.remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** Oakmere holds a city Rivalton goes to war for: closed to all but that war's banner, one night, one holder after. */
    @GameTest(template = "floor", batch = "town_war_city", timeoutTicks = 200)
    public static void aWarForACityMovesItToOneHolder(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var towns = TownSavedData.get(server);
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        q.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 900, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        var JOINED = dev.primordia.core.civ.rival.HeldKind.JOINED;
        long today = dev.primordia.neoforge.clock.WorldClock.day(server);
        try {
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = true;
            List<UUID> ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, a);
            UUID first = ring.get(1), cityId = ring.get(0);
            for (UUID id : List.of(first, ring.get(2), cityId))
                helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, id, a.id(), JOINED, 60), "Oakmere holds it");
            BlockPos centre = helper.absolutePos(new BlockPos(3, 0, 3));
            data.put(withTrait(data.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).grown(1, 4, java.util.List.of(), dev.primordia.core.sim.Stockpile.EMPTY).mustered()
                    .at(centre.getX(), centre.getY(), centre.getZ()));
            data.setShown(cityId, 0, 0);
            data.addToAtlas(b.id(), cityId);
            BlockPos banner = helper.absolutePos(new BlockPos(1, 1, 6));

            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.home(server, data.get(first).orElseThrow(), a), "A first win is a home city");
            helper.assertFalse(dev.primordia.neoforge.civ.war.TownWars.declareForCity(q, first), "No war for a home city");
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, b.id(), a.id(), null, today - 1);
            helper.assertFalse(dev.primordia.neoforge.civ.war.Sieges.declare(q, banner, true), "A war for tribute takes no city");
            helper.assertFalse(dev.primordia.neoforge.civ.rival.RivalCities.join(server, cityId, b.id(), JOINED, 100), "Nor does war open it to any other route");
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, b.id(), a.id(), cityId, today);
            helper.assertFalse(dev.primordia.neoforge.civ.war.Sieges.declare(q, banner, true), "Not on the day the war was declared");

            // A night beaten off: over at dawn, the war with it, and the city stays.
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, b.id(), a.id(), cityId, today - 1);
            helper.setBlock(new BlockPos(1, 1, 6), dev.primordia.neoforge.civ.war.Sieges.WAR_BANNER.get().defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.declare(q, banner, true), "The banner goes up");
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).orElseThrow().phase() == dev.primordia.core.civ.war.SiegeRules.Phase.DECLARED, "It waits for a defender");
            dev.primordia.neoforge.civ.war.Sieges.forTestsSeen(server, cityId);
            dev.primordia.neoforge.civ.war.Sieges.forTestsReload(server, cityId);
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).orElseThrow().phase() == dev.primordia.core.civ.war.SiegeRules.Phase.OPEN, "It opens, the midday kept in the save");

            // A holder in the square stops the meter; killed, they are only knocked out, and stop counting for a while.
            p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 0.5);
            q.moveTo(centre.getX() + 1.5, centre.getY() + 1, centre.getZ() + 0.5);
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            for (var g : dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, cityId)) { g.invulnerableTime = 0; g.hurt(level.damageSources().playerAttack(q), 1000); }
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            var siege = dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).orElseThrow();
            helper.assertTrue(siege.meter() == 0, "Oakmere's player holds the square: " + siege.meter());
            p.invulnerableTime = 0;
            p.die(level.damageSources().fall());
            helper.assertTrue(p.isAlive() && p.getHealth() == p.getMaxHealth(), "Any death here is a knock-out");
            p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 0.5);
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            helper.assertTrue(siege.meter() > 0, "Knocked out, they don't count yet");
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, false);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).isEmpty() && dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isEmpty(), "Dawn ends the siege and the war");
            helper.assertTrue(data.existing(cityId, a.id()).orElseThrow().holds(), "Oakmere keeps it");

            // Won: the old holder lets go, and only the winner holds it.
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, b.id());
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, b.id(), a.id(), cityId, today - 1);
            helper.setBlock(new BlockPos(1, 1, 6), dev.primordia.neoforge.civ.war.Sieges.WAR_BANNER.get().defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.declare(q, banner, true), "Again");
            dev.primordia.neoforge.civ.war.Sieges.forTestsSeen(server, cityId);
            p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 40.5);
            q.moveTo(centre.getX() + 1.5, centre.getY() + 1, centre.getZ() + 0.5);
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            for (var g : dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, cityId)) { g.invulnerableTime = 0; g.hurt(level.damageSources().playerAttack(q), 1000); }
            dev.primordia.neoforge.civ.war.Sieges.forTestsSetMeter(server, cityId, 0.9999);
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            var chief = dev.primordia.neoforge.civ.war.Sieges.forTestsChief(level, cityId).orElseThrow();
            chief.invulnerableTime = 0;
            chief.hurt(level.damageSources().playerAttack(q), 1000);
            for (int i = 0; i < 6; i++) dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            helper.assertTrue(data.existing(cityId, b.id()).orElseThrow().holds() && !data.existing(cityId, a.id()).orElseThrow().holds(), "One holder: the winner");
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.war(server, a.id(), b.id()).isEmpty(), "And the war is over");

            // Peace, or the switch off, ends a siege with nothing taken.
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, b.id());
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, a.id(), b.id(), cityId, today - 1);
            dev.primordia.neoforge.civ.war.Sieges.forTestsDeclared(server, cityId, a.id(), a.hall().dim(), banner);
            dev.primordia.neoforge.civ.war.Sieges.forTestsInWar(server, cityId);
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = false;
            dev.primordia.neoforge.civ.war.Sieges.forTestsStep(server, cityId, true);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).isEmpty() && data.existing(cityId, b.id()).orElseThrow().holds(), "Switched off, the siege is gone");
        } finally {
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = null;
            dev.primordia.neoforge.civ.war.TownWars.forTestsForget(server, a.id());
            for (Town t : List.of(a, b)) {
                dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, t.id());
                dev.primordia.neoforge.civ.rival.Contest.forTestsForget(server, t.id());
                dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(t.id());
                dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(t.id()));
            }
            data.forgetTown(b.id());
            towns.remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "city_contest", timeoutTicks = 200)
    public static void anotherTownWinsOverAHeldCityByStayingAhead(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 900, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        var JOINED = dev.primordia.core.civ.rival.HeldKind.JOINED;
        try {
            List<UUID> ring = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, a);
            UUID first = ring.get(1), second = ring.get(2), city = ring.get(0);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.join(server, first, a.id(), JOINED, 60)
                    && dev.primordia.neoforge.civ.rival.RivalCities.join(server, second, a.id(), JOINED, 60)
                    && dev.primordia.neoforge.civ.rival.RivalCities.join(server, city, a.id(), JOINED, 50), "Oakmere holds three cities");
            data.addToAtlas(b.id(), city);
            data.addToAtlas(b.id(), first);

            dev.primordia.neoforge.civ.rival.RivalCities.addLoyalty(server, city, b.id(), 100, dev.primordia.core.civ.rival.LoyaltySource.TRADE);
            // At most 75 (a hostile city or a shy trait can hold it lower).
            helper.assertTrue(data.existing(city, b.id()).orElseThrow().footing() <= dev.primordia.core.civ.rival.ContestRules.CHALLENGE_CAP,
                    "A challenger stops at 75");
            dev.primordia.neoforge.civ.rival.RivalCities.setLoyalty(server, city, b.id(), dev.primordia.core.civ.rival.ContestRules.CHALLENGE_CAP, "test");
            dev.primordia.neoforge.civ.rival.RivalCities.setLoyalty(server, first, b.id(), 75, "test");

            dev.primordia.neoforge.civ.rival.Contest.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Contest.lead(server, city).map(l -> l.challenger().equals(b.id())).orElse(false),
                    "Rivalton is ahead at the third city");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Contest.lead(server, first).isEmpty(), "A first win is safe");
            for (int i = 0; i < dev.primordia.core.civ.rival.ContestRules.OVERTAKE_DAYS - 1; i++) {
                towns.tickOnlineDay(a.id());
                dev.primordia.neoforge.civ.rival.Contest.newDay(server);
                helper.assertTrue(data.existing(city, a.id()).orElseThrow().holds(), "Still Oakmere's while the days run");
            }
            towns.tickOnlineDay(a.id());
            List<String> lost = new java.util.ArrayList<>();
            java.util.function.Consumer<dev.primordia.api.event.CityEvent.Left> heard = e -> { if (e.getCity().equals(city)) lost.add(e.takenBy + " " + e.bar); };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, dev.primordia.api.event.CityEvent.Left.class, heard);
            try {
                dev.primordia.neoforge.civ.rival.Contest.newDay(server);
            } finally {
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(heard);
            }
            helper.assertTrue(lost.equals(List.of(b.id() + " TRADE")), "Whoever listens hears who took it, and how: " + lost);
            helper.assertFalse(data.existing(city, a.id()).orElseThrow().holds(), "Three of the holder's days: Oakmere lets it go");
            helper.assertTrue(data.existing(city, b.id()).orElseThrow().holds(), "Rivalton holds it now");
            helper.assertTrue(data.existing(city, a.id()).orElseThrow().footing() == 0, "The race for it begins again");
            var count = dev.primordia.neoforge.civ.Spire.count(server, a);
            helper.assertTrue(count.taken() == 1 && count.need() == count.atlas() - 1, "The lost city is excused from Oakmere's Spire");
            helper.assertTrue(data.existing(first, a.id()).orElseThrow().holds(), "The safe city stays");
        } finally {
            dev.primordia.neoforge.civ.rival.Contest.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.rival.Contest.forTestsForget(server, b.id());
            dev.primordia.neoforge.civ.rival.RivalCityData.get(server).forgetTown(b.id());
            towns.remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "free_cities", timeoutTicks = 200)
    public static void freeCitiesBetweenTwoTownsGoToTheMostLoyal(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 900, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        try {
            List<UUID> made = dev.primordia.neoforge.civ.rival.FreeCities.forTestsRaise(server, a, b);
            helper.assertTrue(!made.isEmpty() && made.size() <= dev.primordia.core.civ.rival.FreeCityRules.PER_PAIR, "Free cities rise between the towns");
            UUID city = made.get(0);
            var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
            helper.assertTrue(data.atlas(a.id()).contains(city) && data.atlas(b.id()).contains(city), "On both towns' Atlases");
            helper.assertTrue(dev.primordia.neoforge.civ.Spire.banners(server, a).stream().noneMatch(x -> made.contains(x.city())),
                    "Free cities never count for the Spire");

            dev.primordia.neoforge.civ.rival.RivalCities.addLoyalty(server, city, a.id(), 100, dev.primordia.core.civ.rival.LoyaltySource.TRADE);
            helper.assertFalse(data.existing(city, a.id()).orElseThrow().holds(), "Full loyalty still never joins a free city");
            helper.assertFalse(dev.primordia.neoforge.civ.rival.RivalCities.join(server, city, a.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 100),
                    "Nor can it be joined outright");

            dev.primordia.neoforge.civ.rival.RivalCities.setLoyalty(server, city, a.id(), 40, "test");
            dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, city, b.id(), Bar.SWAY, 30, "test");
            long before = dev.primordia.neoforge.money.Money.fund(server, a.id());
            dev.primordia.neoforge.civ.rival.FreeCities.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.FreeCities.holder(server, city).equals(java.util.Optional.of(a.id())), "Most loyalty holds it");
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, a.id()) > before, "The holder takes tribute");

            dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, city, b.id(), Bar.SWAY, 40, "test");
            dev.primordia.neoforge.civ.rival.FreeCities.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.FreeCities.holder(server, city).equals(java.util.Optional.of(a.id())), "A tie keeps the holder");
            dev.primordia.neoforge.civ.rival.RivalCities.setBar(server, city, b.id(), Bar.SWAY, 55, "test");
            dev.primordia.neoforge.civ.rival.FreeCities.newDay(server);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.FreeCities.holder(server, city).equals(java.util.Optional.of(b.id())), "Passed: the other town holds it");
        } finally {
            dev.primordia.neoforge.civ.rival.FreeCities.forTestsForget(server, a, b);
            dev.primordia.neoforge.civ.rival.RivalCityData.get(server).forgetTown(b.id());
            towns.remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "town_trade", timeoutTicks = 100)
    public static void aRouteBetweenTwoTeamsTownsPaysBothEnds(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MERCANTILE, 1, 0);
        towns.put(b);
        var plot = new dev.primordia.core.civ.CityPlan.Plot(dev.primordia.core.civ.CityPlan.Quarter.NORTH_EAST, 1, 0);
        towns.addBuilding(a.id(), new dev.primordia.core.civ.TownBuilding.Placed(dev.primordia.core.civ.TownBuilding.MARKET, plot, UUID.randomUUID(), true));
        BlockPos origin = dev.primordia.neoforge.civ.TownBuildings.origin(new BlockPos(a.hall().x(), a.hall().y(), a.hall().z()), plot, a.hall().y());
        helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getLevel().getBlockEntity(origin.above());
        try {
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.GLASS, 64));
            helper.assertTrue(dev.primordia.neoforge.civ.TownTrade.setWant(p, 1)
                    && dev.primordia.neoforge.civ.TownTrade.wants(server, a.id()).get(0).equals("minecraft:glass"), "Oakmere's Market wants glass");

            helper.assertFalse(dev.primordia.neoforge.civ.TownTrade.open(q, a.id()), "Meet first");
            dev.primordia.neoforge.civ.Diplomacy.meet(server, a.id(), b.id());
            helper.assertTrue(dev.primordia.neoforge.civ.TownTrade.open(q, a.id()), "Rivalton opens a route to Oakmere");

            long wealthB = dev.primordia.neoforge.money.Money.fund(server, b.id());
            long wealthA = dev.primordia.neoforge.money.Money.fund(server, a.id());
            q.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.GLASS, 40));
            helper.assertTrue(dev.primordia.neoforge.civ.TownTrade.handOver(q, a) && q.getMainHandItem().getCount() == 24, "A crate handed over");
            int glass = 0;
            for (int i = 0; i < chest.getContainerSize(); i++) if (chest.getItem(i).is(net.minecraft.world.item.Items.GLASS)) glass += chest.getItem(i).getCount();
            helper.assertTrue(glass == dev.primordia.core.civ.PlayerTrade.CRATE, "It lands in Oakmere's Market");
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, b.id()) - wealthB == dev.primordia.core.civ.PlayerTrade.senderPay(true)
                    && dev.primordia.neoforge.money.Money.fund(server, a.id()) - wealthA == dev.primordia.core.civ.PlayerTrade.RECEIVER_PAY,
                    "Both towns are paid, the sender more for a want");
            helper.assertTrue(dev.primordia.neoforge.civ.Diplomacy.relation(server, a.id(), b.id()).meter() == dev.primordia.core.civ.PlayerTrade.METER,
                    "The towns warm to each other");

            // The Market's other want is drawn from the town's random id, so pick a good it doesn't want (always
            // sending cobblestone failed whenever the draw wanted cobblestone).
            var wanted = dev.primordia.neoforge.civ.TownTrade.wants(server, a.id());
            String unwanted = java.util.stream.Stream.of("minecraft:cobblestone", "minecraft:dirt", "minecraft:gravel")
                    .filter(i -> !wanted.contains(i)).findFirst().orElseThrow();
            var d2 = dev.primordia.neoforge.civ.TownTrade.deliver(server, b, a, unwanted);
            helper.assertTrue(d2.isPresent() && !d2.get().wanted(), "Any good goes in person");
            helper.assertTrue(dev.primordia.neoforge.civ.TownTrade.deliver(server, b, a, "minecraft:glass").isEmpty(),
                    "A small town takes in " + dev.primordia.core.civ.PlayerTrade.MIN_RECEIVED + " crates a day");
        } finally {
            helper.getLevel().setBlockAndUpdate(origin.above(), Blocks.AIR.defaultBlockState());
            dev.primordia.neoforge.civ.TownTrade.Data.get(server).forget(a.id());
            dev.primordia.neoforge.civ.TownTrade.Data.get(server).forget(b.id());
            dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(a.id()));
            dev.primordia.neoforge.faction.Relations.forget(server, dev.primordia.core.faction.Side.town(b.id()));
            towns.remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** A rival city's army walks to the town it is after, shows its number, bleeds, and goes home beaten: its city misses whoever fell. */
    @GameTest(template = "floor", batch = "rival_armies", timeoutTicks = 200)
    public static void aRivalArmyWalksAndGoesHomeBeaten(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        BlockPos h = helper.absolutePos(HALL);
        data.put(withTrait(data.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).at(h.getX() + 900, h.getY(), h.getZ()).mustered());
        long day = dev.primordia.neoforge.clock.WorldClock.day(server);
        int guards = data.get(cityId).orElseThrow().guards(day);
        UUID army = dev.primordia.neoforge.civ.war.RivalArmies.forTestsSend(server, cityId, town.id(), h.getX() + 500, h.getZ());
        int sent = dev.primordia.neoforge.civ.war.RivalArmies.number(server, army);
        var units = dev.primordia.neoforge.civ.war.RivalArmies.units(server, army);
        helper.assertTrue(sent > 2 && data.get(cityId).orElseThrow().guards(day) == guards - sent, "The city has " + sent + " fewer to guard it");
        helper.assertTrue(units.stream().allMatch(u -> u.squad().troop().filter(t -> t.tier() == u.squad().rank().tier()).isPresent()), "Each squad is a troop of its rank: " + units);

        dev.primordia.neoforge.civ.war.RivalArmies.forTestsTick(server);
        var at = dev.primordia.neoforge.civ.war.RivalArmies.get(server, army).orElseThrow();
        helper.assertTrue(at.x() < h.getX() + 495 && at.x() > h.getX() + 480, "It walks towards the town: " + (at.x() - h.getX()));
        dev.primordia.neoforge.civ.war.RivalArmies.hold(server, army, true);
        dev.primordia.neoforge.civ.war.RivalArmies.forTestsTick(server);
        helper.assertTrue(dev.primordia.neoforge.civ.war.RivalArmies.get(server, army).orElseThrow().equals(at), "Held, it stays");
        dev.primordia.neoforge.civ.war.RivalArmies.hold(server, army, false);
        dev.primordia.neoforge.civ.war.RivalArmies.hold(server, UUID.randomUUID(), true);

        p.moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5);
        dev.primordia.neoforge.civ.war.RivalArmies.forTestsMove(server, army, h.getX() + 3, h.getZ() + 3);
        dev.primordia.neoforge.civ.war.RivalArmies.forTestsTick(server);
        var bearer = dev.primordia.neoforge.civ.war.RivalArmies.bearer(army).orElse(null);
        helper.assertTrue(bearer != null && bearer.armyFlag() == sent && !bearer.shouldBeSaved(), "One bearer with the number on its flag");
        helper.assertTrue(dev.primordia.neoforge.civ.war.RivalArmies.near(level, h.getX(), h.getZ(), 30).stream().anyMatch(a -> a.id().equals(army) && a.city().equals(cityId) && a.town().equals(town.id())), "It is found by those near");

        UUID squad = units.get(0).squad().id();
        dev.primordia.neoforge.civ.war.RivalArmies.fell(server, army, squad, true);
        dev.primordia.neoforge.civ.war.RivalArmies.fell(server, army, squad, false);
        dev.primordia.neoforge.civ.war.RivalArmies.fell(server, army, UUID.randomUUID(), true);
        helper.assertTrue(dev.primordia.neoforge.civ.war.RivalArmies.number(server, army) == sent - 2, "Two have fallen");
        var loaded = dev.primordia.neoforge.civ.rival.RivalCityData.FACTORY.deserializer().apply(data.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess());
        helper.assertTrue(loaded.get(cityId).equals(data.get(cityId)), "It is read as it was written");

        dev.primordia.neoforge.civ.war.RivalArmies.fought(server, army, dev.primordia.neoforge.civ.war.Armies.Outcome.LOST);
        dev.primordia.neoforge.civ.war.RivalArmies.forTestsMove(server, army, h.getX() + 890, h.getZ());
        dev.primordia.neoforge.civ.war.RivalArmies.forTestsTick(server);
        var home = data.get(cityId).orElseThrow();
        helper.assertTrue(home.roster().army().isEmpty() && bearer.isRemoved(), "Beaten, it is home again");
        helper.assertTrue(home.guards(day) == guards - 2 && home.guards(day + 2) == guards - 1 && home.roster().size() == guards - 1, "The hurt one is back in 2 days, and the dead one is gone");
        cleanUp(helper, tribe);
        helper.succeed();
    }

    // ---- the world closing (foundations step 4) ------------------------------------------------------------------

    /** A raid the world closes on is settled by the guards, as when everyone leaves, and members hear of it next login. */
    @GameTest(template = "floor", batch = "restart_town_raid", timeoutTicks = 100)
    public static void aTownRaidIsSettledWhenTheWorldCloses(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var towns = TownSavedData.get(server);
        var W = dev.primordia.core.sim.Resource.WEALTH;
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        BlockPos h = helper.absolutePos(HALL);
        data.put(withTrait(data.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER).at(h.getX() + 400, h.getY(), h.getZ()));
        emptyFund(server, town.id());
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 5000, "debug");
        p.moveTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5);
        dev.primordia.neoforge.civ.war.TownRaids.start(server, town, data.get(cityId).orElseThrow()).orElseThrow();
        var raiders = dev.primordia.neoforge.civ.war.TownRaids.forTestsRaiders(town.id());
        helper.assertTrue(!raiders.isEmpty(), "Raiders come");
        dev.primordia.neoforge.civ.war.TownRaids.stopping(server);
        helper.assertTrue(dev.primordia.neoforge.civ.war.TownRaids.raidOn(town.id()).isEmpty(), "The raid is over");
        helper.assertTrue(raiders.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "Its raiders are gone before the world is saved");
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, town.id()) == 4000, "No guards: the raiders carried off a fifth, as when everyone leaves");
        helper.assertTrue(!dev.primordia.neoforge.util.Notices.waiting(server, p.getUUID()).isEmpty(), "The member is told at their next login");
        dev.primordia.neoforge.util.Notices.deliver(p);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A siege between player towns being fought is saved, comes back after a restart, and dawn still ends it. */
    @GameTest(template = "floor", batch = "restart_player_siege", timeoutTicks = 100)
    public static void aPlayerSiegeBeingFoughtSurvivesARestart(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town a = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town b = new Town(UUID.randomUUID(), q.getUUID(), "Rivalton", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()),
                dev.primordia.core.civ.TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        var PS = dev.primordia.neoforge.civ.war.PlayerSieges.Fights.KIND;
        try {
            dev.primordia.neoforge.civ.Diplomacy.meet(server, a.id(), b.id());
            dev.primordia.neoforge.civ.Diplomacy.setMode(p, dev.primordia.core.civ.TownDiplomacy.Mode.OPEN);
            dev.primordia.neoforge.civ.Diplomacy.setMode(q, dev.primordia.core.civ.TownDiplomacy.Mode.OPEN);
            for (int i = 0; i < dev.primordia.core.civ.TownDiplomacy.MODE_DELAY_DAYS; i++) { towns.tickOnlineDay(a.id()); towns.tickOnlineDay(b.id()); }
            dev.primordia.neoforge.civ.Diplomacy.forTestsRivalSince(server, a.id(), b.id(), dev.primordia.neoforge.clock.WorldClock.day(server) - 1);
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = true;
            helper.assertTrue(dev.primordia.neoforge.civ.war.TownWars.declareTribute(p, b.id()), "At war");

            BlockPos gather = new BlockPos(b.hall().x() + 20, b.hall().y(), b.hall().z());
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsFight(server, a.id(), b.id(), gather, 0.4);
            helper.assertTrue(PS.get(server).isDirty(), "Starting a fight marks it to be saved");
            WorldStoreGameTests.reload(server, PS);
            var back = dev.primordia.neoforge.civ.war.PlayerSieges.active(server, b.id()).orElseThrow(() -> new AssertionError("The fight came back"));
            helper.assertTrue(back.attacker().equals(a.id()) && back.gather().equals(gather) && back.meter() == 0.4, "Where it was: " + back);
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsStep(server, b.id(), true);
            helper.assertTrue(dev.primordia.neoforge.civ.war.PlayerSieges.active(server, b.id()).isPresent(), "It is fought on by night");
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsStep(server, b.id(), false);
            helper.assertTrue(dev.primordia.neoforge.civ.war.PlayerSieges.active(server, b.id()).isEmpty(), "Dawn ends it");
        } finally {
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = null;
            dev.primordia.neoforge.civ.war.TownWars.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.war.PlayerSieges.forTestsForget(server, b.id());
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(a.id());
            dev.primordia.neoforge.civ.Diplomacy.Data.get(server).forget(b.id());
            towns.remove(b.id());
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    /** The world closing calls an assault off: the guards stand down, who fell is written down, and the camp is there when it opens. */
    @GameTest(template = "floor", batch = "restart_siege", timeoutTicks = 200)
    public static void anAssaultEndsWithTheWorldClosing(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var data = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        UUID cityId = dev.primordia.neoforge.civ.rival.RivalCities.ensureRing(server, town).get(0);
        BlockPos centre = helper.absolutePos(new BlockPos(3, 0, 3));
        var city = withTrait(data.get(cityId).orElseThrow(), dev.primordia.core.civ.rival.RivalTrait.BUILDER)
                .grown(1, 4, java.util.List.of(), dev.primordia.core.sim.Stockpile.EMPTY.add(dev.primordia.core.sim.Resource.WEALTH, 100)).mustered()
                .at(centre.getX(), centre.getY(), centre.getZ());
        data.put(city);
        data.setShown(cityId, 0, 0);
        BlockPos banner = helper.absolutePos(new BlockPos(1, 1, 6));
        helper.setBlock(new BlockPos(1, 1, 6), dev.primordia.neoforge.civ.war.Sieges.WAR_BANNER.get().defaultBlockState());
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.declare(p, banner, true), "Declared");
        p.moveTo(centre.getX() + 0.5, centre.getY() + 1, centre.getZ() + 0.5);
        for (int i = 0; i < 2; i++) SiegeGameTests.fight(server, cityId);
        var guards = dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, cityId);
        helper.assertTrue(!guards.isEmpty(), "The garrison stands");
        guards.get(0).invulnerableTime = 0;
        guards.get(0).hurt(level.damageSources().playerAttack(p), 1000);
        SiegeGameTests.fight(server, cityId);

        dev.primordia.neoforge.civ.war.Sieges.stopping(server);
        helper.assertTrue(guards.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "The guards stand down before the world is saved");
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.forTestsGarrison(cityId) == 0, "Tonight's live state is gone");
        WorldStoreGameTests.reload(server, dev.primordia.neoforge.civ.war.Sieges.Nights.KIND);
        dev.primordia.neoforge.civ.war.Sieges.restore(server);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.on(server, cityId).filter(x -> !x.fighting() && x.meter() == 0).isPresent(), "The camp is there, and no assault");
        SiegeGameTests.fight(server, cityId);
        SiegeGameTests.fight(server, cityId);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Sieges.forTestsDefenders(level, cityId).size() > 0, "It can be stormed again");
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, cityId);
        dev.primordia.neoforge.civ.war.Sieges.stopping(server);
        cleanUp(helper, tribe);
        helper.succeed();
    }

    /** A star falling when the world closes stays due, and falls again another night. */
    @GameTest(template = "floor", batch = "restart_skyfall", timeoutTicks = 100)
    public static void aFallingStarFallsAgainAfterARestart(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID town = UUID.randomUUID();
        var skyfall = dev.primordia.neoforge.civ.Skyfall.Data.get(server);
        dev.primordia.neoforge.civ.Skyfall.forTestsStart(helper.getLevel(), town, helper.absolutePos(new BlockPos(3, 1, 3)));
        helper.assertTrue(dev.primordia.neoforge.civ.Skyfall.forTestsFalling(town) && skyfall.pending(town), "Falling");
        int all = dev.primordia.core.civ.SkyfallRules.WAIT_TICKS + dev.primordia.core.civ.SkyfallRules.CROSS_TICKS + dev.primordia.core.civ.SkyfallRules.FALL_TICKS;
        dev.primordia.neoforge.civ.Skyfall.forTestsPass(server, all - 1);
        helper.assertTrue(dev.primordia.neoforge.civ.Skyfall.forTestsFalling(town) && skyfall.core(town).isEmpty(), "The town waits for it, then it crosses the sky, and only then it lands");
        dev.primordia.neoforge.civ.Skyfall.stopping();
        helper.assertTrue(!dev.primordia.neoforge.civ.Skyfall.forTestsFalling(town), "The fall in the sky is not kept");
        helper.assertTrue(skyfall.pending(town), "The star is still due (saved), so it falls again");
        skyfall.forget(town);
        helper.succeed();
    }

    // ---- Voyage, step 3: life on the planets ----------------------------------------------------------------------

    /**
     * Hush's life, end to end, on the test world (the functions take the planet by id, since the game test server
     * has no Hush dimension): four Lithic species from the species generator, the Survey Lens's firsts, the apex that
     * watches once every species is surveyed, its family's samples, and the Waymark's mark.
     */
    @GameTest(template = "floor", batch = "voyage_life", timeoutTicks = 100)
    public static void hushLifeIsSurveyedItsApexCalmedAndItsWaymarkTaken(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        chief(helper, p);
        var level = helper.getLevel();
        String hush = "primordia:hush";
        var planet = dev.primordia.neoforge.voyage.Planets.get(hush).orElseThrow();
        java.util.List<CreatureEntity> made = new java.util.ArrayList<>();
        BlockPos[] at0 = {helper.absolutePos(new BlockPos(3, 2, 1))};
        try {
            var family = dev.primordia.neoforge.voyage.PlanetLife.family(planet);
            helper.assertTrue(family.size() == 4 && family.contains("primordia:lithic_shell"), "Hush's family is the four Lithic parts: " + family);
            var species = dev.primordia.neoforge.voyage.PlanetLife.species(level, planet);
            helper.assertTrue(species.size() == 4, "Hush has four species: " + species.size());
            helper.assertTrue(species.stream().allMatch(g -> dev.primordia.core.wild.WildDesigns.valid(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE)),
                    "Each is a body the game accepts");
            helper.assertTrue(species.stream().anyMatch(g -> g.parts().stream().anyMatch(x -> x.partId().startsWith("primordia:lithic_"))),
                    "They wear the planet's own parts");

            // The Survey Lens: each species pays once, a second look pays nothing, and a stranger isn't native.
            for (int i = 0; i < species.size(); i++) {
                CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i, 2, 1));
                c.setGenome(species.get(i));
                made.add(c);
                dev.primordia.neoforge.voyage.PlanetLife.survey(p, hush, planet, c);
            }
            var firsts = dev.primordia.neoforge.voyage.PlanetLife.firsts(p, hush);
            helper.assertTrue(species.stream().allMatch(g -> firsts.contains(dev.primordia.core.voyage.SurveyRules.SPECIES + g.id())), "Every species is recorded");
            helper.assertTrue(firsts.contains(dev.primordia.core.voyage.SurveyRules.ALL_SPECIES), "And the whole set is a first of its own");
            int before = firsts.size();
            dev.primordia.neoforge.voyage.PlanetLife.survey(p, hush, planet, made.get(0));
            CreatureEntity stranger = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1, 2, 3));
            stranger.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(level, dev.primordia.neoforge.progress.ApexDesigns.BADLANDS));
            made.add(stranger);
            dev.primordia.neoforge.voyage.PlanetLife.survey(p, hush, planet, stranger);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.firsts(p, hush).size() == before, "A second look and a stranger add nothing");

            // The Waymark (the test stands the block itself in; the dais and standing stones need more room than a
            // test has). A player without Voyage's tools sees it but wakes no apex.
            BlockPos at = helper.absolutePos(new BlockPos(3, 2, 1));
            helper.assertTrue(!dev.primordia.neoforge.voyage.PlanetLife.tools(p), "No tools before Civilization is done");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsWake(p, level, hush, at);
            helper.assertTrue(level.getBlockState(at).is(dev.primordia.neoforge.voyage.Voyage.WAYMARK.get()), "The Waymark is built");
            java.util.function.Supplier<java.util.List<CreatureEntity>> apexes = () -> level.getEntitiesOfClass(CreatureEntity.class,
                    new net.minecraft.world.phys.AABB(at).inflate(12), dev.primordia.neoforge.voyage.PlanetLife::isApex);
            helper.assertTrue(apexes.get().isEmpty(), "No apex for a passenger");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(!dev.primordia.neoforge.voyage.PlanetLife.firsts(p, hush).contains(dev.primordia.core.voyage.SurveyRules.WAYMARK), "Nor a mark");

            Stages.completeCurrent(p);
            Towns.found(p, hall(helper, p), "Stillmere").orElseThrow();
            Stages.completeCurrent(p);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.tools(p), "Civilization done: the tools are theirs");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(!dev.primordia.neoforge.voyage.PlanetLife.firsts(p, hush).contains(dev.primordia.core.voyage.SurveyRules.WAYMARK), "The apex still guards it");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsWake(p, level, hush, at);
            dev.primordia.neoforge.voyage.PlanetLife.forTestsWake(p, level, hush, at);
            helper.assertTrue(apexes.get().size() == 1, "One apex wakes: " + apexes.get().size());
            CreatureEntity apex = apexes.get().get(0);
            made.add(apex);
            helper.assertTrue(apex.isApex() && dev.primordia.neoforge.voyage.PlanetLife.mayCalm(p, apex)
                    && dev.primordia.neoforge.progress.Goals.mayCalm(p, apex), "With every species surveyed it will watch your displays");
            helper.assertTrue(dev.primordia.neoforge.social.ImpressEncounter.taste(apex).likes().size() >= 1, "It has a taste");

            dev.primordia.neoforge.voyage.PlanetLife.survey(p, hush, planet, apex);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.firsts(p, hush).contains(dev.primordia.core.voyage.SurveyRules.APEX_SEEN), "The lens records the apex too");
            dev.primordia.neoforge.progress.Goals.apexDealt(p, apex, "calmed");
            var after = dev.primordia.neoforge.voyage.PlanetLife.firsts(p, hush);
            helper.assertTrue(after.contains(dev.primordia.core.voyage.SurveyRules.APEX) && after.contains(dev.primordia.core.voyage.SurveyRules.APEX_CALMED), "The apex is dealt with, calmly");
            var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, apex.getBoundingBox().inflate(6));
            for (String part : family)
                helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(p).unlockedParts().stream().anyMatch(id -> dev.primordia.core.part.PartTiers.baseOf(id).equals(dev.primordia.core.part.PartTiers.baseOf(part))),
                        "It gives " + part + ", straight into the part list");
            drops.forEach(net.minecraft.world.entity.Entity::discard);

            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.firsts(p, hush).contains(dev.primordia.core.voyage.SurveyRules.WAYMARK), "The mark is taken");
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.waymarks(p) == 1, "One Waymark for the team");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsWake(p, level, hush, at);
            helper.assertTrue(apexes.get().size() == 1, "No second apex once it is dealt with");

            var page = dev.primordia.neoforge.voyage.PlanetLife.page(p);
            var entry = page.planets().stream().filter(e -> e.id().equals(hush)).findFirst().orElseThrow();
            // Everything but the landing itself, which only being on Hush records, and its mineral, which nobody has dug.
            helper.assertTrue(entry.done() == entry.lines().size() - 2 && entry.family().equals("Lithic"), "The journal page is filled: " + entry.done() + " of " + entry.lines().size());
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.read(dev.primordia.neoforge.voyage.PlanetLife.write(page)).equals(page), "The page survives the trip to the client");
            helper.succeed();
        } finally {
            made.forEach(net.minecraft.world.entity.Entity::discard);
            dev.primordia.neoforge.voyage.PlanetLife.forTestsForget(p.server, p.getUUID(), hush);
            level.setBlockAndUpdate(at0[0], Blocks.AIR.defaultBlockState());
        }
    }

    /**
     * Selke, Scald and Brumal each have what Hush has: a family of four parts that covers the planet's own hazard,
     * species from the species generator, an apex built from the family that answers the planet's voice, and a
     * Waymark that isn't on a landing zone.
     */
    @GameTest(template = "floor", batch = "voyage_life", timeoutTicks = 100)
    public static void everyRingPlanetHasAFamilySpeciesAnApexAndAVoice(GameTestHelper helper) {
        var level = helper.getLevel();
        var loader = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        record Want(String id, String family, String prefix, dev.primordia.core.voyage.Hazard hazard, dev.primordia.core.social.Display voice) {}
        var wants = java.util.List.of(
                new Want("primordia:hush", "Lithic", "primordia:lithic_", dev.primordia.core.voyage.Hazard.NO_AIR, dev.primordia.core.social.Display.GLOW),
                new Want("primordia:selke", "Abyssal", "primordia:abyssal_", dev.primordia.core.voyage.Hazard.PRESSURE, dev.primordia.core.social.Display.DANCE),
                new Want("primordia:scald", "Scoria", "primordia:scoria_", dev.primordia.core.voyage.Hazard.HEAT, dev.primordia.core.social.Display.FLARE),
                new Want("primordia:brumal", "Mammoth", "primordia:mammoth_", dev.primordia.core.voyage.Hazard.COLD, dev.primordia.core.social.Display.CALL),
                new Want("primordia:verdance", "Mycel", "primordia:mycel_", dev.primordia.core.voyage.Hazard.DARK, dev.primordia.core.social.Display.GLOW),
                new Want("primordia:loft", "Aerial", "primordia:aerial_", null, dev.primordia.core.social.Display.DANCE));
        java.util.Set<java.util.UUID> apexes = new java.util.HashSet<>();
        java.util.Set<String> allSpecies = new java.util.HashSet<>();
        for (Want w : wants) {
            var planet = dev.primordia.neoforge.voyage.Planets.get(w.id()).orElseThrow();
            helper.assertTrue(planet.life().family().equals(w.family()) && (w.hazard() == null ? planet.hazards().isEmpty() : planet.hazards().contains(w.hazard().id)),
                    w.id() + " names its family and hazard");
            var family = dev.primordia.neoforge.voyage.PlanetLife.family(planet);
            helper.assertTrue(family.size() == 4 && family.stream().allMatch(x -> x.startsWith(w.prefix())), w.id() + "'s family is four parts: " + family);
            java.util.Set<String> abilities = new java.util.HashSet<>();
            java.util.Set<dev.primordia.core.part.PartSlot> slots = new java.util.HashSet<>();
            for (String part : family) {
                abilities.addAll(loader.all().get(part).abilities());
                slots.add(loader.all().get(part).slot());
            }
            helper.assertTrue(slots.size() == 4, w.id() + "'s family has a body, a detail, a leg and a mouth: " + slots);
            helper.assertTrue(w.hazard() == null || w.hazard().resist(abilities, java.util.Set.of()) >= 1, w.id() + "'s family covers its hazard: " + abilities);
            // The ring planets speak in one display; the outer planets' apexes ask for two.
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.voices(planet).size() == (planet.ring() == 3 ? 2 : 1),
                    w.id() + "'s voices: " + dev.primordia.neoforge.voyage.PlanetLife.voices(planet));
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.voice(planet).orElse(null) == w.voice(), w.id() + " speaks in " + w.voice());

            var species = dev.primordia.neoforge.voyage.PlanetLife.species(level, planet);
            helper.assertTrue(species.size() >= 3, w.id() + " has species: " + species.size());
            for (var g : species) {
                helper.assertTrue(dev.primordia.core.wild.WildDesigns.valid(g, loader), w.id() + ": a species is a body the game accepts: " + g.name() + " "
                        + g.parts().stream().map(x -> x.partId()).toList() + " "
                        + dev.primordia.core.part.GenomeValidator.validate(null, g, loader, new dev.primordia.core.part.GenomeValidator.PlayerContext(
                                java.util.Set.copyOf(g.parts().stream().map(x -> x.partId()).toList()), Integer.MAX_VALUE, 999))
                        + " moves " + dev.primordia.core.part.StatCalculator.profile(g, loader).canMove());
                helper.assertTrue(allSpecies.add(g.id().toString()), w.id() + ": a species is its own, not another planet's");
            }
            helper.assertTrue(species.stream().anyMatch(g -> g.parts().stream().anyMatch(x -> x.partId().startsWith(w.prefix()))), w.id() + ": they wear the planet's own parts");

            var apex = dev.primordia.core.look.ApexLook.bare(dev.primordia.neoforge.progress.ApexDesigns.load(level, net.minecraft.resources.ResourceLocation.parse(planet.life().apex())));
            helper.assertTrue(dev.primordia.core.wild.WildDesigns.valid(apex, loader), w.id() + "'s apex is a body the game accepts: "
                    + dev.primordia.core.part.GenomeValidator.validate(null, apex, loader, new dev.primordia.core.part.GenomeValidator.PlayerContext(
                            java.util.Set.copyOf(apex.parts().stream().map(x -> x.partId()).toList()), Integer.MAX_VALUE, 999))
                    + " moves " + dev.primordia.core.part.StatCalculator.profile(apex, loader).canMove());
            helper.assertTrue(apexes.add(apex.id()), w.id() + "'s apex is its own");
            helper.assertTrue(family.stream().allMatch(part -> apex.parts().stream().anyMatch(x -> x.partId().equals(part))), w.id() + "'s apex wears the whole family");

            helper.assertTrue(planet.life().hasWaymark(), w.id() + " has a Waymark");
            int wx = planet.life().waymark().get(0), wz = planet.life().waymark().get(1);
            for (var zone : planet.zones()) {
                double far = Math.hypot(zone.get(0) - wx, zone.get(1) - wz);
                helper.assertTrue(far > 64, w.id() + "'s Waymark is clear of a landing zone: " + far);
            }
        }
        // The apex of a planet with air answers its own world's voice and nothing else.
        var scald = dev.primordia.neoforge.voyage.Planets.get("primordia:scald").orElseThrow();
        CreatureEntity apex = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
        apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(level, net.minecraft.resources.ResourceLocation.parse(scald.life().apex())));
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        var taste = dev.primordia.neoforge.social.ImpressEncounter.taste(apex);
        helper.assertTrue(taste.likes(dev.primordia.core.social.Display.FLARE) && !taste.likes(dev.primordia.core.social.Display.DANCE)
                && !taste.likes(dev.primordia.core.social.Display.CALL), "Scald's apex answers Flare alone");
        apex.discard();
        helper.succeed();
    }

    /**
     * The outer planets: Verdance's and Loft's apexes ask for two displays and nothing else, and Fallow, the dead
     * world, has no apex at all. Its Waymark stays dark until the planet is Living and the town has a colony there.
     */
    @GameTest(template = "floor", batch = "voyage_life", timeoutTicks = 100)
    public static void outerApexesAskForTwoDisplaysAndFallowWakesWhenItsLandLives(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Greywake").orElseThrow();
        Stages.completeCurrent(p);
        var level = helper.getLevel();
        var server = level.getServer();
        String fallow = "primordia:fallow";
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 1));
        try {
            record Two(String id, dev.primordia.core.social.Display a, dev.primordia.core.social.Display b) {}
            for (Two w : java.util.List.of(new Two("primordia:verdance", dev.primordia.core.social.Display.GLOW, dev.primordia.core.social.Display.FLARE),
                    new Two("primordia:loft", dev.primordia.core.social.Display.DANCE, dev.primordia.core.social.Display.CALL))) {
                var planet = dev.primordia.neoforge.voyage.Planets.get(w.id()).orElseThrow();
                CreatureEntity apex = Primordia.CREATURE.get().create(level);
                apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(level, net.minecraft.resources.ResourceLocation.parse(planet.life().apex())));
                apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
                var taste = dev.primordia.neoforge.social.ImpressEncounter.taste(apex);
                helper.assertTrue(taste.likes().size() == 2 && taste.likes(w.a()) && taste.likes(w.b()) && taste.strict(), w.id() + "'s apex asks for " + w.a() + " and " + w.b() + ": " + taste.likes());
                apex.discard();
            }

            var planet = dev.primordia.neoforge.voyage.Planets.get(fallow).orElseThrow();
            helper.assertTrue(planet.life().hasWaymark() && !planet.life().hasApex() && dev.primordia.neoforge.voyage.PlanetLife.family(planet).isEmpty()
                    && dev.primordia.neoforge.voyage.PlanetLife.species(level, planet).isEmpty(), "Fallow has a Waymark and nothing living");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsWake(p, level, fallow, at);
            helper.assertTrue(level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at).inflate(12),
                    dev.primordia.neoforge.voyage.PlanetLife::isApex).isEmpty(), "No apex wakes on a dead world");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(!dev.primordia.neoforge.voyage.PlanetLife.firsts(p, fallow).contains(dev.primordia.core.voyage.SurveyRules.WAYMARK), "Dark with no outpost");
            // A colony on a planet that is only Settled isn't enough; Living is.
            dev.primordia.neoforge.voyage.Voyage.Data.get(server).putOutpost(dev.primordia.core.voyage.Outpost.found(town.id(), fallow, "primordia:fallow", 0, 64, 0, 0));
            dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, fallow, 2);
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(!dev.primordia.neoforge.voyage.PlanetLife.firsts(p, fallow).contains(dev.primordia.core.voyage.SurveyRules.WAYMARK), "Dark until the planet is Living");
            dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, fallow, 3);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.living(p, fallow), "The land is Living");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            var firsts = dev.primordia.neoforge.voyage.PlanetLife.firsts(p, fallow);
            helper.assertTrue(firsts.contains(dev.primordia.core.voyage.SurveyRules.LIVING) && firsts.contains(dev.primordia.core.voyage.SurveyRules.WAYMARK), "Living, the Waymark gives its mark: " + firsts);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.waymarks(p) == 1, "And it counts for the team");
            helper.succeed();
        } finally {
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            dev.primordia.neoforge.voyage.Voyage.Data.get(server).forTestsRemoveOutpost(town.id(), fallow);
            dev.primordia.neoforge.voyage.Climates.forTestsForget(server, fallow);
            dev.primordia.neoforge.voyage.PlanetLife.forTestsForget(server, p.getUUID(), fallow);
        }
    }

    /**
     * The ending, on the test world: marks open nothing, the Kiln's Keeper wears every family and asks for
     * every display, the hearth is guarded until the Keeper is dealt with, and rekindling pays its rewards once.
     */
    @GameTest(template = "floor", batch = "voyage_life", timeoutTicks = 100)
    public static void theKilnOpensItsKeeperIsCalmedAndItIsRekindled(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        chief(helper, p);
        Stages.completeCurrent(p);
        Towns.found(p, hall(helper, p), "Emberwick").orElseThrow();
        Stages.completeCurrent(p);
        var level = helper.getLevel();
        var server = level.getServer();
        String kiln = "primordia:kiln";
        var planet = dev.primordia.neoforge.voyage.Planets.get(kiln).orElseThrow();
        var loader = dev.primordia.neoforge.data.PartDataLoader.INSTANCE;
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 1));
        java.util.List<String> marked = java.util.List.of("primordia:hush", "primordia:selke", "primordia:scald", "primordia:brumal", "primordia:loft");
        try {
            helper.assertTrue(planet.ring() == 0 && planet.reachable() && !planet.silent(), "The Kiln is built, and every voice carries there");
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.waymarkPlanets() == 7, "Seven planets have a Waymark");
            for (String m : marked) dev.primordia.neoforge.voyage.PlanetLife.forTestsGiveMark(p, m);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.waymarks(p) == 5 && !dev.primordia.neoforge.voyage.Voyage.found(p).contains("ring4"), "Marks give no drive now");
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.species(level, planet).isEmpty(), "The Kiln has no species of its own");

            // The Keeper wakes at the hearth.
            dev.primordia.neoforge.voyage.PlanetLife.forTestsWake(p, level, kiln, at);
            var keepers = level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at).inflate(12),
                    c -> dev.primordia.neoforge.voyage.PlanetLife.apexOf(c).map(e -> e.getKey().equals(kiln)).orElse(false));
            helper.assertTrue(keepers.size() == 1, "One Keeper wakes: " + keepers.size() + " tools " + dev.primordia.neoforge.voyage.PlanetLife.tools(p)
                    + " firsts " + dev.primordia.neoforge.voyage.PlanetLife.firsts(p, kiln) + " near " + level.getEntitiesOfClass(CreatureEntity.class,
                    new net.minecraft.world.phys.AABB(at).inflate(12)).stream().map(c -> c.getName().getString() + "/" + c.isApex() + "/" + c.genome().map(g -> g.id()).orElse(null)).toList()
                    + " want " + dev.primordia.neoforge.progress.ApexDesigns.idOf(net.minecraft.resources.ResourceLocation.parse(planet.life().apex())));
            CreatureEntity keeper = keepers.get(0);
            var body = dev.primordia.core.look.ApexLook.bare(keeper.genome().orElseThrow());
            helper.assertTrue(dev.primordia.core.wild.WildDesigns.valid(body, loader), "The Keeper is a body the game accepts: "
                    + dev.primordia.core.part.GenomeValidator.validate(null, body, loader, new dev.primordia.core.part.GenomeValidator.PlayerContext(
                            java.util.Set.copyOf(body.parts().stream().map(x -> x.partId()).toList()), Integer.MAX_VALUE, 999)));
            for (String prefix : java.util.List.of("primordia:lithic_", "primordia:abyssal_", "primordia:scoria_", "primordia:mammoth_"))
                helper.assertTrue(body.parts().stream().anyMatch(x -> x.partId().startsWith(prefix)), "The Keeper wears a part of " + prefix);
            var taste = dev.primordia.neoforge.social.ImpressEncounter.taste(keeper);
            for (var d : dev.primordia.core.social.Display.values()) helper.assertTrue(taste.likes(d), "The Keeper asks for " + d);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.mayCalm(p, keeper), "It watches the displays of whoever holds the marks");

            // The hearth is dark until the Keeper is dealt with.
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(!dev.primordia.neoforge.voyage.PlanetLife.kilnLit(p), "The Keeper still guards the hearth");
            dev.primordia.neoforge.voyage.PlanetLife.apexDealt(p, keeper, "calmed");
            keeper.discard();
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.kilnLit(p) && dev.primordia.neoforge.voyage.PlanetLife.kilnBurns(server), "The Kiln is rekindled");
            helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.voyage.Voyage.STARSEED.get()) == 1
                    && p.getInventory().countItem(dev.primordia.neoforge.voyage.Voyage.KILN_FIRE_ITEM.get()) == 1, "A Starseed and a Kiln Fire");
            helper.assertTrue(dev.primordia.neoforge.stage.Lineage.rows(p).stream().anyMatch(r -> r.mark() == dev.primordia.core.lineage.LineageRules.Mark.KINDLER
                    && r.detail().contains("calmed")), "The Kindler mark is on the Lineage");
            helper.assertTrue(!Stages.progress(p).completed().contains(Stage.VOYAGE), "Voyage goes on: five worlds to wake");
            helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.waymarks(p) == 5, "The hearth isn't a Waymark mark");

            // Once only.
            dev.primordia.neoforge.voyage.PlanetLife.forTestsUseWaymark(p, level, at);
            helper.assertTrue(p.getInventory().countItem(dev.primordia.neoforge.voyage.Voyage.STARSEED.get()) == 1, "Rewards are paid once");
            dev.primordia.neoforge.voyage.PlanetLife.forTestsWake(p, level, kiln, at);
            helper.assertTrue(level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at).inflate(12),
                    c -> c.isAlive() && dev.primordia.neoforge.voyage.PlanetLife.isApex(c)).isEmpty(), "The Keeper doesn't wake again for them");

            var page = dev.primordia.neoforge.voyage.PlanetLife.page(p).planets().stream().filter(e -> e.id().equals(kiln)).findFirst().orElseThrow();
            helper.assertTrue(page.lines().stream().anyMatch(l -> l.key().equals("rekindle") && l.done())
                    && page.lines().stream().anyMatch(l -> l.key().equals("keeper_calmed") && l.done()), "The journal page reads rekindled");
            // The Starseed answers its Kindler, and needs water. Asked from high up, out of reach of the water in other tests' plots.
            p.moveTo(p.getX(), p.getY() + 100, p.getZ());
            helper.assertTrue(dev.primordia.neoforge.tidepool.TidePool.starseedBlocked(p).equals(dev.primordia.core.tidepool.NewGeneration.NO_WATER),
                    "The Starseed needs water: " + dev.primordia.neoforge.tidepool.TidePool.starseedBlocked(p));
            helper.succeed();
        } finally {
            level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
            dev.primordia.neoforge.voyage.PlanetLife.forTestsForget(server, p.getUUID(), kiln);
        }
    }

    // ---- Voyage, step 1: the Launch Pad and the ship --------------------------------------------------------------

    /**
     * Every open planet's dimension file reads, and its terrain generates land at a sensible height. The game test
     * server builds its world without datapack dimensions, so this checks them the way world creation reads them.
     */
    @GameTest(template = "floor", batch = "voyage_worlds")
    public static void everyPlanetWorldReadsAndHasGround(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, server.registryAccess());
        int checked = 0;
        for (var e : dev.primordia.neoforge.voyage.Planets.all().entrySet()) {
            String dim = e.getValue().dimension();
            if (!e.getValue().reachable() || dim.startsWith("minecraft:")) continue;
            var id = net.minecraft.resources.ResourceLocation.parse(dim);
            var file = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "dimension/" + id.getPath() + ".json");
            var res = server.getResourceManager().getResource(file);
            helper.assertTrue(res.isPresent(), "No dimension file for " + dim);
            com.google.gson.JsonElement json;
            try (var reader = res.get().openAsReader()) {
                json = com.google.gson.JsonParser.parseReader(reader);
            } catch (java.io.IOException ex) {
                throw new net.minecraft.gametest.framework.GameTestAssertException(dim + ": " + ex);
            }
            var stem = net.minecraft.world.level.dimension.LevelStem.CODEC.parse(ops, json)
                    .getOrThrow(err -> new net.minecraft.gametest.framework.GameTestAssertException(dim + " doesn't read: " + err));
            if (e.getValue().ring() == 0) { // the Kiln is a flat forge floor, not terrain
                helper.assertTrue(stem.generator() instanceof net.minecraft.world.level.levelgen.FlatLevelSource, dim + " is flat");
                checked++;
                continue;
            }
            helper.assertTrue(stem.generator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator, dim + " uses noise terrain");
            var gen = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) stem.generator();
            var type = stem.type().value();
            var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(),
                    server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 12345L);
            var heights = net.minecraft.world.level.LevelHeightAccessor.create(type.minY(), type.height());
            int tallest = Integer.MIN_VALUE;
            for (int x = -512; x <= 512; x += 128)
                for (int z = -512; z <= 512; z += 128)
                    tallest = Math.max(tallest, gen.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, heights, random));
            helper.assertTrue(tallest > type.minY() + 32 && tallest < type.minY() + type.height() - 16, dim + " has ground at a sensible height: " + tallest);
            checked++;
        }
        helper.assertTrue(checked >= 7, "Checked every planet world: " + checked);
        helper.succeed();
    }

    /**
     * The pilot's own client is what moves a ship, so every client must be told whose ship it is. Once nothing told
     * them: no client took the helm, the server waited for one, and the ship never left the pad.
     */
    @GameTest(template = "floor", batch = "voyage_void", timeoutTicks = 100)
    public static void aShipTellsClientsWhoseItIs(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(2, 4, 2));
        var ship = dev.primordia.neoforge.voyage.Voids.forTestsShip(level, at,
                dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART));
        java.util.UUID owner = ship.owner();
        helper.assertTrue(owner != null, "The ship has an owner");
        var sent = ship.getEntityData().getNonDefaultValues();
        helper.assertTrue(sent != null && sent.stream().anyMatch(v -> java.util.Optional.of(owner).equals(v.value())),
                "What a client is sent about a ship names its owner");
        // And a ship read back from the save still tells them.
        var tag = new net.minecraft.nbt.CompoundTag();
        ship.saveWithoutId(tag);
        var again = dev.primordia.neoforge.voyage.Voyage.SHIP.get().create(level);
        again.load(tag);
        var resent = again.getEntityData().getNonDefaultValues();
        helper.assertTrue(resent != null && resent.stream().anyMatch(v -> java.util.Optional.of(owner).equals(v.value())),
                "A loaded ship still names its owner to clients");
        ship.discard();
        helper.succeed();
    }

    /** Corsairs, the Ward shield and a Derelict: the dangers over the planets (VoidRules). */
    @GameTest(template = "floor", batch = "voyage_void", timeoutTicks = 100)
    public static void corsairsFallWardsHoldAndDerelictsHoldLoot(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(new BlockPos(2, 4, 2));
        var V = dev.primordia.neoforge.voyage.Voyage.Data.get(level.getServer());
        // A Corsair has a raider's thin hull, and brought down by a player it drops blaze rods and gives up its Ward shield.
        var c = dev.primordia.neoforge.voyage.Voids.forTestsCorsair(level, at);
        helper.assertTrue(c.getMaxHealth() == c.kindHull() && c.kindHull() >= 90 && c.kindHull() <= 135 && c.wardUp() && c.shieldPool() == c.shieldMax() && c.shieldMax() >= 40,
                "A Corsair is a fighter: its kind's hull and a raised shield, by its ring: " + c.getMaxHealth() + ", " + c.shieldMax());
        helper.assertTrue(c.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND) == net.minecraft.world.InteractionResult.PASS, "No boarding a Corsair");
        c.hurt(level.damageSources().playerAttack(p), 1000f);
        helper.assertTrue(!c.isAlive(), "Brought down");
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.getBoundingBox().inflate(4));
        helper.assertTrue(drops.stream().anyMatch(i -> i.getItem().is(net.minecraft.world.item.Items.BLAZE_ROD)), "It drops blaze rods");
        helper.assertTrue(V.drives(p.getUUID()).contains(dev.primordia.core.voyage.VoidRules.CORSAIR_FIND), "The first one gives up its Ward shield");
        drops.forEach(net.minecraft.world.entity.Entity::discard);
        // A raised Ward shield's pool takes a hit before the hull.
        var plain = dev.primordia.neoforge.voyage.Voids.forTestsShip(level, at.east(4), dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART));
        var warded = dev.primordia.neoforge.voyage.Voids.forTestsShip(level, at.west(4),
                dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).with(dev.primordia.core.voyage.ShipPart.WARD_SHIELD));
        warded.setWard(true);
        float before = plain.getHealth();
        plain.hurt(level.damageSources().generic(), 10f);
        warded.hurt(level.damageSources().generic(), 10f);
        helper.assertTrue(before - plain.getHealth() == 10f && before - warded.getHealth() == 0f && Math.abs(warded.shieldPool() - (warded.shieldMax() - 10f)) < 0.01f,
                "The Ward's pool takes it: " + (before - plain.getHealth()) + " vs " + (before - warded.getHealth()) + ", pool " + warded.shieldPool() + " of " + warded.shieldMax());
        plain.discard();
        warded.discard();
        // A Derelict: a wreck on the ground with a chest of salvage.
        BlockPos wreck = dev.primordia.neoforge.voyage.Voids.forTestsDerelict(level, at);
        var chest = level.getBlockEntity(wreck.offset(0, 0, 1));
        helper.assertTrue(chest instanceof net.minecraft.world.level.block.entity.ChestBlockEntity cb && !cb.isEmpty(), "A chest of salvage at the wreck");
        helper.assertTrue(level.getBlockState(wreck).is(Blocks.IRON_BLOCK), "A hull of iron");
        for (int dx = -4; dx <= 3; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++)
            level.setBlockAndUpdate(wreck.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
        V.forTestsForgetDrives(p.getUUID());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "voyage_pad", timeoutTicks = 100)
    public static void theStarCoreBuildsALaunchPadThatStartsVoyage(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        BlockPos pad = helper.absolutePos(new BlockPos(6, 21, 0)); // clear of the hall and the plots around: its deck hangs in the air
        boolean handedOff = false;
        try {
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsPlacePad(p, level, pad)
                    .equals(java.util.Optional.of(dev.primordia.core.voyage.VoyageRules.PadRefusal.NO_STAR)), "No pad before the star falls");
            helper.assertTrue(Stages.current(p).equals(Stage.CIVILIZATION), "Still in Civilization");

            // The star falls well away from the town, and the leader takes the core: Civilization is done.
            BlockPos h = helper.absolutePos(HALL);
            int x = h.getX() + 400, z = h.getZ();
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
            BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
            BlockPos core = dev.primordia.neoforge.civ.Skyfall.forTestsLand(level, town.id(), ground);
            dev.primordia.neoforge.civ.Skyfall.forTestsUse(p, core);
            helper.assertTrue(Stages.progress(p).completed().contains(Stage.CIVILIZATION), "Taking the core finishes Civilization");
            helper.assertTrue(Stages.current(p).equals(Stage.CIVILIZATION), "Voyage waits for its act");
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.goals(p).get(0).text().startsWith("Craft a Launch Pad"), "The goal points at the pad");

            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsPlacePad(p, level, ground.above(2))
                    .equals(java.util.Optional.of(dev.primordia.core.voyage.VoyageRules.PadRefusal.NOT_TOWN_LAND)), "Not off the town's land");
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsPlacePad(p, level, pad).isEmpty(), "The pad goes down in town");
            helper.assertTrue(Stages.current(p).equals(Stage.VOYAGE), "Placing it starts Voyage: " + Stages.current(p));
            helper.assertTrue(dev.primordia.neoforge.stage.Transitions.has(p, "stages/launch"), "The stage moment's advancement");
            helper.assertTrue(dev.primordia.core.stage.StageRules.allows(dev.primordia.neoforge.voyage.Voyage.holdings(p),
                    dev.primordia.core.stage.StageRules.Feature.VOYAGE_PILOT), "The leader may fly");
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsPlacePad(p, level, pad.east(2))
                    .equals(java.util.Optional.of(dev.primordia.core.voyage.VoyageRules.PadRefusal.HAS_PAD)), "One pad a town");

            // No materials, no ship; with them, a Dart on the pad.
            p.getInventory().clearContent();
            dev.primordia.neoforge.voyage.Voyage.forTestsUsePad(p, level, pad);
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).isEmpty(), "Nothing to build it with");
            for (var e : dev.primordia.core.voyage.Hull.DART.cost.entrySet())
                p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                        net.minecraft.resources.ResourceLocation.parse(e.getKey())), e.getValue()));
            dev.primordia.neoforge.voyage.Voyage.forTestsUsePad(p, level, pad);
            var ship = dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A ship is made"));
            helper.assertTrue(ship.design().equals(dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART)) && p.getUUID().equals(ship.owner()), "A Dart, the leader's");
            helper.assertTrue(p.getInventory().isEmpty(), "Paid in full");
            helper.assertTrue(ship.blockPosition().getY() > pad.getY(), "On the pad");

            // Boarding: the owner takes the helm; a stranger can't get on.
            p.startRiding(ship);
            helper.assertTrue(ship.getControllingPassenger() == p, "The owner is the pilot");
            ServerPlayer stranger = TestPlayers.mock(helper);
            NestBlock.hatch(stranger);
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsBoardRefusal(stranger, ship).isPresent(), "A stranger can't board");

            // Fly off, and the pad calls it back for free, the same ship.
            p.stopRiding();
            ship.teleportTo(pad.getX() + 30, pad.getY() + 20, pad.getZ());
            dev.primordia.neoforge.voyage.Voyage.forTestsUsePad(p, level, pad);
            helper.assertTrue(ship.isAlive() && ship.getX() == pad.getX() + 0.5 && ship.getZ() == pad.getZ() + 0.5 && ship.getY() > pad.getY(), "Recalled to the pad, or over what stands round it");
            int gen = ship.generation();

            // Beaten: it is crippled where it is, its cargo stays, and the pad mends it.
            ship.bay().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));
            ship.hurt(level.damageSources().generic(), 1000f);
            helper.assertTrue(ship.isAlive() && ship.crippled() && !ship.bay().isEmpty(), "Crippled, with its cargo");
            for (int i = 0; i < 51; i++) dev.primordia.neoforge.voyage.Voyage.forTestsSecond(level, ship);
            helper.assertTrue(!ship.crippled() && ship.getHealth() == ship.getMaxHealth() && ship.generation() == gen, "Whole again, the same ship");
            ship.bay().clearContent();
            var again = ship;

            // A stale body of an older generation never joins the world.
            var copy = dev.primordia.neoforge.voyage.Voyage.forTestsStaleCopy(level, again);
            helper.assertTrue(!level.addFreshEntity(copy) || copy.isRemoved(), "A stale copy is turned away");

            // Step 2: climb above the clouds and jump to Hush, then come home for free.
            var V = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
            V.putShip(V.ship(p.getUUID()).orElseThrow().withFuel(3));
            p.startRiding(again, true);
            again.teleportTo(again.getX(), 100, again.getZ());
            helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, "primordia:hush"), "Too low to jump");
            again.teleportTo(again.getX(), 215, again.getZ());
            helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, "primordia:selke"), "A closed planet can't be reached");
            // The game test server builds its world without datapack dimensions, so Hush stands in on the Nether there.
            var planets = new java.util.LinkedHashMap<>(dev.primordia.neoforge.voyage.Planets.all());
            // A fresh spot each run (by the test's own position), so nothing left from an earlier run is there.
            int landX = (pad.getX() / 8) & ~15, landZ = (pad.getZ() / 8) & ~15;
            var realHush = planets.get("primordia:hush");
            String hushDim = realHush.dimension();
            if (server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(hushDim))) == null) {
                hushDim = "minecraft:the_nether";
                var stand = new java.util.LinkedHashMap<>(planets);
                stand.put("primordia:hush", new dev.primordia.core.voyage.Planet(realHush.name(), realHush.ring(), realHush.angle(), hushDim, true,
                        realHush.gravity(), realHush.hazards(), java.util.List.of(java.util.List.of(landX, landZ)), 0, realHush.blurb()));
                dev.primordia.neoforge.voyage.Planets.REGISTRY.load(stand);
            }
            helper.assertTrue(p.getVehicle() == again && again.getControllingPassenger() == p, "Piloting: " + p.getVehicle() + " " + again.getControllingPassenger());
            // A mock player doesn't hold chunks loaded the way a real one does, so the test holds the landing loaded.
            var target = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    net.minecraft.resources.ResourceLocation.parse(hushDim)));
            int landCX = hushDim.equals(realHush.dimension()) ? 0 : landX >> 4, landCZ = hushDim.equals(realHush.dimension()) ? 0 : landZ >> 4;
            target.setChunkForced(landCX, landCZ, true);
            helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "primordia:hush"), "The jump to Hush");
            helper.assertTrue(p.level().dimension().location().toString().equals(hushDim), "The pilot is on Hush: " + p.level().dimension());
            helper.assertTrue(V.ship(p.getUUID()).orElseThrow().fuel() == 2, "One fuel for ring 1");
            // The arrival loads over the next ticks, as it would for a player; then the rest.
            final String hushAt = hushDim;
            handedOff = true;
            helper.runAfterDelay(20, () -> {
                try {
                    String hushDim2 = hushAt;
                    dev.primordia.neoforge.voyage.Jumps.forTestsRemountNow(server);
                    // The game test world may drop the arrival (mock players don't hold chunks loaded); then the
                    // test puts the current body back where it landed and seats the pilot, as the remount would.
                    var there = dev.primordia.neoforge.voyage.Voyage.forTestsBodyOrRemake(p, (net.minecraft.server.level.ServerLevel) p.level(), p.blockPosition());
                    if (p.getVehicle() != there) p.startRiding(there, true);
                    helper.assertTrue(there.level().dimension().location().toString().equals(hushDim2) && p.getVehicle() == there, "Seated again in the new body");
                    helper.assertTrue(!again.isAlive(), "The old body is gone");
                    var hush = (net.minecraft.server.level.ServerLevel) there.level();
                    var beacon = V.beacon(p.getUUID(), hushDim2);
                    helper.assertTrue(beacon.isPresent() && hush.getBlockState(beacon.get()).is(dev.primordia.neoforge.voyage.Voyage.LANDING_BEACON.get()), "A Landing Beacon under the landing");
                    helper.assertTrue(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY) < 0.05, "Low gravity on Hush");
                    // No air on Hush: a bare body has no cover, a turtle shell keeps the air in. (A mock player
                    // counts as creative, so the meter itself is covered by VoyageTests.)
                    var planetHere = dev.primordia.neoforge.voyage.Planets.at(hush).orElseThrow();
                    helper.assertTrue(dev.primordia.neoforge.voyage.Planets.cover(p, planetHere) < 1, "No cover from no air");
                    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TURTLE_HELMET));
                    helper.assertTrue(dev.primordia.neoforge.voyage.Planets.cover(p, planetHere) == 1, "A turtle shell keeps the air in");
                    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.item.ItemStack.EMPTY);
                    // Home, with an empty tank: it's always free.
                    V.putShip(V.ship(p.getUUID()).orElseThrow().withFuel(0));
                    p.teleportTo(hush, there.getX(), there.getY() + 1, there.getZ(), 0, 0);
                    p.startRiding(there, true);
                    there.teleportTo(there.getX(), 215, there.getZ());
                    helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "home"), "Home is free");
                    helper.assertTrue(p.level() == level, "Back home");
                    helper.assertTrue(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY) > 0.07, "Normal gravity at home");
                    dev.primordia.neoforge.voyage.Jumps.forTestsRemountNow(server);
                    hush.setBlockAndUpdate(beacon.get(), Blocks.AIR.defaultBlockState());
                    p.stopRiding();
                    dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).ifPresent(net.minecraft.world.entity.Entity::discard);
                    dev.primordia.neoforge.voyage.Planets.REGISTRY.load(planets);
                    target.setChunkForced(landCX, landCZ, false);

                    again.discard();
                    level.setBlockAndUpdate(core, Blocks.AIR.defaultBlockState());
                    for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                        for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) level.setChunkForced(cx, cz, false);
                } finally {
                    level.setBlockAndUpdate(pad, Blocks.AIR.defaultBlockState());
                    dev.primordia.neoforge.voyage.Voyage.forTestsForget(server, town.id(), List.of(p.getUUID()));
                    cleanUp(helper, tribe);
                }
                helper.succeed();
            });
        } finally {
            if (!handedOff) {
                level.setBlockAndUpdate(pad, Blocks.AIR.defaultBlockState());
                dev.primordia.neoforge.voyage.Voyage.forTestsForget(server, town.id(), List.of(p.getUUID()));
                cleanUp(helper, tribe);
            }
        }
    }

    /**
     * {@code /primordia space planet test} from the helm: the planet is made while the server runs, and the ordinary
     * jump takes the ship, its pilot and a passenger there, sets a Landing Beacon and brings them home again.
     */
    @GameTest(template = "floor", batch = "runtime_planets_ship", timeoutTicks = 60000)
    public static void aPilotJumpsToAPlanetMadeWhileTheServerRuns(GameTestHelper helper) {
        toAPlanetAndBack(helper, false);
    }

    /**
     * The same from the galaxy map: the pilot hops to a star with no planet file, reads its planets from orbit, picks
     * one and lands on it, with the ship and a passenger. Nothing about it is kept until they do.
     */
    @GameTest(template = "floor", batch = "runtime_planets_landing", timeoutTicks = 60000)
    public static void aPilotLandsOnAPlanetOfAnOrdinaryStar(GameTestHelper helper) {
        toAPlanetAndBack(helper, true);
    }

    private static void toAPlanetAndBack(GameTestHelper helper, boolean fromTheMap) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var star = dev.primordia.neoforge.voyage.Galaxies.forTestsEmptyStar(p);
        var planet = fromTheMap ? dev.primordia.neoforge.voyage.Landings.prepare(server, star.address()).join().stream().sorted(java.util.Comparator.comparing(r -> r.life().isNone())).findFirst().orElseThrow() : dev.primordia.core.galaxy.TestPlanets.MOON;
        String there0 = planet.id().dimension();
        BlockPos pad = helper.absolutePos(new BlockPos(6, 21, 0)); // clear of the hall and the plots around: its deck hangs in the air
        BlockPos h = helper.absolutePos(HALL);
        int x = h.getX() + 400, z = h.getZ();
        final BlockPos[] core = {null};
        final java.util.List<net.minecraft.world.entity.Entity> made = new java.util.ArrayList<>();
        Runnable cleanUp = () -> {
            p.stopRiding();
            made.forEach(net.minecraft.world.entity.Entity::discard);
            dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).ifPresent(net.minecraft.world.entity.Entity::discard);
            level.setBlockAndUpdate(pad, Blocks.AIR.defaultBlockState());
            if (core[0] != null) level.setBlockAndUpdate(core[0], Blocks.AIR.defaultBlockState());
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) level.setChunkForced(cx, cz, false);
            dev.primordia.neoforge.voyage.Voyage.forTestsForget(server, town.id(), List.of(p.getUUID()));
            dev.primordia.neoforge.voyage.PlanetLife.forTestsForget(server, p.getUUID(), there0);
            if (fromTheMap) dev.primordia.neoforge.voyage.Galaxies.forTestsForget(server, List.of(town.id(), p.getUUID()), star.address());
            cleanUp(helper, tribe);
        };
        boolean handedOff = false;
        try {
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
            BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
            core[0] = dev.primordia.neoforge.civ.Skyfall.forTestsLand(level, town.id(), ground);
            dev.primordia.neoforge.civ.Skyfall.forTestsUse(p, core[0]);
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsPlacePad(p, level, pad).isEmpty(), "The pad goes down in town");
            p.getInventory().clearContent();
            give(p, dev.primordia.core.voyage.Hull.DART.cost);
            dev.primordia.neoforge.voyage.Voyage.forTestsUsePad(p, level, pad);
            var ship = dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).orElseThrow();
            var rider = net.minecraft.world.entity.EntityType.CHICKEN.create(level);
            rider.moveTo(ship.position());
            level.addFreshEntity(rider);
            made.add(rider);
            p.startRiding(ship, true);
            helper.assertTrue(rider.startRiding(ship, true), "A passenger sits behind");
            ship.bay().setItem(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));

            java.util.function.Consumer<String> run = c -> server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(2).withSuppressedOutput(), c);
            helper.assertTrue(!dev.primordia.neoforge.worldgen.RuntimePlanets.isOpen(planet.id()), "No test planet yet");
            if (fromTheMap) {
                var V = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
                var record = V.ship(p.getUUID()).orElseThrow();
                var deep = record.withDesign(record.design().with(dev.primordia.core.voyage.ShipPart.DEEP_DRIVE));
                ship.teleportTo(ship.getX(), 215, ship.getZ());
                V.putShip(deep.withFuel(3));
                helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, there0) && p.level() == level, "Not to a star nobody has charted");
                helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + star.address()), "The hop to the star");
                V.putShip(deep.withFuel(0)); // going down from orbit is free
                var scan = dev.primordia.neoforge.voyage.Landings.forTestsScan(p);
                helper.assertTrue(scan.getAllKeys().stream().filter(k -> k.startsWith("primordia:galaxy/" + star.address() + "/")).count() == dev.primordia.core.galaxy.StarSystem.of(star).worlds().size()
                        && scan.getCompound(there0).getString("Name").equals(planet.name()) && !scan.getCompound(there0).getString("Kind").isEmpty(), "Every planet here is read from orbit: " + scan);
                helper.assertTrue(dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, there0).isEmpty(), "And none is kept for that");
            }
            int dna = Evolution.get(p).dna();
            // The planet is made first, and the jump waits until its landing is loaded: a mock player doesn't hold chunks
            // the way a real one does, and test ticks run many times faster than new ground is made.
            var there = dev.primordia.neoforge.worldgen.RuntimePlanets.make(server, planet);
            helper.assertTrue(there != null, "The planet is made");
            there.setChunkForced(0, 0, true);
            for (int cx = -2; cx <= 2; cx++) for (int cz = -2; cz <= 2; cz++) there.getChunk(cx, cz); // what a ticking chunk needs round it
            handedOff = true;
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(there.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(0, 0))
                    && there.isPositionEntityTicking(BlockPos.ZERO), "Waiting for the landing to load")).thenExecute(() -> {
                if (fromTheMap) helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, there0), "The map's Jump lands there");
                else run.accept("primordia space planet test");
                helper.assertTrue(p.level() == there, "The pilot is on the new planet: " + p.level().dimension().location());
                helper.assertTrue(!ship.isAlive() && !rider.isAlive(), "The old bodies are gone from home");
            }).thenWaitUntil(() -> {
                var body = dev.primordia.neoforge.voyage.Voyage.forTestsBody(p);
                helper.assertTrue(body.isPresent() && p.getVehicle() == body.get() && body.get().getPassengers().size() == 2, "Waiting for both riders to be seated");
            }).thenExecute(() -> {
                var body = dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).orElseThrow();
                helper.assertTrue(body.level() == there && body.getControllingPassenger() == p, "The pilot has the helm there");
                helper.assertTrue(body.bay().getItem(0).is(net.minecraft.world.item.Items.DIAMOND), "The cargo came too");
                made.addAll(body.getPassengers().stream().filter(e -> e != p).toList());
                var beacon = dev.primordia.neoforge.voyage.Voyage.Data.get(server).beacon(p.getUUID(), planet.id().dimension());
                helper.assertTrue(beacon.isPresent() && there.getBlockState(beacon.get()).is(dev.primordia.neoforge.voyage.Voyage.LANDING_BEACON.get()), "A Landing Beacon under the landing");
                helper.assertTrue(Math.abs(p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY) - 0.08 * planet.gravity()) < 0.001, "The planet's own gravity");
                if (fromTheMap) {
                    helper.assertTrue(dev.primordia.neoforge.voyage.Galaxies.forTestsAt(p).address() == star.address(), "Still at its star");
                    dev.primordia.neoforge.voyage.PlanetLife.forTestsSecond(p);
                    helper.assertTrue(Evolution.get(p).dna() == dna, "Landing on a generated planet pays nothing by itself");
                    helper.assertTrue(dev.primordia.neoforge.voyage.PlanetLife.page(p).planets().stream().anyMatch(e -> e.name().equals(planet.name())), "It has a page in the Journal");
                    // The lens counts its creatures as it does a story planet's.
                    var known = dev.primordia.neoforge.voyage.PlanetLife.species(there, planet.planet());
                    helper.assertTrue(known.isEmpty() == planet.life().isNone(), "It has creatures if its recipe says so: " + planet.life());
                    for (var g : known) {
                        var one = dev.primordia.neoforge.Primordia.CREATURE.get().create(there);
                        one.setGenome(g);
                        dev.primordia.neoforge.voyage.PlanetLife.survey(p, there0, planet.planet(), one);
                    }
                    helper.assertTrue(known.stream().allMatch(g -> dev.primordia.neoforge.voyage.PlanetLife.firsts(p, there0).contains(dev.primordia.core.voyage.SurveyRules.SPECIES + g.id())), "Each species is surveyed");
                } else run.accept("primordia space planet prune");
                helper.assertTrue(dev.primordia.neoforge.worldgen.RuntimePlanets.isOpen(planet.id()), "Open while someone is there");
                body.teleportTo(body.getX(), 215, body.getZ());
                helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "home"), "The way home is the ordinary jump");
                helper.assertTrue(p.level() == level, "Home again");
            }).thenExecuteAfter(5, () -> {
                dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).ifPresent(b -> made.addAll(b.getPassengers().stream().filter(e -> e != p).toList()));
                if (fromTheMap) helper.assertTrue(dev.primordia.neoforge.worldgen.RuntimePlanets.drop(server, planet.id()) == dev.primordia.neoforge.worldgen.RuntimePlanets.Answer.STARTED, "It can be dropped");
                else run.accept("primordia space planet drop");
            }).thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.worldgen.RuntimePlanets.isOpen(planet.id())
                    && !dev.primordia.neoforge.worldgen.RuntimePlanets.isFiling(planet.id()), "Waiting for the planet to go")).thenExecute(() -> {
                helper.assertTrue(dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, planet.id().dimension()).isEmpty(), "Dropped");
                cleanUp.run();
            }).thenSucceed();
        } finally {
            if (!handedOff) cleanUp.run();
        }
    }

    // ---- Voyage: the Shipyard and outposts ----------------------------------------------------------------------

    static void give(ServerPlayer p, Map<String, Integer> cost) {
        for (var e : cost.entrySet())
            p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    net.minecraft.resources.ResourceLocation.parse(e.getKey())), e.getValue()));
    }

    /**
     * A pilot refits their ship at the pad, founds an outpost on a planet (the End stands in: the test server has no
     * datapack dimensions), builds it with the town's own blueprint and stockpile, and its goods come home.
     */
    @GameTest(template = "floor", batch = "voyage_outpost", timeoutTicks = 100)
    public static void aPilotRefitsTheirShipAndFoundsAnOutpost(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var V = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
        BlockPos pad = helper.absolutePos(new BlockPos(6, 21, 0)); // clear of the hall and the plots around: its deck hangs in the air
        BlockPos chest = pad.east(2);
        var end = server.getLevel(net.minecraft.world.level.Level.END);
        BlockPos site = new BlockPos(40, 80, 40);
        BlockPos h = helper.absolutePos(HALL);
        int x = h.getX() + 400, z = h.getZ();
        final BlockPos[] core = {null};
        Runnable cleanUp = () -> {
            p.teleportTo(level, pad.getX() + 0.5, pad.getY() + 1, pad.getZ() + 2.5, 0, 0);
            dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).ifPresent(net.minecraft.world.entity.Entity::discard);
            dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, town.id());
            dev.primordia.neoforge.voyage.Climates.forTestsForget(server, "primordia:the_end");
            for (BlockPos b : BlockPos.betweenClosed(site.offset(-7, -1, -7), site.offset(7, 0, 7))) end.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) end.setChunkForced((site.getX() >> 4) + cx, (site.getZ() >> 4) + cz, false);
            level.setBlockAndUpdate(chest, Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pad, Blocks.AIR.defaultBlockState());
            if (core[0] != null) level.setBlockAndUpdate(core[0], Blocks.AIR.defaultBlockState());
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) level.setChunkForced(cx, cz, false);
            dev.primordia.neoforge.voyage.Voyage.forTestsForget(server, town.id(), List.of(p.getUUID()));
            cleanUp(helper, tribe);
        };
        boolean handedOff = false;
        try {
            // The planet's ground is loaded now, so kin can step out onto it a few ticks on.
            for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) {
                end.setChunkForced((site.getX() >> 4) + cx, (site.getZ() >> 4) + cz, true);
                end.getChunk((site.getX() >> 4) + cx, (site.getZ() >> 4) + cz);
            }
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
            BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
            core[0] = dev.primordia.neoforge.civ.Skyfall.forTestsLand(level, town.id(), ground);
            dev.primordia.neoforge.civ.Skyfall.forTestsUse(p, core[0]);
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsPlacePad(p, level, pad).isEmpty(), "The pad goes down in town");
            p.getInventory().clearContent();
            give(p, dev.primordia.core.voyage.Hull.DART.cost);
            dev.primordia.neoforge.voyage.Voyage.forTestsUsePad(p, level, pad);
            var ship = dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A ship is made"));
            var starter = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART);
            helper.assertTrue(ship.design().equals(starter) && V.ship(p.getUUID()).orElseThrow().design().equals(starter), "The Dart is the starter design");

            // The Shipyard's refit: a module not found yet and a ship that fails its flight check are refused, a new module is
            // paid for, and the body changes in place.
            var P = dev.primordia.core.voyage.ShipPart.PLATING;
            var locked = starter.with(dev.primordia.core.voyage.ShipPart.FAR_DRIVE);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Voyage.refit(p, pad, locked.encode()), "A drive not found yet is refused");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Voyage.refit(p, pad, "s1|x|dart|plating|tank|hold|"), "A bad code is refused");
            var armoured = starter.withName("Bulwark").with(P).with(dev.primordia.core.voyage.ShipPart.DEEP_HOLD);
            p.getInventory().clearContent();
            helper.assertTrue(!dev.primordia.neoforge.voyage.Voyage.refit(p, pad, armoured.encode()), "A refit costs its new modules");
            give(p, dev.primordia.core.voyage.ship.ShipCost.refit(starter, armoured).pay());
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.refit(p, pad, armoured.encode()), "Paid, the refit goes through");
            helper.assertTrue(p.getInventory().isEmpty(), "Only the new modules were paid for");
            helper.assertTrue(ship.isAlive() && ship.design().equals(armoured), "The same body, the new layout");
            helper.assertTrue(ship.getMaxHealth() == dev.primordia.core.voyage.Hull.DART.hull + P.hull, "Plating adds hull: " + ship.getMaxHealth());
            helper.assertTrue(ship.stats().rows() == 3 && V.ship(p.getUUID()).orElseThrow().design().equals(armoured), "A deep hold, saved on the record");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Voyage.refit(p, pad, armoured.encode()), "The same layout again changes nothing");

            // A cabin in place of the hold: refused while there is cargo aboard, and then four can ride.
            ship.bay().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
            var plating = armoured.modules().stream().filter(m -> m.id().equals(P.id)).findFirst().orElseThrow();
            var bus = armoured.with(dev.primordia.core.voyage.ShipPart.CABIN).remove(plating);
            var change = dev.primordia.core.voyage.ship.ShipCost.refit(armoured, bus);
            give(p, change.pay());
            helper.assertTrue(!dev.primordia.neoforge.voyage.Voyage.refit(p, pad, bus.encode()), "The diamonds would have nowhere to go");
            helper.assertTrue(ship.design().equals(armoured) && ship.bay().getItem(0).getCount() == 3, "So nothing changed and nothing fell out");
            ship.bay().removeItemNoUpdate(0);
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.refit(p, pad, bus.encode()), "Refit to a cabin");
            helper.assertTrue(ship.stats().seats() == 4 && ship.stats().rows() == 0, "Four seats and no hold");
            for (var e : change.back().entrySet()) helper.assertTrue(e.getValue() == p.getInventory().countItem(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    net.minecraft.resources.ResourceLocation.parse(e.getKey()))), "What came off comes back in full: " + e);
            give(p, dev.primordia.core.voyage.ship.ShipCost.refit(bus, armoured).pay());
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.refit(p, pad, armoured.encode()), "And back again");
            p.getInventory().clearContent();
            helper.assertTrue(ship.design().equals(armoured), "Back to the armoured layout");

            var O = dev.primordia.core.voyage.ColonyRules.Refusal.NOT_A_PLANET;
            helper.assertTrue(dev.primordia.neoforge.voyage.Outposts.found(p, level, pad.east(4)).equals(java.util.Optional.of(O)), "Home is not a planet");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Voyage.found(p).contains(dev.primordia.core.voyage.ShipRules.OUTPOST_FIND), "No Hauler yet");
            p.teleportTo(end, site.getX() + 1.5, site.getY(), site.getZ() + 0.5, 0, 0); // wait on the planet while the ground loads
            for (BlockPos b : BlockPos.betweenClosed(site.offset(-7, -1, -7), site.offset(7, -1, 7))) end.setBlockAndUpdate(b, Blocks.END_STONE.defaultBlockState());
            handedOff = true;
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(end.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(site))
                    && end.isPositionEntityTicking(site), "Waiting for the ground to load")).thenExecute(() -> {
            try {
            // An outpost goes on a planet, not at home.
            for (BlockPos b : BlockPos.betweenClosed(site.offset(-7, -1, -7), site.offset(7, -1, 7))) end.setBlockAndUpdate(b, Blocks.END_STONE.defaultBlockState());
            for (BlockPos b : BlockPos.betweenClosed(site.offset(-3, 0, -3), site.offset(3, 3, 3))) end.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
            // The kit is used on a Nest there: its Builder is the first colonist, and stays the player's own resident.
            end.setBlockAndUpdate(site.below(), Primordia.NEST.get().defaultBlockState());
            var nest = (dev.primordia.neoforge.entity.NestBlockEntity) end.getBlockEntity(site.below());
            nest.claim(p);
            nest.setNestLevel(3);
            var settler = Primordia.CREATURE.get().create(end);
            settler.setGenome(NestWorkGameTests.worker(p.getUUID()));
            settler.moveTo(site.getX() + 2.5, site.getY(), site.getZ() + 0.5);
            settler.tame(p);
            helper.assertTrue(end.addFreshEntity(settler), "The settler is in the world");
            helper.assertTrue(dev.primordia.neoforge.entity.NestKeeping.settle(nest, settler) == null
                    && dev.primordia.neoforge.nest.NestJobs.pin(nest, settler.getUUID(), dev.primordia.core.sim.Roles.BUILDER), "A Builder lives at the Nest");
            var kit = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.voyage.Outposts.KIT.get());
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, kit);
            p.gameMode.useItemOn(p, end, kit, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(site.getBottomCenter(), net.minecraft.core.Direction.UP, site.below(), false));
            helper.assertTrue(kit.isEmpty(), "The kit is used up");
            p.getInventory().clearContent();
            helper.assertTrue(end.getBlockState(site).is(dev.primordia.neoforge.voyage.Outposts.OUTPOST.get()), "Its block stands");
            var outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            helper.assertTrue(outpost.town().equals(town.id()) && outpost.planet().equals("primordia:the_end"), "It is the town's, on this planet: " + outpost.planet());
            helper.assertTrue(outpost.colonists().size() == 2, "Two kin step out of the kit: " + outpost.colonists().size());
            helper.assertTrue(outpost.colonists().get(0).equals(settler.getUUID()) && nest.hasResident(settler.getUUID()) && p.getUUID().equals(settler.getOwnerUUID()),
                    "The Nest's Builder is the first colonist, still a resident and still theirs");
            helper.assertTrue(dev.primordia.neoforge.nest.NestJobs.builds(settler, site.offset(13, 0, 7))
                    || dev.primordia.neoforge.nest.NestJobs.doing(settler, nest) != dev.primordia.core.job.DayRoutine.Doing.WORK, "It builds on the colony's plots, but for its break, its meal and the night");
            for (UUID c : outpost.colonists().subList(1, 2)) {
                var kin = (dev.primordia.neoforge.entity.CreatureEntity) end.getEntity(c);
                helper.assertTrue(kin != null, "The colonist is in the world");
                helper.assertTrue(kin.work.job() == dev.primordia.core.work.Job.BUILDER, "A colonist is a builder: " + kin.work.job());
                helper.assertTrue(dev.primordia.neoforge.ownership.Ownership.owner(kin).equals(java.util.Optional.of(dev.primordia.core.ownership.Owner.settlement(town.id()))),
                        "A colonist belongs to the town: " + dev.primordia.neoforge.ownership.Ownership.owner(kin));
            }
            helper.assertTrue(dev.primordia.neoforge.voyage.Outposts.found(p, end, site.east(40))
                    .equals(java.util.Optional.of(dev.primordia.core.voyage.ColonyRules.Refusal.TOWN_FULL)), "A Barren planet of the home star holds one colony of each town");
            helper.assertTrue(V.beacon(p.getUUID(), "minecraft:the_end").orElseThrow().equals(site), "You wake at the outpost");
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.found(p).contains(dev.primordia.core.voyage.ShipRules.OUTPOST_FIND), "The first outpost brings the Hauler");

            // The Town Blueprint builds it: the town's own buildings and stockpile, on the outpost's plots.
            var data = dev.primordia.neoforge.civ.TownSavedData.get(server);
            data.putLedger(town.id(), data.ledger(town.id()).receive(dev.primordia.core.sim.Resource.MATERIALS, 300));
        dev.primordia.neoforge.money.Money.earnFund(server, town.id(), 3000, "debug");
            long before = data.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
            var plan = dev.primordia.neoforge.civ.TownBuildings.planOf(p).orElseThrow();
            helper.assertTrue(plan.hall().equals(site) && plan.rings() == dev.primordia.core.voyage.ColonyRules.RINGS, "The blueprint's ghost snaps to the outpost's plots");
            BlockPos plotA = site.offset(13, 0, -7), plotB = site.offset(13, 0, 7);
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, end, dev.primordia.core.civ.TownBuilding.BARRACKS, plotA).isEmpty(), "A Barracks has no use out there");
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, end, dev.primordia.core.civ.TownBuilding.HOUSE, site.offset(2, 0, 2)).isEmpty(), "The square is not a plot");
            var house = dev.primordia.neoforge.civ.TownBuildings.place(p, end, dev.primordia.core.civ.TownBuilding.HOUSE, plotA);
            helper.assertTrue(house.isPresent() && house.get().dimension().equals("minecraft:the_end"), "A House is planned on a plot: materials "
                    + data.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) + ", role " + dev.primordia.neoforge.civ.Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.BUILD).isPresent()
                    + ", plot " + dev.primordia.neoforge.civ.TownBuildings.plotAt(site, plotA, 2) + ", palette " + plan.wood()
                    + ", open orders " + dev.primordia.neoforge.work.WorkData.get(server).board().all().size());
            helper.assertTrue(data.ledger(town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == before - dev.primordia.core.civ.TownBuilding.HOUSE.materials, "Paid from the stockpile at home");
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.place(p, end, dev.primordia.core.civ.TownBuilding.HOUSE, plotA).isEmpty(), "A plot holds one building");
            helper.assertTrue(dev.primordia.neoforge.civ.TownBuildings.plotAt(site, site.offset(24, 0, 7), plan.rings()).map(dev.primordia.core.civ.CityPlan.Plot::ring).equals(java.util.Optional.of(2)),
                    "Past the inner street there is a ring more");
            helper.assertTrue(data.buildings(town.id()).stream().noneMatch(b -> b.order().equals(house.get().id())), "It is the outpost's building, not the town's");
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            helper.assertTrue(outpost.buildings().size() == 1 && dev.primordia.core.voyage.ColonyRules.made(outpost, dev.primordia.core.voyage.TerraRules.Stage.BARREN) == 1, "Unfinished, it adds nothing yet");

            // No Workshop, no refit out here; with one, the Shipyard opens at the outpost.
            var there = dev.primordia.neoforge.voyage.Voyage.forTestsRecall(p, end, site.offset(3, 0, 0));
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyDesk.act(p, site, "home", "") && p.level() == end, "With their ship on the planet they fly home in it");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Voyage.refit(p, site, starter.encode()), "No refit at an outpost without a Workshop");
            var shop = dev.primordia.neoforge.civ.TownBuildings.place(p, end, dev.primordia.core.civ.TownBuilding.WORKSHOP, plotB);
            helper.assertTrue(shop.isPresent(), "A Workshop is planned");
            dev.primordia.neoforge.voyage.Outposts.forTestsFinish(server, outpost);
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            helper.assertTrue(dev.primordia.core.voyage.ColonyRules.made(outpost, dev.primordia.core.voyage.TerraRules.Stage.BARREN) == 2 && outpost.has(dev.primordia.core.civ.TownBuilding.WORKSHOP), "Finished: two lots a day and a Workshop");
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.refit(p, site, starter.withName("Bulwark").with(P).encode()), "The Workshop refits the ship parked there (a module taken off comes back)");
            helper.assertTrue(there.design().has(P) && there.stats().rows() == 1, "Refitted away from home");
            dev.primordia.neoforge.voyage.Outposts.forTestsTick(server);
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            helper.assertTrue(outpost.colonists().size() == 4, "A House brings two more colonists while you are there: " + outpost.colonists().size());
            settler.setOrder(dev.primordia.core.companion.Order.FOLLOW);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow().colonists().contains(settler.getUUID()), "Back in the pack, it is no colonist");
            settler.discard();
            dev.primordia.neoforge.voyage.Outposts.forTestsTick(server);
            helper.assertTrue(dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow().colonists().size() == 4, "And another steps out in its place");

            // DNA trains the colonists: those there, those who step out later, and it is kept.
            dev.primordia.neoforge.tribe.TribeUpgradeData upgrades = dev.primordia.neoforge.tribe.TribeUpgradeData.get(server);
            var hand = (dev.primordia.neoforge.entity.CreatureEntity) end.getEntity(dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow().colonists().get(0));
            float untrained = hand.getMaxHealth();
            p.teleportTo(end, site.getX() + 1.5, site.getY(), site.getZ() + 0.5, 0, 0);
            Evolution.set(p, Evolution.get(p).withDna(599));
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyDesk.act(p, site, "train", "") && Evolution.get(p).dna() == 599, "599 DNA trains nobody");
            Evolution.set(p, Evolution.get(p).withDna(1900));
            helper.assertTrue(dev.primordia.neoforge.voyage.ColonyDesk.act(p, site, "train", "") && Evolution.get(p).dna() == 1300, "The first training costs 600: " + Evolution.get(p).dna());
            helper.assertTrue(Math.abs(hand.getMaxHealth() - untrained * 1.15) < 0.1 && hand.training() == 1, "A colonist there has 15% more health and a crest: " + untrained + " to " + hand.getMaxHealth());
            hand.discard();
            dev.primordia.neoforge.voyage.Outposts.colonistDied(hand);
            dev.primordia.neoforge.voyage.Outposts.forTestsTick(server);
            var later = dev.primordia.neoforge.voyage.Outposts.loadedColonists(server, town.id());
            helper.assertTrue(later.size() == 4 && later.stream().allMatch(c -> c.training() == 1) && later.get(3).getHealth() == later.get(3).getMaxHealth(), "The next to step out is trained too: " + later.stream().map(c -> c.training() + " at " + c.getHealth() + "/" + c.getMaxHealth()).toList());

            // A blight comes while somebody is there: trained colonists go for it.
            dev.primordia.neoforge.voyage.Climates.forTestsStrike(server, dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow(), dev.primordia.core.voyage.Threats.Kind.BLIGHT);
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            var sick = dev.primordia.neoforge.voyage.ColonyThreats.forTestsParty(outpost);
            helper.assertTrue(!sick.isEmpty(), "The blight's sick creatures are there");
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            helper.assertTrue(later.stream().allMatch(c -> c.getTarget() != null && sick.contains(c.getTarget())), "Every trained colonist goes for one");
            sick.forEach(net.minecraft.world.entity.Entity::discard);
            later.forEach(c -> c.setTarget(null));
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyThreats.forTestsWaiting(outpost), "The blight is over");

            int turrets = dev.primordia.neoforge.voyage.ColonyThreats.forTestsTurrets(server, outpost);
            helper.assertTrue(dev.primordia.neoforge.voyage.ColonyDesk.act(p, site, "train", "") && Evolution.get(p).dna() == 100, "The second costs 1,200: " + Evolution.get(p).dna());
            helper.assertTrue(dev.primordia.neoforge.voyage.ColonyThreats.forTestsTurrets(server, outpost) == turrets + 1, "Fully trained, they hold off as much as one more turret");
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyDesk.act(p, site, "train", "") && Evolution.get(p).dna() == 100, "There is no third");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeUpgradeData.FACTORY.deserializer().apply(upgrades.save(new net.minecraft.nbt.CompoundTag(), server.registryAccess()), server.registryAccess())
                    .forTestsState(town.id()).colonistTier() == 2, "Saved and loaded");
            upgrades.forTestsForget(town.id()); // what follows counts the turrets there were
            later.forEach(c -> dev.primordia.neoforge.tribe.TribeUpgradeData.applyColonist(c, dev.primordia.core.tribe.TribeUpgrades.State.NONE));

            // Set down at the outpost, the tank fills for free.
            V.putShip(V.ship(p.getUUID()).orElseThrow().withFuel(0));
            there.setOnGround(true);
            dev.primordia.neoforge.voyage.Outposts.forTestsShipSecond(end, there);
            helper.assertTrue(V.ship(p.getUUID()).orElseThrow().fuel() == there.stats().tank(), "Refuelled for free");

            // Dawn: the lots go home to the pad's depot, then into a chest by the pad.
            dev.primordia.neoforge.voyage.Outposts.forTestsDawn(server, outpost, 1);
            int lot = dev.primordia.core.voyage.ColonyRules.LOT;
            helper.assertTrue(V.depot(town.id()).values().stream().mapToInt(Integer::intValue).sum() == 2 * lot, "Two lots reached the pad: " + V.depot(town.id()));
            helper.assertTrue(V.depot(town.id()).keySet().stream().allMatch(k -> dev.primordia.core.voyage.ColonyRules.products("primordia:the_end").contains(k)), "Of the planet's goods");
            dev.primordia.neoforge.voyage.Outposts.forTestsDawn(server, outpost, 30);
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            helper.assertTrue(outpost.waiting() <= dev.primordia.core.voyage.ColonyRules.STORE && outpost.waiting() > 0, "A month away fills the store and no more: " + outpost.waiting());
            int owed = V.depot(town.id()).values().stream().mapToInt(Integer::intValue).sum();
            level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            dev.primordia.neoforge.voyage.Outposts.forTestsTick(server);
            helper.assertTrue(V.depot(town.id()).isEmpty(), "The depot is emptied into the chest");
            var box = (net.minecraft.world.Container) level.getBlockEntity(chest);
            int stored = 0;
            for (int i = 0; i < box.getContainerSize(); i++) stored += box.getItem(i).getCount();
            helper.assertTrue(stored == owed, "Everything arrived: " + stored + " of " + owed);

            // A climate device by the colony joins the planet's, and leaves when it is broken.
            BlockPos pump = site.offset(6, 0, 0);
            var kind = dev.primordia.core.voyage.Climate.Device.AIR_PUMP;
            end.setBlockAndUpdate(pump, dev.primordia.neoforge.voyage.Terraform.AIR_PUMP.get().defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.voyage.Terraform.placed(p, end, pump, kind), "An Air Pump by the colony joins the planet");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Terraform.placed(p, end, site.offset(60, 0, 0), kind), "One out of reach doesn't");
            helper.assertTrue(dev.primordia.neoforge.voyage.Climates.forTestsDevices(server, "primordia:the_end") == 1, "One device");
            end.setBlockAndUpdate(pump, Blocks.AIR.defaultBlockState());
            helper.assertTrue(dev.primordia.neoforge.voyage.Climates.forTestsDevices(server, "primordia:the_end") == 0, "A broken device leaves the planet");
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyDesk.act(p, site.offset(3, 0, 0), "sell", ""), "The screen acts only at an Outpost block");
            p.teleportTo(end, site.getX() + 1.5, site.getY(), site.getZ() + 0.5, 0, 0);
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyDesk.act(p, site, "sell", "primordia:nowhere"), "A route can't sell where there is no Trade Post");
            helper.assertTrue(dev.primordia.neoforge.voyage.ColonyDesk.act(p, site, "sell", "primordia:hush"), "It can sell at a real one");
            helper.assertTrue(dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow().sells().equals("primordia:hush"), "The route remembers it");

            // Raiders while a teammate is there: a fight. Beaten, they take nothing.
            dev.primordia.neoforge.voyage.Climates.forTestsStrike(server, dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow(), dev.primordia.core.voyage.Threats.Kind.RAID);
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            helper.assertTrue(dev.primordia.neoforge.voyage.ColonyThreats.forTestsWaiting(outpost), "A teammate in the star system gets to answer it");
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            var raiders = dev.primordia.neoforge.voyage.ColonyThreats.forTestsParty(outpost);
            // Spore's raid: ships with jobs, as many as the town's rank draws. One or two fighters and a raider for a new captain.
            var kinds = raiders.stream().map(r -> ((dev.primordia.neoforge.voyage.Voids.CorsairEntity) r).kind()).sorted().toList();
            int[] few = dev.primordia.core.voyage.fight.RankScale.fighters(1);
            long fighters = kinds.stream().filter(k -> k == dev.primordia.core.voyage.fight.ShipKind.FIGHTER).count();
            helper.assertTrue(fighters >= few[0] && fighters <= few[1] && kinds.size() == fighters + 1 && kinds.contains(dev.primordia.core.voyage.fight.ShipKind.RAIDER),
                    "A fighter or two and a raider: " + kinds);
            var thief = raiders.stream().map(dev.primordia.neoforge.voyage.Voids.CorsairEntity.class::cast)
                    .filter(r -> r.kind() == dev.primordia.core.voyage.fight.ShipKind.RAIDER).findFirst().orElseThrow();
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            dev.primordia.neoforge.voyage.Empires.forTestsStored(server, outpost, 40);
            int hadSpice = dev.primordia.neoforge.voyage.Empires.stored(server, outpost.town(), outpost.key());
            java.util.Set<BlockPos> raidGround = new java.util.HashSet<>();
            for (BlockPos q : BlockPos.betweenClosed(site.offset(-6, -2, -6), site.offset(6, 4, 6))) if (!end.getBlockState(q).isAir()) raidGround.add(q.immutable());
            thief.teleportTo(outpost.x() + 0.5, outpost.y() + 4.5, outpost.z() + 0.5);
            for (int i = 0; i < 20 && thief.carry() == 0; i++) {
                thief.teleportTo(outpost.x() + 0.5, outpost.y() + 4.5, outpost.z() + 0.5);
                dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            }
            int took = hadSpice - dev.primordia.neoforge.voyage.Empires.stored(server, outpost.town(), outpost.key());
            helper.assertTrue(took == hadSpice / 32 && thief.carry() == took, "Held over the store, the raider takes the turrets' cap: " + took + " of " + hadSpice);
            thief.hurt(end.damageSources().playerAttack(p), 1000);
            var cased = end.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, thief.getBoundingBox().inflate(4), dev.primordia.neoforge.voyage.ColonyThreats::isCase);
            helper.assertTrue(cased.stream().mapToInt(e -> e.getItem().getCount()).sum() == took, "Brought down, it drops what it took in a case");
            ServerPlayer outsider = TestPlayers.mock(helper);
            helper.assertTrue(dev.primordia.neoforge.voyage.ColonyThreats.mayOpen(p, cased.get(0)) && !dev.primordia.neoforge.voyage.ColonyThreats.mayOpen(outsider, cased.get(0)),
                    "The robbed town opens it first");
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyThreats.forTestsWaiting(outpost), "With the raider down, the raid is over");
            boolean same = true;
            for (BlockPos q : BlockPos.betweenClosed(site.offset(-6, -2, -6), site.offset(6, 4, 6))) same &= raidGround.contains(q) == !end.getBlockState(q).isAir();
            helper.assertTrue(same, "No raid ship breaks a block");
            cased.forEach(net.minecraft.world.entity.Entity::discard);
            raiders.forEach(net.minecraft.world.entity.Entity::discard);
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyThreats.forTestsWaiting(outpost), "Beaten, it is over");

            // Flying off until the raid's ships leave with their chunk is not beating them: the turrets settle it, as for a raid nobody answered.
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            dev.primordia.neoforge.voyage.Empires.forTestsStored(server, outpost, 40);
            dev.primordia.neoforge.voyage.Climates.forTestsStrike(server, outpost, dev.primordia.core.voyage.Threats.Kind.RAID);
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            var left = dev.primordia.neoforge.voyage.ColonyThreats.forTestsParty(outpost);
            helper.assertTrue(!left.isEmpty(), "A second raid comes");
            left.forEach(r -> r.setRemoved(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK));
            dev.primordia.neoforge.voyage.ColonyThreats.forTestsSecond(server);
            outpost = dev.primordia.neoforge.voyage.Outposts.here(p, end).orElseThrow();
            helper.assertTrue(!dev.primordia.neoforge.voyage.ColonyThreats.forTestsWaiting(outpost), "With its ships unloaded, the raid is over");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.stored(server, outpost.town(), outpost.key()) == 39, "And it took the turrets' cap, not nothing: "
                    + dev.primordia.neoforge.voyage.Empires.stored(server, outpost.town(), outpost.key()));

            // It all survives a restart.
            var again = dev.primordia.neoforge.voyage.Voyage.forTestsReload(server);
            helper.assertTrue(again.ship(p.getUUID()).orElseThrow().equals(V.ship(p.getUUID()).orElseThrow()), "The ship's design is saved");
            helper.assertTrue(again.outposts(town.id()).equals(V.outposts(town.id())), "The outpost is saved");

            // Using the block reports, and sneaking would send you home; the block can't be broken.
            dev.primordia.neoforge.voyage.Outposts.forTestsUse(p, end, site);
            helper.assertTrue(end.getBlockState(site).getDestroySpeed(end, site) < 0, "The Outpost block can't be broken");
            for (var o : List.of(house.get(), shop.get())) o.cancel();
            } finally {
                cleanUp.run();
            }
            }).thenSucceed();
        } finally {
            if (!handedOff) cleanUp.run();
        }
    }

    /**
     * The spice trade and an empire's envoy, on the test world: a Trade Post is built with its envoy, pays the day's
     * price, pays less as it gluts, sells its own spice dearer than it buys it, and its empire is befriended with
     * gifts, allied, and warred on. An outpost gathers its planet's spice while nobody is there.
     */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void spiceIsTradedAtAPostAndItsEmpireIsBefriendedAlliedAndFought(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Saltmere").orElseThrow();
        Stages.completeCurrent(p);
        var level = helper.getLevel();
        var server = level.getServer();
        var E = dev.primordia.neoforge.voyage.Empires.class;
        String hush = "primordia:hush";
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
        var moon = dev.primordia.core.voyage.Spice.MOONSALT;
        try {
            helper.assertTrue(E != null && dev.primordia.neoforge.voyage.Empires.all().size() == 5 && dev.primordia.neoforge.voyage.Empires.core().isPresent(), "Four empires and the power at the centre");
            for (var e : dev.primordia.neoforge.voyage.Empires.all().entrySet()) {
                var body = dev.primordia.neoforge.progress.ApexDesigns.load(level, net.minecraft.resources.ResourceLocation.parse(e.getValue().body()));
                // Like an apex, an empire's people are a made design, so only the parts and the gait are checked.
                helper.assertTrue(!body.parts().isEmpty() && dev.primordia.core.part.StatCalculator.profile(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).canMove(),
                        e.getKey() + "'s people are a body that walks");
            }
            var owners = dev.primordia.neoforge.voyage.Empires.owners(server);
            helper.assertTrue(owners.size() == 6 && !owners.containsKey("primordia:fallow") && !owners.containsKey("primordia:kiln"), "Each living planet has a post: " + owners);
            String empireId = owners.get(hush);
            var empire = dev.primordia.neoforge.voyage.Empires.get(empireId).orElseThrow();
            var craved = dev.primordia.neoforge.voyage.Empires.wants(server, hush).iterator().next(); // one of the three its post buys today
            var townSide = dev.primordia.core.faction.Side.town(town.id());
            var empireSide = dev.primordia.core.voyage.Empire.side(empireId);

            // The post and its envoy.
            dev.primordia.neoforge.voyage.Empires.wakePost(level, hush, at);
            helper.assertTrue(level.getBlockState(at).is(dev.primordia.neoforge.voyage.Empires.TRADE_POST.get()), "The Trade Post stands");
            var envoys = level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at).inflate(6), c -> c.getPersistentData().contains("PrimordiaEnvoy"));
            helper.assertTrue(envoys.size() == 1 && envoys.get(0).isInvulnerable(), "One envoy keeps it: " + envoys.size());
            dev.primordia.neoforge.voyage.Empires.wakePost(level, hush, at);
            helper.assertTrue(level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(at).inflate(6), c -> c.getPersistentData().contains("PrimordiaEnvoy")).size() == 1, "Waking it again adds no second envoy");
            var first = dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), empireId);
            helper.assertTrue(first.meter() == empire.temperament().start() && first.stance() == dev.primordia.core.faction.Stance.NEUTRAL, "They meet at the trait's meter: " + first.meter());

            // Selling: the day's price, straight into the purse, a glut after, DNA once.
            dev.primordia.neoforge.voyage.Empires.forTestsClearGlut(server, hush);
            p.getInventory().clearContent();
            // As in Spore, spice sells out of the ship's hold: none in pockets sells, the same in the hold does.
            p.getInventory().add(new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.voyage.Empires.item(craved), 14));
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "sell", craved.id, false), "No ship near, nothing sells");
            TestCargo.ship(p);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "sell", craved.id, false) && dev.primordia.neoforge.money.Money.balance(p) == 0, "Spice in pockets doesn't sell");
            p.getInventory().clearContent();
            TestCargo.load(p, dev.primordia.neoforge.voyage.Empires.item(craved), 14);
            int price = dev.primordia.neoforge.voyage.Empires.pays(server, town.id(), hush, craved);
            int dna = Evolution.get(p).dna();
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, hush, "sell", craved.id, false), "A lot is sold");
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == price, "It pays the day's price: " + price);
            helper.assertTrue(TestCargo.held(p, dev.primordia.neoforge.voyage.Empires.item(craved)) == 10, "One lot of four left the hold");
            helper.assertTrue(Evolution.get(p).dna() == dna + dev.primordia.core.voyage.SpiceRules.FIRST_SALE_DNA, "The first sale of a spice pays DNA");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.glut(server, hush, craved) == 1 && dev.primordia.neoforge.voyage.Empires.pays(server, town.id(), hush, craved) <= price, "The post is a little glutted");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, hush, "sellall", craved.id, false), "Every whole lot is sold");
            helper.assertTrue(TestCargo.held(p, dev.primordia.neoforge.voyage.Empires.item(craved)) == 2 && dev.primordia.neoforge.voyage.Empires.glut(server, hush, craved) == 3, "Two lots more, the odd two kept");
            helper.assertTrue(Evolution.get(p).dna() == dna + dev.primordia.core.voyage.SpiceRules.FIRST_SALE_DNA, "Later sales pay no DNA");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "sell", craved.id, false), "Less than a lot can't be sold");

            // What a lot cost is known when it is sold again, so a talent for selling pays on the profit alone; a colony's own spice cost nothing.
            var kind = dev.primordia.neoforge.voyage.Empires.item(craved);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Markets.spice(p, kind, -1, 500) == 0, "A colony's own cost nothing");
            dev.primordia.neoforge.civ.rival.Markets.spice(p, kind, 1, 300);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Markets.spice(p, kind, -2, 1_000) == 300, "One of two lots was bought");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Markets.spice(p, kind, -1, 500) == 0, "and that is counted once");

            // Buying the planet's own spice: dearer than the post pays for it, four lots a day.
            int ask = dev.primordia.neoforge.voyage.Empires.asks(server, town.id(), hush).orElseThrow();
            helper.assertTrue(ask > dev.primordia.neoforge.voyage.Empires.pays(server, town.id(), hush, moon), "The post asks more for its own spice than it pays");
            p.getInventory().clearContent();
            dev.primordia.neoforge.money.Money.pay(p, dev.primordia.neoforge.money.Money.balance(p), "test");
            p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 64));
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "buy", "", false) && p.getInventory().countItem(net.minecraft.world.item.Items.EMERALD) == 64, "No money, no spice, and emeralds aren't money");
            dev.primordia.neoforge.money.Money.earn(p, ask * 5, "test");
            // What is bought goes into the hold; a full hold is refused, and no credits move.
            var bay = TestCargo.ship(p).bay();
            java.util.List<net.minecraft.world.item.ItemStack> was = new java.util.ArrayList<>();
            for (int i = 0; i < bay.getContainerSize(); i++) {
                was.add(bay.getItem(i).copy());
                if (bay.getItem(i).isEmpty()) bay.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
            }
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "buy", "", false) && dev.primordia.neoforge.money.Money.balance(p) == ask * 5, "A full hold buys nothing and pays nothing");
            for (int i = 0; i < bay.getContainerSize(); i++) bay.setItem(i, was.get(i));
            for (int i = 0; i < 4; i++) helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, hush, "buy", "", false), "Lot " + i + " is bought");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "buy", "", false) && dev.primordia.neoforge.voyage.Empires.stockLeft(server, town.id(), hush) == 0, "Four lots a day");
            helper.assertTrue(TestCargo.held(p, dev.primordia.neoforge.voyage.Empires.item(moon)) == 16 && dev.primordia.neoforge.money.Money.balance(p) == ask, "Sixteen Moonsalt for four lots' price, in the hold");

            // Gifts, then an alliance once the meter allows it.
            int before = dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), empireId).meter();
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, hush, "gift", moon.id, false), "A gift of spice is taken");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), empireId).meter() > before, "And it warms them");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "ally", "", false), "No alliance below 70");
            dev.primordia.neoforge.faction.Relations.change(server, townSide, empireSide, 100);
            var other = dev.primordia.neoforge.voyage.Empires.wants(server, hush).stream().filter(sp -> sp != craved).findFirst().orElseThrow();
            int neutralPrice = dev.primordia.neoforge.voyage.Empires.pays(server, town.id(), hush, other);
            p.getInventory().clearContent();
            dev.primordia.neoforge.voyage.Empires.forTestsAllyRoll(true); // the alliance roll is 95% up here: not left to chance
            try {
                helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, hush, "ally", "", false), "At 70 they ally");
            } finally {
                dev.primordia.neoforge.voyage.Empires.forTestsAllyRoll(null);
            }
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), empireId).stance() == dev.primordia.core.faction.Stance.ALLIED, "Allied");
            helper.assertTrue(p.getInventory().items.stream().filter(st -> dev.primordia.neoforge.voyage.Empires.spiceOf(st).isPresent()).mapToInt(net.minecraft.world.item.ItemStack::getCount).sum()
                    == dev.primordia.core.voyage.EmpireRules.ALLY_GIFT_LOTS * dev.primordia.core.voyage.SpiceRules.LOT, "A new ally's gift of spice");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.pays(server, town.id(), hush, other) > neutralPrice, "An ally's post pays more");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "war", "", false), "A stance can't flip twice in a day");

            // War: the post turns you away, and the devout think less of you.
            var r = dev.primordia.neoforge.faction.Relations.get(server, townSide, empireSide);
            dev.primordia.neoforge.faction.Relations.restore(server, townSide, empireSide, new dev.primordia.core.faction.Relation(r.meter(), dev.primordia.core.faction.Stance.NEUTRAL, 0, 0, 0));
            String devout = dev.primordia.neoforge.voyage.Empires.all().entrySet().stream()
                    .filter(x -> x.getValue().trait().equals("devout") && !x.getKey().equals(empireId)).map(java.util.Map.Entry::getKey).findFirst().orElse(null);
            int devoutBefore = devout == null ? 0 : dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), devout).meter();
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, hush, "war", "", false), "War is declared");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), empireId).stance() == dev.primordia.core.faction.Stance.WAR, "At war");
            if (devout != null) helper.assertTrue(dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), devout).meter() < devoutBefore, "The devout empire thinks less of a war-maker");
            TestCargo.load(p, dev.primordia.neoforge.voyage.Empires.item(dev.primordia.core.voyage.Spice.DUSTROOT), 4);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.act(p, hush, "sell", "dustroot", false) && !dev.primordia.neoforge.voyage.Empires.act(p, hush, "gift", "dustroot", false),
                    "A post at war neither trades nor takes gifts");

            // The Gloam: at war from the first meeting, and they alone take an enemy's gifts.
            String gloam = dev.primordia.neoforge.voyage.Empires.core().orElseThrow().getKey();
            var g = dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), gloam);
            helper.assertTrue(g.stance() == dev.primordia.core.faction.Stance.WAR && g.meter() == -100, "The Gloam start at war: " + g.meter());
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.ask(server, town.id(), gloam, dev.primordia.core.voyage.EmpireRules.Ask.PEACE).orElse("").equals("still_hostile"), "No peace with the Gloam at -100");

            // An outpost gathers its planet's spice each dawn, with nobody there.
            dev.primordia.neoforge.voyage.Voyage.Data.get(server).putOutpost(dev.primordia.core.voyage.Outpost.found(town.id(), hush, "primordia:hush", 0, 64, 0, 0));
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.stored(server, town.id(), hush) == 0, "A new outpost's store is empty");
            dev.primordia.neoforge.voyage.Empires.forTestsAgeStore(server, town.id(), hush, 3);
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.stored(server, town.id(), hush) == 6, "Three dawns gather six");
            dev.primordia.neoforge.voyage.Empires.forTestsAgeStore(server, town.id(), hush, 100);
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.stored(server, town.id(), hush) == dev.primordia.core.voyage.SpiceRules.STORE, "The store fills and rests");
            p.getInventory().clearContent();
            int inHold = TestCargo.held(p, dev.primordia.neoforge.voyage.Empires.item(moon));
            dev.primordia.neoforge.voyage.Empires.forTestsCollect(p, dev.primordia.neoforge.voyage.Voyage.Data.get(server).outposts(town.id()).get(hush));
            helper.assertTrue(TestCargo.held(p, dev.primordia.neoforge.voyage.Empires.item(moon)) == inHold + dev.primordia.core.voyage.SpiceRules.STORE
                    && dev.primordia.neoforge.voyage.Empires.stored(server, town.id(), hush) == 0, "A teammate collects it, into the hold of their ship near by");

            // The chart and the envoy's screen carry what the client draws.
            var chart = dev.primordia.neoforge.voyage.Empires.chart(p);
            helper.assertTrue(chart.getCompound("Posts").getString(hush).equals(empireId) && chart.getCompound("Empires").getCompound(empireId).getString("Stance").equals("WAR"), "The chart shows posts and stances");
            var screen = dev.primordia.neoforge.voyage.Empires.screen(p, hush);
            helper.assertTrue(screen.getList("Rows", 10).size() == dev.primordia.core.voyage.Spice.values().length && screen.getString("Native").equals("moonsalt") && !screen.getBoolean("Trades"), "The envoy's screen lists every spice");
            helper.succeed();
        } finally {
            p.getInventory().clearContent();
            dev.primordia.neoforge.voyage.Empires.forTestsRemovePost(level, hush, at);
            dev.primordia.neoforge.voyage.Empires.forTestsClearGlut(server, hush);
            dev.primordia.neoforge.voyage.Voyage.Data.get(server).forTestsRemoveOutpost(town.id(), hush);
            dev.primordia.neoforge.voyage.Empires.forTestsForget(server, town.id(), p.getUUID());
        }
    }

    /**
     * War with an empire, on the test world: its war party takes the field, three beaten parties bring an offer of
     * peace with a tribute of spice, and the Gloam's cordon stands until its guard is beaten.
     */
    @GameTest(template = "floor", batch = "voyage_empires", timeoutTicks = 100)
    public static void warPartiesAreBeatenUntilPeaceAndTheGloamCordonIsBroken(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Ironwake").orElseThrow();
        Stages.completeCurrent(p);
        var level = helper.getLevel();
        var server = level.getServer();
        String hush = "primordia:hush", kiln = "primordia:kiln";
        BlockPos anchor = helper.absolutePos(new BlockPos(3, 2, 3));
        try {
            String empireId = dev.primordia.neoforge.voyage.Empires.postEmpire(server, hush).orElseThrow();
            var townSide = dev.primordia.core.faction.Side.town(town.id());
            var empireSide = dev.primordia.core.voyage.Empire.side(empireId);
            dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), empireId);
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.ask(server, town.id(), empireId, dev.primordia.core.voyage.EmpireRules.Ask.WAR).isEmpty(), "War is declared");
            p.getInventory().clearContent();
            // From the third beaten party they may sue; by the fifth they always do, on a call the town answers.
            for (int round = 1; round <= dev.primordia.core.voyage.EmpireRules.PARTIES_TO_PEACE + 2
                    && !dev.primordia.neoforge.voyage.Talks.forTestsCalls(p).stream().anyMatch(c -> c.kind() == dev.primordia.core.voyage.talk.Calls.Kind.SUE); round++) {
                var party = dev.primordia.neoforge.voyage.Empires.forTestsMuster(p, level, empireId, hush, false, anchor).orElseThrow();
                var members = dev.primordia.neoforge.voyage.Empires.forTestsMembers(party);
                helper.assertTrue(members.size() == dev.primordia.core.voyage.EmpireRules.PARTY + 1, "A war party on a ring 1 world is four: " + members.size());
                helper.assertTrue(members.stream().allMatch(c -> c.getTarget() == p), "It comes for the player");
                dev.primordia.neoforge.voyage.Empires.forTestsStep(server);
                helper.assertTrue(dev.primordia.neoforge.voyage.Empires.Data.get(server).beaten(town.id(), empireId) == round - 1, "A standing party isn't beaten");
                java.util.List.copyOf(members).forEach(net.minecraft.world.entity.Entity::discard);
                dev.primordia.neoforge.voyage.Empires.forTestsStep(server);
                if (round < dev.primordia.core.voyage.EmpireRules.PARTIES_TO_PEACE)
                    helper.assertTrue(dev.primordia.neoforge.voyage.Empires.Data.get(server).beaten(town.id(), empireId) == round, "Beaten parties are counted: " + round);
            }
            var offer = dev.primordia.neoforge.voyage.Talks.forTestsCalls(p).stream().filter(c -> c.kind() == dev.primordia.core.voyage.talk.Calls.Kind.SUE).findFirst();
            helper.assertTrue(offer.isPresent(), "Beaten, they sue for peace on a call");
            int purse = dev.primordia.neoforge.money.Money.balance(p);
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.act(p, dev.primordia.neoforge.voyage.Talks.CALL + empireId, "sue_yes", "", true), "The town takes it");
            var after = dev.primordia.neoforge.faction.Relations.get(server, townSide, empireSide);
            helper.assertTrue(after.stance() == dev.primordia.core.faction.Stance.NEUTRAL && after.meter() >= dev.primordia.core.faction.RelationRules.PEACE_MIN, "Beaten parties and they ask for peace: " + after);
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) > purse, "And pay their sum: " + purse + " to " + dev.primordia.neoforge.money.Money.balance(p));
            int tribute = p.getInventory().items.stream().filter(st -> dev.primordia.neoforge.voyage.Empires.spiceOf(st).isPresent()).mapToInt(net.minecraft.world.item.ItemStack::getCount).sum();
            helper.assertTrue(tribute == dev.primordia.core.voyage.EmpireRules.TRIBUTE_LOTS * dev.primordia.core.voyage.SpiceRules.LOT, "And pay a tribute of spice: " + tribute);
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.Data.get(server).beaten(town.id(), empireId) == 0, "The count starts again with the next war");

            // The cordon: five guards at the hearth, and the hearth is barred while one stands (unless the town has lit the Kiln).
            String gloam = dev.primordia.neoforge.voyage.Empires.core().orElseThrow().getKey();
            dev.primordia.neoforge.voyage.Empires.relation(server, town.id(), gloam);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.cordonBars(p, kiln), "No cordon, no bar");
            var cordon = dev.primordia.neoforge.voyage.Empires.forTestsMuster(p, level, gloam, kiln, true, anchor).orElseThrow();
            var guards = dev.primordia.neoforge.voyage.Empires.forTestsMembers(cordon);
            helper.assertTrue(guards.size() == dev.primordia.core.voyage.EmpireRules.GLOAM_PARTY, "The cordon is five: " + guards.size());
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.cordonBars(p, kiln), "The cordon bars the hearth until the town lights the Kiln, whoever else has");
            int dna = Evolution.get(p).dna();
            java.util.List.copyOf(guards).forEach(net.minecraft.world.entity.Entity::discard);
            dev.primordia.neoforge.voyage.Empires.forTestsStep(server);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Empires.cordonBars(p, kiln), "Broken, the way is open");
            helper.assertTrue(Evolution.get(p).dna() == dna + dev.primordia.core.voyage.EmpireRules.CORDON_DNA + dev.primordia.core.voyage.Badges.dna(1), "Breaking the cordon pays DNA the first time, and the badge for beating the Gloam");
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.Data.get(server).beaten(town.id(), gloam) == 0, "The cordon is not a war party");

            // Nobody allies with the Gloam, whatever they think of the town.
            dev.primordia.neoforge.faction.Relations.restore(server, townSide, dev.primordia.core.voyage.Empire.side(gloam),
                    new dev.primordia.core.faction.Relation(80, dev.primordia.core.faction.Stance.NEUTRAL, 0, 0, 0));
            helper.assertTrue(dev.primordia.neoforge.voyage.Empires.ask(server, town.id(), gloam, dev.primordia.core.voyage.EmpireRules.Ask.ALLY).isPresent(), "The Gloam make peace and nothing more");
            helper.succeed();
        } finally {
            p.getInventory().clearContent();
            dev.primordia.neoforge.voyage.EmpireRealms.forTestsForget(server, town.id(), p.getUUID(), dev.primordia.neoforge.voyage.Empires.postEmpire(server, hush).orElseThrow());
            dev.primordia.neoforge.voyage.Empires.forTestsForget(server, town.id(), p.getUUID());
        }
    }

    // ---- Voyage: the galaxy ------------------------------------------------------------------------------------

    /**
     * A pilot hops from star to star: the drive's range and the fuel hold, a star with no world yet is charted and
     * credited, the hop is over once they go back down, and another team that finds the star sees who was first.
     */
    @GameTest(template = "floor", batch = "voyage_galaxy", timeoutTicks = 100)
    public static void aPilotHopsToAnEmptyStarAndIsCredited(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        ServerPlayer other = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, hall(helper, p), "Oakmere").orElseThrow();
        var server = p.server;
        var level = helper.getLevel();
        var V = dev.primordia.neoforge.voyage.Voyage.Data.get(server);
        BlockPos pad = helper.absolutePos(new BlockPos(6, 21, 0)); // clear of the hall and the plots around: its deck hangs in the air
        BlockPos h = helper.absolutePos(HALL);
        int x = h.getX() + 400, z = h.getZ();
        BlockPos core = null;
        int credited = -1, near = dev.primordia.core.galaxy.Star.Role.NEAR.ring;
        try {
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
            BlockPos ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
            core = dev.primordia.neoforge.civ.Skyfall.forTestsLand(level, town.id(), ground);
            dev.primordia.neoforge.civ.Skyfall.forTestsUse(p, core);
            helper.assertTrue(dev.primordia.neoforge.voyage.Voyage.forTestsPlacePad(p, level, pad).isEmpty(), "The pad goes down in town");
            p.getInventory().clearContent();
            give(p, dev.primordia.core.voyage.Hull.DART.cost);
            dev.primordia.neoforge.voyage.Voyage.forTestsUsePad(p, level, pad);
            var ship = dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A ship is made"));
            p.startRiding(ship, true);
            ship.teleportTo(ship.getX(), 215, ship.getZ());
            helper.assertTrue(ship.getControllingPassenger() == p, "At the helm");
            var record = V.ship(p.getUUID()).orElseThrow();

            // A new team knows its own star, and sees the neighbours and the centre as the old chart showed them.
            var fresh = stars(p);
            helper.assertTrue(fresh.size() == 4 && fresh.get(1).charted() && !fresh.get(near).charted(), "Home charted, the neighbours seen: " + fresh.keySet());
            helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + near), "The first drive stays at home");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, "#9999") && !dev.primordia.neoforge.voyage.Jumps.jump(p, "#x"), "No such star");

            var deep = record.withDesign(record.design().with(dev.primordia.core.voyage.ShipPart.DEEP_DRIVE));
            V.putShip(deep.withFuel(1));
            helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + near), "Not without the fuel");
            V.putShip(deep.withFuel(3));
            helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + near), "The hop to the first neighbour");
            helper.assertTrue(V.ship(p.getUUID()).orElseThrow().fuel() == 1, "It costs two");
            helper.assertTrue(dev.primordia.neoforge.voyage.Galaxies.forTestsAt(p).address() == near && stars(p).get(near).charted(), "In orbit, and charted");

            // On to a star with no world on it: charted, credited and paid, with the ship still in its own sky.
            var empty = dev.primordia.neoforge.voyage.Galaxies.forTestsEmptyStar(p);
            credited = empty.address();
            helper.assertTrue(stars(p).containsKey(credited) && !stars(p).get(credited).charted(), "Seen from here, with no name");
            helper.assertTrue(stars(p).get(credited).worlds().length == 0, "Nor its planets");
            V.putShip(deep.withFuel(3));
            int dna = Evolution.get(p).dna();
            helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + credited), "The hop to " + empty);
            helper.assertTrue(Evolution.get(p).dna() == dna, "A star pays through its badge");
            helper.assertTrue(p.level() == level && p.getVehicle() == ship && ship.isAlive(), "The ship hasn't gone anywhere yet");
            var tag = stars(p).get(credited);
            String name = p.getGameProfile().getName();
            helper.assertTrue(tag.name().equals(empty.name()) && tag.by().equals(name)
                    && tag.worlds().length == dev.primordia.core.galaxy.StarSystem.of(empty).worlds().size(), "On the map, with who was first: " + tag);
            helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + credited), "Already there");

            // Back and forth pays nothing more.
            V.putShip(deep.withFuel(3));
            helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + near), "Back to the neighbour");
            V.putShip(deep.withFuel(3));
            helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "#" + credited), "And there again");
            helper.assertTrue(Evolution.get(p).dna() == dna, "And nothing for the way back");

            // Home is free with an empty tank, and here it only means going back down.
            V.putShip(deep.withFuel(0));
            helper.assertTrue(dev.primordia.neoforge.voyage.Jumps.jump(p, "home"), "Home from orbit");
            helper.assertTrue(dev.primordia.neoforge.voyage.Galaxies.forTestsAt(p).address() == 1 && p.getVehicle() == ship, "Out of orbit, in the same ship");
            helper.assertTrue(!dev.primordia.neoforge.voyage.Jumps.jump(p, "home"), "And then you are home");

            // Another team doesn't have the star until it finds it, and then sees who was first.
            helper.assertTrue(!stars(other).containsKey(credited), "Another team's map is its own");
            dev.primordia.neoforge.voyage.Galaxies.forTestsReveal(other, credited);
            helper.assertTrue(stars(other).get(credited).by().equals(name), "The first charter, on every map");

            // Saved, and read back the same. A world from before the galaxy starts its pilots with the Home Cluster.
            var back = dev.primordia.neoforge.voyage.Galaxies.Data.forTestsReload(server);
            var now = dev.primordia.neoforge.voyage.Galaxies.Data.get(server);
            helper.assertTrue(back.size() == now.size() && back.charted(town.id()).equals(now.charted(town.id()))
                    && back.charted(town.id()).containsAll(List.of(near, credited)) && back.first(credited).equals(now.first(credited)), "It survives a restart");
            helper.assertTrue(back.reach() == now.reach() && dev.primordia.neoforge.voyage.Galaxies.Data.forTestsReach(server, 7) == 7, "So do the stars past the core, however few are asked for next time");
            var old = dev.primordia.neoforge.voyage.Galaxies.Data.forTestsOldWorld(town.id());
            helper.assertTrue(old.charted(town.id()).equals(java.util.Set.of(1, 2, 3)) && old.charted(p.getUUID()).isEmpty(), "An old world's pilots know the Home Cluster");
            helper.assertTrue(now.empiresVary() && back.empiresVary() && !old.empiresVary(), "A new world has its own empire names and an old one keeps those it had");
            SaveCorpusWriter.snapshot(server);
            helper.succeed();
        } finally {
            p.stopRiding();
            dev.primordia.neoforge.voyage.Voyage.forTestsBody(p).ifPresent(net.minecraft.world.entity.Entity::discard);
            dev.primordia.neoforge.voyage.Galaxies.forTestsForget(server, List.of(town.id(), p.getUUID(), other.getUUID()), credited);
            dev.primordia.neoforge.voyage.Galaxies.forTestsForget(server, List.of(), near);
            level.setBlockAndUpdate(pad, Blocks.AIR.defaultBlockState());
            if (core != null) level.setBlockAndUpdate(core, Blocks.AIR.defaultBlockState());
            for (int cx = (x - 8) >> 4; cx <= (x + 8) >> 4; cx++)
                for (int cz = (z - 8) >> 4; cz <= (z + 8) >> 4; cz++) level.setChunkForced(cx, cz, false);
            dev.primordia.neoforge.voyage.Voyage.forTestsForget(server, town.id(), List.of(p.getUUID()));
            cleanUp(helper, tribe);
        }
    }

    /** The stars on a player's map, by address. */
    private static Map<Integer, dev.primordia.core.galaxy.StarChart.Row> stars(ServerPlayer p) {
        return dev.primordia.neoforge.voyage.Galaxies.forTestsStars(p);
    }

    /**
     * The Town Hall runs the town (Town Hall design, Dec 2026): from beside the Hall, out of the Totem's reach, its Jobs
     * page works on the town tribe's Totem, and stops working once the player walks off.
     */
    @GameTest(template = "floor", batch = "town_hall_doors", timeoutTicks = 100)
    public static void theHallsJobsPageWorksTheTotemFromBesideTheHall(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = chief(helper, p);
        Stages.completeCurrent(p);
        var hallBe = hall(helper, p);
        Town town = Towns.found(p, hallBe, "Hallmere").orElseThrow();
        var server = p.server;
        BlockPos totem = helper.absolutePos(TOTEM);
        try {
            Tribe t = TribeSavedData.get(server).get(town.id()).orElseThrow();
            helper.setBlock(TOTEM, Primordia.TOTEM.get());
            helper.setBlock(TOTEM.above(), Primordia.TOTEM.get().defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            ((dev.primordia.neoforge.tribe.TotemBlockEntity) helper.getBlockEntity(TOTEM)).setTribe(t.id());
            var held = dev.primordia.neoforge.tribe.TribeWorkData.get(server);
            held.put(held.of(t).withAuto(false)); // as an older world may have it
            // By the Hall, more than 8 blocks from the Totem.
            p.moveTo(helper.absoluteVec(new Vec3(-3, 1, -3)));
            helper.assertTrue(p.distanceToSqr(totem.getCenter()) > 64 && p.distanceToSqr(hallBe.getBlockPos().getCenter()) <= 64, "Beside the Hall, out of the Totem's reach");
            helper.assertFalse(dev.primordia.neoforge.civ.HallDoors.covers(p, totem), "Not yet opened from the Hall");
            dev.primordia.neoforge.tribe.Tribes.action(p, totem, dev.primordia.neoforge.network.TotemActionPayload.LET_CHOOSE, "");
            helper.assertFalse(dev.primordia.neoforge.tribe.TribeRoles.work(server, t).auto(), "Too far to reach the Totem");

            Towns.action(p, hallBe.getBlockPos(), dev.primordia.neoforge.network.TownHallActionPayload.DOOR, dev.primordia.neoforge.civ.HallDoors.JOBS);
            helper.assertTrue(dev.primordia.neoforge.civ.HallDoors.covers(p, totem) && dev.primordia.neoforge.civ.HallDoors.covers(p, totem.below()),
                    "The Hall's Jobs page reaches the Totem and its Nest");
            dev.primordia.neoforge.tribe.Tribes.action(p, totem, dev.primordia.neoforge.network.TotemActionPayload.LET_CHOOSE, "");
            helper.assertTrue(dev.primordia.neoforge.tribe.TribeRoles.work(server, t).auto(), "The citizens may choose, from beside the Hall");
            helper.assertFalse(dev.primordia.neoforge.civ.HallDoors.covers(p, totem.east(3)), "Only that Totem and its Nest");

            p.moveTo(helper.absoluteVec(new Vec3(-30, 1, -30)));
            helper.assertFalse(dev.primordia.neoforge.civ.HallDoors.covers(p, totem), "Walked off: the Hall no longer reaches it");
            // The handover: after founding, the Totem opens the Hall's pages, and they work from beside the Totem.
            p.moveTo(helper.absoluteVec(new Vec3(4, 1, 7)));
            helper.assertTrue(dev.primordia.neoforge.civ.HallDoors.fromTotem(p, town, totem), "The Totem opens the Hall's Citizens page");
            helper.assertTrue(dev.primordia.neoforge.civ.HallDoors.covers(p, totem) && dev.primordia.neoforge.civ.HallDoors.reaches(p, hallBe.getBlockPos()),
                    "From beside the Totem, the Hall and the Totem both answer");
            // Inside the Hall building, by the desk, counts as at the Hall (Town Hall design, step 4).
            BlockPos desk = dev.primordia.neoforge.civ.HallDesk.deskAt(hallBe.getBlockPos());
            p.moveTo(desk.getX() + 0.5, desk.getY(), desk.getZ() + 1.5);
            helper.assertTrue(dev.primordia.neoforge.civ.HallDoors.reaches(p, hallBe.getBlockPos()) && dev.primordia.neoforge.civ.HallDoors.covers(p, totem),
                    "By the Hall Desk, the Hall and the Totem both answer");
        } finally {
            cleanUp(helper, tribe);
        }
        helper.succeed();
    }
}

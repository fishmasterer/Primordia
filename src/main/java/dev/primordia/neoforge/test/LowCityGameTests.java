package dev.primordia.neoforge.test;

import dev.primordia.core.civ.HomeShape;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.LowGround;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.LowCityRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.HomeMarkets;
import dev.primordia.neoforge.civ.rival.BigCityWorld;
import dev.primordia.neoforge.civ.rival.CityAsks;
import dev.primordia.neoforge.civ.rival.CityMarket;
import dev.primordia.neoforge.civ.rival.Doors;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.LowCities;
import dev.primordia.neoforge.civ.rival.MarketDesk;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.work.Building;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** The world's city of the sea floor and its city of the caves (docs/low-cities.md). Their places and plans are in {@code LowCityTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class LowCityGameTests {
    private LowCityGameTests() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** It goes up on the sea's bed, full of water, and its people swim its streets and breathe there. */
    @GameTest(template = "floor", batch = "low_city_sea", timeoutTicks = 12_000)
    public static void aCityStandsOnTheSeaFloor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        stands(helper, Dwelling.WATER, helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 72_000).atY(level.getSeaLevel() - LowCityRules.DEEP));
    }

    /** It goes up in a cavern dug for it, dry and with nothing left in it, and its people walk its streets. */
    @GameTest(template = "floor", batch = "low_city_caves", timeoutTicks = 12_000)
    public static void aCityStandsInTheRock(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 78_000).atY(-20);
        stands(helper, Dwelling.UNDERGROUND, at);
    }

    private static void stands(GameTestHelper helper, Dwelling home, BlockPos at) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        level.setDayTime(Math.floorDiv(level.getDayTime(), 24_000L) * 24_000L + 6_000);
        RivalCityData data = RivalCityData.get(server);
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        BlockPos pond = at.offset(3, 9, 5); // in the way of the cavern
        level.setBlockAndUpdate(pond.below(), Blocks.GRAVEL.defaultBlockState());
        level.setBlock(pond, Blocks.LAVA.defaultBlockState(), 2);
        UUID id = LowCities.forTestsLaid(level, home, at, 41).orElseThrow().id();
        CityShape.Rect b = data.get(id).orElseThrow().ground().bounds(CitySize.CITY);
        java.util.function.Consumer<Boolean> force = on -> {
            for (int x = at.getX() + b.x0() - 48 >> 4; x <= at.getX() + b.x1() + 48 >> 4; x++) for (int z = at.getZ() + b.z0() - 48 >> 4; z <= at.getZ() + b.z1() + 48 >> 4; z++) level.setChunkForced(x, z, on);
        };
        force.accept(true);
        ServerPlayer watcher = TestPlayers.mock(helper); // its people are out while somebody is near
        watcher.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        watcher.setNoGravity(true);
        watcher.moveTo(at.getX() + 0.5, at.getY() + 13, at.getZ() + 0.5);
        long[] took = new long[2];
        long[] came = {-1};
        List<CreatureEntity> folk = new ArrayList<>();
        String[] failed = {null};
        helper.onEachTick(() -> {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || came[0] >= 0) return;
            if (RivalCityWorld.builtSize(data.shown(id)).isEmpty()) {
                java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
                for (int i = 0; i < 12; i++) {
                    long from = System.nanoTime();
                    BigCityWorld.forTestsStrip(level, c);
                    took[0] += System.nanoTime() - from;
                    took[1] = Math.max(took[1], System.nanoTime() - from);
                }
                return;
            }
            LOG.info("The city of {} took {} ms in all, its longest strip {} ms", home.id(), took[0] / 1_000_000, took[1] / 1_000_000);
            for (int i = 0; i < 12; i++) RivalCityWorld.forTestsTownsfolk(level, c);
            RivalCityWorld.forTestsWorkingFolk(level, c);
            for (var e : RivalCityWorld.folk(server, id)) if (e instanceof CreatureEntity one) folk.add(one);
            came[0] = helper.getTick();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(came[0] >= 0, "It stands: " + java.util.Arrays.toString(data.shown(id)));
            helper.assertTrue(helper.getTick() - came[0] >= 200, "Its people have been out for ten seconds");
            helper.assertTrue(failed[0] == null, failed[0]); // looked at once: it takes long
            try {
                look(helper, level, home, at, data.get(id).orElseThrow(), folk);
            } catch (net.minecraft.gametest.framework.GameTestAssertException e) {
                failed[0] = e.getMessage();
                LOG.error("The city of {}: {}", home.id(), failed[0]);
                throw e;
            } finally {
                RivalCityWorld.forTestsHide(server, id);
                RivalCityWorld.forget(server, id);
                force.accept(false);
            }
            helper.assertTrue(!FreeCities.is(server, id), "Gone, it is no free city either");
        });
    }

    private static void look(GameTestHelper helper, ServerLevel level, Dwelling home, BlockPos at, RivalCity c, List<CreatureEntity> folk) {
        RivalCityData data = RivalCityData.get(level.getServer());
        asDrawn(helper, level, c);
        for (int up = 1; up <= 5 && home == Dwelling.UNDERGROUND; up++) helper.assertTrue(level.getFluidState(at.offset(3, up, 5)).isEmpty(), "No lava came down");
        int still = 0, far = 0;
        List<BlockPos> where = new ArrayList<>();
        for (CreatureEntity e : folk) {
            if (e.isRemoved()) continue; // gone home
            still++;
            helper.assertTrue(e.isAlive() && e.getLastDamageSource() == null && e.getAirSupply() == e.getMaxAirSupply(),
                    "Well: health " + e.getHealth() + " of " + e.getMaxHealth() + ", air " + e.getAirSupply() + ", last hurt by " + e.getLastDamageSource() + " at " + e.blockPosition().subtract(at));
            helper.assertTrue(e.dwelling() == home && e.isInWater() == (home == Dwelling.WATER), "At home: " + e.dwelling() + ", in water " + e.isInWater() + " at " + e.blockPosition().subtract(at));
            if (e.getY() - at.getY() > 5 + c.ground().shape().orElseThrow().keepRise || e.getY() < at.getY()) {
                far++;
                where.add(e.blockPosition().subtract(at));
            }
        }
        LOG.info("The city of {} has {} of {} still out", home.id(), still, folk.size());
        helper.assertTrue(still >= 12 && far <= 1, "They keep to its streets: " + still + " of " + folk.size() + ", " + far + " not on them, " + where);
        if (home == Dwelling.WATER) {
            int[] way = LowGround.way(c.ground());
            BlockPos foot = at.offset(way[0], 0, way[1]);
            for (int y : new int[] {2, 14, LowCityRules.DEEP - 2})
                helper.assertTrue(level.getBlockState(foot.offset(-4, y, 0)).is(Blocks.BUBBLE_COLUMN), "Bubbles " + y + ": " + level.getBlockState(foot.offset(-4, y, 0)));
            helper.assertTrue(level.getBlockEntity(at.above(9)) instanceof ConduitBlockEntity one && one.isActive() && level.getBlockEntity(foot.above(8)) instanceof ConduitBlockEntity two && two.isActive(), "Its conduits shine");
        }
        helper.assertTrue(level.noCollision(net.minecraft.world.entity.EntityType.PLAYER.getDimensions().makeBoundingBox(net.minecraft.world.phys.Vec3.atBottomCenterOf(LowCities.landing(level, c)))), "One can stand at its way down");
        var again = RivalCityData.forTestsAgain(data, level.registryAccess()).get(c.id()).orElseThrow();
        helper.assertTrue(again.dwelling() == home && again.ground().equals(c.ground()) && again.y() == c.y(), "It is saved: " + again);
    }

    /** What stands is what was drawn, with water in place of air under the sea. */
    private static void asDrawn(GameTestHelper helper, ServerLevel level, RivalCity c) {
        var plan = dev.primordia.core.civ.BigCityBuilder.build(c.ground(), RivalCityWorld.kit(level, c), (int) c.id().getLeastSignificantBits(), CitySize.CITY);
        int[] way = LowGround.way(c.ground()), n = new int[3];
        boolean sea = c.dwelling() == Dwelling.WATER;
        Map<String, Integer> wrong = new TreeMap<>();
        // The wards its people have given to a tavern and a back street aren't as the plan has them.
        plan.forEach((x, y, z, b) -> {
            if (dev.primordia.neoforge.civ.rival.CityPlanning.forTestsPlaced(level.getServer(), c.id(), x, z).isPresent()) {
                BlockPos in = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
                if (sea && in.getY() < level.getSeaLevel() && level.getChunk(in).getBlockState(in).isAir()) n[1]++; // no pocket of air in it
                return;
            }
            if (Math.max(Math.abs(x - way[0]), Math.abs(z - way[1])) <= LowGround.MOUTH + 1 || x == 0 && z == 0 || Math.max(Math.abs(x), Math.abs(z)) <= 2) return;
            var want = Building.stateOf(b);
            n[0]++;
            if (want.isEmpty()) {
                wrong.merge("no such block " + b, 1, Integer::sum);
                n[1] += 1000;
                return;
            }
            BlockPos at = new BlockPos(c.x() + x, c.y() + y, c.z() + z);
            var is = level.getChunk(at).getBlockState(at);
            boolean wet = sea && at.getY() < level.getSeaLevel();
            if (wet && is.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED) && !is.getFluidState().is(FluidTags.WATER)) n[2]++;
            if (is.is(want.get().getBlock()) || want.get().isAir() && (wet ? is.getFluidState().is(FluidTags.WATER) : is.isAir())) return;
            n[1]++;
            wrong.merge(b.split("\\[")[0] + " is " + is.getBlock(), 1, Integer::sum);
        });
        helper.assertTrue(n[1] * 500 < n[0], "It is as it was drawn: " + n[1] + " of " + n[0] + " aren't, " + wrong);
        helper.assertTrue(n[2] == 0, "No pocket of air is left in a stair or a slab: " + n[2]);
    }

    /** Anyone may deal with one: it asks for things and its Atlas card says where it is. Nobody besieges it, and it goes to no war. */
    @GameTest(template = "floor", batch = "low_city_deals", timeoutTicks = 400)
    public static void aLowCityDealsWithAllAndFightsNobody(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Saltby", new Town.Hall(level.dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(t);
        List<UUID> made = new ArrayList<>();
        try {
            for (Dwelling home : LowCityRules.HOMES) for (long seed = 1; seed <= 6; seed++) {
                RivalCity c = LowCities.forTestsLaid(level, home, hall.offset(0, 0, 84_000 + (int) seed * 500), seed).orElseThrow();
                made.add(c.id());
                data.addToAtlas(t.id(), c.id());
                helper.assertTrue(c.size() == CitySize.CITY && c.trait() != RivalTrait.HERMIT && c.ground().planned(), "A whole city that trades: " + c);
                helper.assertTrue(FreeCities.is(server, c.id()) && LowCities.is(server, c.id()), "A free city");
                helper.assertFalse(RivalActs.free(server, c.id()), "It marches on nobody, and nobody on it");
                helper.assertTrue(FreeCities.cardLine(server, c.id()).contains(home == Dwelling.WATER ? "sea floor" : "caves"), "Its card says where it lies");
                helper.assertFalse(Sieges.declare(p, new BlockPos(c.x(), c.y() + 1, c.z() + 90), true), "No siege");
                RivalCities.addRelation(server, c.id(), t.id(), 40, "a test");
            }
            java.util.Set<CityMissions.Kind> asked = new java.util.TreeSet<>();
            for (int day = 0; day < 30; day++) {
                for (UUID id : made) CityAsks.offer(server, data.get(id).orElseThrow(), t).ifPresent(a -> asked.add(a.kind()));
                TownSavedData.get(server).tickOnlineDay(t.id());
            }
            LOG.info("The low cities ask for {}", asked);
            helper.assertTrue(asked.contains(CityMissions.Kind.DELIVER) && !asked.contains(CityMissions.Kind.ESCORT) && !asked.contains(CityMissions.Kind.SIEGE), "They ask for what one can bring down to them, and for no war: " + asked);
        } finally {
            for (UUID id : made) RivalCityWorld.forget(server, id);
            TownSavedData.get(server).remove(t.id());
            data.forgetTown(t.id());
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "low_city_sea_gate", timeoutTicks = 400)
    public static void theSeaGateTradesAndGrows(GameTestHelper helper) {
        gate(helper, Dwelling.WATER, helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 90_000).atY(helper.getLevel().getSeaLevel() - LowCityRules.DEEP));
    }

    @GameTest(template = "floor", batch = "low_city_cave_gate", timeoutTicks = 400)
    public static void theCaveGateTradesAndGrows(GameTestHelper helper) {
        gate(helper, Dwelling.UNDERGROUND, helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 93_000).atY(-20));
    }

    /** At a city's gate one trades for a toll, which the town that holds the city takes; and with the crates that pass it grows. */
    private static void gate(GameTestHelper helper, Dwelling home, BlockPos at) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
        String dim = level.dimension().location().toString();
        Town ours = new Town(UUID.randomUUID(), p.getUUID(), "Saltby", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        Town holder = new Town(UUID.randomUUID(), UUID.randomUUID(), "Tollby", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ() + 400), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(ours);
        TownSavedData.get(server).put(holder);
        UUID id = LowCities.forTestsLaid(level, home, at, 43).orElseThrow().id();
        RivalCity c = data.get(id).orElseThrow();
        BlockPos landing = LowCities.landing(level, c);
        java.util.function.Consumer<Boolean> force = on -> {
            for (int x = landing.getX() - 32 >> 4; x <= landing.getX() + 32 >> 4; x++) for (int z = landing.getZ() - 32 >> 4; z <= landing.getZ() + 32 >> 4; z++) {
                level.setChunkForced(x, z, on);
                if (on) level.getChunk(x, z);
            }
        };
        force.accept(true);
        helper.runAfterDelay(40, () -> {
            try {
                data.addToAtlas(ours.id(), id);
                RivalCities.addRelation(server, id, ours.id(), 60, "a test");
                helper.assertTrue(TradeRoutes.open(server, c, ours).isEmpty(), "A route opens");
                BlockPos keeper = Doors.keeper(level, c), mid = home == Dwelling.WATER ? keeper.offset(0, 0, 5) : null;
                if (mid != null) for (BlockPos b : BlockPos.betweenClosed(mid.offset(-6, 0, -6), mid.offset(6, 0, 6))) level.setBlock(b, Blocks.PRISMARINE_BRICKS.defaultBlockState(), 2); // its landing stage
                BlockPos chest = home == Dwelling.WATER ? keeper.offset(5, 1, 0) : keeper.offset(5, 0, -3);
                level.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState()); // somebody's, in the way

                Doors.forTestsTend(level, c);
                List<CreatureEntity> folk = Doors.forTestsFolk(level, id);
                helper.assertTrue(folk.size() == 1 && folk.get(0).dwelling() == home && folk.get(0).blockPosition().equals(keeper), "Its keeper stands at its post: " + folk);
                helper.assertTrue(level.getFluidState(keeper).is(FluidTags.WATER) == (home == Dwelling.WATER), "Its keeper has its own water");
                helper.assertTrue(level.getBlockState(chest).is(Blocks.CHEST), "What somebody built is left alone");

                // Prices: the toll, there and not in the streets.
                BlockPos stand = Doors.customer(level, c);
                p.moveTo(at.getX() + 0.5, c.y() + 1, at.getZ() + 0.5);
                int within = CityMarket.of(p, c, ours.id()).pays("minecraft:wheat");
                p.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
                int over = CityMarket.of(p, c, ours.id()).pays("minecraft:wheat");
                helper.assertTrue(over < within && over > within * 0.85, "A crate brings a tenth less at the gate: " + over + " for " + within);
                FreeCities.forTestsHolder(server, id, ours.id());
                helper.assertTrue(CityMarket.of(p, c, ours.id()).pays("minecraft:wheat") == within, "Who holds the city pays no toll");
                FreeCities.forTestsHolder(server, id, holder.id());

                // A crate handed over, and one traded on its screen.
                long fund = dev.primordia.neoforge.money.Money.fund(server, holder.id());
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 64));
                RivalCityWorld.forTestsKeeper(p, id, folk.get(0));
                long toll = dev.primordia.neoforge.money.Money.fund(server, holder.id()) - fund;
                helper.assertTrue(p.getMainHandItem().getCount() == 48 && Doors.crates(server, id) == 1, "It took a crate: " + p.getMainHandItem() + ", " + Doors.crates(server, id));
                helper.assertTrue(toll == dev.primordia.core.civ.rival.DoorRules.toll(over), "The holder has the toll: " + toll + " of " + over);
                MarketDesk.trade(p, MarketDesk.forTestsOffer(p, c, ours, folk.get(0).getId(), Map.of("minecraft:wheat", -2)));
                helper.assertTrue(p.getMainHandItem().getCount() == 16 && Doors.crates(server, id) == 3, "Two more on its screen: " + p.getMainHandItem() + ", " + Doors.crates(server, id));
                helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, holder.id()) - fund > toll, "And their toll");

                // It grows, and lets more through.
                int left = TradeRoutes.left(server, c, ours);
                Doors.passNow(server, c, 17, 0);
                Doors.forTestsTend(level, c);
                helper.assertTrue(Doors.stage(server, id) == dev.primordia.core.civ.rival.DoorRules.Stage.REST_STOP && !level.getBlockState(keeper.offset(0, home == Dwelling.WATER ? 4 : 3, 0)).isAir(), "An awning over the stall at 20 crates");
                Doors.passNow(server, c, 40, 0);
                Doors.forTestsTend(level, c);
                helper.assertTrue(Doors.forTestsFolk(level, id).size() == 3, "Two guards at 60 crates: " + Doors.forTestsFolk(level, id));
                helper.assertTrue(TradeRoutes.left(server, c, ours) == dev.primordia.core.civ.rival.TradeRoute.left(TradeRoutes.grade(server, id, ours), TradeRoutes.doneToday(server, id, ours.id()), 2), "Two crates a day more: " + left);
                Doors.forTestsTend(level, c);
                helper.assertTrue(Doors.forTestsFolk(level, id).size() == 3, "And no more than that");
                helper.assertTrue(Doors.forTestsCrates(Doors.forTestsAgain(server), id) == 60, "It is saved");
                helper.assertTrue(TradeRoutes.book(server, c, ours).stream().anyMatch(l -> l.contains(home == Dwelling.WATER ? "Sea Gate" : "Cave Gate")), "Its card tells of it");
            } finally {
                RivalCityWorld.forget(server, id);
                helper.assertTrue(Doors.crates(server, id) == 0 && Doors.forTestsFolk(level, id).isEmpty(), "Gone with its city");
                for (Town t : List.of(ours, holder)) {
                    TownSavedData.get(server).remove(t.id());
                    data.forgetTown(t.id());
                }
                force.accept(false);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "home_roost", timeoutTicks = 400)
    public static void aRoostMarketHasNoToll(GameTestHelper helper) {
        home(helper, HomeShape.ROOST, 99_000);
    }

    @GameTest(template = "floor", batch = "home_burrow", timeoutTicks = 400)
    public static void aBurrowMarketHasNoToll(GameTestHelper helper) {
        home(helper, HomeShape.BURROW, 102_000);
    }

    /** Beside a city of the land stands its people's home market. One trades there at what goods are worth, and in the city for a toll that its holder takes. */
    private static void home(GameTestHelper helper, HomeShape shape, int away) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
        String dim = level.dimension().location().toString();
        Town ours = new Town(UUID.randomUUID(), p.getUUID(), "Saltby", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        Town holder = new Town(UUID.randomUUID(), UUID.randomUUID(), "Tollby", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ() + 400), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(server).put(ours);
        TownSavedData.get(server).put(holder);
        RivalCity c = Doors.forTestsLand(level, helper.absolutePos(new BlockPos(3, 0, 3)).offset(0, 0, away), 9_400 + away);
        UUID id = c.id();
        dev.primordia.neoforge.civ.rival.CityPeople.forTestsPlain(id);
        Doors.Home home = HomeMarkets.lookNow(level, c, shape).orElse(null);
        helper.assertTrue(home != null && Math.max(Math.abs(home.at().getX() - c.x()), Math.abs(home.at().getZ() - c.z())) > data.half(c) + 32, "It found even ground outside the city: " + home);
        BlockPos at = home.at();
        java.util.function.Consumer<Boolean> force = on -> {
            for (int x = at.getX() - 32 >> 4; x <= at.getX() + 32 >> 4; x++) for (int z = at.getZ() - 32 >> 4; z <= at.getZ() + 32 >> 4; z++) level.setChunkForced(x, z, on);
        };
        force.accept(true);
        helper.runAfterDelay(40, () -> {
            try {
                data.addToAtlas(ours.id(), id);
                RivalCities.addRelation(server, id, ours.id(), 60, "a test");
                helper.assertTrue(TradeRoutes.open(server, c, ours).isEmpty(), "A route opens");
                BlockPos keeper = HomeMarkets.keeper(home), stand = HomeMarkets.customer(home);
                p.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
                level.setBlockAndUpdate(at.offset(0, 1, shape.yard), Blocks.CHEST.defaultBlockState()); // somebody's
                HomeMarkets.putNow(level, c, shape, at);
                var folk = Doors.forTestsFolk(level, id);
                helper.assertTrue(folk.size() == 1 && folk.get(0).blockPosition().equals(keeper) && folk.get(0).getName().getString().contains(shape.title), "Its keeper stands at its post: " + folk);
                helper.assertTrue(level.getBlockState(at.offset(0, 1, shape.yard)).is(Blocks.CHEST), "What somebody built is left alone");
                for (var b : shape.blocks()) helper.assertTrue(!level.getBlockState(at.offset(b.x(), b.y(), b.z())).isAir(), "All of it stands: " + b);
                if (shape == HomeShape.ROOST) helper.assertTrue(level.getBlockState(at.offset(4, HomeShape.FLOOR + 1, 0)).getValue(net.minecraft.world.level.block.FenceBlock.NORTH), "The fences round it join up");

                // At home there is no toll. In the city there is, but not for the town that holds it.
                int within = CityMarket.of(p, c, ours.id()).pays("minecraft:wheat");
                helper.assertTrue(HomeMarkets.forTestsAt(p, c) && HomeMarkets.forTestsLine(p, c, ours.id()).contains("no toll"), "One trades at home: " + HomeMarkets.forTestsLine(p, c, ours.id()));
                p.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + shape.yard + 0.5);
                helper.assertTrue(!HomeMarkets.forTestsAt(p, c), "Not from outside it");
                p.moveTo(c.x() + 0.5, c.y() + 1, c.z() + 0.5);
                int streets = CityMarket.of(p, c, ours.id()).pays("minecraft:wheat");
                helper.assertTrue(streets < within && streets > within * 0.85, "A crate brings a tenth less in the streets: " + streets + " for " + within);
                helper.assertTrue(HomeMarkets.forTestsLine(p, c, ours.id()).contains(shape.title) && TradeRoutes.book(server, c, ours).stream().anyMatch(l -> l.contains(shape.title)), "Its keeper and its card tell of it: " + HomeMarkets.forTestsLine(p, c, ours.id()));
                long crew = dev.primordia.neoforge.money.Money.fund(server, ours.id());
                int plain = CityMarket.of(server, c, ours.id()).pays("minecraft:wheat");
                helper.assertTrue(TradeRoutes.deliver(server, id, ours, "minecraft:wheat").isPresent() && dev.primordia.neoforge.money.Money.fund(server, ours.id()) - crew == plain, "A crew on the road pays no toll");
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 64));
                data.put(data.standing(id, holder.id(), 0).won(new dev.primordia.core.civ.rival.CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 60));
                long fund = dev.primordia.neoforge.money.Money.fund(server, holder.id());
                int pays = CityMarket.of(p, c, ours.id()).pays("minecraft:wheat");
                TradeRoutes.forTestsHand(p, c);
                long toll = dev.primordia.neoforge.money.Money.fund(server, holder.id()) - fund;
                helper.assertTrue(p.getMainHandItem().getCount() == 48 && toll > 0 && Math.abs(toll - dev.primordia.core.civ.rival.DoorRules.toll(pays)) <= 1, "Who holds the city has the toll of a crate handed over in its streets: " + toll + " of " + pays);
                data.put(data.standing(id, holder.id(), 0).withHeld(java.util.Optional.empty()));
                data.put(data.standing(id, ours.id(), 0).won(new dev.primordia.core.civ.rival.CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.PARTNER, 0, false, true), 60));
                helper.assertTrue(!HomeMarkets.forTestsLine(p, c, ours.id()).contains("one part in ten"), "Who holds the city pays none anywhere: " + HomeMarkets.forTestsLine(p, c, ours.id()));

                // The way in is stopped up again once nobody is there, and a claw opens it.
                if (shape == HomeShape.BURROW) {
                    p.setYRot(180);
                    p.setXRot(0);
                    for (int z = HomeShape.PLUG_TO; z >= HomeShape.PLUG_FROM; z--) {
                        p.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + z + 1.5);
                        var no = dev.primordia.neoforge.dwell.Burrowing.dig(p);
                        helper.assertTrue(no == null && level.getBlockState(at.offset(0, 1, z)).isAir(), "One digs in at " + z + ": " + no);
                    }
                    HomeMarkets.forTestsTend(level, c);
                    helper.assertTrue(level.getBlockState(at.offset(0, 1, HomeShape.PLUG_TO)).isAir(), "It stays open while somebody is there");
                    p.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 30.5);
                    HomeMarkets.forTestsTend(level, c);
                    for (var b : HomeShape.plug()) helper.assertTrue(level.getBlockState(at.offset(b.x(), b.y(), b.z())).is(Blocks.COARSE_DIRT), "And is stopped up once they left: " + b);
                }
                helper.assertTrue(home.equals(Doors.forTestsHome(Doors.forTestsAgain(server), id)), "It is saved");
            } finally {
                RivalCityWorld.forget(server, id);
                helper.assertTrue(HomeMarkets.of(server, c).isEmpty() && Doors.forTestsFolk(level, id).isEmpty(), "Gone with its city");
                for (Town t : List.of(ours, holder)) {
                    TownSavedData.get(server).remove(t.id());
                    data.forgetTown(t.id());
                }
                force.accept(false);
            }
            helper.succeed();
        });
    }

    /** The city sends what the land lacks and gets what it lacks itself, and each load counts at its gate. */
    @GameTest(template = "floor", batch = "low_city_loads", timeoutTicks = 400)
    public static void loadsGoThroughTheGateBothWays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 96_000);
        RivalCity c = LowCities.forTestsLaid(level, Dwelling.UNDERGROUND, at.atY(-20), 44).orElseThrow();
        RivalCity land = Doors.forTestsLand(level, at.offset(900, 0, 0), 9_301);
        try {
            helper.assertTrue(dev.primordia.core.civ.rival.LayerGoods.made(Dwelling.UNDERGROUND).contains(c.speciality()) && dev.primordia.core.civ.rival.LayerGoods.lacks(Dwelling.UNDERGROUND).containsAll(c.wants()), "It deals in what the caves have: " + c);
            Doors.forTestsTrade(server, c, land);
            var down = Markets.load(server, land.id(), c.id()).orElseThrow();
            var up = Markets.load(server, c.id(), land.id()).orElseThrow();
            LOG.info("Loads: {} down, {} up", down, up);
            helper.assertTrue(dev.primordia.core.civ.rival.LayerGoods.lacks(Dwelling.UNDERGROUND).contains(down.item()), "What it lacks comes down: " + down);
            helper.assertTrue(dev.primordia.core.civ.rival.LayerGoods.made(Dwelling.UNDERGROUND).contains(up.item()), "What it makes goes up: " + up);
            helper.assertTrue(Doors.crates(server, c.id()) == down.crates() + up.crates(), "Both count at its gate: " + Doors.crates(server, c.id()));
        } finally {
            RivalCityWorld.forget(server, c.id());
            RivalCityWorld.forget(server, land.id());
        }
        helper.succeed();
    }
}

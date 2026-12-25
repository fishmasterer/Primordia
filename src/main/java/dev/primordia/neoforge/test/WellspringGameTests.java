package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.WellspringRules;
import dev.primordia.core.civ.WellspringTuning;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.Errand;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.ClaimPosts;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.WellspringDeals;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.civ.vehicle.Errands;
import dev.primordia.neoforge.civ.vehicle.Preaching;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Working a wellspring with vehicles, and getting one without a fight. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WellspringGameTests {
    private WellspringGameTests() {}

    /** A town with its Hall this far from the test floor, so that a wellspring on the floor isn't at home. */
    private static Town town(GameTestHelper helper, ServerPlayer p, String name, int far) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(0, 0, far);
        Town t = new Town(UUID.randomUUID(), p.getUUID(), name, new Town.Hall(helper.getLevel().dimension().location().toString(),
                hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData data = TownSavedData.get(p.server);
        data.put(t);
        data.addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, CityPlan.plots(2).get(0), UUID.randomUUID(), true));
        return t;
    }

    private static RivalCity city(GameTestHelper helper, Town t, RivalTrait trait, int offsetX) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(3, 1, 3)).offset(offsetX, 0, 0);
        RivalCity city = new RivalCity(UUID.randomUUID(), "Gatewick", UUID.randomUUID(), 0, trait, level.dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, 24,
                new ArrayList<>(List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP)), Stockpile.EMPTY, 0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        RivalCityData.get(level.getServer()).put(city);
        RivalCityData.get(level.getServer()).addToAtlas(t.id(), city.id());
        return city;
    }

    private static VehicleEntity vehicle(GameTestHelper helper, Town t, BlockPos at, VehiclePart part, String piece) {
        VehicleDesign d = VehicleDesign.of("Test", VehiclePart.CART, part == null ? List.of(VehiclePart.WHEELS) : List.of(VehiclePart.WHEELS, part), VehicleLooks.DEFAULT);
        if (piece != null) {
            d = VehicleDesign.framed(d.layout().place(new ShipLayout.Placed(piece, 2, 1, piece.equals("v_horn") ? 1 : 3)));
        }
        VehicleEntity v = Vehicles.spawn(helper.getLevel(), helper.absolutePos(at), d, t.id(), 0);
        VehicleSavedData.get(helper.getLevel().getServer()).addVehicle(t.id(), v.getUUID(), "Test");
        return v;
    }

    private static CreatureEntity crew(ServerLevel level, ServerPlayer p, VehicleEntity v) {
        CreatureEntity guard = Primordia.CREATURE.get().create(level);
        guard.moveTo(v.getX(), v.getY(), v.getZ(), 0, 0);
        level.addFreshEntity(guard);
        guard.tame(p);
        guard.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        dev.primordia.neoforge.work.Work.setJob(guard, dev.primordia.core.work.Job.GUARD);
        guard.startRiding(v, true);
        p.moveTo(v.getX() + 2, v.getY(), v.getZ(), 0, 0);
        return guard;
    }

    private static Wellsprings.Site spring(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        return WellspringWorld.forTestsAdd(helper.getLevel().getServer(), helper.getLevel().dimension().location().toString(), at.getX(), at.getZ(), Wellsprings.Kind.GOLD);
    }

    private static Wellsprings.Site now(GameTestHelper helper, Wellsprings.Site s) {
        return WellspringWorld.forTestsGet(helper.getLevel().getServer(), s.id()).orElseThrow();
    }

    private static boolean holds(GameTestHelper helper, Wellsprings.Site s, Town t) {
        return now(helper, s).state() == Wellsprings.State.TOWN && t.id().equals(now(helper, s).who())
                && TownSavedData.get(helper.getLevel().getServer()).posts(t.id()).stream().anyMatch(p -> p.id().equals(now(helper, s).post()));
    }

    private static void cleanUp(GameTestHelper helper, Wellsprings.Site s, Town... towns) {
        var server = helper.getLevel().getServer();
        SaveCorpusWriter.snapshot(server); // no-op unless writing the save corpus
        WellspringWorld.forTestsForget(server, s.id());
        for (Town t : towns) {
            for (var post : List.copyOf(TownSavedData.get(server).posts(t.id()))) {
                helper.getLevel().removeBlock(new BlockPos(post.x(), post.y(), post.z()), false);
                TownSavedData.get(server).removePost(t.id(), post.id());
            }
            dev.primordia.neoforge.claim.Claims.releaseAll(server, new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id()));
            TownSavedData.get(server).remove(t.id());
            var rivals = RivalCityData.get(server);
            for (UUID city : rivals.atlas(t.id())) RivalCityWorld.forget(server, city);
            rivals.forgetTown(t.id());
        }
    }

    @GameTest(template = "floor", batch = "wellspring_harvester", timeoutTicks = 1200)
    public static void aHarvesterGoesBackAndForthByItself(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 400);
        var s = spring(helper);
        helper.assertTrue(ClaimPosts.plant(level, t, s) && holds(helper, s, t), "The town's post stands on it");
        WellspringWorld.forTestsPut(server, now(helper, s).withStore(3));
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), null, "v_tap_rig");
        var guard = crew(level, p, v);
        var no = Errands.sendToWell(p, v);
        helper.assertTrue(no.isEmpty(), "It is sent to work it: " + no.map(Component::getString).orElse(""));
        if (!Errands.forTestsAt(v).equals("well there")) Errands.forTestsStep(level, v, true);
        helper.assertTrue(Errands.forTestsAt(v).equals("well there"), "It is there: " + Errands.forTestsAt(v));
        long before = dev.primordia.neoforge.money.Money.fund(server, t.id());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Errands.forTestsAt(v).equals("haul"), "It takes all there is and goes home: " + Errands.forTestsAt(v) + ", "
                + now(helper, s).store() + " left")).thenExecute(() -> {
            helper.assertTrue(now(helper, s).store() == 0 && WellspringWorld.Data.get(server).load(v.getUUID()).orElseThrow().n() == 3, "The store went down by what it has aboard");
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == before, "Nothing has come in yet");
            Errands.forTestsStep(level, v, true);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == before + dev.primordia.core.civ.rival.RivalCityRules.worth(WellspringRules.delivered(3))
                    + dev.primordia.core.civ.TownIncome.goods(WellspringRules.delivered(3)), "Home, it unloads what wasn't lost on the way");
            helper.assertTrue(WellspringWorld.Data.get(server).load(v.getUUID()).isEmpty() && Errands.forTestsAt(v).startsWith("well"), "And goes back for more by itself: " + Errands.forTestsAt(v));
            WellspringWorld.forTestsForget(server, s.id());
            TownSavedData.get(server).posts(t.id()).forEach(x -> TownSavedData.get(server).removePost(t.id(), x.id()));
            Errands.forTestsStep(level, v, true);
            if (Errands.forTestsAt(v).startsWith("well")) Errands.forTestsStep(level, v, false);
            helper.assertTrue(!Errands.forTestsAt(v).startsWith("well"), "The wellspring lost, it stops: " + Errands.forTestsAt(v));
            guard.discard();
            v.discard();
            cleanUp(helper, s, t);
        }).thenSucceed();
    }

    private static void haul(ServerLevel level, VehicleEntity v, double went, int seconds) {
        for (int i = 0; i < seconds; i++) dev.primordia.neoforge.civ.vehicle.WellspringHaul.forTestsStep(level, v, went);
    }

    /** Lays a rail with this shape on a stone, at a place from the test's corner. */
    private static void rail(GameTestHelper helper, int x, int y, int z, net.minecraft.world.level.block.state.properties.RailShape shape) {
        BlockPos at = helper.absolutePos(new BlockPos(x, y, z));
        helper.getLevel().setBlock(at.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2 | 16);
        helper.getLevel().setBlock(at, net.minecraft.world.level.block.Blocks.RAIL.defaultBlockState().setValue(net.minecraft.world.level.block.RailBlock.SHAPE, shape), 2 | 16);
    }

    @GameTest(template = "floor", batch = "wellspring_railway", timeoutTicks = 900)
    public static void aRailCarFollowsItsTrackAndLosesLess(GameTestHelper helper) {
        var R = net.minecraft.world.level.block.state.properties.RailShape.class;
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 400);
        // Outside the test's own walls, which a car can't pass.
        BlockPos site = helper.absolutePos(new BlockPos(32, 1, 9));
        var s = WellspringWorld.forTestsAdd(server, level.dimension().location().toString(), site.getX(), site.getZ(), Wellsprings.Kind.GOLD);
        // East and up three, along, down again, then round to the north, past the wellspring and some way off it.
        int z = 30, x = -40, y = 1;
        for (int i = 0; i < 6; i++) rail(helper, x++, y, z, Enum.valueOf(R, "EAST_WEST"));
        for (int i = 0; i < 3; i++) rail(helper, x++, y++, z, Enum.valueOf(R, "ASCENDING_EAST"));
        for (int i = 0; i < 5; i++) rail(helper, x++, y, z, Enum.valueOf(R, "EAST_WEST"));
        for (int i = 0; i < 3; i++) rail(helper, x++, --y, z, Enum.valueOf(R, "ASCENDING_WEST"));
        while (x < 18) rail(helper, x++, y, z, Enum.valueOf(R, "EAST_WEST"));
        rail(helper, x, y, z, Enum.valueOf(R, "NORTH_WEST"));
        while (z > 5) rail(helper, x, y, --z, Enum.valueOf(R, "NORTH_SOUTH"));
        // Level ground from the track to the floor the wellspring is on.
        for (BlockPos b : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(17, 0, 3)), helper.absolutePos(new BlockPos(40, 0, 20))))
            if (level.getBlockState(b).isAir()) level.setBlock(b, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2 | 16);
        helper.assertTrue(ClaimPosts.plant(level, t, s), "The town's post stands on it");
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(-38, 1, 30)),
                VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.RAIL_CAR.layout(VehicleLooks.DEFAULT)), t.id(), 90);
        VehicleSavedData.get(server).addVehicle(t.id(), v.getUUID(), "Test");
        var guard = crew(level, p, v);
        helper.assertTrue(v.railed(), "It stands on the rails at " + v.position());
        var no = Errands.sendToWell(p, v);
        helper.assertTrue(no.isEmpty(), "It is sent to work it: " + no.map(Component::getString).orElse(""));
        double low = helper.absolutePos(new BlockPos(0, 1, 0)).getY(), corner = helper.absolutePos(new BlockPos(18, 1, 30)).getX();
        double[] seen = {0, 0, 0};
        int[] off = {0};
        helper.onEachTick(() -> {
            if (v.isRemoved() || Errands.forTestsAt(v).equals("well there")) return;
            p.moveTo(v.getX() + 3, v.getY(), v.getZ(), 0, 0);
            seen[0] = Math.max(seen[0], v.getY() - low);
            seen[1] = Math.max(seen[1], v.position().subtract(v.xo, v.yo, v.zo).length() * 20);
            if (Math.abs(v.getX() - corner - 0.5) < 0.1) seen[2]++;
            if (!v.railed()) off[0]++;
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(Errands.forTestsAt(v).equals("well there"), "It gets there: " + Errands.forTestsAt(v) + " at "
                + v.position().subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(helper.absolutePos(BlockPos.ZERO))) + " went " + java.util.Arrays.toString(seen) + " off " + off[0])).thenExecute(() -> {
            helper.assertTrue(seen[0] > 2.9 && seen[0] < 3.1 && seen[2] > 10 && off[0] > 20 && off[0] < 200, "Over the hill and round the corner on its rails, and off them for the last of it: " + java.util.Arrays.toString(seen) + " off " + off[0]);
            helper.assertTrue(seen[1] > 8 && seen[1] < 12, "At a rail car's speed: " + seen[1]);
            var d = WellspringWorld.Data.get(server);
            d.putLoad(v.getUUID(), new WellspringWorld.Data.Load(Resource.WEALTH, 20, s.id()));
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.WellspringHaul.forTestsUnload(level, v, t) == 14, "Without a railway three tenths are lost");
            // A member at the helm takes a load from the post, then along the rails, for so many seconds of each.
            helper.assertTrue(p.startRiding(v, true), "A member gets on");
            BlockPos post = helper.absolutePos(new BlockPos(29, 1, 9)), on = helper.absolutePos(new BlockPos(18, 1, 25)), beside = helper.absolutePos(new BlockPos(26, 1, 25));
            int[][] rides = {{30, 10, 14}, {40, 2, 17}};
            for (int[] r : rides) {
                d.putLoad(v.getUUID(), new WellspringWorld.Data.Load(Resource.WEALTH, 20, s.id()));
                v.setPos(post.getX() + 0.5, post.getY(), post.getZ() + 0.5);
                haul(level, v, 0, 1);
                v.setPos(on.getX() + 0.5, on.getY(), on.getZ() + 0.5);
                helper.assertTrue(v.railed(), "It is on the rails");
                haul(level, v, 9, r[0]);
                v.setPos(beside.getX() + 0.5, beside.getY(), beside.getZ() + 0.5);
                haul(level, v, 2, r[1]);
                int home = dev.primordia.neoforge.civ.vehicle.WellspringHaul.forTestsUnload(level, v, t);
                helper.assertTrue(home == r[2], r[0] + " seconds on rails and " + r[1] + " off them bring home " + r[2] + ": " + home);
            }
            helper.assertTrue(now(helper, s).ridden() > 0 && now(helper, s).free().ridden() == 0, "It is kept until somebody else holds it");
            p.stopRiding();
            guard.discard();
            v.discard();
            for (BlockPos b : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(-41, 0, 3)), helper.absolutePos(new BlockPos(40, 4, 31))))
                if (!level.getBlockState(b).isAir()) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            cleanUp(helper, s, t);
        }).thenSucceed();
    }

    /** A hill of stone over the wellspring, or air again, and how high its top is. */
    private static int hill(GameTestHelper helper, Wellsprings.Site s, boolean stone) {
        ServerLevel level = helper.getLevel();
        int low = helper.absolutePos(BlockPos.ZERO).getY() + 4, top = low + 57;
        var b = (stone ? net.minecraft.world.level.block.Blocks.STONE : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(s.x() - 10, low, s.z() - 10, s.x() + 10, top - 1 + (stone ? 0 : 14), s.z() + 10)) level.setBlock(p, b, 2 | 16);
        return top;
    }

    @GameTest(template = "floor", batch = "spice_root_dig", timeoutTicks = 200)
    public static void aCityDigsDownToTheCaveInThreeDays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Wheelby", 400);
        RivalCity c = city(helper, t, RivalTrait.BUILDER, 300);
        var s = spring(helper);
        int top = hill(helper, s, true);
        WellspringWorld.forTestsPut(p.server, now(helper, s).eyedBy(c.id(), 0).heldByCity(0));
        var r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, s.id()).orElseThrow();
        helper.assertTrue(r.open() && r.y() == top - 40 && level.getBlockState(new BlockPos(s.x(), r.y() + 2, s.z())).isAir()
                && !level.getBlockState(new BlockPos(s.x(), r.y() - 1, s.z())).isAir(), "The cave is 40 down: " + r);
        r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, s.id()).orElseThrow();
        helper.assertTrue(r.cut() == 0 && !r.reached(), "No day dug, no ramp: " + r);
        for (int day = 1; day <= 3; day++) {
            WellspringWorld.forTestsPut(p.server, now(helper, s).withRoot(r.dugOn()));
            for (int i = 0; i < 10; i++) r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, s.id()).orElseThrow();
            helper.assertTrue(r.steps() > 60 && r.cut() == r.due() && r.reached() == (day == 3), "Day " + day + ": " + r);
        }
        for (var step : dev.primordia.core.civ.SpiceRoot.ramp(r.spin(), r.steps()))
            for (var col : step.columns()) {
                BlockPos at = new BlockPos(s.x() + col.dx(), r.y() + step.floor(), s.z() + col.dz());
                helper.assertTrue(!level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).isAir() && level.getBlockState(at.above(3)).isAir(),
                        "The ramp is open and has a floor at " + step);
            }
        hill(helper, s, false);
        cleanUp(helper, s, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "spice_root_built", timeoutTicks = 200)
    public static void aCaveKeepsOutOfWhatIsBuilt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        var chest = net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState();
        var s = spring(helper);
        int top = hill(helper, s, true);
        BlockPos first = new BlockPos(s.x() + 2, top - 38, s.z()), second = first.below(10);
        level.setBlock(first, chest, 2);
        var r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, s.id()).orElseThrow();
        helper.assertTrue(r.open() && r.y() == top - 48 && level.getBlockState(first).is(chest.getBlock()), "It goes deeper: " + r);
        WellspringWorld.forTestsForget(server, s.id());
        var again = spring(helper);
        hill(helper, again, true);
        level.setBlock(first, chest, 2);
        level.setBlock(second, chest, 2);
        r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, again.id()).orElseThrow();
        helper.assertTrue(r.equals(dev.primordia.core.civ.SpiceRoot.NONE) && level.getBlockState(first).is(chest.getBlock()) && level.getBlockState(second).is(chest.getBlock()),
                "With no room anywhere there is none: " + r);
        // A ramp stops short of what was built in its way, and never starts on somebody else's land.
        WellspringWorld.forTestsForget(server, again.id());
        var third = spring(helper);
        hill(helper, third, true);
        var other = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.PLAYER, UUID.randomUUID());
        var chunk = dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), new BlockPos(third.x(), 0, third.z()));
        dev.primordia.neoforge.claim.Claims.claim(server, chunk, other, 0, null);
        r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, third.id()).orElseThrow();
        helper.assertTrue(!r.open() && r.state() != dev.primordia.core.civ.SpiceRoot.State.NONE, "On claimed land it waits: " + r);
        dev.primordia.neoforge.claim.Claims.releaseAll(server, other);
        for (int i = 0; i < 3; i++) r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, third.id()).orElseThrow();
        helper.assertTrue(r.open(), "And then it is made: " + r);
        WellspringWorld.forTestsPut(server, now(helper, third).withRoot(r.dugOn()));
        for (int i = 0; i < 5; i++) r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, third.id()).orElseThrow();
        var next = dev.primordia.core.civ.SpiceRoot.ramp(r.spin(), r.steps()).get(r.steps() - 1 - r.cut() - 3);
        BlockPos wall = new BlockPos(third.x() + next.columns().get(1).dx(), r.y() + next.air(), third.z() + next.columns().get(1).dz());
        level.setBlock(wall, chest, 2);
        int cut = r.cut();
        WellspringWorld.forTestsPut(server, now(helper, third).withRoot(r.dugOn().dugOn()));
        for (int i = 0; i < 8; i++) r = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, third.id()).orElseThrow();
        helper.assertTrue(r.cut() == cut + 3 && level.getBlockState(wall).is(chest.getBlock()) && !r.reached(), "It stops at the chest: " + r);
        hill(helper, third, false);
        cleanUp(helper, third);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "spice_root_harvest", timeoutTicks = 1200)
    public static void aHarvesterWorksTheCaveOnceShown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 400), stranger = town(helper, TestPlayers.mock(helper), "Farby", 700);
        var s = spring(helper);
        hill(helper, s, true);
        helper.assertTrue(ClaimPosts.plant(level, t, s), "The town's post stands on it");
        int y = dev.primordia.neoforge.home.SpiceRoots.forTestsStep(level, s.id()).orElseThrow().y();
        helper.assertTrue(now(helper, s).root().open(), "It has its cave: " + now(helper, s).root());
        WellspringWorld.forTestsPut(server, now(helper, s).withStore(0).withRoot(now(helper, s).root().withStore(3)));
        BlockPos in = new BlockPos(s.x(), y, s.z()).subtract(helper.absolutePos(BlockPos.ZERO));
        VehicleEntity theirs = vehicle(helper, stranger, in.offset(0, 0, -2), null, "v_tap_rig"), v = vehicle(helper, t, in.offset(0, 0, 2), null, "v_tap_rig");
        var d = WellspringWorld.Data.get(server);
        p.startRiding(v, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(d.load(v.getUUID()).filter(l -> l.n() == 3).isPresent(), "It loads what the cave has: " + d.load(v.getUUID()) + " " + now(helper, s) + ", at " + v.position() + " ridden by " + v.getPassengers() + ", posts "
                + TownSavedData.get(server).posts(t.id()))).thenExecute(() -> {
            var r = now(helper, s).root();
            helper.assertTrue(r.store() == 0 && r.parked() && r.reached() && now(helper, s).store() == 0, "From the cave's own store, and the place is kept: " + r);
            helper.assertTrue(d.load(theirs.getUUID()).isEmpty(), "Another town's vehicle gets nothing");
            theirs.discard();
            p.stopRiding();
            d.putLoad(v.getUUID(), null);
            // From up on the hill, its crew goes down there by itself, since there is more there.
            v.teleportTo(s.x() + 14.5, helper.absolutePos(new BlockPos(0, 1, 0)).getY(), s.z() + 0.5);
            var guard = crew(level, p, v);
            WellspringWorld.forTestsPut(server, now(helper, s).withRoot(r.withStore(9)));
            var no = Errands.sendToWell(p, v);
            helper.assertTrue(no.isEmpty(), "It is sent to work it: " + no.map(Component::getString).orElse(""));
            Errands.forTestsStep(level, v, true);
            helper.assertTrue(Errands.forTestsAt(v).equals("well there") && Math.abs(v.getY() - y) < 1, "It is in the cave: " + Errands.forTestsAt(v) + " at " + v.position() + ", was " + r + ", now " + now(helper, s).root());
            // The cave dry, it goes up to the post for what is there.
            WellspringWorld.forTestsPut(server, now(helper, s).withStore(5).withRoot(now(helper, s).root().withStore(0)));
            d.putLoad(v.getUUID(), null);
            Errands.forTestsStep(level, v, false);
            if (!Errands.forTestsAt(v).equals("well there") || v.getY() < y + 10) Errands.forTestsStep(level, v, true);
            helper.assertTrue(Errands.forTestsAt(v).equals("well there") && v.getY() > y + 10, "It works the store above now: " + Errands.forTestsAt(v) + " at " + v.position());
            WellspringWorld.forTestsPut(server, now(helper, s).withStore(0).withRoot(now(helper, s).root().withStore(9)));
            // Blocked, it goes up to the post, and forgets the place.
            v.teleportTo(s.x() + 14.5, helper.absolutePos(new BlockPos(0, 1, 0)).getY(), s.z() + 0.5);
            level.setBlock(BlockPos.containing(r.parkX(), y, r.parkZ()), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
            Errands.sendToWell(p, v);
            Errands.forTestsStep(level, v, true);
            helper.assertTrue(v.getY() > y + 10 && !now(helper, s).root().parked(), "Up at the post: " + v.position() + " " + now(helper, s).root());
            guard.discard();
            v.discard();
            hill(helper, s, false);
            cleanUp(helper, s, t, stranger);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "wellspring_cart", timeoutTicks = 400)
    public static void aCartCarriesALittle(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 400);
        var s = spring(helper);
        helper.assertTrue(ClaimPosts.plant(helper.getLevel(), t, s), "The town's post stands on it");
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), VehiclePart.CARGO_CRATE, null);
        var d = WellspringWorld.Data.get(server);
        d.putLoad(v.getUUID(), new WellspringWorld.Data.Load(Resource.WEALTH, WellspringTuning.now().cartLoad() - 1, s.id()));
        helper.startSequence().thenIdle(80).thenExecute(() -> {
            helper.assertTrue(now(helper, s).store() == WellspringTuning.now().store(), "Nobody aboard, nothing is loaded");
            p.startRiding(v, true);
        }).thenIdle(130).thenExecute(() -> {
            helper.assertTrue(d.load(v.getUUID()).orElseThrow().n() == WellspringTuning.now().cartLoad() && now(helper, s).store() == WellspringTuning.now().store() - 1,
                    "A cart takes one more and is full: " + d.load(v.getUUID()) + ", " + now(helper, s).store() + " left");
            p.stopRiding();
            v.discard();
            cleanUp(helper, s, t);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "wellspring_trader", timeoutTicks = 200)
    public static void aTraderBuysAWellspringOrBribesItsGuards(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 0);
        RivalCity c = city(helper, t, RivalTrait.MERCHANT, 17000);
        var s = spring(helper);
        WellspringWorld.forTestsPut(server, s.eyedBy(c.id(), 0).heldByCity(0));
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), VehiclePart.CARGO_CRATE, null);
        var guard = crew(level, p, v);
        try {
            int buy = WellspringRules.price(WellspringRules.Deal.BUY, RivalTrait.MERCHANT, now(helper, s).store(), 1, 0, false), bribe = WellspringRules.price(WellspringRules.Deal.BRIBE, RivalTrait.MERCHANT, now(helper, s).store(), 1, 0, false);
            RivalCities.addRelation(server, c.id(), t.id(), -5 - RivalCities.relation(server, c, t), "test");
            Money.earn(p, 100000, "test");
            helper.assertTrue(Errands.sendToWell(p, v, Errand.BUY_WELL, s.id()).isPresent(), "A city that dislikes the town doesn't sell");
            RivalCities.addRelation(server, c.id(), t.id(), 10, "test");
            int relation = RivalCities.relation(server, c, t), purse = Money.balance(p), fund = Money.fund(server, t.id());
            var no = Errands.sendToWell(p, v, Errand.BUY_WELL, s.id());
            helper.assertTrue(no.isEmpty() && Money.balance(p) + Money.fund(server, t.id()) == purse + fund - buy, "It sets out with the money: " + no.map(Component::getString).orElse(""));
            for (int i = 0; i < 10; i++) Errands.forTestsStep(level, v, i == 0);
            var bars = WellspringWorld.bars(server, now(helper, s), t.id());
            helper.assertTrue(bars.trade() > 0 && bars.trade() < 100 && !holds(helper, s, t), "The Trade bar rises while it is handed over: " + bars);
            var saved = WellspringWorld.Data.get(server).save(new CompoundTag(), level.registryAccess());
            var back = WellspringWorld.Data.FACTORY.deserializer().apply(saved, level.registryAccess());
            helper.assertTrue(back.claim(s.id(), t.id()).paid() == bars.trade() && back.get(s.id()).orElseThrow().store() == now(helper, s).store(), "What is paid and what is stored are saved");
            Errands.act(p, guard, "crew:follow");
            int left = WellspringDeals.price(server, now(helper, s), t, WellspringRules.Deal.BUY, false);
            helper.assertTrue(Math.abs(Money.balance(p) + Money.fund(server, t.id()) - (purse + fund - buy + left)) <= buy / 50, "Called off, what it still carried comes back, and what is paid counts next time: "
                    + (Money.balance(p) + Money.fund(server, t.id())) + ", " + left + " left");
            no = Errands.sendToWell(p, v, Errand.BUY_WELL, s.id());
            helper.assertTrue(no.isEmpty(), "Sent again: " + no.map(Component::getString).orElse(""));
            for (int i = 0; i < 40 && !holds(helper, s, t); i++) Errands.forTestsStep(level, v, i == 0);
            helper.assertTrue(holds(helper, s, t), "All of it paid, the town's Claim Post stands there");
            helper.assertTrue(Math.abs(purse + fund - Money.balance(p) - Money.fund(server, t.id()) - buy) <= buy / 50, "For its price in all");
            helper.assertTrue(RivalCities.relation(server, c, t) == relation, "And the city thinks no worse of it");

            // Bribing: nobody in the city knows until the next dawn.
            var post = now(helper, s).post();
            TownSavedData.get(server).removePost(t.id(), post);
            WellspringWorld.postRemoved(server, post);
            WellspringWorld.forTestsPut(server, now(helper, s).eyedBy(c.id(), 0).heldByCity(0));
            if (guard.getVehicle() != v) guard.startRiding(v, true); // near enough home, the crew has climbed down already
            Errands.act(p, guard, "crew:follow");
            purse = Money.balance(p) + Money.fund(server, t.id());
            no = Errands.sendToWell(p, v, Errand.BRIBE_WELL, s.id());
            helper.assertTrue(no.isEmpty(), "Sent to bribe: " + no.map(Component::getString).orElse(""));
            for (int i = 0; i < 40 && !holds(helper, s, t); i++) Errands.forTestsStep(level, v, i == 0);
            helper.assertTrue(holds(helper, s, t) && purse - Money.balance(p) - Money.fund(server, t.id()) == bribe, "Its guards bribed, the town has it for less");
            helper.assertTrue(RivalCities.relation(server, c, t) == relation, "The city hasn't heard yet");
            WellspringWorld.newDay(server);
            int after = RivalCities.relation(server, c, t);
            helper.assertTrue(after == relation + WellspringRules.bribeRelation(), "At dawn it has: " + relation + " to " + after);
            WellspringWorld.newDay(server);
            helper.assertTrue(RivalCities.relation(server, c, t) == after, "Once");
        } finally {
            guard.discard();
            v.discard();
            cleanUp(helper, s, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "wellspring_preacher")
    public static void preachersWinAWellspringsPeople(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p, "Wheelby", 0);
        RivalCity c = city(helper, t, RivalTrait.BUILDER, 19000);
        var s = spring(helper);
        WellspringWorld.forTestsPut(server, s.eyedBy(c.id(), 0).heldByCity(0));
        VehicleEntity v = vehicle(helper, t, new BlockPos(6, 1, 6), null, "v_horn");
        try {
            int relation = RivalCities.relation(server, c, t);
            for (int i = 0; i < 5; i++) {
                Preaching.forTestsHear(level, v);
                Preaching.count(server);
            }
            helper.assertTrue(WellspringWorld.bars(server, now(helper, s), t.id()).sway() == 0, "With nobody aboard, nobody listens");
            p.startRiding(v, true);
            int ticks = 0;
            for (; ticks < 200 && !holds(helper, s, t); ticks++) {
                Preaching.forTestsHear(level, v);
                Preaching.count(server);
                if (ticks == 10) helper.assertTrue(WellspringWorld.bars(server, now(helper, s), t.id()).sway() > 0, "Its people come over a few at a time");
            }
            helper.assertTrue(holds(helper, s, t) && ticks > 15, "All of them won, the town has it: " + ticks);
            helper.assertTrue(RivalCities.relation(server, c, t) == relation + WellspringTuning.now().swayRelation(), "The city likes that a little less");
        } finally {
            p.stopRiding();
            v.discard();
            cleanUp(helper, s, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "wellspring_sale")
    public static void aTownSellsItsWellspringOnlyIfItAgrees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        var server = p.server;
        Town mine = town(helper, p, "Wheelby", 0), theirs = town(helper, q, "Oakmere", 300);
        var s = spring(helper);
        try {
            helper.assertTrue(ClaimPosts.plant(level, theirs, s), "Another town holds it");
            BlockPos at = helper.absolutePos(new BlockPos(5, 1, 5));
            p.moveTo(at.getX(), at.getY(), at.getZ(), 0, 0);
            helper.assertTrue(WellspringDeals.offer(p).isPresent(), "No offer without the money");
            int price = WellspringRules.price(now(helper, s).store(), 1);
            Money.earn(p, price, "test");
            var no = WellspringDeals.offer(p);
            helper.assertTrue(no.isEmpty() && Money.balance(p) + Money.fund(server, mine.id()) == price, "An offer moves no money: " + no.map(Component::getString).orElse(""));
            helper.assertTrue(WellspringDeals.answer(q, false).isEmpty() && holds(helper, s, theirs), "Refused, nothing changes");
            helper.assertTrue(WellspringDeals.answer(q, true).isPresent(), "And there is no offer left to take");
            helper.assertTrue(WellspringDeals.offer(p).isEmpty() && WellspringDeals.answer(p, true).isPresent(), "The buyer can't answer for the other town");
            no = WellspringDeals.answer(q, true);
            helper.assertTrue(no.isEmpty() && holds(helper, s, mine) && TownSavedData.get(server).posts(theirs.id()).isEmpty(), "Agreed, the post and the wellspring change hands: " + no.map(Component::getString).orElse(""));
            helper.assertTrue(Money.balance(p) + Money.fund(server, mine.id()) == 0 && Money.fund(server, theirs.id()) == price, "And the money goes to the other town's fund");
        } finally {
            cleanUp(helper, s, mine, theirs);
        }
        helper.succeed();
    }
}

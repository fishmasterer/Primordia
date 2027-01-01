package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.neoforge.civ.vehicle.Drivers;
import dev.primordia.neoforge.civ.vehicle.Errands;
import dev.primordia.neoforge.civ.vehicle.Pens;
import dev.primordia.neoforge.civ.vehicle.Aboard;
import dev.primordia.neoforge.civ.vehicle.Works;
import dev.primordia.neoforge.civ.vehicle.GiantSongs;
import dev.primordia.neoforge.civ.vehicle.PreachSongs;
import dev.primordia.neoforge.civ.vehicle.Preaching;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.rhythm.Songs;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.core.civ.vehicle.FleetTuning;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.civ.vehicle.PreachSets;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlockEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import dev.primordia.neoforge.civ.vehicle.WreckEntity;
import dev.primordia.neoforge.civ.vehicle.Wrecks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Civilization vehicles in the world: the Workshop, the vehicle and its hold, wrecks, and the siege reports. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class VehicleGameTests {
    private VehicleGameTests() {}

    /** A town led by this player alone, with or without a finished Workshop building. */
    private static Town town(GameTestHelper helper, ServerPlayer p, boolean workshop) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Wheelby", new Town.Hall(helper.getLevel().dimension().location().toString(),
                hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData data = TownSavedData.get(p.server);
        data.put(t);
        if (workshop) data.addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, CityPlan.plots(2).get(0), UUID.randomUUID(), true));
        return t;
    }

    private static void cleanUp(GameTestHelper helper, Town t) {
        SaveCorpusWriter.snapshot(helper.getLevel().getServer()); // no-op unless writing the save corpus
        var server = helper.getLevel().getServer();
        Wrecks.forTestsForget(server, t.id());
        TownSavedData.get(server).remove(t.id());
        var rivals = RivalCityData.get(server);
        // A test town's ring of rival cities goes too, so none is laid over the test grid.
        for (UUID city : rivals.atlas(t.id())) RivalCityWorld.forget(server, city);
        rivals.forgetTown(t.id());
    }

    /** Where a test's Workshop stands: high over its floor, where a pad has room and no other test is. */
    private static final BlockPos YARD = new BlockPos(3, 40, 3);

    /** Lays a pad's floor of a block, with a walk round it. Nothing of it may be left: another test asks how high the ground is. */
    private static void floor(GameTestHelper helper, net.minecraft.world.level.block.Block of) {
        for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-6, -1, -14), YARD.offset(6, -1, 1))) helper.setBlock(b, of);
    }

    /** A Workshop with a clear pad to its north, and the player by it. */
    private static VehicleWorkshopBlockEntity yard(GameTestHelper helper, ServerPlayer p) {
        dev.primordia.neoforge.money.Money.earn(p, 20_000, "debug"); // vehicles cost money
        floor(helper, net.minecraft.world.level.block.Blocks.STONE);
        helper.setBlock(YARD, Vehicles.WORKSHOP.get().defaultBlockState());
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(YARD.getX() + 2.5, YARD.getY(), YARD.getZ() + 0.5)));
        return (VehicleWorkshopBlockEntity) helper.getBlockEntity(YARD);
    }

    private static void noYard(GameTestHelper helper) {
        for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-6, -3, -14), YARD.offset(6, 9, 1))) if (!helper.getBlockState(b).isAir()) helper.setBlock(b, net.minecraft.world.level.block.Blocks.AIR);
        AABB all = new AABB(helper.absolutePos(YARD)).inflate(70, 12, 70);
        helper.getLevel().getEntitiesOfClass(VehicleEntity.class, all).forEach(VehicleEntity::discard);
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(YARD)).inflate(16)).forEach(ItemEntity::discard);
    }

    /** One of the town's vehicles in the middle of the pad. */
    private static VehicleEntity onPad(GameTestHelper helper, VehicleDesign d, Town t) {
        VehicleEntity v = Vehicles.spawn(helper.getLevel(), helper.absolutePos(YARD.north(6)), d, t.id(), 180);
        VehicleSavedData.get(helper.getLevel().getServer()).addVehicle(t.id(), v.getUUID(), d.name());
        return v;
    }

    private static VehicleDesign design(VehiclePart chassis, VehiclePart... parts) {
        return VehicleDesign.of("Test", chassis, List.of(parts), VehicleLooks.DEFAULT);
    }

    @GameTest(template = "floor", batch = "vehicle_build", timeoutTicks = 200)
    public static void theWorkshopBuildsAVehicleForATownWithAWorkshop(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        var server = p.server;
        BlockPos at = YARD;
        VehicleWorkshopBlockEntity be = yard(helper, p);

        Town none = town(helper, p, false);
        helper.assertTrue(!Vehicles.hasWorkshop(server, none.id()), "No Workshop building yet");
        cleanUp(helper, none);
        Town t = town(helper, p, true);
        helper.assertTrue(Vehicles.hasWorkshop(server, t.id()), "A finished Workshop building counts");

        VehicleDesign cart = VehicleDesign.starter(VehicleLooks.DEFAULT).withName("Hauler");
        helper.assertTrue(Vehicles.startBuild(p, be, t.id(), cart).isPresent(), "Refused without the materials");
        p.getInventory().add(new ItemStack(Items.OAK_PLANKS, 20));
        p.getInventory().add(new ItemStack(Items.STICK, 12));
        p.getInventory().add(new ItemStack(Items.CHEST, 2));
        p.getInventory().add(new ItemStack(Items.BIRCH_PLANKS, 5));
        dev.primordia.neoforge.money.Money.pay(p, dev.primordia.neoforge.money.Money.balance(p), "debug");
        dev.primordia.neoforge.money.Money.earnFund(server, t.id(), 999, "debug");
        var poor = Vehicles.startBuild(p, be, t.id(), cart);
        helper.assertTrue(poor.isPresent() && Vehicles.count(p, "minecraft:chest") == 2 && dev.primordia.neoforge.money.Money.fund(server, t.id()) == 999, "Without the money nothing is taken: " + poor.orElse(""));
        dev.primordia.neoforge.money.Money.earnFund(server, t.id(), 1, "debug");
        helper.assertTrue(Vehicles.view(p, be.getBlockPos()).purse() == 1000 && Vehicles.view(p, be.getBlockPos()).price(cart) == 1000, "The Workshop shows the price it takes");
        var why = Vehicles.startBuild(p, be, t.id(), cart);
        helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == 0, "The town's fund paid 1,000: " + dev.primordia.neoforge.money.Money.fund(server, t.id()));
        helper.assertTrue(why.isEmpty(), "Built with the materials: " + why.orElse(""));
        helper.assertTrue(Vehicles.count(p, "#minecraft:planks") == 5 && Vehicles.count(p, "minecraft:stick") == 0
                && Vehicles.count(p, "minecraft:chest") == 0, "The materials were taken, any planks count");
        helper.assertTrue(be.building().isPresent() && be.remaining(helper.getLevel().getGameTime()) == VehicleRules.LIGHT_BUILD_TICKS,
                "A cart takes 20 seconds");
        helper.assertTrue(Vehicles.startBuild(p, be, t.id(), cart).isPresent(), "One build at a time");
        be.finishNow(helper.getLevel().getGameTime());

        helper.succeedWhen(() -> {
            List<VehicleEntity> vs = helper.getLevel().getEntitiesOfClass(VehicleEntity.class, new AABB(helper.absolutePos(at.north(6))).inflate(0.2));
            helper.assertTrue(vs.size() == 1, "The cart stands by the Workshop");
            VehicleEntity v = vs.get(0);
            helper.assertTrue(v.design().name().equals("Hauler") && t.id().equals(v.town()), "It is the town's Hauler");
            helper.assertTrue(v.getMaxHealth() == 20 && v.holdSlots() == 18, "Hull 20 and a hold of 16 cargo (2 rows)");
            helper.assertTrue(VehicleSavedData.get(server).fleet(t.id()).size() == 1, "It joins the town's fleet");
            helper.assertTrue(v.getYRot() == 180 && v.getY() == helper.absolutePos(at).getY(), "In the middle of the pad, facing away from the Workshop: " + v.position());

            var towns = TownSavedData.get(server);
            helper.assertTrue(!Vehicles.payUpkeep(server, t, VehicleSavedData.get(server), towns, 1), "No money: upkeep unpaid");
            dev.primordia.neoforge.money.Money.earnFund(server, t.id(), 150, "debug");
            helper.assertTrue(Vehicles.payUpkeep(server, t, VehicleSavedData.get(server), towns, 1)
                    && dev.primordia.neoforge.money.Money.fund(server, t.id()) == 100, "50 credits a day a vehicle");
            helper.assertTrue(Vehicles.mayUse(p, v), "Its town may use it");
            v.discard();
            helper.assertTrue(VehicleSavedData.get(server).fleet(t.id()).isEmpty(), "Gone vehicles leave the fleet");
            noYard(helper);
            cleanUp(helper, t);
        });
    }

    @GameTest(template = "floor", batch = "vehicle_save")
    public static void aVehicleKeepsItsDesignAndHoldThroughASave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VehicleDesign d = design(VehiclePart.WAGON, VehiclePart.LEGS, VehiclePart.CARGO_CRATE, VehiclePart.IRON_PLATING)
                .withLooks(new VehicleLooks(0x224466, 0xEEDDCC, false, VehicleLooks.Trim.AWNING));
        UUID town = UUID.randomUUID();
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(4, 1, 4)), d, town, 0);
        helper.assertTrue(v != null && v.getMaxHealth() == 60 && v.getHealth() == 60, "Hull 40 + 20 plating");
        helper.assertTrue(v.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT) == 1.0, "Legs step a block");
        helper.assertTrue(v.holdSlots() == 36, "Cargo 32 is 4 rows");
        v.hold().setItem(3, new ItemStack(Items.WHEAT, 40));
        v.setHealth(33);
        CompoundTag tag = new CompoundTag();
        v.saveWithoutId(tag);
        VehicleEntity copy = Vehicles.VEHICLE.get().create(level);
        copy.load(tag);
        helper.assertTrue(copy.design().equals(d) && town.equals(copy.town()), "Design and town survive");
        helper.assertTrue(copy.getMaxHealth() == 60 && copy.getHealth() == 33, "Hull and damage survive");
        helper.assertTrue(copy.hold().getItem(3).is(Items.WHEAT) && copy.hold().getItem(3).getCount() == 40, "The hold survives");
        helper.assertTrue(Vehicles.cargoCapacity(copy) == 36 && Vehicles.cargoCapacity(TestPlayers.mock(helper)) == 0, "Cargo capacity for Trade");
        v.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_wreck")
    public static void aWreckDropsHalfItsMaterialsAndItsCargo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(4, 1, 4)), VehicleDesign.starter(VehicleLooks.DEFAULT), null, 0);
        v.hold().setItem(0, new ItemStack(Items.EMERALD, 7));
        helper.assertTrue(!v.hurt(level.damageSources().fall(), 100) && v.isAlive(), "Falls don't hurt a vehicle");
        v.hurt(level.damageSources().generic(), 100);
        helper.assertTrue(v.isDeadOrDying(), "The vehicle is wrecked");
        {
            int planks = 0, sticks = 0, chests = 0, emeralds = 0;
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(v.blockPosition()).inflate(4))) {
                ItemStack s = e.getItem();
                if (s.is(Items.OAK_PLANKS)) planks += s.getCount();
                if (s.is(Items.STICK)) sticks += s.getCount();
                if (s.is(Items.CHEST)) chests += s.getCount();
                if (s.is(Items.EMERALD)) emeralds += s.getCount();
            }
            helper.assertTrue(planks == 10 && sticks == 6 && chests == 1, "Half the cart back: " + planks + " planks, " + sticks + " sticks, " + chests + " chests");
            helper.assertTrue(emeralds == 7, "The cargo drops");
            level.getEntitiesOfClass(ItemEntity.class, new AABB(v.blockPosition()).inflate(4)).forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    /** A town-sized rival city record far off the test grid, placed at ground height. */
    private static RivalCity townCity(GameTestHelper helper, int offsetX) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(new BlockPos(3, 1, 3)).offset(offsetX, 0, 0);
        List<TownBuilding> b = new ArrayList<>(List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP));
        RivalCity city = new RivalCity(UUID.randomUUID(), "Gatewick", UUID.randomUUID(), 0, RivalTrait.MERCHANT,
                level.dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, 24, b, Stockpile.EMPTY,
                0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        RivalCityData.get(level.getServer()).put(city);
        return city;
    }

    @GameTest(template = "floor", batch = "vehicle_siege")
    public static void aRamAtAGateAndACatapultInRangeReport(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        RivalCity c = townCity(helper, 6000);
        helper.assertTrue(c.size() == CitySize.TOWN, "The test city is a walled town");
        int r = RivalCityLayout.wallRing(CitySize.TOWN);
        try {
            level.getChunk(c.x() >> 4, (c.z() - r - 16) >> 4);
            BlockPos outsideGate = new BlockPos(c.x(), c.y(), c.z() - r - 2);
            VehicleEntity ram = Vehicles.spawn(level, outsideGate, design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM), null, 0);
            helper.assertTrue(!Vehicles.ram(level, ram), "An uncrewed ram does nothing")
            ;
            p.startRiding(ram, true);
            ram.moveTo(c.x() + 0.5, c.y(), c.z() - r - 1.2, 0, 0);
            helper.assertTrue(Vehicles.ram(level, ram), "A crewed ram against the north gate reports");
            ram.moveTo(c.x() + 7.5, c.y(), c.z() - r - 1.2, 0, 0);
            helper.assertTrue(!Vehicles.ram(level, ram), "Against plain wall it does not");
            p.stopRiding();
            ram.discard();

            VehicleEntity cat = Vehicles.spawn(level, new BlockPos(c.x(), c.y(), c.z() - r - 12), design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT), null, 0);
            cat.moveTo(c.x() + 0.5, c.y(), c.z() - r - 12, 0, 0);
            helper.assertTrue(Vehicles.throwCatapult(level, cat), "12 blocks out, a wall post is in range");
            cat.moveTo(c.x() + 0.5, c.y(), c.z() - r - 24, 0, 0);
            helper.assertTrue(!Vehicles.throwCatapult(level, cat), "24 blocks out, nothing is");
            cat.discard();
        } finally {
            RivalCityWorld.forget(level.getServer(), c.id());
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_banner")
    public static void aParkedBannerMastRaisesLoyalty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 7000);
        try {
            level.getChunk(c.x() >> 4, (c.z() - 60) >> 4);
            VehicleEntity mast = Vehicles.spawn(level, new BlockPos(c.x(), c.y(), c.z() - 60),
                    design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.BANNER_MAST), t.id(), 0);
            mast.moveTo(c.x() + 0.5, c.y(), c.z() - 60, 0, 0);
            var data = RivalCityData.get(level.getServer());
            java.util.Set<String> done = new java.util.HashSet<>();
            int added = Vehicles.bannerMast(level, mast, done);
            int now = data.existing(c.id(), t.id()).map(s -> s.bar(dev.primordia.core.civ.rival.Bar.SWAY)).orElse(0);
            helper.assertTrue(added == Vehicles.BANNER_LOYALTY && now == added, "Parked within 64 blocks of its edge: +3 loyalty (" + added + ", " + now + ")");
            helper.assertTrue(Vehicles.bannerMast(level, mast, done) == 0, "Once a day per city");
            mast.moveTo(c.x() + 0.5, c.y(), c.z() - RivalCityLayout.footprint(CitySize.TOWN) - 70, 0, 0);
            helper.assertTrue(Vehicles.bannerMast(level, mast, new java.util.HashSet<>()) == 0, "70 blocks off its edge: nothing");
            mast.discard();
        } finally {
            RivalCityWorld.forget(level.getServer(), c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** Sold at the Workshop, a parked vehicle gives back the difficulty's share of its parts and all it carried. */
    @GameTest(template = "floor", batch = "vehicle_sell")
    public static void aParkedVehicleIsSoldForItsParts(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Town t = town(helper, p, true);
        BlockPos workshop = helper.absolutePos(YARD);
        yard(helper, p);
        try {
            VehicleDesign d = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE);
            VehicleEntity cart = onPad(helper, d, t);
            cart.hold().setItem(0, new ItemStack(Items.WHEAT, 9));
            helper.assertTrue(!Vehicles.sell(p, workshop, t.id(), cart.getUUID(), d.withName("Another")) && cart.isAlive(), "Only the vehicle that was shown is sold");
            helper.assertTrue(Vehicles.sell(p, workshop, t.id(), cart.getUUID(), d) && cart.isRemoved(), "Sold");
            var share = dev.primordia.neoforge.civ.SellBack.difficulty(p.server);
            var parts = dev.primordia.neoforge.civ.SellBack.parts(d, share);
            helper.assertTrue(!parts.isEmpty(), "It gives something back");
            parts.forEach((item, n) -> helper.assertTrue(Vehicles.count(p, item) == n && n <= VehicleRules.cost(d).get(item), item + ": " + Vehicles.count(p, item) + " of " + n));
            helper.assertTrue(Vehicles.count(p, "minecraft:wheat") == 9, "and what it carried");
        } finally {
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** The Workshop lists every vehicle its town has, wherever in the town it stands, and changes the one that was picked. */
    @GameTest(template = "floor", batch = "vehicle_mine")
    public static void theWorkshopChangesWhicheverVehicleIsPicked(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.CREATIVE);
        Town t = town(helper, p, true);
        BlockPos workshop = helper.absolutePos(YARD);
        yard(helper, p);
        List<VehicleEntity> all = new java.util.ArrayList<>();
        try {
            VehicleSavedData data = VehicleSavedData.get(level.getServer());
            helper.assertTrue(Vehicles.view(p, workshop).first(), "A town without a vehicle is guided to its first");
            var book = dev.primordia.neoforge.data.Journals.get(p);
            dev.primordia.neoforge.data.Journals.update(p, j -> j.learn(dev.primordia.core.civ.CivLesson.VEHICLE.mark()));
            helper.assertTrue(!Vehicles.view(p, workshop).first(), "But not who has driven one before");
            dev.primordia.neoforge.data.Journals.update(p, j -> book);
            // One from before parts, one of parts and one that lies knocked out.
            for (String name : List.of("Near", "Second", "Down")) {
                VehicleDesign d = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE).withName(name);
                VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(name.equals("Second") ? YARD.north(6) : YARD.offset(all.isEmpty() ? 3 : -3, 0, -10)), name.equals("Second") ? parts(d) : d, t.id(), 0);
                data.addVehicle(t.id(), v.getUUID(), name);
                all.add(v);
            }
            VehicleEntity near = all.get(0), second = all.get(1);
            dev.primordia.neoforge.civ.vehicle.KnockOuts.forTestsKnockOut(all.get(2));
            java.util.UUID gone = java.util.UUID.randomUUID();
            data.addVehicle(t.id(), gone, "Gone off");
            var mine = Vehicles.mine(level, workshop, t.id());
            helper.assertTrue(mine.stream().map(WorkshopPayloads.Mine::name).toList().equals(List.of("Second", "Down", "Near", "Gone off")) || mine.stream().map(WorkshopPayloads.Mine::name).toList().equals(List.of("Second", "Near", "Down", "Gone off")), "All of them, the one on the pad first: " + mine);
            helper.assertTrue(mine.stream().map(WorkshopPayloads.Mine::can).toList().equals(List.of(WorkshopPayloads.Can.CHANGE, WorkshopPayloads.Can.AWAY, WorkshopPayloads.Can.AWAY, WorkshopPayloads.Can.AWAY)), "and nothing that isn't in its middle");
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            var open = Vehicles.view(p, workshop);
            WorkshopPayloads.Open.STREAM_CODEC.encode(buf, open);
            helper.assertTrue(WorkshopPayloads.Open.STREAM_CODEC.decode(buf).equals(open), "The list gets to the player");
            helper.assertTrue(!open.first(), "A town with vehicles is not guided");

            VehicleDesign renamed = second.design().withName("Renamed");
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), second.getUUID(), second.design()).isPresent(), "Nothing changed");
            var why = Vehicles.startRefit(p, workshop, t.id(), second.getUUID(), renamed);
            helper.assertTrue(why.isEmpty() && second.refitting() && !near.refitting(), "The one on the pad: " + why.orElse(""));
            second.finishRefit();
            helper.assertTrue(second.design().name().equals("Renamed") && data.fleet(t.id()).get(second.getUUID()).equals("Renamed"), "A name alone can be changed");
            second.moveTo(second.getX(), second.getY(), second.getZ() + 20);
            helper.assertTrue(Vehicles.can(level, workshop, second) == WorkshopPayloads.Can.AWAY && Vehicles.startRefit(p, workshop, t.id(), second.getUUID(), renamed.withName("Far")).isPresent(), "Off the pad it is not changed");
            helper.assertTrue(Vehicles.startRefit(p, workshop, java.util.UUID.randomUUID(), near.getUUID(), near.design().withName("Theirs")).isPresent(), "Another town's is left alone");
        } finally {
            noYard(helper);
            all.forEach(VehicleEntity::discard);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** Nothing is set down but on the pad: what is in the way stops a build before it is paid for, and one that is done waits. */
    @GameTest(template = "floor", batch = "vehicle_pad", timeoutTicks = 200)
    public static void aBlockedPadBuildsNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.CREATIVE);
        Town t = town(helper, p, true);
        var data = VehicleSavedData.get(level.getServer());
        VehicleWorkshopBlockEntity be = yard(helper, p);
        VehicleDesign cart = design(VehiclePart.CART, VehiclePart.WHEELS);
        var fence = net.minecraft.world.level.block.Blocks.OAK_FENCE;
        var air = net.minecraft.world.level.block.Blocks.AIR;
        helper.setBlock(YARD.offset(4, 0, -11), fence);
        var no = Vehicles.startBuild(p, be, t.id(), cart);
        helper.assertTrue(no.isPresent() && be.building().isEmpty(), "A fence on its far corner stops it: " + no);
        helper.setBlock(YARD.offset(4, 0, -11), air);
        helper.setBlock(YARD.offset(5, 0, -11), fence);
        helper.setBlock(YARD.offset(0, 6, -3), net.minecraft.world.level.block.Blocks.STONE);
        helper.assertTrue(Vehicles.startBuild(p, be, t.id(), cart).isPresent(), "So does a roof 6 over it");
        helper.setBlock(YARD.offset(0, 6, -3), air);
        helper.setBlock(YARD.offset(0, 7, -3), net.minecraft.world.level.block.Blocks.STONE);
        for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-4, 0, -11), YARD.offset(-2, 0, -9))) helper.setBlock(b, net.minecraft.world.level.block.Blocks.STONE);
        helper.setBlock(YARD.offset(0, -1, -5), air);
        helper.assertTrue(Vehicles.startBuild(p, be, t.id(), cart).isPresent(), "And a hole");
        helper.setBlock(YARD.offset(0, -1, -5), net.minecraft.world.level.block.Blocks.STONE);
        var why = Vehicles.startBuild(p, be, t.id(), cart);
        helper.assertTrue(why.isEmpty() && be.stage() == 1, "A roof 7 up, a fence beside it and ground a block uneven don't: " + why);
        var client = new VehicleWorkshopBlockEntity(be.getBlockPos(), be.getBlockState());
        client.loadWithComponents(be.getUpdateTag(level.registryAccess()), level.registryAccess());
        helper.assertTrue(client.building().filter(cart::equals).isPresent() && client.stage() == 1, "Players' games are told what goes up");
        helper.setBlock(YARD.north(2), fence);
        be.finishNow(level.getGameTime());
        helper.startSequence().thenIdle(25).thenExecute(() -> {
            helper.assertTrue(be.building().isPresent() && data.fleet(t.id()).isEmpty(), "Done, it waits while the pad is blocked");
            helper.setBlock(YARD.north(2), air);
        }).thenWaitUntil(() -> helper.assertTrue(data.fleet(t.id()).size() == 1, "And stands there once it is clear")).thenExecute(() -> {
            helper.assertTrue(be.building().isEmpty() && be.stage() == 0 && Vehicles.startBuild(p, be, t.id(), cart).isPresent(), "One vehicle to a pad");
            client.loadWithComponents(be.getUpdateTag(level.registryAccess()), level.registryAccess());
            helper.assertTrue(client.stage() == 0, "And nothing more is drawn");
            // One begun before Workshops had pads is set down as it was then, whatever is in the way.
            CompoundTag old = new CompoundTag();
            old.putString("Building", cart.encode());
            old.putUUID("Town", t.id());
            old.putLong("DoneAt", 0);
            be.loadWithComponents(old, level.registryAccess());
        }).thenWaitUntil(() -> helper.assertTrue(data.fleet(t.id()).size() == 2, "An old build is finished")).thenExecute(() -> {
            noYard(helper);
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** A pad over water takes boats, and the town's builders level one on the town's own land. */
    @GameTest(template = "floor", batch = "vehicle_pad_ground", timeoutTicks = 200)
    public static void aPadIsASlipOverWaterAndIsClearedInATown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.CREATIVE);
        Town t = town(helper, p, true);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        BlockPos at = helper.absolutePos(YARD);
        var stone = net.minecraft.world.level.block.Blocks.STONE;
        try {
            for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-5, -2, -12), YARD.offset(5, -2, 0))) helper.setBlock(b, stone);
            for (BlockPos b : BlockPos.betweenClosed(YARD.offset(-4, -1, -11), YARD.offset(4, -1, -1))) helper.setBlock(b, net.minecraft.world.level.block.Blocks.WATER);
            helper.assertTrue(Vehicles.startBuild(p, be, t.id(), design(VehiclePart.CART, VehiclePart.WHEELS)).isPresent(), "No cart is built over water");
            var why = Vehicles.startBuild(p, be, t.id(), design(VehiclePart.SKIFF, VehiclePart.SAIL));
            helper.assertTrue(why.isEmpty(), "A boat is: " + why);

            floor(helper, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
            helper.setBlock(YARD.offset(1, 0, -4), net.minecraft.world.level.block.Blocks.DIRT);
            helper.setBlock(YARD.offset(1, 1, -4), net.minecraft.world.level.block.Blocks.DIRT);
            helper.setBlock(YARD.offset(-3, -1, -8), net.minecraft.world.level.block.Blocks.AIR);
            var pad = dev.primordia.neoforge.civ.vehicle.Pads.of(level, at);
            helper.assertTrue(!dev.primordia.neoforge.civ.vehicle.Pads.survey(level, pad).clear(), "A hill is in the way");
            helper.assertTrue(!dev.primordia.neoforge.civ.vehicle.Pads.forTestsClear(level, at, t), "And stays where the land isn't the town's");
            for (int dx = -1; dx <= 1; dx++) for (int dz = -2; dz <= 1; dz++)
                dev.primordia.neoforge.claim.Claims.claim(level.getServer(), dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), at.offset(dx * 16, 0, dz * 16)), new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id()), 0, null);
            helper.setBlock(YARD.offset(2, 0, -6), net.minecraft.world.level.block.Blocks.OAK_PLANKS);
            helper.assertTrue(!dev.primordia.neoforge.civ.vehicle.Pads.forTestsClear(level, at, t), "Nor do they touch what somebody built");
            helper.setBlock(YARD.offset(2, 0, -6), net.minecraft.world.level.block.Blocks.AIR);
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Pads.forTestsClear(level, at, t) && dev.primordia.neoforge.civ.vehicle.Pads.survey(level, pad).clear(), "On its own land the builders clear it");
            helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.DIRT_PATH, YARD.offset(-3, -1, -8));
            helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.GRASS_BLOCK, YARD.offset(5, -1, -8));
        } finally {
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A Workshop with no room for its pad stays in the hand, and the player's game is told so. A screen open at one hears when the builders are done. */
    @GameTest(template = "floor", batch = "vehicle_pad_told", timeoutTicks = 1200) // the builders do a column every 5 ticks
    public static void aRefusedWorkshopStaysInHandAndAClearedPadIsTold(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        BlockPos at = helper.absolutePos(YARD);
        var sent = ((io.netty.channel.embedded.EmbeddedChannel) p.connection.getConnection().channel()).outboundMessages();
        floor(helper, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
        for (int up = 0; up < 2; up++) helper.setBlock(YARD.offset(1, up, -4), net.minecraft.world.level.block.Blocks.OAK_PLANKS);

        var stands = be.getBlockState();
        level.removeBlock(at, false);
        ItemStack held = new ItemStack(stands.getBlock().asItem());
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
        p.setYRot(stands.getValue(dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlock.FACING).getOpposite().toYRot());
        sent.clear();
        var hit = new net.minecraft.world.phys.BlockHitResult(at.below().getCenter().add(0, 0.5, 0), net.minecraft.core.Direction.UP, at.below(), false);
        held.useOn(new net.minecraft.world.item.context.UseOnContext(p, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        helper.assertTrue(level.getBlockState(at).isAir() && held.getCount() == 1, "It has no room there, and stays in the hand");
        helper.assertTrue(sent.stream().anyMatch(m -> m instanceof net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket c
                && c.getItems().stream().anyMatch(i -> i.is(held.getItem()))), "And the player's game is told that it is there");

        for (int up = 0; up < 2; up++) helper.setBlock(YARD.offset(1, up, -4), net.minecraft.world.level.block.Blocks.DIRT);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -2; dz <= 1; dz++)
            dev.primordia.neoforge.claim.Claims.claim(level.getServer(), dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), at.offset(dx * 16, 0, dz * 16)), new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id()), 0, null);
        sent.clear();
        held.useOn(new net.minecraft.world.item.context.UseOnContext(p, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        helper.assertTrue(level.getBlockState(at).isAir() && sent.stream().anyMatch(net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket.class::isInstance), "So it is where a claim refuses it: this town has no tribe for its leader to belong to");
        level.setBlockAndUpdate(at, stands);
        stands.getBlock().setPlacedBy(level, at, stands, p, held);
        helper.assertTrue(level.getBlockEntity(at) instanceof VehicleWorkshopBlockEntity now && now.clearing(), "In its town the builders start");
        helper.assertTrue(!Vehicles.view(p, at).pad().blocked().isEmpty(), "Nothing is built while they are at it");
        List<WorkshopPayloads.Open> news = new ArrayList<>();
        Vehicles.forTestsCleared = (who, open) -> { if (who == p && open.pos().equals(at)) news.add(open); };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!news.isEmpty(), "The screen is told once they are done")).thenExecute(() -> {
            Vehicles.forTestsCleared = null;
            helper.assertTrue(news.size() == 1 && news.get(0).pad().blocked().isEmpty() && !news.get(0).says().isEmpty(), "That the pad is clear, and in words, so that it opens for nobody: " + news.get(0).pad());
            noYard(helper);
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** Pockets pay first, then chests that touch the pad, then the wood in the town's stockpile. */
    @GameTest(template = "floor", batch = "vehicle_pad_pay")
    public static void chestsByThePadAndTheStockpilePay(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Town t = town(helper, p, true);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        var towns = TownSavedData.get(level.getServer());
        try {
            VehicleDesign cart = design(VehiclePart.CART, VehiclePart.WHEELS);
            var cost = VehicleRules.cost(cart);
            int planks = cost.get("#minecraft:planks");
            var chest = net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, net.minecraft.core.Direction.WEST);
            var type = net.minecraft.world.level.block.ChestBlock.TYPE;
            helper.setBlock(YARD.offset(5, 0, -3), chest.setValue(type, net.minecraft.world.level.block.state.properties.ChestType.RIGHT));
            helper.setBlock(YARD.offset(5, 0, -4), chest.setValue(type, net.minecraft.world.level.block.state.properties.ChestType.LEFT));
            helper.setBlock(YARD.offset(6, 0, -8), chest);
            var near = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(YARD.offset(5, 0, -4));
            var far = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(YARD.offset(6, 0, -8));
            cost.forEach((k, n) -> { if (!k.equals("#minecraft:planks")) near.setItem(near.getContainerSize() - cost.size() + new ArrayList<>(cost.keySet()).indexOf(k), new ItemStack(Vehicles.representative(k), n)); });
            near.setItem(0, new ItemStack(Items.OAK_PLANKS, 2));
            far.setItem(0, new ItemStack(Items.OAK_PLANKS, 64));
            p.getInventory().add(new ItemStack(Items.BIRCH_PLANKS, 1));
            helper.assertTrue(Vehicles.view(p, be.getBlockPos()).pad().chests().get("#minecraft:planks") == 2, "A double chest is counted once, one a block off not at all: " + Vehicles.view(p, be.getBlockPos()).pad());
            var no = Vehicles.startBuild(p, be, t.id(), cart);
            helper.assertTrue(no.isPresent() && near.getItem(0).getCount() == 2 && Vehicles.count(p, "#minecraft:planks") == 1, "Short of planks nothing is taken: " + no);
            towns.putLedger(t.id(), towns.ledger(t.id()).receive(dev.primordia.core.sim.Resource.MATERIALS, 100));
            helper.assertTrue(Vehicles.startBuild(p, be, t.id(), cart).isEmpty(), "With the stockpile there is enough");
            helper.assertTrue(Vehicles.count(p, "#minecraft:planks") == 0 && near.isEmpty() && far.getItem(0).getCount() == 64
                    && towns.ledger(t.id()).amount(dev.primordia.core.sim.Resource.MATERIALS) == 100 - (planks - 3), "Each gave what the one before was short of: " + towns.ledger(t.id()).amount(dev.primordia.core.sim.Resource.MATERIALS));
        } finally {
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A copy to drive for a minute: it leaves nothing behind and takes nothing. */
    @GameTest(template = "floor", batch = "vehicle_trial", timeoutTicks = 100)
    public static void aDesignIsTriedBeforeItIsPaidFor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Town t = town(helper, p, true);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        BlockPos at = be.getBlockPos();
        net.minecraft.world.phys.Vec3 stood = p.position();
        String ram = design(VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE).encode();
        Vehicles.action(p, at, WorkshopPayloads.Action.TRY, ram, null);
        VehicleEntity v = dev.primordia.neoforge.civ.vehicle.Trials.forTestsTrying(p).orElseThrow();
        helper.assertTrue(p.getVehicle() == v && v.town() == null && v.holdSlots() == 0 && be.building().isEmpty() && VehicleSavedData.get(level.getServer()).fleet(t.id()).isEmpty(), "It is driven at once, belongs to nobody and holds nothing");
        helper.assertTrue(!v.shouldBeSaved() && !v.save(new CompoundTag()), "It is never saved, with its driver neither");
        float health = v.getHealth();
        v.hurt(level.damageSources().generic(), 100);
        helper.assertTrue(v.getHealth() == health && !Vehicles.mayUse(p, v), "Nor hurt, nor used for anything");
        helper.assertTrue(Vehicles.can(level, at, v) == WorkshopPayloads.Can.AWAY, "And it is no vehicle on the pad");
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            helper.assertTrue(p.getVehicle() == v, "It goes on");
            p.stopRiding();
        }).thenIdle(3).thenExecute(() -> {
            helper.assertTrue(v.isRemoved() && p.position().distanceTo(stood) < 0.1, "Whoever gets off is back where they stood: " + p.position());
            Vehicles.action(p, at, WorkshopPayloads.Action.TRY, ram, null);
            VehicleEntity again = (VehicleEntity) p.getVehicle();
            again.moveTo(again.getX(), again.getY(), again.getZ() - 60);
        }).thenIdle(3).thenExecute(() -> {
            helper.assertTrue(!p.isPassenger() && p.position().distanceTo(stood) < 0.1, "Too far off it ends");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(70)).stream().noneMatch(e -> e.getItem().is(Items.OAK_PLANKS)), "And drops nothing");
            noYard(helper);
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** An idle vehicle is called home, takes as long as a walk, and waits while its pad is taken. */
    @GameTest(template = "floor", batch = "vehicle_tow", timeoutTicks = 300)
    public static void anIdleVehicleIsTowedHome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        BlockPos at = yard(helper, p).getBlockPos();
        var data = VehicleSavedData.get(server);
        VehicleDesign cart = design(VehiclePart.CART, VehiclePart.WHEELS);
        VehicleEntity first = onPad(helper, cart.withName("First"), t), v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(3, 1, 3)), cart.withName("Stray"), t.id(), 0);
        data.addVehicle(t.id(), v.getUUID(), "Stray");
        p.startRiding(v, true);
        Vehicles.action(p, at, WorkshopPayloads.Action.TOW, "", v.getUUID());
        helper.assertTrue(data.tow(v.getUUID()).isEmpty(), "Not from under its driver");
        p.stopRiding();
        p.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);
        Vehicles.action(p, at, WorkshopPayloads.Action.TOW, "", v.getUUID());
        helper.assertTrue(data.tow(v.getUUID()).filter(w -> w.workshop().pos().equals(at) && w.at() >= level.getGameTime() + 190).isPresent() && Vehicles.can(level, at, v) == WorkshopPayloads.Can.TOWED, "It is on its way: " + data.tows());
        var saved = VehicleSavedData.load(data.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
        helper.assertTrue(saved.tow(v.getUUID()).equals(data.tow(v.getUUID())), "And after a restart");
        dev.primordia.neoforge.civ.vehicle.Tows.forTestsArrive(server);
        helper.startSequence().thenIdle(45).thenExecute(() -> {
            helper.assertTrue(data.tow(v.getUUID()).isPresent() && data.seen(v.getUUID()).isPresent(), "It waits while another stands on the pad");
            first.discard();
        }).thenWaitUntil(() -> helper.assertTrue(data.tow(v.getUUID()).isEmpty(), "It is home")).thenExecute(() -> {
            helper.assertTrue(Vehicles.can(level, at, v) == WorkshopPayloads.Can.CHANGE, "On its pad: " + v.position());
            noYard(helper);
            cleanUp(helper, t);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "vehicle_refit", timeoutTicks = 100)
    public static void aParkedVehicleIsRefittedForItsNewPartsOnly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Town t = town(helper, p, true);
        BlockPos workshop = helper.absolutePos(YARD);
        yard(helper, p);
        try {
            VehicleEntity cart = onPad(helper, design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE), t);
            cart.hold().setItem(15, new ItemStack(Items.WHEAT, 9));
            VehicleDesign catapult = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT).withName("Stone thrower");
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), cart.getUUID(), catapult).isPresent(), "Refused without the new parts' materials");
            p.getInventory().add(new ItemStack(Items.OAK_LOG, 4));
            p.getInventory().add(new ItemStack(Items.REDSTONE, 8));
            p.getInventory().add(new ItemStack(Items.STRING, 6));
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), cart.getUUID(), design(VehiclePart.WAGON, VehiclePart.WHEELS)).isPresent(),
                    "A refit keeps the chassis");
            var why = Vehicles.startRefit(p, workshop, t.id(), cart.getUUID(), catapult);
            helper.assertTrue(why.isEmpty(), "Refit started: " + why.orElse(""));
            helper.assertTrue(Vehicles.count(p, "minecraft:redstone") == 0 && Vehicles.count(p, "#minecraft:logs") == 0,
                    "Only the catapult's materials were taken, the wheels and cart were already paid");
            helper.assertTrue(cart.refitting() && cart.refitTicksLeft() == VehicleRules.LIGHT_BUILD_TICKS / 2, "Half a build time: 10 seconds");
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), cart.getUUID(), catapult).isPresent(), "It is already in the shop");
            cart.finishRefit();
            helper.assertTrue(!cart.refitting() && cart.design().equals(catapult), "It is the new design");
            helper.assertTrue(cart.holdSlots() == 9 && cart.hold().getItem(15).isEmpty(), "The smaller hold lets go of what it can't keep");
            int wheat = 0;
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(cart.blockPosition()).inflate(3)))
                if (e.getItem().is(Items.WHEAT)) wheat += e.getItem().getCount();
            helper.assertTrue(wheat == 9, "The wheat is set down beside it");
            helper.assertTrue(VehicleSavedData.get(level.getServer()).fleet(t.id()).containsValue("Stone thrower"), "The fleet knows its new name");

            CompoundTag tag = new CompoundTag();
            cart.startRefit(design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE), level.getGameTime() + 500);
            cart.saveWithoutId(tag);
            VehicleEntity copy = Vehicles.VEHICLE.get().create(level);
            copy.load(tag);
            helper.assertTrue(copy.refitting() && copy.refitTo().has(VehiclePart.CARGO_CRATE), "A refit in progress survives a save");
            cart.discard();
            level.getEntitiesOfClass(ItemEntity.class, new AABB(workshop).inflate(10)).forEach(ItemEntity::discard);
        } finally {
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_armour")
    public static void platingTurnsHitsFromTheWayItFaces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VehicleDesign d = new VehicleDesign("Shield", VehiclePart.WAGON, List.of(
                new VehicleDesign.Fitted(VehiclePart.WHEELS, dev.primordia.core.civ.vehicle.Mount.UNDER),
                new VehicleDesign.Fitted(VehiclePart.IRON_PLATING, dev.primordia.core.civ.vehicle.Mount.FRONT)), VehicleLooks.DEFAULT);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(4, 1, 4)), d, null, 0);
        v.setYRot(0); // facing +z
        var arrow = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.ARROW);
        var ahead = new net.minecraft.world.damagesource.DamageSource(arrow, v.position().add(0, 1, 10));
        var beside = new net.minecraft.world.damagesource.DamageSource(arrow, v.position().add(10, 1, 0));
        helper.assertTrue(Math.abs(v.armour(ahead) - VehicleRules.IRON_ARMOUR) < 1e-6, "Front plating turns a shot from ahead: " + v.armour(ahead));
        helper.assertTrue(v.armour(beside) == 1.0, "Not one from the side");
        v.setYRot(90); // now facing -x, so the shot from +x is behind it
        helper.assertTrue(v.armour(ahead) == 1.0, "Turned away, the plating doesn't face the shooter");
        v.discard();
        helper.succeed();
    }

    /** A guard of the player's, aboard a vehicle. */
    private static dev.primordia.neoforge.entity.CreatureEntity crew(ServerLevel level, ServerPlayer p, VehicleEntity v) {
        var guard = Primordia.CREATURE.get().create(level);
        guard.moveTo(v.getX(), v.getY(), v.getZ(), 0, 0);
        level.addFreshEntity(guard);
        guard.tame(p);
        guard.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        dev.primordia.neoforge.work.Work.setJob(guard, dev.primordia.core.work.Job.GUARD);
        guard.startRiding(v, true);
        return guard;
    }

    @GameTest(template = "floor", batch = "vehicle_errand", timeoutTicks = 200)
    public static void aCrewDrivesWhereItIsShown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(1, 1, 1)), design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT), t.id(), 180);
        var guard = crew(level, p, v);
        var to = helper.absoluteVec(new net.minecraft.world.phys.Vec3(7.5, 1, 8.5));
        p.moveTo(to.x, to.y, to.z + 1, 180, 89);
        Errands.act(p, guard, "crew:show");
        helper.assertTrue(Errands.pointed(p, null), "The whistle shows the crew where");
        helper.assertTrue(!Errands.pointed(p, null), "Once");
        helper.assertTrue(Errands.forTestsAt(v).equals("move"), "It sets out: " + Errands.forTestsAt(v));
        helper.succeedWhen(() -> {
            helper.assertTrue(Errands.forTestsAt(v).equals("move there"), "It drives there: " + v.position());
            helper.assertTrue(Math.hypot(v.getX() - to.x, v.getZ() - to.z) < 6 && guard.getVehicle() == v, "And stays there with its crew");
            CompoundTag saved = v.saveWithoutId(new CompoundTag());
            VehicleEntity again = Vehicles.VEHICLE.get().create(level);
            again.load(saved);
            helper.assertTrue(Errands.forTestsAt(again).equals("move there"), "The order is saved with it");
            guard.discard();
            v.discard();
            cleanUp(helper, t);
        });
    }

    /** A companion who is no guard is chosen to drive, walks over, and takes the helm from the guard who had it while the vehicle keeps its order. */
    @GameTest(template = "floor", batch = "vehicle_driver", timeoutTicks = 500)
    public static void aCompanionIsChosenToDrive(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(2, 1, 2)), design(VehiclePart.CART, VehiclePart.WHEELS), t.id(), 0);
        var guard = crew(level, p, v);
        v.setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK, p.getUUID());
        var friend = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 6));
        friend.tame(p);
        friend.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        p.moveTo(v.getX() + 3, v.getY(), v.getZ(), 0, 0);
        Errands.act(p, guard, "crew:who");
        Errands.act(p, friend, "crew:seat:" + friend.getUUID().toString().substring(0, 13));
        helper.assertTrue(friend.getVehicle() == null && !Drivers.busy(friend), "Named, they answer first");
        Errands.act(p, friend, "crew:drive!");
        helper.assertTrue(friend.getVehicle() == null && Drivers.busy(friend) && v.getFirstPassenger() == guard, "Then they walk over");
        helper.succeedWhen(() -> {
            helper.assertTrue(v.getFirstPassenger() == friend, "They take the helm");
            double before = v.skill().turn();
            friend.bond.add(dev.primordia.core.companion.Bond.MAX);
            helper.assertTrue(v.skill().turn() >= before && v.skill().turn() == 0.1, "One as close as can be turns it a tenth quicker, not " + v.skill());
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK, "The order goes on");
            helper.assertTrue(v.getControllingPassenger() == null, "No player drives it");
            Errands.act(p, friend, "crew:down");
            helper.assertTrue(friend.getVehicle() == null && !Drivers.busy(friend), "Told to climb down they are free again");
            guard.discard();
            friend.discard();
            v.discard();
            cleanUp(helper, t);
        });
    }

    /** A floor high over the land, 34 by 30, with a wall across the middle that is open at its far end; or a basin of water with a mole. */
    private static void course(GameTestHelper helper, net.minecraft.world.level.block.state.BlockState floor, net.minecraft.world.level.block.state.BlockState wall, boolean water) {
        for (int x = -2; x < 32; x++) for (int z = -2; z < 28; z++) for (int y = 0; y <= 4; y++) {
            boolean rim = x == -2 || z == -2 || x == 31 || z == 27, mole = x >= 14 && x <= 15 && z < 17;
            var is = y == 0 ? floor : (rim && water || mole) ? wall : water && y <= 2 ? net.minecraft.world.level.block.Blocks.WATER.defaultBlockState() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            helper.getLevel().setBlock(helper.absolutePos(new BlockPos(x, 40 + y, z)), is, 2 | 16);
        }
    }

    private static void goesRound(GameTestHelper helper, VehicleDesign d, boolean water) {
        ServerLevel level = helper.getLevel();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var none = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        course(helper, stone, stone, water);
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(5, water ? 42 : 41, 5)), d, t.id(), -90);
        var guard = crew(level, p, v);
        var to = helper.absoluteVec(new net.minecraft.world.phys.Vec3(25.5, 42, 5.5));
        p.moveTo(to.x, to.y + 6, to.z, 0, 89); // it looks at where it should come to
        helper.assertTrue(Errands.forTestsTo(p, v, to.x, to.z).isEmpty(), "It sets out");
        double[] most = {0};
        helper.onEachTick(() -> most[0] = Math.max(most[0], helper.relativeVec(v.position()).z));
        helper.succeedWhen(() -> {
            var at = helper.relativeVec(v.position());
            helper.assertTrue(at.x > 20 && at.y > 40, "It gets to the other side and falls off nothing: " + at + ", as far round as " + most[0]);
            helper.assertTrue(most[0] > 16, "By going round the wall: " + most[0]);
            guard.discard();
            v.discard();
            course(helper, none, none, false);
            cleanUp(helper, t);
        });
    }

    @GameTest(template = "floor", batch = "vehicle_round", timeoutTicks = 500)
    public static void aCrewDrivesRoundAWall(GameTestHelper helper) {
        goesRound(helper, design(VehiclePart.CART, VehiclePart.WHEELS), false);
    }

    @GameTest(template = "floor", batch = "vehicle_round_water", timeoutTicks = 700)
    public static void aCrewSailsRoundAMole(GameTestHelper helper) {
        goesRound(helper, design(VehiclePart.SKIFF, VehiclePart.OARS), true);
    }

    /** A crew takes a balloon up, over a tower that stands in the way, and down again where it was sent; in the air it takes orders, and nobody climbs down. */
    @GameTest(template = "floor", batch = "vehicle_flies", timeoutTicks = 1600)
    public static void aCrewFliesABalloonOverATower(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        var none = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        java.util.function.Consumer<Boolean> build = up -> {
            for (int x = -3; x < 48; x++) for (int z = -3; z < 12; z++) for (int y = 40; y <= 50; y++) {
                boolean tower = x >= 22 && x <= 25;
                if (y == 40 || tower) level.setBlock(helper.absolutePos(new BlockPos(x, y, z)), up ? stone : none, 2 | 16);
            }
        };
        TestLight.openSky(level, helper.absolutePos(new BlockPos(-8, 50, -8)), helper.absolutePos(new BlockPos(56, 50, 16))); // under a floor left up there no crew takes off
        build.accept(true);
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(3, 41, 4)),
                VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.BALLOON.layout(VehicleLooks.DEFAULT)), t.id(), -90);
        var guard = crew(level, p, v);
        var to = helper.absoluteVec(new net.minecraft.world.phys.Vec3(42.5, 41, 4.5));
        p.moveTo(to.x, to.y + 14, to.z, 0, 89);
        helper.assertTrue(Errands.forTestsTo(p, v, to.x, to.z).isEmpty(), "It sets out");
        double[] most = {0};
        boolean[] asked = {false};
        helper.onEachTick(() -> {
            most[0] = Math.max(most[0], helper.relativeVec(v.position()).y);
            if (asked[0] || !v.aloft() || most[0] < 45) return;
            asked[0] = true;
            Errands.act(p, guard, "crew:down");
            helper.assertTrue(guard.getVehicle() == v, "Nobody climbs down in the air");
        });
        helper.succeedWhen(() -> {
            var at = helper.relativeVec(v.position());
            helper.assertTrue(!v.aloft() && at.x > 36 && at.y > 40 && Errands.forTestsAt(v).endsWith("there"), "It lands where it was sent: " + at + ", as high as " + most[0] + ", " + v.aloft() + ", " + Errands.forTestsAt(v));
            helper.assertTrue(most[0] > 51 && asked[0], "By going over the tower: " + most[0]);
            helper.assertTrue(v.getHealth() == v.getMaxHealth(), "Whole");
            guard.discard();
            v.discard();
            build.accept(false);
            cleanUp(helper, t);
        });
    }

    /** A crew runs a plane down a road until it lifts, and flies it on over the end of it. */
    @GameTest(template = "floor", batch = "vehicle_flies_plane", timeoutTicks = 700)
    public static void aCrewTakesAPlaneOffARoad(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        java.util.function.Consumer<net.minecraft.world.level.block.state.BlockState> road = is -> {
            for (int x = -3; x < 60; x++) for (int z = 0; z < 9; z++) level.setBlock(helper.absolutePos(new BlockPos(x, 60, z)), is, 2 | 16);
        };
        TestLight.openSky(level, helper.absolutePos(new BlockPos(-8, 60, -8)), helper.absolutePos(new BlockPos(90, 60, 16))); // under a floor left up there no crew takes off
        road.accept(net.minecraft.world.level.block.Blocks.DIRT_PATH.defaultBlockState());
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(2, 61, 4)),
                VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.PLANE.layout(VehicleLooks.DEFAULT)), t.id(), -90);
        var guard = crew(level, p, v);
        var to = helper.absoluteVec(new net.minecraft.world.phys.Vec3(200.5, 61, 4.5));
        helper.onEachTick(() -> p.moveTo(v.getX(), v.getY() + 8, v.getZ(), 0, 89)); // it is never out of sight
        helper.assertTrue(Errands.forTestsTo(p, v, to.x, to.z).isEmpty(), "It sets out");
        helper.succeedWhen(() -> {
            var at = helper.relativeVec(v.position());
            helper.assertTrue(v.aloft() && at.x > 75 && at.y > 66, "It is up and away: " + at + ", " + v.aloft() + ", " + v.getDeltaMovement());
            guard.discard();
            v.discard();
            road.accept(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            cleanUp(helper, t);
        });
    }

    /** One whose order is taken from it in the air comes down softly, crew and all. */
    @GameTest(template = "floor", batch = "vehicle_flies_down", timeoutTicks = 900)
    public static void aCrewWithNoOrderLandsItsBalloon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(4, 1, 4)),
                VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.BALLOON.layout(VehicleLooks.DEFAULT)), t.id(), 0);
        var guard = crew(level, p, v);
        v.setPos(v.getX(), v.getY() + 20, v.getZ());
        v.setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK, null);
        double[] fastest = {0};
        helper.onEachTick(() -> fastest[0] = Math.min(fastest[0], v.getDeltaMovement().y));
        helper.runAfterDelay(20, () -> helper.succeedWhen(() -> {
            helper.assertTrue(!v.aloft() && guard.getVehicle() == v, "It comes down with its crew: " + helper.relativeVec(v.position()));
            helper.assertTrue(fastest[0] > -0.11 && v.getHealth() == v.getMaxHealth(), "Softly: " + fastest[0]);
            guard.discard();
            v.discard();
            cleanUp(helper, t);
        }));
    }

    @GameTest(template = "floor", batch = "vehicle_errand", timeoutTicks = 4000)
    public static void aCrewIsSentToPreachOutOfSightAndComesHome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 72_000).withTrait(RivalTrait.MARTIAL); // hungry and hard, so that a crew alone wins somebody
        RivalCityData.get(p.server).put(c);
        RivalCityData.get(p.server).addToAtlas(t.id(), c.id());
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(2, 1, 4)), parts(design(VehiclePart.CART, VehiclePart.WHEELS), at("v_horn", 2, 1, 1)), t.id(), 0);
        VehicleSavedData.get(p.server).addVehicle(t.id(), v.getUUID(), "Horn");
        var guard = crew(level, p, v);
        p.moveTo(v.getX() + 2, v.getY(), v.getZ(), 0, 0);
        helper.assertTrue(Errands.send(p, v, dev.primordia.core.civ.vehicle.Errand.ATTACK_CITY, c.id(), -1).isPresent(), "A horn attacks no city");
        var no = Errands.send(p, v, dev.primordia.core.civ.vehicle.Errand.SWAY, c.id(), -1);
        helper.assertTrue(no.isEmpty() && Errands.forTestsAt(v).equals("sway"), "It sets out to preach: " + no.map(Component::getString).orElse(""));
        helper.assertTrue(VehicleSavedData.get(p.server).out().containsKey(v.getUUID()), "Where it is is saved, so that it can be loaded");
        Errands.forTestsStep(level, v, true);
        helper.assertTrue(Errands.forTestsAt(v).equals("sway there"), "Out of sight it gets there: " + Errands.forTestsAt(v));
        double edge = Math.max(Math.abs(v.getX() - c.x()), Math.abs(v.getZ() - c.z())) - RivalCityLayout.footprint(c.size());
        helper.assertTrue(edge > 0 && edge <= FleetTuning.now().reach(), "Within earshot, outside the city: " + edge);
        // The place is loaded by itself: nobody is near.
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(level.getEntity(v.getUUID()) == v && level.isPositionEntityTicking(v.blockPosition()), "It is loaded there with nobody near: " + level.getEntity(v.getUUID()) + ", " + level.isPositionEntityTicking(v.blockPosition()));
            helper.assertTrue(guard.getVehicle() == v && guard.distanceTo(v) < 6, "With its crew: " + guard.position());
            Preaching.count(p.server);
            helper.assertTrue(standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.SWAYED) > 0, "And preaches");
        }).thenExecute(() -> {
            RivalCities.setBar(p.server, c.id(), t.id(), Bar.SWAY, 99, "test");
            for (int i = 0; i < 100 && !standing(level, c, t).holds(); i++) {
                Preaching.forTestsHear(level, v);
                Preaching.count(p.server);
            }
            helper.assertTrue(standing(level, c, t).holds(), "Until the city is won");
            Errands.forTestsStep(level, v, false);
            helper.assertTrue(Errands.forTestsAt(v).equals("home"), "The city won, it goes home: " + Errands.forTestsAt(v));
            Errands.forTestsStep(level, v, true);
            BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
            helper.assertTrue(v.blockPosition().closerThan(hall, 16) && guard.getVehicle() == null, "It is home and the crew climbs down: " + v.blockPosition());
            helper.assertTrue(!VehicleSavedData.get(p.server).out().containsKey(v.getUUID()), "And no longer out");
            guard.discard();
            v.discard();
            RivalCityWorld.forget(p.server, c.id());
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** A loading post of a player's with a chest to its west. */
    private static net.minecraft.world.level.block.entity.ChestBlockEntity post(GameTestHelper helper, ServerPlayer p, BlockPos at, boolean fills, net.minecraft.world.item.Item... only) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(at);
        helper.setBlock(at.west(), net.minecraft.world.level.block.Blocks.CHEST);
        helper.setBlock(at, Vehicles.LOADING_POST.get());
        Vehicles.LOADING_POST.get().setPlacedBy(level, pos, level.getBlockState(pos), p, new ItemStack(Vehicles.LOADING_POST_ITEM.get()));
        if (fills) use(p, pos, ItemStack.EMPTY);
        for (var i : only) use(p, pos, new ItemStack(i));
        return (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(at.west());
    }

    private static void use(ServerPlayer p, BlockPos pos, ItemStack with) {
        ServerLevel level = p.serverLevel();
        var hit = new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), net.minecraft.core.Direction.UP, pos, false);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, with);
        if (with.isEmpty()) level.getBlockState(pos).useWithoutItem(level, p, hit);
        else level.getBlockState(pos).useItemOn(with, level, p, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    @GameTest(template = "floor", batch = "vehicle_posts", timeoutTicks = 400)
    public static void aLoadingPostEmptiesAndFillsAHoldByIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        yard(helper, p);
        helper.setBlock(YARD, net.minecraft.world.level.block.Blocks.AIR);
        VehicleDesign cart = VehicleDesign.starter(VehicleLooks.DEFAULT).withName("Hauler");
        VehicleEntity v = ownOnPad(helper, cart, p);
        v.hold().setItem(2, new ItemStack(Items.WHEAT, 40));
        v.hold().setItem(5, new ItemStack(Items.APPLE, 7));
        BlockPos at = YARD.offset(-4, 0, -6);
        var theirs = post(helper, q, YARD.offset(4, 0, -6), false);
        var box = post(helper, p, at, false, Items.WHEAT);
        helper.assertTrue(dev.primordia.neoforge.civ.vehicle.LoadingPosts.forTestsAt(level, helper.absolutePos(at)).equals("empties wheat"), "It is told what to move");
        var data = VehicleSavedData.get(p.server);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(box.countItem(Items.WHEAT) == 40, "The wheat goes into the chest")).thenIdle(40).thenExecute(() -> {
            helper.assertTrue(v.hold().countItem(Items.APPLE) == 7 && box.countItem(Items.APPLE) == 0, "The apples stay aboard");
            helper.assertTrue(theirs.isEmpty(), "A stranger's post gets nothing");
            var file = data.save(new CompoundTag(), level.registryAccess());
            helper.assertTrue(VehicleSavedData.load(file, level.registryAccess()).save(new CompoundTag(), level.registryAccess()).get("Posts").equals(file.get("Posts")) && file.get("Posts").toString().contains("minecraft:wheat"), "Posts are kept through a restart");
            use(p, helper.absolutePos(at), ItemStack.EMPTY);
        }).thenWaitUntil(() -> helper.assertTrue(v.hold().countItem(Items.WHEAT) == 40 && box.isEmpty(), "Turned round, it fills the hold")).thenExecute(() -> {
            helper.setBlock(at, net.minecraft.world.level.block.Blocks.AIR);
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.LoadingPosts.forTestsAt(level, helper.absolutePos(at)).isEmpty(), "Broken, it is forgotten");
            theirs.clearContent();
            noYard(helper);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "vehicle_loop", timeoutTicks = 1200)
    public static void aCrewRunsBetweenTwoLoadingPosts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        yard(helper, p);
        helper.setBlock(YARD, net.minecraft.world.level.block.Blocks.AIR);
        Town t = town(helper, p, true);
        VehicleEntity v = onPad(helper, VehicleDesign.starter(VehicleLooks.DEFAULT).withName("Hauler"), t);
        var guard = crew(level, p, v);
        BlockPos a = YARD.offset(-4, 0, 0), b = YARD.offset(0, 0, -30);
        for (BlockPos x : BlockPos.betweenClosed(b.offset(-7, -1, -7), b.offset(7, -1, 7))) helper.setBlock(x, net.minecraft.world.level.block.Blocks.STONE);
        var from = post(helper, p, a, true, Items.WHEAT);
        var to = post(helper, p, b, false);
        for (int i = 0; i < 20; i++) from.setItem(i, new ItemStack(Items.WHEAT, 64));
        from.setItem(22, new ItemStack(Items.APPLE, 3));
        Errands.act(p, guard, "crew:loop");
        helper.assertTrue(Errands.forTestsBetween(p, v, helper.absolutePos(b), helper.absolutePos(a)).isPresent(), "Not the wrong way round");
        var no = Errands.forTestsBetween(p, v, helper.absolutePos(a), helper.absolutePos(b));
        helper.assertTrue(no.isEmpty() && Errands.forTestsAt(v).startsWith("loop"), "It sets out: " + no.map(Component::getString).orElse(""));
        int[] full = {v.holdSlots() * 64};
        helper.startSequence().thenWaitUntil(() -> {
            hurry(level, v);
            helper.assertTrue(v.hold().countItem(Items.WHEAT) == full[0], "It is loaded: " + v.hold().countItem(Items.WHEAT) + " " + Errands.forTestsAt(v) + v.position());
        }).thenWaitUntil(() -> {
            hurry(level, v);
            helper.assertTrue(to.countItem(Items.WHEAT) == full[0], "And unloaded by the other: " + to.countItem(Items.WHEAT) + " " + Errands.forTestsAt(v) + v.position());
        }).thenExecute(() -> {
            CompoundTag saved = v.saveWithoutId(new CompoundTag());
            VehicleEntity again = Vehicles.VEHICLE.get().create(level);
            again.load(saved);
            CompoundTag twice = again.saveWithoutId(new CompoundTag());
            helper.assertTrue(saved.get("Trip").equals(twice.get("Trip")) && saved.getCompound("Trip").contains("Empties"), "The order is saved with it");
        }).thenWaitUntil(() -> {
            hurry(level, v);
            helper.assertTrue(v.hold().countItem(Items.WHEAT) == 20 * 64 - full[0] && v.hold().countItem(Items.APPLE) == 0, "It goes back for the rest");
        }).thenExecute(() -> {
            helper.setBlock(b, net.minecraft.world.level.block.Blocks.AIR);
            Errands.forTestsStep(level, v, false);
            helper.assertTrue(!Errands.forTestsAt(v).startsWith("loop"), "With a post gone it stops: " + Errands.forTestsAt(v));
            from.clearContent();
            to.clearContent();
            guard.discard();
            noYard(helper);
            for (BlockPos x : BlockPos.betweenClosed(b.offset(-7, -1, -7), b.offset(7, 0, 7))) helper.setBlock(x, net.minecraft.world.level.block.Blocks.AIR);
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** Takes a vehicle the rest of its way, if it is on one. */
    private static void hurry(ServerLevel level, VehicleEntity v) {
        if (!Errands.forTestsAt(v).endsWith("there")) Errands.forTestsStep(level, v, true);
    }

    /** Takes a vehicle out of sight the rest of its way, unless it was near enough to be there at once and is going home already. */
    private static void arrive(ServerLevel level, VehicleEntity v) {
        if (!Errands.forTestsAt(v).equals("home")) Errands.forTestsStep(level, v, true);
    }

    @GameTest(template = "floor", batch = "vehicle_errand")
    public static void aTraderOpensARouteSellsItsCratesAndTakesAGift(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 15000);
        var server = p.server;
        RivalCityData.get(server).addToAtlas(t.id(), c.id());
        var trade = dev.primordia.core.civ.vehicle.Errand.TRADE;
        var gift = dev.primordia.core.civ.vehicle.Errand.GIFT;
        try {
            VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(2, 1, 4)), design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE), t.id(), 0);
            var guard = crew(level, p, v);
            p.moveTo(v.getX() + 2, v.getY(), v.getZ(), 0, 0);
            helper.assertTrue(Errands.send(p, v, trade, c.id(), -1).isPresent(), "No trade without a route");
            RivalCities.addRelation(server, c.id(), t.id(), 60, "test");
            var no = Errands.send(p, v, dev.primordia.core.civ.vehicle.Errand.ROUTE, c.id(), -1);
            helper.assertTrue(no.isEmpty(), "Sent to open one: " + no.map(Component::getString).orElse(""));
            arrive(level, v);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.TradeRoutes.isOpen(server, c.id(), t.id()) && Errands.forTestsAt(v).equals("home"), "The route is open and it goes home");

            helper.assertTrue(Errands.send(p, v, trade, c.id(), -1).isPresent(), "Nothing to sell with an empty hold");
            v.hold().setItem(0, new ItemStack(Items.SAND, dev.primordia.core.civ.rival.TradeRoute.CRATE));
            helper.assertTrue(Errands.send(p, v, trade, c.id(), -1).isEmpty(), "A crate aboard, it goes");
            arrive(level, v);
            helper.assertTrue(v.hold().getItem(0).isEmpty() && standing(level, c, t).bar(Bar.TRADE) > 0, "Sold: the Trade bar rises and the hold is empty: " + v.hold().getItem(0) + ", " + standing(level, c, t).bar(Bar.TRADE) + ", " + Errands.forTestsAt(v));

            dev.primordia.neoforge.money.Money.earn(p, 100000, "test");
            int purse = dev.primordia.neoforge.money.Money.balance(p), sum = dev.primordia.core.civ.rival.CityDealings.gifts().get(0);
            int before = RivalCities.relation(server, c, t);
            no = Errands.send(p, v, gift, c.id(), 0);
            helper.assertTrue(no.isEmpty() && dev.primordia.neoforge.money.Money.balance(p) == purse - sum, "The gift is paid for as it sets out: " + no.map(Component::getString).orElse("") + ", " + purse + " to " + dev.primordia.neoforge.money.Money.balance(p));
            helper.assertTrue(RivalCities.relation(server, c, t) == before || Errands.forTestsAt(v).equals("home"), "And not given before it is there");
            arrive(level, v);
            int after = RivalCities.relation(server, c, t);
            helper.assertTrue(after > before, "Given there: " + before + " to " + after);
            helper.assertTrue(Errands.send(p, v, gift, c.id(), 0).isPresent(), "One a day");

            RivalCities.putProgress(server, c.id(), t.id(), dev.primordia.core.civ.rival.CityDealings.ROUTE, dev.primordia.core.civ.rival.CityDealings.GIFT_DAY, 0);
            int fund = dev.primordia.neoforge.money.Money.fund(server, t.id());
            v.teleportTo(v.getX(), v.getY(), v.getZ() - 60); // somewhere it has a way to go from
            helper.assertTrue(Errands.send(p, v, gift, c.id(), 0).isEmpty() && Errands.forTestsAt(v).equals("gift"), "Sent with another");
            Errands.act(p, guard, "crew:follow");
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(server, t.id()) == fund + sum, "Called back, the gift goes to the town's fund, once");
            helper.assertTrue(RivalCities.relation(server, c, t) == after, "And not to the city");
            guard.discard();
            v.discard();
        } finally {
            RivalCityWorld.forget(server, c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_crew", timeoutTicks = 240)
    public static void guardsCrewAVehicleAndFollowTheWhistle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(5.5, 1, 6.5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(1, 1, 1)), design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT), null, 180);
        v.setYRot(180); // facing away from the player
        var guard = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 1));
        guard.tame(p);
        guard.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        dev.primordia.neoforge.work.Work.setJob(guard, dev.primordia.core.work.Job.GUARD);
        var idle = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 1));
        idle.tame(p);
        idle.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));

        Vehicles.whistleCrew(p, v);
        helper.assertTrue(v.getPassengers().isEmpty(), "First whistle: it asks who drives");
        Errands.act(p, guard, "crew:guards");
        helper.assertTrue(guard.getVehicle() == null && Drivers.busy(guard) && !Drivers.busy(idle), "Only the guard is called, and walks over");
        helper.runAfterDelay(140, () -> {
            // It turned round from facing away and drove up to you, stopping at the follow gap.
            double gap = Math.hypot(p.getX() - v.getX(), p.getZ() - v.getZ());
            helper.assertTrue(gap <= dev.primordia.core.civ.vehicle.CrewOrders.FOLLOW_GAP + 0.5, "The crew drove it up to you: " + gap + " blocks away");
            helper.assertTrue(Math.abs(dev.primordia.core.civ.vehicle.CrewOrders.wrap(v.getYRot() - 180)) > 45, "It turned round");
            helper.assertTrue(guard.getVehicle() == v && idle.getVehicle() == null, "The guard is aboard");
            Vehicles.whistleCrew(p, v);
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.FOLLOW && guard.getVehicle() == v, "Second whistle: it asks what to do, and nothing changes yet");
            Errands.act(p, guard, "crew:park");
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK && guard.getVehicle() == v, "Told to park and work it");
            Errands.act(p, guard, "crew:down");
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && guard.getVehicle() == null, "Told to climb down");
            v.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "vehicle_stone", timeoutTicks = 80)
    public static void aCatapultStoneFliesAndLands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RivalCity c = townCity(helper, 8000);
        int r = RivalCityLayout.wallRing(CitySize.TOWN);
        level.getChunk(c.x() >> 4, (c.z() - r - 16) >> 4);
        VehicleEntity cat = Vehicles.spawn(level, new BlockPos(c.x(), c.y(), c.z() - r - 12), design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT), null, 0);
        cat.moveTo(c.x() + 0.5, c.y(), c.z() - r - 12, 0, 0);
        helper.assertTrue(Vehicles.throwCatapult(level, cat), "It throws");
        // Looked up through the flights: the test city's chunk is loaded but not ticking, so a level search can't see it.
        var stones = Vehicles.stonesInFlight().stream().filter(e -> e.level() == level && e.distanceToSqr(cat) < 16).toList();
        helper.assertTrue(stones.size() == 1 && stones.get(0).getTags().contains("primordia_catapult_stone"), "A stone is in the air");
        var stone = stones.get(0);
        net.minecraft.world.phys.Vec3 start = stone.position();
        helper.runAfterDelay(6, () -> helper.assertTrue(stone.position().distanceTo(start) > 2, "It flies toward the wall"));
        helper.runAfterDelay(Vehicles.STONE_FLIGHT_TICKS + 4, () -> {
            helper.assertTrue(stone.isRemoved(), "It is gone once it lands");
            cat.discard();
            RivalCityWorld.forget(level.getServer(), c.id());
            helper.succeed();
        });
    }

    // ---- vehicles built from parts ----------------------------------------------------------------------------------

    /** An old design made over into parts, with more on it. */
    private static VehicleDesign parts(VehicleDesign from, dev.primordia.core.voyage.ship.ShipLayout.Placed... more) {
        var l = from.layout();
        for (var p : more) l = l.place(p);
        return VehicleDesign.framed(l);
    }

    private static dev.primordia.core.voyage.ship.ShipLayout.Placed at(String id, int x, int y, int z) {
        return new dev.primordia.core.voyage.ship.ShipLayout.Placed(id, x, y, z);
    }

    @GameTest(template = "floor", batch = "vehicle_parts_build", timeoutTicks = 200)
    public static void aVehicleOfPartsIsBuiltSavedAndSeated(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), friend = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        Town t = town(helper, p, true);
        try {
            VehicleDesign cart = parts(design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE)).withName("Hauler");
            VehicleRules.cost(cart).forEach((k, n) -> p.getInventory().add(new ItemStack(Vehicles.representative(k), n)));
            // Two members press Build at once: the first pays, the second is told.
            Vehicles.action(p, be.getBlockPos(), WorkshopPayloads.Action.BUILD, cart.encode(), null);
            helper.assertTrue(be.building().filter(cart::equals).isPresent() && Vehicles.count(p, "#minecraft:planks") == 0, "Built from its code, and paid for");
            helper.assertTrue(Vehicles.startBuild(friend, be, t.id(), cart).isPresent(), "One build at a time");
            VehicleSavedData data = VehicleSavedData.get(level.getServer());
            helper.assertTrue(data.garage(p.getUUID()).size() == 1 && data.garage(p.getUUID()).get(0).design().get().equals(cart) && data.shelf(t.id()).isEmpty(), "It is in their own garage");
            var saved = be.saveWithoutMetadata(level.registryAccess());
            be.loadWithComponents(saved, level.registryAccess());
            helper.assertTrue(be.building().filter(cart::equals).isPresent(), "The build is saved");

            var crowded = cart.layout();
            for (int i = 0; crowded.modules().size() < 41; i++) if (crowded.at(i % 5, i / 35, i / 5 % 7).isEmpty()) crowded = crowded.place(at("v_beam", i % 5, i / 35, i / 5 % 7));
            Vehicles.action(p, be.getBlockPos(), WorkshopPayloads.Action.SAVE, VehicleDesign.framed(crowded.withName("Crowded")).encode(), null);
            helper.assertTrue(data.garage(p.getUUID()).size() == 1, "41 parts are refused by the server");

            VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(1, 1, 1)), cart, t.id(), 0);
            helper.assertTrue(v.getMaxHealth() == 20 && v.holdSlots() == 18 && v.getBbWidth() == 1.4f, "Its numbers and its box come from its parts");
            v.hold().setItem(3, new ItemStack(Items.WHEAT, 40));
            CompoundTag tag = new CompoundTag();
            v.saveWithoutId(tag);
            VehicleEntity copy = Vehicles.VEHICLE.get().create(level);
            copy.load(tag);
            helper.assertTrue(copy.design().equals(cart) && copy.hold().getItem(3).getCount() == 40 && copy.getBbWidth() == 1.4f, "Parts and hold survive a save");
            p.startRiding(v, true);
            friend.startRiding(v, true);
            v.positionRider(p);
            v.positionRider(friend);
            double apart = Math.abs(p.getX() - friend.getX());
            helper.assertTrue(p.getVehicle() == v && friend.getVehicle() == v && apart > 0.6 && apart < 0.85 && p.getY() > v.getY() + 0.5, "Two sit side by side on the bench, " + apart);
            p.stopRiding();
            friend.stopRiding();
            v.discard();
        } finally {
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** The garage and the town's shelf, as the Workshop's screen asks for them. */
    @GameTest(template = "floor", batch = "vehicle_garage")
    public static void savedDesignsGoOnlyWhenToldTo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(YARD);
        yard(helper, p);
        Town t = town(helper, p, true);
        try {
            var data = VehicleSavedData.get(level.getServer());
            VehicleDesign cart = parts(design(VehiclePart.CART, VehiclePart.WHEELS)).withName("Cart"), other = parts(design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE)).withName("Cart");
            Vehicles.action(p, at, WorkshopPayloads.Action.SAVE, cart.encode(), null);
            Vehicles.action(p, at, WorkshopPayloads.Action.SAVE, other.encode(), null);
            var garage = data.garage(p.getUUID());
            helper.assertTrue(garage.size() == 2 && garage.get(0).name().equals("Cart 2") && garage.get(1).design().get().equals(cart), "Saved twice under one name, both stay: " + garage);
            Vehicles.action(p, at, WorkshopPayloads.Action.REPLACE, other.withName("Van").encode(), garage.get(1).id());
            helper.assertTrue(data.garage(p.getUUID()).size() == 2 && data.garage(p.getUUID()).get(0).id().equals(garage.get(1).id()) && data.garage(p.getUUID()).get(0).name().equals("Van"), "Replaced only when asked to");
            for (int i = 0; data.garage(p.getUUID()).size() < VehicleRules.GARAGE_SIZE; i++) data.keep(p.getUUID(), VehicleSavedData.entry(cart.withName("Filler " + i), "", null, 0));
            var full = data.garage(p.getUUID());
            Vehicles.action(p, at, WorkshopPayloads.Action.SAVE, cart.withName("One more").encode(), null);
            helper.assertTrue(data.garage(p.getUUID()).equals(full), "A full garage takes no more and drops nothing");
            Vehicles.action(p, at, WorkshopPayloads.Action.SWAP, cart.withName("One more").encode(), garage.get(0).id());
            helper.assertTrue(data.garage(p.getUUID()).size() == VehicleRules.GARAGE_SIZE && data.garage(p.getUUID()).get(0).name().equals("One more") && data.garage(p.getUUID()).stream().noneMatch(e -> e.id().equals(garage.get(0).id())), "The one that was picked made room");
            Vehicles.action(p, at, WorkshopPayloads.Action.DELETE, "", garage.get(1).id());
            helper.assertTrue(data.garage(p.getUUID()).size() == VehicleRules.GARAGE_SIZE - 1, "Deleted");

            Vehicles.action(p, at, WorkshopPayloads.Action.SHARE, cart.encode(), null);
            UUID shared = data.shelf(t.id()).get(0).id();
            Vehicles.action(p, at, WorkshopPayloads.Action.LOCK, "", shared);
            Vehicles.action(p, at, WorkshopPayloads.Action.DELETE, "", shared);
            Vehicles.action(p, at, WorkshopPayloads.Action.REPLACE, other.encode(), shared);
            helper.assertTrue(data.shelf(t.id()).size() == 1 && data.shelf(t.id()).get(0).design().get().equals(cart), "A locked one on the shelf is neither deleted nor changed");
            Vehicles.action(stranger, at, WorkshopPayloads.Action.LOCK, "", shared);
            helper.assertTrue(data.shelf(t.id()).get(0).locked(), "Nor unlocked by someone from elsewhere");
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            var open = Vehicles.view(p, at);
            WorkshopPayloads.Open.STREAM_CODEC.encode(buf, open);
            helper.assertTrue(WorkshopPayloads.Open.STREAM_CODEC.decode(buf).equals(open) && open.garage().size() == VehicleRules.GARAGE_SIZE - 1 && open.shelf().get(0).locked() && !open.shelf().get(0).mine() && open.leads(), "The screen is told of them");
            Vehicles.action(p, at, WorkshopPayloads.Action.LOCK, "", shared);
            Vehicles.action(p, at, WorkshopPayloads.Action.DELETE, "", shared);
            helper.assertTrue(data.shelf(t.id()).isEmpty(), "Unlocked, it is deleted");
        } finally {
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** One player at a time changes a vehicle at a pad, and others are told who it is. */
    @GameTest(template = "floor", batch = "vehicle_bench")
    public static void onePlayerAtATimeWorksAtAPad(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), mate = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(YARD);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        mate.teleportTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        Town t = town(helper, p, true);
        try {
            dev.primordia.neoforge.team.Teams.offer(p, mate);
            dev.primordia.neoforge.team.Teams.offer(mate, p);
            String cart = parts(design(VehiclePart.CART, VehiclePart.WHEELS)).encode();
            Vehicles.action(p, at, WorkshopPayloads.Action.EDIT, cart, null);
            helper.assertTrue(Vehicles.view(p, at).pad().worker().isEmpty() && Vehicles.view(mate, at).pad().worker().equals(p.getGameProfile().getName()), "The other one is told who works there");
            Vehicles.action(mate, at, WorkshopPayloads.Action.EDIT, cart, null);
            Vehicles.action(mate, at, WorkshopPayloads.Action.BUILD, cart, null);
            helper.assertTrue(be.building().isEmpty() && !Vehicles.view(mate, at).pad().worker().isEmpty(), "Who comes second neither takes the pad nor builds on it");
            Vehicles.action(mate, at, WorkshopPayloads.Action.LEAVE, "", null);
            helper.assertTrue(!Vehicles.view(mate, at).pad().worker().isEmpty(), "Nor sends the first one away");
            Vehicles.action(p, at, WorkshopPayloads.Action.LEAVE, "", null);
            helper.assertTrue(Vehicles.view(mate, at).pad().worker().isEmpty(), "It is free once the first has left");
            Vehicles.action(mate, at, WorkshopPayloads.Action.EDIT, cart, null);
            helper.assertTrue(!Vehicles.view(p, at).pad().worker().isEmpty(), "And then the other's");
            Vehicles.action(mate, at, WorkshopPayloads.Action.LEAVE, "", null);
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            var bench = new WorkshopPayloads.Bench(at, "Someone", cart);
            WorkshopPayloads.Bench.STREAM_CODEC.encode(buf, bench);
            helper.assertTrue(WorkshopPayloads.Bench.STREAM_CODEC.decode(buf).equals(bench), "The message reads back");
        } finally {
            dev.primordia.neoforge.team.Teams.leave(p);
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A wreck is remembered with its design, and built again from there. */
    @GameTest(template = "floor", batch = "vehicle_lost", timeoutTicks = 200)
    public static void aLostVehicleIsBuiltAgain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(YARD);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        Town t = town(helper, p, true);
        var data = VehicleSavedData.get(server);
        VehicleDesign cart = parts(design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE)).withName("Hauler");
        for (int i = 0; i < 2; i++) VehicleRules.cost(cart).forEach((k, n) -> p.getInventory().add(new ItemStack(Vehicles.representative(k), n)));
        Vehicles.action(p, at, WorkshopPayloads.Action.BUILD, cart.encode(), null);
        be.finishNow(level.getGameTime());
        UUID design = data.garage(p.getUUID()).get(0).id();
        UUID[] first = {null};
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(data.fleet(t.id()).size() == 1, "The first is built")).thenExecute(() -> {
            first[0] = data.fleet(t.id()).keySet().iterator().next();
            helper.assertTrue(data.designOf(t.id(), first[0]).equals(java.util.Optional.of(design)) && data.built(t.id()).equals(java.util.Map.of(design, 1)), "It knows its design");
            VehicleEntity v = (VehicleEntity) level.getEntity(first[0]);
            v.hold().setItem(0, new ItemStack(Items.WHEAT, 40));
            v.hurt(level.damageSources().genericKill(), 1000);
            var lost = data.lost(t.id());
            helper.assertTrue(lost.size() == 1 && lost.get(0).id().equals(first[0]) && lost.get(0).name().equals("Hauler") && lost.get(0).design().equals(java.util.Optional.of(design))
                    && lost.get(0).cargo().equals(List.of("40 Wheat")) && lost.get(0).how().contains("Hauler"), "It is remembered: " + lost);
            helper.assertTrue(data.garage(p.getUUID()).size() == 1, "Its design is still in the garage");
        }).thenWaitUntil(() -> helper.assertTrue(data.fleet(t.id()).isEmpty(), "It is no longer in the fleet")).thenExecute(() -> {
            var lost = data.lost(t.id());
            // Even with the design deleted.
            Vehicles.action(p, at, WorkshopPayloads.Action.DELETE, "", design);
            var file = data.save(new CompoundTag(), level.registryAccess());
            helper.assertTrue(VehicleSavedData.load(file, level.registryAccess()).lost(t.id()).equals(lost), "And after a restart");
            Vehicles.action(p, at, WorkshopPayloads.Action.BUILD, Vehicles.view(p, at).lost().get(0).code(), first[0]);
            helper.assertTrue(be.building().isPresent() && Vehicles.count(p, "#minecraft:planks") == 0, "Paid for in full");
            be.loadWithComponents(be.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            be.finishNow(level.getGameTime());
        }).thenWaitUntil(() -> helper.assertTrue(data.fleet(t.id()).size() == 1, "Built again")).thenExecute(() -> {
            UUID now = data.fleet(t.id()).keySet().iterator().next();
            VehicleEntity v = (VehicleEntity) level.getEntity(now);
            helper.assertTrue(v.design().equals(cart) && v.plate().rebuilt() == 1 && data.lost(t.id()).isEmpty(), "With its name and its record, and no longer lost");
            for (int i = 0; i < 25; i++) data.lose(t.id(), new dev.primordia.neoforge.civ.vehicle.LostVehicle(new UUID(0, i), java.util.Optional.empty(), cart.encode(), v.plate(), net.minecraft.core.GlobalPos.of(level.dimension(), at), "", i, List.of()));
            helper.assertTrue(data.lost(t.id()).size() == 20 && data.lost(t.id()).get(0).day() == 24, "The oldest are forgotten first");
            Vehicles.action(p, at, WorkshopPayloads.Action.FORGET, "", new UUID(0, 24));
            helper.assertTrue(data.lost(t.id()).size() == 19 && data.lost(t.id()).get(0).day() == 23, "And one the player is done with");
            v.discard();
            noYard(helper);
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** How many of an item there are in some stacks. */
    private static int count(List<ItemStack> all, net.minecraft.world.item.Item of) {
        return all.stream().filter(s -> s.is(of)).mapToInt(ItemStack::getCount).sum();
    }

    @GameTest(template = "floor", batch = "vehicle_build", timeoutTicks = 200)
    public static void aTownsWreckKeepsItsCargoUntilItIsBroughtHome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        q.setGameMode(GameType.SURVIVAL);
        yard(helper, p);
        Town t = town(helper, p, true);
        var data = VehicleSavedData.get(server);
        VehicleDesign cart = parts(design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE)).withName("Hauler");
        VehicleEntity v = onPad(helper, cart, t);
        v.setHome(helper.absolutePos(YARD));
        v.hold().setItem(4, new ItemStack(Items.WHEAT, 40));
        AABB here = new AABB(helper.absolutePos(YARD.north(6))).inflate(8);
        v.hurt(level.damageSources().genericKill(), 1000);
        List<ItemStack> held = Wrecks.forTestsHeld(server, t.id());
        int planks = VehicleRules.wreck(cart).get("#minecraft:planks");
        helper.assertTrue(count(held, Items.WHEAT) == 40 && count(held, Items.OAK_PLANKS) == planks, "All its cargo and half its parts: " + held);
        helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, here).isEmpty(), "Nothing on the ground");
        var file = data.save(new CompoundTag(), level.registryAccess());
        var again = VehicleSavedData.load(file, level.registryAccess());
        java.util.function.Function<CompoundTag, List<net.minecraft.nbt.Tag>> kept = f -> f.getList("Towns", 10).stream().filter(x -> ((CompoundTag) x).getUUID("Town").equals(t.id())).map(x -> ((CompoundTag) x).get("Wrecks")).toList();
        helper.assertTrue(kept.apply(file).equals(kept.apply(again.save(new CompoundTag(), level.registryAccess()))) && kept.apply(file).get(0).toString().contains("minecraft:wheat"), "The same after a restart");
        helper.assertTrue(Vehicles.view(p, helper.absolutePos(YARD)).lost().get(0).wreck() == 7, "The Yard says how long it stays");
        WreckEntity[] husk = {null};
        helper.startSequence().thenWaitUntil(() -> {
            var seen = level.getEntitiesOfClass(WreckEntity.class, here);
            helper.assertTrue(seen.size() == 1, "One husk: " + seen.size());
            husk[0] = seen.get(0);
        }).thenExecute(() -> {
            helper.assertTrue(!husk[0].hurt(level.damageSources().playerAttack(q), 100) && husk[0].shown().isPresent(), "Nobody breaks it");
            q.moveTo(husk[0].position());
            husk[0].interact(q, net.minecraft.world.InteractionHand.MAIN_HAND);
            helper.assertTrue(q.containerMenu == q.inventoryMenu, "Not a stranger's to open");
            p.moveTo(husk[0].position());
            p.getInventory().clearContent();
            p.getInventory().setItem(9, new ItemStack(Items.WHEAT, 5));
            husk[0].interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
            var menu = p.containerMenu;
            helper.assertTrue(menu != p.inventoryMenu && menu.getSlot(0).getItem().is(Items.WHEAT) && !menu.getSlot(0).mayPlace(new ItemStack(Items.WHEAT)), "Its owners open it, with nothing to be put in");
            menu.quickMoveStack(p, 54);
            helper.assertTrue(count(Wrecks.forTestsHeld(server, t.id()), Items.WHEAT) == 40, "Nor by a quick move");
            data.setDirty(false);
            menu.quickMoveStack(p, 0);
            helper.assertTrue(count(Wrecks.forTestsHeld(server, t.id()), Items.WHEAT) == 0 && p.getInventory().countItem(Items.WHEAT) == 45 && data.isDirty(), "The cargo is taken out, and that is saved");
            p.closeContainer();
            husk[0].discard(); // as when its chunk is unloaded
            Wrecks.forTestsLook(server);
        }).thenWaitUntil(() -> helper.assertTrue(level.getEntitiesOfClass(WreckEntity.class, here).stream().anyMatch(e -> e != husk[0]), "It is there again")).thenExecute(() -> {
            helper.assertTrue(count(Wrecks.forTestsHeld(server, t.id()), Items.OAK_PLANKS) == planks, "With what was left in it");
            BlockPos chest = YARD.offset(-5, 0, -3);
            helper.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST);
            Wrecks.forTestsExpire(server, t.id());
            var box = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(chest);
            helper.assertTrue(box.countItem(Items.OAK_PLANKS) == planks && Wrecks.forTestsHeld(server, t.id()).isEmpty(), "When its time is up it is in the chest by the pad");
            box.clearContent();
            helper.setBlock(chest, net.minecraft.world.level.block.Blocks.AIR);
            // With no chest it lies by the pad for as long as it takes.
            VehicleEntity w = onPad(helper, cart, t);
            w.setHome(helper.absolutePos(YARD));
            w.hurt(level.damageSources().genericKill(), 1000);
            Wrecks.forTestsExpire(server, t.id());
        }).thenWaitUntil(() -> {
            var on = level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(YARD)).inflate(4));
            helper.assertTrue(on.stream().anyMatch(e -> e.getItem().is(Items.OAK_PLANKS)) && on.stream().allMatch(e -> e.getAge() == -32768), "By the pad, to stay");
            helper.assertTrue(level.getEntitiesOfClass(WreckEntity.class, here).isEmpty(), "No husk is left");
        }).thenExecute(() -> {
            VehicleEntity w = onPad(helper, cart, t);
            w.hold().setItem(0, new ItemStack(Items.WHEAT, 3));
            w.hurt(level.damageSources().genericKill(), 1000);
            p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(YARD.getX() + 0.5, YARD.getY(), YARD.getZ() - 5)));
            WreckEntity last = level.getEntitiesOfClass(WreckEntity.class, here).get(0);
            last.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
            var menu = p.containerMenu;
            helper.assertTrue(menu != p.inventoryMenu && menu.stillValid(p), "Open while they are of the town");
            TownSavedData.get(server).remove(t.id());
            helper.assertTrue(!menu.stillValid(p), "And shut once they aren't");
            Wrecks.forTestsLook(server);
            helper.assertTrue(Wrecks.forTestsHeld(server, t.id()).isEmpty(), "With the town gone its wreck falls apart");
        }).thenWaitUntil(() -> helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, here).stream().anyMatch(e -> e.getItem().is(Items.WHEAT)), "And its things lie there for anyone")).thenExecute(() -> {
            noYard(helper);
            cleanUp(helper, t);
        }).thenSucceed();
    }

    /** A Field Workshop with a clear pad to its north, and the player by it. */
    private static VehicleWorkshopBlockEntity field(GameTestHelper helper, ServerPlayer p) {
        yard(helper, p);
        helper.setBlock(YARD, Vehicles.FIELD_WORKSHOP.get().defaultBlockState());
        return (VehicleWorkshopBlockEntity) helper.getBlockEntity(YARD);
    }

    /** A player's own vehicle in the middle of the pad. */
    private static VehicleEntity ownOnPad(GameTestHelper helper, VehicleDesign d, ServerPlayer p) {
        VehicleEntity v = Vehicles.spawn(helper.getLevel(), helper.absolutePos(YARD.north(6)), d, null, 180);
        v.setOwner(p.getUUID());
        v.setHome(helper.absolutePos(YARD));
        VehicleSavedData data = VehicleSavedData.get(helper.getLevel().getServer());
        data.keepsOwn(p.getUUID());
        data.addVehicle(p.getUUID(), v.getUUID(), d.name());
        return v;
    }

    @GameTest(template = "floor", batch = "vehicle_own", timeoutTicks = 200)
    public static void aFieldWorkshopBuildsAPlayersOwn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        var server = p.server;
        BlockPos at = helper.absolutePos(YARD);
        VehicleWorkshopBlockEntity be = field(helper, p);
        VehicleDesign cart = VehicleDesign.starter(VehicleLooks.DEFAULT).withName("Rover");
        p.getInventory().add(new ItemStack(Items.OAK_PLANKS, 64));
        p.getInventory().add(new ItemStack(Items.STICK, 64));
        p.getInventory().add(new ItemStack(Items.CHEST, 8));
        p.getInventory().add(new ItemStack(Items.IRON_INGOT, 64));
        Vehicles.action(p, at, WorkshopPayloads.Action.BUILD, cart.encode(), null);
        helper.assertTrue(be.building().isEmpty(), "Not before the Civilization stage");
        dev.primordia.neoforge.stage.Stages.markCompleted(p, dev.primordia.core.stage.Stage.CIVILIZATION);
        VehicleDesign ram = parts(design(VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM));
        helper.assertTrue(VehicleRules.armed(ram) && Vehicles.startBuild(p, be, p.getUUID(), ram).isPresent() && be.building().isEmpty(), "No weapons on one's own");
        Vehicles.action(p, at, WorkshopPayloads.Action.BUILD, cart.encode(), null);
        helper.assertTrue(be.building().isPresent(), "With no town: " + Vehicles.view(p, at).pad());
        helper.assertTrue(Vehicles.view(p, at).own() && Vehicles.view(p, at).fleet().vehicles() == 1, "One under way counts");
        be.finishNow(helper.getLevel().getGameTime());
        AABB pad = new AABB(at.north(6)).inflate(0.2);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(helper.getLevel().getEntitiesOfClass(VehicleEntity.class, pad).size() == 1, "It stands on the pad")).thenExecute(() -> {
            VehicleEntity v = helper.getLevel().getEntitiesOfClass(VehicleEntity.class, pad).get(0);
            var data = VehicleSavedData.get(server);
            helper.assertTrue(v.town() == null && p.getUUID().equals(v.owner()) && data.own(p.getUUID()) && data.fleet(p.getUUID()).size() == 1, "The player's own");
            CompoundTag tag = new CompoundTag();
            v.saveWithoutId(tag);
            VehicleEntity copy = Vehicles.VEHICLE.get().create(helper.getLevel());
            copy.load(tag);
            helper.assertTrue(p.getUUID().equals(copy.owner()) && copy.town() == null, "After a restart too");
            var again = VehicleSavedData.load(data.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
            helper.assertTrue(again.own(p.getUUID()) && again.fleet(p.getUUID()).size() == 1, "And in the list");
            helper.assertTrue(Vehicles.startRefit(p, at, p.getUUID(), v.getUUID(), ram).isPresent() && !v.refitting(), "Nor weapons by a change");
            v.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(YARD.getX() + 0.5, YARD.getY(), YARD.getZ() - 30)));
            ownOnPad(helper, cart, p).moveTo(v.position());
            var why = Vehicles.startBuild(p, be, p.getUUID(), cart);
            helper.assertTrue(why.isPresent() && why.get().equals(Component.translatable("primordia.msg.civ.vehicles.own.limit", 2, 2).getString()), "No third: " + why);
            Town t = town(helper, p, true);
            helper.assertTrue(Vehicles.view(p, at).fleet().vehicles() == 2 && Vehicles.fleet(server, t.id()).vehicles() == 0, "Not in the town's count");
            helper.assertTrue(Vehicles.payUpkeep(server, t, data, TownSavedData.get(server), 1), "Nor its upkeep");
            cleanUp(helper, t);
            helper.getLevel().getEntitiesOfClass(VehicleEntity.class, new AABB(at).inflate(70, 12, 70)).forEach(VehicleEntity::discard);
            helper.assertTrue(Vehicles.startBuild(p, be, p.getUUID(), cart).isEmpty(), "Another, now that both are gone");
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == 18_000, "Each took 1,000 from the player's purse: " + dev.primordia.neoforge.money.Money.balance(p));
            helper.setBlock(YARD, net.minecraft.world.level.block.Blocks.AIR);
            int planks = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3)).stream().filter(e -> e.getItem().is(net.minecraft.tags.ItemTags.PLANKS)).mapToInt(e -> e.getItem().getCount()).sum();
            helper.assertTrue(planks == VehicleRules.cost(cart).get("#minecraft:planks") && data.fleet(p.getUUID()).isEmpty() && data.count(p.getUUID(), false) + data.count(p.getUUID(), true) == 0, "A broken Workshop gives back what the build cost: " + planks);
            helper.assertTrue(dev.primordia.neoforge.money.Money.balance(p) == 19_000, "And the money: " + dev.primordia.neoforge.money.Money.balance(p));
            noYard(helper);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "vehicle_own_use", timeoutTicks = 200)
    public static void whoMayUseAndHurtAPlayersOwnVehicle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper), mate = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        for (ServerPlayer x : List.of(p, mate, q)) x.setGameMode(GameType.SURVIVAL);
        field(helper, p);
        VehicleEntity v = ownOnPad(helper, VehicleDesign.starter(VehicleLooks.DEFAULT).withName("Rover"), p);
        v.hold().setItem(0, new ItemStack(Items.WHEAT, 12));
        var hits = level.damageSources();
        Town a = null, b = null;
        var switched = dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch;
        try {
            helper.assertTrue(Vehicles.mayUse(p, v) && !Vehicles.mayUse(mate, v) && !Vehicles.mayUse(q, v), "Its owner's alone at first");
            dev.primordia.neoforge.team.Teams.offer(p, mate);
            dev.primordia.neoforge.team.Teams.offer(mate, p);
            helper.assertTrue(Vehicles.mayUse(mate, v) && !Vehicles.mayUse(q, v), "Then their team's");
            BlockPos at = helper.absolutePos(YARD);
            dev.primordia.neoforge.stage.Stages.markCompleted(mate, dev.primordia.core.stage.Stage.CIVILIZATION);
            helper.assertTrue(!Vehicles.sell(mate, at, p.getUUID(), v.getUUID(), v.design()) && Vehicles.view(mate, at).mine().isEmpty() && Vehicles.view(p, at).mine().size() == 1, "But only the owner changes or scraps it");
            helper.assertTrue(!v.hurt(hits.playerAttack(q), 2) && !v.hurt(hits.playerAttack(mate), 2) && !v.hurt(hits.lava(), 4), "With no town nobody else hurts it");
            UUID somewhere = UUID.randomUUID();
            int wait = dev.primordia.core.civ.vehicle.WreckRules.IN_THE_WAY + 1;
            v.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(YARD.getX() + 0.5, YARD.getY(), YARD.getZ() - 25)));
            Vehicles.forTestsStands(v, somewhere, wait);
            helper.assertTrue(v.distanceToSqr(at.getCenter()) > 400, "It stays on others' land while its owner is by");
            var here = p.position();
            p.moveTo(here.add(0, 0, 200));
            Vehicles.forTestsStands(v, somewhere, wait);
            p.moveTo(here);
            helper.assertTrue(v.distanceToSqr(at.getCenter()) < 150 && v.hold().countItem(Items.WHEAT) == 12, "Else it is towed home, with its cargo: " + v.position());
            v.invulnerableTime = 0;
            helper.assertTrue(v.hurt(hits.playerAttack(p), 2), "Its owner may");
            a = town(helper, p, false);
            b = town(helper, q, false);
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = true;
            v.invulnerableTime = 0;
            helper.assertTrue(!v.hurt(hits.playerAttack(q), 2), "Nor another town in peace");
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, b.id(), a.id(), null, 0);
            v.invulnerableTime = 0;
            helper.assertTrue(v.hurt(hits.playerAttack(q), 2), "An enemy of its owner's town may");
            v.hurt(hits.genericKill(), 1000);
            var lost = VehicleSavedData.get(server).lost(p.getUUID());
            helper.assertTrue(lost.size() == 1 && VehicleSavedData.get(server).lost(a.id()).isEmpty(), "Its owner can build it again");
            helper.assertTrue(count(Wrecks.forTestsHeld(server, p.getUUID()), Items.WHEAT) == 12, "Its wreck has the cargo");
        } finally {
            if (a != null) dev.primordia.neoforge.civ.war.TownWars.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = switched;
        }
        Town mine = a, theirs = b;
        AABB here = new AABB(helper.absolutePos(YARD.north(6))).inflate(8);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.getEntitiesOfClass(WreckEntity.class, here).size() == 1, "One husk")).thenExecute(() -> {
            WreckEntity husk = level.getEntitiesOfClass(WreckEntity.class, here).get(0);
            for (ServerPlayer x : List.of(mate, q, p)) {
                x.moveTo(husk.position());
                husk.interact(x, net.minecraft.world.InteractionHand.MAIN_HAND);
                helper.assertTrue(x.containerMenu != x.inventoryMenu == (x == p), "The owner's alone to open");
            }
            p.closeContainer();
            Wrecks.forTestsForget(server, p.getUUID());
            dev.primordia.neoforge.team.Teams.leave(mate);
            noYard(helper);
            cleanUp(helper, theirs);
            cleanUp(helper, mine);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "vehicle_build")
    public static void onlyAnEnemyAtWarHurtsATownsVehicle(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        yard(helper, p);
        Town a = town(helper, p, true), b = town(helper, q, false);
        VehicleEntity v = onPad(helper, parts(design(VehiclePart.WAGON, VehiclePart.WHEELS)), a);
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        var hits = level.damageSources();
        var switched = dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch;
        try {
            helper.assertTrue(!v.hurt(hits.playerAttack(q), 2) && !v.hurt(hits.mobAttack(zombie), 2) && v.getHealth() == v.getMaxHealth(), "Neither a stranger nor a creature hurts a parked one");
            helper.assertTrue(!v.hurt(hits.lava(), 4), "Nor does lava, in peace");
            v.invulnerableTime = 0;
            helper.assertTrue(v.hurt(hits.playerAttack(p), 2), "Its own town may, away from its land");
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = true;
            dev.primordia.neoforge.civ.war.TownWars.forTestsWar(server, b.id(), a.id(), null, 0);
            v.invulnerableTime = 0;
            float was = v.getHealth();
            helper.assertTrue(v.hurt(hits.playerAttack(q), 2) && v.getHealth() < was, "An enemy at war does");
            v.invulnerableTime = 0;
            helper.assertTrue(v.hurt(hits.lava(), 2), "And so does lava, at war");
            helper.assertTrue(v.plate().fights() == 1, "Which is one fight on its plate: " + v.plate());
            var rider = net.minecraft.world.entity.EntityType.PIG.create(level);
            rider.moveTo(v.position());
            level.addFreshEntity(rider);
            rider.startRiding(v, true);
            v.invulnerableTime = 0;
            helper.assertTrue(v.hurt(hits.mobAttack(zombie), 2), "And a creature, with somebody aboard");
            rider.discard();
        } finally {
            dev.primordia.neoforge.civ.war.TownWars.forTestsForget(server, a.id());
            dev.primordia.neoforge.civ.war.TownWars.forTestsSwitch = switched;
            v.discard();
            noYard(helper);
            cleanUp(helper, b);
            cleanUp(helper, a);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_build")
    public static void aVehicleOnAnotherTownsPadIsTowedHome(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        yard(helper, p);
        Town a = town(helper, p, true), b = town(helper, q, false);
        VehicleEntity v = onPad(helper, parts(design(VehiclePart.WAGON, VehiclePart.WHEELS)), b);
        var stood = v.position();
        int wait = dev.primordia.core.civ.vehicle.WreckRules.IN_THE_WAY;
        Vehicles.forTestsStands(v, b.id(), wait + 1);
        helper.assertTrue(v.position().equals(stood), "It may stand on its own land");
        Vehicles.forTestsStands(v, a.id(), wait);
        helper.assertTrue(v.position().equals(stood), "And 10 minutes on another's pad");
        Vehicles.forTestsStands(v, a.id(), 1);
        helper.assertTrue(v.position().distanceTo(stood) > 20, "Then it is towed to its Hall: " + v.position());
        v.discard();
        noYard(helper);
        cleanUp(helper, b);
        cleanUp(helper, a);
        helper.succeed();
    }

    /** Whoever gets in from the front, looking back at it, then looks the way it goes. */
    @GameTest(template = "floor", batch = "vehicle_build")
    public static void whoeverGetsInLooksAhead(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        yard(helper, p);
        Town t = town(helper, p, true);
        VehicleEntity v = onPad(helper, parts(design(VehiclePart.CART, VehiclePart.WHEELS)), t);
        p.setYRot(v.getYRot() + 180);
        p.setYHeadRot(v.getYRot() + 180);
        v.interact(p, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(p.getVehicle() == v, "They drive it");
        float off = Math.abs(net.minecraft.util.Mth.wrapDegrees(p.getYRot() - v.getYRot())), head = Math.abs(net.minecraft.util.Mth.wrapDegrees(p.getYHeadRot() - v.getYRot()));
        helper.assertTrue(off < 1 && head < 1, "They look ahead, not " + off + " and " + head + " degrees off");
        p.stopRiding();
        v.discard();
        noYard(helper);
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_build")
    public static void aMalletMendsAVehicleWhereItIs(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        yard(helper, p);
        Town t = town(helper, p, true);
        VehicleEntity v = onPad(helper, parts(design(VehiclePart.WAGON, VehiclePart.WHEELS)), t);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        ItemStack mallet = new ItemStack(dev.primordia.neoforge.tribe.TribeHuts.tool("tribe_mallet"));
        p.setItemInHand(hand, mallet);
        float whole = v.getMaxHealth();
        v.setHealth(whole / 2);
        v.interact(p, hand);
        helper.assertTrue(v.getHealth() == whole / 2 && !p.isPassenger(), "Not for nothing");
        var takes = dev.primordia.core.civ.vehicle.WreckRules.mend(v.design());
        p.getInventory().add(new ItemStack(Vehicles.representative(takes.getKey()), takes.getValue() + 1));
        v.interact(p, hand);
        helper.assertTrue(Math.abs(v.getHealth() - whole * 0.6f) < 0.01 && Vehicles.count(p, takes.getKey()) == 1, "A tenth for a little of what it is made of: " + v.getHealth());
        v.interact(p, hand);
        helper.assertTrue(Math.abs(v.getHealth() - whole * 0.6f) < 0.01, "Then the arm rests");
        v.discard();
        noYard(helper);
        cleanUp(helper, t);
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_parts_decks", timeoutTicks = 100)
    public static void theServerLetsWalkersStandOnDecks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), away = TestPlayers.mock(helper);
        VehicleDesign cart = design(VehiclePart.CART, VehiclePart.WHEELS);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(4, 1, 4)), parts(cart, at("v_deck", 1, 3, 1), at("v_deck", 2, 3, 1), at("v_deck", 3, 3, 1), at("v_deck", 2, 3, 2)), null, 0);
        VehicleEntity plain = Vehicles.spawn(level, helper.absolutePos(new BlockPos(1, 1, 1)), cart, null, 0);
        helper.assertTrue(!v.hull().isEmpty() && !plain.hull().isEmpty(), "Any vehicle is walked on, one from before parts too");
        p.setPos(v.position().add(0, 4, 0));
        away.setPos(v.position().add(0, 12, 0));
        for (ServerPlayer who : java.util.List.of(p, away)) {
            who.connection.aboveGroundTickCount = 70;
            who.fallDistance = 2;
        }
        v.setYRot(90);
        v.tick();
        helper.assertTrue(p.connection.aboveGroundTickCount == 0 && p.fallDistance == 0, "Whoever stands on its decks isn't flying");
        helper.assertTrue(away.connection.aboveGroundTickCount == 70 && away.fallDistance == 2, "Whoever hangs far over it is");
        double top = v.hull().stream().mapToDouble(b -> b[4]).max().orElseThrow();
        helper.assertTrue(v.distanceToHull(v.position().add(0, top + 2, 0)) >= 4 - 1e-6, "Its boxes turn with it");
        CompoundTag tag = new CompoundTag();
        v.saveWithoutId(tag);
        tag.putBoolean("KnockedOut", true);
        v.load(tag);
        p.connection.aboveGroundTickCount = 70;
        v.tick();
        helper.assertTrue(p.connection.aboveGroundTickCount == 70 && !v.firm(), "One knocked out holds nobody");
        v.discard();
        plain.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_air_build")
    public static void whatFliesWaitsForFourCities(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.CREATIVE);
        VehicleWorkshopBlockEntity be = yard(helper, p);
        Town t = town(helper, p, true);
        var data = RivalCityData.get(level.getServer());
        try {
            String balloon = VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.BALLOON.layout(VehicleLooks.DEFAULT)).encode();
            for (int held = 0; held < 3; held++) {
                helper.assertTrue(Vehicles.air(level.getServer(), t.id()) == WorkshopPayloads.Open.AIR_LATER, "Not with " + held + " held");
                UUID city = UUID.randomUUID();
                data.addCharter(t.id(), city);
                data.put(dev.primordia.core.civ.rival.CityStanding.fresh(city, t.id(), 0).withLoyalty(100)
                        .withHeld(java.util.Optional.of(new dev.primordia.core.civ.rival.CityStanding.Held(dev.primordia.core.civ.rival.HeldKind.KINDRED, 0, true, true))));
                if (held == 1) Vehicles.action(p, be.getBlockPos(), WorkshopPayloads.Action.BUILD, balloon, null);
            }
            helper.assertTrue(be.building().isEmpty(), "Refused before");
            helper.assertTrue(Vehicles.air(level.getServer(), t.id()) == WorkshopPayloads.Open.AIR_OPEN, "Three and its own make four");
            dev.primordia.neoforge.PrimordiaConfig.CIV_AIR.set(false);
            Vehicles.action(p, be.getBlockPos(), WorkshopPayloads.Action.BUILD, balloon, null);
            helper.assertTrue(be.building().isEmpty() && Vehicles.air(level.getServer(), t.id()) == WorkshopPayloads.Open.AIR_OFF, "Refused where the server has it off");
            dev.primordia.neoforge.PrimordiaConfig.CIV_AIR.set(true);
            Vehicles.action(p, be.getBlockPos(), WorkshopPayloads.Action.BUILD, balloon, null);
            helper.assertTrue(be.building().isPresent(), "And built");
        } finally {
            dev.primordia.neoforge.PrimordiaConfig.CIV_AIR.set(true);
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_air_land", timeoutTicks = 400)
    public static void aVehicleLeftInTheAirLandsWhole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        VehicleEntity[] all = new VehicleEntity[2];
        for (int i = 0; i < 2; i++) {
            var s = i == 0 ? dev.primordia.core.civ.vehicle.VehicleStarter.BALLOON : dev.primordia.core.civ.vehicle.VehicleStarter.PLANE;
            all[i] = Vehicles.spawn(level, helper.absolutePos(new BlockPos(2 + 4 * i, 1, 4)), VehicleDesign.framed(s.layout(VehicleLooks.DEFAULT)), null, 0);
            all[i].setPos(all[i].position().add(0, 6, 0));
        }
        double[] from = {all[0].getY(), all[1].getY()};
        helper.runAfterDelay(20, () -> {
            for (int i = 0; i < 2; i++) {
                double fell = from[i] - all[i].getY();
                helper.assertTrue(all[i].aloft() && all[i].isNoGravity() && fell > 0.4 && fell < 2.5, "It comes down slowly: " + fell);
                helper.assertTrue(!Vehicles.bannerParked(all[i]), "What it does, it does on the ground");
            }
            p.startRiding(all[0], true);
            helper.assertTrue(all[0].mayFly(all[0].getX() + 0.2, all[0].getY(), all[0].getZ()), "A pilot goes on");
            helper.assertTrue(!all[0].mayFly(all[0].getX() + 60, all[0].getY(), all[0].getZ()), "But not 60 blocks at once");
            double top = all[0].getY();
            helper.assertTrue(!all[0].mayFly(all[0].getX(), top + 10, all[0].getZ()), "Nor 10 up");
            p.stopRiding();
        });
        helper.succeedWhen(() -> {
            for (VehicleEntity v : all) helper.assertTrue(helper.getTick() > 25 && !v.aloft() && v.onGround() && v.getHealth() == v.getMaxHealth(), "Down and whole");
            for (VehicleEntity v : all) v.discard();
        });
    }

    /** Space is for ships: a plane over the height a ship leaves at stays in its world, pilot and all. */
    @GameTest(template = "floor", batch = "vehicle_air_space")
    public static void aPlaneNeverGoesToSpace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        helper.assertTrue(dev.primordia.neoforge.voyage.space.Deep.leaves(level), "A ship would leave this world");
        helper.assertTrue(level.getServer().getPlayerList().getPlayers().contains(p), "The pilot is one the server looks at");
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(4, 1, 4)),
                VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.PLANE.layout(VehicleLooks.DEFAULT)), null, 0);
        double y = dev.primordia.core.galaxy.DeepRules.LEAVE + 20;
        v.setPos(v.getX(), y, v.getZ());
        p.startRiding(v, true);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(v.getControllingPassenger() == p && v.getY() > dev.primordia.core.galaxy.DeepRules.LEAVE, "It is still flown up there: " + v.getY());
            helper.assertTrue(p.level() == level && v.level() == level && !v.isRemoved(), "And in the same world");
            helper.assertTrue(!v.mayFly(v.getX(), v.getY() + 0.1, v.getZ()), "And may go no higher");
            p.stopRiding();
            v.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "vehicle_sails")
    public static void aHelmSetsTheSails(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        VehicleEntity v = Vehicles.spawn(helper.getLevel(), helper.absolutePos(new BlockPos(4, 1, 4)),
                VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.SKIFF_STARTER.layout(VehicleLooks.DEFAULT)), null, 0);
        helper.assertTrue(v.sails() && v.sail() == 0, "A boat with nobody aboard is furled");
        p.startRiding(v, true);
        p.zza = 1;
        v.tick();
        helper.assertTrue(v.sail() == 1, "Forward sets one: " + v.sail());
        p.zza = 0;
        for (int i = 0; i < 20; i++) v.tick();
        helper.assertTrue(v.sail() == 1, "It stays set");
        p.jumping = true;
        v.tick();
        helper.assertTrue(v.sail() == 0, "Jump furls them");
        p.jumping = false;
        v.tick();
        p.jumping = true;
        v.tick();
        helper.assertTrue(v.sail() == dev.primordia.core.civ.vehicle.Handling.FULL_SAIL, "And raises them all");
        p.jumping = false;
        p.stopRiding();
        v.tick();
        helper.assertTrue(v.sail() == 0, "Nobody at the helm: furled");
        v.discard();
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_air_sky")
    public static void aWalledCityKeepsItsSky(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 7600);
        try {
            int edge = RivalCityLayout.footprint(CitySize.TOWN) + dev.primordia.core.civ.vehicle.AirRules.BY_WALL;
            level.getChunk((c.x() + edge + 10) >> 4, c.z() >> 4);
            VehicleEntity v = Vehicles.spawn(level, new BlockPos(c.x() + edge + 10, c.y(), c.z()),
                    VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.BALLOON.layout(VehicleLooks.DEFAULT)), t.id(), 0);
            v.setPos(c.x() + 0.5 + edge + 0.5, c.y() + 60, c.z());
            p.startRiding(v, true);
            helper.assertTrue(v.getControllingPassenger() == p, "The player flies it");
            for (int i = 0; i < 20; i++) v.tick();
            Vehicles.forTestsSecond(v);
            helper.assertTrue(!v.mayFly(v.getX(), v.getY() + 0.05, v.getZ()), "60 up is past its ceiling");
            helper.assertTrue(v.aloft() && v.mayFly(v.getX() + 1, v.getY(), v.getZ()), "Away from the city it goes on");
            v.setPos(c.x() + 0.5 + edge - 2, v.getY(), v.getZ());
            Vehicles.forTestsSecond(v);
            helper.assertTrue(!v.mayFly(v.getX() - 1, v.getY(), v.getZ()), "Towards it, it doesn't");
            helper.assertTrue(v.mayFly(v.getX() + 1, v.getY(), v.getZ()), "Out of it, it may");
            p.stopRiding();
            v.discard();
        } finally {
            RivalCityWorld.forget(level.getServer(), c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_parts_refit")
    public static void anOldCartIsRefittedWithParts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Town t = town(helper, p, true);
        BlockPos workshop = helper.absolutePos(YARD);
        yard(helper, p);
        try {
            VehicleDesign old = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE), horned = parts(old, at("v_horn", 2, 1, 2));
            VehicleEntity cart = onPad(helper, old, t);
            cart.hold().setItem(15, new ItemStack(Items.WHEAT, 9));
            VehicleRules.refitCost(old, horned).forEach((k, n) -> p.getInventory().add(new ItemStack(Vehicles.representative(k), n)));
            helper.assertTrue(VehicleRules.refitCost(old, horned).size() == 2, "It pays for the horn alone");
            var why = Vehicles.startRefit(p, workshop, t.id(), cart.getUUID(), horned);
            helper.assertTrue(why.isEmpty(), "Refit started: " + why.orElse(""));
            cart.finishRefit();
            helper.assertTrue(cart.design().equals(horned) && cart.hold().getItem(15).getCount() == 9, "It has its horn, and kept its load");
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), cart.getUUID(), parts(design(VehiclePart.SKIFF, VehiclePart.SAIL))).isPresent(), "A cart is not made a boat");
            cart.discard();
        } finally {
            noYard(helper);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A cart with a speaking horn, parked just outside the south side of a city. */
    private static VehicleEntity preacher(ServerLevel level, RivalCity c, UUID town, int dx) {
        int z = c.z() - RivalCityLayout.footprint(c.size()) - 10;
        level.getChunk((c.x() + dx) >> 4, z >> 4);
        VehicleDesign d = parts(design(VehiclePart.CART, VehiclePart.WHEELS), at("v_horn", 2, 1, 1));
        VehicleEntity v = Vehicles.spawn(level, new BlockPos(c.x() + dx, c.y(), z), d, town, 0);
        v.moveTo(c.x() + dx + 0.5, c.y(), z + 0.5, 0, 0);
        return v;
    }

    private static CityStanding standing(ServerLevel level, RivalCity c, Town t) {
        return RivalCityData.get(level.getServer()).standing(c.id(), t.id(), TownSavedData.get(level.getServer()).onlineDays(t.id()));
    }

    /** As if the vehicle had preached for so many ticks of preaching. */
    private static void preach(ServerLevel level, int ticks, VehicleEntity... all) {
        for (int i = 0; i < ticks; i++) {
            for (VehicleEntity v : all) Preaching.forTestsHear(level, v);
            Preaching.count(level.getServer());
        }
    }

    @GameTest(template = "floor", batch = "vehicle_preach")
    public static void aPreachingVehicleWinsACitysPeople(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 8000);
        // Fed and housed, so that its crowd isn't angry, and of a kind that is seldom happy, so that it listens.
        List<TownBuilding> homes = new ArrayList<>(c.buildings());
        for (int i = 0; i < 4; i++) homes.add(TownBuilding.HOUSE);
        c = c.grown(2, 24, homes, Stockpile.of(java.util.Map.of(dev.primordia.core.sim.Resource.FOOD, 500L), Stockpile.DEFAULT_CAP)).withTrait(RivalTrait.MARTIAL).mustered();
        RivalCityData.get(level.getServer()).put(c);
        RivalCityData.get(level.getServer()).addToAtlas(t.id(), c.id());
        var usual = FleetTuning.now();
        try {
            FleetTuning.use(FleetTuning.read(java.util.Map.of("preach_strength", 0.9), new ArrayList<>())); // six times as fast, so that it needn't be watched for a day
            VehicleEntity v = preacher(level, c, t.id(), 0);
            helper.assertTrue(Vehicles.bannerMast(level, v, new java.util.HashSet<>()) == 0, "A horn brings nothing by the day any more");
            int lit = dev.primordia.core.civ.mood.TownMood.lit(PreachRules.mood(c, 0));
            helper.assertTrue(lit == 2 && PreachRules.crowd(PreachRules.mood(c, 0)) != PreachRules.Crowd.ANGRY, "Neither angry nor happy: " + PreachRules.mood(c, 0));
            preach(level, 20, v);
            helper.assertTrue(standing(level, c, t).bar(Bar.SWAY) == 0, "With nobody aboard, nobody listens");
            p.startRiding(v, true);
            preach(level, 60, v);
            int one = standing(level, c, t).bar(Bar.SWAY);
            helper.assertTrue(one > 0 && standing(level, c, t).bar(Bar.TRADE) == 0 && standing(level, c, t).bar(Bar.FORCE) == 0, "It fills Influence and no other bar: " + one);
            helper.assertTrue(standing(level, c, t).events().size() == 2 && standing(level, c, t).events().stream().filter(e -> e.relation()).allMatch(e -> e.amount() < 0), "In one line of its bar and one of its opinion of the card's log: " + standing(level, c, t).events());
            helper.assertTrue(v.blockPosition().equals(Preaching.called(level, c.id(), 0, 10)) && Preaching.called(level, c.id(), 9, 10) == null, "Some of the citizens come out to it, not all at once");
            p.stopRiding();
            helper.assertTrue(Preaching.called(level, c.id(), 0, 10) == null, "And go back when it stops");
            preach(level, 100, v);
            helper.assertTrue(standing(level, c, t).bar(Bar.SWAY) < one, "They drift back when it stops");

            RivalCities.setBar(level.getServer(), c.id(), t.id(), Bar.SWAY, 99, "test");
            p.startRiding(v, true);
            preach(level, 100, v);
            helper.assertTrue(standing(level, c, t).held().map(h -> h.kind() == HeldKind.KINDRED).orElse(false), "The last citizen joins the city to the town as Kindred");
            helper.assertTrue(standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.SWAYED) == 0, "And nobody is left to drift back");
            int loyalty = standing(level, c, t).loyalty();
            preach(level, 20, v);
            helper.assertTrue(standing(level, c, t).loyalty() == loyalty, "A city the town holds isn't preached at");
            p.stopRiding();
            v.discard();
        } finally {
            FleetTuning.use(usual);
            RivalCityWorld.forget(level.getServer(), c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A player's town, a fed city that can be preached at, and the player aboard a horn by it, knowing the keys. */
    private record Stage(Town town, RivalCity city, VehicleEntity vehicle) {}

    private static Stage stage(GameTestHelper helper, ServerPlayer p, int offsetX) {
        ServerLevel level = helper.getLevel();
        Songs.reset();
        RivalMusic.setLessonsDone(p, true);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, offsetX);
        List<TownBuilding> homes = new ArrayList<>(c.buildings());
        for (int i = 0; i < 6; i++) homes.add(TownBuilding.HOUSE);
        // Its people have a body, so that they can be shown.
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID());
        dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).ensureWild(body, body.name());
        c = new RivalCity(c.id(), c.name(), body.id(), 0, RivalTrait.MERCHANT, c.dim(), c.x(), c.y(), c.z(), 2, 2, 24, homes,
                Stockpile.of(java.util.Map.of(dev.primordia.core.sim.Resource.FOOD, 500L), Stockpile.DEFAULT_CAP), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        RivalCityData.get(p.server).put(c);
        RivalCityData.get(p.server).addToAtlas(t.id(), c.id());
        VehicleEntity v = preacher(level, c, t.id(), 0);
        p.startRiding(v, true);
        return new Stage(t, c, v);
    }

    private static int swayed(ServerLevel level, Stage s) {
        return standing(level, s.city, s.town).progress(PreachRules.ROUTE, PreachRules.SWAYED);
    }

    @GameTest(template = "floor", batch = "vehicle_preach_set")
    public static void aSetWinsCitizensAtOnceAndPaysLessEachTime(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        Stage s = stage(helper, p, 15000);
        long online = TownSavedData.get(p.server).onlineDays(s.town.id());
        try {
            helper.assertFalse(PreachSongs.start(q), "Nobody plays from outside a vehicle");
            helper.assertTrue(PreachSongs.start(p), "Aboard a parked horn by a city, a set starts");
            helper.assertFalse(PreachSongs.start(p), "One at a time");
            helper.assertTrue(PreachSongs.playing(s.town.id(), s.city.id()) && !PreachSongs.forTestsDuel(p.getUUID()), "The town is mid-set there, and the city sends nobody out");
            q.startRiding(s.vehicle, true);
            helper.assertFalse(PreachSongs.start(q), "Nobody else starts one from the same vehicle");
            for (int i = 0; i < 4; i++) Songs.forTestsAnswer(p, i != 1);
            helper.assertFalse(PreachSongs.playing(s.town.id(), s.city.id()), "Four calls and it is over");
            int first = swayed(level, s);
            helper.assertTrue(first > 50, "Two stars win part of a city at once: " + first);
            helper.assertTrue(standing(level, s.city, s.town).events().stream().anyMatch(e -> e.relation() && e.amount() == -(first / 100)) || first < 100, "Each whole one costs a point of relation");
            helper.assertTrue(PreachSets.played(standing(level, s.city, s.town), online) == 1, "The day's sets are counted");
            helper.assertTrue(PreachSongs.start(p), "Another set");
            for (int i = 0; i < 4; i++) Songs.forTestsAnswer(p, i != 1);
            int second = swayed(level, s) - first;
            helper.assertTrue(Math.abs(second - first * 0.75) <= 2, "is worth three quarters of it: " + first + ", " + second);

            helper.assertTrue(PreachSongs.start(p), "A third");
            Songs.forTestsAnswer(p, false);
            helper.assertTrue(PreachSets.temper(standing(level, s.city, s.town), online) == 1000, "A failed call stirs the crowd");
            Songs.forTestsStartNow(p.server, p.getUUID());
            long start = Songs.of(p.getUUID()).orElseThrow().startAt();
            Songs.hurt(p);
            helper.assertTrue(Songs.of(p.getUUID()).orElseThrow().startAt() > start, "A hit starts the call again");
            p.stopRiding();
            Songs.tick(p.server);
            helper.assertTrue(!PreachSongs.playing(s.town.id(), s.city.id()) && swayed(level, s) == first + second, "Getting off ends it with nothing won");
            helper.assertTrue(PreachSets.played(standing(level, s.city, s.town), online) == 3, "But it counts, once a call was played");
            q.stopRiding();
            s.vehicle.discard();
        } finally {
            Songs.reset();
            RivalCityWorld.forget(p.server, s.city.id());
            cleanUp(helper, s.town);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_preach_duel", timeoutTicks = 400)
    public static void aCityThatLeansSendsItsPerformer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Stage s = stage(helper, p, 17000);
        // Loaded, so that who is shown there can be found.
        var ground = new net.minecraft.world.level.ChunkPos(s.vehicle.blockPosition());
        var square = new net.minecraft.world.level.ChunkPos(new BlockPos(s.city.x(), s.city.y(), s.city.z()));
        level.setChunkForced(ground.x, ground.z, true);
        level.setChunkForced(square.x, square.z, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(s.vehicle.blockPosition())
                && level.isPositionEntityTicking(new BlockPos(s.city.x(), s.city.y(), s.city.z())), "Its ground is loaded")).thenExecute(() -> {
            level.setChunkForced(ground.x, ground.z, false);
            level.setChunkForced(square.x, square.z, false);
            duel(helper, level, p, s);
        }).thenSucceed();
    }

    private static void duel(GameTestHelper helper, ServerLevel level, ServerPlayer p, Stage s) {
        try {
            RivalCities.preached(p.server, s.city.id(), s.town.id(), 800); // over half of the 12 it takes
            helper.assertTrue(standing(level, s.city, s.town).bar(Bar.SWAY) >= 50 && PreachSongs.start(p) && PreachSongs.forTestsDuel(p.getUUID()), "From half the bar on a set is a duel");
            var tune = Songs.of(p.getUUID()).orElseThrow().call().pattern();
            helper.assertTrue(tune.steps() == 16, "With the whole tune in each call");
            var wire = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            for (var x : List.of(tune, dev.primordia.core.tribe.RhythmRules.byName("Storm"))) {
                RhythmCallPayload.STREAM_CODEC.encode(wire, new RhythmCallPayload(RhythmCallPayload.DUEL, "Gatewick", x, 6, 40, 0, 1, 4, 0, 3, 0, 0, 0, 0, 55));
                var back = RhythmCallPayload.STREAM_CODEC.decode(wire);
                helper.assertTrue(back.pattern().notes().equals(x.notes()) && java.util.Arrays.equals(back.pattern().flute(), x.flute()) && back.stepTicks() == 6 && back.temper() == 55 && wire.readableBytes() == 0,
                        "A call reaches the player note by note: " + back);
            }
            var out = PreachSongs.forTestsPerformer(p.getUUID());
            helper.assertTrue(out != null && level.getEntity(out.getUUID()) == out && out.distanceTo(s.vehicle) < 9 && RivalCityWorld.cityOf(out).filter(s.city.id()::equals).isPresent(), "The city's performer stands by: " + out);
            helper.assertTrue(!out.shouldBeSaved() && !RivalCityWorld.folk(p.server, s.city.id()).contains(out), "It is never saved, nor one of the city's own shown folk");
            // The crowd by the vehicle takes the calls, and shows its mind.
            Preaching.forTestsHear(level, s.vehicle);
            RivalCityWorld.forTestsTownsfolk(level, s.city);
            var crowd = RivalCityWorld.folk(p.server, s.city.id());
            helper.assertTrue(!crowd.isEmpty() && crowd.stream().allMatch(net.minecraft.world.entity.Entity::shouldBeSaved), "Citizens come out to listen");
            for (var e : crowd) e.teleportTo(s.vehicle.getX() + 2, s.vehicle.getY(), s.vehicle.getZ());
            Preaching.forTestsHear(level, s.vehicle);
            Songs.forTestsAnswer(p, false);
            helper.assertTrue(swayed(level, s) == 750, "A failed call turns half a citizen back: " + swayed(level, s));
            Songs.forTestsAnswer(p, true);
            helper.assertTrue(swayed(level, s) == 750, "A good one doesn't");
            Songs.stopping();
            helper.assertTrue(out.isRemoved(), "The world closing sends the performer in");
            helper.assertTrue(PreachSongs.start(p), "Again");
            var again = PreachSongs.forTestsPerformer(p.getUUID());
            p.stopRiding();
            Songs.tick(p.server);
            helper.assertTrue(Songs.of(p.getUUID()).isEmpty() && again != null && again.isRemoved(), "And so does the player getting off");

            // A beaten, starved city: four failed calls in a row are too many.
            RivalCityData.get(p.server).put(s.city.grown(2, 60, s.city.buildings(), Stockpile.EMPTY).mustered().beaten(dev.primordia.neoforge.clock.WorldClock.day(p.server)));
            p.startRiding(s.vehicle, true);
            long online = TownSavedData.get(p.server).onlineDays(s.town.id());
            helper.assertTrue(PreachSongs.start(p), "An angry crowd listens too");
            for (int i = 0; i < 4 && PreachSongs.playing(s.town.id(), s.city.id()); i++) Songs.forTestsAnswer(p, false);
            helper.assertTrue(standing(level, s.city, s.town).progress(PreachRules.ROUTE, PreachRules.DRIVEN) == (int) online + 1, "Four failed calls and it drives the preachers off");
            helper.assertTrue(!PreachSongs.start(p) && p.getVehicle() == s.vehicle && s.vehicle.getHealth() == s.vehicle.getMaxHealth(), "Nobody listens again today, and nothing is harmed");
            p.stopRiding();
            s.vehicle.discard();
        } finally {
            Songs.reset();
            RivalCityWorld.forget(p.server, s.city.id());
            cleanUp(helper, s.town);
        }
    }

    @GameTest(template = "floor", batch = "vehicle_preach_no")
    public static void aHostileOrAngryCityEndsThePreaching(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 9000);
        RivalCityData.get(level.getServer()).addToAtlas(t.id(), c.id());
        try {
            VehicleEntity v = preacher(level, c, t.id(), 0);
            p.startRiding(v, true);
            RivalCities.addRelation(server, c.id(), t.id(), -90, "test");
            preach(level, 20, v);
            helper.assertTrue(standing(level, c, t).bar(Bar.SWAY) == 0, "A hostile city doesn't listen");
            RivalCities.addRelation(server, c.id(), t.id(), 90, "test");

            // Starved, crowded and beaten: angry. Its temper climbs while nobody plays, and at 100 that ends the preaching there.
            RivalCityData.get(server).put(c.grown(2, 60, c.buildings(), Stockpile.EMPTY).mustered().beaten(dev.primordia.neoforge.clock.WorldClock.day(server)));
            long online = TownSavedData.get(server).onlineDays(t.id());
            preach(level, 30, v);
            helper.assertTrue(PreachSets.temper(standing(level, c, t), online) / 100 == 50 && standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.DRIVEN) == 0,
                    "Five minutes with nobody playing bring its temper half way: " + PreachSets.temper(standing(level, c, t), online));
            preach(level, 30, v);
            helper.assertTrue(standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.DRIVEN) == (int) online + 1, "After ten it drives them off");
            int then = standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.SWAYED);
            preach(level, 5, v);
            int after = standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.SWAYED);
            helper.assertTrue(after <= then, "And nobody listens for the rest of it: " + then + ", " + after);
            helper.assertTrue(v.isAlive() && v.getHealth() == v.getMaxHealth() && p.getVehicle() == v, "Nothing is harmed, and a player drives home themselves");
            p.stopRiding();
            v.discard();
        } finally {
            RivalCityWorld.forget(server, c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_preach_crew")
    public static void aCrewPreachesAndTakesItsVehicleHome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 11000);
        RivalCityData.get(server).addToAtlas(t.id(), c.id());
        RivalCityData.get(server).put(c.grown(2, 60, c.buildings(), Stockpile.EMPTY).mustered().beaten(dev.primordia.neoforge.clock.WorldClock.day(server)));
        var usual = FleetTuning.now();
        try {
            VehicleEntity v = preacher(level, c, t.id(), 0);
            p.moveTo(v.getX() + 3, v.getY(), v.getZ(), 0, 0);
            var guard = Primordia.CREATURE.get().create(level);
            guard.moveTo(v.getX() + 2, v.getY(), v.getZ(), 0, 0);
            level.addFreshEntity(guard);
            guard.tame(p);
            guard.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
            dev.primordia.neoforge.work.Work.setJob(guard, dev.primordia.core.work.Job.GUARD);
            helper.assertTrue(Vehicles.boardGuards(p, v) == 1 || guard.startRiding(v, true), "A guard boards");
            preach(level, 3, v);
            helper.assertTrue(standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.SWAYED) == 0, "A crew with no order to work it is silent");
            Errands.act(p, guard, "crew:park");
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK, "Told to work it: " + v.crewMode());
            FleetTuning.use(FleetTuning.read(java.util.Map.of("temper_angry_minute", 100.0, "preach_strength", 0.9), new ArrayList<>()));
            preach(level, 5, v);
            helper.assertTrue(standing(level, c, t).progress(PreachRules.ROUTE, PreachRules.SWAYED) > 0, "At work it preaches");
            preach(level, 1, v);
            BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
            helper.assertTrue(v.isAlive() && v.blockPosition().closerThan(hall, 8) && !v.knockedOut(), "Driven off, the crew takes it home unharmed: " + v.blockPosition());
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && v.getPassengers().isEmpty() && guard.blockPosition().closerThan(hall, 12), "And climbs down there: " + guard.blockPosition());
            guard.discard();
            v.discard();
        } finally {
            FleetTuning.use(usual);
            RivalCityWorld.forget(server, c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** A city that is happy as it is wins nobody over to a horn, and its people throw things at the vehicle. */
    @GameTest(template = "floor", batch = "vehicle_preach_proud")
    public static void aHappyCityTurnsOnItsPreachers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 15000);
        List<TownBuilding> homes = new ArrayList<>(c.buildings());
        for (int i = 0; i < 6; i++) homes.add(TownBuilding.HOUSE);
        c = c.grown(2, 24, homes, Stockpile.of(java.util.Map.of(dev.primordia.core.sim.Resource.FOOD, 500L), Stockpile.DEFAULT_CAP)).withTrait(RivalTrait.DEVOUT).mustered();
        try {
            RivalCityData.get(level.getServer()).put(c);
            RivalCityData.get(level.getServer()).addToAtlas(t.id(), c.id());
            VehicleEntity v = preacher(level, c, t.id(), 0);
            p.startRiding(v, true);
            float hull = v.getHealth();
            preach(level, 1, v);
            double each = v.getMaxHealth() * PreachRules.damage(PreachRules.mood(c, 0), FleetTuning.now().tickSeconds());
            helper.assertTrue(each > 0 && Math.abs(hull - v.getHealth() - each) < 0.01, "They throw things at it: " + hull + " to " + v.getHealth() + ", " + each + " every 10 seconds");
            helper.assertTrue(standing(level, c, t).bar(Bar.SWAY) == 0, "and nobody comes over");
            p.stopRiding();
            v.discard();
        } finally {
            RivalCityWorld.forget(level.getServer(), c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_limit")
    public static void aTownHasSoManyVehiclesForEachCity(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        RivalCity c = townCity(helper, 10000);
        RivalCityData.get(level.getServer()).addToAtlas(t.id(), c.id());
        try {
            var be = yard(helper, p);
            var data = VehicleSavedData.get(server);
            VehicleDesign crate = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE);
            int most = Vehicles.fleet(server, t.id()).each();
            helper.assertTrue(most == 6 && Vehicles.fleet(server, t.id()).most() == 36, "Six of a kind for a city, 36 in all: " + most);
            for (int i = 1; i < most; i++) data.addVehicle(t.id(), UUID.randomUUID(), "Parked");
            UUID rig = UUID.randomUUID();
            data.addVehicle(t.id(), rig, "Rig");
            data.setHarvester(t.id(), rig, true);
            VehicleRules.cost(crate).forEach((k, n) -> p.getInventory().add(new ItemStack(Vehicles.representative(k), n)));
            var no = Vehicles.startBuild(p, be, t.id(), crate);
            helper.assertTrue(no.isEmpty(), "A harvester is counted apart, so the last vehicle fits: " + no);
            helper.assertTrue(Vehicles.fleet(server, t.id()).vehicles() == most && Vehicles.full(server, t.id(), crate).isPresent(), "One being built counts, so one more doesn't");
            VehicleDesign boat = design(VehiclePart.SKIFF, VehiclePart.SAIL), plane = VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.PLANE.layout(VehicleLooks.DEFAULT));
            helper.assertTrue(Vehicles.full(server, t.id(), boat).isEmpty() && Vehicles.full(server, t.id(), plane).isEmpty(), "Boats and planes have limits of their own");
            var limits = Vehicles.limits(server, t.id());
            helper.assertTrue(limits.toString().equals("{LAND=Limit[have=6, most=6], SEA=Limit[have=0, most=6], AIR=Limit[have=0, most=0]}"), "What the town screen shows, with no air vehicles before four cities: " + limits);
            helper.assertTrue(Vehicles.full(server, t.id(), parts(design(VehiclePart.CART, VehiclePart.WHEELS), at("v_tap_rig", 2, 1, 3))).isEmpty(), "A second harvester does");
            var saved = VehicleSavedData.FACTORY.deserializer().apply(data.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
            helper.assertTrue(saved.count(t.id(), dev.primordia.core.civ.vehicle.VehiclePart.Domain.LAND) == most && saved.count(t.id(), true) == 1, "The counts are saved");

            noYard(helper);
            helper.assertTrue(Vehicles.fleet(server, t.id()).vehicles() == most - 1, "A Workshop that is broken builds nothing");
            RivalCities.join(server, c.id(), t.id(), HeldKind.PARTNER, 100);
            var f = Vehicles.fleet(server, t.id());
            helper.assertTrue(f.each() == Math.min(36, most + 6 + RivalCityData.get(server).get(c.id()).orElseThrow().count(TownBuilding.HOUSE)) && f.mostHarvesters() == 4, "A held city makes room for 6 more, 1 for each house and 2 harvesters: " + f.each());
            for (int i = 0; i < 40; i++) {
                UUID id = UUID.randomUUID();
                data.addVehicle(t.id(), id, "Boat");
                data.setDomain(t.id(), id, dev.primordia.core.civ.vehicle.VehiclePart.Domain.SEA);
            }
            helper.assertTrue(data.fleet(t.id()).size() == most + 40 && Vehicles.full(server, t.id(), boat).isPresent() && Vehicles.full(server, t.id(), crate).isPresent(), "A town over 36 keeps them all and builds no kind");
            helper.assertTrue(f.purposes().equals(java.util.Set.of(dev.primordia.core.civ.vehicle.FrameStats.Purpose.TRADER)), "And a Merchant one is best at traders");
        } finally {
            RivalCityWorld.forget(server, c.id());
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_parts_rig")
    public static void aTapRigWorksThePostItIsParkedBy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        try {
            BlockPos by = helper.absolutePos(new BlockPos(4, 1, 4));
            var kind = dev.primordia.core.civ.ClaimNodes.Kind.values()[0];
            var near = new dev.primordia.core.civ.ClaimNodes.Post(UUID.randomUUID(), level.dimension().location().toString(), by.getX() + 5, by.getY(), by.getZ(), kind, 0, false);
            var far = new dev.primordia.core.civ.ClaimNodes.Post(UUID.randomUUID(), near.dim(), by.getX() + 20, by.getY(), by.getZ(), kind, 0, false);
            VehicleEntity v = Vehicles.spawn(level, by, parts(design(VehiclePart.CART, VehiclePart.WHEELS), at("v_tap_rig", 2, 1, 3)), t.id(), 0);
            VehicleSavedData.get(level.getServer()).addVehicle(t.id(), v.getUUID(), "Rig");
            var on = Vehicles.tapped(level.getServer(), t.id(), List.of(near, far));
            helper.assertTrue(on.test(near) && !on.test(far), "It works the post within 12 blocks and no other");
            helper.assertTrue(!Vehicles.tapped(level.getServer(), UUID.randomUUID(), List.of(near)).test(near), "Another town's rig does nothing for you");
            p.startRiding(v, true);
            helper.assertTrue(!Vehicles.tapped(level.getServer(), t.id(), List.of(near)).test(near), "Nor one that is being driven");
            p.stopRiding();
            v.discard();
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_giant", timeoutTicks = 600)
    public static void aHornCharmsAGiantForItsTown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        BlockPos out = helper.absolutePos(new BlockPos(2, 1, 40));
        VehicleEntity v = Vehicles.spawn(level, out, parts(design(VehiclePart.CART, VehiclePart.WHEELS), at("v_horn", 2, 1, 1)), t.id(), 0);
        var guard = crew(level, p, v);
        var giant = dev.primordia.neoforge.progress.Giants.spawnAt(level, out.offset(0, 0, 9));
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            giant.moveTo(v.getX(), v.getY(), v.getZ() + 9, 180, 0);
            p.teleportTo(level, v.getX() + 70, v.getY(), v.getZ(), 0, 0);
            GiantSongs.second(giant, level);
            helper.assertTrue(giant.getTarget() != v, "It leaves a crew alone whose town has nobody near");
            p.teleportTo(level, v.getX() + 3, v.getY(), v.getZ(), 0, 0);
            GiantSongs.second(giant, level);
            helper.assertTrue(giant.getTarget() == v, "A wild giant goes for a vehicle that comes close: " + giant.getTarget() + ", " + giant.distanceTo(v) + " from it, " + p.distanceTo(v) + " to its town's member, " + v.getPassengers());
        }).thenExecute(() -> {
            v.setHealth(v.getMaxHealth());
            Errands.act(p, guard, "crew:park");
        }).thenWaitUntil(() -> {
            v.setHealth(v.getMaxHealth());
            helper.assertTrue(t.id().equals(GiantSongs.town(giant)), "Its horn charms the giant");
        }).thenExecute(() -> {
            helper.assertTrue(giant.isAlliedTo(v) && giant.isAlliedTo(p) && giant.getTarget() == null, "It spares the town: " + giant.getTarget());
            v.removeAllEffects(); // venom from before the charm still works
            v.setHealth(v.getMaxHealth());
        }).thenIdle(60).thenExecute(() -> {
            helper.assertTrue(v.getHealth() == v.getMaxHealth() && t.id().equals(GiantSongs.town(giant)), "And goes on sparing it: " + v.getHealth() + " of " + v.getMaxHealth() + ", last hurt by " + v.getLastDamageSource());
            GiantSongs.blow(level, giant.getBoundingBox().inflate(4), t.id(), 1);
            helper.assertTrue(giant.isAlive(), "Its town's own great blow spares it");
            giant.hurt(level.damageSources().playerAttack(p), 5);
            helper.assertTrue(GiantSongs.town(giant) == null, "Striking it breaks the charm");
            GiantSongs.blow(level, giant.getBoundingBox().inflate(4), t.id(), 0.6);
            helper.assertTrue(giant.isAlive() && giant.getHealth() < giant.getMaxHealth() * 0.45, "Stonefall takes 60% of a wild one: " + giant.getHealth() + " of " + giant.getMaxHealth());
            GiantSongs.blow(level, giant.getBoundingBox().inflate(4), t.id(), 1);
            helper.assertTrue(!giant.isAlive(), "And Broken Gates kills it");
            giant.discard();
            guard.discard();
            v.discard();
            cleanUp(helper, t);
        }).thenSucceed();
    }

    // ---- farm and animals ------------------------------------------------------------------------------------------

    private static VehicleDesign starter(dev.primordia.core.civ.vehicle.VehicleStarter of) {
        return VehicleDesign.framed(of.layout(VehicleLooks.DEFAULT));
    }

    /** A vehicle of a player's own that the player drives, south, on clear ground of nobody's. */
    private static VehicleEntity driven(GameTestHelper helper, ServerPlayer p, VehicleDesign d) {
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        VehicleEntity v = Vehicles.spawn(helper.getLevel(), at, d, null, 0);
        v.setOwner(p.getUUID());
        v.setYRot(0);
        p.moveTo(v.position());
        helper.assertTrue(p.startRiding(v, true) && v.getControllingPassenger() == p, "The player drives it");
        return v;
    }

    private static void ground(GameTestHelper helper, net.minecraft.world.level.block.Block of) {
        for (BlockPos b : BlockPos.betweenClosed(-3, 0, -3, 11, 0, 11)) helper.setBlock(b, of);
        for (BlockPos b : BlockPos.betweenClosed(-3, 1, -3, 11, 9, 11)) helper.setBlock(b, net.minecraft.world.level.block.Blocks.AIR);
    }

    /** Plants without a look at the light, which is still the old one in the tick a block above was cleared: a crop would pop off in the shade of what is gone. */
    private static void crop(GameTestHelper helper, BlockPos at, net.minecraft.world.level.block.state.BlockState crop) {
        helper.getLevel().setBlock(helper.absolutePos(at), crop, net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
    }

    @GameTest(template = "floor", batch = "vehicle_farm")
    public static void aReaperCutsRipeCropsAndADrillSows(GameTestHelper helper) {
        // A rival's camp another test left beside the field would keep the driver from cutting there. This one is a batch of its own, so any camp near is a leftover.
        var rivals = dev.primordia.neoforge.tribe.RivalSavedData.get(helper.getLevel().getServer());
        BlockPos field = helper.absolutePos(new BlockPos(4, 1, 4));
        for (var r : List.copyOf(rivals.all()))
            if (Math.abs(r.camp().x() - field.getX()) < 64 && Math.abs(r.camp().z() - field.getZ()) < 64) rivals.remove(r.id());
        ground(helper, net.minecraft.world.level.block.Blocks.FARMLAND);
        lit(helper, () -> reaperWorks(helper));
    }

    /**
     * Runs once the light over the field is the open sky's. The field reaches past the test's own floor, where an earlier test may have
     * left something standing, and light is worked out on another thread: in the tick the field is cleared it can still be the old shade.
     * A crop in the shade pops off as soon as the one beside it is cut, so the reaper test failed whenever that thread was behind.
     */
    private static void lit(GameTestHelper helper, Runnable then) {
        // Not by ticks alone: 60 of them passed in a tenth of a second in CI, before that thread had come to the field.
        TestLight.settle(helper.getLevel(), helper.absolutePos(new BlockPos(-3, 0, -3)), helper.absolutePos(new BlockPos(11, 9, 11)));
        lit(helper, then, 0);
    }

    private static void lit(GameTestHelper helper, Runnable then, int waited) {
        ServerLevel level = helper.getLevel();
        // The engine says it isn't busy while its work still waits for its thread, so 60 quick ticks could pass without any light.
        TestLight.settle(level, helper.absolutePos(new BlockPos(-3, 1, -3)), helper.absolutePos(new BlockPos(11, 1, 11)));
        boolean busy = level.getLightEngine().hasLightWork();
        List<BlockPos> dark = BlockPos.betweenClosedStream(-3, 1, -3, 11, 1, 11).map(BlockPos::immutable).filter(b -> level.getRawBrightness(helper.absolutePos(b), 0) < 8).toList();
        if (!busy && dark.isEmpty()) {
            then.run();
            return;
        }
        // It never comes: say what stands in the light, instead of running out of time without a word.
        if (waited >= 60) {
            StringBuilder why = new StringBuilder();
            for (BlockPos b : dark.subList(0, Math.min(4, dark.size()))) {
                why.append(' ').append(b.toShortString()).append(" light ").append(level.getRawBrightness(helper.absolutePos(b), 0)).append(" under");
                BlockPos at = helper.absolutePos(b);
                for (int y = 0; y < 320 - at.getY(); y++) {
                    var state = level.getBlockState(at.above(y));
                    if (!state.isAir()) why.append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()).append('@').append(y);
                }
                why.append(';');
            }
            helper.fail("The field never got the sky's light: light engine busy " + busy + ", " + dark.size() + " dark, day time " + level.getDayTime() % 24000 + ", sky darkening " + level.getSkyDarken() + ":" + why);
            return;
        }
        helper.runAfterDelay(1, () -> lit(helper, then, waited + 1));
    }

    private static void reaperWorks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var wheat = (net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT;
        VehicleEntity v = driven(helper, p, starter(dev.primordia.core.civ.vehicle.VehicleStarter.FARM_WAGON));
        try {
            helper.assertTrue(v.works().size() == 2, "Both are on it: " + v.works());
            for (int x = -3; x <= 11; x++) for (int z = 5; z <= 11; z++) crop(helper, new BlockPos(x, 1, z), wheat.getStateForAge(z % 2 == 0 ? 7 : 3));
            for (int i = 0; i < 4; i++) { // up the field
                Works.forTestsStrip(level, v, p);
                v.setPos(v.getX(), v.getY(), v.getZ() + 1);
            }
            int cut = v.hold().countItem(Items.WHEAT);
            helper.assertTrue(cut == 6, "Two ripe rows 3 wide are in the hold: " + cut);
            int ripe = 0, young = 0;
            for (int x = -3; x <= 11; x++) for (int z = 5; z <= 11; z++) {
                var b = helper.getBlockState(new BlockPos(x, 1, z));
                if (wheat.isMaxAge(b)) ripe++;
                else if (b.is(wheat) && wheat.getAge(b) == 0) young++;
            }
            helper.assertTrue(young == 6 && ripe == 3 * 15 - 6, "They are planted again, and nothing unripe or beside is touched: " + young + ", " + ripe);

            ground(helper, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
            v.hold().clearContent();
            v.setPos(helper.absolutePos(new BlockPos(4, 1, 6)).getBottomCenter());
            Works.forTestsStrip(level, v, p);
            helper.assertTrue(BlockPos.betweenClosedStream(-3, 0, -3, 11, 0, 11).noneMatch(b -> helper.getBlockState(b).is(net.minecraft.world.level.block.Blocks.FARMLAND)), "With no seeds it tills nothing");
            v.hold().setItem(0, new ItemStack(Items.CARROT, 5));
            Works.forTestsStrip(level, v, p);
            long sown = BlockPos.betweenClosedStream(-3, 1, -3, 11, 1, 11).filter(b -> helper.getBlockState(b).is(net.minecraft.world.level.block.Blocks.CARROTS)).count();
            helper.assertTrue(sown == 3 && v.hold().countItem(Items.CARROT) == 2, "A strip of 3 is tilled and sown: " + sown);

            // A full hold stops it, and nothing is lost.
            ground(helper, net.minecraft.world.level.block.Blocks.FARMLAND);
            for (BlockPos b : BlockPos.betweenClosed(-3, 1, -3, 11, 1, 11)) crop(helper, b, wheat.getStateForAge(7));
            for (int i = 0; i < v.holdSlots(); i++) v.hold().setItem(i, new ItemStack(Items.STONE, 64));
            Works.forTestsStrip(level, v, p);
            helper.assertTrue(!Works.forTestsOn(v) && BlockPos.betweenClosedStream(-3, 1, -3, 11, 1, 11).allMatch(b -> wheat.isMaxAge(helper.getBlockState(b))), "With a full hold it stops and cuts nothing");

            // The driver's key turns it on and off, once a tap.
            v.hold().clearContent();
            p.jumping = true;
            Works.tick(level, v);
            Works.tick(level, v);
            helper.assertTrue(Works.forTestsOn(v), "A tap starts it, and holding the key doesn't stop it");
            p.jumping = false;
            Works.tick(level, v);
            p.jumping = true;
            Works.tick(level, v);
            p.jumping = false;
            helper.assertTrue(!Works.forTestsOn(v), "Another tap stops it");

            // Not on another player's land.
            v.hold().clearContent();
            ServerPlayer other = TestPlayers.mock(helper);
            var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.PLAYER, other.getUUID());
            for (BlockPos b : List.of(v.blockPosition(), v.blockPosition().offset(0, 0, 6), v.blockPosition().offset(-4, 0, 6), v.blockPosition().offset(4, 0, 6)))
                dev.primordia.neoforge.claim.Claims.claim(p.server, dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), b), land, 99, null);
            Works.forTestsStrip(level, v, p);
            helper.assertTrue(v.hold().isEmpty(), "It cuts nothing on someone else's land");
            dev.primordia.neoforge.claim.Claims.releaseAll(p.server, land);
        } finally {
            v.discard();
            ground(helper, net.minecraft.world.level.block.Blocks.STONE);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_saw")
    public static void aSawFellsATreeAndPlantsAnotherButNoHouse(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        ground(helper, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
        VehicleEntity v = driven(helper, p, starter(dev.primordia.core.civ.vehicle.VehicleStarter.LOGGING_WAGON));
        try {
            int far = (int) Math.floor(v.getZ() + v.length()[1] + 0.9) - helper.absolutePos(BlockPos.ZERO).getZ();
            BlockPos root = new BlockPos(4, 1, far);
            Runnable logs = () -> {
                for (int y = 0; y < 5; y++) helper.setBlock(root.above(y), net.minecraft.world.level.block.Blocks.OAK_LOG);
            };
            var leaf = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState();
            Runnable leaves = () -> {
                for (BlockPos b : BlockPos.betweenClosed(root.offset(-2, 3, -2), root.offset(2, 5, 2))) if (helper.getBlockState(b).isAir()) {
                    int d = Math.abs(b.getX() - root.getX()) + Math.abs(b.getZ() - root.getZ()) + Math.max(0, b.getY() - root.getY() - 4);
                    helper.setBlock(b, leaf.setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, Math.max(1, d)));
                }
            };
            logs.run();
            helper.assertTrue(Works.forTestsSaw(level, v, p) && v.hold().isEmpty() && helper.getBlockState(root).is(net.minecraft.world.level.block.Blocks.OAK_LOG), "A bare post is no tree");
            leaves.run();
            helper.setBlock(root.offset(-1, 1, 0), net.minecraft.world.level.block.Blocks.OAK_PLANKS);
            helper.assertTrue(Works.forTestsSaw(level, v, p) && v.hold().isEmpty(), "Nor is one with boards on it");
            helper.setBlock(root.offset(-1, 1, 0), net.minecraft.world.level.block.Blocks.AIR);
            v.hold().setItem(0, new ItemStack(Items.BIRCH_SAPLING, 1));
            v.hold().setItem(1, new ItemStack(Items.OAK_SAPLING, 1));
            helper.assertTrue(Works.forTestsSaw(level, v, p) && v.hold().countItem(Items.OAK_LOG) == 5, "A tree comes down, all its logs aboard: " + v.hold().countItem(Items.OAK_LOG));
            helper.assertTrue(helper.getBlockState(root).is(net.minecraft.world.level.block.Blocks.OAK_SAPLING) && v.hold().countItem(Items.BIRCH_SAPLING) == 1, "And a sapling of its kind stands in its place: " + helper.getBlockState(root));
            helper.assertTrue(BlockPos.betweenClosedStream(root.offset(-2, 3, -2), root.offset(2, 5, 2)).allMatch(b -> helper.getBlockState(b).isAir()), "Its leaves are gone with it");
        } finally {
            v.discard();
            ground(helper, net.minecraft.world.level.block.Blocks.STONE);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_pen")
    public static void aPenTakesAnimalsAndVillagersAndNothingIsLost(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        ground(helper, net.minecraft.world.level.block.Blocks.STONE);
        AABB near = new AABB(helper.absolutePos(new BlockPos(4, 1, 4))).inflate(14);
        level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, near).forEach(net.minecraft.world.entity.Entity::discard);
        VehicleEntity v = driven(helper, p, starter(dev.primordia.core.civ.vehicle.VehicleStarter.STOCK_WAGON));
        try {
            helper.assertTrue(v.stalls().size() == 4, "There are four places in it");
            var cow = helper.spawn(net.minecraft.world.entity.EntityType.COW, 7, 1, 4);
            cow.setCustomName(Component.literal("Daisy"));
            var folk = helper.spawn(net.minecraft.world.entity.EntityType.VILLAGER, 1, 1, 4);
            folk.setVillagerXp(33);
            var wolf = helper.spawn(net.minecraft.world.entity.EntityType.WOLF, 7, 1, 6);
            wolf.setTame(true, false);
            wolf.setOwnerUUID(UUID.randomUUID());
            helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, 1, 1, 6);
            Pens.press(level, v, p);
            helper.assertTrue(v.penned().size() == 2 && cow.isRemoved() && folk.isRemoved() && !wolf.isRemoved(), "The cow and the villager get in, and somebody else's wolf doesn't: " + v.penned().size());
            helper.assertTrue(v.seenPenned().getList("In", 10).size() == 2 && !v.seenPenned().toString().contains("Brain"), "They are seen in it");

            VehicleEntity again = Vehicles.VEHICLE.get().create(level);
            again.load(v.saveWithoutId(new CompoundTag()));
            helper.assertTrue(again.penned().equals(v.penned()), "They are saved with it");

            Pens.press(level, v, p);
            var cows = level.getEntitiesOfClass(net.minecraft.world.entity.animal.Cow.class, near);
            var people = level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, near);
            helper.assertTrue(v.penned().isEmpty() && cows.size() == 1 && cows.get(0).getCustomName().getString().equals("Daisy") && people.size() == 1 && people.get(0).getVillagerXp() == 33, "They walk out as they went in");
            helper.assertTrue(!cows.get(0).isInWall() && !v.getBoundingBox().intersects(cows.get(0).getBoundingBox()), "On clear ground beside it");

            Pens.press(level, v, p);
            helper.assertTrue(v.penned().size() == 2, "Aboard again: " + v.penned().size());
            v.discard();
            helper.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.animal.Cow.class, near).size() == 1 && level.getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, near).size() == 1, "When the vehicle is no more they are out");
        } finally {
            v.discard();
            level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, near).forEach(net.minecraft.world.entity.Entity::discard);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_trawl")
    public static void aTrawlNetFillsAsTheBoatSails(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        ground(helper, net.minecraft.world.level.block.Blocks.STONE);
        for (BlockPos b : BlockPos.betweenClosed(-3, 1, -3, 11, 3, 11)) helper.setBlock(b, b.getX() == -3 || b.getX() == 11 || b.getZ() == -3 || b.getZ() == 11 ? net.minecraft.world.level.block.Blocks.STONE : net.minecraft.world.level.block.Blocks.WATER);
        VehicleEntity v = driven(helper, p, starter(dev.primordia.core.civ.vehicle.VehicleStarter.TRAWLER));
        v.setPos(helper.absolutePos(new BlockPos(4, 3, 4)).getBottomCenter().add(0, 0.5, 0));
        helper.startSequence().thenIdle(10).thenExecute(() -> {
            helper.assertTrue(v.works().contains(dev.primordia.core.civ.vehicle.Work.TRAWL) && v.isInWater(), "It floats with its net out");
            helper.assertTrue(v.hold().isEmpty(), "Lying still it catches nothing");
            Works.forTestsHaul(v);
            v.setPos(v.getX(), v.getY(), v.getZ() + 0.4);
        }).thenWaitUntil(() -> helper.assertTrue(!v.hold().isEmpty(), "A catch comes in as it goes")).thenExecute(() -> {
            helper.assertTrue(v.hold().getItem(0).is(net.minecraft.tags.ItemTags.FISHES), "It is fish: " + v.hold().getItem(0));
            v.discard();
            ground(helper, net.minecraft.world.level.block.Blocks.STONE);
        }).thenSucceed();
    }

    // ---- roads and comfort -----------------------------------------------------------------------------------------

    @GameTest(template = "floor", batch = "vehicle_paver")
    public static void aPaverLaysARoadAndPlanksOverAGap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK;
        var bricks = net.minecraft.world.level.block.Blocks.STONE_BRICKS;
        var planks = net.minecraft.world.level.block.Blocks.OAK_PLANKS;
        var air = net.minecraft.world.level.block.Blocks.AIR;
        VehicleEntity v = driven(helper, p, starter(dev.primordia.core.civ.vehicle.VehicleStarter.ROAD_WAGON));
        // High up, where there is nothing under the ground.
        java.util.function.IntConsumer field = end -> {
            for (BlockPos b : BlockPos.betweenClosed(-2, 16, -4, 10, 20, 30)) helper.setBlock(b, air);
            for (BlockPos b : BlockPos.betweenClosed(-2, 20, -4, 10, 20, 30)) if (b.getZ() < 12 || b.getZ() >= end) helper.setBlock(b, grass);
            for (BlockPos b : BlockPos.betweenClosed(-2, 21, -4, 10, 26, 30)) helper.setBlock(b, air);
        };
        Runnable drive = () -> {
            for (double z = 4; z < 24; z += 0.5) {
                v.setPos(helper.absolutePos(new BlockPos(4, 21, 0)).getBottomCenter().add(0, 0, z));
                v.setOnGround(true);
                Works.forTestsStrip(level, v, p);
            }
        };
        java.util.function.Function<net.minecraft.world.level.block.Block, Long> count = of -> BlockPos.betweenClosedStream(-2, 20, -4, 10, 20, 30).filter(b -> helper.getBlockState(b).is(of)).count();
        try {
            field.accept(18);
            helper.setBlock(new BlockPos(4, 20, 10), net.minecraft.world.level.block.Blocks.GOLD_BLOCK);
            helper.setBlock(new BlockPos(3, 21, 9), net.minecraft.world.level.block.Blocks.SHORT_GRASS);
            v.hold().setItem(0, new ItemStack(Items.STONE_BRICKS, 64));
            v.hold().setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
            v.hold().setItem(2, new ItemStack(Items.RAIL, 5));
            drive.run();
            helper.assertTrue(count.apply(planks) == 6 * 3, "The gap of 6 is planked, 3 wide: " + count.apply(planks));
            helper.assertTrue(BlockPos.betweenClosedStream(3, 20, 18, 5, 20, 22).allMatch(b -> helper.getBlockState(b).is(bricks)) && BlockPos.betweenClosedStream(3, 20, 8, 5, 20, 11).allMatch(b -> helper.getBlockState(b).is(bricks) || b.getZ() == 10 && b.getX() == 4),
                    "There is a road 3 wide on both sides");
            helper.assertBlockPresent(net.minecraft.world.level.block.Blocks.GOLD_BLOCK, new BlockPos(4, 20, 10));
            helper.assertTrue(helper.getBlockState(new BlockPos(2, 20, 10)).is(grass) && helper.getBlockState(new BlockPos(6, 20, 20)).is(grass) && helper.getBlockState(new BlockPos(3, 21, 9)).isAir(), "Nothing beside it is touched, and the grass on it is cut");
            helper.assertTrue(v.hold().countItem(Items.OAK_PLANKS) == 64 - 18 && v.hold().countItem(Items.STONE_BRICKS) == 64 - count.apply(bricks) && v.hold().countItem(Items.DIRT) == count.apply(bricks) && v.hold().countItem(Items.RAIL) == 5,
                    "It all came from the hold, and what was dug is in it");

            field.accept(21);
            v.hold().clearContent();
            v.hold().setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
            drive.run();
            helper.assertTrue(count.apply(planks) == 0 && count.apply(bricks) == 0, "A gap of 9 is too wide, and planks lay no road: " + count.apply(planks));

            field.accept(12);
            v.hold().setItem(0, new ItemStack(Items.STONE_BRICKS, 64));
            dev.primordia.neoforge.PrimordiaConfig.VEHICLE_PAVING.set(false);
            drive.run();
            helper.assertTrue(count.apply(bricks) == 0, "The server's setting stops it");
        } finally {
            dev.primordia.neoforge.PrimordiaConfig.VEHICLE_PAVING.set(true);
            p.stopRiding();
            v.discard();
            for (BlockPos b : BlockPos.betweenClosed(-2, 16, -4, 10, 26, 30)) helper.setBlock(b, air);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "vehicle_comfort", timeoutTicks = 400)
    public static void aCaravanSleepsAndCooksAndItsCabinIsClosed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        long time = level.getDayTime();
        ground(helper, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
        VehicleEntity v = driven(helper, p, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CARAVAN));
        var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        pig.moveTo(v.position());
        level.addFreshEntity(pig);
        helper.assertTrue(pig.startRiding(v, true), "Two sit in the cabin");
        var by = level.damageSources().mobAttack(zombie);
        zombie.moveTo(v.position().add(3, 0, 0));
        float whole = v.getHealth();
        pig.hurt(by, 3);
        helper.assertTrue(pig.getHealth() == pig.getMaxHealth() && v.getHealth() < whole, "A mob's blow lands on the closed cabin: " + pig.getHealth() + ", " + v.getHealth());
        pig.hurt(level.damageSources().starve(), 1);
        helper.assertTrue(pig.getHealth() < pig.getMaxHealth(), "What no wall keeps out still hurts");
        pig.discard();

        var home = p.getRespawnPosition();
        level.setDayTime(6000);
        level.updateSkyBrightness();
        Aboard.ask(p, Aboard.Ask.SLEEP);
        helper.assertTrue(!p.isSleeping(), "Nobody sleeps by day");
        level.setDayTime(18000);
        level.updateSkyBrightness();
        Aboard.ask(p, Aboard.Ask.SLEEP);
        double[] bunk = dev.primordia.core.civ.vehicle.FrameStats.bunks(v.design().frame().layout()).get(0);
        helper.assertTrue(p.isSleeping() && p.getVehicle() == v, "By night they sleep, and are still aboard");
        v.positionRider(p);
        helper.assertTrue(Math.abs(p.getY() - v.getY() - bunk[1]) < 0.3 && Math.abs(p.getX() - v.getX() - bunk[0]) < 0.1, "They lie in the bunk: " + p.position().subtract(v.position()));
        helper.assertTrue(net.neoforged.neoforge.event.EventHooks.canEntityContinueSleeping(p, net.minecraft.world.entity.player.Player.BedSleepingProblem.NOT_POSSIBLE_HERE)
                && !net.neoforged.neoforge.event.EventHooks.canEntityContinueSleeping(p, net.minecraft.world.entity.player.Player.BedSleepingProblem.NOT_POSSIBLE_NOW), "The bunk is a bed for as long as it is night");
        helper.assertTrue(java.util.Objects.equals(home, p.getRespawnPosition()), "Their respawn stays where it was");
        p.stopSleeping();
        p.stopRiding();
        helper.assertTrue(!net.neoforged.neoforge.event.EventHooks.canEntityContinueSleeping(p, net.minecraft.world.entity.player.Player.BedSleepingProblem.NOT_POSSIBLE_HERE), "Off it there is no bed");
        level.setDayTime(time);

        v.galley().slots().setItem(0, new ItemStack(Items.RAW_IRON, 2));
        v.galley().slots().setItem(1, new ItemStack(Items.COAL, 2));
        helper.startSequence().thenIdle(100).thenExecute(() -> v.load(v.saveWithoutId(new net.minecraft.nbt.CompoundTag()))).thenIdle(115).thenExecute(() -> {
            var in = v.galley().slots();
            helper.assertTrue(in.getItem(0).getCount() == 1 && in.getItem(1).getCount() == 1 && in.getItem(2).is(Items.IRON_INGOT) && in.getItem(2).getCount() == 1,
                    "The galley has cooked one in ten seconds, saved halfway: " + in.getItem(0) + ", " + in.getItem(1) + ", " + in.getItem(2));
            v.hurt(level.damageSources().genericKill(), 10000);
            helper.assertTrue(!level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, v.getBoundingBox().inflate(4), i -> i.getItem().is(Items.IRON_INGOT)).isEmpty()
                    || dev.primordia.neoforge.civ.vehicle.VehicleSavedData.get(level.getServer()).own(p.getUUID()), "What was in it is not lost with the caravan");
        }).thenSucceed();
    }

    /** How high natural ground may be: hills and bumps a block at a time, after a level start. */
    private static int rough(int x, int z) {
        double in = Math.min(1, Math.max(0, z - 5) / 8.0);
        return 4 + (int) Math.round(in * (2.2 * Math.sin((z - 5) / 7.5) + 1.2 * Math.sin(z / 3.1 + x / 4.0) + 0.8 * Math.sin(x / 2.7 + z / 9.0)));
    }

    /** How far along rough ground a vehicle with a crew gets in so many ticks, told to drive straight on. */
    private static void overRoughGround(GameTestHelper helper, dev.primordia.core.civ.vehicle.VehicleStarter of, int ticks, double least) {
        ServerLevel level = helper.getLevel();
        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int x = -7; x <= 7; x++) for (int z = -5; z < 64; z++) for (int y = 0; y < 14; y++)
            level.setBlock(helper.absolutePos(new BlockPos(x, 40 + y, z)), y <= rough(x, z) ? grass : air, 2 | 16);
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(0, 45, 0)), starter(of), t.id(), 0);
        var guard = crew(level, p, v);
        v.crewed(false, 1);
        var to = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 45, 200));
        helper.onEachTick(() -> v.driveAt(to));
        helper.runAfterDelay(ticks, () -> {
            double far = helper.relativeVec(v.position()).z;
            guard.discard();
            v.discard();
            for (int x = -7; x <= 7; x++) for (int z = -5; z < 64; z++) for (int y = 0; y < 14; y++)
                level.setBlock(helper.absolutePos(new BlockPos(x, 40 + y, z)), air, 2 | 16);
            cleanUp(helper, t);
            helper.assertTrue(far > least, "It gets over blocks and bumps: " + of + " came " + far + " blocks in " + ticks + " ticks");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "vehicle_rough_cart", timeoutTicks = 400)
    public static void aCartDrivesOverRoughGround(GameTestHelper helper) {
        overRoughGround(helper, dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER, 300, 25);
    }

    @GameTest(template = "floor", batch = "vehicle_rough_coach", timeoutTicks = 400)
    public static void aCoachDrivesOverRoughGround(GameTestHelper helper) {
        overRoughGround(helper, dev.primordia.core.civ.vehicle.VehicleStarter.CREW_WAGON, 300, 35);
    }

    /** A cart on legs that spring, which climb the highest. */
    private static VehicleDesign sprung() {
        var l = starter(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER).layout();
        return VehicleDesign.framed(l.withModules(l.modules().stream().map(m -> dev.primordia.core.civ.vehicle.VehicleParts.spec(m).filter(x -> x.group() == dev.primordia.core.civ.vehicle.VehiclePartSpec.Group.WHEELS).isPresent() ? new dev.primordia.core.voyage.ship.ShipLayout.Placed("v_spring_leg", m.x(), m.y(), m.z(), m.turn(), m.flip()) : m)
                .filter(m -> dev.primordia.core.civ.vehicle.VehicleParts.spec(m).filter(x -> x.group() == dev.primordia.core.civ.vehicle.VehiclePartSpec.Group.TRADE).isEmpty()).toList()));
    }

    /** A crew drives south at a block of {@code of}, {@code high} blocks high and six long: whether it is on the far side of it, or never on it. */
    private static void against(GameTestHelper helper, VehicleDesign d, net.minecraft.world.level.block.state.BlockState of, int high, boolean over) {
        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        course(helper, d, of + " " + high + " high", over, at -> at.getY() == 0 ? grass : at.getZ() >= 7 && at.getZ() < 13 && at.getY() <= high ? of : air);
    }

    /** The same at a gap this wide, with nothing in it. */
    private static void overGap(GameTestHelper helper, VehicleDesign d, int wide, boolean over) {
        var grass = net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        course(helper, d, "a gap of " + wide, over, at -> at.getY() == 0 && (at.getZ() < 7 || at.getZ() >= 7 + wide) ? grass : air);
    }

    private static void course(GameTestHelper helper, VehicleDesign d, String what, boolean over, java.util.function.Function<BlockPos, net.minecraft.world.level.block.state.BlockState> land) {
        ServerLevel level = helper.getLevel();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        for (int x = -6; x <= 6; x++) for (int z = -5; z < 40; z++) for (int y = 0; y < 10; y++)
            level.setBlock(helper.absolutePos(new BlockPos(x, 40 + y, z)), land.apply(new BlockPos(x, y, z)), 2 | 16);
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, true);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(0, 41, 0)), d, t.id(), 0);
        var guard = crew(level, p, v);
        v.crewed(false, 1);
        var to = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 41, 200));
        double[] most = new double[2];
        helper.onEachTick(() -> {
            v.driveAt(to);
            most[1] = Math.max(most[1], v.getY() - v.yo);
            if (v.getY() > helper.absolutePos(new BlockPos(0, 39, 0)).getY()) most[0] = Math.max(most[0], helper.relativeVec(v.position()).z);
        });
        helper.runAfterDelay(200, () -> {
            guard.discard();
            v.discard();
            for (int x = -6; x <= 6; x++) for (int z = -5; z < 40; z++) for (int y = 0; y < 10; y++) level.setBlock(helper.absolutePos(new BlockPos(x, 40 + y, z)), air, 2 | 16);
            cleanUp(helper, t);
            helper.assertTrue(over ? most[0] > 15 : most[0] > 3 && most[0] < 11, (over ? "It gets over: " : "It is stopped: ") + what + ", came " + most[0]);
            helper.assertTrue(most[1] < 0.2, "It never jumps up: " + most[1]);
            helper.succeed();
        });
    }

    private static net.minecraft.world.level.block.state.BlockState leaves(boolean placed) {
        return net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, placed);
    }

    @GameTest(template = "floor", batch = "vehicle_bank_great", timeoutTicks = 300)
    public static void aVehicleOnGreatWheelsClimbsABank(GameTestHelper helper) {
        against(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.WAGON_STARTER), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2, true);
    }

    @GameTest(template = "floor", batch = "vehicle_bank_sprung", timeoutTicks = 300)
    public static void aVehicleOnSpringLegsClimbsThree(GameTestHelper helper) {
        against(helper, sprung(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3, true);
    }

    @GameTest(template = "floor", batch = "vehicle_bank_small", timeoutTicks = 300)
    public static void aVehicleOnPlainWheelsIsStoppedByABank(GameTestHelper helper) {
        against(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2, false);
    }

    @GameTest(template = "floor", batch = "vehicle_bank_wall", timeoutTicks = 300)
    public static void aBuiltWallStopsAVehicleThatClimbs(GameTestHelper helper) {
        against(helper, sprung(), net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState(), 2, false);
    }

    @GameTest(template = "floor", batch = "vehicle_leaves_wild", timeoutTicks = 300)
    public static void aVehicleDrivesThroughWildLeaves(GameTestHelper helper) {
        against(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER), leaves(false), 3, true);
    }

    @GameTest(template = "floor", batch = "vehicle_leaves_hedge", timeoutTicks = 300)
    public static void aHedgeStopsAVehicle(GameTestHelper helper) {
        against(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER), leaves(true), 3, false);
    }

    @GameTest(template = "floor", batch = "vehicle_gap_coach", timeoutTicks = 300)
    public static void aLongVehicleRollsOverAGap(GameTestHelper helper) {
        overGap(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CREW_WAGON), 4, true);
    }

    @GameTest(template = "floor", batch = "vehicle_gap_cart", timeoutTicks = 300)
    public static void aShortVehicleFallsIntoIt(GameTestHelper helper) {
        overGap(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER), 5, false);
    }

    /** A thin tree and a stout one, each across the way of a heavy vehicle. */
    private static net.minecraft.world.level.block.state.BlockState tree(BlockPos at, int logs) {
        int far = Math.abs(at.getX()) + Math.abs(at.getZ() - 12);
        if (at.getY() == 0) return net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState();
        if (far == 0 && at.getY() <= 4 || logs > 7 && at.getY() <= 4 && Math.abs(at.getX()) <= 1 && at.getZ() == 12) return net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();
        return at.getY() >= 4 && at.getY() <= 5 && far <= 3 ? leaves(false).setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, Math.max(1, at.getY() == 5 ? far + 1 : far)) : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    }

    @GameTest(template = "floor", batch = "vehicle_tree_thin", timeoutTicks = 300)
    public static void aHeavyVehicleSnapsAThinTree(GameTestHelper helper) {
        course(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CREW_WAGON), "a thin tree", true, at -> tree(at, 4));
    }

    @GameTest(template = "floor", batch = "vehicle_tree_stout", timeoutTicks = 300)
    public static void aStoutTreeStopsIt(GameTestHelper helper) {
        course(helper, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CREW_WAGON), "a stout tree", false, at -> tree(at, 12));
    }

    /** A body as big as they come, with these besides its legs. */
    private static dev.primordia.core.genome.Genome big(ServerPlayer p, String... arms) {
        List<dev.primordia.core.genome.PartPlacement> parts = new ArrayList<>(List.of(new dev.primordia.core.genome.PartPlacement("primordia:leg_fast", 0.5, 90, dev.primordia.core.anim.Vec3.ZERO, 3, true)));
        for (String a : arms) parts.add(new dev.primordia.core.genome.PartPlacement(a, 0.8, 90, dev.primordia.core.anim.Vec3.ZERO, 1, true));
        return dev.primordia.core.genome.GenomeEdits.reshape(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()), 2.6, 0.6).withParts(parts);
    }

    /** docs/vehicles.md, "Built around your body": a seat too small is cramped, never shut, until it is swapped for one that fits. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void aBodyTooBigForItsSeatIsCrampedAndDrivesAllTheSame(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        VehicleEntity v = driven(helper, p, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER));
        helper.assertTrue(v.fit(p) == 1, "Somebody with no creature's body fits: " + v.fit(p));
        dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(big(p)));
        p.stopRiding();
        helper.assertTrue(p.startRiding(v, true) && v.getControllingPassenger() == p, "A big body still drives it");
        helper.assertTrue(dev.primordia.core.craft.CraftRules.cramped(v.fit(p)), "But sits hunched: " + v.fit(p));
        var rider = dev.primordia.neoforge.civ.vehicle.Riders.of(p);
        var i = dev.primordia.core.civ.vehicle.VehicleCheck.of(v.design().layout(), false, rider, rider).stream().filter(x -> x.code() == dev.primordia.core.civ.vehicle.VehicleCheck.Code.CRAMPED).findFirst().orElseThrow();
        helper.assertTrue(!i.error(), "The Workshop says so, and builds it");
        v.setDesign(dev.primordia.core.civ.vehicle.PeopleCraft.cart(dev.primordia.core.civ.rival.RoadParties.Kind.TRADE, dev.primordia.core.people.WayOfLife.TANK, rider, 0), null, true);
        helper.assertTrue(!dev.primordia.core.craft.CraftRules.cramped(v.fit(p)), "One with a seat for it fits: " + v.fit(p));
        p.stopRiding();
        v.discard();
        helper.succeed();
    }

    /** Whoever is thrown from a wreck gets away as their body can: one that digs goes to ground. Alone, as a hauler next door would come for what the wrecks drop. */
    @GameTest(template = "floor", batch = "vehicle_wreck_escape", timeoutTicks = 100)
    public static void aDiggerGoesToGroundFromAWreck(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper), plain = TestPlayers.mock(helper);
        for (ServerPlayer who : List.of(p, plain)) {
            dev.primordia.neoforge.form.Forms.set(who, java.util.Optional.of(who == p ? big(who, "primordia:arm_claw") : big(who)));
            VehicleEntity v = driven(helper, who, starter(dev.primordia.core.civ.vehicle.VehicleStarter.CART_STARTER));
            v.die(helper.getLevel().damageSources().generic());
            helper.assertTrue(who.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY) == (who == p), "Only the digger is out of sight: " + who.getActiveEffects());
            v.discard();
        }
        helper.succeed();
    }

    /** One in the harness of a cart is on its own feet before it, and doesn't steer. */
    @GameTest(template = "floor", timeoutTicks = 100)
    public static void aKinPullsInTheHarness(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var d = dev.primordia.core.civ.vehicle.PeopleCraft.cart(dev.primordia.core.civ.rival.RoadParties.Kind.TRADE, dev.primordia.core.people.WayOfLife.HERD, dev.primordia.core.craft.Rider.PERSON, 0);
        VehicleEntity v = driven(helper, p, d);
        v.setOnGround(true);
        var kin = crew(helper.getLevel(), p, v);
        helper.assertTrue(v.getPassengers().size() == 2 && v.getControllingPassenger() == p && v.place(kin).pull() > 0 && v.walks(kin) && !v.walks(p), "The player steers, and the kin pulls on foot: " + v.getPassengers());
        p.stopRiding();
        kin.discard();
        v.discard();
        helper.succeed();
    }
}

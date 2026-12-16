package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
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
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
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
        if (workshop) data.addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, CityPlan.plots(1).get(0), UUID.randomUUID(), true));
        return t;
    }

    private static void cleanUp(GameTestHelper helper, Town t) {
        var server = helper.getLevel().getServer();
        TownSavedData.get(server).remove(t.id());
        var rivals = RivalCityData.get(server);
        // A test town's ring of rival cities goes too, so none is laid over the test grid.
        for (UUID city : rivals.atlas(t.id())) RivalCityWorld.forget(server, city);
        rivals.forgetTown(t.id());
    }

    private static VehicleDesign design(VehiclePart chassis, VehiclePart... parts) {
        return new VehicleDesign("Test", chassis, List.of(parts), VehicleLooks.DEFAULT);
    }

    @GameTest(template = "floor", batch = "vehicle_build", timeoutTicks = 200)
    public static void theWorkshopBuildsAVehicleForATownWithAWorkshop(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3, 1, 3)));
        var server = p.server;
        BlockPos at = new BlockPos(4, 1, 4);
        helper.setBlock(at, Vehicles.WORKSHOP.get().defaultBlockState());
        VehicleWorkshopBlockEntity be = (VehicleWorkshopBlockEntity) helper.getBlockEntity(at);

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
        var why = Vehicles.startBuild(p, be, t.id(), cart);
        helper.assertTrue(why.isEmpty(), "Built with the materials: " + why.orElse(""));
        helper.assertTrue(Vehicles.count(p, "#minecraft:planks") == 5 && Vehicles.count(p, "minecraft:stick") == 0
                && Vehicles.count(p, "minecraft:chest") == 0, "The materials were taken, any planks count");
        helper.assertTrue(be.building().isPresent() && be.remaining(helper.getLevel().getGameTime()) == VehicleRules.LIGHT_BUILD_TICKS,
                "A cart takes 2 minutes");
        helper.assertTrue(Vehicles.startBuild(p, be, t.id(), cart).isPresent(), "One build at a time");
        be.finishNow(helper.getLevel().getGameTime());

        helper.succeedWhen(() -> {
            List<VehicleEntity> vs = helper.getLevel().getEntitiesOfClass(VehicleEntity.class, new AABB(helper.absolutePos(at)).inflate(6));
            helper.assertTrue(vs.size() == 1, "The cart stands by the Workshop");
            VehicleEntity v = vs.get(0);
            helper.assertTrue(v.design().name().equals("Hauler") && t.id().equals(v.town()), "It is the town's Hauler");
            helper.assertTrue(v.getMaxHealth() == 20 && v.holdSlots() == 18, "Hull 20 and a hold of 16 cargo (2 rows)");
            helper.assertTrue(VehicleSavedData.get(server).fleet(t.id()).size() == 1, "It joins the town's fleet");

            var towns = TownSavedData.get(server);
            helper.assertTrue(!Vehicles.payUpkeep(server, t, VehicleSavedData.get(server), towns, 1), "No wealth: upkeep unpaid");
            towns.putLedger(t.id(), towns.ledger(t.id()).receive(Resource.WEALTH, 3));
            helper.assertTrue(Vehicles.payUpkeep(server, t, VehicleSavedData.get(server), towns, 1)
                    && towns.ledger(t.id()).amount(Resource.WEALTH) == 2, "1 wealth a day a vehicle");
            helper.assertTrue(Vehicles.mayUse(p, v), "Its town may use it");
            v.discard();
            helper.assertTrue(VehicleSavedData.get(server).fleet(t.id()).isEmpty(), "Gone vehicles leave the fleet");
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
        helper.assertTrue(Vehicles.cargoCapacity(copy) == 36 && Vehicles.cargoCapacity(helper.makeMockServerPlayerInLevel()) == 0, "Cargo capacity for Trade");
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
                0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        RivalCityData.get(level.getServer()).put(city);
        return city;
    }

    @GameTest(template = "floor", batch = "vehicle_siege")
    public static void aRamAtAGateAndACatapultInRangeReport(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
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
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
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
            int now = data.existing(c.id(), t.id()).map(s -> s.loyalty()).orElse(0);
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
}

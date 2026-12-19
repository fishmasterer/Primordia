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
        if (workshop) data.addBuilding(t.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, CityPlan.plots(2).get(0), UUID.randomUUID(), true));
        return t;
    }

    private static void cleanUp(GameTestHelper helper, Town t) {
        SaveCorpusWriter.snapshot(helper.getLevel().getServer()); // no-op unless writing the save corpus
        var server = helper.getLevel().getServer();
        TownSavedData.get(server).remove(t.id());
        var rivals = RivalCityData.get(server);
        // A test town's ring of rival cities goes too, so none is laid over the test grid.
        for (UUID city : rivals.atlas(t.id())) RivalCityWorld.forget(server, city);
        rivals.forgetTown(t.id());
    }

    private static VehicleDesign design(VehiclePart chassis, VehiclePart... parts) {
        return VehicleDesign.of("Test", chassis, List.of(parts), VehicleLooks.DEFAULT);
    }

    @GameTest(template = "floor", batch = "vehicle_build", timeoutTicks = 200)
    public static void theWorkshopBuildsAVehicleForATownWithAWorkshop(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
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
                0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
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

    @GameTest(template = "floor", batch = "vehicle_refit", timeoutTicks = 100)
    public static void aParkedVehicleIsRefittedForItsNewPartsOnly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        Town t = town(helper, p, true);
        BlockPos workshop = helper.absolutePos(new BlockPos(1, 1, 1));
        try {
            VehicleEntity cart = Vehicles.spawn(level, helper.absolutePos(new BlockPos(5, 1, 5)), design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE), t.id(), 0);
            cart.hold().setItem(15, new ItemStack(Items.WHEAT, 9));
            VehicleDesign catapult = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT).withName("Stone thrower");
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), catapult).isPresent(), "Refused without the new parts' materials");
            p.getInventory().add(new ItemStack(Items.OAK_LOG, 4));
            p.getInventory().add(new ItemStack(Items.REDSTONE, 8));
            p.getInventory().add(new ItemStack(Items.STRING, 6));
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), design(VehiclePart.WAGON, VehiclePart.WHEELS)).isPresent(),
                    "A refit keeps the chassis");
            var why = Vehicles.startRefit(p, workshop, t.id(), catapult);
            helper.assertTrue(why.isEmpty(), "Refit started: " + why.orElse(""));
            helper.assertTrue(Vehicles.count(p, "minecraft:redstone") == 0 && Vehicles.count(p, "#minecraft:logs") == 0,
                    "Only the catapult's materials were taken, the wheels and cart were already paid");
            helper.assertTrue(cart.refitting() && cart.refitTicksLeft() == VehicleRules.LIGHT_BUILD_TICKS / 2, "Half a build time: 1 minute");
            helper.assertTrue(Vehicles.startRefit(p, workshop, t.id(), catapult).isPresent(), "It is already in the shop");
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

    @GameTest(template = "floor", batch = "vehicle_crew", timeoutTicks = 120)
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
        helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.FOLLOW, "First whistle: follow");
        helper.assertTrue(guard.getVehicle() == v && idle.getVehicle() == null, "Only the guard boards");
        helper.runAfterDelay(60, () -> {
            // It turned round from facing away and drove up to you, stopping at the follow gap.
            double gap = Math.hypot(p.getX() - v.getX(), p.getZ() - v.getZ());
            helper.assertTrue(gap <= dev.primordia.core.civ.vehicle.CrewOrders.FOLLOW_GAP + 0.5, "The crew drove it up to you: " + gap + " blocks away");
            helper.assertTrue(Math.abs(dev.primordia.core.civ.vehicle.CrewOrders.wrap(v.getYRot() - 180)) > 45, "It turned round");
            Vehicles.whistleCrew(p, v);
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.WORK && guard.getVehicle() == v, "Second whistle: park and work it");
            Vehicles.whistleCrew(p, v);
            helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && guard.getVehicle() == null, "Third whistle: climb down");
            v.discard();
            helper.succeed();
        });
    }

    /** A crewed airship lifts to hold station over its leader, and settles to the ground once its crew climbs down. */
    @GameTest(template = "floor", batch = "vehicle_air", timeoutTicks = 200)
    public static void anAirshipFliesWithItsCrewAndSettlesWithoutOne(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(4.5, 1, 4.5));
        p.moveTo(at.x, at.y, at.z, 0, 0);
        VehicleEntity v = Vehicles.spawn(level, helper.absolutePos(new BlockPos(3, 1, 3)), design(VehiclePart.SKYCART, VehiclePart.CARGO_CRATE), null, 0);
        helper.assertTrue(v != null && v.isNoGravity() && v.getMaxHealth() == 15, "A skycart hangs from its bag");
        double ground = v.getY();
        var guard = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 1));
        guard.tame(p);
        guard.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
        dev.primordia.neoforge.work.Work.setJob(guard, dev.primordia.core.work.Job.GUARD);
        Vehicles.whistleCrew(p, v);
        helper.assertTrue(v.crewMode() == dev.primordia.core.civ.vehicle.CrewOrders.Mode.FOLLOW && guard.getVehicle() == v, "The guard crews it");
        helper.runAfterDelay(70, () -> {
            double up = v.getY() - p.getY();
            helper.assertTrue(Math.abs(up - VehicleRules.ESCORT_HEIGHT) < 1.0, "It holds station over its leader: " + up + " blocks up");
            helper.assertTrue(v.ground() == VehicleRules.Ground.AIR, "It knows it is in the air: " + v.ground());
            Vehicles.whistleCrew(p, v);
            Vehicles.whistleCrew(p, v);
            helper.assertTrue(guard.getVehicle() == null && guard.hasEffect(net.minecraft.world.effect.MobEffects.SLOW_FALLING), "The crew drifts down from it");
            helper.runAfterDelay(110, () -> {
                helper.assertTrue(v.getY() - ground < 0.6, "With nobody aboard it settles to the ground: " + (v.getY() - ground));
                v.discard();
                helper.succeed();
            });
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
}

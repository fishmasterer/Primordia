package dev.primordia.neoforge.test;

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
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.KnockOuts;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.CityEngines;
import dev.primordia.neoforge.civ.war.GuardPostBlock;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownEngines;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Vehicle sieges: a city's engines and their crews, what silences and mends them, and vehicles knocked out and repaired. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SiegeGameTests {
    private SiegeGameTests() {}

    private static final int RING = RivalCityLayout.wallRing(CitySize.TOWN);

    /** A town, and a walled rival town it besieges, its record placed on open ground far off the test grid. */
    private record Field(MinecraftServer server, ServerLevel level, ServerPlayer p, Town town, UUID city, BlockPos centre, BlockPos banner) {
        static Field of(GameTestHelper helper, int away) {
            ServerPlayer p = TestPlayers.mock(helper);
            p.setGameMode(GameType.SURVIVAL);
            ServerLevel level = helper.getLevel();
            MinecraftServer server = p.server;
            String dim = level.dimension().location().toString();
            BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
            Town t = new Town(UUID.randomUUID(), p.getUUID(), "Wheelby", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
            TownSavedData.get(server).put(t);
            var data = RivalCityData.get(server);
            UUID city = RivalCities.ensureRing(server, t).get(0);
            BlockPos centre = helper.absolutePos(new BlockPos(3, 1, 3)).offset(away, 0, 0);
            RivalCity c = TownGameTests.withTrait(data.get(city).orElseThrow(), RivalTrait.MERCHANT)
                    .grown(2, 24, List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP), Stockpile.EMPTY)
                    .at(centre.getX(), centre.getY(), centre.getZ());
            data.put(c);
            data.setShown(city, 0, CitySize.TOWN.ordinal() + 1);
            helper.assertTrue(c.size() == CitySize.TOWN, "A walled town: " + c.size());
            int half = RING + 32;
            for (int x = centre.getX() - half >> 4; x <= centre.getX() + half >> 4; x++)
                for (int z = centre.getZ() - half >> 4; z <= centre.getZ() + half >> 4; z++) level.setChunkForced(x, z, true);
            BlockPos banner = centre.offset(0, 0, -RING - 30);
            Sieges.forTestsDeclared(server, city, t.id(), dim, banner);
            return new Field(server, level, p, t, city, centre, banner);
        }

        /** {@code out} blocks outside the north gate. */
        BlockPos before(int out) {
            return centre.offset(0, 0, -RING - out);
        }

        VehicleEntity vehicle(BlockPos at, VehiclePart... parts) {
            return Vehicles.spawn(level, at, VehicleDesign.of("Test", parts[0], List.of(parts).subList(1, parts.length), VehicleLooks.DEFAULT), town.id(), 0);
        }

        void night() {
            Sieges.forTestsStep(server, city, true);
        }

        void done() {
            Sieges.forTestsForget(server, city);
            int half = RING + 32;
            for (int x = centre.getX() - half >> 4; x <= centre.getX() + half >> 4; x++)
                for (int z = centre.getZ() - half >> 4; z <= centre.getZ() + half >> 4; z++) level.setChunkForced(x, z, false);
            TownSavedData.get(server).remove(town.id());
            for (UUID c : RivalCityData.get(server).atlas(town.id())) RivalCityWorld.forget(server, c);
            RivalCityData.get(server).forgetTown(town.id());
        }
    }

    @GameTest(template = "floor", batch = "siege_engines", timeoutTicks = 400)
    public static void aCitysEnginesShootAreSilencedAndKnockedOut(GameTestHelper helper) {
        Field f = Field.of(helper, 7000);
        helper.runAfterDelay(5, () -> {
            var places = CityEngines.forTestsPlaces(f.server, f.city);
            helper.assertTrue(places.size() == 2, "Two ballistae by day: " + places);
            f.p.moveTo(f.before(8).getX() + 0.5, f.before(8).getY(), f.before(8).getZ() + 0.5);
            VehicleEntity ram = f.vehicle(f.before(10), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            List<BlockState> ground = blocks(f.level, f.before(10));
            f.night();
            places = CityEngines.forTestsPlaces(f.server, f.city);
            helper.assertTrue(places.size() == 3 && places.get(0).gate() == SiegeRules.Gate.NORTH, "One rushed by dusk, the first over the gate by the banner: " + places);
            f.night();
            helper.assertTrue(CityEngines.forTestsShown(f.level, f.city) == 3, "Three engines stand");
            CreatureEntity crew = CityEngines.forTestsCrew(f.level, f.city, places.get(0)).orElseThrow();
            int people = Sieges.forTestsDefenders(f.level, f.city).size();
            helper.assertTrue(people <= 24, "Crew and garrison are the city's own people: " + people);

            helper.assertTrue(CityEngines.forTestsShots() == 1, "The gate's ballista takes aim: " + CityEngines.forTestsShots());
            float hull = ram.getHealth();
            CityEngines.forTestsTickShots(20);
            helper.assertTrue(ram.getHealth() == hull, "It warns for a second first");
            CityEngines.forTestsTickShots(10);
            helper.assertTrue(Math.abs(hull - ram.getHealth() - EngineRules.Kind.BALLISTA.damage) < 0.01, "The bolt hits the ram, not the player nearer by: " + hull + " to " + ram.getHealth());
            helper.assertTrue(CityEngines.forTestsShots() == 0, "The shot is over");
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 0, "It has to load again");

            ram.discard();
            CityEngines.forTestsLoad(f.city);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 1, "With no vehicle about, it shoots at people on foot");
            CityEngines.forTestsTickShots(30);

            // Silenced, then its crew down, then knocked out.
            BlockPos gate = f.centre.offset(0, 0, -RING);
            Sieges.catapultHit(f.level, f.city, gate);
            CityEngines.forTestsLoad(f.city);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 0, "A catapult hit silences it");
            Sieges.catapultHit(f.level, f.city, gate);
            helper.assertTrue(!CityEngines.forTestsState(f.server, f.city, places.get(0)).out(), "Two hits don't knock it out");
            Sieges.catapultHit(f.level, f.city, gate);
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, places.get(0)).out(), "Three do");
            EngineRules.State hit = CityEngines.forTestsState(f.server, f.city, places.get(0));
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, places.get(0)).equals(hit), "Saved with the siege");
            helper.assertTrue(!CityEngines.forTestsState(f.server, f.city, places.get(1)).out(), "The next gate's is whole");
            helper.assertTrue(blocks(f.level, f.before(10)).equals(ground), "No block changed");
            crew.discard();
        });
        // The stones have stopped: the crews mend by day, not by night.
        helper.runAfterDelay(5 + EngineRules.SILENCE + 20, () -> {
            var place = CityEngines.forTestsPlaces(f.server, f.city).get(0);
            for (int i = 0; i < 70; i++) f.night();
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, place).out(), "Never mended at night");
            Sieges.forTestsStep(f.server, f.city, false); // dawn
            for (int i = 0; i < 58; i++) Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, place).out(), "Not yet after 59 seconds of day");
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(!CityEngines.forTestsState(f.server, f.city, place).out(), "Mended after 60");
            f.done();
            helper.succeed();
        });
    }

    private static List<BlockState> blocks(ServerLevel level, BlockPos at) {
        List<BlockState> out = new ArrayList<>();
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-4, -2, -4), at.offset(4, 4, 4))) out.add(level.getBlockState(b));
        return out;
    }

    @GameTest(template = "floor", batch = "siege_crew", timeoutTicks = 200)
    public static void anEngineFallsSilentWithItsCrew(GameTestHelper helper) {
        Field f = Field.of(helper, 7400);
        helper.runAfterDelay(5, () -> {
            f.p.moveTo(f.before(8).getX() + 0.5, f.before(8).getY(), f.before(8).getZ() + 0.5);
            f.night();
            f.night();
            CityEngines.forTestsTickShots(30);
            var place = CityEngines.forTestsPlaces(f.server, f.city).get(0);
            CreatureEntity crew = CityEngines.forTestsCrew(f.level, f.city, place).orElseThrow();
            CityEngines.forTestsLoad(f.city);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 1, "Crewed, it aims");
            crew.invulnerableTime = 0;
            crew.hurt(f.level.damageSources().playerAttack(f.p), 1000);
            helper.assertTrue(crew.isDowned(), "Its crew goes down");
            CityEngines.forTestsTickShots(21);
            helper.assertTrue(CityEngines.forTestsShots() == 0, "A shot not yet loosed is lost with the crew");
            CityEngines.forTestsLoad(f.city);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 0, "And it stays silent");
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_knockout", timeoutTicks = 200)
    public static void aVehicleBeatenInASiegeIsTowedHomeAndMended(GameTestHelper helper) {
        Field f = Field.of(helper, 7800);
        BlockPos workshop = new BlockPos(5, 1, 5);
        helper.setBlock(workshop, Vehicles.WORKSHOP.get().defaultBlockState());
        helper.runAfterDelay(5, () -> {
            VehicleEntity v = f.vehicle(f.before(20), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE);
            f.p.moveTo(v.position());
            f.p.startRiding(v, true);
            float health = f.p.getHealth();
            v.hurt(f.level.damageSources().generic(), 1000);
            helper.assertTrue(v.isAlive() && !v.isRemoved() && v.knockedOut(), "Knocked out, not wrecked");
            helper.assertTrue(f.p.getVehicle() == null && f.p.getHealth() == health, "Its rider is put down unhurt");
            helper.assertTrue(!f.p.startRiding(v), "Nobody boards it");
            v.invulnerableTime = 0;
            v.hurt(f.level.damageSources().generic(), 1000);
            helper.assertTrue(v.isAlive(), "And it takes no more");

            KnockOuts.forTestsTow(f.level, v);
            helper.assertTrue(v.blockPosition().closerThan(new BlockPos(f.town.hall().x(), v.getBlockY(), f.town.hall().z()), 8), "Towed home: " + v.blockPosition());
            v.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 3.5)));
            helper.assertTrue(!KnockOuts.repair(f.p, v), "Mending needs its materials");
            f.p.getInventory().add(new ItemStack(Items.OAK_PLANKS, 6));
            f.p.getInventory().add(new ItemStack(Items.STICK, 3));
            f.p.getInventory().add(new ItemStack(Items.CHEST, 1));
            helper.assertTrue(KnockOuts.repair(f.p, v) && Vehicles.count(f.p, "#minecraft:planks") == 1 && Vehicles.count(f.p, "minecraft:stick") == 0,
                    "A quarter of its cost is taken");
            helper.assertTrue(v.refitTicksLeft() == EngineRules.vehicleRepairTicks(v.design()), "It takes a while");
            v.finishRefit();
            helper.assertTrue(!v.knockedOut() && v.getHealth() == v.getMaxHealth(), "Whole again");

            // Away from any siege or raid a beaten vehicle is a wreck, as before.
            v.invulnerableTime = 0;
            v.hurt(f.level.damageSources().generic(), 1000);
            helper.assertTrue(!v.isAlive(), "Wrecked on the open road");
            f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, v.getBoundingBox().inflate(5)).forEach(net.minecraft.world.entity.Entity::discard);
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_town_engine", timeoutTicks = 100)
    public static void aTownsBallistaShootsRaiders(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos post = helper.absolutePos(new BlockPos(2, 2, 2));
        String dim = level.dimension().location().toString();
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).below(2); // the post is 3 above it; the test floor is walled in
        Town t = new Town(UUID.randomUUID(), p.getUUID(), "Boltham", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(p.server).put(t);
        level.setBlockAndUpdate(post, GuardPosts.GUARD_POST.get().defaultBlockState().setValue(GuardPostBlock.HUNG, GuardPostBlock.Hung.BALLISTA));
        helper.assertTrue(GuardPosts.kitAt(level, post, t.id()) == dev.primordia.core.civ.war.GuardRules.Kit.WATCHER, "Its guard is a Watcher");
        CreatureEntity guard = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 3, 2));
        CreatureEntity raider = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 2, 6));
        for (CreatureEntity c : List.of(guard, raider)) {
            c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            c.setHealth(c.getMaxHealth());
            c.setNoAi(true);
        }
        helper.assertTrue(!TownEngines.forTestsWork(level, t, post, guard), "Nothing to shoot at");
        raider.getPersistentData().putBoolean(TownRaids.TAG, true);
        helper.assertTrue(TownEngines.forTestsWork(level, t, post, guard), "It aims at a raider");
        helper.assertTrue(!TownEngines.forTestsWork(level, t, post, guard), "And has to load again");
        float before = raider.getHealth();
        CityEngines.forTestsTickShots(30);
        helper.assertTrue(raider.getHealth() < before, "The bolt hits: " + before + " to " + raider.getHealth());
        helper.assertTrue(guard.isAlive(), "Its guard is unhurt");
        guard.discard();
        raider.discard();
        level.setBlockAndUpdate(post, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        TownSavedData.get(p.server).remove(t.id());
        helper.succeed();
    }
}

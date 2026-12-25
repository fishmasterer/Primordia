package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.civ.war.HarbourRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.BoltThrowers;
import dev.primordia.neoforge.civ.vehicle.KnockOuts;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.war.CityEngines;
import dev.primordia.neoforge.civ.war.GuardPostBlock;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.Harbours;
import dev.primordia.neoforge.civ.war.SiegeCamp;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Vehicle sieges: a city's engines and their crews, what silences and mends them, vehicles knocked out and repaired, the siege camp, the war party's vehicles and the city's wagon. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SiegeGameTests {
    private SiegeGameTests() {}

    private static final int RING = RivalCityLayout.wallRing(CitySize.TOWN);

    /** A town, and a walled rival town it besieges, its record placed on open ground far off the test grid. */
    record Field(MinecraftServer server, ServerLevel level, ServerPlayer p, Town town, UUID city, BlockPos centre, BlockPos banner) {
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

            // Only damaged, it mends by itself by its Workshop, once it hasn't been struck for a while.
            v.invulnerableTime = 0;
            v.hurt(f.level.damageSources().generic(), v.getMaxHealth() / 2);
            float hurt = v.getHealth();
            KnockOuts.forTestsMend(f.level, v);
            helper.assertTrue(hurt < v.getMaxHealth() && v.getHealth() == hurt, "Just struck, it doesn't mend");
            v.forTestsRested();
            KnockOuts.forTestsMend(f.level, v);
            helper.assertTrue(v.getHealth() > hurt && v.getHealth() < v.getMaxHealth(), "At home it mends a little each second: " + hurt + " to " + v.getHealth());
            float some = v.getHealth();
            var home = v.position();
            v.moveTo(home.add(60, 0, 0));
            KnockOuts.forTestsMend(f.level, v);
            helper.assertTrue(v.getHealth() == some, "And not on the open road");
            v.moveTo(home);
            for (int i = 0; i < 300; i++) KnockOuts.forTestsMend(f.level, v);
            helper.assertTrue(v.getHealth() == v.getMaxHealth(), "Until it is whole");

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

    /** Gives the player the materials for a blueprint. */
    private static void pay(Field f, VehicleDesign d) {
        VehicleRules.cost(d).forEach((key, n) -> {
            var item = Vehicles.representative(key);
            for (int left = n; left > 0; left -= item.getDefaultMaxStackSize())
                f.p.getInventory().add(new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
        });
    }

    private static VehicleDesign design(VehiclePart chassis, VehiclePart... parts) {
        return VehicleDesign.of("Test", chassis, List.of(parts), VehicleLooks.DEFAULT);
    }

    private static void at(Field f, BlockPos b) {
        f.p.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
    }

    private static CreatureEntity creature(Field f, BlockPos b) {
        CreatureEntity c = Primordia.CREATURE.get().create(f.level);
        c.setGenome(Presets.ALL.get("starter").apply(f.p.getUUID()));
        c.setHealth(c.getMaxHealth());
        c.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
        c.setNoAi(true);
        f.level.addFreshEntity(c);
        return c;
    }

    @GameTest(template = "floor", batch = "siege_camp", timeoutTicks = 200)
    public static void theCampAssemblesAWarPartyOfThree(GameTestHelper helper) {
        Field f = Field.of(helper, 8200);
        helper.runAfterDelay(5, () -> {
            VehicleDesign ram = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            at(f, f.banner);
            f.p.getInventory().clearContent();
            pay(f, ram);
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "The town needs a Workshop");
            TownSavedData.get(f.server).addBuilding(f.town.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, dev.primordia.core.civ.CityPlan.plots(2).get(0), UUID.randomUUID(), true));
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, false), "Not by night");
            VehicleDesign cart = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE);
            pay(f, cart);
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, cart, true), "Not a cargo cart");
            f.p.getInventory().clearContent();
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "Not without materials");
            pay(f, ram);
            helper.assertTrue(SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "Paid for, the crews start");
            helper.assertTrue(VehicleRules.cost(ram).keySet().stream().allMatch(k -> Vehicles.count(f.p, k) == 0), "The materials are taken");
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(SiegeCamp.forTestsBuilds(f.server, f.city) == 1, "Saved with the siege");
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(SiegeCamp.forTestsBuilds(f.server, f.city) == 1, "It takes as long as at a Workshop");
            int left = SiegeCamp.forTestsView(f.p, f.banner).left().get(0);
            helper.assertTrue(left > VehicleRules.LIGHT_BUILD_TICKS - 100 && left <= VehicleRules.LIGHT_BUILD_TICKS, "Two minutes: " + left);

            // Three places, those being assembled included.
            for (int i = 0; i < 2; i++) {
                pay(f, ram);
                helper.assertTrue(SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "And another");
            }
            pay(f, ram);
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "The party is three vehicles");
            SiegeCamp.forTestsFinish(f.level, f.city);
            var made = f.level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(8, 32, 8));
            helper.assertTrue(made.size() == 3 && made.stream().allMatch(v -> f.town.id().equals(v.town())), "Three stand by the banner, the town's own: " + made.size());
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "Still three");
            VehicleEntity fourth = f.vehicle(f.before(12), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT);
            helper.assertTrue(!Sieges.inParty(f.level, fourth) && Sieges.inParty(f.level, made.get(0)), "A fourth from elsewhere does nothing");
            made.get(0).discard();
            helper.assertTrue(Sieges.inParty(f.level, fourth), "Until one of them leaves");
            made.get(1).discard();

            // The banner falls with one half built: its materials are left there.
            helper.assertTrue(SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "A place is free");
            f.done();
            var dropped = f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(4, 8, 4));
            helper.assertTrue(dropped.stream().mapToInt(e -> e.getItem().getCount()).sum() == VehicleRules.cost(ram).values().stream().mapToInt(x -> x).sum(), "What was paid lies by the banner");
            dropped.forEach(net.minecraft.world.entity.Entity::discard);
            made.get(2).discard();
            fourth.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_day", timeoutTicks = 200)
    public static void byDayTheEnginesDuelWithVehicles(GameTestHelper helper) {
        Field f = Field.of(helper, 8600);
        helper.runAfterDelay(5, () -> {
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(Sieges.forTestsDefenders(f.level, f.city).isEmpty(), "Nobody about, nobody at the engines");
            at(f, f.before(8));
            Sieges.forTestsStep(f.server, f.city, false);
            var places = CityEngines.forTestsPlaces(f.server, f.city);
            helper.assertTrue(CityEngines.forTestsShown(f.level, f.city) == places.size(), "The engines stand by day");
            var out = Sieges.forTestsDefenders(f.level, f.city);
            helper.assertTrue(!out.isEmpty() && out.stream().allMatch(c -> places.stream().anyMatch(x -> CityEngines.forTestsCrew(f.level, f.city, x).filter(y -> y == c).isPresent())),
                    "Only their crews are out: " + out.size());
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(CityEngines.forTestsShots() == 0, "They don't shoot at people by day");
            VehicleEntity v = f.vehicle(f.before(10), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT);
            float hull = v.getHealth();
            CityEngines.forTestsLoad(f.city);
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(CityEngines.forTestsShots() == 1, "But at a vehicle, crewed or not");
            CityEngines.forTestsTickShots(30);
            helper.assertTrue(v.getHealth() < hull, "And hit it");
            helper.assertTrue(Vehicles.throwCatapult(f.level, v), "The catapult finds the engine by day");
            BlockPos gate = f.centre.offset(0, 0, -RING);
            for (int i = 0; i < 3; i++) Sieges.catapultHit(f.level, f.city, gate);
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, places.get(0)).out(), "Three hits knock it out by day");
            f.night();
            f.night();
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, places.get(0)).out(), "It is out for the night's fight");
            helper.assertTrue(Sieges.forTestsDefenders(f.level, f.city).size() > out.size(), "At dusk the garrison comes out");
            v.discard();
            f.done();
            helper.assertTrue(out.stream().allMatch(c -> c.isRemoved()), "The day's crews went in");
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_chase", timeoutTicks = 300)
    public static void aCrewToldToGoForFoesLeavesItsPostAndComesBack(GameTestHelper helper) {
        Field f = Field.of(helper, 9500);
        helper.runAfterDelay(5, () -> {
            // A raider by the town's Hall, which this test puts here.
            TownSavedData towns = TownSavedData.get(f.server);
            Town was = f.town;
            BlockPos hall = f.before(24);
            towns.put(new Town(was.id(), was.leader(), was.name(), new Town.Hall(f.level.dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()),
                    was.style(), was.citizensAtFounding(), was.foundedDay(), was.level()));
            CreatureEntity foe = creature(f, f.before(6));
            foe.setNoAi(true);
            foe.getPersistentData().putBoolean(dev.primordia.neoforge.civ.war.TownRaids.TAG, true);
            VehicleEntity v = f.vehicle(f.before(36), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.BOLT_THROWER);
            at(f, f.before(38));
            CreatureEntity mate = creature(f, f.before(36));
            mate.tame(f.p);
            mate.startRiding(v, true);
            Vec3 post = v.position();
            var act = "crew:park";
            dev.primordia.neoforge.civ.vehicle.Errands.act(f.p, mate, act);
            dev.primordia.neoforge.civ.vehicle.Errands.forTestsStep(f.level, v, false);
            helper.assertTrue(!dev.primordia.neoforge.civ.vehicle.Errands.forTestsChasing(v), "Told to hold its place, it goes for nobody");
            dev.primordia.neoforge.civ.vehicle.Errands.act(f.p, mate, "crew:stance");
            helper.assertTrue(v.aggressive(), "Told to go for foes");
            dev.primordia.neoforge.civ.vehicle.Errands.act(f.p, mate, act);
            dev.primordia.neoforge.civ.vehicle.Errands.forTestsStep(f.level, v, false);
            helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Errands.forTestsChasing(v), "It goes for a raider 30 blocks off");
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(v.distanceTo(foe) < 20, "It drives into range: " + v.distanceTo(foe) + ", foe gone " + foe.isRemoved()))
                    .thenExecute(foe::discard)
                    .thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.vehicle.Errands.forTestsChasing(v)
                            && Math.hypot(v.getX() - post.x, v.getZ() - post.z) < 6, "With the foe gone it goes back to its post: " + v.position() + " to " + post))
                    .thenExecute(() -> {
                        v.discard();
                        mate.discard();
                        f.done();
                    }).thenSucceed();
        });
    }

    @GameTest(template = "floor", batch = "siege_bolts", timeoutTicks = 200)
    public static void aBoltThrowerShootsWhereItsRiderLooks(GameTestHelper helper) {
        Field f = Field.of(helper, 9000);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            f.night();
            f.night();
            CreatureEntity foe = Sieges.forTestsDefenders(f.level, f.city).get(0);
            foe.setNoAi(true);
            foe.moveTo(Vec3.atBottomCenterOf(f.before(8)));
            VehicleEntity v = f.vehicle(f.before(20), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.BOLT_THROWER);
            helper.assertTrue(!BoltThrowers.forTestsShoot(f.level, v), "Nothing without a crew");
            f.p.startRiding(v, true);
            f.p.setYRot(180); // away: the foe is to the south
            helper.assertTrue(!BoltThrowers.forTestsShoot(f.level, v), "Not behind you");
            f.p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe.getBoundingBox().getCenter());
            float health = foe.getHealth();
            helper.assertTrue(BoltThrowers.forTestsShoot(f.level, v), "Where you look");
            foe.invulnerableTime = 0;
            BoltThrowers.forTestsLand();
            helper.assertTrue(foe.getHealth() < health, "The bolt hits: " + health + " to " + foe.getHealth());
            foe.moveTo(f.before(-2).getX() + 0.5, foe.getY(), f.before(-2).getZ() + 0.5);
            f.p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe.getBoundingBox().getCenter());
            helper.assertTrue(!BoltThrowers.forTestsShoot(f.level, v), "Not past 20 blocks");

            // A companion aboard takes the nearest by itself.
            f.p.stopRiding();
            foe.moveTo(Vec3.atBottomCenterOf(f.before(8)));
            CreatureEntity mate = creature(f, f.before(20));
            mate.tame(f.p);
            f.night(); // the war party is counted anew
            foe.moveTo(Vec3.atBottomCenterOf(f.before(8)));
            mate.startRiding(v, true);
            mate.setYRot(180);
            helper.assertTrue(BoltThrowers.forTestsShoot(f.level, v), "Its crew shoots without you");
            BoltThrowers.forTestsLand();
            v.discard();
            mate.discard();
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_tower", timeoutTicks = 200)
    public static void aSiegeTowerTakesThePartyToTheWinch(GameTestHelper helper) {
        Field f = Field.of(helper, 9400);
        helper.runAfterDelay(5, () -> {
            VehicleEntity v = f.vehicle(f.before(12), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.SIEGE_TOWER);
            CreatureEntity mate = creature(f, f.before(12));
            mate.tame(f.p);
            at(f, f.before(12));
            f.night();
            helper.assertTrue(!Sieges.climb(f.p, v), "Too far from the wall");
            v.moveTo(Vec3.atBottomCenterOf(f.before(4)));
            mate.moveTo(Vec3.atBottomCenterOf(f.before(5)));
            List<BlockState> ground = blocks(f.level, f.before(4));
            helper.assertTrue(!Sieges.forTestsOpen(f.server, f.city, SiegeRules.Gate.NORTH), "The gate is shut");
            v.interact(f.p, net.minecraft.world.InteractionHand.MAIN_HAND);
            helper.assertTrue(f.p.getVehicle() == null && f.p.getZ() > f.before(0).getZ(), "Over the wall, not aboard: " + f.p.position());
            helper.assertTrue(mate.position().distanceTo(f.p.position()) < 2, "The companion came too");
            for (int i = 0; i < SiegeRules.WINCH / 20 - 1; i++) f.night();
            helper.assertTrue(!Sieges.forTestsOpen(f.server, f.city, SiegeRules.Gate.NORTH), "Not yet after 9 seconds");
            f.night();
            helper.assertTrue(Sieges.forTestsOpen(f.server, f.city, SiegeRules.Gate.NORTH), "Ten at the winch open the gate");
            helper.assertTrue(!Sieges.forTestsOpen(f.server, f.city, SiegeRules.Gate.EAST), "That one only");
            helper.assertTrue(blocks(f.level, f.before(4)).equals(ground), "No block changed");
            helper.assertTrue(!Sieges.climb(f.p, v), "Nothing to climb for now");
            v.discard();
            mate.discard();
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_strong_point", timeoutTicks = 200)
    public static void aCrewedVehicleHoldsTheSquare(GameTestHelper helper) {
        Field f = Field.of(helper, 9800);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            f.night();
            f.night();
            Sieges.forTestsSetMeter(f.server, f.city, 0.4);
            VehicleEntity v = f.vehicle(f.centre, VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.IRON_PLATING);
            f.night();
            double empty = Sieges.on(f.server, f.city).orElseThrow().meter();
            helper.assertTrue(empty < 0.4, "An empty vehicle holds nothing: " + empty);
            CreatureEntity guard = creature(f, f.centre); // one of the town's guards, not in the war party
            guard.startRiding(v, true);
            f.night();
            double held = Sieges.on(f.server, f.city).orElseThrow().meter();
            helper.assertTrue(held == empty, "Crewed, the meter doesn't fall, nor rise by itself: " + empty + " to " + held);
            v.discard();
            guard.discard();
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_two_on_one", timeoutTicks = 100)
    public static void onlyTwoEnginesAimAtOnePerson(GameTestHelper helper) {
        Field f = Field.of(helper, 10200);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            f.night();
            f.night();
            CityEngines.forTestsTickShots(40);
            at(f, f.before(8));
            var first = CityEngines.forTestsPlaces(f.server, f.city).get(0);
            CityEngines.forTestsLoad(f.city);
            CityEngines.forTestsAimed(f.city, first, f.p.getUUID(), 2);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 0, "Two are busy with you: the third holds");
            VehicleEntity v = f.vehicle(f.before(10), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 1, "It still shoots at a vehicle");
            CityEngines.forTestsTickShots(40);
            v.discard();
            CityEngines.forTestsLoad(f.city);
            CityEngines.forTestsAimed(f.city, first, f.p.getUUID(), 1);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 1, "With one, a second may");
            CityEngines.forTestsTickShots(40);
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_sortie", timeoutTicks = 200)
    public static void theCitysWarWagonComesOutAgainstARam(GameTestHelper helper) {
        Field f = Field.of(helper, 10600);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            f.night();
            f.night();
            int people = Sieges.forTestsDefenders(f.level, f.city).size();
            helper.assertTrue(Sieges.forTestsSortie(f.level, f.city).isEmpty(), "No ram, no wagon");
            VehicleEntity ram = f.vehicle(f.before(6), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM, VehiclePart.IRON_PLATING);
            f.night();
            VehicleEntity wagon = Sieges.forTestsSortie(f.level, f.city).orElseThrow();
            helper.assertTrue(Math.abs(wagon.getX() - f.centre.getX()) > RING, "Out of a side gate: " + wagon.position());
            var defenders = Sieges.forTestsDefenders(f.level, f.city);
            helper.assertTrue(wagon.getPassengers().size() == 2 && defenders.containsAll(wagon.getPassengers()) && defenders.size() == people, "Two of the garrison aboard, nobody new");
            helper.assertTrue(!Vehicles.mayUse(f.p, wagon), "Not yours to board");

            wagon.moveTo(ram.getX() + 2, ram.getY(), ram.getZ());
            float hull = ram.getHealth();
            f.night();
            helper.assertTrue(ram.getHealth() < hull, "It strikes the ram");
            ram.invulnerableTime = 0;
            hull = ram.getHealth();
            f.night();
            helper.assertTrue(ram.getHealth() == hull, "Then draws back for two seconds");

            var crew = List.copyOf(wagon.getPassengers());
            wagon.hurt(f.level.damageSources().generic(), 1000);
            helper.assertTrue(wagon.isAlive() && wagon.knockedOut() && crew.stream().allMatch(net.minecraft.world.entity.Entity::isAlive), "Knocked out, not lost, and its crew is on foot");
            f.night();
            helper.assertTrue(Sieges.forTestsSortie(f.level, f.city).orElseThrow() == wagon, "One a night");
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(wagon.isRemoved(), "Gone in at dawn");
            ram.discard();
            f.done();
            helper.succeed();
        });
    }

    /** How far outside the east gate the test's water begins. */
    private static final int QUAY = 10;

    /** Water outside the east gate, or the ground back again. */
    private static void flood(Field f, boolean wet) {
        for (int out = QUAY; out < QUAY + 26; out++) for (int a = -16; a <= 16; a++)
            f.level.setBlock(f.centre.offset(RING + out, -2, a), (wet ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.GRASS_BLOCK).defaultBlockState(), 2);
    }

    @GameTest(template = "floor", batch = "siege_harbour", timeoutTicks = 200)
    public static void aRamBoatBreaksTheHarbourChain(GameTestHelper helper) {
        Field f = Field.of(helper, 11000);
        flood(f, true); // at once: the siege looks at the water only once, and may do so within these few ticks
        helper.runAfterDelay(5, () -> {
            BlockPos chain = f.centre.offset(RING + QUAY + HarbourRules.CHAIN_OUT, 0, 0);
            at(f, f.centre.offset(RING + 2, 0, 0));
            Sieges.forTestsStep(f.server, f.city, false);
            var harbour = Harbours.forTestsHarbour(f.level, f.city).orElseThrow();
            helper.assertTrue(harbour.equals(new HarbourRules.Harbour(SiegeRules.Gate.EAST, QUAY - 1, QUAY)), "By the east gate: " + harbour);
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(Harbours.forTestsHarbour(f.level, f.city).equals(java.util.Optional.of(harbour)), "Saved with the siege");
            f.night();
            f.night();
            var places = CityEngines.forTestsPlaces(f.server, f.city);
            var docks = places.stream().filter(EngineRules.Place::onDocks).toList();
            helper.assertTrue(docks.size() == 2 && CityEngines.forTestsShown(f.level, f.city) == places.size(), "Two ballistae on the docks: " + places);
            helper.assertTrue(docks.stream().allMatch(x -> CityEngines.forTestsCrew(f.level, f.city, x).isPresent()), "With crews");
            helper.assertTrue(Harbours.forTestsChain(f.level, f.city) == 2 * HarbourRules.CHAIN_HALF + 1, "The chain is up: " + Harbours.forTestsChain(f.level, f.city));
            List<BlockState> water = blocks(f.level, chain);

            VehicleEntity boat = f.vehicle(chain.offset(5, 0, 0), VehiclePart.SKIFF, VehiclePart.OARS, VehiclePart.RAM);
            f.p.startRiding(boat, true);
            helper.assertTrue(!Vehicles.ram(f.level, boat), "Not from 5 blocks off");
            boat.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(-12, 0, 0));
            helper.assertTrue(boat.getX() > chain.getX(), "The chain stops it: " + (boat.getX() - chain.getX()));
            for (int i = 0; i < 29; i++) {
                helper.assertTrue(Vehicles.ram(f.level, boat), "It works the chain");
                boat.setHealth(boat.getMaxHealth());
                f.p.setHealth(f.p.getMaxHealth());
                f.night();
            }
            helper.assertTrue(!Sieges.forTestsOpen(f.server, f.city, SiegeRules.Gate.EAST), "Not yet after 29 seconds");
            for (int i = 0; i < 2; i++) {
                Vehicles.ram(f.level, boat);
                f.night();
            }
            helper.assertTrue(Sieges.forTestsOpen(f.server, f.city, SiegeRules.Gate.EAST), "As long as at a gate, and the gate is open");
            f.night();
            helper.assertTrue(Harbours.forTestsChain(f.level, f.city) == 0, "The chain is gone");
            helper.assertTrue(blocks(f.level, chain).equals(water), "No block changed");
            helper.assertTrue(!Vehicles.ram(f.level, boat), "Nothing left to ram");
            f.p.stopRiding();
            boat.discard();
            f.done();
            flood(f, false);
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_patrol", timeoutTicks = 200)
    public static void patrolSkiffsMeetBoatsAndABargeLandsItsParty(GameTestHelper helper) {
        Field f = Field.of(helper, 11400);
        flood(f, true); // at once: the siege looks at the water only once, and may do so within these few ticks
        helper.runAfterDelay(5, () -> {
            BlockPos quay = f.centre.offset(RING + QUAY, 0, 0);
            at(f, quay.offset(-6, 0, 0));
            f.night();
            f.night();
            int people = Sieges.forTestsDefenders(f.level, f.city).size();
            helper.assertTrue(Harbours.forTestsPatrol(f.level, f.city).isEmpty(), "No boat, no patrol");
            VehicleEntity barge = f.vehicle(quay.offset(12, 0, 0), VehiclePart.BARGE, VehiclePart.OARS, VehiclePart.SPRING_ENGINE);
            f.night();
            var patrol = Harbours.forTestsPatrol(f.level, f.city);
            var defenders = Sieges.forTestsDefenders(f.level, f.city);
            helper.assertTrue(patrol.size() == 2 && patrol.stream().allMatch(v -> v.getPassengers().size() == 1 && defenders.containsAll(v.getPassengers())) && defenders.size() == people,
                    "Two skiffs, each with one of the garrison, nobody new: " + patrol.size());
            VehicleEntity skiff = patrol.get(0);
            skiff.moveTo(barge.position());
            barge.invulnerableTime = 0;
            float hull = barge.getHealth();
            f.night();
            helper.assertTrue(barge.getHealth() < hull, "It runs into the barge");
            skiff.invulnerableTime = 0;
            skiff.hurt(f.level.damageSources().generic(), 1000);
            helper.assertTrue(skiff.isAlive() && skiff.knockedOut(), "Knocked out, not lost");

            // The landing: at the quay everyone aboard steps onto the docks; out on the water nobody does.
            CreatureEntity mate = creature(f, quay.offset(12, 0, 0));
            mate.tame(f.p);
            f.p.startRiding(barge, true);
            mate.startRiding(barge, true);
            helper.assertTrue(Harbours.landing(f.level, barge, f.p).isEmpty(), "Too far out");
            barge.moveTo(Vec3.atBottomCenterOf(quay.offset(3, 0, 0)));
            helper.assertTrue(Sieges.inParty(f.level, barge), "It has a place in the war party");
            f.p.stopRiding();
            helper.assertTrue(f.p.getX() < quay.getX() && f.level.getFluidState(f.p.blockPosition().below()).isEmpty(), "Onto the docks: " + f.p.position());
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(mate.getVehicle() == null && mate.getX() < quay.getX(), "The companion follows: " + mate.position());
                Sieges.forTestsStep(f.server, f.city, false);
                helper.assertTrue(patrol.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "The skiffs go in at dawn");
                mate.discard();
                barge.discard();
                f.done();
                flood(f, false);
                helper.succeed();
            });
        });
    }

    /** Worlds of 50 city sites to count over. One is enough to catch a break; six, which take a minute, gave the share in pull request text. */
    private static final int COAST_WORLDS = 1;

    /** Counts harbours over many city sites on the Overworld's own noise, with and without the cities that prefer the sea. No ground is loaded. */
    @GameTest(template = "floor", batch = "siege_coast", timeoutTicks = 400)
    public static void someCitiesStandByTheSea(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var settings = access.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS).getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        var shape = settings.value().noiseSettings();
        var heights = net.minecraft.world.level.LevelHeightAccessor.create(shape.minY(), shape.height());
        int sites = 0, before = 0, after = 0, moved = 0, prefer = 0;
        long longest = 0, total = 0;
        for (int world = 0; world < COAST_WORLDS; world++) {
            var random = net.minecraft.world.level.levelgen.RandomState.create(settings.value(), access.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 8100L + world);
            CoastRules.Land land = RivalCities.land(gen, random, heights);
            for (int i = 0; i < 50; i++) {
                long seed = (world * 1000L + i) * 0x9E3779B97F4A7C15L;
                int[] first = RivalCityRules.candidate(seed, RivalCityRules.BANDS.get(i % 3), 0, i * 2500, world * 2500);
                if (land.sea(first[0], first[1]) || CoastRules.wet(land, first[0], first[1])) continue; // the usual rules look elsewhere
                sites++;
                boolean had = harbour(land, first);
                if (had) before++;
                int[] now = first;
                if (CoastRules.prefers(seed)) {
                    prefer++;
                    long t = System.nanoTime();
                    int hx = i * 2500, hz = world * 2500, band = i % 3;
                    now = CoastRules.site(first, land, (x, z) -> RivalCityRules.bandAt(Math.hypot(x - hx, z - hz)).filter(RivalCityRules.BANDS.get(band)::equals).isPresent() && !land.sea(x, z)).orElse(first);
                    t = System.nanoTime() - t;
                    total += t;
                    longest = Math.max(longest, t);
                    if (now != first) moved++;
                }
                if (now == first ? had : harbour(land, now)) after++;
            }
        }
        String all = sites + " city sites: " + before + " with a harbour before, " + after + " now; " + prefer + " prefer the sea, " + moved + " found a shore, the longest look " + longest / 1_000_000 + " ms, all of them " + total / 1_000_000 + " ms";
        com.mojang.logging.LogUtils.getLogger().info("Harbours: {}", all);
        helper.assertTrue(sites > 15 * COAST_WORLDS && moved > 0 && after > before, all);
        helper.succeed();
    }

    /** Whether a city here would have a harbour by the lie of the land, read every 4 blocks. */
    private static boolean harbour(CoastRules.Land land, int[] at) {
        java.util.Map<Long, Boolean> seen = new java.util.HashMap<>();
        return HarbourRules.find((g, out, along) -> {
            int x = at[0] + g.dx * (RING + out) + (g.dx == 0 ? along : 0) >> 2, z = at[1] + g.dz * (RING + out) + (g.dz == 0 ? along : 0) >> 2;
            return seen.computeIfAbsent((long) x << 32 | z & 0xFFFFFFFFL, k -> CoastRules.wet(land, x * 4 + 2, z * 4 + 2));
        }).isPresent();
    }
}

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
import dev.primordia.core.civ.war.CampWork;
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
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.CityEngines;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.RivalArmies;
import dev.primordia.neoforge.civ.war.GuardPostBlock;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.Harbours;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.civ.war.SiegeLadders;
import dev.primordia.neoforge.civ.war.CityTroops;
import dev.primordia.neoforge.civ.war.DawnRaids;
import dev.primordia.neoforge.civ.war.HeldCities;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.civ.war.Machines;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.Storm;
import dev.primordia.neoforge.civ.war.TownEngines;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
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
        /** How many cities have stood at each distance so far. */
        private static final java.util.Map<Integer, Integer> USED = new java.util.HashMap<>();

        static Field of(GameTestHelper helper, int away) {
            ServerPlayer p = TestPlayers.mock(helper);
            p.setGameMode(GameType.SURVIVAL);
            ServerLevel level = helper.getLevel();
            // By day: these tests run a siege's nights by hand, and on a real one its own clock opens the fight between two of their steps.
            level.setDayTime(Math.floorDiv(level.getDayTime(), 24_000L) * 24_000L + 1_000);
            MinecraftServer server = p.server;
            String dim = level.dimension().location().toString();
            BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2));
            Town t = new Town(UUID.randomUUID(), p.getUUID(), "Wheelby", new Town.Hall(dim, hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
            TownSavedData.get(server).put(t);
            var data = RivalCityData.get(server);
            UUID city = RivalCities.ensureRing(server, t).get(0);
            // A test that is run again to see how often it fails (gameTestRepeat) gets ground of its own, not the roofs of the city before.
            int again = USED.merge(away, 1, Integer::sum) - 1;
            BlockPos centre = helper.absolutePos(new BlockPos(3, 1, 3)).offset(away, 0, again * 400);
            RivalCity c = TownGameTests.withTrait(data.get(city).orElseThrow(), RivalTrait.MERCHANT)
                    .grown(2, 24, List.of(TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.WORKSHOP), Stockpile.EMPTY).mustered()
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
            return Vehicles.spawn(level, onGround(level, at), VehicleDesign.of("Test", parts[0], List.of(parts).subList(1, parts.length), VehicleLooks.DEFAULT), town.id(), 0);
        }

        /** Sounds the assault if the town is still in camp, else fights a second of it. */
        void night() {
            fight(server, city);
        }

        /** The assault is called off. */
        void timeUp() {
            Storm.forTestsOver(server, city);
        }

        /** Every defender of the city that is on its feet goes down. */
        void down() {
            SiegeGameTests.down(p, city);
        }

        Sieges.Siege siege() {
            return Sieges.on(server, city).orElseThrow();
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

    /**
     * Sounds the assault on a city no town holds if the besiegers are still in camp, else fights a second of it, by day.
     * In a war between towns: a second of the night.
     */
    static void fight(MinecraftServer server, UUID city) {
        if (!Storm.forTestsOn(server, city)) Sieges.forTestsStep(server, city, true);
        else if (Sieges.on(server, city).orElseThrow().fighting()) Sieges.forTestsStep(server, city, false);
        else Storm.forTestsAssault(server, city);
    }

    static void down(ServerPlayer p, UUID city) {
        for (CreatureEntity g : Sieges.forTestsDefenders(p.serverLevel(), city)) {
            g.invulnerableTime = 0;
            g.hurt(p.serverLevel().damageSources().playerAttack(p), 100000);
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
            helper.assertTrue(places.size() == 3 && places.get(0).gate() == SiegeRules.Gate.NORTH, "One rushed by the assault, the first over the gate by the banner: " + places);
            f.night();
            helper.assertTrue(CityEngines.forTestsShown(f.level, f.city) == 3, "Three engines stand");
            CreatureEntity crew = CityEngines.forTestsCrew(f.level, f.city, places.get(0)).orElseThrow();
            int people = Sieges.forTestsDefenders(f.level, f.city).size();
            helper.assertTrue(people <= militiaToo(RivalCityData.get(f.server).get(f.city).orElseThrow().roster().size()), "Crew and garrison are the city's own people: " + people);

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
        // The stones have stopped: the crews mend between assaults, not during one.
        helper.runAfterDelay(5 + EngineRules.SILENCE + 20, () -> {
            var place = CityEngines.forTestsPlaces(f.server, f.city).get(0);
            for (int i = 0; i < 70; i++) f.night();
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, place).out(), "Never mended in a fight");
            f.timeUp();
            for (int i = 0; i < 59; i++) Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, place).out(), "Not yet after 59 seconds");
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(!CityEngines.forTestsState(f.server, f.city, place).out(), "Mended after 60");
            f.done();
            helper.succeed();
        });
    }

    /** A garrison with the militia that stands beside it. */
    static int militiaToo(int garrison) {
        return garrison + dev.primordia.core.civ.war.GuardRules.militia(garrison);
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
        BlockPos workshop = new BlockPos(3, 40, 3); // where its pad has room and is in no other test's way
        for (BlockPos b : BlockPos.betweenClosed(workshop.offset(-6, -1, -14), workshop.offset(6, -1, 4))) helper.setBlock(b, net.minecraft.world.level.block.Blocks.STONE);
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
            v.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 40, 6.5)));
            helper.assertTrue(!KnockOuts.repair(f.p, v), "Mending needs its materials");
            f.p.getInventory().add(new ItemStack(Items.OAK_PLANKS, 6));
            f.p.getInventory().add(new ItemStack(Items.STICK, 3));
            f.p.getInventory().add(new ItemStack(Items.CHEST, 1));
            helper.assertTrue(KnockOuts.repair(f.p, v) && Vehicles.count(f.p, "#minecraft:planks") == 1 && Vehicles.count(f.p, "minecraft:stick") == 0,
                    "A quarter of its cost is taken");
            helper.assertTrue(v.blockPosition().equals(helper.absolutePos(workshop.north(6))), "It is winched on to the pad: " + v.position());
            helper.assertTrue(v.refitTicksLeft() == EngineRules.vehicleRepairTicks(v.design()), "It takes a while");
            v.finishRefit();
            helper.assertTrue(!v.knockedOut() && v.getHealth() == v.getMaxHealth(), "Whole again");

            // Only damaged, it mends by itself by its Workshop, once it hasn't been struck for a while.
            v.invulnerableTime = 0;
            v.hurt(f.level.damageSources().playerAttack(f.p), v.getMaxHealth() / 2); // nothing else hurts one parked in peace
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
            v.hurt(f.level.damageSources().playerAttack(f.p), 1000);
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

    private static void knock(Field f, CreatureEntity g) {
        g.invulnerableTime = 0;
        g.hurt(f.level.damageSources().playerAttack(f.p), 100000);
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
        b = onGround(f.level, b);
        f.p.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
    }

    /**
     * A place, or the first clear one over it. A road or a city's bank laid by another test's city can raise the ground a
     * block, and somebody put inside it is out of a ballista's sight: that failed onlyTwoEnginesAimAtOnePerson now and then.
     */
    private static BlockPos onGround(ServerLevel level, BlockPos b) {
        for (int i = 0; i < 4 && !level.getBlockState(b).getCollisionShape(level, b).isEmpty(); i++) b = b.above();
        return b;
    }

    static CreatureEntity creature(Field f, BlockPos b) {
        CreatureEntity c = Primordia.CREATURE.get().create(f.level);
        c.setGenome(Presets.ALL.get("starter").apply(f.p.getUUID()));
        c.setHealth(c.getMaxHealth());
        c.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
        c.setNoAi(true);
        f.level.addFreshEntity(c);
        return c;
    }

    @GameTest(template = "floor", batch = "siege_camp", timeoutTicks = 200)
    public static void theCampAssemblesAWarPartyOfFour(GameTestHelper helper) {
        Field f = Field.of(helper, 8200);
        helper.runAfterDelay(5, () -> {
            VehicleDesign ram = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            at(f, f.banner);
            f.p.getInventory().clearContent();
            pay(f, ram);
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "The town needs a Workshop");
            TownSavedData.get(f.server).addBuilding(f.town.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, dev.primordia.core.civ.CityPlan.plots(2).get(0), UUID.randomUUID(), true));
            VehicleDesign cart = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CARGO_CRATE);
            pay(f, cart);
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, cart, true), "Not a cargo cart");
            f.p.getInventory().clearContent();
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "Not without materials");
            pay(f, ram);
            helper.assertTrue(SiegeCamp.forTestsStart(f.p, f.banner, ram, false), "Paid for, the crews start, by night too");
            helper.assertTrue(VehicleRules.cost(ram).keySet().stream().allMatch(k -> Vehicles.count(f.p, k) == 0), "The materials are taken");
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(SiegeCamp.forTestsBuilds(f.server, f.city) == 1, "Saved with the siege");
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(SiegeCamp.forTestsBuilds(f.server, f.city) == 1, "It takes as long as at a Workshop");
            int left = SiegeCamp.forTestsLeft(f.p, f.banner, 0);
            helper.assertTrue(left == VehicleRules.LIGHT_CAMP_TICKS + 20, "Two minutes for nine, and none of it done before the camp stands: " + left);

            // Four plots, those being assembled on included.
            for (int i = 0; i < 3; i++) {
                pay(f, ram);
                helper.assertTrue(SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "And another");
            }
            pay(f, ram);
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "The camp has four plots");
            SiegeCamp.forTestsFinish(f.level, f.city);
            var made = f.level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(8, 32, 8));
            helper.assertTrue(made.size() == 4 && made.stream().allMatch(v -> f.town.id().equals(v.town())), "Four stand by the banner, the town's own: " + made.size());
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "Still four");
            VehicleEntity fifth = f.vehicle(f.before(12), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT);
            helper.assertTrue(!Sieges.inParty(f.level, fifth) && Sieges.inParty(f.level, made.get(0)), "A fifth from elsewhere does nothing");
            made.get(0).discard();
            helper.assertTrue(Sieges.inParty(f.level, fifth), "Until one of them leaves");
            made.get(1).discard();

            // The banner falls with one half built: its materials are left there.
            helper.assertTrue(SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "A place is free");
            f.done();
            var dropped = f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(4, 8, 4));
            helper.assertTrue(dropped.stream().mapToInt(e -> e.getItem().getCount()).sum() == VehicleRules.cost(ram).values().stream().mapToInt(x -> x).sum(), "What was paid lies by the banner");
            dropped.forEach(net.minecraft.world.entity.Entity::discard);
            made.get(2).discard();
            made.get(3).discard();
            fifth.discard();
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
            helper.assertTrue(CityEngines.forTestsState(f.server, f.city, places.get(0)).out(), "It is out for the fight");
            helper.assertTrue(Sieges.forTestsDefenders(f.level, f.city).size() > out.size(), "At the signal the garrison comes out");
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
            helper.assertTrue(foe.getHealth() == health && Machines.forTestsPinned(foe), "Whom it aims at takes cover and is out of it for a while, unhurt: " + health + " to " + foe.getHealth());
            foe.moveTo(f.before(-2).getX() + 0.5, foe.getY(), f.before(-2).getZ() + 0.5);
            f.p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, foe.getBoundingBox().getCenter());
            helper.assertTrue(!BoltThrowers.forTestsShoot(f.level, v), "Not past 20 blocks");

            // A companion aboard takes the nearest by itself, once that one is out of cover.
            Machines.forTestsUp(foe);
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
        Sieges.forTestsInWar(f.server, f.city); // only there is a square held
        helper.runAfterDelay(5, () -> {
            f.night();
            Sieges.forTestsSetMeter(f.server, f.city, 0.4);
            VehicleEntity v = f.vehicle(f.centre, VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.IRON_PLATING);
            for (int i = 0; i < 3; i++) f.night();
            double empty = f.siege().meter();
            helper.assertTrue(empty < 0.4, "An empty vehicle holds nothing: " + empty);
            CreatureEntity guard = creature(f, f.centre); // one of the town's guards, not in the war party
            guard.startRiding(v, true);
            f.night();
            empty = f.siege().meter();
            for (int i = 0; i < 5; i++) f.night();
            helper.assertTrue(f.siege().meter() == empty, "Crewed, it holds the square, and wins nothing by itself: " + empty + " to " + f.siege().meter());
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
            helper.assertTrue(CityEngines.forTestsShots() == 1, "It still shoots at a vehicle: " + CityEngines.forTestsShots());
            CityEngines.forTestsTickShots(40);
            v.discard();
            CityEngines.forTestsLoad(f.city);
            CityEngines.forTestsAimed(f.city, first, f.p.getUUID(), 1);
            f.night();
            helper.assertTrue(CityEngines.forTestsShots() == 1, "With one, a second may: " + CityEngines.forTestsShots());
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
            helper.assertTrue(Sieges.forTestsSortie(f.level, f.city).orElseThrow() == wagon, "One an assault");
            f.timeUp();
            helper.assertTrue(wagon.isRemoved(), "Gone in when it ends");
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
            for (int i = 0; i < 19; i++) {
                helper.assertTrue(Vehicles.ram(f.level, boat), "It works the chain");
                boat.setHealth(boat.getMaxHealth());
                f.p.setHealth(f.p.getMaxHealth());
                f.night();
            }
            helper.assertTrue(!Sieges.forTestsOpen(f.server, f.city, SiegeRules.Gate.EAST), "Not yet after 19 seconds");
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
                f.timeUp();
                helper.assertTrue(patrol.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "The skiffs go in when it ends");
                mate.discard();
                barge.discard();
                f.done();
                flood(f, false);
                helper.succeed();
            });
        });
    }

    // ---- the assault: camp, gates, ladders, waves --------------------------------------------------------------

    private static void stock(Field f, int materials) {
        dev.primordia.neoforge.civ.TownStores.add(f.server, f.town.id(), dev.primordia.core.sim.Resource.MATERIALS, materials, "");
    }

    private static long stock(Field f) {
        return TownSavedData.get(f.server).ledger(f.town.id()).amount(dev.primordia.core.sim.Resource.MATERIALS);
    }

    private static void workshop(Field f) {
        TownSavedData.get(f.server).addBuilding(f.town.id(), new TownBuilding.Placed(TownBuilding.WORKSHOP, dev.primordia.core.civ.CityPlan.plots(2).get(0), UUID.randomUUID(), true));
    }

    private static void camp(Field f, int seconds) {
        for (int i = 0; i < seconds; i++) Sieges.forTestsStep(f.server, f.city, false);
    }

    @GameTest(template = "floor", batch = "siege_orders", timeoutTicks = 200)
    public static void theCampBuildsWhatTheTownOrders(GameTestHelper helper) {
        Field f = Field.of(helper, 14600);
        // The ladders are laid as an item, and a level finds no entity where the land isn't awake yet. On a busy machine that takes more than a few ticks.
        helper.startSequence().thenIdle(5).thenWaitUntil(() -> helper.assertTrue(BlockPos.betweenClosedStream(f.banner.offset(-10, 0, -10), f.banner.offset(10, 0, 10)).allMatch(f.level::isPositionEntityTicking), "Waiting for the camp's land")).thenExecute(() -> {
            at(f, f.banner);
            f.p.getInventory().clearContent();
            helper.assertTrue(!SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.LADDERS), "Ladders need the town's materials");
            stock(f, CampWork.LADDERS.materials() + CampWork.RAM.materials());
            helper.assertTrue(SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.LADDERS), "Ladders need no Workshop");
            helper.assertTrue(stock(f) == CampWork.RAM.materials(), "Paid from the stockpile: " + stock(f));
            helper.assertTrue(!SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.RAM), "A ram needs one");
            workshop(f);
            helper.assertTrue(!SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.RAM), "And its iron");
            CampWork.RAM.items().forEach((key, n) -> f.p.getInventory().add(new ItemStack(Vehicles.representative(key), n)));
            helper.assertTrue(SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.RAM) && stock(f) == 0, "Then it is begun");
            helper.assertTrue(CampWork.RAM.items().keySet().stream().allMatch(k -> Vehicles.count(f.p, k) == 0), "The iron is taken");
            helper.assertTrue(!Storm.forTestsSound(f.p, f.banner), "Nothing is ready yet");

            camp(f, 1);
            helper.assertTrue(SiegeCamp.forTestsFrame(f.city, 0) == 0 && SiegeCamp.forTestsFrame(f.city, 1) == 0, "A frame stands on each plot");
            var view = SiegeCamp.forTestsView(f.p, f.banner);
            helper.assertTrue(view.storm() && view.plots().stream().map(SiegeCamp.Plot::name).toList().equals(List.of("Ladders", "Ram")) && view.refusal().equals("wait"), "The screen shows both: " + view);
            int left = SiegeCamp.forTestsLeft(f.p, f.banner, 1);
            at(f, f.banner.offset(0, 0, -60));
            camp(f, 5);
            helper.assertTrue(SiegeCamp.forTestsLeft(f.p, f.banner, 1) == left + 100, "With nobody near the camp the work stops: " + left + " to " + SiegeCamp.forTestsLeft(f.p, f.banner, 1));
            at(f, f.banner);
            SiegeCamp.forTestsWork(f.server, f.city, CampWork.RAM.ticks() / 2);
            camp(f, 1);
            helper.assertTrue(SiegeCamp.forTestsBuilds(f.server, f.city) == 2 && SiegeCamp.forTestsFrame(f.city, 0) == 7 && SiegeCamp.forTestsFrame(f.city, 1) > 1, "The ladders are made and their rack stands; the ram has grown");
            var ladders = f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(10, 32, 10), e -> e.getItem().is(SiegeLadders.ITEM.get()));
            helper.assertTrue(ladders.stream().mapToInt(e -> e.getItem().getCount()).sum() == 2, "Two ladders lie by it: " + ladders + " by " + f.banner);

            // Struck by one of the city's engines, a quarter of the work is lost.
            left = SiegeCamp.forTestsLeft(f.p, f.banner, 1);
            Sieges.forTestsReload(f.server, f.city);
            SiegeCamp.forTestsStruck(f.level, f.city, 1);
            helper.assertTrue(SiegeCamp.forTestsLeft(f.p, f.banner, 1) == left + CampWork.RAM.ticks() / 4, "A hit sets it back, and the plots came through the save");
            SiegeCamp.forTestsWork(f.server, f.city, CampWork.RAM.ticks());
            camp(f, 1);
            var made = f.level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(8, 32, 8));
            helper.assertTrue(made.size() == 1 && made.get(0).stats().ram() && f.town.id().equals(made.get(0).town()) && SiegeCamp.forTestsFrame(f.city, 1) == -1, "The ram stands on its plot, the frame gone: " + made.size());
            helper.assertTrue(SiegeCamp.forTestsView(f.p, f.banner).refusal().isEmpty(), "The town may attack");
            ladders.forEach(net.minecraft.world.entity.Entity::discard);
            camp(f, 1);
            helper.assertTrue(SiegeCamp.forTestsFrame(f.city, 0) == 8, "The rack is bare once the ladders are taken");
            made.forEach(net.minecraft.world.entity.Entity::discard);
            f.done();
            helper.assertTrue(SiegeCamp.forTestsFrame(f.city, 0) == -1, "Nothing is left of the camp");
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "siege_camp_shot", timeoutTicks = 200)
    public static void theCitysEnginesShootAtWhatTheCampBuilds(GameTestHelper helper) {
        Field far = Field.of(helper, 15000);
        // The same siege with its banner in range of the gate's ballista.
        BlockPos banner = far.before(16);
        Sieges.forTestsDeclared(far.server, far.city, far.town.id(), far.level.dimension().location().toString(), banner);
        Field f = new Field(far.server, far.level, far.p, far.town, far.city, far.centre, banner);
        helper.runAfterDelay(5, () -> {
            at(f, f.banner);
            stock(f, 10);
            helper.assertTrue(SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.LADDERS), "Begun");
            SiegeCamp.forTestsWork(f.server, f.city, CampWork.LADDERS.ticks() / 2);
            camp(f, 1);
            camp(f, 1);
            int left = SiegeCamp.forTestsLeft(f.p, f.banner, 0);
            helper.assertTrue(CityEngines.forTestsShots() == 1, "The gate's ballista aims at the frame: " + CityEngines.forTestsShots());
            float health = f.p.getHealth();
            CityEngines.forTestsTickShots(40);
            helper.assertTrue(SiegeCamp.forTestsLeft(f.p, f.banner, 0) == left + CampWork.LADDERS.ticks() / 4, "Its bolt costs a quarter of the work");
            helper.assertTrue(f.p.getHealth() == health, "And nobody's health");
            Sieges.forTestsForget(f.server, f.city);
            helper.assertTrue(stock(f) == 10, "Called off, the materials go back to the stockpile: " + stock(f));
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_signal", timeoutTicks = 200)
    public static void theTownSoundsTheAssaultByDay(GameTestHelper helper) {
        Field f = Field.of(helper, 15400);
        helper.runAfterDelay(5, () -> {
            at(f, f.banner);
            for (int i = 0; i < 3; i++) Sieges.forTestsStep(f.server, f.city, true);
            helper.assertTrue(!f.siege().fighting(), "Night opens nothing by itself");
            helper.assertTrue(!Storm.forTestsSound(f.p, f.banner), "Nothing is ready");
            VehicleEntity ram = f.vehicle(f.banner.offset(6, 0, 0), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            ServerPlayer other = TestPlayers.mock(helper);
            other.moveTo(f.p.position());
            helper.assertTrue(!Storm.forTestsSound(other, f.banner), "Not by somebody of no town");
            helper.assertTrue(Storm.forTestsSound(f.p, f.banner), "A ram brought to the camp is enough");
            helper.assertTrue(f.siege().fighting() && !Storm.forTestsSound(f.p, f.banner), "The assault is on, once");
            Sieges.forTestsReload(f.server, f.city);
            f.p.moveTo(Vec3.atBottomCenterOf(f.before(20)));
            for (int i = 0; i < 5; i++) Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(f.siege().fighting() && !Sieges.forTestsDefenders(f.level, f.city).isEmpty(), "By day it goes on, with the garrison out");
            f.timeUp();
            helper.assertTrue(!f.siege().fighting() && Sieges.forTestsDefenders(f.level, f.city).isEmpty(), "After 15 minutes it ends as a failed night does");
            ram.discard();
            camp(f, 119);
            at(f, f.banner);
            helper.assertTrue(!Storm.forTestsSound(f.p, f.banner), "With no engine the camp has to stand 2 minutes");
            camp(f, 1);
            helper.assertTrue(Storm.forTestsSound(f.p, f.banner), "Then the party may go on foot");
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_gate", timeoutTicks = 200)
    public static void aGateHasHealth(GameTestHelper helper) {
        Field f = Field.of(helper, 15800);
        helper.runAfterDelay(5, () -> {
            SiegeRules.Gate north = SiegeRules.Gate.NORTH;
            BlockPos bars = f.centre.offset(0, 0, -RING), at = f.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, f.before(2));
            f.p.moveTo(Vec3.atBottomCenterOf(at));
            f.night();
            f.night();
            helper.assertTrue(f.siege().gate(north) == 0, "Whole, and standing at it does nothing by itself: " + f.siege().gate(north));
            // A player's blow: a quarter of it.
            f.p.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(8);
            f.p.resetAttackStrengthTicker();
            helper.assertTrue(Storm.forTestsBlow(f.p, bars), "A blow lands on the bars");
            double one = f.siege().gate(north);
            helper.assertTrue(one > 0 && one <= 2.0 / 200 + 1e-9, "A quarter of 8 at most, from 200: " + one * 200);
            // A companion with nobody to fight does the same.
            CreatureEntity mate = creature(f, at);
            mate.tame(f.p);
            f.night();
            double two = f.siege().gate(north);
            helper.assertTrue(two > one, "A companion strikes it too: " + two * 200);
            mate.discard();
            // Stones: the ballista over the gate takes them until it is out.
            for (int i = 0; i < 3; i++) Sieges.catapultHit(f.level, f.city, bars);
            helper.assertTrue(f.siege().gate(north) == two, "The engine over it takes three stones");
            Sieges.catapultHit(f.level, f.city, bars);
            helper.assertTrue(Math.abs(f.siege().gate(north) - two - 40.0 / 200) < 1e-9, "The fourth takes 40 from the gate: " + f.siege().gate(north) * 200);
            // The ram: 20 every 2 seconds.
            VehicleEntity ram = f.vehicle(f.before(2), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            f.p.startRiding(ram, true);
            double three = f.siege().gate(north);
            for (int i = 0; i < 4; i++) {
                helper.assertTrue(Vehicles.ram(f.level, ram), "The ram is at the gate");
                ram.setHealth(ram.getMaxHealth());
                f.night();
            }
            helper.assertTrue(Math.abs(f.siege().gate(north) - three - 40.0 / 200) < 1e-9, "Two blows in 4 seconds: " + (f.siege().gate(north) - three) * 200);
            // What it has lost stays lost, through a restart and an assault that failed.
            double kept = f.siege().gate(north);
            Sieges.forTestsReload(f.server, f.city);
            f.timeUp();
            helper.assertTrue(f.siege().gate(north) == kept && !f.siege().open(north), "Kept: " + f.siege().gate(north) * 200);
            f.night();
            for (int i = 0; i < 20 && !f.siege().open(north); i++) {
                Vehicles.ram(f.level, ram);
                ram.setHealth(ram.getMaxHealth());
                f.night();
            }
            helper.assertTrue(f.siege().open(north) && f.siege().gate(north) == 1 && !f.siege().open(SiegeRules.Gate.EAST), "Down at last, that one only");
            for (int dy = -4; dy <= 8; dy++) helper.assertTrue(!f.level.getBlockState(bars.above(dy)).is(Sieges.CITY_GATE.get()), "Its bars are up");
            f.p.stopRiding();
            ram.discard();
            f.done();
            helper.succeed();
        });
    }

    /** A bare stretch of the north wall, 5 high, and the block of it a ladder is held to. */
    private static BlockPos wall(Field f, boolean up) {
        return wall(f, up, 2);
    }

    /** A piece of wall on the north side, so many blocks to either side of its middle. */
    private static BlockPos wall(Field f, boolean up, int half) {
        BlockPos at = f.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, f.centre.offset(12, 0, -RING - 2)).south();
        wall(f, at, up, half);
        return at;
    }

    private static void wall(Field f, BlockPos at, boolean up, int half) {
        for (int x = -half; x <= half; x++) for (int in = 0; in < 2; in++) for (int y = 0; y < 5; y++)
            f.level.setBlockAndUpdate(at.offset(x, y, in), (up ? net.minecraft.world.level.block.Blocks.STONE_BRICKS : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
    }

    private static int rungs(Field f, BlockPos wall) {
        return (int) BlockPos.betweenClosedStream(wall.offset(-2, -2, -7), wall.offset(2, 12, -1)).map(f.level::getBlockState)
                .filter(b -> b.is(SiegeLadders.BLOCK.get()) && !b.getValue(dev.primordia.neoforge.civ.war.SiegeLadderBlock.BEFORE)).count();
    }

    private static List<dev.primordia.neoforge.civ.war.SiegeLadderEntity> seen(Field f, BlockPos wall) {
        return seen(f, wall, 10);
    }

    private static List<dev.primordia.neoforge.civ.war.SiegeLadderEntity> seen(Field f, BlockPos wall, int near) {
        return f.level.getEntitiesOfClass(dev.primordia.neoforge.civ.war.SiegeLadderEntity.class, new net.minecraft.world.phys.AABB(wall).inflate(near));
    }

    private static List<net.minecraft.world.entity.item.ItemEntity> dropped(Field f, BlockPos wall) {
        return f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(wall).inflate(4), e -> e.getItem().is(SiegeLadders.ITEM.get()));
    }

    @GameTest(template = "floor", batch = "siege_ladder", timeoutTicks = 300)
    public static void aLadderIsRaisedPushedOffAndCleanedUp(GameTestHelper helper) {
        Field f = Field.of(helper, 16200);
        var north = net.minecraft.core.Direction.NORTH;
        BlockPos stray = helper.absolutePos(new BlockPos(6, 2, 6));
        helper.runAfterDelay(5, () -> {
            BlockPos wall = wall(f, true), foot = wall.north();
            f.p.moveTo(Vec3.atBottomCenterOf(foot.north(3)));
            helper.assertTrue(!SiegeLadders.forTestsRaise(f.p, wall, north), "Not before the assault");
            f.night();
            f.night();
            helper.assertTrue(!SiegeLadders.forTestsRaise(f.p, f.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, f.before(1)), north), "Not at the gate");
            f.level.setBlockAndUpdate(foot.above(2), net.minecraft.world.level.block.Blocks.WHITE_WOOL.defaultBlockState());
            helper.assertTrue(!SiegeLadders.forTestsRaise(f.p, wall, north) && f.level.getBlockState(foot.above(2)).is(net.minecraft.world.level.block.Blocks.WHITE_WOOL) && rungs(f, wall) == 0, "Never over another block");
            f.level.setBlockAndUpdate(foot.above(2), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            helper.assertTrue(SiegeLadders.forTestsRaise(f.p, wall, north), "Against the bare wall it goes up");
            helper.assertTrue(rungs(f, wall) == 5 && f.level.getBlockState(foot.above(4)).is(net.minecraft.tags.BlockTags.CLIMBABLE) && f.level.getBlockState(foot).isAir(), "To the top, with its foot away from the wall: " + rungs(f, wall));
            helper.assertTrue(SiegeLadders.forTestsCount(f.server, f.city) == 1, "Its siege knows it");

            // A guard at its top needs 8 seconds, unless somebody is up there.
            CreatureEntity guard = Sieges.forTestsDefenders(f.level, f.city).stream().filter(e -> !e.isDowned()).findFirst().orElseThrow();
            guard.setNoAi(true);
            SiegeLadders.forTestsAtTop(f.level, f.city, guard);
            for (int i = 0; i < 7; i++) f.night();
            helper.assertTrue(rungs(f, wall) == 5, "Seven seconds are not enough");
            f.p.moveTo(guard.position().add(1, 0, 0));
            f.night();
            f.p.moveTo(Vec3.atBottomCenterOf(foot.north(6)));
            for (int i = 0; i < 7; i++) f.night();
            helper.assertTrue(rungs(f, wall) == 5, "Somebody at the top stopped it, and it began again");
            f.night();
            helper.assertTrue(rungs(f, wall) == 0 && SiegeLadders.forTestsCount(f.server, f.city) == 0, "Then it is off");
            helper.assertTrue(SiegeLadders.forTestsFallen(f.city) == 1 && dropped(f, wall).isEmpty(), "And tips over, to lie there");
            f.p.getInventory().clearContent();
            SiegeLadders.forTestsUp(f.server);
            seen(f, wall).getFirst().interact(f.p, net.minecraft.world.InteractionHand.MAIN_HAND);
            helper.assertTrue(SiegeLadders.forTestsFallen(f.city) == 0 && f.p.getInventory().countItem(SiegeLadders.ITEM.get()) == 1, "It can be picked up again");
            guard.moveTo(Vec3.atBottomCenterOf(f.centre.above()));

            // It comes through the save, and goes when the assault ends.
            helper.assertTrue(SiegeLadders.forTestsRaise(f.p, wall, north), "Raised again");
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(SiegeLadders.forTestsCount(f.server, f.city) == 1, "Saved with the siege");
            f.timeUp();
            helper.assertTrue(rungs(f, wall) == 5 && dropped(f, wall).isEmpty(), "The assault over, it still stands");
            // When the world closes.
            f.night();
            f.night();
            helper.assertTrue(rungs(f, wall) == 5 && SiegeLadders.forTestsCount(f.server, f.city) == 1, "And in the next assault");
            Sieges.stopping(f.server);
            helper.assertTrue(rungs(f, wall) == 0 && SiegeLadders.forTestsCount(f.server, f.city) == 0, "None goes into the world's save");
            Sieges.restore(f.server);
            // And when the siege is over for good.
            f.night();
            helper.assertTrue(SiegeLadders.forTestsRaise(f.p, wall, north), "And once more");
            dropped(f, wall).forEach(net.minecraft.world.entity.Entity::discard);
            f.done();
            helper.assertTrue(rungs(f, wall) == 0, "The siege over, no rung is left");
            dropped(f, wall).forEach(net.minecraft.world.entity.Entity::discard);
            wall(f, wall, false, 2);
            // One that no siege knows, as a crash could leave it, takes itself away.
            f.level.setBlockAndUpdate(stray, SiegeLadders.BLOCK.get().defaultBlockState());
            helper.runAfterDelay(80, () -> {
                helper.assertTrue(f.level.getBlockState(stray).isAir(), "A stray rung is gone");
                helper.succeed();
            });
        });
    }

    private static int guards(Field f) {
        return RivalCityData.get(f.server).get(f.city).orElseThrow().guards(WorldClock.day(f.server));
    }

    /** Whoever falls in an assault is missing in the next one, and those of a taken city who live are its garrison the day after. */
    @GameTest(template = "floor", batch = "siege_roster", timeoutTicks = 200)
    public static void whoeverFallsInAnAssaultStaysLost(GameTestHelper helper) {
        Field f = Field.of(helper, 24600);
        helper.runAfterDelay(5, () -> {
            var data = RivalCityData.get(f.server);
            int size = data.get(f.city).orElseThrow().roster().size(), before = guards(f);
            at(f, f.before(20));
            f.night();
            f.night();
            int out = Sieges.forTestsDefenders(f.level, f.city).size();
            helper.assertTrue(out >= before && Sieges.forTestsGarrison(f.city) >= before, "All of the garrison comes out: " + out + " of " + before);
            var first = Sieges.forTestsDefenders(f.level, f.city).stream().filter(e -> !e.getPersistentData().getString("PrimordiaCityRole").equals(Sieges.MILITIA)).limit(4).toList();
            for (CreatureEntity e : first) knock(f, e);
            f.night();
            helper.assertTrue(guards(f) == before, "Nothing is written down while it goes on");
            f.timeUp();
            int left = guards(f), lost = before - left;
            helper.assertTrue(!f.siege().fighting() && f.siege().meter() == 0 && lost > 0 && lost <= first.size(), first.size() + " fell, and the city lacks " + lost);
            var c = data.get(f.city).orElseThrow();
            helper.assertTrue(c.roster().size() <= size && c.guards(WorldClock.day(f.server) + 2) == c.roster().size(), "Some are dead for good, and the hurt are back in two days: " + c.roster().size() + " of " + size);
            f.night();
            f.night();
            helper.assertTrue(Sieges.forTestsGarrison(f.city) - left == Sieges.forTestsGarrison(f.city) - guards(f) && Sieges.forTestsDefenders(f.level, f.city).size() < out + 1, "Fewer come out the next time");
            f.down();
            GarrisonGameTests.fate(0, () -> Sieges.forTestsWin(f.level, f.city)); // all could die, and then nobody would be left
            var taken = data.get(f.city).orElseThrow();
            helper.assertTrue(Sieges.on(f.server, f.city).isEmpty() && RivalCities.holder(f.server, f.city).equals(java.util.Optional.of(f.town.id())), "The city is theirs");
            helper.assertTrue(taken.guards(WorldClock.day(f.server) + 1) > 0 && taken.guards(WorldClock.day(f.server) + 1) <= left, "and has a garrison the next day: " + taken.guards(WorldClock.day(f.server) + 1));
            f.done();
            helper.succeed();
        });
    }

    /** A camp's catapult takes the gate and the walls down while somebody keeps it, and a city that has eaten its last food grows weaker but opens no gate. */
    @GameTest(template = "floor", batch = "siege_blockade", timeoutTicks = 200)
    public static void aCampWearsACityDown(GameTestHelper helper) {
        Field f = Field.of(helper, 26600);
        helper.runAfterDelay(5, () -> {
            VehicleEntity catapult = f.vehicle(f.banner.offset(4, 0, 0), VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.CATAPULT);
            helper.assertTrue(Sieges.inParty(f.level, catapult), "It takes a plot");
            at(f, f.before(200));
            Sieges.forTestsCamp(f.level, f.city, 240);
            helper.assertTrue(Sieges.forTestsWalls(f.server, f.city) == 0 && !Sieges.shutIn(f.server, f.city), "Nobody is in the camp");
            at(f, f.banner.offset(2, 0, 2));
            Sieges.forTestsCamp(f.level, f.city, 300);
            double walls = Sieges.forTestsWalls(f.server, f.city), gate = f.siege().gate(SiegeRules.Gate.NORTH);
            helper.assertTrue(walls > 0 && gate > 0 && f.siege().gate(SiegeRules.Gate.EAST) == 0 && Sieges.shutIn(f.server, f.city), "Its walls and the gate before it: " + walls + ", " + gate);
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(Sieges.forTestsWalls(f.server, f.city) == walls && Sieges.shutIn(f.server, f.city), "It is saved");
            // It eats what it has, gets a day's food when nobody keeps the camp, and starves once it has nothing.
            var data = RivalCityData.get(f.server);
            int food = Sieges.forTestsFood(f.server, f.city);
            helper.assertTrue(food >= 4 && food <= 8, "Food for 4 to 8 days: " + food);
            Sieges.dayOver(f.server, data.get(f.city).orElseThrow(), true);
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(Sieges.forTestsFood(f.server, f.city) == food - 1 && !Sieges.shutIn(f.server, f.city), "A day's food is gone, and the day is counted afresh");
            Sieges.dayOver(f.server, data.get(f.city).orElseThrow(), false);
            helper.assertTrue(Sieges.forTestsFood(f.server, f.city) == food, "Carts got in");
            for (int i = 0; i < food; i++) Sieges.dayOver(f.server, data.get(f.city).orElseThrow(), true);
            helper.assertTrue(Sieges.forTestsFood(f.server, f.city) == 0 && Sieges.on(f.server, f.city).isPresent(), "It has eaten the last it had");
            int guards = guards(f), out = dev.primordia.core.civ.war.BlockadeRules.fallOut(guards);
            Sieges.dayOver(f.server, data.get(f.city).orElseThrow(), true);
            helper.assertTrue(Sieges.on(f.server, f.city).isPresent() && guards(f) == guards - out, "The weakest fall out first: " + guards(f) + " of " + guards);
            for (int i = 0; i < 3; i++) Sieges.dayOver(f.server, data.get(f.city).orElseThrow(), true);
            long later = WorldClock.day(f.server) + RivalArmies.HEALED;
            helper.assertTrue(Sieges.on(f.server, f.city).isPresent() && guards(f) == guards - 4 * out && data.get(f.city).orElseThrow().guards(later) == guards - 4 * out, "It holds out, but nobody gets up without food: " + guards(f) + " of " + guards);
            Sieges.dayOver(f.server, data.get(f.city).orElseThrow(), false);
            helper.assertTrue(data.get(f.city).orElseThrow().guards(later) == guards, "Once there is food they do");
            catapult.discard();
            f.done();
            helper.succeed();
        });
    }

    /** Walls that are worn away break open beside the gate, by night and day alike, and stand again block by block once the siege is over. */
    @GameTest(template = "floor", batch = "siege_breach", timeoutTicks = 200)
    public static void wornWallsBreakOpenAndStandAgain(GameTestHelper helper) {
        Field f = Field.of(helper, 38600);
        helper.runAfterDelay(5, () -> {
            at(f, f.banner.offset(2, 0, 2));
            // A stretch of wall east of the north gate, two thick, with a torch on it and a ditch before it.
            List<BlockPos> land = BlockPos.betweenClosedStream(f.centre.offset(4, -6, -RING - 12), f.centre.offset(20, 18, -RING + 2)).map(BlockPos::immutable).toList();
            for (BlockPos b : land) {
                int up = b.getY() - f.centre.getY(), out = f.centre.getZ() - RING - b.getZ();
                f.level.setBlockAndUpdate(b, (up <= 0 && !(up == 0 && (out == 3 || out == 4)) ? net.minecraft.world.level.block.Blocks.STONE : up >= 1 && up <= 6 && out >= 0 && out <= 1 ? net.minecraft.world.level.block.Blocks.STONE_BRICKS
                        : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
            }
            f.level.setBlockAndUpdate(f.centre.offset(12, 7, -RING), net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState());
            List<BlockState> whole = land.stream().map(f.level::getBlockState).toList();
            Sieges.forTestsWear(f.server, f.city, 0.99);
            Sieges.forTestsCamp(f.level, f.city, 1);
            helper.assertTrue(Sieges.forTestsBreach(f.server, f.city).isEmpty() && land.stream().map(f.level::getBlockState).toList().equals(whole), "Not while anything of them stands");
            Sieges.forTestsWear(f.server, f.city, 1);
            Sieges.forTestsCamp(f.level, f.city, 1);
            BlockPos middle = Sieges.forTestsBreach(f.server, f.city).orElseThrow();
            helper.assertTrue(middle.equals(f.centre.offset(12, 0, -RING)) || middle.equals(f.centre.offset(-12, 0, -RING)), "Beside the gate before the camp: " + middle);
            helper.assertTrue(middle.getX() > f.centre.getX(), "On the camp's side, or the east if it is straight before the gate");
            for (int out = -1; out <= 6; out++) for (int up = 1; up <= 2; up++) helper.assertTrue(f.level.getBlockState(middle.offset(0, up, -out)).isAir(), "A way through, " + out + " out and " + up + " up");
            helper.assertTrue(!f.level.getBlockState(middle.offset(0, 0, 3 * -1)).isAir(), "Over the ditch");
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(Sieges.forTestsBreach(f.server, f.city).filter(middle::equals).isPresent(), "It is saved");
            f.night();
            helper.assertTrue(f.siege().wayIn(), "A way in as an open gate is");
            f.timeUp();
            helper.assertTrue(Sieges.forTestsBreach(f.server, f.city).isPresent(), "It stays for the next assault");
            // Half as much again, and it breaks open on the gate's other side too.
            Sieges.forTestsWearMore(f.server, f.city, 0.99);
            Sieges.forTestsCamp(f.level, f.city, 1);
            helper.assertTrue(Sieges.forTestsSecondBreach(f.server, f.city).isEmpty(), "Not before the walls have taken that");
            BlockPos other = f.centre.offset(-12, 0, -RING);
            for (int up = 1; up <= 6; up++) f.level.setBlockAndUpdate(other.above(up), net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
            Sieges.forTestsWearMore(f.server, f.city, 1);
            Sieges.forTestsCamp(f.level, f.city, 1);
            helper.assertTrue(Sieges.forTestsSecondBreach(f.server, f.city).filter(other::equals).isPresent() && f.level.getBlockState(other.above()).isAir(), "On the other side: " + Sieges.forTestsSecondBreach(f.server, f.city));
            Sieges.forTestsReload(f.server, f.city);
            helper.assertTrue(Sieges.forTestsSecondBreach(f.server, f.city).isPresent() && Sieges.forTestsBreach(f.server, f.city).isPresent(), "Both are saved");
            // Something set down in the gap is not lost with the gap, nor what it holds.
            f.level.setBlockAndUpdate(middle.above(), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            ((net.minecraft.world.level.block.entity.ChestBlockEntity) f.level.getBlockEntity(middle.above())).setItem(0, new ItemStack(net.minecraft.world.item.Items.DIAMOND, 3));
            f.p.teleportTo(middle.getX() + 0.5, middle.getY() + 1, middle.getZ() + 0.5);
            Sieges.forTestsForget(f.server, f.city);
            helper.assertTrue(land.stream().map(f.level::getBlockState).toList().equals(whole), "The siege over, every block is as it was");
            helper.assertTrue(f.level.getBlockState(other.above(3)).is(net.minecraft.world.level.block.Blocks.STONE_BRICKS), "On the other side too");
            helper.assertTrue(f.level.noCollision(f.p), "Nobody is left in the wall: " + f.p.position());
            var fell = f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(middle).inflate(8));
            helper.assertTrue(fell.stream().filter(e -> e.getItem().is(net.minecraft.world.item.Items.DIAMOND)).mapToInt(e -> e.getItem().getCount()).sum() == 3 && fell.stream().anyMatch(e -> e.getItem().is(net.minecraft.world.item.Items.CHEST)), "The chest and what it held are dropped: " + fell);
            fell.forEach(net.minecraft.world.entity.Entity::discard);
            long today = WorldClock.day(f.server);
            helper.assertTrue(Sieges.forTestsWorn(f.server, f.city, today) == 1 && Math.abs(Sieges.forTestsWorn(f.server, f.city, today + 10) - 0.6) < 1e-9 && Sieges.forTestsWorn(f.server, f.city, today + 25) < 1e-9, "But it is weak for 25 days");
            for (BlockPos b : land) f.level.setBlockAndUpdate(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            f.done();
            helper.succeed();
        });
    }

    /** The 0.43.0 playtest: "i cant seem to put on the ladder because it says the town doesnt belong to me". With a right click, on land that is the city's. */
    @GameTest(template = "floor", batch = "siege_ladder_land", timeoutTicks = 200)
    public static void aLadderGoesUpOnTheCitysOwnLand(GameTestHelper helper) {
        Field f = Field.of(helper, 48600);
        helper.runAfterDelay(5, () -> {
            BlockPos wall = wall(f, true), foot = wall.north();
            var chunk = dev.primordia.neoforge.claim.Claims.chunk(f.level.dimension(), wall);
            var city = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.CITY, f.city);
            for (BlockPos b : List.of(wall, foot, wall.west(16), wall.east(16))) dev.primordia.neoforge.claim.Claims.claim(f.server, dev.primordia.neoforge.claim.Claims.chunk(f.level.dimension(), b), city, 0, null);
            helper.assertTrue(dev.primordia.neoforge.claim.Claims.ownerAt(f.server, f.level.dimension(), foot).filter(city::equals).isPresent(), "It is the city's: " + chunk);
            f.p.moveTo(Vec3.atBottomCenterOf(foot.north(2)));
            f.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(SiegeLadders.ITEM.get(), 4));
            click(f, wall);
            helper.assertTrue(rungs(f, wall) == 0 && f.p.getMainHandItem().getCount() == 4, "Not before the assault");
            f.night();
            f.night();
            // Nothing else of theirs goes up there.
            f.p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
            f.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.LADDER, 4));
            click(f, wall);
            helper.assertTrue(f.level.getBlockState(foot).isAir(), "A plain ladder is a block, and the land is locked");
            f.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(SiegeLadders.ITEM.get(), 4));
            click(f, wall);
            SiegeLadders.forTestsUp(f.server);
            helper.assertTrue(rungs(f, wall) == 5 && f.p.getMainHandItem().getCount() == 3, "In the assault it goes up: " + rungs(f, wall));
            helper.assertTrue(SiegeLadders.forTestsNearest(f.p).isPresent(), "And whoever is refused is shown where another can");
            // Sneaking with an empty hand takes it down again.
            f.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            f.p.setShiftKeyDown(true);
            click(f, foot.above(4));
            f.p.setShiftKeyDown(false);
            helper.assertTrue(rungs(f, wall) == 0, "Taken down again: " + rungs(f, wall));
            dev.primordia.neoforge.claim.Claims.releaseAll(f.server, city);
            f.timeUp();
            f.done();
            wall(f, wall, false, 2);
            helper.succeed();
        });
    }

    private static void click(Field f, BlockPos at) {
        f.p.gameMode.useItemOn(f.p, f.level, f.p.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(at), net.minecraft.core.Direction.NORTH, at, false));
    }

    /** The 0.43.0 playtest: "why isnt it like bannerlord where the ladder is not attached to the wall and can be pushed off?" It is swung up, can be climbed as it leans, and tips over with whoever is on it. */
    @GameTest(template = "floor", batch = "siege_ladder_leans", timeoutTicks = 900)
    public static void aLadderLeansAndFallsWithItsClimbers(GameTestHelper helper) {
        Field f = Field.of(helper, 50600);
        BlockPos[] at = {null};
        net.minecraft.world.entity.monster.Zombie[] one = {null};
        CreatureEntity[] troop = {null};
        float[] had = {0};
        helper.onEachTick(() -> {
            if (one[0] == null || one[0].isRemoved() || one[0].getY() >= at[0].getY() + 5) return;
            one[0].setYRot(0); // to the south, where the wall is
            one[0].setSpeed(0.1f);
            one[0].travel(new Vec3(0, 0, 1));
        });
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            at[0] = wall(f, true);
            f.p.moveTo(Vec3.atBottomCenterOf(at[0].north(9)));
            f.night();
            f.night();
            Sieges.forTestsDefenders(f.level, f.city).forEach(e -> e.setNoAi(true));
            f.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(SiegeLadders.ITEM.get()));
            click(f, at[0]);
            helper.assertTrue(rungs(f, at[0]) == 0 && seen(f, at[0]).size() == 1, "It is seen going up first");
        }).thenIdle(60).thenExecute(() -> {
            helper.assertTrue(rungs(f, at[0]) == 5, "Then it stands: " + rungs(f, at[0]));
            one[0] = net.minecraft.world.entity.EntityType.ZOMBIE.create(f.level);
            one[0].goalSelector.removeAllGoals(g -> true);
            one[0].targetSelector.removeAllGoals(g -> true);
            one[0].setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
            one[0].moveTo(Vec3.atBottomCenterOf(at[0].north(5)));
            f.level.addFreshEntity(one[0]);
        }).thenIdle(200).thenExecute(() -> {
            helper.assertTrue(one[0].getY() >= at[0].getY() + 5 && one[0].getZ() > at[0].getZ() - 0.5, "Walking into it gets one up and onto the wall: " + one[0].position().subtract(Vec3.atBottomCenterOf(at[0])));
            one[0].discard();
            party(f, 8);
            f.night();
            f.night();
            troop[0] = Sieges.forTestsStormers(f.city).getFirst();
            troop[0].setTarget(null);
            troop[0].moveTo(seen(f, at[0]).getFirst().position());
            f.night();
        }).thenIdle(22).thenExecute(() -> {
            helper.assertTrue(troop[0].getY() > at[0].getY() + 2 && troop[0].getZ() < at[0].getZ() - 0.8, "One of the troops is on it, before the wall: " + troop[0].position().subtract(Vec3.atBottomCenterOf(at[0])));
            had[0] = troop[0].getHealth();
            helper.assertTrue(SiegeLadders.forTestsPush(f.level, f.city, List.of(f.p)), "Pushed off");
            helper.assertTrue(rungs(f, at[0]) == 0, "Nothing is left to climb");
        }).thenIdle(12).thenExecute(() -> {
            var l = seen(f, at[0]).getFirst();
            helper.assertTrue(!l.lies() && troop[0].getZ() < at[0].getZ() - 0.8, "It is on its way down, and they with it");
        }).thenIdle(70).thenExecute(() -> {
            helper.assertTrue(seen(f, at[0]).size() == 1 && seen(f, at[0]).getFirst().lies() && SiegeLadders.forTestsFallen(f.city) == 1, "It lies on the ground");
            helper.assertTrue(troop[0].getY() < at[0].getY() + 1.5, "So is whoever was on it: " + troop[0].position().subtract(Vec3.atBottomCenterOf(at[0])) + ", " + troop[0].getHealth() + " of " + had[0]);
            f.timeUp();
            f.done();
            helper.assertTrue(seen(f, at[0]).isEmpty(), "Nothing of it stays behind");
            dropped(f, at[0]).forEach(net.minecraft.world.entity.Entity::discard);
            wall(f, at[0], false, 2);
        }).thenSucceed();
    }

    /** Half the length of a wall that nobody just walks round, or in at the gate that the test field lacks. */
    private static final int LONG = 50;

    /** The 0.43.0 playtest: "but in bannerlord, dont the troops put on the ladder?" They fetch one from the camp, carry it over, raise it and climb, and raise it again when it was pushed off. */
    @GameTest(template = "floor", batch = "siege_ladder_crew", timeoutTicks = 2400)
    public static void troopsCarryALadderToTheWallAndClimb(GameTestHelper helper) {
        Field f = Field.of(helper, 52600);
        BlockPos[] at = {null};
        VehicleEntity[] ram = {null};
        boolean[] on = {false}, carried = {false};
        java.util.Set<CreatureEntity> over = new java.util.HashSet<>();
        helper.onEachTick(() -> {
            if (!on[0]) return;
            if (helper.getTick() % 20 == 0) {
                Sieges.forTestsShut(f.server, f.city);
                f.night();
            }
            carried[0] |= seen(f, at[0], LONG).stream().anyMatch(e -> !e.lies() && e.getZ() < at[0].getZ() - 6);
            // On the ladder: high up, before the wall.
            Sieges.forTestsStormers(f.city).stream().filter(c -> c.getY() > at[0].getY() + 3 && c.getZ() < at[0].getZ() && seen(f, at[0], LONG).stream().anyMatch(l -> Math.abs(l.getX() - c.getX()) < 0.1)).forEach(over::add);
        });
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            at[0] = wall(f, true, LONG);
            f.p.moveTo(Vec3.atBottomCenterOf(at[0].north(20)));
            // A ram on its way to the gate is no reason to leave the ladder standing: nobody climbed one in the 0.44.0 game run, with 24 troops and a ram.
            ram[0] = f.vehicle(f.before(60), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            f.night();
            f.night();
            helper.assertTrue(Sieges.inParty(f.level, ram[0]), "The ram belongs to the siege");
            Sieges.forTestsDefenders(f.level, f.city).forEach(e -> { // out of reach, so that the troops only have the wall to think of, and not in one block, where they would crush each other
                e.setNoAi(true);
                e.setNoGravity(true);
                e.moveTo(Vec3.atBottomCenterOf(f.centre.offset(e.getId() % 8 * 2 - 8, 40, e.getId() / 8 % 8 * 2 - 8)));
            });
            SiegeLadders.forTestsLay(f.level, at[0].north(24), 1);
            party(f, 12);
            on[0] = true;
        }).thenWaitUntil(() -> helper.assertTrue(SiegeLadders.forTestsCount(f.server, f.city) == 1, "They raise it: " + where(f, at[0]))).thenExecute(() -> {
            helper.assertTrue(carried[0], "It is seen on its way");
            helper.assertTrue(dropped(f, at[0].north(24)).isEmpty(), "It is the one from the camp");
        }).thenWaitUntil(() -> helper.assertTrue(over.size() >= 2, "They climb it: " + over.size() + where(f, at[0]))).thenExecute(() ->
                helper.assertTrue(SiegeLadders.forTestsPush(f.level, f.city, List.of()), "Pushed off")).thenIdle(5).thenWaitUntil(() ->
                helper.assertTrue(SiegeLadders.forTestsCount(f.server, f.city) == 1, "They raise it again: " + where(f, at[0]))).thenExecute(() -> {
            on[0] = false;
            ram[0].discard();
            f.timeUp();
            f.done();
            dropped(f, at[0]).forEach(net.minecraft.world.entity.Entity::discard);
            wall(f, at[0], false, LONG);
        }).thenSucceed();
    }

    private static String where(Field f, BlockPos wall) {
        return Sieges.forTestsStormers(f.city).stream().map(c -> { Vec3 v = c.position().subtract(Vec3.atBottomCenterOf(wall)); return (int) v.x + " " + (int) v.y + " " + (int) v.z; }).toList() + ", " + seen(f, wall, LONG).stream().map(e -> e.position().subtract(Vec3.atBottomCenterOf(wall))).toList();
    }

    /** A companion comes up a ladder after its owner. */
    @GameTest(template = "floor", batch = "siege_ladder_pet", timeoutTicks = 600)
    public static void aCompanionClimbsAfterItsOwner(GameTestHelper helper) {
        Field f = Field.of(helper, 54600);
        BlockPos[] at = {null};
        CreatureEntity[] pet = {null};
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            at[0] = wall(f, true);
            f.p.moveTo(Vec3.atBottomCenterOf(at[0].north(4)));
            f.night();
            f.night();
            Sieges.forTestsDefenders(f.level, f.city).forEach(e -> e.setNoAi(true));
            helper.assertTrue(SiegeLadders.forTestsRaise(f.p, at[0], net.minecraft.core.Direction.NORTH), "A ladder stands");
            pet[0] = Primordia.CREATURE.get().create(f.level);
            pet[0].setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
            pet[0].tame(f.p);
            pet[0].setNoAi(true); // so that it can only come by the ladder
            pet[0].moveTo(seen(f, at[0]).getFirst().position());
            f.level.addFreshEntity(pet[0]);
            f.night();
        }).thenIdle(30).thenExecute(() -> {
            helper.assertTrue(pet[0].getY() < at[0].getY() + 1, "Not while they are down here");
            f.p.moveTo(Vec3.atBottomCenterOf(at[0].above(5)));
            f.night();
        }).thenIdle(15).thenExecute(() -> helper.assertTrue(pet[0].getY() > at[0].getY() + 1, "Then it is on its way up")).thenIdle(40).thenExecute(() -> {
            helper.assertTrue(pet[0].getY() >= at[0].getY() + 5, "And beside them on the wall: " + pet[0].position().subtract(Vec3.atBottomCenterOf(at[0])));
            pet[0].discard();
            f.timeUp();
            f.done();
            dropped(f, at[0]).forEach(net.minecraft.world.entity.Entity::discard);
            wall(f, at[0], false, 2);
        }).thenSucceed();
    }

    /** The besiegers' troops wait for a ram that somebody drives, and go in all at once when it is at the gate; the defenders come to that gate. */
    @GameTest(template = "floor", batch = "siege_wait", timeoutTicks = 200)
    public static void troopsWaitForTheRam(GameTestHelper helper) {
        Field f = Field.of(helper, 42600);
        helper.runAfterDelay(5, () -> {
            VehicleEntity ram = f.vehicle(f.before(30), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            at(f, f.before(30));
            f.p.startRiding(ram, true);
            party(f, 16);
            for (int i = 0; i < 4; i++) f.night();
            helper.assertTrue(!Sieges.forTestsStormers(f.city).isEmpty() && !Sieges.forTestsSentIn(f.city), "They wait for it");
            ram.moveTo(Vec3.atBottomCenterOf(f.before(3)));
            Sieges.ramAtGate(f.server, f.city, f.before(1)); // as the ram itself says it once it beats at the gate
            for (int i = 0; i < 2; i++) f.night();
            helper.assertTrue(Sieges.forTestsSentIn(f.city), "It has come up, so they go in");
            var holds = Sieges.forTestsDefenders(f.level, f.city).stream().map(e -> Sieges.forTestsHolds(f.city, e)).filter(x -> !x.isEmpty()).toList();
            helper.assertTrue(!holds.isEmpty() && holds.stream().allMatch("gate/NORTH"::equals), "The gates' guards all hold that one: " + holds);
            var line = Sieges.forTestsDefenders(f.level, f.city).stream().filter(e -> !Sieges.forTestsHolds(f.city, e).isEmpty()).toList();
            var posts = line.stream().map(Sieges::forTestsPost).toList();
            for (int i = 0; i < posts.size(); i++) for (int j = 0; j < i; j++)
                helper.assertTrue(Math.max(Math.abs(posts.get(i).getX() - posts.get(j).getX()), Math.abs(posts.get(i).getZ() - posts.get(j).getZ())) >= 2, "Each has room in the lines: " + posts);
            // One of the front falls: whoever stands behind steps up, and nobody else is sent about for it.
            BlockPos front = posts.stream().min(java.util.Comparator.comparingInt((BlockPos b) -> b.getZ()).thenComparingInt(b -> Math.abs(b.getX() - f.centre.getX()))).orElseThrow();
            CreatureEntity falls = line.get(posts.indexOf(front));
            falls.invulnerableTime = 0;
            falls.hurt(f.level.damageSources().playerAttack(f.p), 100000);
            helper.assertTrue(falls.isDowned(), "Knocked out");
            f.night();
            helper.assertTrue(line.stream().filter(e -> e != falls).map(Sieges::forTestsPost).filter(front::equals).count() == 1, "Another has its place: " + line.stream().map(Sieges::forTestsPost).toList());
            ram.discard();
            f.done();
            helper.succeed();
        });
    }

    /** With nothing on its way they go at once and one climbs a ladder over the wall. They fight on without their leader, and run one by one, to be a party again. */
    @GameTest(template = "floor", batch = "siege_climb", timeoutTicks = 500)
    public static void troopsClimbALadderAndRunOneByOne(GameTestHelper helper) {
        Field f = Field.of(helper, 44600);
        helper.runAfterDelay(5, () -> {
            BlockPos wall = wall(f, true), foot = wall.north();
            f.p.moveTo(Vec3.atBottomCenterOf(foot.north(3)));
            f.night();
            f.night();
            helper.assertTrue(SiegeLadders.forTestsRaise(f.p, wall, net.minecraft.core.Direction.NORTH), "A ladder stands");
            Sieges.forTestsDefenders(f.level, f.city).forEach(e -> e.setNoAi(true));
            party(f, 16);
            for (int i = 0; i < 3; i++) f.night();
            helper.assertTrue(Sieges.forTestsSentIn(f.city), "Nothing is on its way, so nobody waits");
            // The 0.43.0 playtest: with a way in open, a leader who flew up or went to the banner for a moment lost them all for the rest of the assault.
            Vec3 here = f.p.position();
            int out = Sieges.forTestsStormers(f.city).size();
            for (Vec3 off : List.of(new Vec3(0, 60, 0), new Vec3(0, 0, -200))) {
                f.p.setPos(here.add(off));
                for (int i = 0; i < 3; i++) f.night();
                f.p.setPos(here);
                f.night();
                helper.assertTrue(Storm.forTestsRan(f.city)[1] == 0 && Sieges.forTestsStormers(f.city).size() >= out, "They stay when their leader is away: " + off);
            }
            CreatureEntity one = Sieges.forTestsStormers(f.city).getFirst();
            one.setTarget(null);
            one.moveTo(Vec3.atBottomCenterOf(foot));
            f.night();
            helper.runAfterDelay(100, () -> {
                int ring = f.centre.getZ() - RING;
                helper.assertTrue(one.isAlive() && one.getZ() > ring, "Up and over: " + one.position() + ", the wall is at " + ring);
                helper.assertTrue(one.getHealth() == one.getMaxHealth() || one.getHealth() > 0, "And down without harm");
                var by = Sieges.forTestsDefenders(f.level, f.city).getFirst();
                // One after another falls, with a moment between them in which those who have had enough get away.
                int[] fell = {0};
                java.util.function.Consumer<Runnable> after = then -> {
                    for (int i = 0; i < 60 && !Sieges.forTestsSteady(f.city).isEmpty(); i++) {
                        CreatureEntity up = Sieges.forTestsSteady(f.city).getFirst();
                        up.invulnerableTime = 0;
                        up.hurt(f.level.damageSources().mobAttack(by), 100000);
                        fell[0]++;
                        f.night();
                    }
                    for (int i = 0; i < 16; i++) f.night(); // and those who run have got away
                    then.run();
                };
                after.accept(() -> {
                    int ran = Storm.forTestsRan(f.city)[1], left = Armies.of(f.p).map(a -> Armies.number(f.server, a)).orElse(0);
                    helper.assertTrue(fell[0] + ran == 16 && ran > 0 && ran < 12, "Most fall and the last ones run: " + fell[0] + ", " + ran);
                    helper.assertTrue(left >= ran, "Whoever ran is whole, and with the party again: " + left);
                    f.night();
                    helper.assertTrue(Sieges.forTestsStormers(f.city).isEmpty() && f.siege().fighting(), "Out of this assault, which their leader may go on with alone");
                });
                f.timeUp();
                dropped(f, wall).forEach(net.minecraft.world.entity.Entity::discard);
                f.done();
                wall(f, wall, false, 2);
                helper.succeed();
            });
        });
    }

    /** Of a large garrison only some stand there at once. The others step in as they fall, on their line, and everybody who fell is written down. */
    @GameTest(template = "floor", batch = "siege_reserves", timeoutTicks = 400)
    public static void aLargeGarrisonComesInAsOthersFall(GameTestHelper helper) {
        Field f = Field.of(helper, 46600);
        helper.runAfterDelay(5, () -> {
            var data = RivalCityData.get(f.server);
            var c = data.get(f.city).orElseThrow();
            var many = dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.at(1), java.util.Optional.empty(), 150, c.species(), RivalCityWorld.claimant(c.id()));
            data.put(c.withGarrison(List.of(many)));
            int all = data.get(f.city).orElseThrow().guards(WorldClock.day(f.server)), most = dev.primordia.core.civ.war.AssaultEnd.PLACES;
            helper.assertTrue(all == 150, "A garrison of 150: " + all);
            at(f, f.before(20));
            f.night();
            f.night();
            helper.assertTrue(Sieges.forTestsDefenders(f.level, f.city).size() <= most && Sieges.forTestsDefenders(f.level, f.city).size() > most / 2, "So many stand there at once: " + Sieges.forTestsDefenders(f.level, f.city).size());
            int fell = 0;
            for (int i = 0; i < 40 && Storm.forTestsReserve(f.city) > 0; i++) {
                for (CreatureEntity g : Sieges.forTestsDefenders(f.level, f.city).stream().filter(g -> !g.isDowned()).limit(12).toList()) {
                    knock(f, g);
                    fell++;
                }
                for (int k = 0; k < 5; k++) f.night();
                helper.assertTrue(Sieges.forTestsDefenders(f.level, f.city).size() <= most + 20, "Never many more: " + Sieges.forTestsDefenders(f.level, f.city).size());
            }
            helper.assertTrue(Storm.forTestsReserve(f.city) == 0 && fell > 50, "Others stepped in: " + fell + " fell, " + Storm.forTestsReserve(f.city) + " wait");
            f.timeUp();
            int left = data.get(f.city).orElseThrow().guards(WorldClock.day(f.server));
            helper.assertTrue(left < 130 && left > 0, "Those who were carried off are missing too: " + left);
            f.done();
            helper.succeed();
        });
    }

    /** The camp is set up first, then one thing is built after another, and faster with a party there. */
    @GameTest(template = "floor", batch = "siege_pace", timeoutTicks = 200)
    public static void moreTroopsBuildFasterOneThingAfterAnother(GameTestHelper helper) {
        Field f = Field.of(helper, 40600);
        helper.runAfterDelay(5, () -> {
            at(f, f.banner);
            stock(f, 20);
            helper.assertTrue(SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.LADDERS) && SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.LADDERS), "Two orders");
            helper.assertTrue(SiegeCamp.forTestsView(f.p, f.banner).pace() == 50, "One alone is slow");
            party(f, 159);
            Storm.forTestsCamped(f.server, f.city, 0);
            var view = SiegeCamp.forTestsView(f.p, f.banner);
            helper.assertTrue(view.pace() == 200 && view.plots().get(0).left() == 2400 + 600 && view.plots().get(1).left() == 2400 + 1200, "160 are twice as fast as 40: " + view.pace() + ", " + view.plots());
            Storm.forTestsCamped(f.server, f.city, 2400);
            int first = SiegeCamp.forTestsView(f.p, f.banner).plots().get(0).left();
            helper.assertTrue(first == 600, "The camp stands: " + first);
            f.done();
            helper.succeed();
        });
    }

    /** Gives the besiegers' leader a party of this many beside them. */
    private static dev.primordia.core.civ.war.Squad soldiers(Field f, int n, dev.primordia.core.genome.Genome body) {
        Garrisons.look(f.server, body);
        var troop = dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.tier() == 2 && !t.elite()).findFirst().orElseThrow();
        return dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.GUARD, java.util.Optional.of(troop), n, body.id(),
                new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, f.town.id()));
    }

    static void party(Field f, int n) {
        var squad = soldiers(f, n, Presets.ALL.get("starter").apply(UUID.randomUUID()));
        Armies.forTestsPut(f.server, new dev.primordia.core.civ.war.Party(UUID.randomUUID(), f.town.id(), dev.primordia.core.civ.war.Party.Leader.player(f.p.getUUID()), new dev.primordia.core.civ.war.Roster(List.of(squad)),
                dev.primordia.core.civ.war.Party.State.MARCH, f.level.dimension().location().toString(), f.p.getX(), f.p.getZ(), 100, 0, 0, dev.primordia.core.civ.war.Captives.NONE));
    }

    /** The troops of a party fight beside their leader in the city, and who falls there is lost to the party. */
    /** Those of the city's garrison that are at home, and the first stack of them. */
    private static dev.primordia.core.civ.war.Roster home(Field f) {
        return dev.primordia.core.civ.rival.Garrisons.home(RivalCityData.get(f.server).get(f.city).orElseThrow());
    }

    @GameTest(template = "floor", batch = "dawn_raid", timeoutTicks = 200)
    public static void aGarrisonRaidsACityAtDawn(GameTestHelper helper) {
        Field f = Field.of(helper, 36600);
        helper.runAfterDelay(5, () -> {
            Sieges.forTestsForget(f.server, f.city);
            var data = RivalCityData.get(f.server);
            var stock = Stockpile.EMPTY.withCap(1000).add(dev.primordia.core.sim.Resource.MATERIALS, 200);
            RivalCity c = data.get(f.city).orElseThrow();
            c = c.grown(c.level(), c.citizens(), c.buildings(), stock);
            data.put(c);
            data.put(data.standing(f.city, f.town.id(), 0));
            int theirs = c.roster().size(), relation = RivalCities.relation(f.server, c, f.town);
            helper.assertTrue(!DawnRaids.order(f.p, c, f.town), "Nobody at home can go");
            var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
            Garrisons.look(f.server, body);
            var troop = dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.tier() == 2 && !t.elite()).findFirst().orElseThrow();
            java.util.function.IntConsumer home = n -> Garrisons.forTestsPut(f.server, f.town.id(), new dev.primordia.core.civ.war.Roster(List.of(dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(),
                    dev.primordia.core.civ.war.Squad.Rank.GUARD, java.util.Optional.of(troop), n, body.id(), new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, f.town.id())))));

            home.accept(1);
            helper.assertTrue(DawnRaids.order(f.p, c, f.town) && !DawnRaids.order(f.p, c, f.town) && DawnRaids.callOff(f.p, c, f.town) && DawnRaids.ordered(f.server, f.town.id()).isEmpty(), "Ordered once, and called off");
            DawnRaids.dawn(f.server, f.town);
            helper.assertTrue(data.get(f.city).orElseThrow().roster().size() == theirs, "So nobody went");
            helper.assertTrue(DawnRaids.order(f.p, c, f.town), "Ordered again");
            DawnRaids.dawn(f.server, f.town);
            RivalCity held = data.get(f.city).orElseThrow();
            helper.assertTrue(held.stock().equals(stock) && RivalCities.relation(f.server, held, f.town) <= relation - 30, "One guard is beaten off, and the city is angry: " + RivalCities.relation(f.server, held, f.town));

            // With most of its army on the road, only those at home count, and only they can fall.
            RivalCity whole = held;
            double all = DawnRaids.guards(f.server, whole);
            Sieges.forTestsDeclared(f.server, f.city, f.town.id(), f.level.dimension().location().toString(), f.banner);
            UUID army = Sieges.forTestsSally(f.level, f.city).orElseThrow();
            Sieges.forTestsForget(f.server, f.city);
            RivalCity left = data.get(f.city).orElseThrow();
            int out = RivalArmies.number(f.server, army);
            helper.assertTrue(DawnRaids.guards(f.server, left) < all, "A city whose army is away is easier to raid: " + DawnRaids.guards(f.server, left) + " of " + all);
            home.accept(theirs * 8);
            helper.assertTrue(DawnRaids.order(f.p, left, f.town), "It goes while the army is away");
            DawnRaids.dawn(f.server, f.town);
            helper.assertTrue(RivalArmies.number(f.server, army) == out, "Nobody on the road was knocked out at home: " + RivalArmies.number(f.server, army) + " of " + out);
            data.put(whole);

            home.accept(theirs * 8);
            helper.assertTrue(DawnRaids.odds(f.server, held, f.town) == dev.primordia.core.civ.war.DawnRaidRules.Odds.EASILY && DawnRaids.order(f.p, held, f.town), "A large one goes too");
            int guards = held.guards(WorldClock.day(f.server));
            DawnRaids.dawn(f.server, f.town);
            RivalCity raided = data.get(f.city).orElseThrow();
            helper.assertTrue(raided.stock().amount(dev.primordia.core.sim.Resource.MATERIALS) == 160, "It takes twice a tenth: " + raided.stock());
            helper.assertTrue(raided.guards(WorldClock.day(f.server)) == guards - (guards + 1) / 2, "Half of the guards are out of the fight: " + raided.guards(WorldClock.day(f.server)) + " of " + guards);
            helper.assertTrue(DawnRaids.ordered(f.server, f.town.id()).isEmpty(), "One order is one raid");
            f.done();
            helper.succeed();
        });
    }

    /** The troops that the Party screen counts and has no body for, so that nobody would stand there. */
    private static List<dev.primordia.core.civ.war.Squad> unseen(dev.primordia.neoforge.network.PartyPayload view) {
        return java.util.stream.Stream.of(view.party(), view.garrison(), view.held().all(), view.jail().all()).flatMap(r -> r.stacks().stream())
                .filter(s -> view.bodies().stream().noneMatch(b -> b.id().equals(s.species()))).toList();
    }

    @GameTest(template = "floor", batch = "siege_won", timeoutTicks = 200)
    public static void aCityThatWasTakenKeepsTheGarrisonYouLeaveIt(GameTestHelper helper) {
        Field f = Field.of(helper, 34600);
        helper.runAfterDelay(5, () -> {
            at(f, f.centre.offset(4, 0, 4));
            party(f, 16);
            var data = RivalCityData.get(f.server);
            Sieges.forTestsWin(f.level, f.city);
            helper.assertTrue(RivalCities.holder(f.server, f.city).equals(java.util.Optional.of(f.town.id())), "Taken");
            var before = home(f);
            int all = before.size(), limit = HeldCities.forTestsLimit(f.server, f.city, f.town.id());
            var theirs = before.stacks().stream().max(java.util.Comparator.comparing(dev.primordia.core.civ.war.Squad::size)).orElseThrow();
            helper.assertTrue(theirs.size() >= 5 && limit >= 400, "It has troops left, and a wage limit that pays them: " + before + ", " + limit);
            HeldCities.forTestsLed(f.server, f.city, f.town.id(), UUID.randomUUID());
            helper.assertTrue(!HeldCities.forTestsDecide(f.p, f.city, f.town.id(), dev.primordia.core.civ.war.HeldRules.Spoils.PILLAGE), "It is for whoever led the siege to say");
            HeldCities.forTestsLed(f.server, f.city, f.town.id(), f.p.getUUID());
            helper.assertTrue(HeldCities.forTestsDecide(f.p, f.city, f.town.id(), dev.primordia.core.civ.war.HeldRules.Spoils.MERCY)
                    && data.existing(f.city, f.town.id()).orElseThrow().loyalty() == 50, "Mercy costs nothing");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.TownNames.of(f.server, f.town.id()).points(dev.primordia.core.civ.rival.TownName.Side.MERCY) == dev.primordia.core.civ.rival.TownName.Deed.SPARED_CITY.by, "And people hear of it");

            var view = PartyOrders.view(f.p, f.town, false);
            helper.assertTrue(view.apart().isEmpty() && view.post().beaten() && view.garrison().size() == all && view.post().needs() == 4, "The Party screen shows them beside the party: " + view.post());
            helper.assertTrue(unseen(view).isEmpty(), "Everybody has a body to stand there with: " + unseen(view));
            var mine = Armies.of(f.p).orElseThrow().roster().stacks().getFirst();
            java.util.UUID species = theirs.species();
            String kind = dev.primordia.core.civ.war.PartyDraft.kind(view.garrison().stacks().stream().filter(s -> s.id().equals(theirs.id())).findFirst().orElseThrow());
            var W = dev.primordia.core.civ.war.PartyDraft.What.MOVE;
            java.util.function.BiFunction<dev.primordia.core.civ.war.PartyDraft.What, Integer, dev.primordia.core.civ.war.PartyDraft.Step> step = (w, n) -> new dev.primordia.core.civ.war.PartyDraft.Step(w, false, species, kind, "", n);
            helper.assertTrue(!PartyOrders.settle(f.p, f.town, List.of(step.apply(W, 2))) && home(f).size() == all, "The beaten don't march with you");
            helper.assertTrue(!PartyOrders.settle(f.p, f.town, List.of(step.apply(dev.primordia.core.civ.war.PartyDraft.What.CAPTURE, theirs.size() + 1))), "Nor are there more of them than there are");
            helper.assertTrue(PartyOrders.settle(f.p, f.town, List.of(step.apply(dev.primordia.core.civ.war.PartyDraft.What.CAPTURE, 3), step.apply(dev.primordia.core.civ.war.PartyDraft.What.DISMISS, 1),
                    new dev.primordia.core.civ.war.PartyDraft.Step(W, true, mine.species(), dev.primordia.core.civ.war.PartyDraft.kind(mine), "", 4))), "Three are captives, one is let go, and four of the party stay");
            var after = PartyOrders.view(f.p, f.town, false);
            helper.assertTrue(after.held().size() == 3 && unseen(after).isEmpty(), "The captives too: " + unseen(after));
            helper.assertTrue(home(f).size() == all && Armies.of(f.p).orElseThrow().roster().size() == 12 && Armies.of(f.p).orElseThrow().captives().size() == 3, "Each is where they were sent: " + home(f));
            RivalCity c = data.get(f.city).orElseThrow();
            helper.assertTrue(c.roster().garrison().stream().allMatch(s -> s.size() <= 8) && c.roster().garrison().stream().map(dev.primordia.core.civ.war.Squad::id).distinct().count() == c.roster().garrison().size(), "In squads of eight again");

            // The next day they defend it: they are the ones on the walls, and eat in place of pay.
            int wages = c.roster().garrison().stream().mapToInt(s -> dev.primordia.core.civ.CivTuning.money(dev.primordia.core.civ.war.SquadRules.wage(s))).sum();
            dev.primordia.neoforge.money.Money.earnFund(f.server, f.town.id(), wages, "debug");
            int fund = dev.primordia.neoforge.money.Money.fund(f.server, f.town.id());
            for (int i = 0; i < 2; i++) Garrisons.payHeld(f.server, f.town);
            helper.assertTrue(dev.primordia.neoforge.money.Money.fund(f.server, f.town.id()) == fund && home(f).size() == all, "The fund pays nobody, and all stay");
            var was = dev.primordia.core.civ.war.SquadTuning.now();
            dev.primordia.core.civ.war.SquadTuning.use(dev.primordia.core.civ.war.SquadTuning.read(java.util.Map.of("town_wages", 1.0), new java.util.ArrayList<>()));
            try {
                Garrisons.payHeld(f.server, f.town);
                helper.assertTrue(dev.primordia.neoforge.money.Money.fund(f.server, f.town.id()) == fund && home(f).size() == all, "Where wages are paid, a town that never paid one is told a day ahead");
                Garrisons.payHeld(f.server, f.town);
                helper.assertTrue(dev.primordia.neoforge.money.Money.fund(f.server, f.town.id()) == fund - wages, "and its fund pays them: " + wages);
            } finally {
                dev.primordia.core.civ.war.SquadTuning.use(was);
            }
            helper.assertTrue(c.guards(WorldClock.day(f.server) + 1) == all, "All of them can fight tomorrow");
            Sieges.forTestsDeclared(f.server, f.city, java.util.UUID.randomUUID(), f.level.dimension().location().toString(), f.banner);
            helper.assertTrue(CityTroops.forTestsDefenders(f.server, f.city) == guards(f) && guards(f) > 0, "And they are who meets the next siege: " + guards(f));
            f.done();
            helper.succeed();
        });
    }

    /** Troops sent in take a city without their leader, or are beaten off and leave the siege standing. Either way it is over at once. */
    @GameTest(template = "floor", batch = "siege_sent", timeoutTicks = 200)
    public static void aPartyIsSentInWithoutItsLeader(GameTestHelper helper) {
        Field f = Field.of(helper, 35800);
        helper.runAfterDelay(5, () -> {
            at(f, f.banner);
            int home = CityTroops.forTestsDefenders(f.server, f.city);
            helper.assertTrue(home > 0, "It has a garrison: " + home);
            party(f, 3);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.SentStorm.forTestsSend(f.p, f.banner, 1), "Nothing is ready");
            Storm.forTestsCamped(f.server, f.city, 200 * SiegeRules.SECOND);
            helper.assertTrue(dev.primordia.neoforge.civ.war.SentStorm.forTestsSend(f.p, f.banner, 1), "After two minutes they can go on foot");
            int left = CityTroops.forTestsDefenders(f.server, f.city);
            dev.primordia.core.civ.war.Party few = Armies.of(f.p).orElseThrow();
            helper.assertTrue(RivalCities.holder(f.server, f.city).isEmpty() && !f.siege().fighting(), "Three don't take it, and the siege stands");
            helper.assertTrue(Armies.number(f.server, few) < 3 && left <= home && few.state() == dev.primordia.core.civ.war.Party.State.MARCH, "Some of them fell, and the rest are still with their leader: " + Armies.number(f.server, few) + ", " + left + " of " + home);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.SentStorm.forTestsSend(f.p, f.banner, 1), "The camp starts over");

            Armies.forTestsPut(f.server, few.with(dev.primordia.core.civ.war.Roster.NONE));
            Storm.forTestsCamped(f.server, f.city, 200 * SiegeRules.SECOND);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.SentStorm.forTestsSend(f.p, f.banner, 1), "Nobody is left to send");
            helper.assertTrue(SiegeCamp.forTestsView(f.p, f.banner).state().sent() == SiegeCamp.State.NOBODY, "and the screen knows");
            // Of the city's own species, so that only the numbers differ: its people are other ones in each world.
            var theirs = dev.primordia.neoforge.species.SpeciesRegistry.get(f.server).find(RivalCityData.get(f.server).get(f.city).orElseThrow().species()).orElseThrow().body();
            Armies.forTestsPut(f.server, few.with(new dev.primordia.core.civ.war.Roster(List.of(soldiers(f, 160, theirs)))));
            var state = SiegeCamp.forTestsView(f.p, f.banner).state();
            helper.assertTrue(state.sent() == 4 && state.fall() > 0 && state.fall() < 160, "So many look sure to, for a price: " + state);
            helper.assertTrue(dev.primordia.neoforge.civ.war.SentStorm.forTestsSend(f.p, f.banner, 1), "They go");
            int now = Armies.number(f.server, Armies.of(f.p).orElseThrow());
            helper.assertTrue(RivalCities.holder(f.server, f.city).equals(java.util.Optional.of(f.town.id())) && Sieges.on(f.server, f.city).isEmpty(), "The city is the town's, and the siege is over");
            helper.assertTrue(now < 160 && now > 0 && CityTroops.forTestsDefenders(f.server, f.city) == 0, "It cost them some, and all its garrison is down: " + now);
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_lift", timeoutTicks = 200)
    public static void aSiegeIsLiftedFromItsScreen(GameTestHelper helper) {
        helper.getLevel().setDayTime(helper.getLevel().getDayTime() + 3 * 24000L); // a world that isn't new
        Field f = Field.of(helper, 32600);
        helper.runAfterDelay(5, () -> {
            f.level.setBlockAndUpdate(f.banner, Sieges.WAR_BANNER.get().defaultBlockState());
            at(f, f.banner.offset(2, 0, 2));
            var state = SiegeCamp.forTestsView(f.p, f.banner).state();
            helper.assertTrue(state.day() == 1 && state.walled() && state.walls() == 100 && state.gate() == 100 && state.food() == Sieges.forTestsFood(f.server, f.city)
                    && state.inside() == guards(f) && !state.sally() && state.most() == 0, "The screen says how it stands: " + state);
            helper.assertTrue(SiegeCamp.forTestsLift(f.p, f.banner), "Its leader lifts it");
            helper.assertTrue(Sieges.on(f.server, f.city).isEmpty() && f.level.getBlockState(f.banner).isAir(), "No siege and no banner");
            var back = f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(3), e -> e.getItem().is(Sieges.WAR_BANNER_ITEM.get()));
            helper.assertTrue(back.size() == 1, "The banner is theirs again: " + back);
            back.forEach(net.minecraft.world.entity.Entity::discard);
            f.done();
            helper.succeed();
        });
    }

    @GameTest(template = "floor", batch = "siege_stormers", timeoutTicks = 200)
    public static void aPartyStormsWithItsLeader(GameTestHelper helper) {
        Field f = Field.of(helper, 28600);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            party(f, 120);
            for (int i = 0; i < 24; i++) f.night();
            var with = Sieges.forTestsStormers(f.city);
            helper.assertTrue(with.size() == 87, "All in the world but the few defenders are theirs, their leader counted: " + with.size());
            helper.assertTrue(with.stream().allMatch(e -> Sieges.fightable(f.server, Sieges.forTestsDefenders(f.level, f.city).getFirst(), e)), "They may strike the defenders");
            CreatureEntity one = with.getFirst(), guard = Sieges.forTestsDefenders(f.level, f.city).getFirst();
            helper.assertTrue(Sieges.storms(one) && !Sieges.storms(guard) && Sieges.together(one, with.get(1)) && !Sieges.together(one, guard), "They fight together, as the defenders do");
            var blow = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
            helper.assertTrue(one.getAttribute(blow).getModifiers().stream().anyMatch(m -> guard.getAttribute(blow).hasModifier(m.id()) && m.amount() == dev.primordia.core.civ.war.GuardRules.SIEGE_BLOW - 1), "and their blows do as much more");
            helper.assertTrue(with.stream().noneMatch(CreatureEntity::shouldBeSaved), "Troops who fight there are never saved");
            // A defender is a city's own: one read from a save that nobody here made doesn't come back.
            CreatureEntity stray = Primordia.CREATURE.get().create(f.level);
            stray.load(guard.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
            stray.setUUID(UUID.randomUUID());
            helper.assertTrue(!f.level.addFreshEntity(stray), "and a defender out of an old save is dropped");
            float health = one.getHealth();
            one.hurt(f.level.damageSources().playerAttack(f.p), 5);
            helper.assertTrue(one.getHealth() == health, "and their leader can't hurt them");
            one.invulnerableTime = 0;
            one.hurt(f.level.damageSources().mobAttack(Sieges.forTestsDefenders(f.level, f.city).getFirst()), 100000);
            int left = Armies.of(f.p).map(a -> Armies.number(f.server, a)).orElse(0);
            helper.assertTrue(left == 119 && Sieges.forTestsStormers(f.city).size() == 86, "One fell: " + left);
            for (int i = 0; i < 10; i++) f.night();
            helper.assertTrue(Sieges.forTestsStormers(f.city).size() == 87, "Another takes the place");
            f.timeUp();
            helper.assertTrue(with.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved) && Armies.of(f.p).map(a -> Armies.number(f.server, a)).orElse(0) == 119, "They are a party again: " + with.stream().filter(e -> !e.isRemoved()).count() + " still there, " + Armies.of(f.p).map(a -> Armies.number(f.server, a)).orElse(-1) + ", " + f.siege().phase());
            f.done();
            helper.succeed();
        });
    }

    /**
     * A town besieges a city that lords it is not at war with besiege too (docs/joining-battles.md, "A siege"). As it sounds the assault their
     * troops storm with its own, in their own bodies. Who falls is the lord's loss, and the city they win together is his side's.
     */
    @GameTest(template = "floor", batch = "siege_allies", timeoutTicks = 200)
    public static void lordsStormBesideATown(GameTestHelper helper) {
        Field f = Field.of(helper, 64600);
        helper.runAfterDelay(5, () -> {
            var data = RivalCityData.get(f.server);
            RivalCity c = data.get(f.city).orElseThrow();
            RivalCity by = data.atlas(f.town.id()).stream().filter(id -> !id.equals(f.city)).map(id -> data.get(id).orElseThrow()).findFirst().orElseThrow();
            java.util.Set<UUID> all = java.util.Set.of(c.id(), by.id());
            try {
                dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(f.server, by.id(), c.id());
                BlockPos gate = f.before(4);
                var lord = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(f.server, by.id(), gate.getX() + 0.5, gate.getZ() + 0.5);
                var home = lord.roster().stacks().get(0).home();
                var troops = new dev.primordia.core.civ.war.Roster(List.of(new dev.primordia.core.civ.war.Squad(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.VETERAN, java.util.Optional.empty(), 30, List.of(), by.species(), home, 0, 0)));
                dev.primordia.neoforge.civ.war.Roamers.forTestsPut(f.server, lord.with(troops).with(new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.BESIEGE, c.id(), gate.getX() + 0.5, gate.getZ() + 0.5, 0)));
                dev.primordia.neoforge.civ.war.LordSieges.forTestsCamp(f.server, new dev.primordia.neoforge.civ.war.LordSieges.Camp(c.id(), by.id(), List.of(), 1, 0, 0, 0));
                int thought = RivalCities.relation(f.server, by, f.town);
                at(f, f.before(20));
                party(f, 40);
                for (int i = 0; i < 24; i++) f.night();
                helper.assertTrue(dev.primordia.neoforge.civ.war.SiegeAllies.forTestsLent(lord.id()), "The lord's troops are in the town's assault");
                var with = Sieges.forTestsStormers(f.city);
                helper.assertTrue(with.size() == 40 + 30, "Forty of the town's and thirty of the lord's stand before the wall: " + with.size());
                var guard = Sieges.forTestsDefenders(f.level, f.city).getFirst();
                helper.assertTrue(with.stream().allMatch(e -> Sieges.fightable(f.server, guard, e) && Sieges.together(e, with.getFirst())), "They fight the defenders, and not each other");
                // Those of the lord's who fall are his to lose.
                for (CreatureEntity e : with) {
                    if (Armies.get(f.server, lord.id()).map(a -> Armies.number(f.server, a)).orElse(0) < 30) break;
                    e.invulnerableTime = 0;
                    e.hurt(f.level.damageSources().mobAttack(guard), 100000);
                }
                helper.assertTrue(Armies.get(f.server, lord.id()).map(a -> Armies.number(f.server, a)).orElse(0) == 29, "One of the lord's fell");
                f.timeUp();
                long day = WorldClock.day(f.server);
                int fit = dev.primordia.neoforge.civ.war.Roamers.get(f.server, lord.id()).map(r -> r.roster().fit(day)).orElse(0);
                helper.assertTrue(!dev.primordia.neoforge.civ.war.SiegeAllies.forTestsLent(lord.id()) && Armies.get(f.server, lord.id()).isEmpty() && fit == 29, "Called off, he has them again but for that one: " + fit);
                helper.assertTrue(dev.primordia.neoforge.civ.war.LordSieges.on(f.server, f.city).isPresent() && Sieges.on(f.server, f.city).isPresent(), "Both camps stand");
                for (int i = 0; i < 24; i++) f.night();
                helper.assertTrue(dev.primordia.neoforge.civ.war.SiegeAllies.forTestsLent(lord.id()), "They storm with the town again the next time");
                Sieges.forTestsWin(f.level, f.city);
                helper.assertTrue(Sieges.on(f.server, f.city).isEmpty(), "The siege is over");
                helper.assertTrue(!dev.primordia.neoforge.civ.war.SiegeAllies.forTestsLent(lord.id()) && Armies.get(f.server, lord.id()).isEmpty(), "The lord has his troops again");
                helper.assertTrue(RivalCities.holder(f.server, f.city).isEmpty(), "The city is not the town's");
                helper.assertTrue(dev.primordia.neoforge.civ.war.RealmWars.side(f.server, f.city).equals(dev.primordia.neoforge.civ.war.RealmWars.side(f.server, by.id())), "It is the lord's side's");
                int now = RivalCities.relation(f.server, by, f.town);
                helper.assertTrue(now >= thought + dev.primordia.neoforge.civ.war.SiegeAllies.THANKS_LEAST, "And his city thinks better of the town: " + thought + " to " + now);
            } finally {
                dev.primordia.neoforge.civ.war.Roamers.forTestsForget(f.server, all);
                dev.primordia.neoforge.civ.war.LordSieges.forTestsForget(f.server, all);
                dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(f.server, all);
                if (Sieges.on(f.server, f.city).isPresent()) f.done();
                else {
                    TownSavedData.get(f.server).remove(f.town.id());
                    for (UUID x : data.atlas(f.town.id())) RivalCityWorld.forget(f.server, x);
                    data.forgetTown(f.town.id());
                }
            }
            helper.succeed();
        });
    }

    /** A garrison comes out for the War Banner. Beaten, it goes home with whoever is left; left alone, it tears the banner down. */
    @GameTest(template = "floor", batch = "siege_sally", timeoutTicks = 200)
    public static void aGarrisonComesOutAgainstTheCamp(GameTestHelper helper) {
        Field f = Field.of(helper, 30600);
        helper.runAfterDelay(5, () -> {
            var data = RivalCityData.get(f.server);
            at(f, f.banner.offset(2, 0, 2));
            helper.assertTrue(!Sieges.forTestsWouldSally(f.level, f.city), "Not against somebody without troops");
            party(f, 60);
            helper.assertTrue(!Sieges.forTestsWouldSally(f.level, f.city), "Not against a strong camp");
            var lord = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(f.server, f.city, f.banner.getX() + 30, f.banner.getZ());
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(f.server, lord.with(new dev.primordia.core.civ.war.Roster(List.of(dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.GUARD,
                    java.util.Optional.empty(), 400, data.get(f.city).orElseThrow().species(), dev.primordia.neoforge.civ.rival.RivalCityWorld.claimant(f.city))))));
            helper.assertTrue(Sieges.forTestsWouldSally(f.level, f.city), "But with a lord of its side beside the camp it does");
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(f.server, lord.at(f.banner.getX() + 300, f.banner.getZ()));
            helper.assertTrue(!Sieges.forTestsWouldSally(f.level, f.city), "Not while that lord is far off");
            var few = Armies.of(f.p).orElseThrow();
            Armies.forTestsPut(f.server, few.with(new dev.primordia.core.civ.war.Roster(List.of(dev.primordia.core.civ.war.RosterRules.fewer(few.roster().stacks().getFirst(), 59)))));
            helper.assertTrue(Sieges.forTestsWouldSally(f.level, f.city), "But for certain once the troops are gone");
            int home = guards(f);
            UUID army = Sieges.forTestsSally(f.level, f.city).orElseThrow();
            int out = RivalArmies.number(f.server, army);
            helper.assertTrue(out + guards(f) == home && guards(f) <= 8, "All but one squad: " + out + " of " + home);
            RivalArmies.fought(f.server, army, Armies.Outcome.LOST);
            helper.assertTrue(data.get(f.city).orElseThrow().roster().army().orElseThrow().home() && Sieges.on(f.server, f.city).isPresent(), "Beaten, it goes home and the siege goes on");
            RivalArmies.forTestsMove(f.server, army, f.centre.getX(), f.centre.getZ());
            RivalArmies.forTestsTick(f.server);
            helper.assertTrue(guards(f) == home, "They serve at home again");
            Armies.forTestsPut(f.server, Armies.of(f.p).orElseThrow().at(f.centre.getX(), f.centre.getZ() + 900));
            UUID again = Sieges.forTestsSally(f.level, f.city).orElseThrow();
            RivalArmies.forTestsMove(f.server, again, f.banner.getX(), f.banner.getZ());
            RivalArmies.forTestsTick(f.server);
            helper.assertTrue(Sieges.on(f.server, f.city).isEmpty() && data.get(f.city).orElseThrow().roster().army().orElseThrow().home(), "Nobody met it: the siege is over");
            f.done();
            helper.succeed();
        });
    }

    /** Everybody defends the ways in from the first second, nothing is won by standing in the square, and the city falls with the last of them who stands. */
    @GameTest(template = "floor", batch = "siege_waves", timeoutTicks = 200)
    public static void aCityFallsWithItsLastDefender(GameTestHelper helper) {
        Field f = Field.of(helper, 16600);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            f.night();
            f.night();
            int garrison = Sieges.forTestsGarrison(f.city), all = militiaToo(garrison);
            var up = Sieges.forTestsDefenders(f.level, f.city);
            helper.assertTrue(up.size() == all, "The militia stands beside the garrison from the start: " + up.size() + " of " + all);
            at(f, f.centre.above());
            up.forEach(e -> e.setNoAi(true));
            for (int i = 0; i < 20; i++) f.night();
            helper.assertTrue(f.siege().meter() == 0 && f.siege().phase() == SiegeRules.Phase.OPEN, "Standing in the square wins nothing: " + f.siege().meter());
            for (CreatureEntity e : up.subList(0, 2)) knock(f, e);
            f.night();
            helper.assertTrue(Math.abs(f.siege().meter() - 2.0 / all) < 0.35 && f.siege().meter() > 0, "What counts is who is beaten: " + f.siege().meter());
            for (int i = 0; i < 45; i++) f.night();
            helper.assertTrue(up.get(0).isDowned() || up.get(0).isRemoved(), "Nobody gets up again");
            f.down();
            f.night();
            helper.assertTrue(Storm.forTestsDoors(f.city).isPresent() && f.siege().fighting(), "The last one down, the Hall's doors are left");
            Storm.forTestsDoorstep(f.level, f.city, true);
            f.night();
            helper.assertTrue(Sieges.on(f.server, f.city).isEmpty() && RivalCities.holder(f.server, f.city).equals(java.util.Optional.of(f.town.id())), "With them broken the city is the town's, with no bell to hold");
            f.done();
            helper.succeed();
        });
    }

    /** When enough of them run, they make a stand in the hall with their governor: a few of each side, and it can be won or lost. */
    @GameTest(template = "floor", batch = "siege_hall", timeoutTicks = 300)
    public static void thoseWhoRanFightForTheHall(GameTestHelper helper) {
        Field f = Field.of(helper, 18200);
        helper.runAfterDelay(5, () -> {
            hallFight(helper, f);
            // Lost: nobody of the besiegers is left there.
            helper.assertTrue(f.p.position().distanceTo(Vec3.atBottomCenterOf(f.centre)) < 30, "The leader is among those who go in: " + f.p.position());
            at(f, f.before(60));
            for (CreatureEntity e : Sieges.forTestsStormers(f.city)) {
                e.invulnerableTime = 0;
                e.hurt(f.level.damageSources().mobAttack(Sieges.forTestsDefenders(f.level, f.city).getFirst()), 100000);
            }
            f.night();
            helper.assertTrue(!f.siege().fighting() && RivalCities.holder(f.server, f.city).isEmpty(), "Beaten in the hall, the siege goes on");
            helper.assertTrue(Storm.forTestsGathers(f.server, f.city) > 0 && !Storm.forTestsSound(f.p, f.banner), "and the camp has to gather first");
            // Won: the governor yields and the others are beaten.
            var c = RivalCityData.get(f.server).get(f.city).orElseThrow();
            RivalCityData.get(f.server).put(c.withGarrison(List.of(dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.at(1), java.util.Optional.empty(), 24, c.species(), RivalCityWorld.claimant(c.id())))));
            hallFight(helper, f);
            CreatureEntity governor = Sieges.forTestsChief(f.level, f.city).orElseThrow();
            helper.assertTrue(!governor.champion().on(), "He is a soldier like the others, and no champion");
            governor.invulnerableTime = 0;
            governor.hurt(f.level.damageSources().playerAttack(f.p), 100000);
            helper.assertTrue(governor.isAlive() && Math.abs(governor.getHealth() - governor.getMaxHealth() * SiegeRules.CHIEF_YIELDS) < 0.5, "He yields at a quarter: " + governor.getHealth());
            f.night();
            helper.assertTrue(f.siege().fighting(), "The others fight on");
            f.down();
            f.night();
            helper.assertTrue(RivalCities.holder(f.server, f.city).equals(java.util.Optional.of(f.town.id())), "With them beaten the city falls");
            f.done();
            helper.succeed();
        });
    }

    /** From the horn to the hall: eight run and everybody else falls. */
    private static void hallFight(GameTestHelper helper, Field f) {
        var c = RivalCityData.get(f.server).get(f.city).orElseThrow();
        RivalCityData.get(f.server).put(c.withGarrison(List.of(dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.at(1), java.util.Optional.empty(), 24, c.species(), RivalCityWorld.claimant(c.id())))));
        at(f, f.before(20));
        party(f, 12);
        f.night();
        f.night();
        Storm.forTestsBreak(f.level, f.city, 8);
        for (int i = 0; i < 16; i++) f.night();
        int ran = Storm.forTestsRan(f.city)[0];
        helper.assertTrue(ran >= 8, "They have got to the hall: " + ran);
        f.down();
        f.night();
        helper.assertTrue(!Storm.forTestsHall(f.city) && Storm.forTestsDoors(f.city).isPresent(), "The Hall's doors come first");
        Storm.forTestsDoorstep(f.level, f.city, true);
        f.night();
        helper.assertTrue(Storm.forTestsHall(f.city) && f.siege().phase() == SiegeRules.Phase.CAPTAIN, "The walls are won, and the hall is next: " + f.siege().phase());
        for (int i = 0; i < 11; i++) f.night();
        int theirs = Sieges.forTestsDefenders(f.level, f.city).size(), ours = Sieges.forTestsStormers(f.city).size() + 1;
        helper.assertTrue(theirs >= 8 && theirs <= 15 && ours > 1 && ours <= dev.primordia.core.civ.war.AssaultEnd.HALL_ATTACK, "A few of each side: " + theirs + " and the governor against " + ours);
    }

    /** The leader calls it off at the banner, asked twice, and everybody who still stood is with the party again. */
    @GameTest(template = "floor", batch = "siege_retreat", timeoutTicks = 300)
    public static void theLeaderCallsItOff(GameTestHelper helper) {
        Field f = Field.of(helper, 19000);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(24));
            party(f, 12);
            for (int i = 0; i < 4; i++) f.night();
            helper.assertTrue(Sieges.forTestsStormers(f.city).size() == 12, "They are out: " + Sieges.forTestsStormers(f.city).size());
            for (CreatureEntity e : Sieges.forTestsStormers(f.city)) helper.assertTrue(e.getZ() < f.before(12).getZ(), "They come up before the wall on the camp's side: " + e.position());
            helper.assertTrue(Storm.forTestsRetreat(f.p, f.banner) && f.siege().fighting(), "Asked first");
            f.night();
            helper.assertTrue(f.siege().fighting() && Storm.forTestsRan(f.city)[1] == 0, "and nothing has come of it yet");
            helper.assertTrue(Storm.forTestsRetreat(f.p, f.banner), "Meant");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.TownNames.of(f.server, f.town.id()).points(dev.primordia.core.civ.rival.TownName.Side.COURAGE) == dev.primordia.core.civ.rival.TownName.Deed.CALLED_OFF.by, "And people hear of it");
            for (int i = 0; i < 21 && f.siege().fighting(); i++) f.night();
            helper.assertTrue(!f.siege().fighting() && Sieges.forTestsStormers(f.city).isEmpty(), "It is over, and the camp stands");
            helper.assertTrue(Armies.of(f.p).map(a -> Armies.number(f.server, a)).orElse(0) == 12, "Nobody is lost");
            f.done();
            helper.succeed();
        });
    }

    /** Nobody of the town there for two minutes, and it is called off by itself. A world that closes does the same. */
    @GameTest(template = "floor", batch = "siege_left", timeoutTicks = 200)
    public static void anAssaultNobodyIsAtIsCalledOff(GameTestHelper helper) {
        Field f = Field.of(helper, 19800);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            party(f, 10);
            for (int i = 0; i < 5; i++) f.night();
            at(f, f.before(900));
            int seconds = 0;
            while (f.siege().fighting() && seconds < 200) {
                f.night();
                seconds++;
            }
            helper.assertTrue(Math.abs(seconds - 120) <= 2 && f.siege().meter() == 0, "Its troops go on without a leader for two minutes: " + seconds);
            // With no troops there is nobody to wait for.
            Armies.forTestsPut(f.server, Armies.of(f.p).orElseThrow().with(dev.primordia.core.civ.war.Roster.NONE));
            at(f, f.before(20));
            f.night();
            f.night();
            at(f, f.before(900));
            for (seconds = 0; f.siege().fighting() && seconds < 200; seconds++) f.night();
            helper.assertTrue(Math.abs(seconds - 30) <= 2, "and alone it is over in half of one: " + seconds);
            f.done();
            helper.succeed();
        });
    }

    /** Up close a defender fights as a wild creature does: it winds up, hits only besiegers, and never more than half a player's health. */
    @GameTest(template = "floor", batch = "siege_blows", timeoutTicks = 500)
    public static void aDefenderWindsUpItsBlows(GameTestHelper helper) {
        Field f = Field.of(helper, 17400);
        CreatureEntity[] who = new CreatureEntity[2];
        var cow = net.minecraft.world.entity.EntityType.COW.create(f.level);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(20));
            f.night();
            f.night();
            CreatureEntity guard = Sieges.forTestsDefenders(f.level, f.city).stream()
                    .filter(g -> GuardPosts.kitOf(g).orElse(null) == dev.primordia.core.civ.war.GuardRules.Kit.BRAWLER).findFirst().orElseThrow();
            var all = Sieges.forTestsDefenders(f.level, f.city);
            for (CreatureEntity g : all) helper.assertTrue(g.getMainHandItem().isEmpty() && g.getOffhandItem().isEmpty() && g.tribeTool().isEmpty()
                    && (GuardPosts.kitOf(g).orElse(null) != dev.primordia.core.civ.war.GuardRules.Kit.WATCHER || GuardPosts.shoots(g)), "Its parts are its weapons: " + g.getName().getString());
            for (CreatureEntity g : all) if (g != guard) g.setNoAi(true); // were they gone, it would run
            floor(f, net.minecraft.world.level.block.Blocks.STONE_BRICKS); // not stone: the city, still going up, cuts away hills over it
            BlockPos b = f.centre.above(13);
            CreatureEntity mate = creature(f, b);
            mate.tame(f.p);
            mate.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
            mate.setHealth(1000);
            cow.setNoAi(true);
            cow.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 1.5);
            f.level.addFreshEntity(cow);
            guard.moveTo(b.getX() + 3.5, b.getY(), b.getZ() + 0.5);
            f.night(); // the war party is counted anew
            Sieges.forTestsHunt(guard, b);

            helper.assertTrue(Sieges.defendsAgainst(guard, mate) && !Sieges.defendsAgainst(guard, cow), "It fights the besiegers and nobody else");
            f.p.setHealth(f.p.getMaxHealth());
            f.p.invulnerableTime = 0;
            float before = f.p.getHealth();
            f.p.hurt(f.level.damageSources().mobAttack(guard), 100);
            helper.assertTrue(before - f.p.getHealth() <= dev.primordia.core.civ.war.GuardRules.SIEGE_BLOW_MOST + 0.01, "No blow takes more than half: " + (before - f.p.getHealth()));
            who[0] = guard;
            who[1] = mate;
        });
        boolean[] wound = {false};
        int[] hits = {0};
        helper.onEachTick(() -> {
            CreatureEntity guard = who[0], mate = who[1];
            if (guard == null || hits[0] >= 2) return;
            if (f.level.getBlockState(f.centre.above(12)).isAir()) { // the city was laid meanwhile, which clears the air over it
                floor(f, net.minecraft.world.level.block.Blocks.STONE);
                guard.moveTo(guard.getX(), f.centre.getY() + 13, guard.getZ());
            }
            wound[0] |= guard.isWindingUp();
            if (mate.getHealth() >= 1000) return;
            helper.assertTrue(wound[0], "It hit without a warning");
            wound[0] = false;
            mate.setHealth(1000);
            if (++hits[0] < 2) return;
            helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "Somebody's cow was hit");
            cow.discard();
            mate.discard();
            floor(f, net.minecraft.world.level.block.Blocks.AIR);
            f.done();
            helper.succeed();
        });
    }

    /** A floor of its own, 12 blocks up over the middle of the city. */
    private static void floor(Field f, net.minecraft.world.level.block.Block of) {
        for (BlockPos b : BlockPos.betweenClosed(f.centre.offset(-6, 12, -6), f.centre.offset(6, 12, 6))) f.level.setBlockAndUpdate(b, of.defaultBlockState());
    }

    /** What a siege in a war between towns still goes by: dusk, three places, a gate's meter and a held square. */
    @GameTest(template = "floor", batch = "siege_old_rules", timeoutTicks = 200)
    public static void aWarBetweenTownsKeepsItsNight(GameTestHelper helper) {
        Field f = Field.of(helper, 17000);
        Sieges.forTestsInWar(f.server, f.city);
        helper.runAfterDelay(5, () -> {
            at(f, f.banner);
            workshop(f);
            stock(f, 500);
            VehicleDesign ram = design(VehiclePart.CART, VehiclePart.WHEELS, VehiclePart.RAM);
            pay(f, ram);
            helper.assertTrue(!SiegeCamp.forTestsOrder(f.p, f.banner, CampWork.LADDERS), "Nothing is ordered there");
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, false), "Blueprints not by night");
            Storm.forTestsCamped(f.server, f.city, 100_000);
            helper.assertTrue(!Storm.forTestsSound(f.p, f.banner), "Nobody sounds an assault");
            helper.assertTrue(!SiegeCamp.forTestsView(f.p, f.banner).storm(), "The camp's old screen");
            f.p.getInventory().clearContent();
            for (int i = 0; i < 3; i++) {
                pay(f, ram);
                helper.assertTrue(SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "One of three");
            }
            pay(f, ram);
            helper.assertTrue(!SiegeCamp.forTestsStart(f.p, f.banner, ram, true), "Three places");
            f.p.getInventory().clearContent();

            at(f, f.before(2));
            Sieges.forTestsStep(f.server, f.city, true);
            helper.assertTrue(f.siege().fighting(), "It opens at dusk");
            for (int i = 0; i < 6; i++) Sieges.forTestsStep(f.server, f.city, true);
            helper.assertTrue(Math.abs(f.siege().gate(SiegeRules.Gate.NORTH) - 6 * 20.0 / SiegeRules.gateOnFoot(false)) < 1e-9, "Two minutes on foot at its gate: " + f.siege().gate(SiegeRules.Gate.NORTH));
            BlockPos wall = wall(f, true);
            helper.assertTrue(!SiegeLadders.forTestsRaise(f.p, wall, net.minecraft.core.Direction.NORTH), "No ladders");
            wall(f, wall, false, 2);
            at(f, f.centre.above());
            f.down();
            Sieges.forTestsStep(f.server, f.city, true);
            helper.assertTrue(Math.abs(f.siege().meter() - 20.0 / SiegeRules.hold(CitySize.TOWN)) < 1e-9 && !Storm.forTestsHall(f.city), "The square is held by the second: " + f.siege().meter());
            Sieges.forTestsStep(f.server, f.city, false);
            helper.assertTrue(!f.siege().fighting() && f.siege().gate(SiegeRules.Gate.NORTH) == 0, "Dawn ends it, and its gates are whole again");
            f.done();
            f.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(f.banner).inflate(6)).forEach(net.minecraft.world.entity.Entity::discard);
            helper.succeed();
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

    /** A squad is read as it was written, and one with a rank or a kind nobody knows is still a squad. */
    @GameTest(template = "floor", batch = "squads")
    public static void squadsAreSavedWhole(GameTestHelper helper) {
        var home = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.CITY, java.util.UUID.randomUUID());
        var squad = new dev.primordia.core.civ.war.Squad(java.util.UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.VETERAN,
                dev.primordia.core.civ.war.Troop.all().stream().filter(t -> t.tier() == 3).findFirst(), 7, java.util.List.of(12L, 13L), java.util.UUID.randomUUID(), home, 1250, 2);
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.put("Squads", dev.primordia.neoforge.civ.war.SquadNbt.writeAll(java.util.List.of(squad)));
        helper.assertTrue(dev.primordia.neoforge.civ.war.SquadNbt.readAll(tag, "Squads").equals(java.util.List.of(squad)), "A squad is read as it was written");
        var odd = dev.primordia.neoforge.civ.war.SquadNbt.write(squad);
        odd.putString("Rank", "HERO");
        odd.putString("Kind", "RIDER");
        var read = dev.primordia.neoforge.civ.war.SquadNbt.read(odd);
        helper.assertTrue(read.isPresent() && read.get().rank() == dev.primordia.core.civ.war.Squad.Rank.LEVY && read.get().size() == 7, "An unknown rank is a Levy, and nobody is dropped");
        helper.succeed();
    }

    /** While the banner stands the ground is locked for both sides, in the air and under it too; once it is down all of it works again. */
    @GameTest(template = "floor", batch = "siege_lock", timeoutTicks = 200)
    public static void aBesiegedCitysGroundIsLocked(GameTestHelper helper) {
        Field f = Field.of(helper, 15400);
        var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        ServerLevel level = f.level();
        ServerPlayer p = f.p();
        BlockPos out = onGround(level, f.before(12)), far = onGround(level, f.before(60)); // before the gate, and well off the ground
        level.getChunk(far);
        var stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
        try {
            java.util.function.Predicate<BlockPos> breaks = at -> !bus.post(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level, at, stone, p)).isCanceled();
            java.util.function.Predicate<BlockPos> places = at -> !bus.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                    net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, at), stone, p)).isCanceled();
            helper.assertTrue(!breaks.test(out) && !places.test(out) && !breaks.test(out.below(30)), "No digging, building or tunnelling before the gate");
            helper.assertTrue(breaks.test(far) && places.test(far), "Further off the land is free");
            helper.assertTrue(!bus.post(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level, out, Sieges.WAR_BANNER.get().defaultBlockState(), p)).isCanceled(), "A banner has its own rules");

            // A neighbour's claim that reaches into the ground round the city stays theirs, and the city's own land doesn't.
            var claims = dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), out);
            var mine = dev.primordia.core.claim.Claimant.player(p.getUUID());
            dev.primordia.neoforge.claim.Claims.claim(f.server(), claims, mine, 0, null);
            helper.assertTrue(breaks.test(out) && places.test(out) && !dev.primordia.neoforge.civ.war.SiegeGround.fluidRefused(level, out), "A home beside the city is still its owner's");
            ServerPlayer other = TestPlayers.mock(helper);
            other.setGameMode(GameType.SURVIVAL);
            helper.assertTrue(bus.post(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level, out, stone, other)).isCanceled(), "and nobody else's");
            dev.primordia.neoforge.claim.Claims.unclaim(f.server(), claims, mine);
            helper.assertFalse(breaks.test(out), "Unclaimed, it is locked again");

            // No sky for anyone: not for who besieges it, nor for a town that has nothing to do with it.
            for (UUID who : List.of(f.town().id(), UUID.randomUUID()))
                helper.assertTrue(dev.primordia.neoforge.civ.vehicle.Vehicles.forTestsShut(level, who, out.getX(), out.getZ()) && !dev.primordia.neoforge.civ.vehicle.Vehicles.forTestsShut(level, who, far.getX(), far.getZ() - 40), "Vehicles keep out of its sky");

            // A bucket, looking straight down.
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.LAVA_BUCKET));
            for (BlockPos at : List.of(out, far)) {
                level.setBlockAndUpdate(at.below(), stone);
                level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 90);
                boolean stopped = bus.post(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem(p, net.minecraft.world.InteractionHand.MAIN_HAND)).isCanceled();
                helper.assertTrue(stopped == at.equals(out), "Lava by the wall is refused, elsewhere not: " + at);
            }
            helper.assertTrue(dev.primordia.neoforge.civ.war.SiegeGround.fluidRefused(level, out) && !dev.primordia.neoforge.civ.war.SiegeGround.fluidRefused(level, far), "Nor does it flow in");

            // TNT is a dud there; a creeper goes off and breaks nothing.
            var pig = new net.minecraft.world.entity.animal.Pig(net.minecraft.world.entity.EntityType.PIG, level);
            pig.moveTo(out.getX() + 1.5, out.getY(), out.getZ() + 0.5);
            level.addFreshEntity(pig);
            var tnt = new net.minecraft.world.entity.item.PrimedTnt(level, out.getX() + 0.5, out.getY(), out.getZ() + 0.5, p);
            level.explode(tnt, out.getX() + 0.5, out.getY() + 0.5, out.getZ() + 0.5, 4, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
            helper.assertTrue(level.getBlockState(out.below()).is(stone.getBlock()) && pig.getHealth() == pig.getMaxHealth(), "TNT doesn't go off");
            pig.discard();
            var creeper = new net.minecraft.world.entity.monster.Creeper(net.minecraft.world.entity.EntityType.CREEPER, level);
            level.explode(creeper, out.getX() + 0.5, out.getY() + 0.5, out.getZ() + 0.5, 4, net.minecraft.world.level.Level.ExplosionInteraction.MOB);
            helper.assertTrue(level.getBlockState(out.below()).is(stone.getBlock()), "A creeper breaks nothing");

            // A pearl over the wall lands at its foot, and one thrown short lands where it fell.
            p.moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
            var pearl = new net.minecraft.world.entity.projectile.ThrownEnderpearl(level, p);
            BlockPos square = f.centre();
            var over = bus.post(new net.neoforged.neoforge.event.entity.EntityTeleportEvent.EnderPearl(p, square.getX() + 0.5, square.getY() + 1, square.getZ() + 0.5, pearl, 5, null));
            double from = Math.abs(over.getTargetZ() - (f.centre().getZ() + 0.5));
            helper.assertTrue(!over.isCanceled() && from > RING + 3 && from < RING + 7, "At the foot of the wall, " + from + " from the middle");
            var near = bus.post(new net.neoforged.neoforge.event.entity.EntityTeleportEvent.EnderPearl(p, out.getX() + 3.5, out.getY(), out.getZ() + 0.5, pearl, 5, null));
            helper.assertTrue(near.getTargetX() == out.getX() + 3.5, "Outside the wall a pearl is a pearl");

            // An elytra closes, and the fall is forgiven.
            p.startFallFlying();
            bus.post(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));
            helper.assertFalse(p.isFallFlying(), "Gliding stops");
            helper.assertTrue(bus.post(new net.neoforged.neoforge.event.entity.living.LivingFallEvent(p, 60, 1)).isCanceled()
                    && !bus.post(new net.neoforged.neoforge.event.entity.living.LivingFallEvent(p, 60, 1)).isCanceled(), "That one fall is free");

            // No Wither is made there.
            var wither = new net.minecraft.world.entity.boss.wither.WitherBoss(net.minecraft.world.entity.EntityType.WITHER, level);
            wither.moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
            wither.makeInvulnerable();
            helper.assertFalse(level.addFreshEntity(wither), "No Wither by the wall");

            Sieges.forTestsForget(f.server(), f.city());
            helper.assertTrue(breaks.test(out) && places.test(out), "The siege over, the land is free again");
        } finally {
            f.done();
        }
        helper.succeed();
    }

    /** The troops form up by sort before the walls until the horn, go where their leader says, stay there, and leave when told to. */
    @GameTest(template = "floor", batch = "siege_leader", timeoutTicks = 700)
    public static void aPartyFormsUpAndHearsItsLeader(GameTestHelper helper) {
        Field f = Field.of(helper, 47800);
        BlockPos spot = f.before(32).offset(12, 0, 0);
        helper.runAfterDelay(5, () -> {
            at(f, f.before(26));
            party(f, 12);
            Storm.forTestsForm(f.p, f.city);
            for (int i = 0; i < 4; i++) f.night();
            helper.assertTrue(Sieges.forTestsStormers(f.city).size() == 12 && Storm.forTestsForming(f.city), "They stand before the wall, and it has not begun");
            helper.assertTrue(!Sieges.forTestsSentIn(f.city), "Nobody goes in yet");
            order(f, dev.primordia.core.field.FieldCommand.Say.GO, spot);
        });
        for (int i = 1; i <= 19; i++) helper.runAfterDelay(5 + 20 * i, () -> {
            f.night();
            unhurt(f);
        });
        helper.runAfterDelay(210, () -> {
            near(helper, f, spot, "They went where they were sent");
            order(f, dev.primordia.core.field.FieldCommand.Say.HORN, spot);
            helper.assertTrue(!Storm.forTestsForming(f.city), "The horn begins it");
        });
        helper.runAfterDelay(310, () -> {
            near(helper, f, spot, "and there they stay, though the others would go in");
            order(f, dev.primordia.core.field.FieldCommand.Say.CHARGE, spot);
        });
        helper.runAfterDelay(400, () -> {
            var with = Sieges.forTestsStormers(f.city);
            double far = with.stream().mapToDouble(e -> e.getZ()).average().orElse(0) - spot.getZ();
            helper.assertTrue(far > 4, "Told to charge they go at the walls: " + far + with.stream().map(e -> e.blockPosition().subtract(spot).toShortString() + (e.getTarget() == null ? "" : " fights " + e.getTarget().blockPosition().subtract(spot).toShortString())).toList());
            order(f, dev.primordia.core.field.FieldCommand.Say.RETREAT, spot);
            helper.assertTrue(Sieges.forTestsSteady(f.city).isEmpty(), "Told to leave they all do");
            f.done();
            helper.succeed();
        });
    }

    private static void order(Field f, dev.primordia.core.field.FieldCommand.Say say, BlockPos at) {
        dev.primordia.neoforge.civ.field.Fields.order(f.p, new dev.primordia.neoforge.network.FieldOrderPayload(say, dev.primordia.core.field.FieldCommand.ALL, at.getX() + 0.5, at.getZ() + 0.5, 0, 1, 0, dev.primordia.core.battle.Shape.LINE, -1));
    }

    private static void near(GameTestHelper helper, Field f, BlockPos spot, String what) {
        var with = Sieges.forTestsStormers(f.city);
        long there = with.stream().filter(e -> Math.hypot(e.getX() - spot.getX(), e.getZ() - spot.getZ()) < 14 && Math.abs(e.getZ() - spot.getZ()) < 6).count();
        helper.assertTrue(there >= with.size() - 2 && with.size() >= 10, what + ": " + there + " of " + with.size() + ", " + with.stream().map(e -> e.blockPosition().subtract(spot).toShortString()).toList());
    }

    /** These tests are of where the troops go, not of how a dozen fare against a garrison, which differs from run to run. */
    private static void unhurt(Field f) {
        Sieges.forTestsStormers(f.city).forEach(e -> e.setInvulnerable(true));
    }

    /** The most ticks a city takes to be built to the end when every tick lays some of it. */
    private static final int BUILT = 600;

    /**
     * Builds the city to the end, the bank round it last, and then runs {@code each} every tick from 0. By itself it takes some 600 ticks, row by row,
     * and an engine that stands where the bank is laid is stuck in it.
     */
    private static void onceBuilt(GameTestHelper helper, Field f, java.util.function.IntConsumer each) {
        int[] at = {-1};
        helper.onEachTick(() -> {
            if (at[0] >= 0) {
                each.accept(at[0]++);
                return;
            }
            var data = RivalCityData.get(f.server);
            RivalCityWorld.grow(f.level, data.get(f.city).orElseThrow());
            if (data.shown(f.city)[2] >= RivalCityLayout.version(false)) at[0] = 0;
            else helper.assertTrue(helper.getTick() < BUILT, "The city is built: " + java.util.Arrays.toString(data.shown(f.city)));
        });
    }

    /** Troops bring a ram to the gate with one of them at the front, and get off for a player who wants to drive. */
    @GameTest(template = "floor", batch = "siege_crews", timeoutTicks = 1500)
    public static void troopsWorkTheRam(GameTestHelper helper) {
        Field f = Field.of(helper, 48600);
        VehicleEntity[] rams = new VehicleEntity[1];
        net.minecraft.world.entity.Entity[] first = new net.minecraft.world.entity.Entity[1];
        boolean[] taken = new boolean[1];
        onceBuilt(helper, f, t -> {
            if (t == 0) {
                wall(f, true);
                at(f, f.before(24));
                party(f, 12);
                VehicleEntity ram = f.vehicle(f.before(22).offset(5, 0, 0), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
                helper.assertTrue(Sieges.inParty(f.level, ram), "It belongs to the siege");
                f.night();
                unhurt(f);
                rams[0] = ram;
            }
            if (t > 0 && t % 20 == 0 && t <= 680) {
                if (f.siege().fighting()) f.night();
                unhurt(f);
            }
            if (t == 130) helper.assertTrue(Sieges.forTestsStormers(f.city).contains(rams[0].getFirstPassenger()), "One of the troops drives it: " + rams[0].getFirstPassenger() + rams[0].blockPosition().subtract(f.before(0)) + Sieges.forTestsStormers(f.city).stream().map(e -> e.blockPosition().subtract(rams[0].blockPosition()).toShortString()).toList());
            if (t == 170) {
                first[0] = rams[0].getFirstPassenger();
                first[0].discard();
            }
            // How far off the next one stands is chance, so they have until the ram has to be on its way.
            if (t > 170 && rams[0].getFirstPassenger() instanceof CreatureEntity next && next != first[0]) taken[0] = true;
            if (t == 480) helper.assertTrue(taken[0], "Another took over from the driver who fell: " + rams[0].getFirstPassenger());
            // Looked at once it works there: when the gate has fallen and people hold it, the ram rolls on into the city.
            if (taken[0]) {
                VehicleEntity ram = rams[0];
                boolean there = ram.position().distanceTo(Vec3.atBottomCenterOf(f.before(0))) < 8 && Sieges.forTestsGate(f.server, f.city, SiegeRules.Gate.NORTH) > 0;
                if (!there) {
                    helper.assertTrue(t < 700, "It is at the gate and works on it: " + ram.blockPosition().subtract(f.before(0)) + ", " + Sieges.forTestsGate(f.server, f.city, SiegeRules.Gate.NORTH));
                    return;
                }
                Sieges.makeRoom(ram);
                helper.assertTrue(ram.getPassengers().isEmpty(), "They get off for a player");
                ram.discard();
                f.done();
                helper.succeed();
            }
        });
    }

    /** The 0.44.0 game run: a siege tower stood on a steep hillside for a whole assault. Troops heave an engine over steps of two and three blocks, and take it round what is higher. */
    @GameTest(template = "floor", batch = "siege_rough", timeoutTicks = 3200)
    public static void troopsBringEnginesOverRoughGround(GameTestHelper helper) {
        Field f = Field.of(helper, 50200);
        VehicleEntity[] engines = new VehicleEntity[2];
        List<BlockPos> hill = new java.util.ArrayList<>();
        onceBuilt(helper, f, t -> {
            if (t == 0) {
                BlockPos flat = onGround(f.level, f.before(34));
                // A way is planned in squares of four blocks. The hill ends where the line before the wall is in a square with the crag, the hardest place, wherever in the world this runs.
                int end = -17 + Math.floorMod(2 - (f.before(0).getZ() - 17), 4);
                for (int x = -14; x <= 24; x++) for (int z = -31; z <= end; z++) {
                    // A terrace of two and then three blocks up from where they start, a cut across it, and a crag on the tower's way.
                    int up = z < -27 ? 2 : 5;
                    if (z >= -22 && x >= 5 && x <= 13) up = 12;
                    for (int y = 0; y < up; y++) hill.add(new BlockPos(f.before(0).getX() + x, flat.getY() + y, f.before(0).getZ() + z));
                }
                hill.forEach(b -> f.level.setBlock(b, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2));
                at(f, f.before(26).above(6));
                party(f, 16);
                engines[0] = f.vehicle(f.before(35).offset(-4, 0, 0), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
                engines[1] = f.vehicle(f.before(35).offset(9, 0, 0), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.SIEGE_TOWER);
                for (VehicleEntity v : engines) helper.assertTrue(Sieges.inParty(f.level, v), "It belongs to the siege");
                f.night();
            }
            if (t > 0 && t % 20 == 0) {
                if (f.siege().fighting()) f.night();
                unhurt(f);
            }
            boolean docked = Sieges.forTestsLine(f.server, f.city).towerDocks(engines[1].getX() - f.centre.getX() - 0.5, engines[1].getZ() - f.centre.getZ() - 0.5).isPresent();
            if (docked && engines[0].position().distanceTo(Vec3.atBottomCenterOf(f.before(0))) < 8) {
                hill.forEach(b -> f.level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2));
                for (VehicleEntity v : engines) v.discard();
                f.done();
                helper.succeed();
            } else helper.assertTrue(t < 2500, "Both come to the wall: ram " + engines[0].blockPosition().subtract(f.before(0)) + ", tower " + engines[1].blockPosition().subtract(f.before(0)));
        });
    }

    /** Troops bring a siege tower to the wall beside a gate, and a leader who points at a way in sends them there: they go in over it. */
    @GameTest(template = "floor", batch = "siege_tower_crew", timeoutTicks = 1500)
    public static void troopsWorkTheTower(GameTestHelper helper) {
        Field f = Field.of(helper, 49400);
        VehicleEntity[] towers = new VehicleEntity[1];
        int[] docked = {-1};
        java.util.function.ToLongFunction<List<CreatureEntity>> over = with -> with.stream().filter(e -> e.getZ() > f.centre.getZ() - RING).count();
        onceBuilt(helper, f, t -> {
            if (t == 0) {
                at(f, f.before(24));
                party(f, 12);
                towers[0] = f.vehicle(f.before(22).offset(9, 0, 0), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.SIEGE_TOWER);
                helper.assertTrue(Sieges.inParty(f.level, towers[0]), "It belongs to the siege");
                f.night();
                return;
            }
            VehicleEntity tower = towers[0];
            var with = Sieges.forTestsStormers(f.city);
            if (docked[0] < 0) {
                if (Sieges.forTestsLine(f.server, f.city).towerDocks(tower.getX() - f.centre.getX() - 0.5, tower.getZ() - f.centre.getZ() - 0.5).isEmpty()) {
                    helper.assertTrue(t < 500, "It stands at the wall: " + tower.position().subtract(Vec3.atLowerCornerOf(f.before(0))));
                } else {
                    docked[0] = t;
                    helper.assertTrue(over.applyAsLong(with) == 0, "Nobody is in before it stands there");
                    order(f, dev.primordia.core.field.FieldCommand.Say.GO, tower.blockPosition());
                }
            }
            if (t % 20 == 0) {
                if (f.siege().fighting()) f.night();
                unhurt(f);
            }
            if (docked[0] < 0) return;
            // Looked at as they come over: once in they open the gate, and go out by it again after whoever still stands outside.
            if (over.applyAsLong(with) < 3) {
                helper.assertTrue(t < docked[0] + 200, "They go in over it: " + with.stream().map(e -> e.blockPosition().subtract(f.before(0)).toShortString()).toList());
                return;
            }
            tower.discard();
            f.done();
            helper.succeed();
        });
    }

    /** With a defender on top of a docked tower everybody below still goes over it, and whoever is in stays in while the city has defenders there. */
    @GameTest(template = "floor", batch = "siege_tower_top", timeoutTicks = 1900)
    public static void nobodyWaitsBelowATowerOrGoesOutAgain(GameTestHelper helper) {
        Field f = Field.of(helper, 58200);
        VehicleEntity[] towers = new VehicleEntity[1];
        int[] docked = {-1}, out = {0};
        CreatureEntity[] up = new CreatureEntity[1];
        java.util.Set<UUID> in = new java.util.HashSet<>();
        java.util.Map<UUID, Integer> below = new java.util.HashMap<>();
        int ring = f.centre.getZ() - RING;
        onceBuilt(helper, f, t -> {
            if (t == 0) {
                at(f, f.before(24));
                party(f, 12);
                towers[0] = f.vehicle(f.before(22).offset(9, 0, 0), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.SIEGE_TOWER);
                helper.assertTrue(Sieges.inParty(f.level, towers[0]), "It belongs to the siege");
                f.night();
                return;
            }
            VehicleEntity tower = towers[0];
            var with = Sieges.forTestsStormers(f.city);
            if (docked[0] < 0 && Sieges.forTestsLine(f.server, f.city).towerDocks(tower.getX() - f.centre.getX() - 0.5, tower.getZ() - f.centre.getZ() - 0.5).isPresent()) {
                docked[0] = t;
                order(f, dev.primordia.core.field.FieldCommand.Say.GO, tower.blockPosition());
                up[0] = Sieges.forTestsDefenders(f.level, f.city).stream().filter(e -> !e.isDowned() && !e.isPassenger()).findFirst().orElseThrow();
                up[0].teleportTo(tower.getX(), tower.getBoundingBox().maxY, tower.getZ());
            }
            if (t % 20 == 0) {
                if (f.siege().fighting()) f.night();
                unhurt(f);
                // Those inside, so that the city keeps defenders. One who came out can be beaten, or whoever meets them fights below the wall for good.
                for (CreatureEntity d : Sieges.forTestsDefenders(f.level, f.city)) if (d.getZ() > ring + 1) d.setHealth(d.getMaxHealth());
                tower.setInvulnerable(true); // the guards climb on one that stands alone and wreck it, and then it is no way in
                for (CreatureEntity e : with) e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1); // one who is struck out through the gate didn't go
            }
            if (docked[0] < 0) {
                helper.assertTrue(t < 700, "It comes to the wall: " + tower.position().subtract(Vec3.atLowerCornerOf(f.before(0))) + (tower.knockedOut() ? " knocked out" : "") + ", crew " + tower.getPassengers().size() + ", troops " + with.stream().map(e -> e.blockPosition().subtract(f.before(0)).toShortString()).toList() + ", foes " + Sieges.forTestsDefenders(f.level, f.city).stream().filter(e -> !e.isDowned()).map(e -> e.blockPosition().subtract(f.before(0)).toShortString()).toList());
                return;
            }
            for (CreatureEntity e : with) {
                if (e.getZ() > ring + 1) in.add(e.getUUID());
                else if (e.getZ() < ring - 4 && in.contains(e.getUUID())) out[0]++;
                else if (!in.contains(e.getUUID()) && Math.hypot(e.getX() - tower.getX(), e.getZ() - tower.getZ()) < 5.5
                        && (e.getTarget() == null || Math.abs(e.getTarget().getY() - e.getY()) > 1.5)) below.merge(e.getUUID(), 1, Integer::sum);
            }
            // Those who meet guards before the gate fight them first, and are in a little later.
            if (t < docked[0] + 300 || in.size() < 6 && t < docked[0] + 1000) return;
            // At its foot, among its wheels, is not on top.
            helper.assertTrue(up[0].getY() <= tower.getY() + 1.5 || !tower.getBoundingBox().expandTowards(0, 1, 0).contains(up[0].position()), "Nobody stands on top of it: " + up[0].position().subtract(tower.position()));
            helper.assertTrue(in.size() >= 6, "Most are in: " + in.size() + ", " + with.stream().map(e -> e.blockPosition().subtract(f.before(0)).toShortString() + (e.isDowned() ? " down" : "") + (e.getTarget() == null ? "" : " after " + e.getTarget().blockPosition().subtract(f.before(0)).toShortString())).toList());
            helper.assertTrue(below.values().stream().allMatch(n -> n <= 100), "Nobody waits beside it but to fight: " + below.values());
            helper.assertTrue(out[0] == 0, "and whoever is in stays in: " + out[0]);
            tower.discard();
            f.done();
            helper.succeed();
        });
    }
}

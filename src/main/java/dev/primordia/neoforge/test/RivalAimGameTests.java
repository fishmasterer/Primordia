package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.AimTuning;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalAims.Leaning;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Rival cities choosing whom to go for, and raiding, preaching or trading by their leaning. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RivalAimGameTests {
    private RivalAimGameTests() {}

    /** Far from every other test's cities. */
    private static final int AWAY = 40000;

    private static Town town(GameTestHelper helper, UUID leader, int x) {
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, 0);
        Town t = new Town(UUID.randomUUID(), leader, "Wheelby", new Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()), TownStyle.MERCANTILE, 14, 0);
        TownSavedData.get(helper.getLevel().getServer()).put(t);
        return t;
    }

    private static RivalCity city(GameTestHelper helper, Town t, String name, RivalTrait trait, int x, int citizens, long food) {
        return city(helper, t, name, trait, x, 0, UUID.randomUUID(), citizens, food);
    }

    private static RivalCity city(GameTestHelper helper, Town t, String name, RivalTrait trait, int x, int z, UUID species, int citizens, long food) {
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, z);
        RivalCity city = new RivalCity(UUID.randomUUID(), name, species, 0, trait, helper.getLevel().dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, citizens,
                List.of(TownBuilding.HOUSE), Stockpile.of(Map.of(Resource.FOOD, food), Stockpile.DEFAULT_CAP), 0, 0, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        var data = RivalCityData.get(helper.getLevel().getServer());
        data.put(city);
        data.addToAtlas(t.id(), city.id());
        data.standing(city.id(), t.id(), 0);
        return city;
    }

    private static void cleanUp(GameTestHelper helper, Town t) {
        var server = helper.getLevel().getServer();
        SaveCorpusWriter.snapshot(server); // no-op unless writing the save corpus
        TownSavedData.get(server).remove(t.id());
        var data = RivalCityData.get(server);
        for (UUID id : List.copyOf(data.atlas(t.id()))) {
            RivalCityWorld.forget(server, id);
            RivalActs.Data.get(server).forget(id);
        }
        data.forgetTown(t.id());
    }

    private static long food(GameTestHelper helper, RivalCity c) {
        return RivalCityData.get(helper.getLevel().getServer()).get(c.id()).orElseThrow().amount(Resource.FOOD);
    }

    @GameTest(template = "floor", batch = "rival_aims_raid")
    public static void aHawkGoesForTheSideItLikesLeast(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 5000); // its Hall is out of reach, its cities aren't
        var acts = RivalActs.Data.get(server);
        long today = WorldClock.day(server);
        try {
            var hawk = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, AWAY, 40, 900);
            var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, AWAY + 100, 12, 100);
            var one = city(helper, t, "Oldmoor", RivalTrait.BUILDER, AWAY + 200, 12, 100);
            RivalCities.join(server, one.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(RivalActs.act(server, hawk, today) && food(helper, free) == 80, "The only city a town holds is spared, so it raids the free one: " + food(helper, free) + ", " + food(helper, one));
            helper.assertTrue(food(helper, one) == 100 && acts.lastTarget(hawk.id()).filter(free.id()::equals).isPresent(), "And remembers it");

            var two = city(helper, t, "Reedvale", RivalTrait.BUILDER, AWAY + 300, 12, 100);
            int before = RivalCities.relation(server, hawk, t);
            RivalCities.join(server, two.id(), t.id(), HeldKind.JOINED, 60);
            helper.assertTrue(RivalCities.relation(server, hawk, t) == before - 4, "Another city makes the others like the town a little less");
            RivalCities.addRelation(server, hawk.id(), t.id(), 10, "test"); // a Martial city starts at -10
            TownRaids.forTestsSummon = true;
            try {
                RivalActs.act(server, hawk, today);
                RivalActs.Data.get(server).forget(hawk.id());
                RivalActs.act(server, hawk, today);
                helper.assertTrue(food(helper, one) == 100 && food(helper, two) == 100, "A new town is Peaceful: a city it is neutral with leaves its cities alone");
            } finally {
                TownRaids.forTestsSummon = false;
            }
            RivalCities.addRelation(server, hawk.id(), t.id(), -70, "test");
            RivalActs.Data.get(server).forget(hawk.id());
            TownRaids.forTestsSummon = true; // the test world is Peaceful
            try {
                helper.assertTrue(RivalActs.act(server, hawk, today + 3), "It acts again after 3 days");
            } finally {
                TownRaids.forTestsSummon = false;
            }
            helper.assertTrue(food(helper, one) == 80 && food(helper, two) == 100, "Two cities and disliked: now the town's nearest one is raided: " + food(helper, one));

            var poor = RivalCityData.get(server).get(hawk.id()).orElseThrow();
            RivalCities.takeStock(server, hawk.id(), Resource.FOOD, 1000);
            long left = food(helper, one), freeLeft = food(helper, free);
            RivalActs.act(server, RivalCityData.get(server).get(poor.id()).orElseThrow(), today + 6);
            helper.assertTrue(food(helper, one) == left && food(helper, two) == 100 && food(helper, free) == freeLeft, "With nothing in stock it raids nobody");
            var saved = acts.save(new CompoundTag(), helper.getLevel().registryAccess());
            var back = RivalActs.Data.FACTORY.deserializer().apply(saved, helper.getLevel().registryAccess());
            helper.assertTrue(back.lastTarget(hawk.id()).equals(acts.lastTarget(hawk.id())), "Whom it went for is saved");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_aims_preach")
    public static void aPreacherTurnsAHeldCityUnlessNobodyIsOn(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var data = RivalCityData.get(server);
        Town t = town(helper, p.getUUID(), AWAY + 5000), off = town(helper, UUID.randomUUID(), AWAY + 5200);
        long today = WorldClock.day(server);
        try {
            var preacher = city(helper, t, "Hymnfell", RivalTrait.DEVOUT, AWAY, 40, 900);
            data.addToAtlas(off.id(), preacher.id());
            var one = city(helper, t, "Oldmoor", RivalTrait.BUILDER, AWAY + 200, 12, 100);
            var two = city(helper, t, "Reedvale", RivalTrait.BUILDER, AWAY + 300, 12, 100);
            for (var c : List.of(one, two)) RivalCities.join(server, c.id(), t.id(), HeldKind.JOINED, 60);
            RivalCities.addRelation(server, preacher.id(), t.id(), -60, "test");
            helper.assertTrue(RivalActs.act(server, preacher, today), "It sends its preachers");
            helper.assertTrue(data.existing(one.id(), t.id()).orElseThrow().loyalty() == 60 + AimTuning.now().preachHeld() && data.existing(two.id(), t.id()).orElseThrow().loyalty() == 60, "The nearest city grows less loyal");

            // The same cities, held by a town nobody is on for.
            var far = city(helper, off, "Saltshaw", RivalTrait.BUILDER, AWAY + 150, 12, 100);
            var farther = city(helper, off, "Thornwold", RivalTrait.BUILDER, AWAY + 180, 12, 100);
            for (var c : List.of(far, farther)) RivalCities.join(server, c.id(), off.id(), HeldKind.JOINED, 60);
            RivalCities.addRelation(server, preacher.id(), off.id(), -100, "test");
            RivalActs.act(server, preacher, today + 3);
            helper.assertTrue(data.existing(far.id(), off.id()).orElseThrow().loyalty() == 60, "A town with nobody on is left alone");

            // A raid that was announced waits for a dusk when someone is on.
            var plan = TownRaids.Data.get(server).of(off.id());
            TownRaids.forTestsSummon = true;
            try {
                while (TownSavedData.get(server).onlineDays(off.id()) < 5) TownSavedData.get(server).tickOnlineDay(off.id());
                helper.assertTrue(TownRaids.summon(server, off, data.get(preacher.id()).orElseThrow()), "A raid is announced");
            } finally {
                TownRaids.forTestsSummon = false;
            }
            TownSavedData.get(server).tickOnlineDay(off.id());
            TownRaids.forTestsPlan(server, off, true);
            helper.assertTrue(plan.announced().isPresent() && TownRaids.raidOn(off.id()).isEmpty(), "At dusk nobody is on, so it doesn't come");
            helper.assertTrue(data.get(preacher.id()).orElseThrow().roster().army().isEmpty(), "and no army sets out for them");

            // A free city: every town's Influence there falls.
            var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, AWAY - 100, 80, 100);
            RivalCities.setBar(server, free.id(), t.id(), Bar.SWAY, 40, "test");
            RivalCities.addRelation(server, preacher.id(), t.id(), 200, "test");
            helper.assertTrue(RivalActs.act(server, preacher, today + 6) && data.existing(free.id(), t.id()).orElseThrow().bar(Bar.SWAY) == 40 + AimTuning.now().preachFree(),
                    "Friends with the town, it preaches in a free city: " + data.existing(free.id(), t.id()).orElseThrow().bar(Bar.SWAY));
        } finally {
            cleanUp(helper, off);
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "rival_aims_nemesis")
    public static void aCityKeepsANemesisAndADoveTrades(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), AWAY + 5000);
        var acts = RivalActs.Data.get(server);
        try {
            var a = city(helper, t, "Ironwatch", RivalTrait.BUILDER, AWAY, 12, 100);
            var b = city(helper, t, "Fernhaven", RivalTrait.MARTIAL, AWAY + 200, 12, 100);
            RivalMinds.forTestsDawn(server, a);
            RivalMinds.forTestsDawn(server, b);
            helper.assertTrue(acts.nemesis(a.id()).filter(b.id()::equals).isPresent() && acts.nemesis(b.id()).filter(a.id()::equals).isPresent(), "With one other in reach, they set themselves against each other");
            var c = city(helper, t, "Oldmoor", RivalTrait.BUILDER, AWAY + 100, 12, 100);
            for (int i = 0; i < 30; i++) RivalMinds.forTestsDawn(server, a);
            helper.assertTrue(acts.nemesis(a.id()).filter(b.id()::equals).isPresent(), "And keep to it while the other does");
            helper.assertTrue(RivalMinds.leaning(server, a).orElseThrow() == Leaning.DOVE && RivalMinds.leaning(server, b).orElseThrow() == Leaning.HAWK, "Alone, a city goes by its trait");
            RivalActs.act(server, a, WorldClock.day(server));
            helper.assertTrue(acts.partner(a.id()).filter(c.id()::equals).isPresent(), "A Builder city trades with its nearest neighbour");
        } finally {
            cleanUp(helper, t);
        }
        helper.succeed();
    }

    /** 0.39.0 playtest: "ai vehicles keep teleporting rather than actually walking". A wall in its way is driven round. */
    @GameTest(template = "floor", batch = "rival_roads_wall", timeoutTicks = 1400)
    public static void aCartDrivesRoundAWallAndNeverJumps(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        var level = helper.getLevel();
        Town t = town(helper, p.getUUID(), 0);
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        UUID folk = UUID.randomUUID();
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
        var hawk = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, -250, 16, folk, 12, 100);
        var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, 250, 16, folk, 12, 100);
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(level, by.getX() - 12.5, by.getY() + 6, by.getZ() + 8.5, -90, 10); // watching it from behind
        RivalRoads.forTestsSend(server, RoadParties.Kind.RAID, hawk, free, RivalRoads.forTestsWay(hawk, free) / 2);
        java.util.List<BlockPos> wall = new java.util.ArrayList<>();
        double[] was = new double[3];
        var run = helper.startSequence().thenExecute(() -> {
            RivalRoads.forTestsTick(server);
            VehicleEntity v = RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).orElseThrow();
            for (int z = -2; z <= 2; z++) for (int y = 0; y < 4; y++) wall.add(v.blockPosition().offset(8, y, z));
            wall.forEach(at -> level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
            was[0] = v.getX();
            was[1] = v.getZ();
            was[2] = v.getX() + 14;
        });
        for (int i = 0; i < 200; i++) run = run.thenIdle(5).thenExecute(() -> RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).ifPresent(v -> {
            helper.assertTrue(Math.hypot(v.getX() - was[0], v.getZ() - was[1]) < 5, "It never jumps: " + Math.hypot(v.getX() - was[0], v.getZ() - was[1]));
            was[0] = v.getX();
            was[1] = v.getZ();
        }));
        run.thenExecute(() -> {
            wall.forEach(at -> level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            helper.assertTrue(was[0] > was[2], "It got round the wall: " + was[0] + " of " + was[2]);
            RivalRoads.recall(hawk.id());
            cleanUp(helper, t);
        }).thenSucceed();
    }

    @GameTest(template = "floor", batch = "rival_roads", timeoutTicks = 400)
    public static void raidersOnTheRoadCanBeStopped(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var server = p.server;
        Town t = town(helper, p.getUUID(), 0);
        var body = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID());
        UUID folk = UUID.randomUUID();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
        var hawk = city(helper, t, "Ironwatch", RivalTrait.MARTIAL, -250, 16, folk, 12, 100);
        var free = city(helper, t, "Fernhaven", RivalTrait.BUILDER, 250, 16, folk, 12, 100);
        double half = RivalRoads.forTestsWay(hawk, free) / 2;
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(helper.getLevel(), by.getX() + 0.5, by.getY() + 3, by.getZ() + 8.5, 0, 0);
        int before = RivalCities.relation(server, hawk, t);
        RivalRoads.forTestsSend(server, RoadParties.Kind.RAID, hawk, free, half);
        double[] from = new double[1];
        VehicleEntity[] cart = new VehicleEntity[1];
        helper.startSequence().thenExecute(() -> {
            RivalRoads.forTestsTick(server);
            VehicleEntity v = RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("Raiders near a player are there to be seen"));
            helper.assertTrue(v.getPassengers().size() == 2, "With a crew of two: " + v.getPassengers().size());
            from[0] = v.getX();
            cart[0] = v;
        }).thenIdle(60).thenExecute(() -> {
            VehicleEntity v = RivalRoads.forTestsVehicle(RoadParties.Kind.RAID, hawk.id()).orElseThrow();
            helper.assertTrue(v.isAlive() && v.getX() > from[0] + 4 && v.getX() < from[0] + 30, "It drives on: " + (v.getX() - from[0]));
            v.invulnerableTime = 0;
            v.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
        }).thenIdle(25).thenExecute(() -> {
            RivalRoads.forTestsTick(server);
            helper.assertTrue(!RivalRoads.forTestsOut(RoadParties.Kind.RAID, hawk.id()), "Knocked out, it goes no further");
            helper.assertTrue(RivalCities.relation(server, hawk, t) == before + RoadParties.ATTACKED, "Its city holds it against the town: " + before + " to " + RivalCities.relation(server, hawk, t));
            helper.assertTrue(food(helper, free) == 100, "And nobody is raided");
        }).thenIdle(25).thenExecute(() -> {
            helper.assertTrue(cart[0].isRemoved(), "Its wreck is not left behind");
            // One that nobody stops arrives.
            RivalRoads.forTestsSend(server, RoadParties.Kind.RAID, hawk, free, 2 * half + 10);
            RivalRoads.forTestsTick(server);
            helper.assertTrue(food(helper, free) == 80 && !RivalRoads.forTestsOut(RoadParties.Kind.RAID, hawk.id()), "Raiders who arrive carry off a fifth: " + food(helper, free));
            cleanUp(helper, t);
        }).thenSucceed();
    }
}

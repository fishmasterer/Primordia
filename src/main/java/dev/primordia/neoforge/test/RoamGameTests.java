package dev.primordia.neoforge.test;

import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CitySafety;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.CityUnrest;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.Thanks;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.roam.CaravanRules;
import dev.primordia.core.civ.roam.Hideout;
import dev.primordia.core.civ.roam.HideoutRules;
import dev.primordia.core.civ.roam.Deserters;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.roam.PatrolRules;
import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.civ.roam.Pack;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.StopRules;
import dev.primordia.core.civ.war.Offers;
import dev.primordia.neoforge.civ.war.Recruits;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Caravans;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeAgreements;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.rival.Safety;
import dev.primordia.neoforge.civ.rival.Troubles;
import dev.primordia.neoforge.civ.rival.Unrest;
import dev.primordia.neoforge.civ.war.Clans;
import dev.primordia.neoforge.civ.war.Hideouts;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.LordArmies;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.RealmPacts;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TribeCarts;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Lords and robbers on the roads ({@link Roamers}, docs/roaming-parties.md): each is always about something, and it shows. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RoamGameTests {
    private RoamGameTests() {}

    /** Far from every other test's cities; each test has a row of its own. */
    private static final int AWAY = 61000;
    private static final String LEATHER = "minecraft:leather";

    /** Two cities of one people, 300 blocks apart, the first trading with the second. */
    private record Land(MinecraftServer server, RivalCity a, RivalCity b) {
        Roamer get(Roamer r) {
            return Roamers.get(server, r.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException(r.name() + " is on the road no more"));
        }

        boolean out(Roamer r) {
            return Roamers.get(server, r.id()).isPresent();
        }

        void leave() {
            Roamers.forTestsForget(server, Set.of(a.id(), b.id()));
            RivalRoads.recall(server, a.id());
            RivalRoads.recall(server, b.id());
            for (RivalCity c : List.of(a, b)) {
                Markets.forTestsForget(server, c.id());
                RivalCityWorld.forget(server, c.id());
                RivalActs.Data.get(server).forget(c.id());
                RivalCityData.get(server).forgetCity(c.id());
            }
        }
    }

    /** Does this when the test fails, where it would never get to tidying up after itself. */
    private static void whenFailed(GameTestHelper helper, Runnable tidy) {
        helper.testInfo.addListener(new net.minecraft.gametest.framework.GameTestListener() {
            @Override public void testStructureLoaded(net.minecraft.gametest.framework.GameTestInfo info) {}
            @Override public void testPassed(net.minecraft.gametest.framework.GameTestInfo info, net.minecraft.gametest.framework.GameTestRunner runner) {}
            @Override public void testFailed(net.minecraft.gametest.framework.GameTestInfo info, net.minecraft.gametest.framework.GameTestRunner runner) { tidy.run(); }
            @Override public void testAddedForRerun(net.minecraft.gametest.framework.GameTestInfo old, net.minecraft.gametest.framework.GameTestInfo now, net.minecraft.gametest.framework.GameTestRunner runner) {}
        });
    }

    private static final Map<Integer, Integer> USED = new java.util.HashMap<>();

    /** How far off a test that builds a hill goes when it is run again ({@code gameTestRepeat}): onto ground of its own, not among the houses of the cities before. */
    private static int again(int row) {
        return (USED.merge(row, 1, Integer::sum) - 1) * 1000;
    }

    private static Land land(GameTestHelper helper, ServerPlayer p, int x, int row) {
        return land(helper, p, x, row, Presets.ALL.get("starter").apply(p.getUUID()));
    }

    private static Land land(GameTestHelper helper, ServerPlayer p, int x, int row, dev.primordia.core.genome.Genome body) {
        MinecraftServer server = p.server;
        UUID folk = UUID.randomUUID();
        SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
        RivalCity a = city(helper, "Ironwatch", x, row * 3000, folk), b = city(helper, "Fernhaven", x + 300, row * 3000, folk);
        RivalActs.Data.get(server).forTestsPartner(a.id(), b.id());
        Land land = new Land(server, a, b);
        // A test that fails never reaches its own leave(): its cities and parties stayed, and the tests after it failed on them.
        whenFailed(helper, land::leave);
        return land;
    }

    private static RivalCity city(GameTestHelper helper, String name, int x, int z, UUID species) {
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, z);
        RivalCity city = new RivalCity(UUID.randomUUID(), name, species, 0, RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, 12,
                List.of(TownBuilding.HOUSE), Stockpile.of(Map.of(Resource.FOOD, 100L), Stockpile.DEFAULT_CAP), 0, -1, List.of(LEATHER), "minecraft:clay_ball", 0, Long.MAX_VALUE, true);
        RivalCityData.get(helper.getLevel().getServer()).put(city);
        dev.primordia.neoforge.civ.rival.CityPeople.forTestsPlain(city.id());
        return city;
    }

    private static void ticks(Land at, int n) {
        for (int i = 0; i < n; i++) Roamers.forTestsTick(at.server);
    }

    /** A lord sets out with something to do, walks there, and has the next thing to do when they arrive. */
    @GameTest(template = "floor", batch = "roam_patrol")
    public static void aLordWalksTheirRoadAndBack(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 0);
        try {
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
            helper.assertTrue(lord.purpose().same(Goal.PATROL, at.b.id()), "With nothing else to see to, they keep the road to the city theirs trades with: " + lord.purpose());
            helper.assertTrue(lord.roster().size() >= RoamRules.LEAST && lord.food() == RoamRules.FOOD, "With troops of their own, and food for the way: " + lord.roster().size());
            double was = lord.x();
            for (int i = 0; i < 12; i++) {
                ticks(at, 1);
                Roamer now = at.get(lord);
                helper.assertTrue(now.x() > was && now.x() - was < 15 && Math.abs(now.z() - lord.z()) < 3, "They walk it, a step at a time: " + was + " to " + now.x());
                was = now.x();
            }
            ticks(at, 10);
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.PATROL, at.b.id()) && at.get(lord).from(at.a.x(), at.a.z()) > 160, "Thinking again past half way, they still walk it to its end: " + at.get(lord).purpose());
            for (int i = 0; i < 40 && at.get(lord).purpose().same(Goal.PATROL, at.b.id()); i++) ticks(at, 1);
            Roamer there = at.get(lord);
            helper.assertTrue(there.purpose().same(Goal.PATROL, at.a.id()) && there.from(at.b.x(), at.b.z()) < 80, "At its far end they turn and walk it back: " + there.purpose());
            // Out long enough, a lord goes home, goes in, and rests a day before anyone sets out from there again.
            Roamers.forTestsPut(at.server, there.withSetOut(there.setOut() - RoamRules.TOUR));
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.HOME, at.a.id()), "After their tour they make for home: " + at.get(lord).purpose());
            ticks(at, 60);
            helper.assertTrue(!at.out(lord), "And go in when they are back: " + Roamers.get(at.server, lord.id()).map(Roamer::purpose));
            helper.assertTrue(Roamers.forTestsReadsBack(at.server), "Kept as written");
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** What a party needs comes before what it would like to do: one out of food goes for food, one short of troops for troops. */
    @GameTest(template = "floor", batch = "roam_needs")
    public static void aLordInNeedGoesToACityFirst(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 1);
        try {
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 200, at.a.z());
            Roamers.forTestsPut(at.server, lord.withFood(0));
            Roamers.forTestsLook(at.server);
            Roamer hungry = at.get(lord);
            helper.assertTrue(hungry.purpose().same(Goal.SUPPLY, at.a.id()), "Out of food, they make for the nearest city of theirs: " + hungry.purpose());
            for (int i = 0; i < 60 && at.get(lord).inside() == 0; i++) ticks(at, 1);
            Roamer in = at.get(lord);
            helper.assertTrue(in.inside() != 0 && in.food() == 0, "And go in");
            // They come out fed. With most of their troops gone, the next thing is to find more.
            var few = in.roster();
            while (few.size() > 5) {
                var s = few.stacks().get(0);
                few = few.change(s.id(), x -> x.withSize(x.size() - 1));
            }
            Roamers.forTestsPut(at.server, in.with(few).withInside(1));
            ticks(at, 1);
            Roamer fed = at.get(lord);
            helper.assertTrue(fed.food() == RoamRules.FOOD && fed.roster().size() > RoamRules.LEAST && fed.roster().size() <= RoamRules.LEAST + StopRules.CITY_BANDS * Offers.BAND, "Fed, and with those who joined: " + fed.food() + ", " + fed.roster().size());
            helper.assertTrue(fed.purpose().goal() != Goal.SUPPLY, "Then on to the next thing: " + fed.purpose());
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** At a stop a lord sells what they took, buys food off the city's own shelves with their own money, and their hurt are a day better. It happens once a day. */
    @GameTest(template = "floor", batch = "roam_stop")
    public static void aLordsStopIsPaidFor(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 1);
        try {
            long day = dev.primordia.neoforge.clock.WorldClock.day(at.server);
            Markets.forTestsStock(at.server, at.b, LEATHER, 1);
            Markets.forTestsPurse(at.server, at.b, 100000);
            RivalCities.payStock(at.server, at.b.id(), Resource.FOOD, 1000);
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.b.x() - 60, at.b.z());
            var s = lord.roster().stacks().get(0);
            var hurt = lord.roster().change(s.id(), x -> x.withHurt(List.of(day + 1, day + 2)));
            var foe = dev.primordia.core.civ.war.Squad.trained(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.GUARD, java.util.Optional.empty(), 5, at.a.species(), new dev.primordia.core.claim.Claimant("city", UUID.randomUUID()));
            Pack pack = lord.pack().with(LEATHER, 2).with(dev.primordia.core.civ.war.Roster.NONE.with(foe));
            Roamers.forTestsPut(at.server, lord.with(hurt).with(pack).withFood(0));
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.SUPPLY, at.b.id()), "A city at peace that has food will do, if it is nearer than their own: " + at.get(lord).purpose());
            for (int i = 0; i < 60 && at.get(lord).inside() == 0; i++) ticks(at, 1);
            Roamer in = at.get(lord);
            helper.assertTrue(in.inside() != 0 && !in.pack().laden() && in.pack().money() > pack.money(), "They sell their goods and captives: " + in.pack());
            helper.assertTrue(Markets.stock(at.server, at.b, LEATHER) == 3 && Markets.purse(at.server, at.b) == 100000 - (in.pack().money() - pack.money()), "And it is the city that has the goods and pays: " + Markets.stock(at.server, at.b, LEATHER) + ", " + Markets.purse(at.server, at.b) + ", " + in.pack() + " of " + pack);
            java.util.function.DoubleSupplier shelves = () -> dev.primordia.core.civ.rival.RivalCityRules.GOODS.stream().mapToDouble(item -> Markets.stock(at.server, at.b, item)).sum();
            double had = shelves.getAsDouble();
            Roamers.forTestsPut(at.server, in.withInside(1));
            ticks(at, 1);
            Roamer out = at.get(lord);
            double sold = had - shelves.getAsDouble();
            int crates = StopRules.crates(in.roster().size(), RoamRules.FOOD);
            helper.assertTrue(out.food() == RoamRules.FOOD && Math.abs(sold - crates) < 1e-6 && out.pack().money() < in.pack().money(), "Their food is off its shelves, for their money: " + sold + " of " + crates + " crates, " + out.food() + " dawns, " + out.pack());
            helper.assertTrue(out.roster().size() == in.roster().size() && out.roster().size() - out.roster().fit(day) == 1, "One of the two hurt is well, and nobody of another side joins");
            // Again on the same day: nothing.
            Roamers.forTestsPut(at.server, out.withFood(1).withInside(1).with(new Roamer.Purpose(Goal.SUPPLY, at.b.id(), out.purpose().x(), out.purpose().z(), 0)));
            ticks(at, 1);
            helper.assertTrue(at.get(lord).food() == 1, "Once a day");
            helper.assertTrue(Roamers.forTestsReadsBack(at.server), "Kept as written");
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** A lord hires at a tribe's camp from the places a player hires from, and leaves the first. */
    @GameTest(template = "floor", batch = "roam_camp")
    public static void aLordHiresAtACamp(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 1);
        var tribe = dev.primordia.neoforge.tribe.Villages.forTests(helper.getLevel(), at.a, new BlockPos(at.a.x() - 2400, at.a.y(), at.a.z()));
        try {
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() - 2420, at.a.z());
            var few = lord.roster();
            while (few.size() > 10) {
                var s = few.stacks().get(0);
                few = s.size() == 1 ? few.without(s.id()) : few.change(s.id(), x -> x.withSize(x.size() - 1));
            }
            Roamers.forTestsPut(at.server, lord.with(few));
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.RECRUIT, tribe.id()), "Short of troops, they go to the camp that is next to them: " + at.get(lord).purpose());
            boolean paid = false; // step by step: a dawn on the way brings them their city's money
            for (int i = 0; i < 30 && at.get(lord).purpose().same(Goal.RECRUIT, tribe.id()); i++) {
                int had = at.get(lord).pack().money();
                ticks(at, 1);
                paid |= at.get(lord).pack().money() < had;
            }
            Roamer after = at.get(lord);
            helper.assertTrue(after.roster().size() == 10 + Offers.BAND && paid, "A band of its people joins, for money: " + after.roster().size() + ", " + after.pack());
            // For more troops, or worn down as they are to rest there: either takes them to their own gate.
            helper.assertTrue(after.purpose().same(Goal.RECRUIT, at.a.id()) || after.purpose().same(Goal.HOME, at.a.id()), "Then on to their city, not to the camp again: " + after.purpose());
            var left = Recruits.forTestsWaiting(at.server, tribe.id()).of("chief");
            helper.assertTrue(left.get(0).who().isPresent() && left.stream().filter(o -> o.who().isEmpty()).count() >= 1, "The first place is left for the player, another is empty: " + left);
        } finally {
            dev.primordia.neoforge.tribe.RivalSavedData.get(at.server).remove(tribe.id());
            at.leave();
        }
        helper.succeed();
    }

    /** A lord who comes home beaten sets out again with what is left and whoever joins, not with a new army. */
    @GameTest(template = "floor", batch = "roam_again")
    public static void aBeatenLordIsWeakForAWhile(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 1);
        try {
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 60, at.a.z());
            int full = lord.roster().size();
            var few = lord.roster();
            while (few.size() > 8) {
                var s = few.stacks().get(0);
                few = s.size() == 1 ? few.without(s.id()) : few.change(s.id(), x -> x.withSize(x.size() - 1));
            }
            Roamers.forTestsPut(at.server, lord.with(few).with(Pack.NONE).withSetOut(lord.setOut() - RoamRules.TOUR - 100));
            for (int i = 0; i < 60 && at.out(lord); i++) ticks(at, 1);
            helper.assertTrue(!at.out(lord), "They go home");
            helper.assertTrue(Roamers.forTestsReadsBack(at.server), "What is left of them is kept");
            Roamer again = Roamers.forTestsAgain(at.server, at.a.id());
            int most = RoamRules.LEAST + StopRules.CITY_BANDS * Offers.BAND;
            helper.assertTrue(again.roster().size() >= RoamRules.LEAST && again.roster().size() <= Math.min(most, full) && again.food() == RoamRules.FOOD,
                    "They ride again, at least " + RoamRules.LEAST + " and at most " + most + " strong, and fed: " + again.roster().size() + " of " + full);
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** Robbers wait by a road for traders nobody guards, take what they carry and are gone with it. */
    @GameTest(template = "floor", batch = "roam_robbers")
    public static void robbersTakeWhatNobodyGuards(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 2);
        try {
            long day = helper.getLevel().getDayTime();
            helper.getLevel().setDayTime(day - Math.floorMod(day, 24000L) + 1000);
            Markets.forTestsStock(at.server, at.a, LEATHER, 14);
            Markets.forTestsStock(at.server, at.b, LEATHER, 1);
            Markets.Load load = Markets.forTestsSend(at.server, at.a, at.b).orElseThrow();
            RivalRoads.forTestsSend(at.server, RoadParties.Kind.TRADE, at.a, at.b, 150);
            var cart = RivalRoads.out(at.server).stream().filter(o -> o.from().equals(at.a.id())).findFirst().orElseThrow().at();
            Roamer band = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), cart.x() + 30, cart.z() + 6);
            helper.assertTrue(band.purpose().goal() == Goal.LURK && band.roster().size() >= RoamRules.BAND_LEAST, "They wait by the road: " + band.purpose());
            ticks(at, 1);
            helper.assertTrue(at.get(band).purpose().same(Goal.AMBUSH, at.a.id()), "Traders in sight, and no lord beside them: " + at.get(band).purpose());
            for (int i = 0; i < 10 && at.get(band).loot().isEmpty(); i++) ticks(at, 1);
            Roamer laden = at.get(band);
            helper.assertTrue(laden.loot().filter(l -> l.item().equals(LEATHER) && l.crates() == load.crates()).isPresent() && laden.purpose().goal() == Goal.CARRY, "They take its load and carry it off: " + laden.loot());
            helper.assertTrue(Markets.load(at.server, at.a.id(), at.b.id()).isEmpty() && !RivalRoads.forTestsOut(RoadParties.Kind.TRADE, at.a.id()), "Nothing arrives, and the trader is off the road");
            helper.assertTrue(Roamers.forTestsTrouble(at.server).stream().anyMatch(t -> t.on(at.a.id(), at.b.id())), "And the road is known for it");
            // A lord who sets out now has that road to see to, and robbers to find.
            Roamer set = Roamers.forTestsLord(at.server, at.a.id(), laden.x() - 50, laden.z());
            Roamers.forTestsPut(at.server, set.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 20, at.a.species(), set.roster().stacks().get(0).home())))));
            Roamers.forTestsLook(at.server);
            Roamer lord = at.get(set);
            helper.assertTrue(lord.purpose().same(Goal.HUNT, band.id()), "A lord goes after robbers they can beat and catch: " + lord.purpose());
            ticks(at, 1);
            helper.assertTrue(at.get(band).purpose().goal() == Goal.FLEE || at.get(band).purpose().goal() == Goal.CARRY, "Robbers never stand against a lord: " + at.get(band).purpose());
            int[] torn = Roamers.forTestsTorn(at.server);
            helper.assertTrue(torn[3] >= 2 && torn[5] >= 1 && torn[0] == torn[3] && torn[1] == torn[4] && torn[2] == torn[5], "A party, a stack or a report that can't be read is lost alone: " + java.util.Arrays.toString(torn));
            ticks(at, 60);
            helper.assertTrue(!at.out(band), "Caught or away, they are gone");
            helper.assertTrue(at.get(lord).purpose().goal() != Goal.HUNT, "And the lord has something else to do: " + at.get(lord).purpose());
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** What a band takes goes to its hideout, which stays when the band is gone, is kept in the save, and is left after some days. */
    @GameTest(template = "floor", batch = "roam_hideout")
    public static void robbersBringHomeWhatTheyTake(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 14);
        Hideout h = null;
        try {
            Roamer band = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 150, at.a.z());
            h = Hideouts.forTestsSettle(at.server, at.a.id(), at.b.id(), band);
            UUID id = h.id();
            helper.assertTrue(Hideouts.forTestsSettle(at.server, at.b.id(), at.a.id(), band).id().equals(id), "One hideout for a road, whichever way");
            helper.assertTrue(h.roster().size() == HideoutRules.guards(at.a.level()) + 1 && Hideouts.band(at.server, h).isPresent(), "Some stay at home with their chief: " + h.roster().size());
            Roamers.forTestsPut(at.server, band.with(java.util.Optional.of(new Roamer.Loot(at.a.id(), at.b.id(), LEATHER, 4))));
            ticks(at, 1);
            helper.assertTrue(!at.out(band) && Hideouts.get(at.server, id).orElseThrow().stash().equals(Map.of(LEATHER, 4)), "Home with it, and it is kept");
            helper.assertTrue(Hideouts.spot(p, h) && !Hideouts.spot(p, Hideouts.get(at.server, id).orElseThrow()), "Spotted once");
            helper.assertTrue(Hideouts.forTestsReadsBack(at.server), "It is in the save as it is");
            Hideouts.forTestsDawn(at.server, h.until());
            helper.assertTrue(Hideouts.get(at.server, id).isPresent(), "Lived in to its last day");
            Hideouts.forTestsDawn(at.server, h.until() + 1);
            helper.assertTrue(Hideouts.get(at.server, id).isEmpty() && Hideouts.forTestsOpen(at.server, at.a.id(), at.b.id(), 99), "Then left, and robbers may come again");
        } finally {
            if (h != null) Hideouts.forTestsForget(at.server, h.id());
            at.leave();
        }
        helper.succeed();
    }

    /** A lord who comes upon robbers scatters them, and one who stands at a city of theirs beats its raiders off. */
    @GameTest(template = "floor", batch = "roam_fights")
    public static void aLordFightsForTheirRoadsAndCities(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 3);
        RivalCity foe = city(helper, "Grimhold", AWAY + 800, 9000, UUID.randomUUID());
        try {
            Roamer band = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 150, at.a.z());
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 145, at.a.z());
            Roamers.forTestsLook(at.server);
            helper.assertTrue(!at.out(band) && at.get(lord).roster().size() <= lord.roster().size(), "Robbers a lord catches are scattered");
            helper.assertTrue(Roamers.forTestsTrouble(at.server).stream().noneMatch(t -> t.band().filter(band.id()::equals).isPresent()), "And nobody looks for them any more");

            // Raiders are on their way to the lord's city: that comes before a road.
            Roamers.forTestsPut(at.server, at.get(lord).at(at.a.x() + 60, at.a.z()));
            double way = RivalRoads.forTestsWay(foe, at.a);
            RivalRoads.forTestsSend(at.server, RoadParties.Kind.RAID, foe, at.a, way - 400);
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.DEFEND, at.a.id()), "They go to stand before it: " + at.get(lord).purpose());
            ticks(at, 12);
            helper.assertTrue(at.get(lord).from(at.a.x(), at.a.z()) < 60, "By its wall: " + at.get(lord).from(at.a.x(), at.a.z()));
            RivalRoads.recall(at.server, foe.id());
            RivalRoads.forTestsSend(at.server, RoadParties.Kind.RAID, foe, at.a, way + 10);
            RivalRoads.forTestsTick(at.server);
            long food = RivalCityData.get(at.server).get(at.a.id()).orElseThrow().amount(Resource.FOOD);
            helper.assertTrue(food == 100 && !RivalRoads.forTestsOut(RoadParties.Kind.RAID, foe.id()), "Raiders who find a lord there take nothing: " + food);
            // With nobody there, the same raid takes its fifth.
            Roamers.forTestsForget(at.server, Set.of(at.a.id()));
            RivalRoads.forTestsSend(at.server, RoadParties.Kind.RAID, foe, at.a, way + 10);
            RivalRoads.forTestsTick(at.server);
            food = RivalCityData.get(at.server).get(at.a.id()).orElseThrow().amount(Resource.FOOD);
            helper.assertTrue(food == 80, "And with no lord, they do: " + food);
        } finally {
            RivalRoads.recall(at.server, foe.id());
            RivalActs.Data.get(at.server).forget(foe.id());
            RivalCityData.get(at.server).forgetCity(foe.id());
            at.leave();
        }
        helper.succeed();
    }

    /** A caravan sells what is dear where it comes, buys what is cheap there, and goes on to a city of its own choice. */
    @GameTest(template = "floor", batch = "roam_caravan")
    public static void aCaravanTradesItsWayRound(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 4);
        String sand = "minecraft:sand";
        try {
            Markets.forTestsStock(at.server, at.a, LEATHER, 30);
            Markets.forTestsStock(at.server, at.b, LEATHER, 0.5);
            Markets.forTestsStock(at.server, at.a, sand, 0.5);
            Markets.forTestsStock(at.server, at.b, sand, 60);
            Caravans.forTestsNorms();
            Roamer caravan = Roamers.forTestsCaravan(at.server, at.a.id(), at.b.id(), at.a.x() + 200, at.a.z(), Map.of(LEATHER, 6));
            helper.assertTrue(caravan.purpose().same(Goal.TRADE, at.b.id()) && caravan.roster().size() == CaravanRules.guards(at.a.level()), "On its way, with guards: " + caravan.purpose());
            int purse = Markets.purse(at.server, at.b);
            for (int i = 0; i < 40 && at.get(caravan).inside() == 0; i++) ticks(at, 1);
            Roamer in = at.get(caravan);
            Caravans.Trade sold = Caravans.trade(at.server, caravan.id());
            int left = sold.crates().getOrDefault(LEATHER, 0), kept = Markets.purse(at.server, at.b);
            helper.assertTrue(in.inside() != 0 && left < 6 && sold.money() > CaravanRules.START, "There, it sells what is dear: " + sold);
            helper.assertTrue(kept < purse && kept >= purse / 2 - 1, "The keeper paid, and half the purse is left for players: " + purse + " to " + kept);
            helper.assertTrue(Math.abs(Markets.stock(at.server, at.b, LEATHER) - (0.5 + 6 - left)) < 1e-6, "The crates are on its shelves: " + Markets.stock(at.server, at.b, LEATHER));
            // It leaves with what is cheap here, for a city it has chosen.
            Roamers.forTestsPut(at.server, in.withInside(1));
            ticks(at, 1);
            Roamer out = at.get(caravan);
            int crates = Caravans.trade(at.server, caravan.id()).crates().getOrDefault(sand, 0);
            helper.assertTrue(out.inside() == 0 && out.purpose().goal() == Goal.TRADE && !out.purpose().target().equals(at.b.id()), "Then it goes on: " + out.purpose());
            helper.assertTrue(crates > 0 && Math.abs(Markets.stock(at.server, at.b, sand) - (60 - crates)) < 1e-6, "With what was cheap there: " + crates);
            helper.assertTrue(Roamers.forTestsReadsBack(at.server), "Kept as written");
            var registries = helper.getLevel().registryAccess();
            var saved = Markets.Data.get(at.server).save(new net.minecraft.nbt.CompoundTag(), registries);
            helper.assertTrue(saved.getCompound("Caravans").contains(caravan.id().toString()) && Markets.Data.FACTORY.deserializer().apply(saved, registries).save(new net.minecraft.nbt.CompoundTag(), registries).equals(saved), "And so are its goods");
            // It doesn't turn round for a better price, only from a city that wouldn't let it in.
            Roamer bound = Roamers.forTestsCaravan(at.server, at.a.id(), at.b.id(), at.a.x() + 150, at.a.z(), Map.of(LEATHER, 6));
            Markets.forTestsStock(at.server, at.b, LEATHER, 90);
            ticks(at, 2);
            helper.assertTrue(at.get(bound).purpose().same(Goal.TRADE, at.b.id()), "It keeps to its way: " + at.get(bound).purpose());
            Sieges.forTestsDeclared(at.server, at.b.id(), UUID.randomUUID(), at.b.dim(), new BlockPos(at.b.x(), 64, at.b.z() - 60));
            ticks(at, 1);
            Sieges.forTestsForget(at.server, at.b.id());
            helper.assertTrue(!at.get(bound).purpose().same(Goal.TRADE, at.b.id()), "A besieged city lets nobody in: " + at.get(bound).purpose());
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** A caravan turns back for its city when robbers who would beat its guards come for it, and goes on when they are gone. Those who lie in wait it doesn't see. */
    @GameTest(template = "floor", batch = "roam_caravan_runs")
    public static void aCaravanRunsFromRobbers(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 12);
        try {
            double sign = Math.signum(at.b.x() - at.a.x());
            Roamer caravan = Roamers.forTestsCaravan(at.server, at.a.id(), at.b.id(), at.a.x() + sign * 150, at.a.z(), Map.of(LEATHER, 6));
            Roamer band = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + sign * 200, at.a.z());
            Roster many = new Roster(List.of(Squad.levies(UUID.randomUUID(), 30, at.a.species(), band.roster().stacks().get(0).home())));
            java.util.function.ToDoubleFunction<Roamer> on = r -> sign * (at.get(r).x() - at.a.x());
            Roamers.forTestsForgetBands(at.server);
            ticks(at, 1);
            double free = on.applyAsDouble(caravan);
            helper.assertTrue(free > 150, "Nobody about, it goes on its way: " + free);
            Roamers.forTestsPut(at.server, band.with(many));
            ticks(at, 1); // they see it, and set out
            helper.assertTrue(at.get(band).purpose().goal() == Goal.AMBUSH, "They come for it: " + at.get(band).purpose());
            double met = on.applyAsDouble(caravan);
            ticks(at, 1);
            helper.assertTrue(at.out(caravan) && on.applyAsDouble(caravan) < met && at.get(caravan).purpose().same(Goal.TRADE, at.b.id()), "It turns back, and still means to go there: " + met + " to " + on.applyAsDouble(caravan) + ", " + at.get(caravan).purpose());
            Roamers.forTestsForgetBands(at.server);
            double back = on.applyAsDouble(caravan);
            ticks(at, 1);
            helper.assertTrue(on.applyAsDouble(caravan) > back, "With them gone it goes on");
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** Robbers take a caravan whose guards they can beat, and leave one alone whose guards they can't. */
    @GameTest(template = "floor", batch = "roam_caravan_robbed")
    public static void robbersTakeACaravanTheyCanBeat(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 5);
        try {
            Roamer caravan = Roamers.forTestsCaravan(at.server, at.a.id(), at.b.id(), at.a.x() + 150, at.a.z(), Map.of(LEATHER, 6, "minecraft:sand", 2));
            Roamer band = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 155, at.a.z() + 6);
            var home = band.roster().stacks().get(0).home();
            Roamers.forTestsPut(at.server, band.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 4, at.a.species(), home)))));
            ticks(at, 1);
            helper.assertTrue(at.get(band).purpose().goal() == Goal.LURK && at.out(caravan), "Too few for its guards, they let it by: " + at.get(band).purpose());
            Roamers.forTestsPut(at.server, at.get(band).with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 30, at.a.species(), home)))));
            for (int i = 0; i < 10 && at.out(caravan); i++) ticks(at, 1);
            helper.assertTrue(!at.out(caravan) && at.get(band).purpose().goal() == Goal.CARRY && at.get(band).loot().filter(l -> l.item().equals(LEATHER) && l.crates() == 6).isPresent(), "Enough of them take it: " + at.get(band));
            helper.assertTrue(Caravans.trade(at.server, caravan.id()).crates().isEmpty(), "And it carries nothing any more");
        } finally {
            at.leave();
        }
        helper.succeed();
    }

    /** A robbery makes the nearest city less safe, which its sheet, its people and its holder's loyalty show; robbers beaten make up for it. */
    @GameTest(template = "floor", batch = "roam_city_safety")
    public static void aRobberyIsFeltInTheCity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 7);
        try {
            double quiet = Safety.of(at.server, at.a), other = Safety.of(at.server, at.b);
            Roamer caravan = Roamers.forTestsCaravan(at.server, at.a.id(), at.b.id(), at.a.x() + 90, at.a.z(), Map.of(LEATHER, 6));
            Roamer band = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 95, at.a.z() + 6);
            Roamers.forTestsPut(at.server, band.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 30, at.a.species(), band.roster().stacks().get(0).home())))));
            for (int i = 0; i < 10 && at.out(caravan); i++) ticks(at, 1);
            double robbed = Safety.of(at.server, at.a);
            helper.assertTrue(!at.out(caravan) && robbed == quiet - CitySafety.ROBBED && Safety.of(at.server, at.b) == other, "Its city is less safe, and the other as before: " + quiet + ", " + robbed);
            helper.assertTrue(Safety.parts(at.server, at.a, 3).sum() > robbed, "It is forgotten in time");
            helper.assertTrue(Safety.forTestsReadsBack(at.server), "And it is saved");

            for (int i = 0; i < 6; i++) Safety.robbed(at.server, at.a.dim(), at.a.x() + 100, at.a.z());
            double lawless = Safety.of(at.server, at.a);
            long day = dev.primordia.neoforge.clock.WorldClock.day(at.server);
            helper.assertTrue(lawless == quiet - CitySafety.ROBBED_MOST && dev.primordia.core.civ.vehicle.PreachRules.ruled(at.a, day, lawless) < dev.primordia.core.civ.vehicle.PreachRules.ruled(at.a, day, quiet), "Its people are afraid: " + lawless);
            Roamers.scattered(at.server, Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 100, at.a.z()).id()); // as a player's army leaves them
            helper.assertTrue(Safety.of(at.server, at.a) == lawless + CitySafety.BEATEN, "Robbers beaten there make up for some of it");
            double b = Safety.of(at.server, at.b);
            Hideouts.fallen(at.server, Hideouts.forTestsSettle(at.server, at.a.id(), at.b.id(), Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 200, at.a.z())).id());
            helper.assertTrue(Safety.of(at.server, at.a) == lawless + CitySafety.BEATEN + CitySafety.HIDEOUT && Safety.of(at.server, at.b) == b + CitySafety.HIDEOUT, "A hideout gone is good for both cities of its road");
            lawless += CitySafety.HIDEOUT;
            Safety.robbed(at.server, at.a.dim(), at.a.x() + 9 * CitySafety.REACH, at.a.z() + 90 * CitySafety.REACH);
            helper.assertTrue(Safety.of(at.server, at.a) == lawless + CitySafety.BEATEN, "What happens far away is nothing to it");
        } finally {
            at.leave();
        }
        helper.assertTrue(Safety.parts(at.server, at.a, 0).robbed() == 0, "A city that is gone is forgotten");
        helper.succeed();
    }

    /** A hideout by its road, or a garrison half gone, troubles a city until it is seen to, by a town or by a lord of its own. */
    @GameTest(template = "floor", batch = "roam_troubles")
    public static void whatIsWrongInACityHasACause(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 8);
        try {
            helper.assertTrue(Troubles.forTestsDawn(at.server, at.a.id()).of(Voice.Role.CAPTAIN).isEmpty(), "Its captain has nothing to ask");
            double quiet = Safety.of(at.server, at.a);
            var camp = Hideouts.forTestsSettle(at.server, at.a.id(), at.b.id(), Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 150, at.a.z()));
            var robbers = Troubles.forTestsDawn(at.server, at.a.id()).of(CityTroubles.Kind.ROBBERS).orElseThrow();
            helper.assertTrue(robbers.about().equals(camp.id()) && Safety.of(at.server, at.a) == quiet - CityTroubles.FIRST, "The robbers' hideout troubles it: " + robbers);
            helper.assertTrue(Troubles.forTestsDawn(at.server, at.b.id()).of(CityTroubles.Kind.ROBBERS).isPresent(), "and the city at the other end of the road");
            for (int i = 0; i < 2; i++) Troubles.forTestsDawn(at.server, at.a.id());
            helper.assertTrue(Troubles.of(at.server, at.a.id()).drag(CityTroubles.Kind.ROBBERS, 0) == CityTroubles.FIRST + 2 && Troubles.forTestsReadsBack(at.server), "It weighs more each day, and is saved");

            // A lord of its own who passes by with troops enough sees to it, sooner or later.
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 160, at.a.z());
            Roamers.forTestsPut(at.server, lord.with(new Roster(List.of(Squad.trained(UUID.randomUUID(), Squad.Rank.at(3), java.util.Optional.empty(), 150, at.a.species(), lord.roster().stacks().getFirst().home())))));
            for (int i = 0; i < 80 && Hideouts.get(at.server, camp.id()).isPresent(); i++) Troubles.forTestsDawn(at.server, at.a.id());
            helper.assertTrue(Hideouts.get(at.server, camp.id()).isEmpty() && Troubles.of(at.server, at.a.id()).open().isEmpty(), "Their lord cleared it out");
            var thanks = Troubles.of(at.server, at.a.id()).thanks(dev.primordia.neoforge.clock.WorldClock.day(at.server)).orElseThrow();
            helper.assertTrue(thanks.kind() == CityTroubles.Kind.ROBBERS && thanks.town().isEmpty() && !thanks.by().isEmpty(), "and people say who did: " + thanks);
            helper.assertTrue(Troubles.forTestsDawn(at.server, at.b.id()).open().isEmpty(), "The other city has peace too");

            // Raiders at a tribe of its.
            var tribe = dev.primordia.neoforge.tribe.Villages.forTests(helper.getLevel(), at.b, helper.absolutePos(new BlockPos(2, 1, 2)));
            dev.primordia.neoforge.tribe.Villages.raided(at.server, tribe.id());
            helper.assertTrue(Troubles.forTestsDawn(at.server, at.b.id()).of(Voice.Role.SPEAKER).orElseThrow().about().equals(tribe.id()), "Its priest asks for a raided tribe");
            dev.primordia.neoforge.tribe.Villages.helped(at.server, tribe.id());
            helper.assertTrue(dev.primordia.neoforge.tribe.Villages.mends(at.server, tribe.id()) == Math.max(4, 8 - dev.primordia.neoforge.clock.WorldClock.day(at.server)), "Helped, it mends in half the time");
        } finally {
            at.leave();
        }
        helper.assertTrue(Troubles.of(at.server, at.a.id()).equals(CityTroubles.City.NONE), "A city that is gone is forgotten");
        helper.succeed();
    }

    /** Beaten troops who ran hide by a road near the battle, keep what they were, take a cart and stay, and the city's captain asks for help until they are gone. */
    @GameTest(template = "floor", batch = "roam_deserters")
    public static void beatenTroopsRunAndRobARoad(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 12);
        var tribe = Villages.forTests(helper.getLevel(), at.a, new BlockPos(at.a.x() - 150, at.a.y(), at.a.z()));
        try {
            Roamers.forTestsForgetBands(at.server);
            RealmWars.forTestsWar(at.server, at.a.id(), at.b.id());
            Roamer band = null;
            for (int i = 0; i < 20 && band == null; i++) { // a fight has luck in it, and one in ten leaves nobody
                Roamer strong = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 100, at.a.z()), weak = Roamers.forTestsLord(at.server, at.b.id(), at.a.x() + 105, at.a.z());
                Roamers.forTestsPut(at.server, strong.with(strong.roster().each(s -> s.withSize(s.size() * 3))));
                ticks(at, 1);
                band = Roamers.all(at.server).stream().filter(Roamer::deserters).findFirst().orElse(null);
                Roamers.forTestsForget(at.server, band == null ? Set.of(at.a.id(), at.b.id()) : Set.of(at.b.id()));
            }
            helper.assertTrue(band != null, "A big battle leaves deserters");
            helper.assertTrue(band.city().equals(at.a.id()) && List.of(at.a.name(), at.b.name()).contains(band.name()) && band.roster().size() >= RoamRules.BAND_LEAST && band.roster().size() <= Deserters.FULL_EARLY && band.roster().strength(0) <= Deserters.WORTH_EARLY, "They hide by the traders' road: " + band);
            helper.assertTrue(band.hx() > at.a.x() + 80 && band.hx() < at.b.x() - 80, "Beside its middle third: " + (band.hx() - at.a.x()));
            helper.assertTrue(Roamers.who(at.server, band).getString().equals("Deserters of " + band.name()), "Their name says who they are: " + Roamers.who(at.server, band).getString());
            RealmWars.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));
            Roamers.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));
            helper.assertTrue(!at.out(band), "Gone with the test's other parties");

            // The same where a player has won, and there may be one such band only.
            Roamer lord = Roamers.forTestsLord(at.server, at.b.id(), at.a.x() + 100, at.a.z());
            for (int i = 0; i < 20; i++) Roamers.deserted(at.server, List.of(lord), Map.of(lord.id(), lord.roster().each(s -> s.withSize(s.size() * 4)).stacks()));
            helper.assertTrue(Roamers.all(at.server).stream().filter(Roamer::deserters).count() == 1 && at.out(lord), "One band, however many battles: " + Roamers.all(at.server).stream().filter(Roamer::deserters).count());
            Roamers.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));

            band = Roamers.forTestsDeserters(at.server, at.a.id(), at.b.id(), 10, at.a.x() - 138, at.a.z() + 5);
            var trouble = Troubles.forTestsDawn(at.server, at.a.id()).of(CityTroubles.Kind.ROBBERS).orElseThrow();
            helper.assertTrue(trouble.about().equals(band.id()) && trouble.kind().who == Voice.Role.CAPTAIN, "The captain asks for help with them: " + trouble);
            helper.assertTrue(Roamers.forTestsReadsBack(at.server), "Kept as written");
            Roamer cart = TribeCarts.send(at.server, tribe, at.a, LEATHER);
            Roamers.forTestsPut(at.server, cart.at(band.x() + 4, band.z())); // too near to get away
            for (int i = 0; i < 40 && at.out(cart); i++) ticks(at, 1);
            helper.assertTrue(!at.out(cart) && at.get(band).loot().isPresent(), "They take a cart: " + at.get(band));
            for (int i = 0; i < 60 && at.get(band).loot().isPresent(); i++) ticks(at, 1);
            helper.assertTrue(at.get(band).loot().isEmpty() && at.get(band).purpose().goal() == Goal.LURK, "With no hideout to bring it to they share it out, and wait for more: " + at.get(band).purpose());
            Roamers.scattered(at.server, band.id());
            helper.assertTrue(Troubles.forTestsDawn(at.server, at.a.id()).of(CityTroubles.Kind.ROBBERS).isEmpty(), "Beaten, they trouble nobody any more");
        } finally {
            RealmWars.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));
            at.leave();
            dev.primordia.neoforge.tribe.RivalSavedData.get(at.server).remove(tribe.id());
        }
        helper.succeed();
    }

    /** Whom robbers and a raiding lord are a danger to, which is whoever thanks a player for beating them. */
    @GameTest(template = "floor", batch = "roam_thanks")
    public static void whoIsInDangerIsKnown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 10);
        var tribe = Villages.forTests(helper.getLevel(), at.b, new BlockPos(at.b.x() - 150, at.b.y(), at.b.z()));
        try {
            Roamer band = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 100, at.a.z());
            helper.assertTrue(Roamers.threatens(at.server, band).isEmpty(), "Robbers with nobody near are a danger to nobody");
            Roamer cart = TribeCarts.send(at.server, tribe, at.b, LEATHER);
            Roamers.forTestsPut(at.server, cart.at(at.a.x() + 100 + Thanks.ROAD + 5, at.a.z()));
            helper.assertTrue(Roamers.threatens(at.server, band).isEmpty(), "nor to a cart too far off");
            Roamers.forTestsPut(at.server, cart.at(at.a.x() + 130, at.a.z()));
            var saved = new Thanks.Saved(Thanks.Kind.CART, at.b.id(), tribe.id());
            helper.assertTrue(Roamers.threatens(at.server, band).equals(List.of(saved)), "One near by is in danger: " + Roamers.threatens(at.server, band));
            Roamer laden = band.with(java.util.Optional.of(new Roamer.Loot(at.a.id(), at.b.id(), LEATHER, 2)));
            helper.assertTrue(Roamers.threatens(at.server, laden).isEmpty(), "but not from robbers who have what they came for");
            Roamer guard = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 130, at.a.z() + 10);
            helper.assertTrue(Roamers.threatens(at.server, band).isEmpty(), "nor beside a lord");

            Roamer raider = Roamers.forTestsRaider(at.server, at.a.id(), tribe);
            var defended = new Thanks.Saved(Thanks.Kind.TRIBE, at.b.id(), tribe.id());
            helper.assertTrue(Roamers.threatens(at.server, raider).equals(List.of(defended)) && !Roamers.safe(at.server, defended), "A lord by a tribe he came to raid is a danger to it");
            Roamers.forTestsPut(at.server, raider.with(new Roamer.Purpose(Goal.HOME, at.a.id(), at.a.x(), at.a.z(), 0)));
            helper.assertTrue(Roamers.safe(at.server, defended), "Sent home, he isn't");
            Villages.raided(at.server, tribe.id());
            helper.assertTrue(!Roamers.safe(at.server, defended), "and one that was raided already wasn't saved");
        } finally {
            at.leave();
            dev.primordia.neoforge.tribe.RivalSavedData.get(at.server).remove(tribe.id());
        }
        helper.succeed();
    }

    /** Near a player a caravan is a cart with its crew. Stopped, its goods lie on the road. */
    @GameTest(template = "floor", batch = "roam_caravan_seen", timeoutTicks = 200)
    public static void aCaravansCartCanBeStopped(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Land at = land(helper, p, 400, 1);
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(helper.getLevel(), by.getX() + 0.5, by.getY() + 3, by.getZ() + 8.5, 0, 0);
        Roamer caravan = Roamers.forTestsCaravan(at.server, at.a.id(), at.b.id(), by.getX() + 0.5, by.getZ() + 0.5, Map.of(LEATHER, 3));
        List<CreatureEntity> guards = new java.util.ArrayList<>();
        helper.startSequence().thenExecute(() -> {
            RivalRoads.forTestsTick(at.server);
            var cart = RivalRoads.forTestsVehicle(RoadParties.Kind.TRADE, at.a.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A caravan near a player is there to be seen"));
            helper.assertTrue(cart.getPassengers().size() == 2 && cart.getFirstPassenger().getName().getString().contains(at.b.name()), "Its crew say where it is going: " + cart.getFirstPassenger().getName().getString());
            // What it carries stands on it, and more once it has bought more where it can be seen.
            helper.assertTrue(cart.design().encode().equals(dev.primordia.neoforge.civ.rival.CityCraft.forTestsCaravan(at.server, at.a, caravan).encode()), "Its cart shows its load");
            String three = cart.design().encode();
            Caravans.forTestsTrade(at.server, caravan.id(), Map.of(), 100, 0);
            RivalRoads.forTestsTick(at.server);
            String none = cart.design().encode();
            Caravans.forTestsTrade(at.server, caravan.id(), Map.of(LEATHER, 99), 100, 0);
            RivalRoads.forTestsTick(at.server);
            helper.assertTrue(!none.contains("crate") && three.contains("crate") && cart.design().encode().contains("great_crate") && cart.getPassengers().size() == 2, "Empty, its bed is bare, and full, it bears the biggest crate: " + none);
            Caravans.forTestsTrade(at.server, caravan.id(), Map.of(LEATHER, 3), 100, 0);
            // It is a party: its master rides under a flag with the count of all its guards, and some of them walk beside the cart.
            CreatureEntity master = (CreatureEntity) cart.getFirstPassenger();
            int all = Roamers.number(at.server, caravan);
            var party = dev.primordia.neoforge.civ.war.CartGuards.of(master).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A caravan has guards"));
            helper.assertTrue(master.getName().getString().startsWith("Caravan master") && master.armyFlag() == all && all >= 5, "Its master's flag counts them all: " + master.getName().getString() + ", " + master.armyFlag() + " of " + all);
            guards.addAll(party.walking());
            helper.assertTrue(guards.size() == Math.min(dev.primordia.neoforge.civ.war.CartGuards.WALK, all - 2) && guards.stream().allMatch(g -> g.isAlive() && g.distanceTo(cart) < 12), "Guards walk beside the cart: " + guards.size());
            cart.invulnerableTime = 0;
            cart.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
        }).thenIdle(25).thenExecute(() -> {
            RivalRoads.forTestsTick(at.server);
            helper.assertTrue(!at.out(caravan) && !RivalRoads.forTestsOut(RoadParties.Kind.TRADE, at.a.id()), "Stopped, it is off the roads");
            helper.assertTrue(guards.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "And its guards are gone with it");
            int hides = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(by).inflate(24)).stream()
                    .filter(i -> i.getItem().is(net.minecraft.world.item.Items.LEATHER)).mapToInt(i -> i.getItem().getCount()).sum();
            helper.assertTrue(hides == 48, "And its three crates lie there: " + hides);
            helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(by).inflate(24)).forEach(net.minecraft.world.entity.Entity::discard);
            at.leave();
        }).thenSucceed();
    }

    /** A tribe's cart walks to its city and brings its crates in. Robbers or an enemy lord who take it leave the city without them and without that tribe's food. */
    @GameTest(template = "floor", batch = "roam_tribe_cart")
    public static void aTribesCartBringsItsGoods(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 9);
        MinecraftServer server = at.server;
        var tribe = Villages.forTests(helper.getLevel(), at.a, new BlockPos(at.a.x() - 150, at.a.y(), at.a.z()));
        try {
            double had = Markets.stock(server, at.a, LEATHER), theirs = Markets.stock(server, at.b, LEATHER);
            Roamer cart = TribeCarts.send(server, tribe, at.a, LEATHER);
            helper.assertTrue(Roamers.forTestsReadsBack(server) && cart.purpose().same(Goal.DELIVER, at.a.id()), "On its way, and kept as written: " + cart.purpose());
            ticks(at, 2);
            helper.assertTrue(at.get(cart).x() > cart.x() + 5 && Markets.stock(server, at.a, LEATHER) == had, "It walks there, and nothing is in the city yet");
            for (int i = 0; i < 40 && at.out(cart); i++) ticks(at, 1);
            helper.assertTrue(!at.out(cart) && Math.abs(Markets.stock(server, at.a, LEATHER) - had - VillageRules.CRATES) < 1e-6, "It has brought them in: " + had + " to " + Markets.stock(server, at.a, LEATHER));

            double calm = Safety.of(server, at.a);
            cart = TribeCarts.send(server, tribe, at.a, LEATHER);
            Roamer band = Roamers.forTestsBand(server, at.a.id(), at.b.id(), at.a.x() - 138, at.a.z() + 5); // right by its way: seen sooner, it would turn for the city
            for (int i = 0; i < 20 && at.out(cart); i++) ticks(at, 1);
            helper.assertTrue(!at.out(cart) && at.get(band).loot().filter(l -> l.item().equals(LEATHER) && l.crates() == VillageRules.CRATES).isPresent(), "Robbers take one: " + at.get(band));
            helper.assertTrue(Safety.of(server, at.a) == calm - CitySafety.ROBBED, "And its city is less safe, once: " + calm + ", " + Safety.of(server, at.a));
            helper.assertTrue(Math.abs(Markets.stock(server, at.a, LEATHER) - had - VillageRules.CRATES) < 1e-6 && Villages.share(server, at.a.id()) == 0 && Villages.gives(server, tribe), "Neither its goods nor its food reach the city");
            helper.assertTrue(Villages.forTestsReadsBack(server), "Kept as written");
            Roamers.forTestsForget(server, Set.of(at.a.id()));

            RealmWars.forTestsWar(server, at.a.id(), at.b.id());
            cart = TribeCarts.send(server, tribe, at.a, LEATHER).at(at.a.x() - 90, at.a.z()); // clear of the camp, which a lord would raid
            Roamers.forTestsPut(server, cart);
            Roamers.forTestsPut(server, Roamers.forTestsLord(server, at.b.id(), cart.x(), cart.z()).at(cart.x() + 5, cart.z()));
            ticks(at, 1);
            helper.assertTrue(!at.out(cart) && Math.abs(Markets.stock(server, at.b, LEATHER) - theirs - VillageRules.CRATES) < 1e-6, "An enemy lord on the road takes one for their own city");
            Roamers.forTestsForget(server, Set.of(at.b.id()));
            RealmWars.forTestsForget(server, Set.of(at.a.id(), at.b.id()));

            // Besieged, nobody lets it in: it waits, and after a day it is back home.
            LordSieges.forTestsCamp(server, new LordSieges.Camp(at.a.id(), at.b.id(), List.of(), 1, 0, 0, 0));
            cart = TribeCarts.send(server, tribe, at.a, LEATHER);
            Roamers.forTestsPut(server, cart.at(at.a.x() - 60, at.a.z()));
            LordSieges.forTestsCamp(server, new LordSieges.Camp(at.a.id(), at.b.id(), List.of(), 1, 0, 0, 0));
            double before = Markets.stock(server, at.a, LEATHER);
            helper.assertTrue(TribeCarts.forTestsStep(server, at.get(cart)).filter(r -> Math.abs(r.x() - at.a.x() + 60) < 1).isPresent(), "It stands where it is");
            helper.assertTrue(TribeCarts.forTestsStep(server, at.get(cart).withSetOut(-5)).isEmpty() && Markets.stock(server, at.a, LEATHER) == before, "And goes home in the end");
            LordSieges.forTestsForget(server, Set.of(at.a.id()));
            for (int i = 0; i < 60 && at.out(cart); i++) ticks(at, 1);
            helper.assertTrue(!at.out(cart) && Villages.share(server, at.a.id()) == 1, "The siege over, it gets through, and the tribe feeds its city again: " + at.out(cart) + ", " + Villages.share(server, at.a.id()));
        } finally {
            LordSieges.forTestsForget(server, Set.of(at.a.id(), at.b.id()));
            RealmWars.forTestsForget(server, Set.of(at.a.id(), at.b.id()));
            at.leave();
            dev.primordia.neoforge.tribe.RivalSavedData.get(server).remove(tribe.id());
        }
        helper.succeed();
    }

    /** Near a player a tribe's cart is there to be seen. Stopped, its crates lie on the road. */
    @GameTest(template = "floor", batch = "roam_tribe_cart_seen", timeoutTicks = 200)
    public static void aTribesCartCanBeStopped(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Land at = land(helper, p, 400, 10);
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(helper.getLevel(), by.getX() + 0.5, by.getY() + 3, by.getZ() + 8.5, 0, 0);
        var tribe = Villages.forTests(helper.getLevel(), at.a, new BlockPos(at.a.x() - 150, at.a.y(), at.a.z()));
        Roamer cart = TribeCarts.send(at.server, tribe, at.a, LEATHER);
        Roamers.forTestsPut(at.server, cart.at(by.getX() + 0.5, by.getZ() + 0.5));
        helper.startSequence().thenExecute(() -> {
            RivalRoads.forTestsTick(at.server);
            var seen = RivalRoads.forTestsCart(cart.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A tribe's cart near a player is there to be seen"));
            helper.assertTrue(seen.getPassengers().size() == 2 && seen.getFirstPassenger().getName().getString().contains(tribe.name()), "Its crew say whose it is: " + seen.getFirstPassenger().getName().getString());
            seen.invulnerableTime = 0;
            seen.hurt(helper.getLevel().damageSources().playerAttack(p), 10_000);
        }).thenIdle(25).thenExecute(() -> {
            RivalRoads.forTestsTick(at.server);
            var around = new net.minecraft.world.phys.AABB(by).inflate(24);
            var lies = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, around);
            int hides = lies.stream().filter(i -> i.getItem().is(net.minecraft.world.item.Items.LEATHER)).mapToInt(i -> i.getItem().getCount()).sum();
            helper.assertTrue(!at.out(cart) && RivalRoads.forTestsCart(cart.id()).isEmpty() && hides == 16 * VillageRules.CRATES, "It is off the roads, and its crates lie there: " + hides);
            helper.assertTrue(Villages.share(at.server, at.a.id()) == 0, "And that tribe's food doesn't come");
            UUID town = UUID.randomUUID();
            helper.assertTrue(TribeCarts.blame(at.server, at.a.id(), town) == -10 && TribeCarts.blame(at.server, at.a.id(), town) == -20, "The city holds a second one more against a town than the first");
            lies.forEach(net.minecraft.world.entity.Entity::discard);
            at.leave();
            dev.primordia.neoforge.tribe.RivalSavedData.get(at.server).remove(tribe.id());
        }).thenSucceed();
    }

    /** Near a player a party is there to be seen, its leader saying what they are about. Away from every player there is nobody. */
    @GameTest(template = "floor", batch = "roam_seen", timeoutTicks = 200)
    public static void aPartyIsSeenNearAPlayer(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, 400, 0);
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(helper.getLevel(), by.getX() + 0.5, by.getY() + 3, by.getZ() + 0.5, 0, 0);
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        Roamers.forTestsPut(at.server, lord.at(by.getX() + 8.5, by.getZ() + 0.5));
        helper.startSequence().thenExecute(() -> {
            ticks(at, 1);
            CreatureEntity bearer = Roamers.bearer(lord.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A party near a player stands in the world"));
            helper.assertTrue(bearer.hasCustomName() && bearer.getCustomName().getString().contains(lord.name()), "Its leader is named: " + bearer.getCustomName());
            helper.assertTrue(Roamers.walksFor(bearer).filter(lord.id()::equals).isPresent() && bearer.isInvulnerable(), "And is that party's");
            var look = dev.primordia.neoforge.network.LookQueryPayload.answer(p, bearer.getId()).orElseThrow();
            CreatureEntity troop = helper.getLevel().getEntitiesOfClass(CreatureEntity.class, bearer.getBoundingBox().inflate(16), c -> c != bearer && Roamers.walksFor(c).filter(lord.id()::equals).isPresent()).get(0);
            var theirs = dev.primordia.neoforge.network.LookQueryPayload.answer(p, troop.getId()).orElseThrow();
            helper.assertTrue(look.rival().equals("lord") && theirs.rival().equals("troops"), "Who leads reads as a lord, and who follows as a soldier: " + look.rival() + ", " + theirs.rival());
            helper.assertTrue(look.might() > theirs.might() && bearer.getHealth() == bearer.getMaxHealth() && bearer.getMaxHealth() > troop.getMaxHealth(),
                    "And is stronger than one: might " + look.might() + " and " + theirs.might() + ", health " + bearer.getMaxHealth() + " and " + troop.getMaxHealth());
        }).thenIdle(40).thenExecute(() -> {
            CreatureEntity bearer = Roamers.bearer(lord.id()).orElseThrow();
            // A body that was saved after all, by a crash, never comes back into the world.
            CreatureEntity stray = Primordia.CREATURE.get().create(helper.getLevel());
            stray.load(bearer.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
            stray.setUUID(UUID.randomUUID());
            helper.assertTrue(!helper.getLevel().addFreshEntity(stray), "A saved copy of a body is dropped when it loads");
            helper.assertTrue(bearer.getX() > by.getX() + 10 && Math.abs(at.get(lord).x() - bearer.getX()) < 8, "It walks on, and the party is where its bearer is: " + (bearer.getX() - by.getX()));
            // Far from everyone, nobody is left standing.
            Roamers.forTestsPut(at.server, at.get(lord).at(at.a.x() + 30, at.a.z()));
            ticks(at, 1);
            helper.assertTrue(bearer.isRemoved() && Roamers.bearer(lord.id()).isEmpty() && !Roamers.forTestsShown().contains(lord.id()), "Away from every player, it is only a note");
            at.leave();
        }).thenSucceed();
    }

    /**
     * The 0.42.0 playtest: a lord paced two blocks at the bottom of a ravine for ever, and then was gone before the player's eyes. A party
     * comes into the world beside a hole, not in it. One that is in one gets out though it never stands still, and not while a player sees it.
     */
    @GameTest(template = "floor", batch = "roam_ravine", timeoutTicks = 1200)
    public static void aPartyGetsOutOfARavine(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, 400, 3);
        var level = helper.getLevel();
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2)), pit = by.offset(12, 0, 0);
        List<BlockPos> walls = new java.util.ArrayList<>();
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) if (Math.max(Math.abs(x), Math.abs(z)) > 3) for (int y = 0; y < 14; y++) walls.add(pit.offset(x, y, z));
        walls.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
        p.setNoGravity(true);
        p.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, -90, 0);
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        Roamers.forTestsPut(at.server, lord.at(pit.getX() + 0.5, pit.getZ() + 0.5));
        java.util.function.Predicate<CreatureEntity> in = c -> Math.max(Math.abs(c.getX() - pit.getX() - 0.5), Math.abs(c.getZ() - pit.getZ() - 0.5)) < 4 && c.getY() < pit.getY() + 10;
        java.util.function.Supplier<CreatureEntity> bearer = () -> Roamers.bearer(lord.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The party is still seen"));
        boolean[] pacing = {false};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (pacing[0] && tick[0]++ % 10 == 0) Roamers.bearer(lord.id()).filter(in).ifPresent(c -> c.teleportTo(pit.getX() + (tick[0] / 10 % 2 == 0 ? -0.5 : 1.5), pit.getY(), pit.getZ() + 0.5));
        });
        helper.startSequence().thenExecute(() -> {
            ticks(at, 1);
            helper.assertTrue(!in.test(bearer.get()), "A party whose place is in a hole comes into the world beside it: " + bearer.get().position());
            BlockPos beside = dev.primordia.neoforge.civ.road.Grounds.stand(level, pit.getX() + 0.5, pit.getZ() + 0.5, at.b.x(), at.b.z());
            helper.assertTrue(Math.max(Math.abs(beside.getX() - pit.getX()), Math.abs(beside.getZ() - pit.getZ())) > 6 && beside.getY() < pit.getY() + 4, "Beside it, and not on its walls: " + beside + " of " + pit);
            bearer.get().teleportTo(pit.getX() + 0.5, pit.getY(), pit.getZ() + 0.5);
            p.teleportTo(level, pit.getX() + 0.5, pit.getY(), pit.getZ() - 1.5, 0, 0);
            pacing[0] = true;
        }).thenIdle(720).thenExecute(() -> {
            helper.assertTrue(in.test(bearer.get()), "Nobody vanishes before a player's eyes: " + bearer.get().position());
            p.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, 90, 0);
        }).thenIdle(60).thenExecute(() -> {
            helper.assertTrue(!in.test(bearer.get()), "Unseen, it gets out: " + bearer.get().position());
            helper.assertTrue(at.get(lord).roster().size() == lord.roster().size() && at.get(lord).from(bearer.get().getX(), bearer.get().getZ()) < 12, "With all its troops, and the party is where its bearer is");
            walls.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            at.leave();
        }).thenSucceed();
    }

    /**
     * The 0.43.0 playtest: a lord "appeared out of nowhere" beside a tribe. A party is there from far off, and never comes into the world
     * before a player's eyes: it walks up from behind something, or waits until they look away.
     */
    @GameTest(template = "floor", batch = "roam_unseen", timeoutTicks = 400)
    public static void aPartyNeverAppearsBeforeAPlayersEyes(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, 400, 0);
        var level = helper.getLevel();
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2)).offset(0, 0, -5000); // far from every test's box
        List<net.minecraft.world.level.ChunkPos> held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(by.offset(56, 0, 0)), 6).toList();
        held.forEach(c -> level.setChunkForced(c.x, c.z, true));
        p.setNoGravity(true);
        p.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, -90, 0);
        // Out for so long that it goes home, whatever else a lord with troubled neighbours would do.
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z()).withSetOut(dev.primordia.neoforge.clock.WorldClock.day(at.server) - dev.primordia.core.civ.roam.RoamRules.TOUR - 100);
        java.util.function.IntConsumer stands = x -> Roamers.forTestsPutUnseen(at.server, lord.with(new dev.primordia.core.civ.roam.Roamer.Purpose(Goal.HOME, at.a.id(), by.getX() - 300, by.getZ() + 0.5, 0)).at(by.getX() + x + 0.5, by.getZ() + 0.5));
        List<BlockPos> wall = new java.util.ArrayList<>();
        for (int z = -8; z <= 8; z++) for (int y = 0; y < 7; y++) wall.add(by.offset(35, y, z));
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            stands.accept(100);
            Roamers.forTestsShow(at.server, lord.id());
            helper.assertTrue(Roamers.bearer(lord.id()).isPresent(), "It can be seen coming from a hundred blocks off");
            Roamers.forTestsForget(at.server, Set.of(at.a.id()));
            stands.accept(25);
            Roamers.forTestsShow(at.server, lord.id());
            helper.assertTrue(Roamers.bearer(lord.id()).isEmpty(), "It doesn't appear in the open where a player looks: " + Roamers.bearer(lord.id()).map(c -> c.position().subtract(by.getX(), by.getY(), by.getZ()).toString()).orElse("") + ", they look " + p.getLookAngle());
            p.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, 90, 0);
            Roamers.forTestsShow(at.server, lord.id());
            helper.assertTrue(Roamers.bearer(lord.id()).filter(c -> Math.abs(c.getX() - by.getX() - 25.5) < 3).isPresent(), "It is there once they look away");
            Roamers.forTestsForget(at.server, Set.of(at.a.id()));
            p.teleportTo(level, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, -90, 0);
            wall.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
            stands.accept(25);
            Roamers.forTestsShow(at.server, lord.id());
            CreatureEntity bearer = Roamers.bearer(lord.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("It comes from behind a wall"));
            helper.assertTrue(bearer.getX() > by.getX() + 36 && at.get(lord).from(by.getX() + 25.5, by.getZ() + 0.5) < 1, "From behind it, while the party is where it was: " + bearer.position().subtract(by.getX(), by.getY(), by.getZ()));
        }).thenWaitUntil(() -> helper.assertTrue(Roamers.bearer(lord.id()).filter(c -> c.getX() < by.getX() + 30).isPresent(), "And walks up on its own feet: " + Roamers.bearer(lord.id()).map(c -> c.position().subtract(by.getX(), by.getY(), by.getZ()).toString()).orElse("gone") + ", " + Roamers.get(at.server, lord.id()).map(r -> r.purpose() + " at " + (r.x() - by.getX()) + " inside " + r.inside()).orElse("off the roads"))).thenExecute(() -> {
            wall.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            held.forEach(c -> level.setChunkForced(c.x, c.z, false));
            at.leave();
        }).thenSucceed();
    }

    /** Walls on three sides of its way, wider than Minecraft's own path finding sees round: a party walks round them all and is never put anywhere. */
    @GameTest(template = "floor", batch = "roam_plan", timeoutTicks = 1200)
    public static void aPartyPlansItsWayRound(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, 400, 0);
        var level = helper.getLevel();
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2)).offset(32, 0, 0); // clear of the test's own box
        List<net.minecraft.world.level.ChunkPos> held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(by.offset(32, 0, 0)), 5).toList();
        held.forEach(c -> level.setChunkForced(c.x, c.z, true));
        List<BlockPos> wall = new java.util.ArrayList<>();
        for (int z = -28; z <= 28; z++) for (int x = 0; x <= 22; x++) if (x >= 20 || Math.abs(z) >= 26) for (int y = -1; y < 12; y++) wall.add(by.offset(x, y, z));
        p.setNoGravity(true);
        p.teleportTo(level, by.getX() + 24.5, by.getY() + 40, by.getZ() + 0.5, 0, 0);
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        double[] was = {Double.NaN, 0, 0};
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            wall.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
            Roamers.forTestsPut(at.server, lord.at(by.getX() - 8.5, by.getZ() + 0.5));
            ticks(at, 1);
            helper.onEachTick(() -> Roamers.bearer(lord.id()).ifPresent(c -> {
                if (!Double.isNaN(was[0])) was[2] = Math.max(was[2], Math.hypot(c.getX() - was[0], c.getZ() - was[1]));
                was[0] = c.getX();
                was[1] = c.getZ();
            }));
        }).thenWaitUntil(() -> helper.assertTrue(was[0] > by.getX() + 26, "It gets past the wall: " + (was[0] - by.getX()) + ", " + (was[1] - by.getZ()))).thenExecute(() -> {
            helper.assertTrue(was[2] < 4, "On its own feet: " + was[2]);
            wall.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            held.forEach(c -> level.setChunkForced(c.x, c.z, false));
            at.leave();
        }).thenSucceed();
    }

    /** A lord's party beside a pit, 32 blocks from the test's own box, on its way past it. Those in it can't get out. */
    private record Pit(GameTestHelper helper, Land at, ServerPlayer p, Roamer lord, BlockPos pit, List<BlockPos> walls, List<net.minecraft.world.level.ChunkPos> held) {
        static Pit dig(GameTestHelper helper) {
            ServerPlayer p = TestPlayers.mock(helper);
            Land at = land(helper, p, 400, 0);
            var level = helper.getLevel();
            BlockPos pit = helper.absolutePos(new BlockPos(2, 0, 2)).offset(44, 0, 0);
            var held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(pit), 4).toList();
            held.forEach(c -> level.setChunkForced(c.x, c.z, true));
            List<BlockPos> walls = new java.util.ArrayList<>();
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) if (Math.max(Math.abs(x), Math.abs(z)) > 3) for (int y = 0; y < 14; y++) walls.add(pit.offset(x, y, z));
            p.setInvulnerable(true);
            p.setNoGravity(true);
            p.teleportTo(level, pit.getX() + 0.5, pit.getY() + 40, pit.getZ() + 0.5, 0, -90);
            return new Pit(helper, at, p, Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z()), pit, walls, held);
        }

        void arrive() {
            walls.forEach(w -> helper.getLevel().setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
            Roamers.forTestsPut(at.server, lord.at(pit.getX() + 0.5, pit.getZ() + 20.5));
            ticks(at, 1);
            helper.assertTrue(!column().isEmpty(), "Some walk behind the lord");
        }

        CreatureEntity bearer() {
            return Roamers.bearer(lord.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The party is still seen"));
        }

        List<CreatureEntity> column() {
            CreatureEntity b = bearer();
            return helper.getLevel().getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(pit).inflate(150), c -> c != b && Roamers.walksFor(c).filter(lord.id()::equals).isPresent());
        }

        void in(net.minecraft.world.entity.Entity e) {
            e.teleportTo(pit.getX() + 0.5, pit.getY(), pit.getZ() + 0.5);
        }

        boolean holds(CreatureEntity c) {
            return Math.max(Math.abs(c.getX() - pit.getX() - 0.5), Math.abs(c.getZ() - pit.getZ() - 0.5)) < 4;
        }

        /** Nobody is watched any more: the player is high up over them and looks at the sky. */
        void lookAway() {
            p.teleportTo(helper.getLevel(), bearer().getX(), pit.getY() + 40, bearer().getZ(), 0, -90);
        }

        void together(int many) {
            helper.assertTrue(column().size() == many && !holds(bearer()) && column().stream().noneMatch(this::holds), "All of them are out: " + bearer().position().subtract(pit.getCenter()) + ", " + column().stream().map(c -> c.position().subtract(pit.getCenter())).toList() + " of " + many);
            helper.assertTrue(column().stream().allMatch(c -> c.distanceTo(bearer()) <= 18), "And nobody is left behind: " + column().stream().map(c -> c.distanceTo(bearer())).toList());
        }

        void leave() {
            walls.forEach(w -> helper.getLevel().setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            held.forEach(c -> helper.getLevel().setChunkForced(c.x, c.z, false));
            at.leave();
        }
    }

    /** The 0.43.0 playtest: a ruler went on and two soldiers stood on a ledge. A lord waits for one who can't follow, who is put beside them once nobody looks. */
    @GameTest(template = "floor", batch = "roam_left_behind", timeoutTicks = 1200)
    public static void aLordWaitsForTheirSoldiers(GameTestHelper helper) {
        Pit pit = Pit.dig(helper);
        CreatureEntity[] one = {null};
        int[] many = {0};
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            pit.arrive();
            one[0] = pit.column().get(0);
            many[0] = pit.column().size();
            pit.in(one[0]);
            pit.in(pit.p);
        }).thenIdle(500).thenExecute(() -> {
            helper.assertTrue(pit.holds(one[0]) && !one[0].isRemoved(), "Nobody vanishes before a player's eyes: " + one[0].position());
            helper.assertTrue(pit.bearer().distanceTo(one[0]) < 28, "The lord waits meanwhile: " + pit.bearer().distanceTo(one[0]));
            pit.lookAway();
        }).thenIdle(60).thenExecute(() -> {
            pit.together(many[0]);
            pit.leave();
        }).thenSucceed();
    }

    /** A lord who is stuck isn't moved while a player sees any of their soldiers, and then all of them go together. */
    @GameTest(template = "floor", batch = "roam_together", timeoutTicks = 2400)
    public static void aStuckPartyIsMovedTogether(GameTestHelper helper) {
        Pit pit = Pit.dig(helper);
        CreatureEntity[] one = {null};
        int[] many = {0};
        boolean[] watching = {false};
        helper.onEachTick(() -> {
            if (!watching[0]) return;
            var out = one[0].position().subtract(net.minecraft.world.phys.Vec3.atBottomCenterOf(pit.pit)).multiply(1, 0, 1).normalize().scale(3); // on the side away from the walls
            pit.p.teleportTo(helper.getLevel(), one[0].getX() + out.x, one[0].getY() + 1, one[0].getZ() + out.z, 90, 0); // with their back to where the party would be put
        });
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            pit.arrive();
            one[0] = pit.column().get(0);
            many[0] = pit.column().size();
            pit.in(pit.bearer());
            watching[0] = true;
        }).thenIdle(720).thenExecute(() -> {
            // Or it has climbed over the edge by itself, as anybody in a hole does (Unstick), and they are still with it.
            helper.assertTrue(!pit.holds(one[0]) && (pit.holds(pit.bearer()) || pit.column().stream().allMatch(c -> c.distanceTo(pit.bearer()) <= 18)),
                    "Out of sight itself, it isn't moved on without them while one of its soldiers is watched: " + pit.bearer().position() + ", " + pit.column().stream().map(c -> c.position()).toList());
            watching[0] = false;
            pit.lookAway();
        }).thenWaitUntil(() -> pit.together(many[0])).thenExecute(() -> { // every step nearer to where it goes, in the pit too, gives it 30 seconds more
            pit.leave();
        }).thenSucceed();
    }

    /**
     * A cart that has fallen into a ravine gets itself out, with a player looking on (0.43.0 playtest: "this dude stuck in a ditch"), and none
     * is put down in one: its place is on firm ground beside it.
     */
    @GameTest(template = "floor", batch = "roam_cart_ditch", timeoutTicks = 600)
    public static void aCartInADitchGetsOut(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos pit = helper.absolutePos(new BlockPos(2, 0, 2)).offset(44, 0, 0);
        var held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(pit), 4).toList();
        held.forEach(c -> level.setChunkForced(c.x, c.z, true));
        List<BlockPos> walls = new java.util.ArrayList<>();
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) if (Math.max(Math.abs(x), Math.abs(z)) > 3) for (int y = 0; y < 14; y++) walls.add(pit.offset(x, y, z));
        dev.primordia.neoforge.civ.vehicle.VehicleEntity[] cart = new dev.primordia.neoforge.civ.vehicle.VehicleEntity[1];
        Runnable over = () -> {
            if (cart[0] != null) cart[0].discard();
            walls.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            held.forEach(c -> level.setChunkForced(c.x, c.z, false));
        };
        helper.startSequence().thenExecuteAfter(20, () -> {
            try {
                walls.forEach(w -> level.setBlockAndUpdate(w, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()));
                var g = dev.primordia.neoforge.civ.road.Grounds.of(level);
                net.minecraft.world.phys.Vec3 in = new net.minecraft.world.phys.Vec3(pit.getX() + 0.5, pit.getY(), pit.getZ() + 0.5), place = in.add(0, 0, 24);
                helper.assertTrue(dev.primordia.neoforge.civ.road.Grounds.hole(level, in.x, in.z), "The pit is a hole");
                net.minecraft.world.phys.Vec3 down = dev.primordia.neoforge.civ.vehicle.RoadDriver.firm(level, g, in, 0, 1);
                helper.assertTrue(down != null && Math.abs(down.z - in.z) > 6 && !dev.primordia.neoforge.civ.road.Grounds.hole(level, down.x, down.z), "A cart whose place is in a hole is put down beside it: " + down);
                var v = dev.primordia.neoforge.civ.vehicle.Vehicles.VEHICLE.get().create(level);
                v.setDesign(dev.primordia.core.civ.rival.RoadParties.design(dev.primordia.core.civ.rival.RoadParties.Kind.TRADE, 0xC83A32), null, true);
                v.moveTo(in.x, in.y, in.z, 0, 0);
                level.addFreshEntity(v);
                cart[0] = v;
                p.setInvulnerable(true);
                p.setNoGravity(true);
                p.teleportTo(level, in.x, in.y + 12, in.z, 0, 90); // right above it, looking down at it
                var driver = new dev.primordia.neoforge.civ.vehicle.RoadDriver();
                for (int i = 0; i < dev.primordia.neoforge.civ.vehicle.RoadDriver.SUNK_AFTER - 1; i++) driver.drive(level, v, place, 0, 1);
                helper.assertTrue(Math.abs(v.getZ() - in.z) < 4, "For a moment it tries by itself: " + v.position());
                for (int i = 0; i < 3; i++) driver.drive(level, v, place, 0, 1);
                helper.assertTrue(Math.abs(v.getZ() - in.z) > 6 && !dev.primordia.neoforge.civ.vehicle.RoadDriver.sunk(level, v), "Then it is out, on firm ground, whoever looks on: " + v.position());
            } finally {
                over.run();
            }
        }).thenSucceed();
    }

    /** The 0.43.0 playtest: a party took forever over a river and was put across it. It swims over together, at a steady pace, and climbs out. */
    @GameTest(template = "floor", batch = "roam_river", timeoutTicks = 1200)
    public static void aPartySwimsAWideRiver(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, 400, 0);
        var level = helper.getLevel();
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2)).offset(32, 0, 0); // clear of the test's own box
        BlockPos bank = by.offset(16, 0, 0);
        int wide = 30;
        List<net.minecraft.world.level.ChunkPos> held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(bank.offset(wide / 2, 0, 0)), 6).toList();
        held.forEach(c -> level.setChunkForced(c.x, c.z, true));
        Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.LinkedHashMap<>();
        Runnable dry = () -> { // the river is 30 wide and 145 long, over other tests' ground: it goes whether the test passes or not
            was.forEach((b, s) -> level.setBlock(b, s, 2));
            was.clear();
            held.forEach(c -> level.setChunkForced(c.x, c.z, false));
        };
        whenFailed(helper, dry);
        p.setNoGravity(true);
        p.setInvulnerable(true);
        p.teleportTo(level, bank.getX() + wide / 2.0, by.getY() + 25, by.getZ() + 0.5, 0, 90); // sees all of them all the way
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        Map<UUID, net.minecraft.world.phys.Vec3> last = new java.util.HashMap<>();
        double[] most = {0, 0}; // the longest step of anybody, and the farthest one was behind
        int[] ticks = {0, 0, 0}; // the lord in the water, the last of them over, how many they are
        java.util.function.Supplier<List<CreatureEntity>> all = () -> level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(bank).inflate(150), c -> Roamers.walksFor(c).filter(lord.id()::equals).isPresent());
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            for (int y = -5; y < -1; y++) for (int x = 0; x < wide; x++) for (int z = -72; z <= 72; z++) {
                BlockPos b = bank.offset(x, y, z);
                was.put(b, level.getBlockState(b));
                level.setBlock(b, (y == -5 ? net.minecraft.world.level.block.Blocks.STONE : net.minecraft.world.level.block.Blocks.WATER).defaultBlockState(), 2);
            }
            // What an earlier test in the same world has left standing there, such as the invisible walls round its houses, would hold them up in the water.
            for (int y = -1; y < 12; y++) for (int x = -4; x < wide + 12; x++) for (int z = -72; z <= 72; z++) {
                BlockPos b = bank.offset(x, y, z);
                if (!level.getBlockState(b).isAir()) level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            }
            Roamers.forTestsPut(at.server, lord.at(by.getX() - 0.5, by.getZ() + 0.5));
            ticks(at, 1);
            ticks[2] = all.get().size();
            helper.assertTrue(ticks[2] > 1, "Some walk behind the lord");
            helper.onEachTick(() -> {
                CreatureEntity first = Roamers.bearer(lord.id()).orElse(null);
                if (first == null) return;
                for (CreatureEntity c : all.get()) {
                    var before = last.put(c.getUUID(), c.position());
                    if (before != null) most[0] = Math.max(most[0], c.position().distanceTo(before));
                    most[1] = Math.max(most[1], c.distanceTo(first));
                }
                if (first.isInWater()) ticks[0]++;
                if (ticks[0] > 0) ticks[1]++;
            });
        }).thenWaitUntil(() -> {
            var now = all.get();
            helper.assertTrue(now.size() == ticks[2] && now.stream().allMatch(c -> c.getX() > bank.getX() + wide + 1 && !c.isInWater()), "They are all over the river: "
                    + now.stream().map(c -> c.position().subtract(bank.getCenter())).toList() + " after " + ticks[1] + ", farthest behind " + most[1] + ", longest step " + most[0]);
        }).thenExecute(() -> {
            String how = "in the water " + ticks[0] + " ticks, all over after " + ticks[1] + ", farthest behind " + most[1] + ", longest step " + most[0];
            helper.assertTrue(most[0] < 2, "On their own feet: " + how);
            helper.assertTrue(ticks[1] < 400, "Without dawdling: " + how);
            // On land a lord stops for whoever is more than 16 behind (ArmyWalk.LEFT), so 16 is where he begins to wait and not the farthest anybody gets;
            // and in the water he goes on to the bank and waits there. Past 16 by more than the 4 at which a swimmer hurries (SPREAD), somebody was left.
            helper.assertTrue(most[1] < 20, "And together: " + how);
            dry.run();
            at.leave();
        }).thenSucceed();
    }

    /**
     * The 0.49.0 playtest: a ruler on his way to a raid stood on a badlands hillside, and then in the river below it. The ledges are two and three blocks high, which the way is planned
     * over, and a body takes one. Before a player's eyes nobody is put further on for five minutes, so the party has to get over by itself.
     */
    @GameTest(template = "floor", batch = "roam_ledges", timeoutTicks = 1200)
    public static void aPartyGetsOverAHillOfLedges(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY + again(18), 18);
        var level = helper.getLevel();
        int ground = level.getChunk(new BlockPos(at.a.x() + 48, 0, at.a.z())).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.a.x() + 48, at.a.z()) + 1;
        BlockPos foot = new BlockPos(at.a.x() + 48, ground, at.a.z());
        int[] tops = {3, 6, 8, 8, 6, 3}; // each four blocks deep, and right across the way: there is no way round. Before it lies water
        List<net.minecraft.world.level.ChunkPos> held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(foot), 6).toList();
        held.forEach(c -> level.setChunkForced(c.x, c.z, true));
        Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.LinkedHashMap<>();
        Runnable flat = () -> {
            was.forEach((b, s) -> level.setBlock(b, s, 2));
            was.clear();
            held.forEach(c -> level.setChunkForced(c.x, c.z, false));
        };
        whenFailed(helper, flat);
        p.setNoGravity(true);
        p.setInvulnerable(true);
        p.teleportTo(level, foot.getX() + 12.5, foot.getY() + 30, foot.getZ() + 0.5, 0, 90); // sees all of them all the way
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        java.util.function.Supplier<List<CreatureEntity>> all = () -> level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(foot).inflate(150), c -> Roamers.walksFor(c).filter(lord.id()::equals).isPresent());
        Map<UUID, net.minecraft.world.phys.Vec3> last = new java.util.HashMap<>();
        double[] most = {0};
        int[] seen = {0, 0};
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            for (int x = 0; x < tops.length * 4; x++) for (int z = -72; z <= 72; z++) for (int y = 0; y < tops[x / 4]; y++) {
                BlockPos b = foot.offset(x, y, z);
                was.put(b, level.getBlockState(b));
                level.setBlock(b, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
            }
            for (int x = -6; x < 0; x++) for (int z = -72; z <= 72; z++) for (int y = -2; y < 0; y++) {
                BlockPos b = foot.offset(x, y, z);
                was.put(b, level.getBlockState(b));
                level.setBlock(b, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
            }
            Roamers.forTestsPut(at.server, lord.at(foot.getX() - 11.5, foot.getZ() + 0.5));
            ticks(at, 1);
            seen[0] = all.get().size();
            helper.assertTrue(seen[0] > 1, "Some walk behind the lord");
            helper.onEachTick(() -> {
                seen[1]++;
                for (CreatureEntity c : all.get()) {
                    var before = last.put(c.getUUID(), c.position());
                    if (before != null) most[0] = Math.max(most[0], Math.hypot(c.getX() - before.x, c.getZ() - before.z));
                }
            });
        }).thenWaitUntil(() -> {
            var now = all.get();
            helper.assertTrue(now.size() == seen[0] && now.stream().allMatch(c -> c.getX() > foot.getX() + tops.length * 4 + 1), "They are all over the hill: " + now.stream().map(c -> c.position().subtract(foot.getCenter())).toList() + " after " + seen[1]);
        }).thenExecute(() -> {
            helper.assertTrue(most[0] < 2, "On their own feet, over after " + seen[1] + " ticks: longest step " + most[0]);
            flat.run();
            at.leave();
        }).thenSucceed();
    }

    /**
     * The 0.44.0 playtest: a ruler on his way to raid a tribe stood in a cave. The way is planned over the open ground, but each step of it is
     * Minecraft's own path finding, which takes a tunnel when that is the flatter way. A party keeps above ground, and one that is under it comes up.
     */
    @GameTest(template = "floor", batch = "roam_cave", timeoutTicks = 2400)
    public static void aPartyKeepsOutOfACave(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        // Far from every other test: the hill and the party would stand on the ground of the tests beside this one, and did, in CI.
        Land at = land(helper, p, AWAY + again(16), 16);
        var level = helper.getLevel();
        // The hill stands on the ground there, which lies lower than a test's own floor: one that hangs a block over it cannot be climbed at all.
        int ground = level.getChunk(new BlockPos(at.a.x() + 48, 0, at.a.z())).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.a.x() + 48, at.a.z()) + 1;
        BlockPos by = new BlockPos(at.a.x() + 32, ground, at.a.z()), hill = by.offset(16, 0, 0);
        List<net.minecraft.world.level.ChunkPos> held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(hill), 5).toList();
        held.forEach(c -> level.setChunkForced(c.x, c.z, true));
        Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.LinkedHashMap<>();
        Runnable flat = () -> {
            was.forEach((b, s) -> level.setBlock(b, s, 2));
            was.clear();
            held.forEach(c -> level.setChunkForced(c.x, c.z, false));
        };
        whenFailed(helper, flat);
        p.setNoGravity(true);
        p.setInvulnerable(true);
        p.teleportTo(level, hill.getX() + 0.5, by.getY() + 25, by.getZ() + 0.5, 0, 90); // sees all of them all the way
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        java.util.function.Supplier<List<CreatureEntity>> all = () -> level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(hill).inflate(150), c -> Roamers.walksFor(c).filter(lord.id()::equals).isPresent());
        int[] seen = {0, 0}; // how many they are, and looks at which one of them was under ground
        boolean[] watch = {false};
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            // A hill that looks walkable from above, but whose foot is a ledge two blocks high, with a tunnel straight through it on the way:
            // the only way a walker finds toward the top is the one under ground. The open way goes round.
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) for (int y = 0; y < 8 - Math.max(Math.abs(x), Math.abs(z)); y++) {
                BlockPos b = hill.offset(x, y, z);
                was.put(b, level.getBlockState(b));
                level.setBlock(b, (Math.abs(z) <= 1 && y < 3 ? net.minecraft.world.level.block.Blocks.AIR : net.minecraft.world.level.block.Blocks.STONE).defaultBlockState(), 2);
            }
            helper.assertTrue(Roamers.underGround(level, hill) && !Roamers.underGround(level, hill.offset(0, 8, 0)) && !Roamers.underGround(level, hill.offset(-9, 0, 0)),
                    "The middle of the tunnel is under ground; the top of the crag and the land before it are not");
            BlockPos put = dev.primordia.neoforge.civ.road.Grounds.stand(level, hill.getX() + 0.5, hill.getZ() + 0.5, at.b.x(), at.b.z());
            helper.assertTrue(!Roamers.underGround(level, put), "A party whose place is over a cave comes into the world on top of it, not in it: " + put);
            Roamers.forTestsPut(at.server, lord.at(hill.getX() - 13.5, hill.getZ() + 0.5));
            ticks(at, 1);
            seen[0] = all.get().size();
            helper.assertTrue(seen[0] > 1, "Some walk behind the lord");
            watch[0] = true;
            helper.onEachTick(() -> {
                // Its inner part: one who looks into the mouth, where the way up the hill seems nearest, and turns round has not gone through.
                if (watch[0] && all.get().stream().anyMatch(c -> Math.abs(c.getX() - hill.getX() - 0.5) < 3 && Roamers.underGround(level, c.blockPosition()))) seen[1]++;
            });
        }).thenWaitUntil(() -> {
            var now = all.get();
            helper.assertTrue(now.size() == seen[0] && now.stream().allMatch(c -> c.getX() > hill.getX() + 9), "They are all past the hill: " + now.stream().map(c -> c.position().subtract(hill.getCenter())).toList() + ", under ground for " + seen[1]);
        }).thenExecute(() -> {
            helper.assertTrue(seen[1] == 0, "And nobody went through the tunnel: under ground for " + seen[1] + " ticks");
            // One who is down there all the same walks out.
            watch[0] = false;
            Roamers.bearer(lord.id()).orElseThrow().teleportTo(hill.getX() + 0.5, hill.getY(), hill.getZ() + 0.5);
        }).thenIdle(2).thenExecute(() -> helper.assertTrue(Roamers.underGround(level, Roamers.bearer(lord.id()).orElseThrow().blockPosition()), "The lord is put into the tunnel"))
        .thenWaitUntil(() -> {
            CreatureEntity lead = Roamers.bearer(lord.id()).orElse(null);
            helper.assertTrue(lead != null && !Roamers.underGround(level, lead.blockPosition()) && Math.abs(lead.getZ() - hill.getZ()) < 12 && Math.abs(lead.getX() - hill.getX()) < 40,
                    "He comes up out of it: " + (lead == null ? "gone" : lead.position().subtract(hill.getCenter())) + ", all of them " + all.get().stream().map(c -> c.position().subtract(hill.getCenter())).toList());
        }).thenExecute(() -> {
            flat.run();
            at.leave();
        }).thenSucceed();
    }

    /** The 0.43.0 playtest: a lord and their soldiers went for a rabbit. Nobody on the march hunts as a wild creature of their kind does, who leads least of all. */
    @GameTest(template = "floor", batch = "roam_rabbit")
    public static void nobodyOnTheMarchHuntsAnimals(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var level = helper.getLevel();
        var meat = Presets.ALL.get("hexapod").apply(p.getUUID());
        Land at = land(helper, p, AWAY, 0, meat);
        BlockPos here = helper.absolutePos(new BlockPos(2, 0, 2)).offset(16, 0, 0); // open ground beside the test's own box
        // The look itself happens on the test's own floor. The open ground beside it is not its own: a bigger arena that stood there before can
        // have left its stone floor, and the rabbit was put inside it, out of sight (found on PR 1432).
        var rabbit = helper.spawn(net.minecraft.world.entity.EntityType.RABBIT, new BlockPos(5, 2, 3));
        rabbit.setNoAi(true);
        BlockPos spot = rabbit.blockPosition().below().west(4);
        helper.assertTrue(level.getBlockState(spot).isSolid() && level.getBlockState(rabbit.blockPosition().below()).isSolid() && level.getBlockState(rabbit.blockPosition()).isAir(), "Both stand on the test's floor");
        try {
            CreatureEntity wild = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
            wild.setGenome(meat);
            Armies.set(level, wild, spot);
            level.addFreshEntity(wild);
            helper.assertTrue(goesFor(wild, rabbit), "A wild one of their kind hunts it");
            wild.discard();
            Squad troop = null;
            for (boolean robbers : new boolean[]{true, false}) { // the lord after them: together they would fight
                Roamer r = robbers ? Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), here.getX(), here.getZ()) : Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
                troop = r.roster().stacks().get(0);
                Roamers.forTestsPut(at.server, r.at(here.getX() + 0.5, here.getZ() + 0.5));
                p.teleportTo(level, here.getX() + 0.5, here.getY() + 20, here.getZ() + 0.5, 0, 0);
                ticks(at, 1);
                List<CreatureEntity> all = level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(here).inflate(60), c -> Roamers.walksFor(c).filter(r.id()::equals).isPresent());
                CreatureEntity leader = Roamers.bearer(r.id()).orElseThrow();
                helper.assertTrue(all.size() > 1 && all.contains(leader), "A leader and those behind: " + all.size());
                for (CreatureEntity c : all) {
                    Armies.set(level, c, spot);
                    helper.assertTrue(c.diet().eatsMeat() && !goesFor(c, rabbit), (c == leader ? "The leader" : "A soldier") + " of " + (r.lord() ? "a lord's party" : "robbers") + " leaves it alone");
                }
                Roamers.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));
            }
            // A city's army and a player's are made of the same.
            CreatureEntity soldier = Armies.fighter(level, UUID.randomUUID(), troop, meat, 0).orElseThrow();
            Armies.set(level, soldier, spot);
            level.addFreshEntity(soldier);
            helper.assertTrue(!goesFor(soldier, rabbit), "So does an army's soldier");
            soldier.discard();
        } finally {
            rabbit.discard();
            at.leave();
        }
        helper.succeed();
    }

    /** Whether a creature would ever pick this animal to attack: they look round only now and then. */
    private static boolean goesFor(CreatureEntity c, net.minecraft.world.entity.LivingEntity prey) {
        for (var g : c.targetSelector.getAvailableGoals()) {
            if (!(g.getGoal() instanceof net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal<?>)) continue;
            for (int i = 0; i < 4000; i++) {
                if (!g.canUse()) continue;
                g.start();
                boolean it = c.getTarget() == prey;
                g.stop();
                c.setTarget(null);
                if (it) return true;
            }
        }
        return false;
    }

    @GameTest(template = "floor", batch = "roam_gate_town", timeoutTicks = 6000)
    public static void aPartyUsesATownsGate(GameTestHelper helper) {
        gate(helper, 24_000, 2, java.util.function.UnaryOperator.identity());
    }

    @GameTest(template = "floor", batch = "roam_gate_village", timeoutTicks = 6000)
    public static void aPartyWalksIntoAVillage(GameTestHelper helper) {
        gate(helper, 25_000, 1, java.util.function.UnaryOperator.identity());
    }

    @GameTest(template = "floor", batch = "roam_gate_castle", timeoutTicks = 6000)
    public static void aPartyUsesACastlesGate(GameTestHelper helper) {
        gate(helper, 26_000, 1, RivalCity::newCastle);
    }

    @GameTest(template = "floor", batch = "roam_gate_big", timeoutTicks = 6000)
    public static void aPartyUsesABigCitysGate(GameTestHelper helper) {
        gate(helper, 27_000, 4, c -> c.on(dev.primordia.core.civ.rival.CityGround.on(dev.primordia.core.civ.CityShape.HARBOUR_FORT, 2).seen(true)));
    }

    private static int gates;
    private static int sieges;

    /**
     * The 0.43.0 playtest: a party was gone twenty blocks before the gate. It comes out of a house and by the gate, and goes in the same way.
     * Nobody is put anywhere on the way, and nobody is gone who isn't through a door inside the wall.
     */
    private static void gate(GameTestHelper helper, int away, int lv, java.util.function.UnaryOperator<RivalCity> as) {
        ServerPlayer p = TestPlayers.mock(helper);
        var level = helper.getLevel();
        Land at = land(helper, p, away, 0);
        boolean castle = away == 26_000;
        var start = castle ? dev.primordia.core.civ.rival.RivalCityRules.castleStart(2) : dev.primordia.core.civ.rival.RivalCityRules.start(lv);
        BlockPos mid = helper.absolutePos(new BlockPos(2, 0, 2)).offset(away, 0, 600 * ++gates); // never where one has stood
        RivalCityData data = RivalCityData.get(at.server);
        data.forgetCity(at.a.id()); // a castle is kept apart from the cities
        data.put(as.apply(new RivalCity(at.a.id(), at.a.name(), at.a.species(), 0, RivalTrait.MERCHANT, at.a.dim(), mid.getX(), RivalCity.UNPLACED, mid.getZ(), lv, castle ? 2 : lv,
                start.citizens(), start.buildings(), start.stock(), 0, -1, List.of(LEATHER), "minecraft:clay_ball", 0, Long.MAX_VALUE, true)));
        if (castle) data.setLord(at.a.id(), at.b.id());
        RivalCity c = RivalCityWorld.buildNow(level, at.a.id()).orElseThrow();
        helper.assertTrue(castle == (c.size() == dev.primordia.core.civ.CitySize.CASTLE), "What was asked for: " + c.size());
        var walls = dev.primordia.core.civ.war.Walls.of(c.ground(), c.size());
        var side = walls.gates().get(0);
        boolean open = RivalCityWorld.wall(at.server, c) == dev.primordia.core.civ.rival.RivalCityLayout.Wall.NONE;
        int edge = (int) c.ground().wayOut(side.dx, side.dz, c.size());
        java.util.function.IntFunction<BlockPos> face = out -> open ? new BlockPos(c.x() + side.dx * (edge + out), c.y() + 1, c.z() + side.dz * (edge + out))
                : new BlockPos(c.x() + walls.face(side, out)[0], c.y() + 1, c.z() + walls.face(side, out)[1]);
        List<net.minecraft.world.level.ChunkPos> held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(face.apply(0)), 5).toList();
        held.forEach(k -> level.setChunkForced(k.x, k.z, true));
        p.setNoGravity(true);
        p.setInvulnerable(true);
        p.teleportTo(level, face.apply(12).getX() + 0.5, c.y() + 30, face.apply(12).getZ() + 0.5, 0, 90);
        java.util.function.ToDoubleFunction<net.minecraft.world.phys.Vec3> out = v -> open ? c.ground().beyond(v.x - c.x() - 0.5, v.z - c.z() - 0.5, c.size()) : walls.out(v.x - c.x() - 0.5, v.z - c.z() - 0.5);
        java.util.function.Predicate<net.minecraft.world.phys.Vec3> gateway = v -> Math.abs(walls.aside(side, v.x - c.x() - 0.5, v.z - c.z() - 0.5)) <= 6;
        Roamer lord = Roamers.forTestsLord(at.server, c.id(), face.apply(30).getX() + 0.5, face.apply(30).getZ() + 0.5);
        Map<UUID, net.minecraft.world.phys.Vec3> last = new java.util.HashMap<>();
        List<String> wrong = new java.util.ArrayList<>();
        int[] most = {0};
        boolean[] on = {false};
        java.util.function.Supplier<List<CreatureEntity>> all = () -> level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(face.apply(0)).inflate(140), e -> Roamers.forTestsSeen(e).filter(lord.id()::equals).isPresent());
        helper.onEachTick(() -> {
            if (!on[0]) return;
            var now = all.get();
            most[0] = Math.max(most[0], now.size());
            for (CreatureEntity e : now) {
                var v = e.position();
                var before = last.put(e.getUUID(), v);
                if (before == null) continue;
                if (v.distanceTo(before) > 2) wrong.add("put from " + before + " to " + v);
                if (!open && out.applyAsDouble(before) * out.applyAsDouble(v) < 0 && !gateway.test(v)) wrong.add("over the wall at " + v.subtract(c.x(), c.y(), c.z()));
            }
        });
        java.util.function.Supplier<String> how = () -> all.get().stream().map(e -> "%.1f out, %s".formatted(out.applyAsDouble(e.position()), e.position().subtract(c.x(), c.y(), c.z()))).toList() + " " + wrong;
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            on[0] = true;
            Roamers.forTestsPut(at.server, lord.with(new dev.primordia.core.civ.roam.Roamer.Purpose(Goal.SUPPLY, c.id(), lord.x(), lord.z(), 0)).withInside(1));
            ticks(at, 1);
            helper.assertTrue(!all.get().isEmpty() && all.get().stream().allMatch(e -> out.applyAsDouble(e.position()) < -2), "They come out from inside: " + how.get());
        }).thenWaitUntil(() -> helper.assertTrue(most[0] > 1 && all.get().size() == most[0] && all.get().stream().allMatch(e -> out.applyAsDouble(e.position()) > 3), "All of them are outside: " + how.get())).thenExecute(() -> {
            helper.assertTrue(wrong.isEmpty(), "By the gate, on their own feet: " + how.get());
            on[0] = false;
            last.clear();
            Roamers.forTestsPut(at.server, at.get(lord).with(new dev.primordia.core.civ.roam.Roamer.Purpose(Goal.MUSTER, c.id(), 0, 0, 0)).at(face.apply(16).getX() + 0.5, face.apply(16).getZ() + 0.5));
            most[0] = 0;
        }).thenExecute(() -> {
            Roamers.forTestsShow(at.server, lord.id());
            on[0] = true;
            helper.assertTrue(all.get().size() > 1 && all.get().stream().allMatch(e -> out.applyAsDouble(e.position()) > 3), "They are before the gate: " + how.get());
            Roamers.forTestsHome(at.server, lord.id());
            helper.assertTrue(!at.out(lord) && all.get().size() > 1, "Home, and still to be seen: " + how.get());
        }).thenWaitUntil(() -> helper.assertTrue(all.get().isEmpty(), "They are all in: " + how.get())).thenExecute(() -> {
            helper.assertTrue(wrong.isEmpty(), "By the gate, on their own feet: " + wrong);
            helper.assertTrue(last.size() > 1 && last.values().stream().allMatch(v -> out.applyAsDouble(v) < -2), "Nobody is gone before they are inside: " + last.values().stream().map(out::applyAsDouble).toList());
            held.forEach(k -> level.setChunkForced(k.x, k.z, false));
            at.leave();
        }).thenSucceed();
    }

    /**
     * The 0.43.0 playtest: a lord who besieged a city only stood there, and then 365 troops were gone at once. Up out of a dip they come before the
     * gate, tents and engines go up, and the assault is fought at the gate, a few falling at a time, until the camp is taken down.
     */
    @GameTest(template = "floor", batch = "roam_siege_seen", timeoutTicks = 9000)
    public static void aLordsSiegeIsSeen(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var level = helper.getLevel();
        int row = ++sieges;
        Land at = land(helper, p, 34_000, row);
        MinecraftServer server = at.server;
        RivalCityData data = RivalCityData.get(server);
        var start = dev.primordia.core.civ.rival.RivalCityRules.start(3);
        BlockPos mid = helper.absolutePos(new BlockPos(2, 0, 2)).offset(34_000, 0, row * 3000 + 600);
        data.put(new RivalCity(at.b.id(), at.b.name(), at.b.species(), 0, RivalTrait.MERCHANT, at.b.dim(), mid.getX(), RivalCity.UNPLACED, mid.getZ(), 3, 3,
                start.citizens(), start.buildings(), start.stock(), 0, -1, List.of(LEATHER), "minecraft:clay_ball", 0, Long.MAX_VALUE, true));
        RivalCity c = RivalCityWorld.buildNow(level, at.b.id()).orElseThrow(), far = city(helper, "Lastholm", 34_600, row * 3000 + 1000, at.b.species());
        Set<UUID> all = Set.of(at.a.id(), c.id(), far.id());
        // What it leaves behind had the test of the castle fail after it.
        whenFailed(helper, () -> {
            LordSieges.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            RivalCityWorld.forget(server, far.id());
            RivalActs.Data.get(server).forget(far.id());
            data.forgetCity(far.id());
        });
        var walls = dev.primordia.core.civ.war.Walls.of(c.ground(), c.size());
        var side = walls.gates().get(0);
        java.util.function.BiFunction<Integer, Integer, BlockPos> spot = (out, aside) -> new BlockPos(c.x() + walls.face(side, out)[0] + (side.dx == 0 ? aside : 0), c.y(), c.z() + walls.face(side, out)[1] + (side.dz == 0 ? aside : 0));
        List<net.minecraft.world.level.ChunkPos> held = net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(spot.apply(20, 0)), 6).toList();
        held.forEach(k -> level.setChunkForced(k.x, k.z, true));
        // Where they come from the land lies three blocks lower, a step at a time.
        for (int out = 18; out <= 60; out++) for (int aside = -24; aside <= 24; aside++) for (int up = 0; up > -Math.min(3, (out - 15) / 3); up--) {
            BlockPos b = spot.apply(out, aside).above(up);
            level.setBlock(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            if (level.getBlockState(b.below()).isAir()) level.setBlock(b.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
        }
        p.setNoGravity(true);
        p.setInvulnerable(true);
        p.teleportTo(level, spot.apply(24, 0).getX() + 0.5, c.y() + 30, spot.apply(24, 0).getZ() + 0.5, 0, 90);
        Civilizations.ensure(server, List.of(c, far));
        LordSieges.forTestsHold(c.id(), true); // with one engine up they may storm at any look, and would have the city before the rest is seen
        RealmWars.forTestsWar(server, at.a.id(), c.id());
        BlockPos from = spot.apply(48, 5);
        Roamer lord = Roamers.forTestsLord(server, at.a.id(), from.getX() + 0.5, from.getZ() + 0.5);
        var home = lord.roster().stacks().get(0).home();
        var kind = SiegeGameTests.body("arm_claw");
        dev.primordia.neoforge.civ.war.Garrisons.look(server, kind);
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).ensureWild(kind, "Wallcreepers");
        Roster many = new Roster(List.of(new Squad(UUID.randomUUID(), Squad.Rank.VETERAN, java.util.Optional.empty(), 400, List.of(), kind.id(), home, 0, 0)));
        Roamers.forTestsPut(server, lord.with(many).with(new Roamer.Purpose(Goal.BESIEGE, c.id(), from.getX() + 0.5, from.getZ() + 0.5, 0)));
        java.util.TreeSet<Integer> sizes = new java.util.TreeSet<>();
        int[] most = new int[7], climbs = new int[2], storm = new int[2];
        helper.onEachTick(() -> {
            if (LordSieges.forTestsStorms(c.id()) && storm[0]++ == 0) storm[1] = data.get(c.id()).orElseThrow().roster().size();
            int[] seen = LordSieges.forTestsSeen(c.id()), up = LordSieges.forTestsClimbs(c.id());
            for (int i = 0; i < 2; i++) climbs[i] = Math.max(climbs[i], up[i]);
            if (storm[0] > 0) LordSieges.forTestsHold(c.id(), climbs[0] == 0 || climbs[1] == 0); // a quick assault can be over before anybody is at the wall
            for (int i = 0; i < most.length; i++) most[i] = Math.max(most[i], seen[i]);
            Roamers.get(server, lord.id()).ifPresent(r -> sizes.add(r.roster().fit(dev.primordia.neoforge.clock.WorldClock.day(server))));
        });
        java.util.function.Supplier<String> how = () -> java.util.Arrays.toString(LordSieges.forTestsSeen(c.id())) + " most " + java.util.Arrays.toString(most) + " " + Roamers.get(server, lord.id()).map(r -> r.purpose() + " at " + r.x() + ", " + r.z()).orElse("gone") + ", gate " + spot.apply(0, 0) + " " + LordSieges.on(server, c.id());
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(LordSieges.on(server, c.id()).isPresent(), "They come up to the gate and besiege it: " + how.get());
            var post = spot.apply(14, 0);
            var b = Roamers.bearer(lord.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("Nobody to be seen: " + how.get()));
            helper.assertTrue(Math.hypot(b.getX() - post.getX() - 0.5, b.getZ() - post.getZ() - 0.5) <= 4, "Before the gate: " + b.position() + " " + how.get());
        }).thenWaitUntil(() -> {
            int[] seen = LordSieges.forTestsSeen(c.id());
            helper.assertTrue(seen[0] > 0 && seen[1] == 0 && seen[2] == 5 && seen[5] > 0, "A fire and people about it, and a bar for whoever is near: " + how.get());
        }).thenExecute(() -> {
            var camp = LordSieges.on(server, c.id()).orElseThrow();
            LordSieges.forTestsCamp(server, new LordSieges.Camp(c.id(), camp.by(), camp.plan(), 2, 0, 1000, 0));
        }).thenWaitUntil(() -> helper.assertTrue(LordSieges.forTestsSeen(c.id())[0] > 40 && LordSieges.forTestsSeen(c.id())[1] >= 10, "Tents, and an engine: " + how.get())).thenExecute(() -> {
            var camp = LordSieges.on(server, c.id()).orElseThrow();
            LordSieges.forTestsCamp(server, new LordSieges.Camp(c.id(), camp.by(), camp.plan(), camp.plan().size() + 1, 0, 48000, 1));
            // Its own dozen could fall in three rounds, by luck, and then there was no assault to be seen.
            data.put(data.get(c.id()).map(x -> x.withGarrison(dev.primordia.core.civ.rival.Garrisons.with(x, List.of(new Squad(UUID.randomUUID(), Squad.Rank.GUARD, java.util.Optional.empty(), 30, List.of(), c.species(),
                    new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.CITY, c.id()), 0, 0))))).orElseThrow());
            LordSieges.forTestsHold(c.id(), false);
        }).thenWaitUntil(() -> helper.assertTrue(LordSieges.on(server, c.id()).isEmpty(), "It ends: " + how.get())).thenExecute(() -> {
            helper.assertTrue(Civilizations.together(server, at.a.id(), c.id()), "The city is theirs");
            helper.assertTrue(most[1] > 30 && most[2] >= 5 && most[3] >= 6 && most[4] >= 4 && most[6] >= 6, "Engines, and a fight at the gate: " + how.get());
            helper.assertTrue(climbs[0] >= 1 && climbs[1] >= 1, "Those who climb go up the wall: " + java.util.Arrays.toString(climbs) + " in " + storm[0] + " ticks against " + storm[1]);
            helper.assertTrue(sizes.size() >= 4, "They fall a few at a time: " + sizes);
        }).thenWaitUntil(() -> helper.assertTrue(java.util.Arrays.stream(LordSieges.forTestsSeen(c.id())).sum() + java.util.Arrays.stream(LordSieges.forTestsClimbs(c.id())).sum() == 0, "All of it is packed up: " + how.get())).thenExecute(() -> {
            held.forEach(k -> level.setChunkForced(k.x, k.z, false));
            LordSieges.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            RivalCityWorld.forget(server, far.id());
            RivalActs.Data.get(server).forget(far.id());
            data.forgetCity(far.id());
            at.leave();
        }).thenSucceed();
    }

    /** Two sides weigh each other at dawn: war when there is more to win than to risk, and no new war while a truce holds. */
    @GameTest(template = "floor", batch = "roam_war_dawn")
    public static void sidesGoToWarAndMakePeace(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 5);
        Set<UUID> both = Set.of(at.a.id(), at.b.id());
        try {
            double[] weighed = RealmWars.forTestsWeigh(at.server, at.a.id(), at.b.id()).orElseThrow();
            helper.assertTrue(weighed[0] >= weighed[1] && weighed[6] == 1, "A lone neighbour as strong as oneself is worth a war: " + java.util.Arrays.toString(weighed));
            helper.assertTrue(!RealmWars.atWar(at.server, at.a.id(), at.b.id()), "Nobody is at war before a dawn");
            RealmWars.forTestsDawn(at.server, both, () -> 0);
            helper.assertTrue(RealmWars.atWar(at.server, at.a.id(), at.b.id()) && RealmWars.atWar(at.server, at.b.id()) && RealmWars.enemies(at.server, at.a.id()).contains(at.b.name()), "At dawn one of them goes to war");
            helper.assertTrue(RealmWars.forTestsReadsBack(at.server), "Kept as written");
            // A raid in a war counts for the peace.
            RivalActs.raidCity(at.server, at.a, at.b);
            var war = RealmWars.state(at.server).war(RealmWars.side(at.server, at.a.id()), RealmWars.side(at.server, at.b.id())).orElseThrow();
            helper.assertTrue(war.raidsA() + war.raidsB() == 1, "A raid is counted: " + war);
            RealmWars.forTestsPeace(at.server, at.a.id(), at.b.id());
            RealmWars.forTestsDawn(at.server, both, () -> 0);
            helper.assertTrue(!RealmWars.atWar(at.server, at.a.id(), at.b.id()), "After a peace nobody begins anything for five dawns");
        } finally {
            RealmWars.forTestsForget(at.server, both);
            at.leave();
        }
        helper.succeed();
    }

    /** An ally goes to war for the side that is attacked, and has peace with it. Nobody is called out of a truce. */
    @GameTest(template = "floor", batch = "roam_allies")
    public static void anAllyComesToHelp(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 5);
        MinecraftServer server = at.server;
        RivalCity far = city(helper, "Pactholt", AWAY + 600, 5 * 3000, at.b.species());
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), far.id());
        try {
            helper.assertTrue(RealmPacts.forTestsAlly(server, at.a.id(), at.b.id()) && RealmPacts.ally(server, at.a.id()).equals(java.util.Optional.of(RealmWars.side(server, at.b.id()))), "Two sides are allies");
            helper.assertTrue(RealmPacts.warns(server, at.a.id()).isPresent() && RealmPacts.warns(server, far.id()).isEmpty(), "Whoever would attack one is told of the other");
            RealmWars.forTestsWar(server, far.id(), at.a.id());
            helper.assertTrue(!RealmWars.atWar(server, at.b.id(), far.id()), "Nobody was called yet");
            RealmWars.forTestsCalled(server, far.id(), at.a.id());
            helper.assertTrue(RealmWars.atWar(server, at.b.id(), far.id()) && !RealmWars.atWar(server, at.a.id(), at.b.id()), "The ally goes to war with the attacker");
            helper.assertTrue(RealmPacts.state(server).calls().size() == 1 && RealmPacts.forTestsReadsBack(server), "Kept as written: " + RealmPacts.state(server));
            RealmWars.forTestsPeace(server, far.id(), at.a.id());
            helper.assertTrue(!RealmWars.atWar(server, at.b.id(), far.id()) && RealmPacts.state(server).calls().isEmpty(), "Its peace is the ally's too");
            helper.assertTrue(RealmPacts.ally(server, at.a.id()).isPresent(), "They are allies still");
            RealmWars.forTestsWar(server, far.id(), at.a.id());
            RealmWars.forTestsCalled(server, far.id(), at.a.id());
            helper.assertTrue(!RealmWars.atWar(server, at.b.id(), far.id()) && RealmPacts.ally(server, at.a.id()).isPresent(), "Nobody breaks a truce for an ally, and nobody blames them for it");
        } finally {
            RealmWars.forTestsForget(server, all);
            helper.assertTrue(RealmPacts.state(server).alliances().isEmpty(), "Nothing is left of it");
            RivalCityWorld.forget(server, far.id());
            RivalActs.Data.get(server).forget(far.id());
            RivalCityData.get(server).forgetCity(far.id());
            at.leave();
        }
        helper.succeed();
    }

    /** Two rulers make a trade agreement at dawn: caravans pay the city they visit, and a war ends it. */
    @GameTest(template = "floor", batch = "roam_trade_pact")
    public static void rulersMakeATradeAgreement(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 5);
        Set<UUID> both = Set.of(at.a.id(), at.b.id());
        UUID a = TradeAgreements.land(at.server, at.a.id()), b = TradeAgreements.land(at.server, at.b.id());
        try {
            Caravans.forTestsNorms();
            Roamer caravan = Roamers.forTestsCaravan(at.server, at.a.id(), at.b.id(), at.a.x() + 200, at.a.z(), Map.of());
            RivalCity to = RivalCityData.get(at.server).get(at.b.id()).orElseThrow();
            int purse = Markets.purse(at.server, to);
            Caravans.arrive(at.server, caravan, to);
            helper.assertTrue(Markets.purse(at.server, to) == purse, "Without one a visit pays nothing");
            TradeAgreements.forTestsDawn(at.server, both, null, () -> 0);
            helper.assertTrue(TradeAgreements.forTestsBetween(at.server, a, b) && TradeAgreements.forTestsReadsBack(at.server), "Alike and neighbours, they agree, and it is kept as written");
            Caravans.arrive(at.server, caravan, to);
            helper.assertTrue(Markets.purse(at.server, to) == purse + dev.primordia.core.civ.CivTuning.money(100), "A partner's visit pays 100: " + (Markets.purse(at.server, to) - purse));
            double[] partner = RealmWars.forTestsWeigh(at.server, at.a.id(), at.b.id()).orElseThrow();
            TradeAgreements.forTestsForget(at.server, Set.of(a, b));
            helper.assertTrue(partner[0] < RealmWars.forTestsWeigh(at.server, at.a.id(), at.b.id()).orElseThrow()[0], "A war on a partner is worth less");
            TradeAgreements.forTestsMake(at.server, a, b);
            RealmWars.forTestsWar(at.server, at.a.id(), at.b.id());
            helper.assertTrue(!TradeAgreements.forTestsBetween(at.server, a, b) && TradeAgreements.grudge(at.server, a, b) == -50 && TradeAgreements.grudge(at.server, b, a) == 0, "A war ends it, and the one attacked remembers");
            helper.assertTrue(!Caravans.open(at.server, at.a, to), "And no caravan goes to an enemy's city");
            TradeAgreements.forTestsDawn(at.server, both, null, () -> 0);
            helper.assertTrue(!TradeAgreements.forTestsBetween(at.server, a, b), "None is made in a war");
        } finally {
            TradeAgreements.forTestsForget(at.server, Set.of(a, b));
            RealmWars.forTestsForget(at.server, both);
            at.leave();
        }
        helper.succeed();
    }

    /** A lord of a night people sees further by night than by day, and one of a day people as far at any hour. */
    @GameTest(template = "floor", batch = "roam_night_lords")
    public static void aNightPeoplesLordSeesByNight(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        for (boolean owls : new boolean[]{true, false}) {
            Land at = land(helper, p, AWAY + 7_000, owls ? 7 : 8, owls ? SkillGameTests.with(p, "eyes_owl") : Presets.ALL.get("starter").apply(p.getUUID()));
            Set<UUID> both = Set.of(at.a.id(), at.b.id());
            var level = helper.getLevel();
            long was = level.getDayTime(), day = Math.floorDiv(was, 24_000L) * 24_000L;
            try {
                RealmWars.forTestsWar(at.server, at.a.id(), at.b.id());
                for (int far : new int[]{90, 150}) for (boolean night : new boolean[]{false, true}) {
                    level.setDayTime(day + (night ? 18_000 : 6_000));
                    Roamer strong = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 150, at.a.z());
                    Roamers.forTestsPut(at.server, strong.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 30, at.a.species(), strong.roster().stacks().get(0).home())))));
                    Roamer weak = Roamers.forTestsLord(at.server, at.b.id(), at.a.x() + 150, at.a.z() + far);
                    Roamers.forTestsPut(at.server, weak.withInside(0).with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 12, at.b.species(), weak.roster().stacks().get(0).home()))))
                            .with(new Roamer.Purpose(Goal.HOME, at.b.id(), at.b.x() + 0.5, at.b.z() + 0.5, 0)));
                    Roamers.forTestsLook(at.server);
                    boolean goes = at.get(strong).purpose().same(Goal.HUNT, weak.id()), should = owls ? night : far == 90; // in sight to plan by: 128 blocks for a people of the day
                    helper.assertTrue(goes == should, (owls ? "A night" : "A day") + " people's lord, somebody " + far + " blocks off by " + (night ? "night" : "day") + ": " + at.get(strong).purpose());
                    Roamers.forTestsForget(at.server, both);
                }
            } finally {
                level.setDayTime(was);
                RealmWars.forTestsForget(at.server, both);
                at.leave();
            }
        }
        helper.succeed();
    }

    /** In a war lords go for each other and for the other side's cities, and the weaker runs for home. */
    @GameTest(template = "floor", batch = "roam_war_lords")
    public static void lordsFightAWar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 6);
        Set<UUID> both = Set.of(at.a.id(), at.b.id());
        PrimordiaConfig.LEADERS_FALL.set(false); // now and then the winner dies of it, and the troops go home without a raid
        try {
            RealmWars.forTestsWar(at.server, at.a.id(), at.b.id());
            Roamer strong = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 150, at.a.z());
            Roamers.forTestsPut(at.server, strong.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 30, at.a.species(), strong.roster().stacks().get(0).home())))));
            Roamer weak = Roamers.forTestsLord(at.server, at.b.id(), at.a.x() + 200, at.a.z());
            Roamers.forTestsPut(at.server, weak.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 12, at.b.species(), weak.roster().stacks().get(0).home()))))
                    .with(new Roamer.Purpose(Goal.HOME, at.b.id(), at.b.x() + 0.5, at.b.z() + 0.5, 0)));
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(strong).purpose().same(Goal.HUNT, weak.id()), "The stronger goes for the enemy lord in sight: " + at.get(strong).purpose());
            helper.assertTrue(at.get(weak).purpose().same(Goal.FLEE, strong.id()) && at.get(weak).x() > weak.x(), "The weaker runs for home: " + at.get(weak).purpose());
            // Behind a wall of their own side's they are safe, and afterwards they are about what they were before.
            Roamers.forTestsPut(at.server, at.get(weak).at(at.b.x() + 0.5 - Roamers.forTestsOut(at.b), at.b.z() + 0.5));
            Roamers.forTestsPut(at.server, at.get(strong).at(at.b.x() - 60, at.b.z()));
            ticks(at, 1);
            helper.assertTrue(at.get(weak).inside() > 0, "They go in at the gate: " + at.get(weak));
            Roamers.forTestsPut(at.server, at.get(strong).at(at.a.x() + 150, at.a.z()));
            Roamers.forTestsPut(at.server, at.get(weak).withInside(1));
            ticks(at, 1);
            helper.assertTrue(at.get(weak).purpose().goal() != Goal.FLEE, "and come out again when nobody is there: " + at.get(weak).purpose());
            Roamers.forTestsPut(at.server, at.get(weak).with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 12, at.b.species(), weak.roster().stacks().get(0).home())))));
            // Caught, they fight; the loser is off the roads or on the run, and the fallen are counted.
            Roamers.forTestsPut(at.server, at.get(weak).at(at.get(strong).x() + 6, at.get(strong).z()));
            Roamers.forTestsLook(at.server);
            var war = RealmWars.state(at.server).war(RealmWars.side(at.server, at.a.id()), RealmWars.side(at.server, at.b.id())).orElseThrow();
            helper.assertTrue(war.losses() > 0 && (!at.out(weak) || at.get(weak).roster().size() < 12), "They fight, and who fell is counted: " + war);
            Roamers.forTestsForget(at.server, Set.of(at.b.id()));
            // With no lord in the way, the next thing is the enemy's city, for one with enough troops for it.
            Roamers.forTestsPut(at.server, at.get(strong).with(new Roster(List.of(Squad.levies(UUID.randomUUID(), at.b.guardsAtMost() * 4, at.a.species(), strong.roster().stacks().get(0).home())))));
            Roamers.forTestsLook(at.server);
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(strong).purpose().same(Goal.RAID, at.b.id()), "Then they go to raid the enemy's city: " + at.get(strong).purpose());
            for (int i = 0; i < 40 && at.get(strong).purpose().goal() == Goal.RAID; i++) ticks(at, 1);
            long food = RivalCityData.get(at.server).get(at.b.id()).orElseThrow().amount(Resource.FOOD);
            war = RealmWars.state(at.server).war(RealmWars.side(at.server, at.a.id()), RealmWars.side(at.server, at.b.id())).orElseThrow();
            helper.assertTrue(food == 80 && war.raidsA() + war.raidsB() == 1 && at.get(strong).purpose().goal() == Goal.HOME, "They carry off a fifth and turn for home: " + food + ", " + at.get(strong).purpose());
            // At peace they pass each other by.
            RealmWars.forTestsPeace(at.server, at.a.id(), at.b.id());
            Roamer other = Roamers.forTestsLord(at.server, at.b.id(), at.get(strong).x() + 6, at.get(strong).z());
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.out(other) && at.get(other).roster().size() == other.roster().size() && at.get(other).purpose().goal() != Goal.FLEE, "At peace lords leave each other be");
        } finally {
            PrimordiaConfig.LEADERS_FALL.set(true);
            RealmWars.forTestsForget(at.server, both);
            at.leave();
        }
        helper.succeed();
    }

    /** A patrol comes out of its city's garrison, drives off robbers in its land and scatters those it catches, leaves those further off, runs from a lord who would beat it, and goes back into the garrison. */
    @GameTest(template = "floor", batch = "roam_patrol")
    public static void aPatrolKeepsTheLandOfItsCity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 14);
        Set<UUID> both = Set.of(at.a.id(), at.b.id());
        try {
            var data = RivalCityData.get(at.server);
            var home = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 100, at.a.z());
            var claimant = home.roster().stacks().get(0).home();
            data.put(at.a.withGarrison(List.of(Squad.trained(UUID.randomUUID(), Squad.Rank.GUARD, java.util.Optional.empty(), 40, at.a.species(), claimant))));
            java.util.function.IntSupplier garrison = () -> data.get(at.a.id()).orElseThrow().roster().size();
            Roamer band = home;
            Roamer patrol = Roamers.forTestsPatrol(at.server, at.a.id());
            int went = patrol.roster().size();
            helper.assertTrue(went >= PatrolRules.STAGE.least() && went <= PatrolRules.STAGE.full() && garrison.getAsInt() == 40 - went, "They come out of its garrison: " + went + ", " + garrison.getAsInt() + " left");
            helper.assertTrue(patrol.purpose().goal() == Goal.PATROL, "It has somewhere to go: " + patrol.purpose());
            boolean came = false, ran = false;
            for (int i = 0; i < 60 && !(came && ran); i++) {
                ticks(at, 1);
                came |= at.get(patrol).purpose().same(Goal.HUNT, band.id());
                ran |= at.get(band).purpose().same(Goal.FLEE, patrol.id());
            }
            helper.assertTrue(came && ran, "It goes for robbers in its land, and they run: " + at.get(patrol).purpose() + ", " + at.get(band).purpose());
            Roamers.forTestsPut(at.server, at.get(band).at(at.get(patrol).x() + 4, at.get(patrol).z()));
            ticks(at, 1);
            helper.assertTrue(!at.out(band) && at.out(patrol), "Robbers in its land are scattered: " + (at.out(patrol) ? at.get(patrol) : "no patrol"));
            // The fight may cost it enough troops to send it home by itself, which isn't what the rest asks: whole again.
            Roamers.forTestsPut(at.server, at.get(patrol).with(patrol.roster()));
            Roamer far = Roamers.forTestsBand(at.server, at.a.id(), at.b.id(), at.a.x() + 1200, at.a.z());
            ticks(at, 20);
            helper.assertTrue(at.out(far) && at.a.distanceTo((int) at.get(patrol).x(), (int) at.get(patrol).z()) <= PatrolRules.FAR + PartyWits.SEES, "It stays in the land of its city: " + at.get(patrol));
            // A lord it is at war with, whom it had better not meet.
            RealmWars.forTestsWar(at.server, at.a.id(), at.b.id());
            Roamer now = at.get(patrol), lord = Roamers.forTestsLord(at.server, at.b.id(), now.x() + 40, now.z());
            ticks(at, 1);
            helper.assertTrue(at.get(patrol).purpose().same(Goal.FLEE, lord.id()), "It runs from a lord: " + at.get(patrol).purpose());
            Roamers.forTestsHome(at.server, lord.id());
            RealmWars.forTestsForget(at.server, both);
            // Out for long enough, it goes home and is garrison again.
            Roamers.forTestsPut(at.server, at.get(patrol).withSetOut(at.get(patrol).setOut() - PatrolRules.DAYS));
            int left = at.get(patrol).roster().size(), stayed = garrison.getAsInt();
            for (int i = 0; i < 200 && at.out(patrol); i++) ticks(at, 1);
            helper.assertTrue(!at.out(patrol) && garrison.getAsInt() == stayed + left, "Its troops are in the garrison again: " + garrison.getAsInt() + " of " + stayed + " and " + left);
        } finally {
            RealmWars.forTestsForget(at.server, both);
            at.leave();
        }
        helper.succeed();
    }

    /** Of two tribes as near, a lord goes for the richer. */
    @GameTest(template = "floor", batch = "roam_targets")
    public static void lordsGoForTheRicherTribe(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 15);
        Set<UUID> both = Set.of(at.a.id(), at.b.id());
        var one = Villages.forTests(helper.getLevel(), at.b, new BlockPos(at.b.x(), at.b.y(), at.b.z() - 150));
        var two = Villages.forTests(helper.getLevel(), at.b, new BlockPos(at.b.x(), at.b.y(), at.b.z() + 150));
        try {
            var tribes = RivalSavedData.get(at.server);
            var poor = one;
            for (int i = 0; i < 4 && poor.members() > 2; i++) poor = poor.freeMemberLost();
            tribes.put(poor);
            RealmWars.forTestsWar(at.server, at.a.id(), at.b.id());
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.b.x() - 150, at.b.z());
            Roamers.forTestsPut(at.server, lord.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 60, at.a.species(), lord.roster().stacks().get(0).home())))));
            Roamers.forTestsLook(at.server);
            helper.assertTrue(poor.members() < two.members() && at.get(lord).purpose().same(Goal.RAID, two.id()), "They go for the tribe with more people: " + poor.members() + " and " + two.members() + ", " + at.get(lord).purpose());
        } finally {
            RealmWars.forTestsForget(at.server, both);
            Villages.forget(at.server, at.b.id());
            RivalSavedData.get(at.server).remove(one.id());
            RivalSavedData.get(at.server).remove(two.id());
            at.leave();
        }
        helper.succeed();
    }

    /** In a war a lord raids the tribes of the enemy's city, not the city, and a lord of that side comes to help. */
    @GameTest(template = "floor", batch = "roam_war_tribes")
    public static void lordsRaidTribes(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 8);
        Set<UUID> both = Set.of(at.a.id(), at.b.id());
        BlockPos camp = new BlockPos(at.b.x() - 150, at.b.y(), at.b.z());
        var tribe = Villages.forTests(helper.getLevel(), at.b, camp);
        try {
            RealmWars.forTestsWar(at.server, at.a.id(), at.b.id());
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), camp.getX() - 60, camp.getZ());
            Roamers.forTestsPut(at.server, lord.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 30, at.a.species(), lord.roster().stacks().get(0).home())))));
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.RAID, tribe.id()), "They go for the tribe, not its city: " + at.get(lord).purpose());
            // A lord of the other side who is strong enough makes for it too.
            Roamer helps = Roamers.forTestsLord(at.server, at.b.id(), at.b.x() + 60, at.b.z());
            Roamers.forTestsPut(at.server, helps.with(new Roster(List.of(Squad.levies(UUID.randomUUID(), 40, at.b.species(), helps.roster().stacks().get(0).home())))));
            Roamers.forTestsLook(at.server);
            Roamer near = at.get(lord);
            helper.assertTrue(at.get(helps).purpose().same(Goal.DEFEND, tribe.id()), "Its own side's lord comes to help it: " + at.get(helps).purpose());
            // Nobody knows where a raider goes who is still far off.
            Roamers.forTestsPut(at.server, near.at(camp.getX() - RoamRules.ALARM - 20, camp.getZ()));
            helper.assertTrue(Roamers.forTestsWants(at.server, at.b.id()).stream().noneMatch(x -> x.same(Goal.DEFEND, tribe.id())), "They hear of it only once the raider is near");
            Roamers.forTestsPut(at.server, near);
            // One who leads an army is not called away, and an army defends nothing smaller than a city.
            LordArmies.forTestsPut(at.server, new dev.primordia.core.civ.war.LordArmy(at.b.id(), List.of(), List.of(), at.a.id(), at.b.id(), 0, 1, true, 100, 0));
            var weighs = Roamers.forTestsWants(at.server, at.b.id());
            helper.assertTrue(weighs.stream().noneMatch(x -> x.target().equals(tribe.id())) && weighs.stream().allMatch(x -> x.goal() == Goal.BESIEGE || x.goal() == Goal.DEFEND || x.goal() == Goal.SUPPLY), "An army's leader weighs no tribe: " + weighs);
            LordArmies.forTestsForget(at.server, Set.of(at.b.id()));
            helper.assertTrue(Roamers.forTestsWants(at.server, at.b.id()).stream().anyMatch(x -> x.same(Goal.DEFEND, tribe.id())), "Without the army they would come");
            Roamers.forTestsForget(at.server, Set.of(at.b.id()));
            String good = Villages.good(at.server, tribe.id()).orElseThrow();
            double had = Markets.stock(at.server, at.a, good);
            for (int i = 0; i < 30 && at.get(lord).from(camp.getX(), camp.getZ()) > RoamRules.THERE + 1; i++) ticks(at, 1);
            ticks(at, 5);
            int people = RivalSavedData.get(at.server).get(tribe.id()).orElseThrow().members();
            helper.assertTrue(people < tribe.members() && at.get(lord).purpose().same(Goal.RAID, tribe.id()) && Villages.mends(at.server, tribe.id()) == 0, "They beat its people, and stay for the rest: " + people + " of " + tribe.members());
            for (int i = 0; i < 160 && at.get(lord).purpose().goal() == Goal.RAID; i++) ticks(at, 1);
            var war = RealmWars.state(at.server).war(RealmWars.side(at.server, at.a.id()), RealmWars.side(at.server, at.b.id())).orElseThrow();
            helper.assertTrue(at.get(lord).purpose().goal() == Goal.HOME && war.raidsA() + war.raidsB() == 1 && Villages.mends(at.server, tribe.id()) > 0, "Then it has to mend, and they turn for home: " + at.get(lord).purpose() + ", " + war);
            helper.assertTrue(at.get(lord).pack().crates().getOrDefault(good, 0) == VillageRules.CRATES && Math.abs(Markets.stock(at.server, at.a, good) - had) < 1e-6, "They carry its goods with them, to be sold: " + at.get(lord).pack());
            helper.assertTrue(RivalCityData.get(at.server).get(at.b.id()).orElseThrow().amount(Resource.FOOD) == 100, "The city itself lost nothing");
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().goal() != Goal.RAID, "And there is nothing left to raid there: " + at.get(lord).purpose());
        } finally {
            RealmWars.forTestsForget(at.server, both);
            Villages.forget(at.server, at.b.id());
            RivalSavedData.get(at.server).remove(tribe.id());
            at.leave();
        }
        helper.succeed();
    }

    /** In a war a lord who is strong enough besieges a city, storms it when the engines stand, and it is their side's from then on. */
    @GameTest(template = "floor", batch = "roam_war_siege")
    public static void aLordTakesACity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 7);
        RivalCity far = city(helper, "Lastholm", AWAY + 600, 21000, at.b.species());
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), far.id());
        MinecraftServer server = at.server;
        try {
            RealmWars.forTestsWar(server, at.a.id(), at.b.id());
            Roamer lord = Roamers.forTestsLord(server, at.a.id(), at.b.x() - 60, at.b.z());
            var home = lord.roster().stacks().get(0).home();
            Roamer full = lord.with(new Roster(List.of(new Squad(UUID.randomUUID(), Squad.Rank.VETERAN, java.util.Optional.empty(), 60, List.of(), at.a.species(), home, 0, 0))));
            Roamers.forTestsPut(server, full);
            Roamers.forTestsLook(server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.RAID, at.b.id()), "The last city of a side is raided, never besieged: " + at.get(lord).purpose());
            RealmWars.forTestsForget(server, all);
            Civilizations.ensure(server, List.of(at.b, far));
            RealmWars.forTestsWar(server, at.a.id(), at.b.id());
            Roamers.forTestsPut(server, full);
            for (int i = 0; i < 20 && LordSieges.on(server, at.b.id()).isEmpty(); i++) Roamers.forTestsLook(server);
            var camp = LordSieges.on(server, at.b.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No siege: " + at.get(lord).purpose()));
            helper.assertTrue(camp.by().equals(at.a.id()) && camp.built() == 0 && at.get(lord).purpose().same(Goal.BESIEGE, at.b.id()), "A camp of theirs stands before it: " + camp);
            helper.assertTrue(LordSieges.forTestsReadsBack(server), "Kept as written");
            int before = LordSieges.on(server, at.b.id()).orElseThrow().work();
            Roamers.forTestsLook(server);
            helper.assertTrue(LordSieges.on(server, at.b.id()).orElseThrow().work() > before && RivalActs.free(server, at.b.id()), "They work on it, and nobody storms with nothing built");
            // It is as shut in as by a town's siege: nothing is made, traded or brought in, and with its store empty its garrison falls out.
            RivalCity shut = RivalCityData.get(server).get(at.b.id()).orElseThrow();
            helper.assertTrue(Sieges.shut(server, shut.id()) && !Sieges.shutIn(server, shut.id()), "Besieged, but not for half a day yet");
            String clay = "minecraft:clay_ball";
            Markets.forTestsStock(server, shut, clay, 9);
            Markets.forTestsAge(server, shut, 1);
            helper.assertTrue(Markets.stock(server, shut, clay) < 9 && dev.primordia.neoforge.civ.rival.CityMarket.of(server, shut, null).events().contains(dev.primordia.core.civ.rival.CityPrices.Event.SIEGE), "It makes no clay, only uses it: " + Markets.stock(server, shut, clay));
            var begun = LordSieges.on(server, shut.id()).orElseThrow();
            LordSieges.forTestsCamp(server, new LordSieges.Camp(shut.id(), begun.by(), begun.plan(), begun.built(), begun.work(), 12000, begun.walls()));
            helper.assertTrue(Sieges.shutIn(server, shut.id()), "Half a day of siege: nothing got in");
            long day = dev.primordia.neoforge.clock.WorldClock.day(server);
            var garrison = List.of(new Squad(UUID.randomUUID(), Squad.Rank.LEVY, java.util.Optional.empty(), 20, List.of(), shut.species(), home, 0, 0));
            Sieges.dayOver(server, shut.withGarrison(garrison), true);
            helper.assertTrue(RivalCityData.get(server).get(shut.id()).orElseThrow().equals(shut), "With food left nobody goes hungry");
            RivalCity empty = shut.withGarrison(garrison).withStock(Stockpile.of(Map.of(), Stockpile.DEFAULT_CAP));
            Sieges.dayOver(server, empty, true);
            helper.assertTrue(RivalCityData.get(server).get(shut.id()).orElseThrow().guards(day) == 18, "With none a tenth is too weak to fight: " + RivalCityData.get(server).get(shut.id()).orElseThrow().guards(day));
            RivalCityData.get(server).put(shut);
            LordSieges.forTestsCamp(server, begun);
            Roamer help = Roamers.forTestsLord(server, far.id(), at.b.x() + 150, at.b.z());
            Roamers.forTestsPut(server, help.with(new Roster(List.of(new Squad(UUID.randomUUID(), Squad.Rank.VETERAN, java.util.Optional.empty(), 60, List.of(), far.species(), help.roster().stacks().get(0).home(), 0, 0)))));
            Roamers.forTestsLook(server);
            help = at.get(help);
            helper.assertTrue(help.purpose().same(Goal.DEFEND, at.b.id()), "A lord of its side comes to help: " + help.purpose());
            Roamers.forTestsForget(server, Set.of(far.id()));
            // Without its lord a camp is gone, and so is one before a city that is no more.
            Roamer there = at.get(lord);
            Roamers.forTestsForget(server, Set.of(at.a.id()));
            Roamers.forTestsLook(server);
            helper.assertTrue(LordSieges.on(server, at.b.id()).isEmpty(), "No lord, no siege");
            Roamers.forTestsPut(server, full);
            for (int i = 0; i < 3; i++) Roamers.forTestsLook(server);
            helper.assertTrue(LordSieges.on(server, at.b.id()).isEmpty() && !at.get(lord).purpose().same(Goal.BESIEGE, at.b.id()), "Their side doesn't come back on the same day");
            Roamers.forTestsForget(server, Set.of(at.a.id()));
            LordSieges.forTestsCamp(server, new LordSieges.Camp(UUID.randomUUID(), at.a.id(), camp.plan(), 1, 0, 0, 0));
            Roamers.forTestsLook(server);
            helper.assertTrue(LordSieges.all(server).stream().noneMatch(x -> x.by().equals(at.a.id())), "Nor one of a city that is gone");
            // Enough of them that a costly storm leaves some to stay there: with 60, seven sieges in a thousand left the city nobody or lost the lord.
            Roster many = new Roster(List.of(new Squad(UUID.randomUUID(), Squad.Rank.VETERAN, java.util.Optional.empty(), 240, List.of(), at.a.species(), home, 0, 0)));
            Roamers.forTestsPut(server, there.with(many));
            LordSieges.forTestsCamp(server, new LordSieges.Camp(at.b.id(), at.a.id(), camp.plan(), camp.plan().size() + 1, 0, 48000, 1));
            for (int i = 0; i < 300 && LordSieges.on(server, at.b.id()).isPresent(); i++) {
                // At full strength before every storm: one beaten back often enough is off the roads, whoever wins in the end.
                Roamers.forTestsPut(server, at.get(lord).with(many));
                Roamers.forTestsLook(server);
            }
            helper.assertTrue(Civilizations.together(server, at.a.id(), at.b.id()) && !Civilizations.together(server, at.b.id(), far.id()), "The city is their side's now, and no longer the other's");
            var war = RealmWars.state(server).war(RealmWars.side(server, at.a.id()), RealmWars.side(server, far.id())).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The war goes on"));
            helper.assertTrue(war.tookA() + war.tookB() == 1 && war.losses() > 0, "What it cost is counted: " + war);
            RivalCity taken = RivalCityData.get(server).get(at.b.id()).orElseThrow();
            helper.assertTrue(taken.roster().size() > 0 && at.get(lord).roster().size() < 240 && at.get(lord).purpose().goal() == Goal.HOME, "They leave troops there and turn for home: " + taken.roster().size() + ", " + at.get(lord).roster().size());
            // Troops for a city of their own that has none.
            RivalCityData.get(server).put(taken.withGarrison(List.of()));
            Roamers.forTestsPut(server, full.with(new Roamer.Purpose(Goal.HOME, at.a.id(), at.a.x(), at.a.z(), 0)));
            Roamers.forTestsLook(server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.GARRISON, at.b.id()), "A lord goes where hardly anybody is left: " + at.get(lord).purpose());
            for (int i = 0; i < 20 && at.get(lord).purpose().goal() == Goal.GARRISON; i++) Roamers.forTestsLook(server);
            int left = RivalCityData.get(server).get(at.b.id()).orElseThrow().roster().size();
            helper.assertTrue(left > 0 && at.get(lord).roster().size() == 60 - left, "and leaves some of theirs there: " + left + ", " + at.get(lord).roster().size());
        } finally {
            LordSieges.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            at.leave();
            RivalCityWorld.forget(server, far.id());
            RivalActs.Data.get(server).forget(far.id());
            RivalCityData.get(server).forgetCity(far.id());
        }
        helper.succeed();
    }

    /** A city that lords conquered resents it, and throws them out once it has had enough: home to its own side, or to stand alone, and at war with them. */
    @GameTest(template = "floor", batch = "roam_unrest")
    public static void aConqueredCityRises(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 13);
        MinecraftServer server = at.server;
        RivalCity far = city(helper, "Greenholt", AWAY + 600, 13 * 3000, at.b.species());
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), far.id());
        try {
            Civilizations.ensure(server, List.of(at.a));
            Civilizations.ensure(server, List.of(at.b, far));
            RivalCity b = Civilizations.isSeat(server, at.b.id()) ? far : at.b; // the one that is ruled
            UUID own = RealmWars.side(server, b.id());
            Unrest.forTestsDawn(server, at.a.id());
            helper.assertTrue(Unrest.of(server, at.a).isEmpty(), "A lone city has no ruler over it");
            helper.assertTrue(Unrest.of(server, b).orElseThrow().loyalty() == CityUnrest.OWN, "One among its own doesn't mind");

            RivalActs.takenByLords(server, at.a, b);
            CityUnrest.City u = Unrest.of(server, b).orElseThrow();
            helper.assertTrue(u.loyalty() == CityUnrest.TAKEN && u.home().filter(own::equals).isPresent() && u.ruler().equals(RealmWars.side(server, at.a.id())), "Conquered, and it knows by whom and from whom: " + u);
            Unrest.forTestsDawn(server, b.id());
            helper.assertTrue(Unrest.of(server, b).orElseThrow().loyalty() < CityUnrest.TAKEN, "It resents them: " + Unrest.of(server, b));
            helper.assertTrue(Unrest.forTestsReadsBack(server), "Kept as written");

            // A lord of the ruler's near by keeps it quiet, however long.
            Roamers.forTestsLord(server, at.a.id(), b.x() + 40, b.z());
            for (int i = 0; i < 40; i++) {
                Unrest.forTestsPut(server, b.id(), 5);
                Unrest.forTestsDawn(server, b.id());
            }
            helper.assertTrue(Civilizations.together(server, at.a.id(), b.id()), "Nobody rises before their eyes");
            Roamers.forTestsForget(server, Set.of(at.a.id()));
            Roamer its = Roamers.forTestsLord(server, b.id(), b.x() + 40, b.z());
            int troops = RivalCityData.get(server).get(b.id()).orElseThrow().roster().size();
            for (int i = 0; i < 80 && Civilizations.together(server, at.a.id(), b.id()); i++) {
                Unrest.forTestsPut(server, b.id(), 5);
                Unrest.forTestsDawn(server, b.id());
            }
            helper.assertTrue(RealmWars.side(server, b.id()).equals(own), "Without one it does, and goes home, though its own lord stands there: " + RealmWars.name(server, RealmWars.side(server, b.id())));
            helper.assertTrue(RealmWars.atWar(server, b.id(), at.a.id()), "They are at war");
            helper.assertTrue(at.get(its).purpose().same(Goal.HOME, b.id()), "Its own lord comes home: " + at.get(its).purpose());
            int now = RivalCityData.get(server).get(b.id()).orElseThrow().roster().size();
            helper.assertTrue(now == Math.max(b.resting(), troops - Math.round(troops * CityUnrest.FALLS)), "Some of the garrison fell and its people took their place: " + troops + " to " + now);
            Unrest.forTestsDawn(server, b.id());
            helper.assertTrue(Unrest.of(server, b).orElseThrow().since() < 0, "Among its own again");

            // Conquered again, it doesn't rise a second time within the month.
            RivalActs.takenByLords(server, at.a, b);
            for (int i = 0; i < 40; i++) {
                Unrest.forTestsPut(server, b.id(), 5);
                Unrest.forTestsDawn(server, b.id());
            }
            helper.assertTrue(Civilizations.together(server, at.a.id(), b.id()), "Once in 30 days at most");
            // While its home has a truce with the ruler it stands alone, and goes home after.
            RivalCity rest = b == far ? at.b : far;
            if (RealmWars.state(server).war(own, RealmWars.side(server, at.a.id())).isEmpty()) RealmWars.forTestsWar(server, rest.id(), at.a.id());
            RealmWars.forTestsPeace(server, rest.id(), at.a.id());
            helper.assertTrue(Unrest.forTestsRise(server, b.id()) && Unrest.forTestsReadsBack(server), "It is ruled from another");
            Unrest.forTestsDawn(server, b.id());
            helper.assertTrue(!Civilizations.together(server, b.id(), rest.id()) && !RealmWars.atWar(server, rest.id(), at.a.id()) && RealmWars.atWar(server, b.id(), at.a.id()), "In a truce its home stays out of it");
            RealmWars.forTestsForget(server, Set.of(own, RealmWars.side(server, at.a.id())));
            Unrest.forTestsDawn(server, b.id());
            helper.assertTrue(Civilizations.together(server, b.id(), rest.id()) && RealmWars.atWar(server, rest.id(), at.a.id()), "When that is over it goes home, and the war is theirs");

            // Its home is no more: it stands alone.
            RealmWars.forTestsForget(server, all);
            RivalActs.takenByLords(server, at.a, b);
            RivalActs.takenByLords(server, at.a, rest);
            helper.assertTrue(Unrest.forTestsRise(server, b.id()), "It is ruled from another");
            helper.assertTrue(!Civilizations.together(server, b.id(), at.a.id()) && !Civilizations.together(server, b.id(), rest.id()) && !RealmWars.side(server, b.id()).equals(own), "It stands alone");
            helper.assertTrue(Unrest.of(server, b).isEmpty() && RealmWars.atWar(server, b.id(), at.a.id()), "with nobody over it, and at war");
            helper.assertTrue(Unrest.of(server, rest).orElseThrow().home().filter(own::equals).isPresent(), "The other is still theirs");
        } finally {
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            at.leave();
            RivalCityWorld.forget(server, far.id());
            RivalActs.Data.get(server).forget(far.id());
            RivalCityData.get(server).forgetCity(far.id());
        }
        helper.succeed();
    }

    /** A lord whose city is taken rides on for their side, is a lord like any other, and has the city again once it is back. */
    @GameTest(template = "floor", batch = "roam_clan")
    public static void aLordOutlivesTheirCity(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 14);
        MinecraftServer server = at.server;
        RivalCity far = city(helper, "Greenholt", AWAY + 600, 14 * 3000, at.b.species());
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), far.id());
        try {
            Civilizations.ensure(server, List.of(at.a));
            Civilizations.ensure(server, List.of(at.b, far));
            boolean seat = Civilizations.isSeat(server, at.b.id());
            RivalCity b = seat ? far : at.b, rest = seat ? at.b : far; // the one that is ruled, and the one it is ruled from
            UUID own = RealmWars.side(server, b.id());
            RealmWars.forTestsWar(server, at.a.id(), b.id());
            String name = Leaders.name(server, b.id());
            UUID who = Leaders.of(server, b.id()).orElseThrow().id();
            Roamer lord = Roamers.forTestsLord(server, b.id(), b.x() + 200, b.z());

            LordSieges.forTestsTake(server, b.id(), at.a.id());
            Roamer now = at.get(lord);
            var clan = Clans.of(server, now.city()).orElseThrow();
            helper.assertTrue(clan.side().equals(own) && clan.lost().filter(b.id()::equals).isPresent() && clan.level() == b.level(), "Their family has none now, and knows what it lost: " + clan);
            helper.assertTrue(Leaders.of(server, clan.id()).orElseThrow().id().equals(who) && Roamers.who(server, now).getString().equals(name + " of " + Civilizations.label(server, rest)) && !Roamers.leaderless(server, now),
                    "The same lord, of their side: " + Roamers.who(server, now).getString());
            helper.assertTrue(!Leaders.of(server, b.id()).orElseThrow().id().equals(who), "Somebody else leads the city");
            helper.assertTrue(Civilizations.together(server, clan.id(), rest.id()) && RealmWars.atWar(server, clan.id(), at.a.id()) && !Civilizations.isSeat(server, clan.id()), "Still theirs, at war with the others, and no ruler");
            helper.assertTrue(Clans.home(server, clan.id()).orElseThrow().x() == rest.x() && RivalCityData.get(server).get(clan.id()).isEmpty(), "They live at their ruler's, and it is no city of its own");
            helper.assertTrue(Leaders.forTestsReadsBack(server), "Kept as written");
            Roamers.forTestsLook(server);
            helper.assertTrue(at.out(lord) && !Roamers.forTestsWants(server, clan.id()).isEmpty(), "They ride on and find things to do: " + at.get(lord).purpose());
            Roamer friend = Roamers.forTestsLord(server, rest.id(), rest.x() + 60, rest.z());
            Roamers.forTestsPut(server, at.get(lord).at(friend.x() + 4, friend.z()));
            helper.assertTrue(Roamers.beside(server, friend).stream().anyMatch(o -> o.id().equals(lord.id())), "One beside the other fights with them");

            // What their family has won goes with them, and more renown leads more troops.
            int led = Roamers.full(server, Clans.home(server, clan.id()).orElseThrow());
            var had = new dev.primordia.core.civ.clan.Standing(6200, 70);
            Clans.forTestsStanding(server, clan.id(), had);
            helper.assertTrue(clan.level() >= 5 || Roamers.full(server, Clans.home(server, clan.id()).orElseThrow()) > led, "More troops follow a name like that: " + led);

            // The city is back with its side: its old lord has it.
            helper.assertTrue(Unrest.forTestsRise(server, b.id()) && Civilizations.together(server, b.id(), rest.id()), "It threw them out and went home");
            Clans.forTestsDawn(server);
            helper.assertTrue(Leaders.of(server, b.id()).orElseThrow().id().equals(who) && Clans.of(server, clan.id()).isEmpty() && at.get(lord).city().equals(b.id()), "The lord it had leads it again");
            helper.assertTrue(Clans.standing(server, b.id()).renown() == had.renown() && Clans.standing(server, clan.id()).renown() != had.renown(), "And is known for what they did: " + Clans.standing(server, b.id()));

            // Without a city there is nobody to follow a lord who falls.
            LordSieges.forTestsTake(server, b.id(), at.a.id());
            UUID id = at.get(lord).city();
            helper.assertTrue(Clans.of(server, id).isPresent(), "Out of it once more");
            Leaders.forTestsFall(server, id);
            Roamers.forTestsLook(server);
            helper.assertTrue(Clans.of(server, id).isEmpty() && !at.out(lord), "Their family ends with them");
            UUID last = Leaders.of(server, rest.id()).orElseThrow().id();
            LordSieges.forTestsTake(server, rest.id(), at.a.id());
            helper.assertTrue(Leaders.of(server, rest.id()).orElseThrow().id().equals(last), "With nobody left to ride for they bend the knee");
        } finally {
            Clans.forTestsForget(server, all);
            LordSieges.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            Leaders.forTestsForget(server, all);
            at.leave();
            RivalCityWorld.forget(server, far.id());
            RivalActs.Data.get(server).forget(far.id());
            RivalCityData.get(server).forgetCity(far.id());
        }
        helper.succeed();
    }

    /** A castle is besieged as a city is, but is no side's last place: it goes to the lord of the winning side with the best claim, and their lords look after it. */
    @GameTest(template = "floor", batch = "roam_war_castle")
    public static void aLordTakesACastle(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 11);
        MinecraftServer server = at.server;
        RivalCityData data = RivalCityData.get(server);
        final RivalCity castle0 = city(helper, "Lastkeep", at.b.x() + 60, 0, at.b.species()).newCastle();
        data.forgetCity(castle0.id());
        final RivalCity castle = castle0.at(at.b.x() + 60, at.b.y(), at.b.z() + 200);
        data.put(castle);
        data.setLord(castle.id(), at.b.id());
        UUID id = castle.id();
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), id);
        try {
            RealmWars.forTestsWar(server, at.a.id(), at.b.id());
            Roamer theirs = Roamers.forTestsLord(server, at.b.id(), at.b.x() + 10, at.b.z());
            helper.assertTrue(Roamers.forTestsWants(server, at.b.id()).stream().anyMatch(x -> x.same(Goal.PATROL, id)), "Its lord rides out to it");
            Roamers.forTestsForget(server, Set.of(at.b.id()));
            String dim = castle.dim();
            helper.assertTrue(theirs.lord() && dev.primordia.neoforge.civ.rival.Castles.watched(server, dim, castle.x() + 200, castle.z()) && !dev.primordia.neoforge.civ.rival.Castles.watched(server, dim, castle.x() + 5000, castle.z()),
                    "and robbers keep away from its walls");
            helper.assertTrue(RealmWars.atWar(server, at.a.id(), id) && !data.all().contains(castle), "It is in its lord's war, and no city");
            Roamer lord = Roamers.forTestsLord(server, at.a.id(), castle.x() - 80, castle.z());
            var home = lord.roster().stacks().get(0).home();
            // Enough of them that a costly win leaves more than a lord keeps (LordSiegeRules.leaves): with 60, one win in forty left the castle nobody.
            Roamers.forTestsPut(server, lord.with(new Roster(List.of(new Squad(UUID.randomUUID(), Squad.Rank.VETERAN, java.util.Optional.empty(), 240, List.of(), at.a.species(), home, 0, 0)))));
            // Their city has far too many at home to be raided or besieged. With few there it could be the better prey, by how far apart the cities of all the other tests lie.
            Squad host = Squad.trained(UUID.randomUUID(), Squad.Rank.VETERAN, java.util.Optional.empty(), 2000, at.b.species(), at.b.roster().garrison().getFirst().home());
            data.put(data.get(at.b.id()).orElseThrow().withRoster(new dev.primordia.core.civ.rival.CityRoster(List.of(host), at.b.roster().voices(), java.util.Optional.empty())));
            for (int i = 0; i < 20 && LordSieges.on(server, id).isEmpty(); i++) Roamers.forTestsLook(server);
            var camp = LordSieges.on(server, id).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No siege: " + at.get(lord).purpose()));
            LordSieges.forTestsCamp(server, new LordSieges.Camp(id, at.a.id(), camp.plan(), camp.plan().size() + 1, 0, 48000, 1));
            for (int i = 0; i < 300 && LordSieges.on(server, id).isPresent(); i++) Roamers.forTestsLook(server);
            helper.assertTrue(data.lord(id).filter(at.a.id()::equals).isPresent(), "It is the winners' lord's: " + data.lord(id));
            helper.assertTrue(data.get(id).orElseThrow().roster().size() > 0 && RivalActs.free(server, at.b.id()) && !Civilizations.together(server, at.a.id(), at.b.id()), "with troops of theirs in it, and its old lord keeps their city");
        } finally {
            LordSieges.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            data.forgetCity(id);
            at.leave();
        }
        helper.succeed();
    }

    /** A leader who goes down in a fight nobody sees may die of it: then another leads the city, and towns keep most of what they thought of it. */
    @GameTest(template = "floor", batch = "roam_leaders")
    public static void aLeaderFallsAndAnotherFollows(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 9);
        try {
            var first = Leaders.of(at.server, at.a.id()).orElseThrow();
            Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 150, at.a.z());
            helper.assertTrue(lord.name().equals(first.name()) && first.lookSeed() == dev.primordia.core.civ.roam.LeaderRules.firstSeed(at.a.id()) && Leaders.of(at.server, at.a.id()).orElseThrow().equals(first),
                    "A city's leader is who its id always named, and stays that");
            var by = net.minecraft.network.chat.Component.literal("robbers");
            // Lost nobody: nothing. Went down and lived: in hiding, and the city sends nobody.
            helper.assertTrue(Leaders.fought(at.server, lord, true, 20, 20, false, by, () -> 0.5) == Leaders.Fate.UNHURT, "One whose party lost nobody is unhurt");
            double[] lives = {0, 0.9};
            int[] n = {0};
            helper.assertTrue(Leaders.fought(at.server, lord, true, 20, 3, true, by, () -> lives[n[0]++ % 2]) == Leaders.Fate.DOWN && Leaders.hiding(at.server, at.a.id()), "One who went down and lost hides");
            // Went down and died: an heir of the family, with their own name and look.
            helper.assertTrue(Leaders.fought(at.server, lord, true, 20, 3, true, by, () -> 0) == Leaders.Fate.FELL, "With the worst luck they fall");
            var heir = Leaders.of(at.server, at.a.id()).orElseThrow();
            helper.assertTrue(!heir.id().equals(first.id()) && !heir.name().equals(first.name()) && heir.parentSeed() == first.lookSeed() && heir.lookSeed() != first.lookSeed() && !heir.hiding(),
                    "An heir follows, with their own name and look: " + heir);
            helper.assertTrue(Roamers.leaderless(at.server, lord) && !Roamers.away(at.server, at.a.id()) && !Roamers.who(at.server, lord).getString().contains(heir.name()), "The party on the road has no leader, and the heir is at home: " + Roamers.who(at.server, lord).getString());
            helper.assertTrue(Leaders.fought(at.server, lord, true, 20, 3, true, by, () -> 0) == Leaders.Fate.UNHURT && Leaders.of(at.server, at.a.id()).orElseThrow().equals(heir), "Nobody falls for a party without a leader");
            Roamers.forTestsLook(at.server);
            helper.assertTrue(at.get(lord).purpose().same(Goal.HOME, at.a.id()), "Its troops go home: " + at.get(lord).purpose());
            Roamers.forTestsPut(at.server, at.get(lord).at(at.a.x() + 1, at.a.z()));
            Roamers.forTestsLook(at.server);
            helper.assertTrue(!at.out(lord), "And are off the roads there");
            Roamer after = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 150, at.a.z());
            helper.assertTrue(after.name().equals(heir.name()) && Roamers.who(at.server, after).getString().contains(heir.name()) && Roamers.away(at.server, at.a.id()), "The heir leads the next");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Civilizations.look(at.server, at.a.id()) == dev.primordia.core.look.Dress.leader(heir.lookSeed(), heir.parentSeed())
                    && dev.primordia.neoforge.civ.rival.Civilizations.look(at.server, at.b.id()) == dev.primordia.core.look.Dress.leader(dev.primordia.core.civ.roam.LeaderRules.firstSeed(at.b.id())), "The heir has their own look, and a first leader the one their city's id gave");
            helper.assertTrue(Leaders.forTestsReadsBack(at.server), "Kept as written");
        } finally {
            Leaders.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));
            at.leave();
        }
        helper.succeed();
    }

    /** A leader who dies where somebody sees it falls there. A soldier takes up the banner, and nobody takes over on the spot. */
    @GameTest(template = "floor", batch = "roam_leader_dies", timeoutTicks = 200)
    public static void aLeaderIsSeenToFall(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, 400, 11);
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(helper.getLevel(), by.getX() + 0.5, by.getY() + 3, by.getZ() + 0.5, 0, 0);
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        Roamers.forTestsPut(at.server, lord.at(by.getX() + 8.5, by.getZ() + 0.5));
        CreatureEntity[] old = new CreatureEntity[1];
        helper.startSequence().thenExecute(() -> {
            ticks(at, 1);
            old[0] = Roamers.bearer(lord.id()).orElseThrow();
            Leaders.forTestsFall(at.server, at.a.id());
            CreatureEntity next = Roamers.bearer(lord.id()).orElseThrow();
            helper.assertTrue(old[0].isDeadOrDying() && old[0].getCustomName().getString().contains(lord.name()) && old[0].armyFlag() == 0, "The old leader dies there, by their own name");
            helper.assertTrue(next != old[0] && next.dress() == 0 && next.armyFlag() > 0, "And one of their soldiers has the banner");
        }).thenIdle(60).thenExecute(() -> {
            ticks(at, 1);
            CreatureEntity next = Roamers.bearer(lord.id()).orElseThrow();
            helper.assertTrue(!old[0].isRemoved() && old[0].isDeadOrDying(), "The body lies there still");
            helper.assertTrue(next.dress() == 0 && next.getCustomName().getString().contains("without a leader") && next.isAlive(), "The rest go home: " + next.getCustomName().getString());
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, old[0].getBoundingBox().inflate(4)).isEmpty(), "It leaves nothing");
            old[0].discard();
            Leaders.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));
            at.leave();
        }).thenSucceed();
    }

    /** A leader struck down on the road by a player in Creative, whom alone nothing keeps from it, is dead: they lie where they fell, and don't walk on. */
    @GameTest(template = "floor", batch = "roam_leader_struck", timeoutTicks = 300)
    public static void aLeaderStruckDownStaysDown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        Land at = land(helper, p, 400, 13);
        BlockPos by = helper.absolutePos(new BlockPos(2, 1, 2));
        p.teleportTo(helper.getLevel(), by.getX() + 0.5, by.getY() + 3, by.getZ() + 0.5, 0, 0);
        Roamer lord = Roamers.forTestsLord(at.server, at.a.id(), at.a.x() + 30, at.a.z());
        Roamers.forTestsPut(at.server, lord.at(by.getX() + 8.5, by.getZ() + 0.5));
        CreatureEntity[] old = new CreatureEntity[2];
        net.minecraft.world.phys.Vec3[] lay = new net.minecraft.world.phys.Vec3[1];
        helper.startSequence().thenExecute(() -> ticks(at, 1)).thenIdle(25).thenExecute(() -> {
            old[0] = Roamers.bearer(lord.id()).orElseThrow();
            helper.assertTrue(old[0].hurt(p.damageSources().playerAttack(p), 1e6f) && old[0].isDeadOrDying(), "Struck down");
            old[1] = Roamers.bearer(lord.id()).orElseThrow();
            helper.assertTrue(old[1] != old[0] && old[1].isAlive() && old[1].dress() == 0 && old[1].armyFlag() > 0 && old[0].armyFlag() == 0, "One of their soldiers has the banner at once");
            helper.assertTrue(!Leaders.of(at.server, at.a.id()).orElseThrow().name().equals(lord.name()), "Another leads the city");
        }).thenIdle(40).thenExecute(() -> lay[0] = old[0].position()).thenIdle(80).thenExecute(() -> {
            ticks(at, 1);
            helper.assertTrue(!old[0].isRemoved() && old[0].isDeadOrDying() && old[0].position().distanceTo(lay[0]) < 0.1, "The body lies still: " + lay[0] + ", " + old[0].position());
            CreatureEntity next = Roamers.bearer(lord.id()).orElseThrow();
            helper.assertTrue(next.isAlive() && next.dress() == 0 && next.getCustomName().getString().contains("without a leader"), "The dead leader doesn't come back: " + next.getCustomName().getString());
            // Whoever took up the banner can be struck down as well, and the next has it.
            helper.assertTrue(next.hurt(p.damageSources().playerAttack(p), 1e6f) && next.isDeadOrDying(), "Struck down too");
            helper.assertTrue(Roamers.bearer(lord.id()).filter(c -> c == next).isEmpty(), "And bears it no more");
            old[0].discard();
            next.discard();
            Leaders.forTestsForget(at.server, Set.of(at.a.id(), at.b.id()));
            at.leave();
        }).thenSucceed();
    }

    /** Whoever takes a city has it until the lords of their side have voted. */
    @GameTest(template = "floor", batch = "roam_war_vote")
    public static void lordsVoteOnAPlace(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 17);
        MinecraftServer server = at.server;
        RivalCity foe = city(helper, "Lastholm", AWAY + 600, 17 * 3000, at.b.species());
        RivalCity left = city(helper, "Eastholm", AWAY + 900, 17 * 3000, at.b.species()); // so that they aren't beaten yet
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), foe.id(), left.id());
        List<UUID> made = new java.util.ArrayList<>();
        try {
            Civilizations.ensure(server, List.of(at.a, at.b));
            Civilizations.ensure(server, List.of(foe, left));
            if (Civilizations.isSeat(server, foe.id())) {
                RivalCity seat = foe;
                foe = left;
                left = seat;
            }
            RealmWars.forTestsWar(server, at.a.id(), foe.id());
            var side = Civilizations.of(server, at.a.id()).orElseThrow();
            UUID small = Clans.forTestsJoins(server, side, new dev.primordia.core.civ.clan.Standing(60, 0)), great = Clans.forTestsJoins(server, side, new dev.primordia.core.civ.clan.Standing(7000, 90));
            made.addAll(List.of(small, great));
            for (UUID id : List.of(at.a.id(), at.b.id())) Clans.forTestsStanding(server, id, new dev.primordia.core.civ.clan.Standing(200, 300));
            UUID taker = Leaders.of(server, small).orElseThrow().id(), best = Leaders.of(server, great).orElseThrow().id();

            LordSieges.forTestsTake(server, foe.id(), small);
            helper.assertTrue(Leaders.of(server, foe.id()).orElseThrow().id().equals(taker) && Clans.of(server, small).isEmpty(), "The lord who took it has it at first");
            helper.assertTrue(Leaders.forTestsReadsBack(server), "The vote to come is kept as written");
            Clans.forTestsVote(server);
            helper.assertTrue(Leaders.of(server, foe.id()).orElseThrow().id().equals(best) && Clans.of(server, great).isEmpty(), "It goes to the far better claim");
            var out = Clans.landless(server).stream().filter(c -> Leaders.of(server, c.id()).filter(l -> l.id().equals(taker)).isPresent()).findFirst().orElseThrow();
            made.add(out.id());
            helper.assertTrue(out.side().equals(side.id()) && Clans.standing(server, out.id()).renown() == 60, "And whoever took it waits for the next, as they were: " + out);
            double paid = 600 - Clans.standing(server, at.a.id()).sway() - Clans.standing(server, at.b.id()).sway();
            helper.assertTrue(paid >= 20 && paid <= 200, "A vote costs whoever gives it: " + paid);
            Clans.forTestsVote(server);
            helper.assertTrue(Leaders.of(server, foe.id()).orElseThrow().id().equals(best), "They vote once");
        } finally {
            Clans.forTestsEnd(server, made);
            Clans.forTestsForget(server, all);
            LordSieges.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            Leaders.forTestsForget(server, all);
            for (RivalCity c : List.of(foe, left)) {
                RivalCityWorld.forget(server, c.id());
                RivalActs.Data.get(server).forget(c.id());
                RivalCityData.get(server).forgetCity(c.id());
            }
            at.leave();
        }
        helper.succeed();
    }

    /** A lord at war calls the other lords of their side, waits for them, and they march as one; without its leader the army is over. */
    @GameTest(template = "floor", batch = "roam_war_army")
    public static void lordsGatherAnArmy(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 10);
        RivalCity foe = city(helper, "Lastholm", AWAY + 900, 30000, at.b.species());
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), foe.id());
        MinecraftServer server = at.server;
        try {
            Civilizations.ensure(server, List.of(at.a, at.b));
            RealmWars.forTestsWar(server, at.a.id(), foe.id());
            Roamer leader = Roamers.forTestsLord(server, at.a.id(), at.a.x() + 40, at.a.z());
            helper.assertTrue(LordArmies.forTestsGather(server, at.a.id(), foe.id()).isEmpty(), "Nobody gathers an army alone");
            Roamer called = Roamers.forTestsLord(server, at.b.id(), at.a.x() + 150, at.a.z());
            // It takes sway to be listened to.
            Clans.forTestsStanding(server, at.a.id(), new dev.primordia.core.civ.clan.Standing(200, 100));
            helper.assertTrue(!LordArmies.heard(server, at.a.id()), "Nobody comes for a lord with too little sway");
            Clans.forTestsStanding(server, at.a.id(), new dev.primordia.core.civ.clan.Standing(200, 150));
            helper.assertTrue(LordArmies.heard(server, at.a.id()), "They do for one with more");
            var army = LordArmies.forTestsGather(server, at.a.id(), foe.id()).orElseThrow();
            helper.assertTrue(Clans.standing(server, at.a.id()).sway() < 150 && Clans.standing(server, at.a.id()).renown() == 200 && Leaders.forTestsReadsBack(server), "Calling them cost some: " + Clans.standing(server, at.a.id()));
            helper.assertTrue(army.called().equals(List.of(at.b.id())) && army.joined().isEmpty() && !army.marching() && LordArmies.forTestsReadsBack(server), "The other lord of their side is called: " + army);
            Roamers.forTestsLook(server);
            helper.assertTrue(at.get(leader).purpose().same(Goal.MUSTER, army.place()) && at.get(called).purpose().same(Goal.FOLLOW, leader.id()),
                    "The leader waits at a city of theirs and the called one comes: " + at.get(leader).purpose() + ", " + at.get(called).purpose());
            helper.assertTrue(Roamers.doing(server, at.get(called)).getString().contains("army") && Roamers.doing(server, at.get(leader)).getString().contains("army"), "And both say so");
            // Beside the leader they have joined, and from then go where the leader goes.
            Roamers.forTestsPut(server, at.get(called).at(at.get(leader).x() + 8, at.get(leader).z()));
            Roamers.forTestsLook(server);
            Roamers.forTestsLook(server);
            army = LordArmies.of(server, at.a.id()).orElseThrow();
            helper.assertTrue(army.isJoined(at.b.id()) && at.get(called).purpose().equals(at.get(leader).purpose()) && at.get(called).from(at.get(leader).x(), at.get(leader).z()) <= 8,
                    "They join and stand with the leader: " + army + ", " + at.get(called).purpose());
            // With everybody there the wait is over once the leader is at the place.
            LordArmies.forTestsPut(server, army.clock(1));
            Roamers.forTestsLook(server);
            helper.assertTrue(LordArmies.of(server, at.a.id()).filter(dev.primordia.core.civ.war.LordArmy::marching).isPresent(), "All who were called are there, so it sets out");
            // A siege is weighed with those still on the way too, and not twice with those beside the leader.
            helper.assertTrue(LordArmies.forTestsComing(server, at.a.id()) == 0, "Those who joined are counted as friends beside the leader");
            LordArmies.forTestsPut(server, new dev.primordia.core.civ.war.LordArmy(at.a.id(), List.of(at.b.id()), List.of(), foe.id(), army.place(), 0, 1, true, 100, army.day()));
            Roamers.forTestsPut(server, at.get(called).at(at.get(leader).x() + 300, at.get(leader).z()));
            helper.assertTrue(Math.abs(LordArmies.forTestsComing(server, at.a.id()) - Roamers.strength(server, at.get(called))) < 0.01, "One still on the way counts whole: " + LordArmies.forTestsComing(server, at.a.id()));
            // An army whose leader is gone is over, and those it called think for themselves again.
            LordArmies.forTestsPut(server, army.march());
            Roamers.forTestsForget(server, Set.of(at.a.id()));
            Roamers.forTestsLook(server);
            helper.assertTrue(LordArmies.of(server, at.b.id()).isEmpty(), "Without its leader there is no army");
            Roamers.forTestsLook(server);
            helper.assertTrue(at.out(called) && at.get(called).purpose().goal() != Goal.FOLLOW && at.get(called).purpose().goal() != Goal.MUSTER, "The called one goes about their own again: " + at.get(called).purpose());
        } finally {
            LordArmies.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            Roamers.forTestsForget(server, Set.of(foe.id()));
            RivalCityWorld.forget(server, foe.id());
            RivalActs.Data.get(server).forget(foe.id());
            RivalCityData.get(server).forgetCity(foe.id());
            at.leave();
        }
        helper.succeed();
    }

    /** A city players hold is besieged only in a war with them that goes on, and when it falls it is theirs no more. */
    @GameTest(template = "floor", batch = "roam_held_siege")
    public static void aLordTakesACityPlayersHold(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 11);
        MinecraftServer server = at.server;
        BlockPos hall = helper.absolutePos(new BlockPos(2, 1, 2)).offset(AWAY + 5000, 0, 33000);
        dev.primordia.core.civ.Town t = new dev.primordia.core.civ.Town(UUID.randomUUID(), p.getUUID(), "Wheelby", new dev.primordia.core.civ.Town.Hall(helper.getLevel().dimension().location().toString(), hall.getX(), hall.getY(), hall.getZ()),
                dev.primordia.core.civ.TownStyle.MERCANTILE, 14, 0);
        dev.primordia.neoforge.civ.TownSavedData.get(server).put(t);
        Set<UUID> all = Set.of(at.a.id(), at.b.id(), t.id());
        try {
            RivalCityData data = RivalCityData.get(server);
            for (RivalCity c : List.of(at.a, at.b)) {
                data.addToAtlas(t.id(), c.id());
                data.standing(c.id(), t.id(), 0);
            }
            dev.primordia.neoforge.civ.rival.RivalCities.join(server, at.b.id(), t.id(), dev.primordia.core.civ.rival.HeldKind.JOINED, 60);
            helper.assertTrue(RivalActs.holder(server, at.b.id()).isPresent() && RealmWars.side(server, at.b.id()).equals(t.id()), "The town holds it");
            Roamer lord = Roamers.forTestsLord(server, at.a.id(), at.b.x() - 60, at.b.z());
            Roamer full = lord.with(new Roster(List.of(new Squad(UUID.randomUUID(), Squad.Rank.VETERAN, java.util.Optional.empty(), 80, List.of(), at.a.species(), lord.roster().stacks().get(0).home(), 0, 0))));
            Roamers.forTestsPut(server, full);
            Roamers.forTestsLook(server);
            helper.assertTrue(!at.get(lord).purpose().same(Goal.BESIEGE, at.b.id()) && !at.get(lord).purpose().same(Goal.RAID, at.b.id()), "At peace with its players nobody goes for it: " + at.get(lord).purpose());
            RealmWars.forTestsWar(server, at.a.id(), t.id());
            dev.primordia.neoforge.civ.war.TownSides.forTestsAway(server, t.id(), 0);
            Roamers.forTestsPut(server, full);
            for (int i = 0; i < 20 && LordSieges.on(server, at.b.id()).isEmpty(); i++) Roamers.forTestsLook(server);
            var camp = LordSieges.on(server, at.b.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("No siege in the war: " + at.get(lord).purpose() + " war " + RealmWars.state(server).war(RealmWars.side(server, at.a.id()), t.id()) + " goes " + RealmWars.atWar(server, at.a.id(), at.b.id()) + " wants " + Roamers.forTestsWants(server, at.a.id())));
            Roamer there = at.get(lord);
            // Everyone of the town has been away for 10 minutes: the war stands still, and the siege is over as at a peace.
            dev.primordia.neoforge.civ.war.TownSides.forTestsAway(server, t.id(), dev.primordia.core.civ.rival.TownWarRules.AWAY);
            Roamers.forTestsLook(server);
            helper.assertTrue(LordSieges.on(server, at.b.id()).isEmpty() && !at.get(lord).purpose().same(Goal.BESIEGE, at.b.id()) && RivalActs.holder(server, at.b.id()).isPresent(), "While they are away nobody besieges it: " + at.get(lord).purpose());
            dev.primordia.neoforge.civ.war.TownSides.forTestsAway(server, t.id(), 0);
            Roamers.forTestsPut(server, there);
            LordSieges.forTestsCamp(server, new LordSieges.Camp(at.b.id(), at.a.id(), camp.plan(), camp.plan().size() + 1, 0, 48000, 1));
            for (int i = 0; i < 300 && LordSieges.on(server, at.b.id()).isPresent(); i++) Roamers.forTestsLook(server);
            helper.assertTrue(RivalActs.holder(server, at.b.id()).isEmpty() && Civilizations.together(server, at.a.id(), at.b.id()), "It falls, and is the lord's side's now: " + RivalActs.holder(server, at.b.id()));
            var war = RealmWars.state(server).war(RealmWars.side(server, at.a.id()), t.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("The war goes on"));
            helper.assertTrue(war.tookA() + war.tookB() == 1, "And it counts for the war: " + war);
            // Whoever of its garrison is left is held in the lord's city. Here: six the test puts there.
            dev.primordia.neoforge.civ.war.CityCaptives.forTestsForget(server, all);
            Squad six = Squad.levies(UUID.randomUUID(), 6, at.b.species(), full.roster().stacks().get(0).home());
            var held = new dev.primordia.core.civ.war.CityCaptive(at.a.id(), t.id(), at.b.id(), new Roster(List.of(six)), dev.primordia.neoforge.clock.WorldClock.day(server));
            dev.primordia.neoforge.civ.war.CityCaptives.forTestsPut(server, held);
            int price = dev.primordia.neoforge.civ.war.CityCaptives.price(server, at.a.id(), t.id());
            helper.assertTrue(price > 0 && dev.primordia.neoforge.civ.war.CityCaptives.held(server, at.a.id(), t.id()) == 6 && dev.primordia.neoforge.civ.war.CityCaptives.forTestsReadsBack(server), "Six are held, at a price, and kept as written: " + price);
            dev.primordia.neoforge.civ.war.CityCaptives.forTestsSettle(server);
            helper.assertTrue(dev.primordia.neoforge.civ.war.CityCaptives.held(server, at.a.id(), t.id()) == 6, "In the war they stay");
            int before = dev.primordia.neoforge.civ.war.Garrisons.of(server, t.id()).roster().size();
            dev.primordia.neoforge.money.Money.earnFund(server, t.id(), price, "test");
            int purse = dev.primordia.neoforge.civ.rival.Markets.purse(server, RivalCityData.get(server).get(at.a.id()).orElseThrow());
            helper.assertTrue(dev.primordia.neoforge.civ.war.CityCaptives.ransom(p, RivalCityData.get(server).get(at.a.id()).orElseThrow(), t) == 6, "The leader buys them back");
            helper.assertTrue(dev.primordia.neoforge.civ.war.Garrisons.of(server, t.id()).roster().size() == before + 6 && dev.primordia.neoforge.money.Money.fund(server, t.id()) == 0
                    && dev.primordia.neoforge.civ.rival.Markets.purse(server, RivalCityData.get(server).get(at.a.id()).orElseThrow()) == purse + price, "They are home in the garrison, and the money is in the city's market");
            // A peace sends home whoever is held, for nothing.
            dev.primordia.neoforge.civ.war.CityCaptives.forTestsPut(server, held);
            RealmWars.forTestsPeace(server, at.a.id(), t.id());
            helper.assertTrue(dev.primordia.neoforge.civ.war.CityCaptives.held(server, at.a.id(), t.id()) == 0 && dev.primordia.neoforge.civ.war.Garrisons.of(server, t.id()).roster().size() == before + 12, "With the peace they are home");
            // It throws out the lord's side: it was the town's, and is again if its leader asks, once the truce is over.
            RivalCity lost = RivalCityData.get(server).get(at.b.id()).orElseThrow();
            helper.assertTrue(Unrest.of(server, lost).filter(u -> u.town() && u.home().filter(t.id()::equals).isPresent()).isPresent() || Civilizations.isSeat(server, at.b.id()), "It knows whose it was: " + Unrest.of(server, lost));
            helper.assertTrue(Unrest.forTestsRise(server, at.b.id()), "It is ruled from the lord's city");
            helper.assertTrue(RivalActs.holder(server, at.b.id()).isEmpty() && !Civilizations.together(server, at.a.id(), at.b.id()) && !RealmWars.atWar(server, t.id(), at.a.id()), "It doesn't come back unasked, nor bring a war");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WarTalk.peace(p, lost, t).stream().anyMatch(a -> a.id().equals("city:back") && !a.enabled()) && dev.primordia.neoforge.civ.rival.WarTalk.act(p, lost, t, "city:back").isEmpty(), "Not in a truce with that side");
            RealmWars.forTestsForget(server, all);
            RealmWars.forTestsForget(server, Set.of(RealmWars.side(server, at.a.id())));
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WarTalk.act(p, lost, t, "city:back").isPresent(), "The leader asks");
            helper.assertTrue(RivalActs.holder(server, at.b.id()).filter(x -> x.id().equals(t.id())).isPresent() && RealmWars.atWar(server, t.id(), at.a.id()), "The city is the town's again, and that is war");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WarTalk.act(p, lost, t, "city:back").isEmpty(), "Once");
        } finally {
            dev.primordia.neoforge.civ.war.CityCaptives.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.Garrisons.forget(server, t.id());
            LordSieges.forTestsForget(server, all);
            RealmWars.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.TownSides.forTestsForget(server, all);
            Roamers.forTestsForget(server, all);
            dev.primordia.neoforge.civ.TownSavedData.get(server).remove(t.id());
            RivalCityData.get(server).forgetTown(t.id());
            at.leave();
        }
        helper.succeed();
    }
}

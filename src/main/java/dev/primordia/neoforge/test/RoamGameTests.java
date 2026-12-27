package dev.primordia.neoforge.test;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.RivalRoads;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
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
            RivalRoads.recall(a.id());
            RivalRoads.recall(b.id());
            for (RivalCity c : List.of(a, b)) {
                Markets.forTestsForget(server, c.id());
                RivalCityWorld.forget(server, c.id());
                RivalActs.Data.get(server).forget(c.id());
                RivalCityData.get(server).forgetCity(c.id());
            }
        }
    }

    private static Land land(GameTestHelper helper, ServerPlayer p, int x, int row) {
        MinecraftServer server = p.server;
        var body = Presets.ALL.get("starter").apply(p.getUUID());
        UUID folk = UUID.randomUUID();
        SpeciesRegistry.get(server).player(p.getUUID(), folk, body, body, body.name(), "TRIBAL");
        RivalCity a = city(helper, "Ironwatch", x, row * 3000, folk), b = city(helper, "Fernhaven", x + 300, row * 3000, folk);
        RivalActs.Data.get(server).forTestsPartner(a.id(), b.id());
        return new Land(server, a, b);
    }

    private static RivalCity city(GameTestHelper helper, String name, int x, int z, UUID species) {
        BlockPos c = helper.absolutePos(new BlockPos(2, 1, 2)).offset(x, 0, z);
        RivalCity city = new RivalCity(UUID.randomUUID(), name, species, 0, RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(), c.getX(), c.getY(), c.getZ(), 2, 2, 12,
                List.of(TownBuilding.HOUSE), Stockpile.of(Map.of(Resource.FOOD, 100L), Stockpile.DEFAULT_CAP), 0, -1, List.of(LEATHER), "minecraft:clay_ball", 0, Long.MAX_VALUE, true);
        RivalCityData.get(helper.getLevel().getServer()).put(city);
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
            helper.assertTrue(fed.food() == RoamRules.FOOD && fed.roster().size() == 5 + RoamRules.RECRUITS, "Fed, and with those who joined: " + fed.food() + ", " + fed.roster().size());
            helper.assertTrue(fed.purpose().goal() != Goal.SUPPLY, "Then on to the next thing: " + fed.purpose());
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
            RivalRoads.recall(foe.id());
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
            RivalRoads.recall(foe.id());
            RivalActs.Data.get(at.server).forget(foe.id());
            RivalCityData.get(at.server).forgetCity(foe.id());
            at.leave();
        }
        helper.succeed();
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

    /** In a war lords go for each other and for the other side's cities, and the weaker runs for home. */
    @GameTest(template = "floor", batch = "roam_war_lords")
    public static void lordsFightAWar(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Land at = land(helper, p, AWAY, 6);
        Set<UUID> both = Set.of(at.a.id(), at.b.id());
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
            // Caught, they fight; the loser is off the roads or on the run, and the fallen are counted.
            Roamers.forTestsPut(at.server, at.get(weak).at(at.get(strong).x() + 6, at.get(strong).z()));
            Roamers.forTestsLook(at.server);
            var war = RealmWars.state(at.server).war(RealmWars.side(at.server, at.a.id()), RealmWars.side(at.server, at.b.id())).orElseThrow();
            helper.assertTrue(war.losses() > 0 && (!at.out(weak) || at.get(weak).roster().size() < 12), "They fight, and who fell is counted: " + war);
            Roamers.forTestsForget(at.server, Set.of(at.b.id()));
            // With no lord in the way, the next thing is the enemy's city.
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
            RealmWars.forTestsForget(at.server, both);
            at.leave();
        }
        helper.succeed();
    }
}

package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.moment.CrossBeats;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.fight.Bounties;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.Deeds;
import dev.primordia.neoforge.voyage.EmpireFleets;
import dev.primordia.neoforge.voyage.EmpireShips;
import dev.primordia.neoforge.voyage.GloamPeace;
import dev.primordia.neoforge.voyage.GloamStops;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.BountyHunts;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.VoyageMoments;
import dev.primordia.neoforge.voyage.Voids.CorsairEntity;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.List;

/** The empires' own ships: interceptors at a hostile star, and the ships that circle a planet and defend it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FleetGameTests {
    private FleetGameTests() {}

    private static final int PATIENCE = 60000;
    private static final BlockPos OVER = new BlockPos(488, 140, 488);

    private static void stand(ShipToolsGameTests.Rig r, String empire, int meter, Stance stance) {
        Relations.restore(r.p.server, Side.town(r.town.id()), Empire.side(empire), new Relation(meter, stance, 0, 0, 0));
    }

    private static String empire(MinecraftServer server) {
        return EmpireRealms.realms(server).values().stream()
                .filter(e -> e.id().startsWith(EmpireGen.ID) && !e.empire().temperament().fights()).findFirst().orElseThrow().id();
    }

    private static boolean ready(ServerLevel level, BlockPos at) {
        return level.areEntitiesLoaded(ChunkPos.asLong(at)) && level.isPositionEntityTicking(at);
    }

    /** Interceptors rise only for a town their empire is hostile to or at war with, once a visit, and leave with peace. */
    @GameTest(template = "floor", batch = "fleet_star", timeoutTicks = PATIENCE, skyAccess = true)
    public static void interceptorsMeetOnlyAnEnemy(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        String empire = empire(server);
        Star star = Galaxies.galaxy(server).star(EmpireRealms.forTestsBorderStar(server, empire)).orElseThrow();
        SystemLayout l = Deep.layout(server, star);
        double[] in = l.arrival(1, 0); // where a ship comes in, far from any planet
        BlockPos at = BlockPos.containing(in[0], in[1], in[2]);
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        boolean had = deep.getForcedChunks().contains(ChunkPos.asLong(at));
        deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Runnable clean = () -> {
            EmpireFleets.forTestsClear();
            r.cleanUp();
            Empires.forTestsForget(server, r.town.id(), r.p.getUUID());
            if (!had) deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(deep, at), "Waiting for the place to load")).thenExecute(() -> {
            try {
                r.flyTo(deep, at);
                EmpireFleets.forTestsClear();
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).isEmpty(), "Nobody comes for a town it hasn't met");
                stand(r, empire, 0, Stance.NEUTRAL);
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).isEmpty(), "Nor for one it has nothing against");

                stand(r, empire, -80, Stance.WAR);
                EmpireFleets.forTestsSecond(r.p);
                List<CorsairEntity> flight = EmpireFleets.forTestsFlight(r.p);
                helper.assertTrue(flight.size() == FleetRules.INTERCEPTORS, "Three rise for an enemy: " + flight.size());
                helper.assertTrue(flight.stream().allMatch(c -> c.empire().equals(empire) && c.hostileTo(r.p) && !c.corsair()), "The empire's own, after this town");
                CorsairEntity hunter = flight.get(1);
                Voids.forTestsSecond(hunter);
                helper.assertTrue(Voids.forTestsTarget(hunter) == r.ship, "They go for its ship");
                Voids.forTestsCripple(r.ship);
                helper.assertTrue(Voids.forTestsTarget(hunter) == null, "And break off as soon as it is crippled");
                Voids.forTestsSecond(hunter);
                helper.assertTrue(Voids.forTestsTarget(hunter) == null && !hunter.isRemoved(), "And leave it be");
                r.ship.fit();
                flight.get(0).discard();
                EmpireFleets.forTestsSecond(r.p);
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).size() == FleetRules.INTERCEPTORS - 1, "One flight a visit, however long it lasts");

                stand(r, empire, 0, Stance.NEUTRAL);
                Standing.forTestsPeace(server, r.town.id(), empire);
                stand(r, empire, 0, Stance.NEUTRAL);
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).isEmpty() && flight.stream().allMatch(CorsairEntity::isRemoved), "Peace sends them home");
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }

    /** A stop on the way to the Kiln: interceptors hold the drive back and the tank stays as it is, an ally takes one, and beaten they stay away until dawn. */
    @GameTest(template = "floor", batch = "fleet_stop", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aStopOfTheCrossing(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        String gloam = Empires.core().orElseThrow().getKey(), friend = empire(server);
        var g = Galaxies.galaxy(server);
        Star star = g.stars().stream().filter(s -> g.gloam(s) && s.role() == Star.Role.NONE).findFirst().orElseThrow();
        double[] in = Deep.layout(server, star).arrival(1, 0);
        BlockPos at = BlockPos.containing(in[0], in[1], in[2]);
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        boolean had = deep.getForcedChunks().contains(ChunkPos.asLong(at));
        deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Runnable clean = () -> {
            EmpireFleets.forTestsClear();
            GloamStops.forTestsClear();
            EmpireShips.forTestsHome(r.p);
            r.cleanUp();
            Empires.forTestsForget(server, r.town.id(), r.p.getUUID());
            if (!had) deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(deep, at), "Waiting for the place to load")).thenExecute(() -> {
            try {
                r.flyTo(deep, at);
                EmpireFleets.forTestsClear();
                GloamStops.forTestsClear();
                stand(r, gloam, -80, Stance.WAR);
                stand(r, friend, 80, Stance.ALLIED);
                EmpireShips.forTestsSecond(r.p);
                var ally = EmpireShips.forTestsFlying(r.p, friend).orElseThrow();
                EmpireFleets.forTestsSecond(r.p);
                List<CorsairEntity> flight = EmpireFleets.forTestsFlight(r.p);
                helper.assertTrue(flight.size() == FleetRules.INTERCEPTORS && flight.stream().allMatch(c -> c.step() == dev.primordia.core.voyage.fight.PlaceStrength.GLOAM), "Three rise, as strong as they always are: " + flight.size());
                // Only the chunk the pilot is in is loaded here.
                for (CorsairEntity c : flight) c.setPos(r.ship.position().add(0, 5, 0));
                flight.forEach(Voids::forTestsSecond);
                helper.assertTrue(flight.stream().filter(c -> Voids.forTestsTarget(c) == ally).count() == 1 && flight.stream().filter(c -> Voids.forTestsTarget(c) == r.ship).count() == 2, "The ally takes one, and two go for the pilot: " + flight.stream().map(c -> (Voids.forTestsTarget(c) == ally ? "ally" : Voids.forTestsTarget(c) == r.ship ? "pilot" : String.valueOf(Voids.forTestsTarget(c))) + " " + (int) c.distanceTo(ally) + " " + (int) c.distanceTo(r.ship)).toList());
                CorsairEntity its = flight.stream().filter(c -> Voids.forTestsTarget(c) == ally).findFirst().orElseThrow();
                helper.assertTrue(EmpireShips.forTestsFights(ally, its), "And fights the one it took");
                helper.assertTrue(GloamStops.holdsBack(r.p, r.ship), "They hold its drive back");

                flight.get(0).discard();
                Voids.forTestsEmptyShield(flight.get(1));
                Voids.forTestsWearEngines(flight.get(1));
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(GloamStops.holdsBack(r.p, r.ship) && !GloamStops.forTestsIsClear(r.p), "One left still does");
                flight.get(2).discard();
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(!GloamStops.holdsBack(r.p, r.ship) && GloamStops.forTestsIsClear(r.p), "All beaten or stopped, the way is free and the stop clear");
                EmpireFleets.forTestsClear();
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).isEmpty(), "Nobody rises on the next visit");
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }

    /** Of the way to the Kiln a player was shown so many parts, the last this one with so many ships. */
    private static void sees(GameTestHelper helper, net.minecraft.server.level.ServerPlayer p, int parts, CrossBeats.Part last, int ships) {
        var all = VoyageMoments.forTestsSent(p).stream().filter(m -> m.what() == dev.primordia.core.moment.VoyageBeats.Kind.CROSSING).toList();
        helper.assertTrue(all.size() == parts && all.get(parts - 1).level() == last.ordinal() && all.get(parts - 1).extra().getList("Ships", net.minecraft.nbt.Tag.TAG_STRING).size() == ships && !all.get(parts - 1).takesView(),
                "Shown " + parts + ", the last " + last + " with " + ships + ": " + all.stream().map(m -> CrossBeats.Part.values()[m.level()] + " " + m.extra()).toList());
    }

    /** Peace with the Gloam: cheaper for spice, allies go home, others think less of the town, nobody new allies, and a shot at them ends it. */
    @GameTest(template = "floor", batch = "fleet_peace", timeoutTicks = PATIENCE, skyAccess = true)
    public static void peaceWithTheGloam(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        String gloam = Empires.core().orElseThrow().getKey(), friend = empire(server);
        String other = EmpireRealms.realms(server).keySet().stream().filter(id -> !id.equals(gloam) && !id.equals(friend)).findFirst().orElseThrow();
        var g = Galaxies.galaxy(server);
        Star star = g.stars().stream().filter(s -> g.gloam(s) && s.role() == Star.Role.NONE).findFirst().orElseThrow();
        double[] in = Deep.layout(server, star).arrival(1, 0);
        BlockPos at = BlockPos.containing(in[0], in[1], in[2]);
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        UUID town = r.town.id();
        boolean had = deep.getForcedChunks().contains(ChunkPos.asLong(at));
        deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Runnable clean = () -> {
            EmpireFleets.forTestsClear();
            GloamStops.forTestsClear();
            EmpireShips.forTestsHome(r.p);
            r.cleanUp();
            Empires.forTestsForget(server, town, r.p.getUUID());
            if (!had) deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(deep, at), "Waiting for the place to load")).thenExecute(() -> {
            try {
                r.flyTo(deep, at);
                EmpireFleets.forTestsClear();
                GloamStops.forTestsClear();
                stand(r, gloam, -80, Stance.WAR);
                stand(r, friend, 80, Stance.ALLIED);
                stand(r, other, 40, Stance.NEUTRAL);
                // The way there: an ally that isn't flying yet is seen to come up as the drive charges, and one that is isn't drawn twice.
                VoyageMoments.setsOut(r.p, r.ship, g.home(), star);
                sees(helper, r.p, 1, CrossBeats.Part.FLEET, 1);
                VoyageMoments.comesIn(r.p, r.ship, star);
                VoyageMoments.setsOut(r.p, r.ship, star, star);
                sees(helper, r.p, 1, CrossBeats.Part.FLEET, 1);
                EmpireShips.forTestsSecond(r.p);
                EmpireFleets.forTestsSecond(r.p);
                VoyageMoments.setsOut(r.p, r.ship, g.home(), star);
                sees(helper, r.p, 1, CrossBeats.Part.FLEET, 1);
                helper.assertTrue(EmpireShips.forTestsFlying(r.p, friend).isPresent() && !EmpireFleets.forTestsFlight(r.p).isEmpty(), "At war an ally flies with you and interceptors rise");

                // Hailed from anywhere, with a lot of spice for them.
                dev.primordia.neoforge.voyage.Cargo.put(r.ship, Empires.item(dev.primordia.core.voyage.Spice.values()[0]), dev.primordia.core.voyage.SpiceRules.LOT);
                helper.assertTrue(Empires.act(r.p, GloamPeace.PLACE, "gift", "", true), "They take a lot of spice from an enemy");
                int price = GloamPeace.forTestsPrice(server, town);
                helper.assertTrue(price == dev.primordia.core.voyage.Deals.GLOAM_PEACE - dev.primordia.core.voyage.Deals.GLOAM_LOT, "Peace is cheaper for it: " + price);
                helper.assertTrue(!Empires.act(r.p, GloamPeace.PLACE, "gift", "", true), "An empty hold gives nothing");
                int short_ = dev.primordia.neoforge.money.Money.balance(r.p);
                if (short_ < price) helper.assertTrue(!Empires.act(r.p, GloamPeace.PLACE, "peace", "", true) && !GloamPeace.forTestsAt(server, town), "Nobody gets it for less");
                dev.primordia.neoforge.money.Money.earn(r.p, price, "test");
                int purse = dev.primordia.neoforge.money.Money.balance(r.p), thought = Empires.relation(server, town, other).meter();
                helper.assertTrue(Empires.act(r.p, GloamPeace.PLACE, "peace", "", true) && GloamPeace.forTestsAt(server, town), "The price buys it");
                helper.assertTrue(dev.primordia.neoforge.money.Money.balance(r.p) == purse - price, "At the price said");

                EmpireShips.forTestsSecond(r.p);
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireShips.forTestsFlying(r.p, friend).isEmpty(), "The ally's ship went home");
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).stream().noneMatch(c -> c.isAlive() && !c.isRemoved() && c.hostileTo(r.p)), "Nobody fights at the stop");
                helper.assertTrue(!GloamStops.holdsBack(r.p, r.ship), "And nothing holds the drive");
                helper.assertTrue(Empires.relation(server, town, friend).stance() == Stance.ALLIED, "An alliance made before is kept");
                helper.assertTrue(Empires.relation(server, town, other).meter() == thought - 20, "Others think less of the town: " + thought + " to " + Empires.relation(server, town, other).meter());
                dev.primordia.neoforge.voyage.Standing.forTestsDawn(server);
                helper.assertTrue(dev.primordia.neoforge.voyage.Standing.forTestsMemories(server, town, other).get(dev.primordia.core.voyage.EmpireDeeds.GLOAM_PEACE).value() == -20, "And don't forget while it lasts");
                helper.assertTrue(Empires.ask(server, town, other, dev.primordia.core.voyage.EmpireRules.Ask.ALLY).filter("gloam_peace"::equals).isPresent(), "Nobody new allies with it");
                helper.assertTrue(GloamPeace.forTestsScreen(r.p).getBoolean("Peace") && !Empires.act(r.p, GloamPeace.PLACE, "war", "", true), "It can't be ended the day it was made");

                // On the way the ally turns back, and the Gloam's ships look on.
                VoyageMoments.setsOut(r.p, r.ship, g.home(), star);
                sees(helper, r.p, 2, CrossBeats.Part.BACK, 1);
                VoyageMoments.comesIn(r.p, r.ship, star);
                sees(helper, r.p, 3, CrossBeats.Part.LANE, 3);

                // A shot ends it at once.
                GloamPeace.forTestsStruck(r.p, town);
                sees(helper, r.p, 4, CrossBeats.Part.BROKEN, 0);
                EmpireShips.forTestsSecond(r.p);
                helper.assertTrue(!GloamPeace.forTestsAt(server, town) && EmpireShips.forTestsFlying(r.p, friend).isEmpty(), "Firing on them is war, and the ally isn't back yet");
                helper.assertTrue(GloamPeace.forTestsPrice(server, town) == dev.primordia.core.voyage.Deals.GLOAM_PEACE, "The next peace costs the whole price");
                GloamPeace.forTestsAgeStance(server, town);
                EmpireShips.forTestsSecond(r.p);
                helper.assertTrue(EmpireShips.forTestsFlying(r.p, friend).isPresent(), "The next dawn it is");
                dev.primordia.neoforge.voyage.Standing.forTestsDawn(server);
                helper.assertTrue(dev.primordia.neoforge.voyage.Standing.forTestsMemories(server, town, other).get(dev.primordia.core.voyage.EmpireDeeds.GLOAM_PEACE).value() == -19.5, "And the others begin to forget");
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }

    /** Once the town has lit the Kiln an empire puts a price on a Corsair flagship: it waits at its star, goes when nobody is there, and pays when it is beaten. */
    @GameTest(template = "floor", batch = "fleet_bounty", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aFlagshipHasAPriceOnceTheKilnIsLit(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerLevel deep = Deep.level(server);
        String asks = empire(server);
        var g = Galaxies.galaxy(server);
        Star star = g.stars().stream().filter(s -> !g.gloam(s) && s.role() == Star.Role.NONE && !EmpireRealms.forTestsLand(server).containsKey(s.address())).findFirst().orElseThrow();
        double[] in = Deep.layout(server, star).arrival(1, 0);
        BlockPos at = BlockPos.containing(in[0], in[1], in[2]);
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        UUID town = r.town.id();
        boolean had = deep.getForcedChunks().contains(ChunkPos.asLong(at));
        deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Galaxies.forTestsReveal(r.p, star.address());
        Runnable clean = () -> {
            BountyHunts.forTestsClear(server, town);
            BountyHunts.forTestsLit(server, town, false);
            Galaxies.forTestsForget(server, java.util.Set.of(town), star.address());
            r.cleanUp();
            Empires.forTestsForget(server, town, r.p.getUUID());
            if (!had) deep.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(deep, at), "Waiting for the place to load")).thenExecute(() -> {
            try {
                helper.assertTrue(BountyHunts.forTestsNow(server, town, asks).isEmpty(), "Nobody asks before the Kiln is lit");
                BountyHunts.forTestsLit(server, town, true);
                var job = BountyHunts.forTestsNow(server, town, asks).get(0);
                helper.assertTrue(job.target().equals(String.valueOf(star.address())) && job.pay() == Bounties.PAY, "Then one is, at a star the town has charted: " + job);
                Jobs.forTestsPut(server, town, asks, job);
                helper.assertTrue(BountyHunts.forTestsNow(server, town, asks).isEmpty(), "One at a time");
                r.flyTo(deep, at);
                BountyHunts.forTestsSecond(r.p);
                var party = BountyHunts.forTestsParty(town);
                helper.assertTrue(party.size() == 2 && party.get(0).kind() == dev.primordia.core.voyage.fight.ShipKind.FLAGSHIP && party.get(0).hostileTo(r.p), "The flagship and its gunship: " + party);
                party.get(1).kill();
                BountyHunts.forTestsSecond(r.p);
                helper.assertTrue(done(server, town, asks) == 0, "The gunship isn't what was asked");
                party.get(0).kill();
                BountyHunts.forTestsSecond(r.p);
                helper.assertTrue(done(server, town, asks) == 1 && BountyHunts.forTestsParty(town).isEmpty(), "The flagship is, and it doesn't come again");
                int purse = dev.primordia.neoforge.money.Money.balance(r.p);
                helper.assertTrue(Jobs.forTestsFinish(r.p, town, asks) && dev.primordia.neoforge.money.Money.balance(r.p) >= purse + 1, "It is paid for");
                helper.assertTrue(BountyHunts.forTestsNow(server, town, asks).isEmpty(), "The next is a dawn away");
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }

    private static int done(MinecraftServer server, UUID town, String empire) {
        return Jobs.forTestsOpen(server, town, empire).stream().filter(j -> j.kind() == dev.primordia.core.voyage.EmpireJob.Kind.BOUNTY).mapToInt(dev.primordia.core.voyage.EmpireJob::done).findFirst().orElse(-1);
    }

    /** A planet's own ships circle it in peace, fight whoever fires first, and bring interceptors. */
    @GameTest(template = "floor", batch = "fleet_planet", timeoutTicks = PATIENCE, skyAccess = true)
    public static void aPlanetsShipsDefendIt(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        String empire = "primordia:vashti"; // one of those that may hold a planet by name
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-fleet" + helper.getLevel().getGameTime(), 0), 71);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        level.setChunkForced(OVER.getX() >> 4, OVER.getZ() >> 4, true);
        r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Runnable clean = () -> {
            EmpireFleets.forTestsClear();
            r.cleanUp();
            Empires.owners(server).remove(id);
            Empires.forTestsForget(server, r.town.id(), r.p.getUUID());
            RuntimePlanets.drop(server, recipe.id());
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, OVER), "Waiting for the planet to load")).thenExecute(() -> {
            try {
                r.flyTo(level, OVER);
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsGuards(r.p).isEmpty(), "Nobody guards a planet no empire holds");
                Empires.owners(server).put(id, empire);
                stand(r, empire, 0, Stance.NEUTRAL);
                EmpireFleets.forTestsSecond(r.p);
                List<CorsairEntity> ships = EmpireFleets.forTestsGuards(r.p);
                helper.assertTrue(ships.size() >= 2 && ships.size() <= 4, "Two to four circle it: " + ships.size());
                helper.assertTrue(ships.stream().noneMatch(c -> c.hostileTo(r.p)), "They leave a town in peace alone");

                CorsairEntity one = ships.get(0);
                one.invulnerableTime = 0;
                helper.assertTrue(one.hurt(r.p.damageSources().playerAttack(r.p), 1), "A shot lands");
                helper.assertTrue(ships.stream().allMatch(c -> c.hostileTo(r.p)), "Then all of them fight back");
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).isEmpty(), "Help isn't there at once");
                EmpireFleets.forTestsHelpNow(r.p);
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsFlight(r.p).size() == FleetRules.INTERCEPTORS, "Then three interceptors come: " + EmpireFleets.forTestsFlight(r.p).size());

                int before = Empires.relation(server, r.town.id(), empire).meter();
                one.kill();
                one.invulnerableTime = 0;
                EmpireFleets.forTestsSecond(r.p);
                helper.assertTrue(EmpireFleets.forTestsGuards(r.p).size() == ships.size() - 1, "A lost ship isn't built at once");
                CorsairEntity two = EmpireFleets.forTestsGuards(r.p).get(0);
                for (int i = 0; i < 40 && two.isAlive(); i++) {
                    two.invulnerableTime = 0;
                    two.hurt(r.p.damageSources().playerAttack(r.p), 500);
                }
                helper.assertTrue(!two.isAlive(), "Another is shot down");
                var plates = dev.primordia.neoforge.voyage.Shelves.forTestsSavedPlates(server, r.p.getUUID());
                helper.assertTrue(!plates.isEmpty() && plates.getLast().name().equals(two.design().name()), "Its plate is for the pilot who did it: " + plates);
                helper.assertTrue(Empires.relation(server, r.town.id(), empire).meter() < before, "And the empire remembers who did it");
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }

    /** A planet's ships never fly inside each other, on their rounds or after one ship. */
    @GameTest(template = "floor", batch = "fleet_spacing", timeoutTicks = PATIENCE, skyAccess = true)
    public static void shipsKeepOutOfEachOther(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-spacing" + helper.getLevel().getGameTime(), 0), 73);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        var r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) level.setChunkForced((OVER.getX() >> 4) + x, (OVER.getZ() >> 4) + z, true);
        r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Runnable clean = () -> {
            EmpireFleets.forTestsGuardsLeast = 0;
            EmpireFleets.forTestsClear();
            r.cleanUp();
            Empires.owners(server).remove(id);
            Empires.forTestsForget(server, r.town.id(), r.p.getUUID());
            RuntimePlanets.drop(server, recipe.id());
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, OVER) && ready(level, OVER.offset(60, 0, 60)) && ready(level, OVER.offset(-60, 0, -60)), "Waiting for the planet to load")).thenExecute(() -> {
            try {
                r.flyTo(level, OVER);
                Empires.owners(server).put(id, "primordia:vashti");
                stand(r, "primordia:vashti", 0, Stance.NEUTRAL);
                EmpireFleets.forTestsGuardsLeast = 4;
                EmpireFleets.forTestsSecond(r.p);
                List<CorsairEntity> guards = EmpireFleets.forTestsGuards(r.p);
                helper.assertTrue(guards.size() == 4, "Four circle it: " + guards.size());
                for (CorsairEntity c : guards) c.setPos(guards.get(0).position()); // the worst clump there can be
                EmpireFleets.forTestsSecond(r.p);
                for (int t = 0; t < 400; t++) for (CorsairEntity c : guards) c.travel(net.minecraft.world.phys.Vec3.ZERO);
                apart(helper, guards, "A planet's ships");

                stand(r, "primordia:vashti", -80, Stance.WAR);
                EmpireFleets.forTestsClear();
                EmpireFleets.forTestsSecond(r.p);
                List<CorsairEntity> foes = EmpireFleets.forTestsGuards(r.p);
                for (CorsairEntity c : foes) {
                    c.setPos(OVER.getX() + 20, OVER.getY() + 6, OVER.getZ());
                    Voids.forTestsSecond(c);
                }
                helper.assertTrue(foes.size() == 4 && foes.stream().allMatch(c -> Voids.forTestsTarget(c) == r.ship), "At war they are all after one ship: " + foes.size());
                for (int t = 0; t < 400; t++) for (CorsairEntity c : foes) c.travel(net.minecraft.world.phys.Vec3.ZERO);
                apart(helper, foes, "Ships after one ship");
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }

    private static void apart(GameTestHelper helper, List<CorsairEntity> ships, String who) {
        for (CorsairEntity a : ships) for (CorsairEntity b : ships) {
            if (a.getId() >= b.getId()) continue;
            double d = a.position().subtract(b.position()).horizontalDistance(), room = a.model().frame().hl() + b.model().frame().hl();
            helper.assertTrue(d >= room * 0.8, who + " keep out of each other: " + d + " of " + room);
        }
    }

    /** Two towns at one planet: each fights ships of its own, as tough as the place and never as its rank, and a town at peace is left alone. */
    @GameTest(template = "floor", batch = "fleet_two_towns", timeoutTicks = PATIENCE, skyAccess = true)
    public static void eachTownFightsShipsOfItsOwn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        String empire = "primordia:vashti";
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-towns" + helper.getLevel().getGameTime(), 0), 72);
        String id = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        var old = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        var fresh = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        level.setChunkForced(OVER.getX() >> 4, OVER.getZ() >> 4, true);
        for (var r : List.of(old, fresh)) r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Deeds.forTestsRank(old.p, dev.primordia.core.voyage.Ranks.MAX);
        Runnable clean = () -> {
            EmpireFleets.forTestsClear();
            for (var r : List.of(old, fresh)) {
                r.cleanUp();
                Empires.forTestsForget(server, r.town.id(), r.p.getUUID());
            }
            Empires.owners(server).remove(id);
            RuntimePlanets.drop(server, recipe.id());
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ready(level, OVER), "Waiting for the planet to load")).thenExecute(() -> {
            try {
                Empires.owners(server).put(id, empire);
                old.flyTo(level, OVER);
                fresh.flyTo(level, OVER.offset(6, 0, 0));
                stand(old, empire, 0, Stance.NEUTRAL);
                stand(fresh, empire, -80, Stance.WAR);
                EmpireFleets.forTestsSecond(old.p);
                EmpireFleets.forTestsSecond(fresh.p);
                var calm = EmpireFleets.forTestsGuards(old.p);
                var war = EmpireFleets.forTestsGuards(fresh.p);
                helper.assertTrue(!calm.isEmpty() && !war.isEmpty() && calm.stream().noneMatch(war::contains), "Each has ships of its own to meet: " + calm.size() + " and " + war.size());
                int place = Voids.forTestsStrength(server, Galaxies.galaxy(server).home(), empire); // the empire may have grown big by now
                helper.assertTrue(war.stream().allMatch(c -> c.step() == place && c.hostileTo(fresh.p) && !c.hostileTo(old.p)), "The newcomer's are as the place has them (" + place + "), and fight nobody else: " + war.stream().map(c -> c.step() + " " + c.hostileTo(fresh.p) + " " + c.hostileTo(old.p)).toList());
                helper.assertTrue(calm.stream().noneMatch(c -> c.hostileTo(fresh.p) || c.hostileTo(old.p)), "The old captain's fight nobody");

                // The newcomer fires on the calm ones: they keep to their own fight, already on them.
                CorsairEntity one = calm.get(0);
                one.invulnerableTime = 0;
                one.hurt(fresh.p.damageSources().playerAttack(fresh.p), 1);
                helper.assertTrue(calm.stream().noneMatch(c -> c.hostileTo(old.p)), "One town's shot is never held against another");
                one.invulnerableTime = 0;
                one.hurt(old.p.damageSources().playerAttack(old.p), 1);
                helper.assertTrue(calm.stream().allMatch(c -> c.step() == place && c.hostileTo(old.p) && !c.hostileTo(fresh.p)), "The old captain's own shot brings a fight that is theirs alone, no tougher for their rank");
                var g = Galaxies.galaxy(server);
                for (var s : List.of(g.home(), g.role(dev.primordia.core.galaxy.Star.Role.FAR)))
                    helper.assertTrue(Voids.forTestsStrength(server, s, null) == dev.primordia.core.voyage.fight.PlaceStrength.step(s.distance(g.home()), 0), "By the star's place: " + s.name());
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }
}

package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.Deeds;
import dev.primordia.neoforge.voyage.EmpireFleets;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Standing;
import dev.primordia.neoforge.voyage.Voids;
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
                helper.assertTrue(war.stream().allMatch(c -> c.step() == 0 && c.hostileTo(fresh.p) && !c.hostileTo(old.p)), "The newcomer's are as the place has them, and fight nobody else");
                helper.assertTrue(calm.stream().noneMatch(c -> c.hostileTo(fresh.p) || c.hostileTo(old.p)), "The old captain's fight nobody");

                // The newcomer fires on the calm ones: they keep to their own fight, already on them.
                CorsairEntity one = calm.get(0);
                one.invulnerableTime = 0;
                one.hurt(fresh.p.damageSources().playerAttack(fresh.p), 1);
                helper.assertTrue(calm.stream().noneMatch(c -> c.hostileTo(old.p)), "One town's shot is never held against another");
                one.invulnerableTime = 0;
                one.hurt(old.p.damageSources().playerAttack(old.p), 1);
                helper.assertTrue(calm.stream().allMatch(c -> c.step() == 0 && c.hostileTo(old.p) && !c.hostileTo(fresh.p)), "The old captain's own shot brings a fight that is theirs alone, no tougher for their rank");
                var g = Galaxies.galaxy(server);
                for (var s : List.of(g.home(), g.role(dev.primordia.core.galaxy.Star.Role.FAR)))
                    helper.assertTrue(Voids.forTestsStrength(server, s, null) == dev.primordia.core.voyage.fight.PlaceStrength.step(s.distance(g.home()), 0), "By the star's place: " + s.name());
            } finally {
                clean.run();
            }
        }).thenSucceed();
    }
}

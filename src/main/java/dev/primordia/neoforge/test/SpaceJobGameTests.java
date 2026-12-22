package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.Sickness;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Escorts;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Sicknesses;
import dev.primordia.neoforge.voyage.Specimens;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Sickness on a planet (Spore parity B3) and the four empire jobs that were switched off (B2), each end to end: the
 * job on the board, the deed done in the world, and the job handed in and paid.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SpaceJobGameTests {
    private SpaceJobGameTests() {}

    private static final String EMPIRE = "primordia:vashti";

    /** A generated planet with life, made for one test. */
    private static PlanetRecipe living(GameTestHelper helper, String name) {
        PlanetRecipe bare = RuntimePlanetGameTests.look("Glow woods", name + helper.getLevel().getGameTime(), 5,
                new PlanetRecipe.Life(dev.primordia.core.galaxy.PlanetFamily.MYCEL.id, 3, false, 0, 0));
        return bare.withLife(bare.life().at(dev.primordia.core.wild.PlanetNatives.homes(bare)));
    }

    /** A spot a few blocks over the ground of a world, with its chunk loaded. */
    private static BlockPos over(ServerLevel level, int x, int z, int up) {
        level.getChunk(x >> 4, z >> 4);
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + up, z);
    }

    private static String place(MinecraftServer server) {
        return EmpireLand.STAR + EmpireRealms.realms(server).get(EMPIRE).home();
    }

    private static void friends(ShipToolsGameTests.Rig r) {
        Relations.restore(r.p.server, Side.town(r.town.id()), Empire.side(EMPIRE), new Relation(20, Stance.NEUTRAL, 0, 0, 0));
    }

    private static void forget(ShipToolsGameTests.Rig r) {
        Sicknesses.forTestsForget(r.p.server, r.town.id());
        Escorts.forTestsForget(r.p);
        EmpireRealms.forTestsForget(r.p.server, r.town.id(), r.p.getUUID(), EMPIRE);
        Empires.forTestsForget(r.p.server, r.town.id(), r.p.getUUID());
        r.cleanUp();
    }

    // ---- sickness ---------------------------------------------------------------------------------------------

    /**
     * Flies the rig's pilot over a planet with life made for the test, with the ground round them forced loaded, and runs
     * the rest a few ticks later, when those chunks tick and what is set down there can be found.
     */
    private static void onPlanet(GameTestHelper helper, ShipToolsGameTests.Rig r, String name, java.util.function.BiConsumer<ServerLevel, String> rest) {
        MinecraftServer server = r.p.server;
        PlanetRecipe recipe = living(helper, name);
        String planet = recipe.id().dimension();
        ServerLevel level = RuntimePlanets.make(server, recipe);
        Runnable clean = () -> {
            Sicknesses.forTestsSick(level, planet).forEach(CreatureEntity::discard);
            forget(r);
            for (int x = 0; x <= 5; x++) for (int z = 0; z <= 5; z++) level.setChunkForced(x, z, false);
            RuntimePlanets.drop(server, recipe.id());
        };
        try {
            for (int x = 0; x <= 5; x++) for (int z = 0; z <= 5; z++) level.setChunkForced(x, z, true);
            r.flyTo(level, over(level, 40, 40, 8));
        } catch (RuntimeException e) {
            clean.run();
            throw e;
        }
        helper.runAfterDelay(20, () -> {
            try {
                rest.accept(level, planet);
            } finally {
                clean.run();
            }
        });
    }

    /** Left alone, a sickness passes in a few days: its sick creatures die off and nothing else is lost. */
    @GameTest(template = "floor", batch = "space_sickness_passes", timeoutTicks = 200, skyAccess = true)
    public static void aSicknessLeftAlonePassesByItself(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.TONIC_RAY));
        MinecraftServer server = r.p.server;
        onPlanet(helper, r, "sick-passes", (level, planet) -> {
            long day = WorldClock.day(server);
            int had = Money.balance(r.p);
            helper.assertTrue(Sicknesses.forTestsStart(server, planet, r.town.id(), day), "The planet falls sick");
            Sicknesses.forTestsSecond(server);
            List<CreatureEntity> sick = Sicknesses.forTestsSick(level, planet);
            helper.assertTrue(sick.size() == Sickness.SICK && sick.stream().allMatch(Sicknesses::isSick), "Five sick ones come out near the pilot: " + sick.size());
            helper.assertTrue(Sickness.Case.class.isInstance(Sicknesses.forTestsCases(Sicknesses.forTestsReload(server)).get(planet)), "It is saved");
            Sicknesses.forTestsDawn(server, day + Sickness.LASTS - 1);
            helper.assertTrue(Sicknesses.at(server, planet).isPresent(), "Still there the day before");
            Sicknesses.forTestsDawn(server, day + Sickness.LASTS);
            helper.assertTrue(Sicknesses.at(server, planet).isEmpty(), "Then it passes");
            helper.assertTrue(sick.stream().allMatch(CreatureEntity::isRemoved) && Sicknesses.forTestsSick(level, planet).isEmpty(), "The sick ones did not live through it");
            helper.assertTrue(Money.balance(r.p) == had && r.ship.isAlive(), "Ignoring it cost nothing");
            helper.succeed();
        });
    }

    /** Treating the five sick ones, with the Tonic ray or by lifting them away, cures the planet, pays, and does a Cure job. */
    @GameTest(template = "floor", batch = "space_sickness_cured", timeoutTicks = 200, skyAccess = true)
    public static void treatingTheFiveCuresAPlanetAndACureJob(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.TONIC_RAY, ShipPart.LIFT_BEAM));
        MinecraftServer server = r.p.server;
        friends(r);
        onPlanet(helper, r, "sick-cured", (level, planet) -> {
            long day = WorldClock.day(server);
            helper.assertTrue(Sicknesses.forTestsStart(server, planet, r.town.id(), day), "The planet falls sick");
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.CURE, planet, 1, 24, 7));
            Sicknesses.forTestsSecond(server);
            List<CreatureEntity> sick = Sicknesses.forTestsSick(level, planet);
            helper.assertTrue(sick.size() == Sickness.SICK, "Five sick ones: " + sick.size());
            int money = Money.balance(r.p);

            r.press(r.p, ShipPart.TONIC_RAY, false);
            helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().treated() == 0, "Nothing sick under the ship, nothing treated: ship " + r.ship.blockPosition() + " sick " + sick.stream().map(c -> c.blockPosition().toShortString()).toList());
            CreatureEntity first = sick.get(0);
            first.setNoAi(true);
            first.setNoGravity(true);
            first.teleportTo(r.ship.getX(), r.ship.getY() - 5, r.ship.getZ());
            r.press(r.p, ShipPart.TONIC_RAY, false);
            helper.assertTrue(!Sicknesses.isSick(first) && Sicknesses.at(server, planet).orElseThrow().treated() == 1, "The ray treats the one under the ship");

            CreatureEntity second = sick.get(1);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, second), "Lifted aboard");
            helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().treated() == 2, "Lifted away counts as treated");

            for (int i = 2; i < Sickness.SICK; i++) helper.assertTrue(Sicknesses.treat(r.p, sick.get(i)), "Treated " + i);
            helper.assertTrue(Sicknesses.at(server, planet).isEmpty(), "Cured");
            helper.assertTrue(Money.balance(r.p) == money + Sickness.PAY, "Paid " + Sickness.PAY + ": " + (Money.balance(r.p) - money));
            var open = Jobs.forTestsOpen(server, r.town.id(), EMPIRE);
            helper.assertTrue(open.get(0).kind() == EmpireJob.Kind.CURE && open.get(0).done() == 1, "The Cure job is done: " + open);
            int meter = Empires.relation(server, r.town.id(), EMPIRE).meter();
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(Empires.relation(server, r.town.id(), EMPIRE).meter() == meter + 7, "And they think better of the town");
            helper.succeed();
        });
    }

    // ---- the jobs ---------------------------------------------------------------------------------------------

    /** Raise a world: the job counts from the level the planet had when offered. */
    @GameTest(template = "floor", batch = "space_job_raise", timeoutTicks = 100)
    public static void raiseAWorldJobCountsALevelUp(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-raise" + helper.getLevel().getGameTime(), 0), 77);
        String id = recipe.id().dimension();
        try {
            friends(r);
            RuntimePlanets.make(server, recipe);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.TERRAFORM, id, 1, 40, 8));
            helper.assertTrue(!Empires.act(r.p, place(server), "job", "0", false), "Not before it is raised");
            int money = Money.balance(r.p);
            Climates.forTestsLevel(server, id, 1);
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Raised a level, handed in");
            helper.assertTrue(Money.balance(r.p) == money + 40, "Paid");
            helper.succeed();
        } finally {
            Climates.forTestsForget(server, id);
            RuntimePlanets.drop(server, recipe.id());
            forget(r);
        }
    }

    /** Fetch a creature: lift the species named and set it down on the planet named. */
    @GameTest(template = "floor", batch = "space_job_fetch", timeoutTicks = 200, skyAccess = true)
    public static void fetchJobIsDoneBySettingTheSpeciesDownThere(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.LIFT_BEAM));
        MinecraftServer server = r.p.server;
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-fetch" + helper.getLevel().getGameTime(), 0), 78);
        String id = recipe.id().dimension();
        try {
            friends(r);
            ServerLevel moon = RuntimePlanets.make(server, recipe);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.FETCH, "|minecraft:cow|" + id, 1, 20, 6));
            Cow cow = r.spawn(EntityType.COW, 3, 2, 3);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, cow), "The cow is lifted aboard");
            helper.assertTrue(!Empires.act(r.p, place(server), "job", "0", false), "Not done while it is aboard");
            r.flyTo(moon, over(moon, 40, 40, 6));
            r.press(r.p, ShipPart.LIFT_BEAM, true);
            var open = Jobs.forTestsOpen(server, r.town.id(), EMPIRE);
            helper.assertTrue(open.get(0).done() == 1, "Set down on the planet named: " + open);
            int money = Money.balance(r.p);
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(Money.balance(r.p) == money + 20, "Paid");
            moon.getEntitiesOfClass(Cow.class, r.ship.getBoundingBox().inflate(64)).forEach(Cow::discard);
            helper.succeed();
        } finally {
            RuntimePlanets.drop(server, recipe.id());
            forget(r);
        }
    }

    /** Escort: their ship joins at their home star, Corsairs come for it once, and seen safe to the star the job is done. */
    @GameTest(template = "floor", batch = "space_job_escort", timeoutTicks = 100, skyAccess = true)
    public static void escortJobIsDoneWhenTheShipArrivesSafe(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        int home = EmpireRealms.realms(server).get(EMPIRE).home(), to = Galaxies.galaxy(server).role(Star.Role.NEAR).address();
        try {
            friends(r);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.ESCORT, String.valueOf(to), 1, 24, 6));
            Escorts.forTestsSecond(r.p);
            helper.assertTrue(Escorts.forTestsShip(r.p) == null, "Nobody joins away from their home star");
            Galaxies.forTestsOrbit(r.p, home);
            Escorts.forTestsSecond(r.p);
            var convoy = Escorts.forTestsShip(r.p);
            helper.assertTrue(convoy != null && convoy.isAlive(), "Their ship joins at their home star");
            Escorts.forTestsSecond(r.p);
            helper.assertTrue(Escorts.forTestsAmbush(r.p).isEmpty(), "No Corsairs before setting out");
            Galaxies.forTestsOrbit(r.p, to);
            Escorts.forTestsSecond(r.p);
            var ambush = Escorts.forTestsAmbush(r.p);
            helper.assertTrue(ambush.size() == 2, "Corsairs come for it: " + ambush.size());
            Escorts.forTestsSecond(r.p);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 0, "Not done while they are about");
            ambush.forEach(c -> c.discard());
            Escorts.forTestsSecond(r.p);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1 && convoy.isRemoved(), "Safe there, and it goes on its way");
            int money = Money.balance(r.p);
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(Money.balance(r.p) == money + 24, "Paid");
            helper.succeed();
        } finally {
            forget(r);
        }
    }

    /** A ship lost on escort fails the job for the day and costs a little standing; it can be tried again tomorrow. */
    @GameTest(template = "floor", batch = "space_job_escort_lost", timeoutTicks = 100, skyAccess = true)
    public static void aLostEscortFailsUntilTomorrow(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        int home = EmpireRealms.realms(server).get(EMPIRE).home(), to = Galaxies.galaxy(server).role(Star.Role.NEAR).address();
        try {
            friends(r);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.ESCORT, String.valueOf(to), 1, 24, 6));
            Galaxies.forTestsOrbit(r.p, home);
            Escorts.forTestsSecond(r.p);
            var convoy = Escorts.forTestsShip(r.p);
            helper.assertTrue(convoy != null, "Their ship joins");
            int meter = Empires.relation(server, r.town.id(), EMPIRE).meter();
            convoy.kill();
            helper.assertTrue(Escorts.forTestsShip(r.p) == null, "Lost, the run is over");
            helper.assertTrue(Empires.relation(server, r.town.id(), EMPIRE).meter() == meter - 3, "A little standing lost");
            var job = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0);
            helper.assertTrue(job.kind() == EmpireJob.Kind.ESCORT && job.done() == 0 && job.base() == WorldClock.day(server) + 1, "The job stays, for tomorrow: " + job);
            Escorts.forTestsSecond(r.p);
            helper.assertTrue(Escorts.forTestsShip(r.p) == null, "No other ship today");
            helper.succeed();
        } finally {
            forget(r);
        }
    }
}

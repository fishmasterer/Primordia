package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.voyage.Beats;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Sickness;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Escorts;
import dev.primordia.neoforge.voyage.Ferries;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Sicknesses;
import dev.primordia.neoforge.voyage.SpaceGoals;
import dev.primordia.neoforge.voyage.Specimens;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
    static void onPlanet(GameTestHelper helper, ShipToolsGameTests.Rig r, String name, java.util.function.BiConsumer<ServerLevel, String> rest) {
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
            // Made here and now, with the two rings round it that a chunk needs to run: tests' ticks don't wait for the land.
            for (int x = -2; x <= 7; x++) for (int z = -2; z <= 7; z++) level.getChunk(x, z);
            r.flyTo(level, over(level, 40, 40, 8));
        } catch (RuntimeException e) {
            clean.run();
            throw e;
        }
        helper.runAfterDelay(20, () -> whenRunning(helper, level, 0, () -> {
            try {
                rest.accept(level, planet);
            } finally {
                clean.run();
            }
        }));
    }

    /** Waits for the land under the ship to run: on a busy machine its chunks are not all made in a second, and no herd stands on one that isn't. */
    private static void whenRunning(GameTestHelper helper, ServerLevel level, int waited, Runnable then) {
        boolean all = true;
        for (int x = 0; x <= 5; x++) for (int z = 0; z <= 5; z++) all &= level.isPositionEntityTicking(new BlockPos(x * 16 + 8, 80, z * 16 + 8));
        if (all || waited >= 120) then.run();
        else helper.runAfterDelay(5, () -> whenRunning(helper, level, waited + 5, then));
    }

    /** Kills a creature as a player's ship weapon does. */
    private static void shoot(ShipToolsGameTests.Rig r, CreatureEntity c) {
        c.hurt(r.p.damageSources().playerAttack(r.p), 10000);
    }

    /** A wild creature of one of a planet's species, set down near the pilot. */
    static CreatureEntity wildOne(ServerLevel level, String planet, ShipToolsGameTests.Rig r, int i) {
        var species = dev.primordia.neoforge.voyage.PlanetLife.species(level, dev.primordia.neoforge.voyage.Planets.get(planet).orElseThrow());
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setGenome(species.get(i % species.size()));
        BlockPos at = over(level, 36 + i, 44, 0);
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        level.addFreshEntity(c);
        return c;
    }

    /**
     * Left alone, a sickness fails once its days are out, counting only days its town was online: the species is gone
     * from that planet, and the Cure job for it fails.
     */
    @GameTest(template = "floor", batch = "space_sickness_fails", timeoutTicks = 200, skyAccess = true)
    public static void aSicknessLeftAloneLosesTheSpecies(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.LIFT_BEAM));
        MinecraftServer server = r.p.server;
        friends(r);
        onPlanet(helper, r, "sick-fails", (level, planet) -> {
            long day = WorldClock.day(server);
            helper.assertTrue(Sicknesses.forTestsStart(server, planet, r.town.id(), day), "The planet falls sick");
            String species = Sicknesses.at(server, planet).orElseThrow().species();
            var body = dev.primordia.neoforge.voyage.PlanetLife.species(level, dev.primordia.neoforge.voyage.Planets.get(planet).orElseThrow())
                    .stream().filter(g -> g.id().toString().equals(species)).findFirst().orElseThrow();
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.CURE, planet, 1, 24, 7));
            Sicknesses.forTestsSecond(server);
            List<CreatureEntity> sick = Sicknesses.forTestsSick(level, planet);
            helper.assertTrue(!sick.isEmpty() && sick.size() <= Sickness.HERD_MAX && sick.stream().allMatch(Sicknesses::isSick), "A herd of sick ones comes out near the pilot: " + sick.size());
            helper.assertTrue(Sicknesses.forTestsCases(Sicknesses.forTestsReload(server)).get(planet).equals(Sicknesses.at(server, planet).orElseThrow()), "It is saved");
            Sicknesses.forTestsDawn(server); // the first day, the town online: 3 left
            Sicknesses.forTestsDawn(server); // nobody online that day: it doesn't count
            helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().daysLeft() == Sickness.LASTS - 1, "A day nobody played doesn't count");
            for (int i = 0; i < Sickness.LASTS - 2; i++) {
                Sicknesses.forTestsSeen(server);
                Sicknesses.forTestsDawn(server);
            }
            helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().daysLeft() == 1, "Still there the day before");
            Sicknesses.forTestsSeen(server);
            Sicknesses.forTestsDawn(server);
            helper.assertTrue(Sicknesses.at(server, planet).isEmpty(), "Then it fails");
            helper.assertTrue(sick.stream().allMatch(CreatureEntity::isRemoved) && Sicknesses.forTestsSick(level, planet).isEmpty(), "The sick ones are gone: "
                    + sick.stream().filter(c -> !c.isRemoved()).map(c -> c.blockPosition().toShortString() + " " + c.getPersistentData().getString("PrimordiaSick")).toList()
                    + " " + Sicknesses.forTestsSick(level, planet).size());
            helper.assertTrue(Sicknesses.gone(server, planet, species) && dev.primordia.neoforge.voyage.PlanetLife.species(level, dev.primordia.neoforge.voyage.Planets.get(planet).orElseThrow())
                    .stream().noneMatch(g -> g.id().toString().equals(species)), "The species is gone from that planet");
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).stream().noneMatch(j -> j.kind() == EmpireJob.Kind.CURE && j.target().equals(planet)), "The Cure job failed with it");

            // Restocked, as in Spore: one of the lost species set down from a ship lives there again.
            CreatureEntity brought = Primordia.CREATURE.get().create(helper.getLevel());
            brought.setGenome(body);
            BlockPos home = helper.absolutePos(new BlockPos(2, 2, 2));
            brought.moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
            helper.getLevel().addFreshEntity(brought);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, brought), "One of that species is lifted aboard elsewhere");
            r.press(r.p, ShipPart.LIFT_BEAM, true);
            helper.assertTrue(!Sicknesses.gone(server, planet, species), "Set down there, the species is back");
            helper.assertTrue(level.getEntitiesOfClass(CreatureEntity.class, r.ship.getBoundingBox().inflate(48), c -> c.genome().map(g -> g.id().toString().equals(species)).orElse(false)).size() == 1,
                    "And the creature stands there");
            level.getEntitiesOfClass(CreatureEntity.class, r.ship.getBoundingBox().inflate(48)).forEach(CreatureEntity::discard);
            helper.succeed();
        });
    }

    /** Destroying six sick ones with the ship's weapons or the Lift beam cures the planet, pays, and does a Cure job. */
    @GameTest(template = "floor", batch = "space_sickness_cured", timeoutTicks = 200, skyAccess = true)
    public static void weaponsAndTheBeamCureAPlanetAndACureJob(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.LIFT_BEAM));
        MinecraftServer server = r.p.server;
        friends(r);
        onPlanet(helper, r, "sick-cured", (level, planet) -> {
            long day = WorldClock.day(server);
            helper.assertTrue(Sicknesses.forTestsStart(server, planet, r.town.id(), day), "The planet falls sick");
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.CURE, planet, 1, 24, 7));
            Sicknesses.forTestsSecond(server);
            List<CreatureEntity> sick = Sicknesses.forTestsSick(level, planet);
            for (int i = 0; i < 4 && sick.size() < 2; i++) { // a herd member may find no ground to stand on
                Sicknesses.forTestsMuster(server);
                sick = Sicknesses.forTestsSick(level, planet);
            }
            helper.assertTrue(sick.size() >= 2, "A herd: " + sick.size());
            int money = Money.balance(r.p);

            shoot(r, sick.get(0));
            helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().destroyed() == 1, "A weapon kill counts");
            CreatureEntity lifted = sick.get(1);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, lifted), "Taken up in the beam");
            helper.assertTrue(lifted.isRemoved() && Specimens.aboard(r.ship).isEmpty(), "It dies in the beam, and nothing is aboard");
            helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().destroyed() == 2, "The beam counts too");

            for (int round = 0; round < Sickness.KILLS && Sicknesses.at(server, planet).isPresent(); round++) {
                Sicknesses.forTestsMuster(server);
                for (CreatureEntity c : Sicknesses.forTestsSick(level, planet)) if (Sicknesses.at(server, planet).isPresent()) shoot(r, c);
            }
            helper.assertTrue(Sicknesses.at(server, planet).isEmpty(), "Cured after " + Sickness.KILLS);
            helper.assertTrue(Money.balance(r.p) == money + Sickness.PAY, "Paid " + Sickness.PAY + ": " + (Money.balance(r.p) - money));
            var open = Jobs.forTestsOpen(server, r.town.id(), EMPIRE);
            helper.assertTrue(open.get(0).kind() == EmpireJob.Kind.CURE && open.get(0).done() == 1, "The Cure job is done: " + open);
            int meter = Empires.relation(server, r.town.id(), EMPIRE).meter();
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(Empires.relation(server, r.town.id(), EMPIRE).meter() > meter, "And they think better of the town");
            helper.succeed();
        });
    }

    /** Killing too many healthy creatures fails it: the species is gone, and the town's colony world drops a level. */
    @GameTest(template = "floor", batch = "space_sickness_harm", timeoutTicks = 200, skyAccess = true)
    public static void tooManyHealthyKillsFailAndAColonyWorldDropsALevel(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        onPlanet(helper, r, "sick-harm", (level, planet) -> {
            java.util.UUID away = java.util.UUID.randomUUID();
            try {
                Voyage.Data.get(server).putOutpost(Outpost.found(r.town.id(), planet, planet, 40, 100, 40, WorldClock.day(server)));
                Voyage.Data.get(server).putOutpost(Outpost.found(away, planet, planet, 60, 100, 60, WorldClock.day(server)));
                Climates.forTestsLevel(server, planet, 2);
                helper.assertTrue(Sicknesses.forTestsStart(server, planet, r.town.id(), WorldClock.day(server)), "A colony world falls sick too");
                Sicknesses.forTestsDawn(server);
                Sicknesses.forTestsSecond(server);
                Sicknesses.forTestsDawn(server);
                helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().daysLeft() == Sickness.LASTS - 1, "With another town's colony there and nobody of it online, the day doesn't count");
                String species = Sicknesses.at(server, planet).orElseThrow().species();
                for (int i = 0; i < Sickness.HEALTHY; i++) shoot(r, wildOne(level, planet, r, i));
                helper.assertTrue(Sicknesses.at(server, planet).orElseThrow().healthy() == Sickness.HEALTHY, "Four healthy kills are allowed");
                shoot(r, wildOne(level, planet, r, Sickness.HEALTHY));
                helper.assertTrue(Sicknesses.at(server, planet).isEmpty() && Sicknesses.gone(server, planet, species), "The fifth fails it, and the species is gone");
                helper.assertTrue(Climates.stage(server, planet) == dev.primordia.core.voyage.TerraRules.Stage.SHELTERED, "The colony world drops a level: " + Climates.stage(server, planet));
                helper.succeed();
            } finally {
                dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, r.town.id());
                dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, away);
                Climates.forTestsForget(server, planet);
            }
        });
    }

    // ---- the jobs ---------------------------------------------------------------------------------------------

    /** Raise a world takes two steps, as in Spore: the climate brought to Living, then the life to hold it there. */
    @GameTest(template = "floor", batch = "space_job_raise", timeoutTicks = 100)
    public static void raiseAWorldJobTakesClimateThenLife(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-raise" + helper.getLevel().getGameTime(), 0), 77);
        String id = recipe.id().dimension();
        try {
            friends(r);
            RuntimePlanets.make(server, recipe);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.TERRAFORM, id, 2, 40, 8));
            EmpireJob job = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0);
            helper.assertTrue(Jobs.forTestsProgress(r.p, r.town.id(), EMPIRE).get(0) == 0 && !Empires.act(r.p, place(server), "job", "0", false), "Not before it is raised");
            Climates.forTestsSet(server, id, 50, 50, 0);
            helper.assertTrue(Jobs.forTestsProgress(r.p, r.town.id(), EMPIRE).get(0) == 1 && !Empires.act(r.p, place(server), "job", "0", false),
                    "The climate there is the first step: " + Jobs.forTestsProgress(r.p, r.town.id(), EMPIRE).get(0));
            int money = Money.balance(r.p);
            int pay = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).pay(); // as the empire offers it: a stingy one pays less
            Climates.forTestsLevel(server, id, 3);
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "With the life to hold it, Living: handed in");
            helper.assertTrue(Money.balance(r.p) == money + pay, "Paid");
            helper.succeed();
        } finally {
            Climates.forTestsForget(server, id);
            RuntimePlanets.drop(server, recipe.id());
            forget(r);
        }
    }

    /** Fetch an animal: lift the species named and set it down on the planet named, in good health. */
    @GameTest(template = "floor", batch = "space_job_fetch", timeoutTicks = 200, skyAccess = true)
    public static void fetchJobIsDoneBySettingTheSpeciesDownThere(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.LIFT_BEAM));
        MinecraftServer server = r.p.server;
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-fetch" + helper.getLevel().getGameTime(), 0), 78);
        String id = recipe.id().dimension();
        try {
            friends(r);
            ServerLevel moon = RuntimePlanets.make(server, recipe);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.BRING, "animal|minecraft:cow|" + id + "|", 1, 20, 6));
            Cow hurt = r.spawn(EntityType.COW, 3, 2, 3);
            hurt.setHealth(2);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, hurt), "A hurt cow is lifted aboard");
            helper.assertTrue(!Empires.act(r.p, place(server), "job", "0", false), "Not done while it is aboard");
            r.flyTo(moon, over(moon, 40, 40, 6));
            r.press(r.p, ShipPart.LIFT_BEAM, true);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 0, "A cow set down hurt doesn't count");
            Cow cow = EntityType.COW.create(moon);
            cow.moveTo(r.ship.getX(), r.ship.getY() - 3, r.ship.getZ());
            moon.addFreshEntity(cow);
            helper.assertTrue(Specimens.forTestsTake(r.p, r.ship, cow), "A well one is lifted aboard");
            r.press(r.p, ShipPart.LIFT_BEAM, true);
            var open = Jobs.forTestsOpen(server, r.town.id(), EMPIRE);
            helper.assertTrue(open.get(0).done() == 1, "Set down on the planet named: " + open);
            int money = Money.balance(r.p);
            int pay = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).pay(); // as the empire offers it: a stingy one pays less
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(Money.balance(r.p) == money + pay, "Paid");
            moon.getEntitiesOfClass(Cow.class, r.ship.getBoundingBox().inflate(64)).forEach(Cow::discard);
            helper.succeed();
        } finally {
            RuntimePlanets.drop(server, recipe.id());
            forget(r);
        }
    }

    /** Fetch a plant or a spice: drop it by hand on the planet named; what isn't needed comes back. */
    @GameTest(template = "floor", batch = "space_job_fetch_drop", timeoutTicks = 100, skyAccess = true)
    public static void fetchJobsForAPlantOrSpiceAreDoneByDroppingItThere(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-drop" + helper.getLevel().getGameTime(), 0), 79);
        String id = recipe.id().dimension();
        try {
            friends(r);
            ServerLevel moon = RuntimePlanets.make(server, recipe);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.BRING, "plant|minecraft:oak_sapling|" + id + "|", 4, 18, 5));
            r.p.drop(new ItemStack(Items.OAK_SAPLING, 6), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 0, "Not dropped on the planet named");
            r.flyTo(moon, over(moon, 40, 40, 6));
            r.p.getInventory().clearContent();
            r.p.drop(new ItemStack(Items.OAK_SAPLING, 6), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 4, "Dropped there, four are taken");
            helper.assertTrue(r.p.getInventory().countItem(Items.OAK_SAPLING) == 2, "The rest come back: " + r.p.getInventory().countItem(Items.OAK_SAPLING));
            int money = Money.balance(r.p);
            int pay = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).pay(); // as the empire offers it: a stingy one pays less
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false) && Money.balance(r.p) == money + pay, "Handed in and paid");

            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.BRING, "spice|moonsalt|" + id + "|primordia:hush", SpiceRules.LOT, 11, 5));
            r.p.drop(new ItemStack(Empires.item(Spice.MOONSALT), SpiceRules.LOT), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == SpiceRules.LOT, "A lot of spice dropped there does the job");
            helper.succeed();
        } finally {
            r.p.getInventory().clearContent();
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
            int pay = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).pay(); // as the empire offers it: a stingy one pays less
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(Money.balance(r.p) == money + pay, "Paid");
            helper.succeed();
        } finally {
            forget(r);
        }
    }

    /**
     * A passenger job: their envoy takes a free seat at their home star (never on a full ship), keeps it so nobody else can
     * sit there, goes home if the pilot leaves the ship, and is done when the ship reaches the job's star.
     */
    @GameTest(template = "floor", batch = "space_job_ferry", timeoutTicks = 100, skyAccess = true)
    public static void anEnvoyRidesInAFreeSeatToItsStar(GameTestHelper helper) {
        dev.primordia.core.voyage.ship.ShipLayout roomy = java.util.Arrays.stream(dev.primordia.core.voyage.Hull.values()).map(dev.primordia.core.voyage.ship.ShipLayout::starter)
                .filter(l -> dev.primordia.core.voyage.ship.ShipStats.of(l).seats() >= 2).findFirst().orElseThrow();
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, roomy);
        MinecraftServer server = r.p.server;
        int home = EmpireRealms.realms(server).get(EMPIRE).home(), to = Galaxies.galaxy(server).role(Star.Role.NEAR).address();
        var others = new java.util.ArrayList<net.minecraft.server.level.ServerPlayer>();
        try {
            friends(r);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.FERRY, String.valueOf(to), 1, 16, 5));
            Ferries.forTestsSecond(r.p);
            helper.assertTrue(!Ferries.forTestsCarrying(r.p), "Nobody boards away from their home star");
            Galaxies.forTestsOrbit(r.p, home);
            int free = r.ship.stats().seats() - r.ship.getPassengers().size();
            for (int i = 0; i < free; i++) {
                var o = TestPlayers.mock(helper);
                others.add(o);
                helper.assertTrue(o.startRiding(r.ship, false), "A friend takes a seat");
            }
            Ferries.forTestsSecond(r.p);
            helper.assertTrue(!Ferries.forTestsCarrying(r.p), "A full ship has no seat for the envoy");
            others.forEach(net.minecraft.world.entity.Entity::stopRiding);
            Ferries.forTestsSecond(r.p);
            helper.assertTrue(Ferries.forTestsCarrying(r.p) && r.ship.guests() == 1, "With a seat free, the envoy boards");
            if (free == 1) helper.assertTrue(!others.get(0).startRiding(r.ship, false), "And nobody else can take that seat");

            r.p.stopRiding();
            Ferries.forTestsSecond(r.p);
            helper.assertTrue(!Ferries.forTestsCarrying(r.p) && r.ship.guests() == 0, "The pilot leaves the ship, and the envoy goes home");
            helper.assertTrue(r.p.startRiding(r.ship, true), "Back at the helm");
            Ferries.forTestsSecond(r.p);
            helper.assertTrue(Ferries.forTestsCarrying(r.p), "And it boards again");

            Galaxies.forTestsOrbit(r.p, to);
            Ferries.forTestsSecond(r.p);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1 && r.ship.guests() == 0 && !Ferries.forTestsCarrying(r.p), "At its star the envoy steps off and the job is done");
            int money = Money.balance(r.p);
            int pay = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).pay();
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(Money.balance(r.p) == money + pay, "Paid");
            helper.succeed();
        } finally {
            Ferries.forTestsForget(r.p);
            others.forEach(net.minecraft.world.entity.Entity::discard);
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
            helper.assertTrue(Empires.relation(server, r.town.id(), EMPIRE).meter() < meter, "Standing lost: they remember a job failed");
            var job = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0);
            helper.assertTrue(job.kind() == EmpireJob.Kind.ESCORT && job.done() == 0 && job.base() == WorldClock.day(server) + 1, "The job stays, for tomorrow: " + job);
            Escorts.forTestsSecond(r.p);
            helper.assertTrue(Escorts.forTestsShip(r.p) == null, "No other ship today");
            helper.succeed();
        } finally {
            forget(r);
        }
    }


    // ---- J2: jobs that fail, six more kinds, chains -----------------------------------------------------------

    private static boolean remembers(ShipToolsGameTests.Rig r, String empire, String kind) {
        return dev.primordia.neoforge.voyage.Standing.forTestsMemories(r.p.server, r.town.id(), empire).values().stream().anyMatch(m -> m.kind().equals(kind));
    }

    private static int open(MinecraftServer server, ShipToolsGameTests.Rig r, EmpireJob.Kind kind) {
        return (int) Jobs.forTestsOpen(server, r.town.id(), EMPIRE).stream().filter(j -> j.kind() == kind).count();
    }

    /** Whether this very job is still open: another of its kind may be offered in its place. */
    private static boolean still(MinecraftServer server, ShipToolsGameTests.Rig r, EmpireJob job) {
        return Jobs.forTestsOpen(server, r.town.id(), EMPIRE).stream().anyMatch(job::same);
    }

    /** A test moon for one test, with the pilot flown there. */
    private static String toMoon(GameTestHelper helper, ShipToolsGameTests.Rig r, String name, List<PlanetRecipe> made) {
        PlanetRecipe recipe = TestPlanets.moon(new PlanetId("gametest-" + name + helper.getLevel().getGameTime(), 0), 79);
        made.add(recipe);
        ServerLevel moon = RuntimePlanets.make(r.p.server, recipe);
        for (int x = 0; x <= 5; x++) for (int z = 0; z <= 5; z++) moon.setChunkForced(x, z, true); // room for raiders round the pilot
        r.flyTo(moon, over(moon, 40, 40, 6));
        return recipe.id().dimension();
    }

    /**
     * A deadline counts only days someone of the town was online: a Round's six days run out over six days played,
     * however many pass with nobody on, and then it fails and the empire minds.
     */
    @GameTest(template = "floor", batch = "space_job_deadline", timeoutTicks = 100)
    public static void aDeadlineCountsOnlyDaysPlayedAndThenTheJobFails(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        try {
            friends(r);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(new EmpireJob(EmpireJob.Kind.ROUND, "moonsalt|a|b|c", 3, 2_400, 6).offered()));
            helper.assertTrue(Jobs.forTestsRows(r.p, r.town.id(), EMPIRE).getCompound(0).getInt("Left") == 6, "The board shows six days left");
            for (int i = 0; i < 4; i++) dev.primordia.neoforge.voyage.JobDeeds.forTestsDawn(server, java.util.Set.of());
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).left() == 6, "Days nobody played don't count");
            for (int i = 0; i < 5; i++) dev.primordia.neoforge.voyage.JobDeeds.forTestsDawn(server, java.util.Set.of(r.town.id()));
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).lastDay(), "Five days played: the last day");
            int before = dev.primordia.neoforge.voyage.Standing.forTestsTotal(server, r.town.id(), EMPIRE);
            dev.primordia.neoforge.voyage.JobDeeds.forTestsDawn(server, java.util.Set.of(r.town.id()));
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).stream().noneMatch(j -> j.target().equals("moonsalt|a|b|c")), "The sixth: it fails");
            helper.assertTrue(remembers(r, EMPIRE, dev.primordia.core.voyage.EmpireDeeds.JOB_FAILED)
                    && dev.primordia.neoforge.voyage.Standing.forTestsTotal(server, r.town.id(), EMPIRE) < before, "And they mind");
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).stream().noneMatch(j -> j.kind() == EmpireJob.Kind.SURVEY && j.left() >= 0),
                    "A survey offered in its place has no deadline");
            helper.succeed();
        } finally {
            forget(r);
        }
    }

    /** Dropping a job at the hail fails it, and the speaker answers in kind; your own town's jobs can't be dropped. */
    @GameTest(template = "floor", batch = "space_job_drop", timeoutTicks = 100)
    public static void droppingAJobFailsIt(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        try {
            friends(r);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.BALANCE, "primordia:nowhere", 3, 30, 6));
            helper.assertTrue(Empires.act(r.p, place(server), "drop", "0", false), "Dropped");
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).stream().noneMatch(j -> j.target().equals("primordia:nowhere")) && remembers(r, EMPIRE, dev.primordia.core.voyage.EmpireDeeds.JOB_FAILED), "It failed, and they remember");
            helper.assertTrue(dev.primordia.core.voyage.talk.TalkRules.reply("drop", true, -2, false, false) == dev.primordia.core.voyage.talk.Say.JOB_FAILED, "The speaker minds");
            Jobs.forTestsPut(server, r.town.id(), Jobs.TOWN, new EmpireJob(EmpireJob.Kind.SURVEY, "x", 1, 10, 0));
            helper.assertTrue(!dev.primordia.neoforge.voyage.JobDeeds.forTestsDrop(r.p, r.town.id(), Jobs.TOWN, 0), "Your town's own can't be dropped");
            helper.succeed();
        } finally {
            forget(r);
        }
    }

    /** Defend: the raiders come on its last day to someone of the town on that planet; beaten, it is done and paid. Missed, it fails. */
    @GameTest(template = "floor", batch = "space_job_defend", timeoutTicks = 100, skyAccess = true)
    public static void defendJobRaidersComeOnTheDayAndAreBeaten(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        List<PlanetRecipe> made = new java.util.ArrayList<>();
        String raider = Empires.core().orElseThrow().getKey();
        try {
            friends(r);
            String moon = toMoon(helper, r, "defend", made);
            EmpireJob job = new EmpireJob(EmpireJob.Kind.DEFEND, moon + "|" + raider, 1, 30, 7).offered();
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(job));
            String key = dev.primordia.neoforge.voyage.JobDeeds.forTestsKey(EMPIRE, job);
            dev.primordia.neoforge.voyage.JobDeeds.forTestsRaids(r.p);
            helper.assertTrue(Empires.forTestsJobParty(key).isEmpty(), "Nobody comes before the day");
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(job.withLeft(1)));
            dev.primordia.neoforge.voyage.JobDeeds.forTestsRaids(r.p);
            var party = Empires.forTestsJobParty(key).orElse(null);
            helper.assertTrue(party != null && !Empires.forTestsMembers(party).isEmpty(), "On the day, the raiders come");
            Empires.forTestsMembers(party).forEach(CreatureEntity::discard);
            Empires.forTestsStep(server);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1, "Beaten: done");
            int money = Money.balance(r.p), pay = Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).pay();
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false) && Money.balance(r.p) == money + pay, "Handed in and paid");

            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(job.withLeft(1)));
            dev.primordia.neoforge.voyage.JobDeeds.forTestsDawn(server, java.util.Set.of(r.town.id()));
            helper.assertTrue(!still(server, r, job) && remembers(r, EMPIRE, dev.primordia.core.voyage.EmpireDeeds.JOB_FAILED), "The day missed: it fails");
            helper.succeed();
        } finally {
            made.forEach(m -> RuntimePlanets.drop(server, m.id()));
            forget(r);
        }
    }

    /** Strike: the victim's garrison turns out at its post; beaten, the giver is glad and the victim is not. */
    @GameTest(template = "floor", batch = "space_job_strike", timeoutTicks = 100, skyAccess = true)
    public static void strikeJobGarrisonBeatenPleasesTheGiver(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        List<PlanetRecipe> made = new java.util.ArrayList<>();
        String victim = Empires.core().orElseThrow().getKey();
        try {
            friends(r);
            String moon = toMoon(helper, r, "strike", made);
            EmpireJob job = new EmpireJob(EmpireJob.Kind.STRIKE, moon + "|" + victim, 1, 30, 7);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(job));
            String key = dev.primordia.neoforge.voyage.JobDeeds.forTestsKey(EMPIRE, job);
            dev.primordia.neoforge.voyage.JobDeeds.forTestsRaids(r.p);
            var party = Empires.forTestsJobParty(key).orElse(null);
            helper.assertTrue(party != null && !Empires.forTestsMembers(party).isEmpty(), "The garrison turns out");
            // A stranger standing by: the garrison is the job town's fight only, both ways.
            net.minecraft.server.level.ServerPlayer stranger = dev.primordia.neoforge.test.TestPlayers.mock(helper);
            stranger.teleportTo(r.p.serverLevel(), r.p.getX() + 3, r.p.getY(), r.p.getZ(), 0, 0);
            CreatureEntity guard = Empires.forTestsMembers(party).get(0);
            float had = stranger.getHealth(), guardHad = guard.getHealth();
            stranger.hurt(stranger.damageSources().mobAttack(guard), 4);
            guard.hurt(guard.damageSources().playerAttack(stranger), 4);
            helper.assertTrue(stranger.getHealth() == had && guard.getHealth() == guardHad, "It neither hurts nor is hurt by another town's people");
            guard.hurt(guard.damageSources().playerAttack(r.p), 1);
            helper.assertTrue(guard.getHealth() < guardHad, "The job's town fights it");
            java.util.Set<String> victimBefore = new java.util.HashSet<>();
            dev.primordia.neoforge.voyage.Standing.forTestsMemories(server, r.town.id(), victim).values().forEach(m -> victimBefore.add(m.kind()));
            Empires.forTestsMembers(party).forEach(CreatureEntity::discard);
            Empires.forTestsStep(server);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1, "Beaten: done");
            helper.assertTrue(remembers(r, EMPIRE, dev.primordia.core.voyage.EmpireDeeds.SHARED_ENEMY), "The giver remembers a shared enemy");
            helper.assertTrue(remembers(r, victim, dev.primordia.core.voyage.EmpireDeeds.BUILDING_BROKEN), "The victim remembers what was broken");
            java.util.Set<String> now = new java.util.HashSet<>();
            dev.primordia.neoforge.voyage.Standing.forTestsMemories(server, r.town.id(), victim).values().forEach(m -> now.add(m.kind()));
            now.removeAll(victimBefore);
            helper.assertTrue(now.equals(java.util.Set.of(dev.primordia.core.voyage.EmpireDeeds.BUILDING_BROKEN)), "Only that line moves the victim: " + now);
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(job));
            helper.assertTrue(Empires.act(r.p, place(server), "drop", "0", false) && !still(server, r, job), "Dropped, it fails");
            helper.succeed();
        } finally {
            made.forEach(m -> RuntimePlanets.drop(server, m.id()));
            forget(r);
        }
    }

    /** Balance: a grazer and a hunter set down there and a plant dropped there mend the food web. */
    @GameTest(template = "floor", batch = "space_job_balance", timeoutTicks = 100, skyAccess = true)
    public static void balanceJobNeedsAGrazerAHunterAndAPlant(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        List<PlanetRecipe> made = new java.util.ArrayList<>();
        try {
            friends(r);
            String moon = toMoon(helper, r, "balance", made);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.BALANCE, moon, 3, 30, 6));
            ServerLevel level = r.p.serverLevel();
            // Another town's colony there: its food web is theirs, and nothing counts.
            Outpost theirs = Outpost.found(java.util.UUID.randomUUID(), moon, moon, 400, 100, 0, WorldClock.day(server));
            Voyage.Data.get(server).putOutpost(theirs);
            dev.primordia.neoforge.voyage.JobDeeds.forTestsReleased(r.p, EntityType.COW.create(level), moon);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 0, "Not on a planet another town has a colony on");
            helper.assertTrue(dev.primordia.neoforge.voyage.JobDeeds.forTestsOffer(server, r.town.id(), EMPIRE).stream()
                    .noneMatch(j -> dev.primordia.neoforge.voyage.JobDeeds.forTestsPlanet(j).equals(moon)), "Nor offered there");
            Voyage.Data.get(server).forTestsRemoveOutpost(theirs.town(), moon);
            Cow cow = EntityType.COW.create(level);
            dev.primordia.neoforge.voyage.JobDeeds.forTestsReleased(r.p, cow, moon);
            dev.primordia.neoforge.voyage.JobDeeds.forTestsReleased(r.p, EntityType.COW.create(level), moon);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1, "A grazer counts once");
            dev.primordia.neoforge.voyage.JobDeeds.forTestsReleased(r.p, EntityType.WOLF.create(level), moon);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 2, "Then a hunter");
            r.p.getInventory().clearContent();
            r.p.drop(new ItemStack(Items.DANDELION, 3), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 3, "And a plant dropped there");
            helper.assertTrue(r.p.getInventory().countItem(Items.DANDELION) == 2, "Only one plant is taken");
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.succeed();
        } finally {
            r.p.getInventory().clearContent();
            made.forEach(m -> RuntimePlanets.drop(server, m.id()));
            forget(r);
        }
    }

    /** Cull: bring down that species there, but end it and the empire remembers; a Warden fails the job for it. */
    @GameTest(template = "floor", batch = "space_job_cull", timeoutTicks = 200, skyAccess = true)
    public static void cullJobCountsKillsButNeverTheLast(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        friends(r);
        onPlanet(helper, r, "cull", (level, planet) -> {
            var body = dev.primordia.neoforge.voyage.PlanetLife.species(level, dev.primordia.neoforge.voyage.Planets.get(planet).orElseThrow()).get(0);
            String species = body.id().toString();
            EmpireJob cull = new EmpireJob(EmpireJob.Kind.CULL, planet + "|" + species, 3, 26, 6);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, cull);
            List<CreatureEntity> herd = new java.util.ArrayList<>();
            for (int i = 0; i < 6; i++) {
                CreatureEntity c = Primordia.CREATURE.get().create(level);
                c.setGenome(body);
                BlockPos at = over(level, 36 + i, 44, 0);
                c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
                level.addFreshEntity(c);
                herd.add(c);
            }
            for (int i = 0; i < 3; i++) shoot(r, herd.get(i));
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 3, "Three brought down: done");
            shoot(r, herd.get(3));
            shoot(r, herd.get(4));
            helper.assertTrue(!remembers(r, EMPIRE, dev.primordia.core.voyage.EmpireDeeds.SPECIES_ENDED), "A couple more are spared the blame");
            shoot(r, herd.get(5));
            helper.assertTrue(remembers(r, EMPIRE, dev.primordia.core.voyage.EmpireDeeds.SPECIES_ENDED), "Past that, the species counts as ended there");
            boolean warden = Empires.get(EMPIRE).map(Empire::trait).filter("warden"::equals).isPresent();
            helper.assertTrue(warden ? !still(server, r, cull) : still(server, r, cull), warden ? "A Warden fails the job for it" : "Others still take it");
            helper.succeed();
        });
    }

    /** Cheer: do what the post's people ask there; a lot of the spice it asks for is taken where it is dropped. */
    @GameTest(template = "floor", batch = "space_job_cheer", timeoutTicks = 100, skyAccess = true)
    public static void cheerJobIsDoneByWhatThePeopleAsk(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        List<PlanetRecipe> made = new java.util.ArrayList<>();
        try {
            friends(r);
            String moon = toMoon(helper, r, "cheer", made);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, new EmpireJob(EmpireJob.Kind.CHEER, moon + "|flowers", 2, 22, 7));
            dev.primordia.neoforge.voyage.JobDeeds.forTestsCheered(r.p, "music");
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 0, "Not what they asked");
            dev.primordia.neoforge.voyage.JobDeeds.forTestsCheered(r.p, "flowers");
            dev.primordia.neoforge.voyage.JobDeeds.forTestsCheered(r.p, "flowers");
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 2, "Flowers planted there");
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");

            EmpireJob spice = new EmpireJob(EmpireJob.Kind.CHEER, moon + "|spice", 1, 22, 7);
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, spice);
            Spice wants = dev.primordia.neoforge.voyage.JobDeeds.forTestsCheerSpice(server, spice);
            r.p.getInventory().clearContent();
            r.p.drop(new ItemStack(Empires.item(wants), SpiceRules.LOT), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1, "A lot of " + wants.id + " dropped there");
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, spice);
            helper.assertTrue(Empires.act(r.p, place(server), "drop", "0", false) && !still(server, r, spice), "Dropped, it fails");
            helper.succeed();
        } finally {
            r.p.getInventory().clearContent();
            made.forEach(m -> RuntimePlanets.drop(server, m.id()));
            forget(r);
        }
    }

    /** Round: spice to each stop in order, each but the last paying a part at once, the last paying the rest at hand-in. */
    @GameTest(template = "floor", batch = "space_job_round", timeoutTicks = 100, skyAccess = true)
    public static void roundJobPaysAtEachStopInOrder(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        List<PlanetRecipe> made = new java.util.ArrayList<>();
        try {
            friends(r);
            String moon = toMoon(helper, r, "round", made);
            EmpireJob job = new EmpireJob(EmpireJob.Kind.ROUND, "moonsalt|" + moon + "|primordia:elsewhere|" + moon, 3, 2_400, 6).offered();
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(job));
            r.p.getInventory().clearContent();
            int money = Money.balance(r.p);
            r.p.drop(new ItemStack(Empires.item(Spice.MOONSALT), SpiceRules.LOT), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1 && Money.balance(r.p) == money + 600, "The first stop, paid a quarter: " + (Money.balance(r.p) - money));
            r.p.drop(new ItemStack(Empires.item(Spice.MOONSALT), SpiceRules.LOT), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 1, "The second stop is elsewhere: in order");
            Jobs.forTestsPut(server, r.town.id(), EMPIRE, List.of(new EmpireJob(job.kind(), job.target(), 3, 0, 2, 2_400, 6, "")));
            money = Money.balance(r.p);
            r.p.getInventory().clearContent();
            r.p.drop(new ItemStack(Empires.item(Spice.MOONSALT), SpiceRules.LOT), false);
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), EMPIRE).get(0).done() == 3 && Money.balance(r.p) == money, "The last stop pays nothing yet");
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false) && Money.balance(r.p) == money + 2_400 - 2 * 600, "The rest at hand-in");
            helper.succeed();
        } finally {
            r.p.getInventory().clearContent();
            made.forEach(m -> RuntimePlanets.drop(server, m.id()));
            forget(r);
        }
    }

    /** A chain is offered one step at a time by an empire of its temperament; a failed step ends it for ten days. */
    @GameTest(template = "floor", batch = "space_job_chain", timeoutTicks = 100)
    public static void aChainIsOfferedInOrderAndEndsOnAFailedStep(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        String giver = EmpireRealms.realms(server).keySet().stream().filter(id -> Empires.get(id).map(e -> !e.core() && e.trait().equals("trader")).orElse(false))
                .sorted().findFirst().orElse(null);
        try {
            helper.assertTrue(giver != null, "A Trader empire");
            // One with a headquarters gives them only there (HeadquartersGameTests).
            dev.primordia.neoforge.voyage.headquarters.Stations.forTestsNone(server, giver, true);
            Relations.restore(server, Side.town(r.town.id()), Empire.side(giver), new Relation(20, Stance.NEUTRAL, 0, 0, 0));
            Jobs.forTestsPut(server, r.town.id(), giver, List.of());
            EmpireJob step = Jobs.forTestsOpen(server, r.town.id(), giver).stream().filter(j -> !j.chain().isEmpty()).findFirst().orElse(null);
            helper.assertTrue(step != null && step.chain().equals("primordia:trader_long_road#0") && step.kind() == EmpireJob.Kind.DELIVER && step.left() == 6,
                    "The first step, with its deadline: " + step);
            helper.assertTrue(step.text().startsWith("A buyer is waiting"), "In the chain's words");
            int i = Jobs.forTestsOpen(server, r.town.id(), giver).indexOf(step);
            TestCargo.load(r.p, Empires.item(Spice.byId(step.target()).orElseThrow()), step.need()); // a delivery is counted in the ship's hold
            String at = EmpireLand.STAR + EmpireRealms.realms(server).get(giver).home();
            helper.assertTrue(Empires.act(r.p, at, "job", String.valueOf(i), false), "Handed in");
            helper.assertTrue(dev.primordia.neoforge.voyage.JobDeeds.forTestsChains(server, r.town.id(), giver).get("primordia:trader_long_road").step() == 1, "On to the second step");
            EmpireJob second = new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 1, 10, 5).withChain("primordia:trader_long_road#1", "x");
            Jobs.forTestsPut(server, r.town.id(), giver, List.of(second));
            helper.assertTrue(Empires.act(r.p, at, "drop", "0", false), "The second step dropped");
            var st = dev.primordia.neoforge.voyage.JobDeeds.forTestsChains(server, r.town.id(), giver).get("primordia:trader_long_road");
            helper.assertTrue(st.step() == 0 && st.failed() == WorldClock.day(server), "The chain ends, back to the start");
            helper.assertTrue(Jobs.forTestsOpen(server, r.town.id(), giver).stream().allMatch(j -> j.chain().isEmpty()), "And is not offered again for now");
            helper.succeed();
        } finally {
            if (giver != null) dev.primordia.neoforge.voyage.headquarters.Stations.forTestsNone(server, giver, false);
            r.p.getInventory().clearContent();
            if (giver != null) EmpireRealms.forTestsForget(server, r.town.id(), r.p.getUUID(), giver);
            forget(r);
        }
    }

    /** Spore's change of archetype: a strong ally offers a lesson, and whoever hands it in is of its ways. */
    @GameTest(template = "floor", batch = "space_job_chain", timeoutTicks = 100)
    public static void aStrongAllyTeachesItsWays(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        String giver = EmpireRealms.realms(server).keySet().stream().filter(id -> Empires.get(id).map(e -> !e.core() && e.trait().equals("trader")).orElse(false))
                .sorted().findFirst().orElse(null);
        var land = EmpireRealms.forTestsLand(server);
        List<Integer> lent = new java.util.ArrayList<>();
        try {
            helper.assertTrue(giver != null, "A Trader empire");
            dev.primordia.neoforge.voyage.Deeds.forTestsSettle(r.p, java.util.Collections.nCopies(4, dev.primordia.core.lineage.Path.PEACEFUL));
            Relations.restore(server, Side.town(r.town.id()), Empire.side(giver), new Relation(80, Stance.NEUTRAL, 0, 0, 0));
            for (var s : dev.primordia.neoforge.voyage.Galaxies.galaxy(server).stars())
                if (lent.size() < 7 && s.role() == dev.primordia.core.galaxy.Star.Role.NONE && !land.containsKey(s.address())) {
                    land.put(s.address(), giver);
                    lent.add(s.address());
                }
            helper.assertTrue(lesson(server, r, giver) == null, "Not from a stranger");
            Relations.restore(server, Side.town(r.town.id()), Empire.side(giver), new Relation(80, Stance.ALLIED, 0, 0, 0));
            EmpireJob j = lesson(server, r, giver);
            helper.assertTrue(j != null && j.chain().equals("ways:merchant#0") && (j.kind() == EmpireJob.Kind.ROUND || j.kind() == EmpireJob.Kind.DELIVER), "An ally offers a lesson: " + j);
            EmpireJob give = new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 1, 10, 5).withChain(j.chain(), "");
            Jobs.forTestsPut(server, r.town.id(), giver, List.of(give));
            helper.assertTrue(Jobs.forTestsRows(r.p, r.town.id(), giver).getCompound(0).getString("Ways").equals("merchant"), "It says what it teaches");
            TestCargo.load(r.p, Empires.item(Spice.byId("moonsalt").orElseThrow()), 1);
            helper.assertTrue(Empires.act(r.p, EmpireLand.STAR + EmpireRealms.realms(server).get(giver).home(), "job", "0", false), "Handed in");
            helper.assertTrue(dev.primordia.neoforge.voyage.Deeds.philosophy(r.p).orElseThrow() == dev.primordia.core.voyage.Philosophy.MERCHANT, "And they are a Merchant now");
            helper.assertTrue(lesson(server, r, giver) == null, "Nobody is left to teach");
            helper.succeed();
        } finally {
            lent.forEach(land::remove);
            r.p.getInventory().clearContent();
            if (giver != null) EmpireRealms.forTestsForget(server, r.town.id(), r.p.getUUID(), giver);
            forget(r);
        }
    }

    /** The lesson an empire offers within forty fresh boards, or null. */
    private static EmpireJob lesson(MinecraftServer server, ShipToolsGameTests.Rig r, String giver) {
        for (int i = 0; i < 40; i++) {
            Jobs.forTestsPut(server, r.town.id(), giver, List.of());
            for (EmpireJob j : Jobs.forTestsOpen(server, r.town.id(), giver)) if (j.chain().startsWith("ways:")) return j;
        }
        return null;
    }

    /** The four goals follow what the town has, are told once, never go back, and shape what is asked of it. */
    @GameTest(template = "floor", batch = "space_goals", timeoutTicks = 100)
    public static void aTownsGoalsMoveOnAndNeverBack(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        java.util.UUID town = r.town.id();
        String world = "primordia:scald";
        java.util.function.Supplier<String> goal = () -> Voyage.stageGoal(r.p).orElseThrow().text();
        try {
            SpaceGoals.forTestsForget(server, town);
            helper.assertTrue(SpaceGoals.beat(server, town) == Beats.Beat.COLONY && goal.get().startsWith("Goal 1 of 5"), "Begins at the first: " + goal.get());
            SpaceGoals.forTestsLook(server, town);

            // A load handed over for pay is the first sale.
            friends(r);
            Jobs.forTestsPut(server, town, EMPIRE, List.of(new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 1, 10, 5)));
            TestCargo.load(r.p, Empires.item(Spice.byId("moonsalt").orElseThrow()), 1);
            helper.assertTrue(Empires.act(r.p, place(server), "job", "0", false), "Handed in");
            helper.assertTrue(goal.get().startsWith("Goal 2 of 5"), "On to the second: " + goal.get());

            // A colony on a Barren world: raising it is asked, once, and marked as a help.
            Climates.forTestsLevel(server, world, 0);
            Voyage.Data.get(server).putOutpost(Outpost.found(town, world, world, 0, 64, 0, 1));
            Jobs.forTestsPut(server, town, Jobs.TOWN, List.of());
            Jobs.forTestsPut(server, town, EMPIRE, List.of());
            Relations.restore(server, Side.town(town), Empire.side(EMPIRE), new Relation(60, Stance.NEUTRAL, 0, 0, 0));
            var mine = Jobs.forTestsOpen(server, town, Jobs.TOWN);
            EmpireJob raise = mine.stream().filter(EmpireJob::raisesOwn).findFirst().orElse(null);
            helper.assertTrue(mine.size() == EmpireJob.OPEN && raise != null && raise.target().equals(world) && raise.base() == 2, "One of three helps: raise the colony's world to Settled: " + mine);
            helper.assertTrue(Jobs.forTestsRows(r.p, town, Jobs.TOWN).getCompound(mine.indexOf(raise)).getBoolean("Helps"), "And its card says so");
            helper.assertTrue(Jobs.forTestsOpen(server, town, EMPIRE).stream().noneMatch(EmpireJob::raisesOwn), "One giver at a time asks it");

            Climates.forTestsLevel(server, world, 2);
            helper.assertTrue(Jobs.forTestsProgress(r.p, town, Jobs.TOWN).get(mine.indexOf(raise)) == 2, "Settled: the job is done");
            helper.assertTrue(goal.get().startsWith("Goal 3 of 5"), "A friend and a Settled world: " + goal.get());
            helper.assertTrue(SpaceGoals.stars(server, town).size() == 1, "One star by its colony");
            SpaceGoals.forTestsLook(server, town);

            // Lose the friend and the colony: still the third goal.
            Voyage.Data.get(server).forTestsRemoveOutpost(town, world);
            Relations.restore(server, Side.town(town), Empire.side(EMPIRE), new Relation(-60, Stance.WAR, 0, 0, 0));
            helper.assertTrue(goal.get().startsWith("Goal 3 of 5") && SpaceGoals.stars(server, town).isEmpty(), "Never back: " + goal.get());
            helper.assertTrue(Jobs.forTestsOpen(server, town, Jobs.TOWN).stream().anyMatch(j -> SpaceGoals.forTestsHelps(server, town, Jobs.TOWN, j)), "And one of three helps with stars: " + Jobs.forTestsOpen(server, town, Jobs.TOWN));

            // A ship's errand takes a free place on the same board, but not the one kept for the goal, and goes with no hard feelings.
            Relations.restore(server, Side.town(town), Empire.side(EMPIRE), new Relation(20, Stance.NEUTRAL, 0, 0, 0));
            EmpireJob salt = new EmpireJob(EmpireJob.Kind.DELIVER, "moonsalt", 4, 100, 5), glow = new EmpireJob(EmpireJob.Kind.DELIVER, "glowmace", 4, 100, 5),
                    pepper = new EmpireJob(EmpireJob.Kind.DELIVER, "emberpepper", 4, 100, 5);
            Jobs.forTestsPut(server, town, EMPIRE, List.of(glow));
            helper.assertTrue(Jobs.offer(server, town, EMPIRE, salt, "Our last freighter never landed."), "A free place is taken");
            helper.assertTrue(!Jobs.offer(server, town, EMPIRE, salt, "Again") && !Jobs.offer(server, town, EMPIRE, pepper, "More"), "Not twice, and not the place kept for the goal");
            var board = Jobs.forTestsOpen(server, town, EMPIRE);
            helper.assertTrue(board.size() == EmpireJob.OPEN && board.get(1).text().equals("Our last freighter never landed.") && SpaceGoals.forTestsHelps(server, town, EMPIRE, board.get(2)), "It says why, and the last helps: " + board);
            helper.assertTrue(!Jobs.offer(server, town, EMPIRE, pepper, "Full"), "A full board refuses");
            helper.assertTrue(Jobs.over(server, town, EMPIRE, salt) && Empires.relation(server, town, EMPIRE).meter() == 20, "Over: it goes, and nobody minds");

            // An ally with an embassy counts for its home star.
            Relations.restore(server, Side.town(town), Empire.side(EMPIRE), new Relation(80, Stance.ALLIED, 0, 0, 0));
            helper.assertTrue(SpaceGoals.stars(server, town).isEmpty(), "Not without an embassy");
            EmpireRealms.forTestsEmbassy(server, town, EMPIRE);
            helper.assertTrue(SpaceGoals.stars(server, town).equals(java.util.Set.of(EmpireRealms.realms(server).get(EMPIRE).home())), "Its home star, and no other");
            helper.succeed();
        } finally {
            Voyage.Data.get(server).forTestsRemoveOutpost(town, world);
            Climates.forTestsForget(server, world);
            SpaceGoals.forTestsForget(server, town);
            forget(r);
        }
    }

    /** The world side of the pictures of the first steps in space: somebody buys a spice, the ship gets there with a load, and its sale moves the goal on. */
    @GameTest(template = "floor", batch = "space_pictures", timeoutTicks = 60000, skyAccess = true)
    public static void thePicturesOfSpaceFindTheirBuyer(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        MinecraftServer server = r.p.server;
        ServerLevel deep = dev.primordia.neoforge.voyage.space.Deep.level(server);
        List<net.minecraft.world.level.ChunkPos> held = new java.util.ArrayList<>();
        BlockPos[] at = {null};
        Runnable end = () -> {
            held.forEach(c -> deep.setChunkForced(c.x, c.z, false));
            SpaceGoals.forTestsForget(server, r.town.id());
            forget(r);
        };
        java.util.function.Function<Runnable, Runnable> step = part -> () -> {
            try {
                part.run();
            } catch (RuntimeException e) {
                end.run();
                throw e;
            }
        };
        FirstSpaceScene.Buyer[] b = {null};
        String[] before = {""};
        step.apply(() -> {
            FirstSpaceScene.board(r.p);
            helper.assertTrue(FirstSpaceScene.aboard(r.p) && !FirstSpaceScene.sold(r.p), "Aboard, with nothing sold yet");
            before[0] = FirstSpaceScene.goal(r.p);
            b[0] = FirstSpaceScene.buyer(r.p).orElse(null);
            helper.assertTrue(b[0] != null, "Somebody near buys a spice");
            // Where the ship comes out is loaded first: a mock player doesn't hold chunks the way a real one does, and nobody is seated in one that isn't there.
            var to = b[0].star();
            var from = dev.primordia.neoforge.voyage.space.Warps.here(r.p);
            double[] out = dev.primordia.neoforge.voyage.space.Deep.layout(server, to).arrival(from.x() - to.x(), from.y() - to.y());
            at[0] = BlockPos.containing(out[0], 0, out[2]);
            net.minecraft.world.level.ChunkPos.rangeClosed(new net.minecraft.world.level.ChunkPos(at[0]), 1).filter(c -> !deep.getForcedChunks().contains(c.toLong())).forEach(held::add);
            held.forEach(c -> deep.setChunkForced(c.x, c.z, true));
        }).run();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(deep.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at[0])) && deep.isPositionEntityTicking(at[0]), "Waiting for the place to load"))
                .thenExecute(step.apply(() -> FirstSpaceScene.carry(r.p, b[0])))
                .thenWaitUntil(() -> helper.assertTrue(FirstSpaceScene.at(r.p, b[0]), "Waiting to be seated at the star"))
                .thenExecute(step.apply(() -> {
                    helper.assertTrue(Empires.act(r.p, b[0].place(), "sell", b[0].spice().id, true), "Sold as the screen's button sells it");
                    helper.assertTrue(FirstSpaceScene.sold(r.p) && !FirstSpaceScene.goal(r.p).equals(before[0]), "And the goal moves on from " + before[0] + ": " + FirstSpaceScene.goal(r.p));
                }))
                .thenExecute(end)
                .thenSucceed();
    }
}

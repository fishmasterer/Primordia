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

    /** Kills a creature as a player's ship weapon does. */
    private static void shoot(ShipToolsGameTests.Rig r, CreatureEntity c) {
        c.hurt(r.p.damageSources().playerAttack(r.p), 10000);
    }

    /** A wild creature of one of a planet's species, set down near the pilot. */
    private static CreatureEntity wildOne(ServerLevel level, String planet, ShipToolsGameTests.Rig r, int i) {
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
}

package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.FirstFlights.State;
import dev.primordia.core.voyage.FirstFlights.Step;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Landings;
import dev.primordia.neoforge.voyage.StoryFlights;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A new pilot's first flights, over their town and out on two planets. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class StoryFlightGameTests {
    private StoryFlightGameTests() {}

    private static Step at(ShipToolsGameTests.Rig r) {
        return StoryFlights.forTestsState(r.p).flatMap(State::at).orElse(null);
    }

    private static void to(ShipToolsGameTests.Rig r, Vec3 at) {
        r.ship.moveTo(at.x, at.y, at.z, 0, 0);
        r.ship.positionRider(r.p);
    }

    /** Flight school: marks, a scan, a sick herd, each tool handed over; and no warp until the wreck or a friend's chart. */
    @GameTest(template = "floor", batch = "first_flights", timeoutTicks = 200, skyAccess = true)
    public static void aPilotGoesThroughFlightSchool(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        try {
            helper.assertTrue(!StoryFlights.forTestsGrounded(r.p), "Nobody without first flights is held back");
            StoryFlights.forTestsStart(r.p);
            r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            helper.assertTrue(at(r) == Step.MARKS && StoryFlights.forTestsGrounded(r.p), "They begin with the marks, and no drive");
            to(r, StoryFlights.forTestsMark(r.p, 3));
            StoryFlights.forTestsTick(r.p);
            helper.assertTrue(StoryFlights.forTestsState(r.p).orElseThrow().done() == 0, "In their order");
            for (int i = 0; i < 7; i++) {
                Vec3 m = StoryFlights.forTestsMark(r.p, i);
                r.level.getChunk(BlockPos.containing(m));
                to(r, StoryFlights.forTestsMark(r.p, i));
                StoryFlights.forTestsTick(r.p);
            }
            helper.assertTrue(at(r) == Step.SCAN && r.ship.design().belt().contains(ShipPart.SURVEY_SCANNER), "Then the scan, with its scanner: " + at(r) + " " + r.ship.design().belt());

            to(r, Vec3.atCenterOf(helper.absolutePos(new BlockPos(3, 6, 3))));
            StoryFlights.forTestsTick(r.p); // chooses the spot, and puts the animal out where it is loaded
            loaded(r);
            StoryFlights.forTestsTick(r.p);
            helper.assertTrue(StoryFlights.forTestsOut(r.p, Step.SCAN).size() == 1, "One animal shines: " + StoryFlights.forTestsOut(r.p, Step.SCAN).size());
            Entity goat = StoryFlights.forTestsOut(r.p, Step.SCAN).get(0);
            r.energy(300);
            r.press(r.p, ShipPart.SURVEY_SCANNER, false);
            helper.assertTrue(at(r) == Step.LIFT && r.ship.design().belt().contains(ShipPart.LIFT_BEAM) && goat.isAlive() && goat.getTags().isEmpty(), "Scanned from the ship: " + at(r));
            NeoForge.EVENT_BUS.post(new dev.primordia.api.event.SpecimenEvent.Released(goat, r.p, null, false));
            helper.assertTrue(at(r) == Step.SICK, "Set down in town: " + at(r));
            goat.discard();

            StoryFlights.forTestsTick(r.p);
            loaded(r);
            StoryFlights.forTestsTick(r.p);
            var herd = StoryFlights.forTestsOut(r.p, Step.SICK);
            helper.assertTrue(herd.size() == 5, "Five are sick: " + herd.size());
            StoryFlights.forTestsTick(r.p);
            helper.assertTrue(StoryFlights.forTestsOut(r.p, Step.SICK).size() == 5, "And no more come");
            int had = Money.balance(r.p);
            for (Entity e : herd) ((LivingEntity) e).hurt(r.level.damageSources().playerAttack(r.p), 1000);
            helper.assertTrue(at(r) == Step.WRECK && Money.balance(r.p) == had + Step.SICK.pay, "Flight school is done and paid: " + at(r));
            helper.assertTrue(StoryFlights.forTestsGrounded(r.p), "Still no drive");
            helper.assertTrue(Voyage.forTestsReload(r.p.server).forTestsFlight(r.p.getUUID()).equals(StoryFlights.forTestsState(r.p)), "It is saved");
        } finally {
            StoryFlights.forTestsForget(r.p);
            r.cleanUp();
        }
        helper.succeed();
    }

    /** The wreck gives what its message promises: the Far drive's parts, and the right to build it. */
    @GameTest(template = "floor", batch = "first_flights", timeoutTicks = 200, skyAccess = true)
    public static void theWreckGivesADriveForTheStars(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        try {
            StoryFlights.forTestsAt(r.p, Step.WRECK, -1);
            StoryFlights.forTestsDone(r.p);
            helper.assertTrue(at(r) == Step.RUINS && !StoryFlights.forTestsGrounded(r.p), "On to the ruins: " + at(r));
            helper.assertTrue(dev.primordia.core.voyage.ShipRules.available(ShipPart.FAR_DRIVE, Voyage.found(r.p)), "They may build a Far drive");
            ShipPart.FAR_DRIVE.cost.forEach((id, n) -> helper.assertTrue(r.p.getInventory().countItem(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .get(net.minecraft.resources.ResourceLocation.parse(id))) >= n, "And hold its parts: " + id));
        } finally {
            StoryFlights.forTestsForget(r.p);
            r.cleanUp();
        }
        helper.succeed();
    }

    /** Loads the ground round the town's pad, where a step puts things out. */
    private static void loaded(ShipToolsGameTests.Rig r) {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) r.level.getChunk((r.p.getBlockX() >> 4) + x, (r.p.getBlockZ() >> 4) + z);
    }

    /** At the star the wreck named: ruins, three drones for this pilot, and home; then a colony by its deed. */
    @GameTest(template = "floor", batch = "first_flights_out", timeoutTicks = 60000, skyAccess = true)
    public static void theRuinsWakeTheirDrones(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart());
        Star star = Galaxies.forTestsEmptyStar(r.p);
        var id = StarPlanets.id(star.address(), star.planets().get(0).index());
        var level = Landings.forTestsOpen(r.p.server, id).level();
        BlockPos high = new BlockPos(8, 250, 8);
        r.flyTo(level, high);
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) level.setChunkForced(x, z, true);
        Runnable end = () -> {
            StoryFlights.forTestsForget(r.p);
            r.cleanUp();
            for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) level.setChunkForced(x, z, false);
            RuntimePlanets.drop(r.p.server, id);
        };
        helper.startSequence().thenWaitUntil(() -> {
            for (int x = -6; x <= 6; x += 6) for (int z = -6; z <= 6; z += 6) helper.assertTrue(level.isPositionEntityTicking(new BlockPos(x * 16, 64, z * 16)), "Waiting for the planet to load");
        }).thenExecute(() -> {
            try {
                r.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                StoryFlights.forTestsAt(r.p, Step.RUINS, star.address() + 1);
                StoryFlights.forTestsTick(r.p);
                helper.assertTrue(StoryFlights.forTestsState(r.p).orElseThrow().place().isEmpty(), "Not at another star");
                StoryFlights.forTestsAt(r.p, Step.RUINS, star.address());
                StoryFlights.forTestsTick(r.p);
                String[] spot = StoryFlights.forTestsState(r.p).orElseThrow().place().split("\\|");
                helper.assertTrue(spot.length == 3, "The ruins have their spot");
                BlockPos at = new BlockPos(Integer.parseInt(spot[1]), 0, Integer.parseInt(spot[2]));
                StoryFlights.forTestsTick(r.p);
                helper.assertTrue(!StoryFlights.forTestsOut(r.p, Step.RUINS).isEmpty(), "They stand there");
                helper.assertTrue(!StoryFlights.forTestsScan(r.p), "Too far to scan");
                to(r, new Vec3(at.getX(), StoryFlights.forTestsOut(r.p, Step.RUINS).get(0).getY() + 20, at.getZ()));
                helper.assertTrue(StoryFlights.forTestsScan(r.p) && at(r) == Step.DRONES && StoryFlights.forTestsOut(r.p, Step.RUINS).isEmpty(), "Scanned: " + at(r));
                to(r, Vec3.atCenterOf(high)); // drones come 36 blocks off: from the ruins that may be past the ground held loaded
                StoryFlights.forTestsTick(r.p);
                var drones = StoryFlights.forTestsOut(r.p, Step.DRONES);
                helper.assertTrue(drones.size() == 3 && drones.stream().allMatch(d -> d instanceof Voids.CorsairEntity), "Three drones come: " + drones.size());
                for (Entity d : drones) ((LivingEntity) d).hurt(level.damageSources().playerAttack(r.p), 100000);
                helper.assertTrue(at(r) == Step.HOME, "Beaten: " + at(r) + " " + StoryFlights.forTestsState(r.p));
                StoryFlights.forTestsAt(r.p, Step.DRONES, star.address());
                StoryFlights.forTestsTick(r.p);
                helper.assertTrue(StoryFlights.forTestsOut(r.p, Step.DRONES).size() == 3, "They come");
                r.ship.setHealth(r.ship.getMaxHealth() * 0.3f);
                StoryFlights.forTestsTick(r.p);
                helper.assertTrue(StoryFlights.forTestsOut(r.p, Step.DRONES).isEmpty() && at(r) == Step.DRONES, "And break off from a ship nearly beaten");
                for (int i = 0; i < 90; i++) StoryFlights.forTestsTick(r.p);
                helper.assertTrue(at(r) == Step.HOME, "Whoever lasts is through: " + at(r));
                StoryFlights.forTestsAt(r.p, Step.COLONY, star.address());
                NeoForge.EVENT_BUS.post(new DeedEvent(r.p, DeedEvent.COLONY_FOUNDED, id.dimension()));
                helper.assertTrue(at(r) == Step.EMPIRE, "A colony by its deed: " + at(r));
            } finally {
                end.run();
            }
        }).thenWaitUntil(() -> helper.assertTrue(RuntimePlanets.recipe(r.p.server, id.dimension()).isEmpty(), "Waiting for the planet to close: other tests use this star"))
                .thenSucceed();
    }
}

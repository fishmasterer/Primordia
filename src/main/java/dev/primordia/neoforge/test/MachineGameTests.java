package dev.primordia.neoforge.test;

import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.BoltThrowers;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.Machines;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** War vehicles among people in a siege: boarded alone and left alone with an escort, guards in cover, and out of the way of one that moves. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class MachineGameTests {
    private MachineGameTests() {}

    /** The assault is on, its garrison stands, and the town's player is out of harm's way before the north gate. */
    private static void open(SiegeGameTests.Field f, int out) {
        f.p().setInvulnerable(true);
        f.p().moveTo(f.before(out).getX() + 0.5, f.before(out).getY(), f.before(out).getZ() + 0.5);
        f.night();
        f.night();
    }

    /** One of the town's own on foot at a place, which nothing hurts and which stays there. */
    private static CreatureEntity companion(SiegeGameTests.Field f, BlockPos at) {
        CreatureEntity c = SiegeGameTests.creature(f, at);
        c.tame(f.p());
        c.setInvulnerable(true);
        c.setNoAi(true);
        return c;
    }

    @GameTest(template = "floor", batch = "siege_boarded", timeoutTicks = 900)
    public static void aLoneRamIsBoardedAndKnockedOut(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 55000);
        helper.runAfterDelay(5, () -> {
            VehicleEntity ram = f.vehicle(f.before(3), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            open(f, 24);
            float hull = ram.getHealth();
            int[] most = new int[1];
            helper.succeedWhen(() -> {
                most[0] = Math.max(most[0], Machines.forTestsBoarders(ram)[0]);
                helper.assertTrue(ram.knockedOut(), "Not yet knocked out: " + most[0] + " were on it");
                helper.assertTrue(most[0] >= 1 && most[0] <= 3 && ram.getHealth() < hull, "One to three of them climb on: " + most[0]);
                helper.assertTrue(Machines.forTestsBoarders(ram)[1] == 0, "And they let it be then");
                f.done();
            });
        });
    }

    @GameTest(template = "floor", batch = "siege_escorted", timeoutTicks = 700)
    public static void anEscortedRamIsLeftAlone(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 55400);
        helper.runAfterDelay(5, () -> {
            VehicleEntity ram = f.vehicle(f.before(3), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.RAM);
            java.util.List<CreatureEntity> own = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                CreatureEntity c = companion(f, f.before(5).offset(i - 2, 0, 0));
                own.add(c);
            }
            open(f, 24);
            int[] ticks = new int[1];
            helper.succeedWhen(() -> {
                if (++ticks[0] <= 300 && Machines.forTestsBoarders(ram)[1] > 0) ticks[0] = 100_000; // never comes true
                if (ticks[0] == 300) own.forEach(CreatureEntity::discard);
                helper.assertTrue(ticks[0] < 100_000, "Nobody goes for one with four beside it");
                helper.assertTrue(ticks[0] > 300 && !ram.knockedOut() && Machines.forTestsBoarders(ram)[0] > 0, "Without them it is boarded, after " + ticks[0]);
                f.done();
            });
        });
    }

    @GameTest(template = "floor", batch = "siege_pinned", timeoutTicks = 400)
    public static void aGuardUnderABoltThrowerIsPinnedAndUnhurt(GameTestHelper helper) {
        SiegeGameTests.Field f = SiegeGameTests.Field.of(helper, 55800);
        helper.runAfterDelay(5, () -> {
            open(f, 14);
            CreatureEntity guard = Sieges.forTestsDefenders(f.level(), f.city()).stream().filter(g -> g.distanceTo(f.p()) < 40).findFirst().orElseThrow();
            Vec3 at = Vec3.atBottomCenterOf(f.before(10));
            guard.moveTo(at.x, at.y, at.z);
            VehicleEntity cart = f.vehicle(f.before(16), VehiclePart.WAGON, VehiclePart.WHEELS, VehiclePart.BOLT_THROWER);
            f.p().startRiding(cart, true);
            f.p().lookAt(EntityAnchorArgument.Anchor.EYES, guard.getBoundingBox().getCenter());
            float whole = guard.getHealth();
            helper.assertTrue(BoltThrowers.forTestsShoot(f.level(), cart), "It is in sight");
            helper.assertTrue(Machines.forTestsPinned(guard), "It takes cover");
            BoltThrowers.forTestsLand();
            helper.assertTrue(guard.getHealth() == whole, "Nothing reaches it there: " + guard.getHealth() + " of " + whole);
            helper.assertTrue(!BoltThrowers.forTestsShoot(f.level(), cart) || Machines.forTestsPinned(guard), "And nobody aims at it again");
            // By hand it is as easy to hit as ever.
            f.p().stopRiding();
            guard.invulnerableTime = 0;
            guard.hurt(f.level().damageSources().playerAttack(f.p()), 1);
            helper.assertTrue(guard.getHealth() < whole, "People reach it");
            helper.runAfterDelay(170, () -> {
                helper.assertTrue(!Machines.forTestsPinned(guard), "After 8 seconds it is up again");
                cart.discard();
                f.done();
                helper.succeed();
            });
        });
    }
}

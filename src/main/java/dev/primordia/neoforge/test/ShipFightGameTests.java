package dev.primordia.neoforge.test;

import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.fight.AimRules;
import dev.primordia.core.voyage.fight.FoeState;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.FightLessons;
import dev.primordia.neoforge.voyage.Marks;
import dev.primordia.neoforge.voyage.ShipHitBox;
import dev.primordia.neoforge.voyage.Strikes;
import dev.primordia.neoforge.voyage.Voids;
import dev.primordia.neoforge.voyage.VoyagePayloads.Foe;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;

/** A pilot against another ship: shots that land, what the crew is told, and beating or disabling it with a plain cannon. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ShipFightGameTests {
    private ShipFightGameTests() {}

    private static Foe told(ShipToolsGameTests.Rig rig, Voids.CorsairEntity c) {
        return Strikes.about(rig.ship, c, Foe.NOTHING);
    }

    /** One shot, {@code off} blocks over the middle of the ship. */
    private static void shoot(ShipToolsGameTests.Rig rig, Voids.CorsairEntity c, double off) {
        c.invulnerableTime = 0;
        rig.energy(400);
        rig.ship.positionRider(rig.p);
        rig.p.lookAt(EntityAnchorArgument.Anchor.EYES, c.getBoundingBox().getCenter().add(0, off, 0));
        rig.tap(rig.p, ShipPart.PULSE_CANNON, true);
    }

    /** Whether the line {@code off} blocks over the middle of the ship goes through its hull. */
    private static boolean straight(ShipToolsGameTests.Rig rig, Voids.CorsairEntity c, double off) {
        Vec3 eye = rig.p.getEyePosition(), to = c.getBoundingBox().getCenter().add(0, off, 0), end = eye.add(to.subtract(eye).scale(1.6));
        for (ShipHitBox b : c.getParts()) if (b.used() && b.getBoundingBox().inflate(0.4).clip(eye, end).isPresent()) return true;
        return false;
    }

    /** A near miss lands, a hit marks the ship, and shield, engines and all, a plain cannon disables it. */
    @GameTest(template = "floor", batch = "ship_fight_disable", timeoutTicks = 100, skyAccess = true)
    public static void aPlainCannonDisablesAShip(GameTestHelper helper) {
        var rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.PULSE_CANNON));
        Voids.CorsairEntity c = Voids.forTestsCorsair(rig.level, rig.ship.blockPosition().offset(0, 3, 24));
        try {
            float pool = c.shieldPool(), hull = c.getHealth();
            shoot(rig, c, 20);
            helper.assertTrue(c.shieldPool() == pool && Marks.of(rig.ship).isEmpty(), "A wide miss is a miss");
            double off = 0;
            while (straight(rig, c, off)) off += 0.25;
            shoot(rig, c, off + 0.5);
            helper.assertTrue(c.shieldPool() < pool && c.getHealth() == hull, "A shot that just goes by still lands, on the shield: " + c.shieldPool() + " of " + pool);
            helper.assertTrue(Marks.of(rig.ship).filter(m -> m.target().equals(c.getUUID()) && m.aim() == AimRules.Aim.HULL).isPresent(), "And marks the ship");
            Foe foe = told(rig, c);
            helper.assertTrue(foe.ship() == c.getId() && foe.shield() == c.shieldPool() && foe.shieldMax() == c.shieldMax() && foe.canDisable(), "The crew is told of its shield: " + foe);

            for (int i = 0; i < 30 && c.shieldPool() > 0; i++) shoot(rig, c, 0);
            helper.assertTrue(c.shieldPool() <= 0 && c.isAlive(), "The cannon empties its shield");
            // Its power went elsewhere: with fewer pips than its engines want, they can still be stopped.
            var power = c.power();
            c.sharePower(power.with(PowerSystem.ENGINES, 1));
            for (var s : PowerSystem.values()) while (c.knocked(s) > 0) c.forTestsMendKnocks();
            Marks.forTestsPress(rig.p);
            helper.assertTrue(told(rig, c).aim() == AimRules.Aim.ENGINES.ordinal(), "One press of the mark key aims at its engines");
            for (int i = 0; i < 20 && !c.adrift(); i++) shoot(rig, c, 0);
            helper.assertTrue(c.adrift() && c.isAlive() && told(rig, c).state() == FoeState.ADRIFT.ordinal(), "Its engines out and its shield empty, it is disabled");
        } finally {
            c.discard();
            rig.cleanUp();
        }
        helper.succeed();
    }

    /** A gunner's mark is their own: the pilot's stays where it was, and each aims at their own ship. */
    @GameTest(template = "floor", batch = "ship_fight_gunner", timeoutTicks = 100, skyAccess = true)
    public static void aGunnerKeepsAMarkOfTheirOwn(GameTestHelper helper) {
        var rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.PULSE_CANNON).with(ShipPart.CABIN));
        var a = Voids.forTestsCorsair(rig.level, rig.ship.blockPosition().offset(0, 3, 24));
        var b = Voids.forTestsCorsair(rig.level, rig.ship.blockPosition().offset(24, 3, 0));
        try {
            var gunner = TestPlayers.mock(helper);
            helper.assertTrue(gunner.startRiding(rig.ship, true) && rig.ship.seatOf(gunner) == dev.primordia.core.voyage.BeltRules.GUNNER, "At the guns");
            Marks.forTestsSet(rig.ship, a, AimRules.Aim.HULL);
            helper.assertTrue(Marks.aimOf(gunner, a) == AimRules.Aim.HULL, "They share the pilot's mark at first");
            rig.ship.positionRider(gunner);
            gunner.lookAt(EntityAnchorArgument.Anchor.EYES, b.getBoundingBox().getCenter());
            Marks.forTestsPress(gunner);
            Marks.forTestsPress(gunner);
            helper.assertTrue(Marks.aimOf(gunner, b) == AimRules.Aim.ENGINES, "Their own mark, aimed at its engines");
            helper.assertTrue(Marks.of(rig.ship).filter(m -> m.target().equals(a.getUUID()) && m.aim() == AimRules.Aim.HULL).isPresent() && Marks.aimOf(rig.p, b) == AimRules.Aim.HULL, "The pilot's stays");
            helper.assertTrue(Marks.markedBy(rig.level, b).contains(gunner) && !Marks.markedBy(rig.level, b).contains(rig.p), "And terms are the gunner's to hear");
            gunner.stopRiding();
            helper.assertTrue(!Marks.markedBy(rig.level, b).contains(gunner), "Off the ship, their mark is gone");
        } finally {
            a.discard();
            b.discard();
            rig.cleanUp();
        }
        helper.succeed();
    }

    /** What a fight asks of a pilot is said once, when it first matters, and so is what came of it. */
    @GameTest(template = "floor", batch = "ship_fight_lessons", timeoutTicks = 100, skyAccess = true)
    public static void aFightTeachesAsItGoes(GameTestHelper helper) {
        var rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.PULSE_CANNON, ShipPart.BEAM, ShipPart.STATIC_LANCE));
        var c = Voids.forTestsCorsair(rig.level, rig.ship.blockPosition().offset(0, 3, 20));
        try {
            var B = FightLessons.Lesson.BEAM;
            var L = FightLessons.Lesson.LANCE;
            Strikes.forTestsHit(rig.p, rig.ship, c, 1);
            helper.assertTrue(FightLessons.forTestsKnows(rig.p, B, false) && !FightLessons.forTestsKnows(rig.p, B, true) && !FightLessons.forTestsKnows(rig.p, L, false), "A cannon on a shield, with a Beam aboard: use the Beam");
            Voids.forTestsEmptyShield(c);
            c.forTestsHit();
            c.invulnerableTime = 0;
            Strikes.forTestsHit(rig.p, rig.ship, c, 1);
            helper.assertTrue(FightLessons.forTestsKnows(rig.p, L, false) && !FightLessons.forTestsKnows(rig.p, L, true), "Its shield down, with a lance aboard: aim at its engines");
            Voids.forTestsWearEngines(c);
            helper.assertTrue(Voids.forTestsAdrift(c, rig.p) && FightLessons.forTestsKnows(rig.p, L, true), "Stopped, they hear what it did");
        } finally {
            c.discard();
            rig.cleanUp();
        }
        helper.succeed();
    }

    /** A real dogfight: both ships move, the pilot sees the other where it was a fifth of a second ago, and still wins. */
    @GameTest(template = "floor", batch = "ship_fight_dogfight", timeoutTicks = 1000, skyAccess = true)
    public static void aDogfightCanBeWon(GameTestHelper helper) {
        var rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(ShipPart.PULSE_CANNON));
        Voids.spawnCorsairs(rig.p, 1);
        var c = rig.level.getEntitiesOfClass(Voids.CorsairEntity.class, rig.ship.getBoundingBox().inflate(60)).get(0);
        ArrayDeque<Vec3> seen = new ArrayDeque<>();
        int[] n = new int[1];
        boolean[] done = new boolean[1];
        helper.onEachTick(() -> {
            if (done[0]) return;
            n[0]++;
            if (!c.isAlive() || c.struck() || n[0] > 900) {
                done[0] = true;
                boolean beaten = !c.isAlive() && c.getHealth() <= 0 || c.struck();
                String how = "hull " + c.getHealth() + ", shield " + c.shieldPool() + ", " + c.stance() + " after " + n[0] + " ticks";
                c.discard();
                rig.cleanUp();
                helper.assertTrue(beaten, "The pilot wins: " + how);
                helper.succeed();
                return;
            }
            rig.ship.setHealth(rig.ship.getMaxHealth());
            rig.energy(400);
            seen.addLast(c.getBoundingBox().getCenter());
            Vec3 at = seen.size() > 4 ? seen.removeFirst() : seen.peekFirst();
            Vec3 go = new Vec3(Math.cos(n[0] * 0.03) * 0.5, 0, Math.sin(n[0] * 0.03) * 0.5);
            rig.ship.setPos(rig.ship.position().add(go));
            rig.ship.positionRider(rig.p);
            rig.p.lookAt(EntityAnchorArgument.Anchor.EYES, at.subtract(go.scale(2))); // the pilot's own screen is ahead of the server
            if (n[0] % 12 == 0) rig.tap(rig.p, ShipPart.PULSE_CANNON, true);
        });
    }
}

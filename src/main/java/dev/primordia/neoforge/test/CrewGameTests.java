package dev.primordia.neoforge.test;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.CrewRules;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.voyage.Crews;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Flying together: a job pays whoever flew along, and a friend's ship patches up a crippled one. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CrewGameTests {
    private CrewGameTests() {}

    /** A ship with room for the pilot and at least two more. */
    static dev.primordia.core.voyage.ship.ShipLayout roomy() {
        return java.util.Arrays.stream(dev.primordia.core.voyage.Hull.values()).map(dev.primordia.core.voyage.ship.ShipLayout::starter)
                .filter(l -> dev.primordia.core.voyage.ship.ShipStats.of(l).seats() >= 3).findFirst().orElseThrow();
    }

    /** One job handed in pays the pilot and the teammate who flew along, and not a stranger aboard or a teammate who only just got in. */
    @GameTest(template = "floor", batch = "crew_pay", timeoutTicks = 100, skyAccess = true)
    public static void aJobPaysWhoeverFlewAlong(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, roomy());
        ServerPlayer mate = TestPlayers.mock(helper), stranger = TestPlayers.mock(helper);
        try {
            Teams.offer(r.p, mate);
            Teams.offer(mate, r.p);
            helper.assertTrue(Teams.allied(r.p, mate) && !Teams.allied(r.p, stranger), "One teammate and one stranger");
            helper.assertTrue(mate.startRiding(r.ship, false) && stranger.startRiding(r.ship, false), "Both aboard");
            Crews.forTestsLook(mate, 5);
            Crews.forTestsLook(stranger, CrewRules.FLOWN_SECONDS);
            Jobs.forTestsPut(r.p.server, r.town.id(), Jobs.TOWN, job());
            int[] had = {Money.balance(r.p), Money.balance(mate), Money.balance(stranger)};
            helper.assertTrue(Jobs.forTestsFinish(r.p, r.town.id(), Jobs.TOWN), "Handed in");
            helper.assertTrue(Money.balance(r.p) == had[0] + 24 && Money.balance(mate) == had[1], "A few seconds aboard earn nothing");

            Crews.forTestsLook(mate, CrewRules.FLOWN_SECONDS);
            mate.stopRiding(); // on the ground beside it when the job is handed in: they still flew
            Jobs.forTestsPut(r.p.server, r.town.id(), Jobs.TOWN, job());
            helper.assertTrue(Jobs.forTestsFinish(r.p, r.town.id(), Jobs.TOWN), "Handed in again");
            helper.assertTrue(Money.balance(r.p) == had[0] + 48 && Money.balance(mate) == had[1] + 24, "The crew is paid the same as the pilot");
            helper.assertTrue(Money.balance(stranger) == had[2], "A stranger aboard is not of the town, and is paid nothing");
            helper.succeed();
        } finally {
            for (ServerPlayer p : List.of(r.p, mate, stranger)) Crews.forTestsForget(p);
            mate.stopRiding();
            stranger.stopRiding();
            Teams.leave(mate);
            EmpireRealms.forTestsForget(r.p.server, r.town.id(), r.p.getUUID(), Jobs.TOWN);
            Empires.forTestsForget(r.p.server, r.town.id(), r.p.getUUID());
            r.cleanUp();
        }
    }

    private static EmpireJob job() {
        return new EmpireJob(EmpireJob.Kind.CHART, "", 1, 24, 0);
    }

    /** A teammate's ship beside a crippled one makes it fit; a stranger's doesn't, nor the same again at once. */
    @GameTest(template = "floor", batch = "crew_patch", timeoutTicks = 100, skyAccess = true)
    public static void aFriendsShipPatchesACrippledOne(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, roomy());
        ServerPlayer mate = TestPlayers.mock(helper);
        ShipEntity other = null;
        try {
            for (String stage : List.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)) Stages.markCompleted(mate, stage); // so they may fly
            other = ShipTools.forTestsShip(mate, r.level, helper.absolutePos(new BlockPos(3, 14, 3)), roomy());
            other.setNoGravity(true);
            helper.assertTrue(mate.startRiding(other, true) && other.getControllingPassenger() == mate, "In a ship of their own");
            cripple(r);
            helper.assertTrue(r.ship.crippled(), "Crippled");
            seconds(r.ship, 10);
            helper.assertTrue(r.ship.crippled(), "A stranger's ship does nothing for it");

            Teams.offer(r.p, mate);
            Teams.offer(mate, r.p);
            seconds(r.ship, CrewRules.PATCH_SECONDS - 1);
            helper.assertTrue(r.ship.crippled(), "Not before its time");
            seconds(r.ship, 1);
            helper.assertTrue(!r.ship.crippled() && Math.abs(r.ship.getHealth() / r.ship.getMaxHealth() - 0.25) < 0.01, "Fit, with a quarter of its hull");

            cripple(r);
            seconds(r.ship, 20);
            helper.assertTrue(r.ship.crippled(), "Not twice in ten minutes");
            helper.succeed();
        } finally {
            Crews.forTestsForget(r.p);
            mate.stopRiding();
            if (other != null) other.discard();
            dev.primordia.neoforge.voyage.Voyage.forTestsForget(r.p.server, mate.getUUID(), List.of(mate.getUUID()));
            Teams.leave(mate);
            r.cleanUp();
        }
    }

    private static void cripple(ShipToolsGameTests.Rig r) {
        r.ship.invulnerableTime = 0;
        r.ship.die(r.p.damageSources().generic());
    }

    private static void seconds(ShipEntity ship, int n) {
        for (int i = 0; i < n; i++) Crews.forTestsSecond(ship);
    }
}

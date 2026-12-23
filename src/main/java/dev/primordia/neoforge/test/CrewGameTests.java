package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.CrewRules;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.ColonyThreats;
import dev.primordia.neoforge.voyage.Crews;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Jobs;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.Wings;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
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
            Voyage.forTestsForget(r.p.server, mate.getUUID(), List.of(mate.getUUID()));
            Teams.leave(mate);
            r.cleanUp();
        }
    }

    /** Raiders at a colony whose own town is far off: an allied town's player hears of it, sees it on their map, gets there, and has the fight. */
    @GameTest(template = "floor", batch = "crew_raid", timeoutTicks = 100, skyAccess = true)
    public static void anAlliedTownAnswersARaid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer p = TestPlayers.mock(helper), friend = TestPlayers.mock(helper), mate = TestPlayers.mock(helper);
        TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), "Raidford").orElseThrow();
        for (String stage : List.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)) for (ServerPlayer o : List.of(p, friend)) Stages.markCompleted(o, stage);
        BlockPos at = helper.absolutePos(new BlockPos(3, 2, 3));
        String planet = "primordia:fallow";
        long day = WorldClock.day(server);
        Outpost o = Outpost.found(town.id(), planet, level.dimension().location().toString(), at.getX(), at.getY(), at.getZ(), day - 30).struck(day - 1);
        Town other = new Town(java.util.UUID.randomUUID(), friend.getUUID(), "Allyford", new Town.Hall(town.hall().dim(), town.hall().x() + 5000, 64, town.hall().z()), town.style(), town.citizensAtFounding(), day, town.level());
        var difficulty = server.getWorldData().getDifficulty();
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        try {
            Teams.offer(p, mate);
            Teams.offer(mate, p);
            var crew = Jumps.forTestsChart(p).getList("Crew", Tag.TAG_COMPOUND);
            helper.assertTrue(crew.size() == 1 && crew.getCompound(0).getString("Name").equals(mate.getGameProfile().getName())
                    && crew.getCompound(0).getInt("Star") == Galaxies.at(mate).address(), "Only a teammate is on the map, at the star they are at: " + crew);

            dev.primordia.neoforge.civ.TownSavedData.get(server).put(other);
            Voyage.Data.get(server).putOutpost(o);
            for (ServerPlayer x : List.of(p, mate)) x.teleportTo(level, at.getX(), at.getY() + 200, at.getZ(), 0, 0);
            friend.teleportTo(level, at.getX(), at.getY() + 1, at.getZ(), 0, 0);
            Climates.forTestsStrike(server, o, Threats.Kind.RAID);
            helper.assertTrue(ColonyThreats.forTestsWaiting(o), "The town is told, wherever it is");
            helper.assertTrue(Jumps.forTestsChart(friend).getList("Alarms", Tag.TAG_COMPOUND).isEmpty(), "A stranger isn't");
            ColonyThreats.forTestsSecond(server);
            helper.assertTrue(ColonyThreats.forTestsParty(o).isEmpty(), "Nor does the fight begin for them");

            Relations.restore(server, Side.town(town.id()), Side.town(other.id()), new Relation(100, Stance.ALLIED, 0, 0, 0));
            helper.assertTrue(Jumps.forTestsChart(friend).getList("Alarms", Tag.TAG_COMPOUND).size() == 1, "An allied town's player sees it on their map");
            ColonyThreats.forTestsSecond(server);
            helper.assertTrue(!ColonyThreats.forTestsParty(o).isEmpty(), "And their coming starts the fight");
            for (var c : List.copyOf(ColonyThreats.forTestsParty(o))) c.kill();
            ColonyThreats.forTestsSecond(server);
            helper.assertTrue(!ColonyThreats.forTestsWaiting(o), "Beaten, it is over");
            helper.succeed();
        } finally {
            server.setDifficulty(difficulty, true);
            Relations.restore(server, Side.town(town.id()), Side.town(other.id()), new Relation(0, Stance.NEUTRAL, 0, 0, 0));
            Outposts.forTestsForget(server, town.id());
            dev.primordia.neoforge.civ.TownSavedData.get(server).remove(other.id());
            Teams.leave(mate);
        }
    }

    /** The two jobs for two ships: asked only of a town with two pilots, nothing for one alone, a part paid to both pilots each time, and dropped for nothing once one is left. */
    @GameTest(template = "floor", batch = "crew_wings", timeoutTicks = 100, skyAccess = true)
    public static void twoShipsDoAJobTogether(GameTestHelper helper) {
        ShipToolsGameTests.Rig r = new ShipToolsGameTests.Rig(helper, roomy());
        ServerPlayer mate = TestPlayers.mock(helper);
        MinecraftServer server = r.p.server;
        String empire = "primordia:vashti";
        var town = r.town.id();
        ShipEntity other = null;
        try {
            for (String stage : List.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION)) Stages.markCompleted(mate, stage);
            var g = Galaxies.galaxy(server);
            var known = java.util.Set.of(1, 2, 3, 4, 5, 6, 7);
            helper.assertTrue(Wings.forTestsOffer(server, town, empire, g.home(), known).isEmpty(), "Not asked of a town with one pilot");
            other = ShipTools.forTestsShip(mate, r.level, helper.absolutePos(new BlockPos(3, 14, 3)), roomy());
            other.setNoGravity(true);
            Teams.offer(r.p, mate);
            Teams.offer(mate, r.p);
            var offered = Wings.forTestsOffer(server, town, empire, g.home(), known);
            helper.assertTrue(offered.stream().map(EmpireJob::kind).toList().equals(List.of(EmpireJob.Kind.ARMADA, EmpireJob.Kind.SWEEP)), "Both kinds asked of two: " + offered);
            EmpireJob armada = offered.get(0), sweep = offered.get(1);

            Relations.restore(server, Side.town(town), dev.primordia.core.voyage.Empire.side(empire), new Relation(20, Stance.NEUTRAL, 0, 0, 0));
            Jobs.forTestsPut(server, town, empire, List.of(armada));
            int star = Integer.parseInt(armada.target());
            Galaxies.forTestsOrbit(r.p, star);
            Wings.forTestsSecond(server);
            helper.assertTrue(Wings.forTestsWave(town).isEmpty(), "No armada for one ship");
            helper.assertTrue(mate.startRiding(other, true), "The second ship is flown");
            Galaxies.forTestsOrbit(mate, star);
            int[] had = {Money.balance(r.p), Money.balance(mate)};
            for (int wave = 1; wave <= 2; wave++) {
                Wings.forTestsSecond(server);
                var ships = Wings.forTestsWave(town);
                helper.assertTrue(ships.size() == 2 * CrewRules.wave(wave - 1, 2), "Wave " + wave + ": " + ships.size());
                for (var c : ships) c.kill();
                Wings.forTestsSecond(server);
                helper.assertTrue(Jobs.forTestsOpen(server, town, empire).get(0).done() == wave, "Beaten: " + wave);
                int part = CrewRules.part(armada) * wave;
                helper.assertTrue(Money.balance(r.p) == had[0] + part && Money.balance(mate) == had[1] + part, "Both are paid a part");
                Wings.forTestsSecond(server);
                helper.assertTrue(Wings.forTestsWave(town).isEmpty(), "A moment's rest");
                Wings.forTestsRested(town);
            }
            helper.assertTrue(Jobs.forTestsFinish(mate, town, empire), "Either hands it in");
            helper.assertTrue(Money.balance(r.p) == had[0] + armada.pay() && Money.balance(mate) == had[1] + armada.pay(), "And both have the whole of it");

            Jobs.forTestsPut(server, town, empire, List.of(sweep));
            for (String s : sweep.target().split("\\|")) for (ServerPlayer p : List.of(r.p, mate)) {
                Galaxies.forTestsOrbit(p, Integer.parseInt(s));
                if (p == mate) for (int i = 0; i < CrewRules.BESIDE_SECONDS; i++) Wings.forTestsSecond(server);
            }
            EmpireJob flown = Jobs.forTestsOpen(server, town, empire).get(0);
            helper.assertTrue(flown.done() == 3 && flown.base() == 7, "Three stars flown past side by side: " + flown);

            Jobs.forTestsPut(server, town, empire, List.of(armada));
            Teams.leave(mate);
            int felt = Relations.get(server, Side.town(town), dev.primordia.core.voyage.Empire.side(empire)).meter();
            helper.assertTrue(dev.primordia.neoforge.voyage.JobDeeds.forTestsDrop(r.p, town, empire, 0)
                    && Relations.get(server, Side.town(town), dev.primordia.core.voyage.Empire.side(empire)).meter() == felt, "One left alone may drop it, and nobody minds");
            helper.succeed();
        } finally {
            Wings.forTestsForget(town);
            for (ServerPlayer p : List.of(r.p, mate)) Crews.forTestsForget(p);
            mate.stopRiding();
            if (other != null) other.discard();
            Voyage.forTestsForget(server, mate.getUUID(), List.of(mate.getUUID()));
            Teams.leave(mate);
            EmpireRealms.forTestsForget(server, town, r.p.getUUID(), empire);
            Empires.forTestsForget(server, town, r.p.getUUID());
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

package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDiplomacy;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.TestPlanets;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.TerraRules.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.voyage.ClimateTools;
import dev.primordia.neoforge.voyage.Climates;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Outposts;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Changing a planet from the ship. Each test has a planet of its own and drops it. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PlanetToolGameTests {
    private PlanetToolGameTests() {}

    private static final BlockPos OVER = new BlockPos(488, 140, 488);
    private static final ShipPart[] FOUR = {ShipPart.CLOUD_SEEDER, ShipPart.VAPORISER, ShipPart.EMBER_STRIKE, ShipPart.FROST_COMET};

    /** A pilot over a planet made for one test. */
    private static final class Over {
        final MinecraftServer server;
        final PlanetRecipe recipe;
        final String id;
        final ServerLevel level;
        final ShipToolsGameTests.Rig rig;

        Over(GameTestHelper helper, String star, long seed, ShipPart... belt) {
            server = helper.getLevel().getServer();
            recipe = TestPlanets.moon(new PlanetId("gametest-" + star + helper.getLevel().getGameTime(), 0), seed);
            id = recipe.id().dimension();
            level = RuntimePlanets.make(server, recipe);
            rig = new ShipToolsGameTests.Rig(helper, ShipToolsGameTests.dart(belt));
            rig.flyTo(level, OVER);
        }

        Climate climate() {
            return Climates.climate(server, id);
        }

        void cleanUp() {
            rig.cleanUp();
            Climates.forTestsForget(server, id);
            RuntimePlanets.drop(server, recipe.id());
        }
    }

    @GameTest(template = "floor", batch = "planet_tools_climate", timeoutTicks = 600, skyAccess = true)
    public static void eachClimateToolMovesItsGaugeOnceADayAndHurtsNothing(GameTestHelper helper) {
        Over o = new Over(helper, "push", 51, FOUR);
        var r = o.rig;
        Runnable part = () -> {
            Climates.forTestsSet(o.server, o.id, 30, 30, 0);
            BlockState[] ground = ColonyGameTests.blocks(o.level, new net.minecraft.world.level.ChunkPos(OVER));
            int full = r.energy(), one = BeltRules.tool(ShipPart.CLOUD_SEEDER).energy();
            r.press(r.p, ShipPart.CLOUD_SEEDER, false);
            helper.assertTrue(o.climate().air() == 34 && o.climate().heat() == 30 && r.energy() == full - one, "The seeder: " + o.climate() + ", " + r.energy());
            helper.assertTrue(ClimateTools.forTestsShows(o.level) == 1, "It rains");
            r.press(r.p, ShipPart.CLOUD_SEEDER, false);
            r.press(r.p, ShipPart.VAPORISER, false);
            helper.assertTrue(o.climate().air() == 34 && r.energy() == full - one, "Air is done for today, and asking costs nothing");
            r.press(r.p, ShipPart.EMBER_STRIKE, false);
            helper.assertTrue(o.climate().heat() == 34 && r.energy() == full - 2 * one, "Heat has a day of its own");
            helper.assertTrue(Voyage.forTestsReload(o.server) != null, "It saves");
            ClimateTools.forTestsNextDay(o.server, o.id);
            r.energy(full);
            r.press(r.p, ShipPart.VAPORISER, false);
            r.press(r.p, ShipPart.FROST_COMET, false);
            helper.assertTrue(o.climate().air() == 30 && o.climate().heat() == 30, "And back down: " + o.climate());
            helper.assertTrue(ClimateTools.forTestsShows(o.level) == 4, "All four are seen");
            helper.runAfterDelay(400, () -> {
                BlockState[] after = ColonyGameTests.blocks(o.level, new net.minecraft.world.level.ChunkPos(OVER));
                int changed = ColonyGameTests.differences(ground, after), left = ClimateTools.forTestsShows(o.level);
                boolean whole = r.p.isAlive() && r.ship.isAlive() && r.ship.getHealth() == r.ship.getMaxHealth();
                o.cleanUp();
                helper.assertTrue(changed == 0, changed + " blocks changed");
                helper.assertTrue(left == 1, "Only the rain goes on: " + left);
                helper.assertTrue(whole, "Nobody is hurt");
                helper.succeed();
            });
        };
        try {
            part.run();
        } catch (RuntimeException e) {
            o.cleanUp();
            throw e;
        }
    }

    @GameTest(template = "floor", batch = "planet_tools_neighbours", timeoutTicks = 100, skyAccess = true)
    public static void aPushSparesANeighboursWorkButInAWar(GameTestHelper helper) {
        Over o = new Over(helper, "neighbours", 52, FOUR);
        var r = o.rig;
        var server = o.server;
        var towns = TownSavedData.get(server);
        ServerPlayer q = TestPlayers.mock(helper);
        Town a = r.town, b = new Town(UUID.randomUUID(), q.getUUID(), "Farhold", new Town.Hall(a.hall().dim(), a.hall().x() + 400, a.hall().y(), a.hall().z()), TownStyle.MARTIAL, 1, 0);
        // One nobody is online for.
        Town c = new Town(UUID.randomUUID(), UUID.randomUUID(), "Stillwater", new Town.Hall(a.hall().dim(), a.hall().x() + 800, a.hall().y(), a.hall().z()), TownStyle.MARTIAL, 1, 0);
        towns.put(b);
        towns.put(c);
        String warden = EmpireRealms.realms(server).entrySet().stream().filter(e -> e.getValue().empire().trait().equals("warden")).findFirst().orElseThrow().getKey();
        try {
            TownWars.forTestsSwitch = true;
            Climates.forTestsSet(server, o.id, 40, 40, 3);
            helper.assertTrue(Climates.stage(server, o.id) == Stage.LIVING, "A Living planet");
            Voyage.Data.get(server).putOutpost(Outpost.found(b.id(), o.id, o.id, 0, 100, 0, 0));
            r.press(r.p, ShipPart.VAPORISER, false);
            r.press(r.p, ShipPart.FROST_COMET, false);
            helper.assertTrue(o.climate().air() == 40 && o.climate().heat() == 40, "Not against their work: " + o.climate());
            r.press(r.p, ShipPart.EMBER_STRIKE, false);
            helper.assertTrue(o.climate().heat() == 44, "Helping is welcome");

            Diplomacy.meet(server, a.id(), b.id());
            Diplomacy.setMode(r.p, TownDiplomacy.Mode.OPEN);
            Diplomacy.setMode(q, TownDiplomacy.Mode.OPEN);
            for (int i = 0; i < TownDiplomacy.MODE_DELAY_DAYS; i++) { towns.tickOnlineDay(a.id()); towns.tickOnlineDay(b.id()); }
            Diplomacy.forTestsRivalSince(server, a.id(), b.id(), WorldClock.day(server) - 1);
            helper.assertTrue(TownWars.declareTribute(r.p, b.id()), "War");
            Outpost still = Outpost.found(c.id(), o.id, o.id, 300, 100, 0, 1);
            Voyage.Data.get(server).putOutpost(still);
            r.press(r.p, ShipPart.VAPORISER, false);
            helper.assertTrue(o.climate().air() == 40, "A third team there is still spared");
            Outposts.forTestsForget(server, c.id());
            Relations.meet(server, Side.town(a.id()), Empire.side(warden));
            int before = Relations.get(server, Side.town(a.id()), Empire.side(warden)).meter();
            r.press(r.p, ShipPart.VAPORISER, false);
            helper.assertTrue(o.climate().air() == 36 && Climates.stage(server, o.id) == Stage.SETTLED, "In a war it goes through: " + o.climate());
            int by = Relations.get(server, Side.town(a.id()), Empire.side(warden)).meter() - before;
            helper.assertTrue(by == -15, "And the Wardens hear of it: " + by);
        } finally {
            TownWars.forTestsSwitch = null;
            TownWars.forTestsForget(server, a.id());
            for (Town t : List.of(a, b, c)) {
                Outposts.forTestsForget(server, t.id());
                Diplomacy.Data.get(server).forget(t.id());
                Relations.forget(server, Side.town(t.id()));
            }
            towns.remove(b.id());
            towns.remove(c.id());
            o.cleanUp();
        }
        helper.succeed();
    }
}

package dev.primordia.neoforge.test;

import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.voyage.Bearings;
import dev.primordia.core.voyage.FindRules;
import dev.primordia.core.voyage.FindTasks;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.FindWork;
import dev.primordia.neoforge.voyage.PlanetCompass;
import dev.primordia.neoforge.voyage.PlanetLife;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The small tasks at a planet's quieter finds, each on a planet of its own. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class FindTaskGameTests {
    private FindTaskGameTests() {}

    private static final int PATIENCE = 60000;

    /** One find, a player at its chest, and the task there begun by trying it. */
    private record Try(MinecraftServer server, PlanetLevel level, Site site, String planet, BlockPos chest, ServerPlayer p) {
        void go(int x, int z) {
            level.getChunk(x >> 4, z >> 4);
            p.teleportTo(level, x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 0, 0);
        }

        void second() {
            FindWork.forTestsSecond(server);
        }

        boolean done() {
            return PlanetLife.firsts(p, planet).contains(FindTasks.DONE + 0);
        }

        boolean has() {
            return PlanetLife.firsts(p, planet).contains(FindRules.LOOT + 0);
        }

        long goals() {
            return PlanetCompass.forTestsMarks(p).entries().stream().filter(e -> e.mark() == Bearings.Mark.GOAL.ordinal()).count();
        }
    }

    private static Try begin(GameTestHelper helper, Site.Kind kind) {
        PlanetLevel level = FindGameTests.planet(helper, "task-" + kind.id(), kind);
        Site site = level.recipe().sites().getFirst();
        BlockPos chest = FindGameTests.on(level, site, SiteShapes.Role.CHEST);
        level.getChunk(chest);
        ServerPlayer p = FindGameTests.at(helper, level, chest);
        Try t = new Try(helper.getLevel().getServer(), level, site, level.recipe().id().dimension(), chest, p);
        FindGameTests.forget(t.server, t.planet, p);
        helper.assertFalse(FindWork.forTestsOpens(p, chest), "The chest of a " + kind.id() + " is shut at first");
        return t;
    }

    private static void finish(GameTestHelper helper, Try t) {
        helper.assertTrue(t.done(), "The task is done");
        helper.assertFalse(FindWork.forTestsGoing(t.p, t.planet, 0), "And put away");
        helper.assertTrue(t.level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(t.chest).inflate(80), e -> e instanceof net.minecraft.world.entity.Display).isEmpty(), "Nothing it showed is left standing");
        helper.assertTrue(FindWork.forTestsOpens(t.p, t.chest), "The chest opens now");
        FindGameTests.forget(t.server, t.planet, t.p);
        FindGameTests.drop(helper, t.level);
    }

    @GameTest(template = "floor", batch = "find_tasks", timeoutTicks = PATIENCE)
    public static void aVaultWantsItsKeyStones(GameTestHelper helper) {
        Try t = begin(helper, Site.Kind.VAULT);
        helper.assertTrue(t.goals() == 2, "Both stones are on the compass: " + t.goals());
        var spots = FindTasks.spots(t.site);
        t.go(spots.get(0)[0], spots.get(0)[1]);
        t.second();
        helper.assertTrue(t.goals() == 1 && !t.done(), "One of two");
        t.go(spots.get(1)[0], spots.get(1)[1]);
        t.second();
        finish(helper, t);
    }

    @GameTest(template = "floor", batch = "find_tasks", timeoutTicks = PATIENCE)
    public static void bonesAreLookedAtInThreePlaces(GameTestHelper helper) {
        Try t = begin(helper, Site.Kind.BONES);
        for (int[] s : FindTasks.spots(t.site)) {
            int foot = t.level.getChunkSource().getGenerator().getBaseHeight(s[0], s[1], Heightmap.Types.OCEAN_FLOOR_WG, t.level, t.level.getChunkSource().randomState());
            t.p.teleportTo(t.level, s[0] + 0.5, foot + 1, s[1] + 0.5, 0, 0);
            t.second();
        }
        finish(helper, t);
    }

    @GameTest(template = "floor", batch = "find_tasks", timeoutTicks = PATIENCE)
    public static void stonesWakeForWhoStands(GameTestHelper helper) {
        Try t = begin(helper, Site.Kind.STONES);
        for (int i = 0; i < 10; i++) t.second();
        helper.assertTrue(FindWork.forTestsFoes(t.p, t.planet, 0).size() == FindTasks.WAVE, "Hunters come: " + FindWork.forTestsFoes(t.p, t.planet, 0).size());
        t.go(t.site.x() + 40, t.site.z());
        for (int i = 0; i < 25; i++) t.second();
        helper.assertFalse(t.done(), "Nothing wakes for somebody who walked off");
        t.p.teleportTo(t.level, t.chest.getX() + 0.5, t.chest.getY() + 1, t.chest.getZ() + 0.5, 0, 0);
        for (int i = 0; i < FindTasks.HOLD - 10; i++) t.second();
        finish(helper, t);
    }

    @GameTest(template = "floor", batch = "find_tasks", timeoutTicks = PATIENCE)
    public static void aHallsBeastIsBeaten(GameTestHelper helper) {
        Try t = begin(helper, Site.Kind.HALL);
        t.second();
        var foes = FindWork.forTestsFoes(t.p, t.planet, 0);
        helper.assertTrue(foes.size() == 1 && !t.done(), "One beast wakes");
        FindWork.forTestsOpens(t.p, t.chest);
        helper.assertTrue(FindWork.forTestsFoes(t.p, t.planet, 0).size() == 1, "And only one, however often the chest is tried");
        foes.getFirst().kill();
        t.second();
        finish(helper, t);
    }

    @GameTest(template = "floor", batch = "find_tasks", timeoutTicks = PATIENCE)
    public static void aProbesCoreIsCarriedToAPad(GameTestHelper helper) {
        Try t = begin(helper, Site.Kind.PROBE);
        t.second();
        helper.assertTrue(t.goals() == 1 && t.p.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN), "It is on their back, and the way is shown");
        FindWork.forTestsKnock(t.p);
        BlockPos fell = t.p.blockPosition();
        t.second();
        helper.assertTrue(t.goals() == 1 && !t.done(), "A blow drops it where they stood");
        for (int i = 0; i < 4; i++) t.second();
        var pad = t.level.recipe().script().pads().getFirst();
        t.go(pad.x(), pad.z());
        t.second();
        helper.assertTrue(t.done() && t.has(), "Taken up again at " + fell + " and brought to the pad, it is shared out there");
        helper.assertTrue(!t.p.getInventory().isEmpty(), "Into their hands");
        finish(helper, t);
    }

    @GameTest(template = "floor", batch = "find_tasks", timeoutTicks = PATIENCE)
    public static void aCausewayIsRun(GameTestHelper helper) {
        Try t = begin(helper, Site.Kind.CAUSEWAY);
        t.second();
        helper.assertFalse(t.done(), "Being at the end is not a run");
        int[] start = FindTasks.start(t.site);
        t.go(start[0], start[1]);
        t.second();
        for (int i = 0; i <= FindTasks.RUN; i++) t.second();
        helper.assertFalse(t.done(), "Too slow");
        t.second(); // still at the start: off again
        t.p.teleportTo(t.level, t.chest.getX() + 0.5, t.chest.getY() + 1, t.chest.getZ() + 0.5, 0, 0);
        t.second();
        finish(helper, t);
    }

    @GameTest(template = "floor", batch = "find_tasks", timeoutTicks = PATIENCE)
    public static void aMinesLoadIsBroughtOut(GameTestHelper helper) {
        Try t = begin(helper, Site.Kind.MINE);
        int[] out = FindTasks.out(t.site);
        t.second();
        helper.assertFalse(t.done(), "Not down in the gallery");
        t.go(out[0], out[1]);
        t.second();
        helper.assertTrue(t.has(), "In daylight it is shared out");
        finish(helper, t);
    }
}

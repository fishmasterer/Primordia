package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.vanilla.TownTies;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Vanilla gameplay ties from the second audit ({@code docs/vanilla-gameplay.md}), in the world. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class VanillaGameplayGameTests {
    private VanillaGameplayGameTests() {}

    private static Town town(GameTestHelper helper, ServerPlayer p, String name) {
        TownGameTests.chief(helper, p);
        dev.primordia.neoforge.stage.Stages.completeCurrent(p);
        return Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
    }

    private static int safety(MinecraftServer server, Town t) {
        return Moods.rows(server, t).stream().filter(r -> r.source() == TownMood.Source.SAFETY).mapToInt(TownMood.Row::value).sum();
    }

    /** Golems players built near the Hall add one safety each, three at most; a village's own golem counts for nothing. */
    @GameTest(template = "floor", batch = "vanilla_golems")
    public static void golemsGuardTheTown(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Golemford");
        MinecraftServer server = p.server;
        int before = safety(server, t);
        IronGolem wild = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(2, 2, 2));
        wild.setPersistenceRequired();
        helper.assertTrue(TownTies.golems(server, t) == 0, "A golem nobody built doesn't count");
        for (int i = 0; i < 5; i++) {
            IronGolem g = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(1 + i, 2, 6));
            g.setPlayerCreated(true);
        }
        helper.assertTrue(TownTies.golems(server, t) == 5, "Five built golems are seen: " + TownTies.golems(server, t));
        helper.assertTrue(safety(server, t) == Math.min(TownMood.golemSafety(5) + before, 8) && TownMood.golemSafety(5) == 3,
                "Only three count toward safety: " + before + " -> " + safety(server, t));
        helper.succeed();
    }

    /** The Hall's comparator signal follows the town's mood. */
    @GameTest(template = "floor", batch = "vanilla_hall_signal")
    public static void theHallTellsComparatorsTheMood(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        Town t = town(helper, p, "Signalton");
        int signal = TownTies.hallSignal(p.server, t.id());
        double mood = dev.primordia.neoforge.civ.TownSavedData.get(p.server).mood(t.id()).mood();
        helper.assertTrue(signal == Math.round(mood / 100.0 * 15), "Mood " + mood + " gives signal " + signal);
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        helper.assertTrue(helper.getLevel().getBlockState(hall).getAnalogOutputSignal(helper.getLevel(), hall) == signal, "The block gives the same signal");
        helper.succeed();
    }
}

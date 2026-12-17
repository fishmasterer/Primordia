package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.debug.DebugTools;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The op playtesting tools ({@code /primordia help}, debug, days, inspect). Own batch: skipping days moves the world clock. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class DebugGameTests {
    private DebugGameTests() {}

    private static CommandSourceStack op(GameTestHelper helper, ServerPlayer p) {
        return p.createCommandSourceStack().withPermission(4).withSuppressedOutput();
    }

    private static int run(GameTestHelper helper, ServerPlayer p, String command) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var server = helper.getLevel().getServer();
        return server.getCommands().getDispatcher().execute(command, op(helper, p));
    }

    /** Skipping days moves the calendar on by whole days and the game time with it. */
    @GameTest(template = "floor", batch = "debug_tools")
    public static void daysMovesTheClock(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        long day = WorldClock.day(server), time = WorldClock.now(server);
        long reached = WorldClock.skipDays(server, 2);
        helper.assertTrue(reached == day + 2, "Two days on: " + day + " -> " + reached);
        helper.assertTrue(WorldClock.now(server) - time >= 24000, "Game time moved with the days");
        helper.assertFalse(WorldClock.isNight(server), "Skipping ends in the morning");
        helper.succeed();
    }

    /** The test commands are registered for ops, run without errors, and fail politely where there's nothing to act on. */
    @GameTest(template = "floor", batch = "debug_tools")
    public static void commandsRun(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.CREATIVE);
        try {
            helper.assertTrue(run(helper, p, "primordia help") > 10, "Help lists the commands");
            helper.assertTrue(run(helper, p, "primordia debug") == 1, "Overlay toggles on");
            helper.assertTrue(run(helper, p, "primordia debug") == 1, "Overlay toggles off");
            helper.assertTrue(run(helper, p, "primordia days 1") == 1, "One day skipped");
            run(helper, p, "primordia finish");
            run(helper, p, "primordia stock food 10");
            run(helper, p, "primordia relation 50 Nobody");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException("Command didn't parse: " + e.getMessage(), e);
        }
        helper.assertTrue(DebugTools.overlay(p).stream().anyMatch(l -> l.startsWith("Stage")), "Overlay shows your stage");
        helper.succeed();
    }
}

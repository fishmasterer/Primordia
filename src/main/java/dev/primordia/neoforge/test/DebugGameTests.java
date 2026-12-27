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
        ServerPlayer p = TestPlayers.mock(helper);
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

    /** Where a picture is taken from: on the ground, not in it, and not behind a wall. */
    @GameTest(template = "floor", batch = "clear_view")
    public static void aPictureIsTakenFromOpenGround(GameTestHelper helper) {
        var level = helper.getLevel();
        var stone = net.minecraft.world.level.block.Blocks.STONE;
        // A hill two high where the picture is wanted from, and a wall between that and the spot, open at one side.
        for (int x = 0; x < 7; x++) helper.setBlock(new net.minecraft.core.BlockPos(x, 1, 6), stone);
        for (int x = 0; x < 7; x++) helper.setBlock(new net.minecraft.core.BlockPos(x, 2, 6), stone);
        for (int x = 0; x < 5; x++) for (int y = 1; y < 6; y++) helper.setBlock(new net.minecraft.core.BlockPos(x, y, 3), stone);
        var to = net.minecraft.world.phys.Vec3.atBottomCenterOf(helper.absolutePos(new net.minecraft.core.BlockPos(5, 1, 1))).add(0, 1.5, 0);
        var want = net.minecraft.world.phys.Vec3.atBottomCenterOf(helper.absolutePos(new net.minecraft.core.BlockPos(3, 1, 6)));
        var from = dev.primordia.neoforge.util.ClearView.of(level, want, to);
        helper.assertTrue(from.isPresent(), "A place is found");
        var feet = net.minecraft.core.BlockPos.containing(from.get());
        helper.assertTrue(!level.getBlockState(feet).isSolid() && !level.getBlockState(feet.above()).isSolid() && level.getBlockState(feet.below()).isSolid(), "On the ground, not in it: " + from.get());
        var hit = level.clip(new net.minecraft.world.level.ClipContext(from.get().add(0, 1.62, 0), to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
        helper.assertTrue(hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS, "It sees the spot from there");
        helper.succeed();
    }
}

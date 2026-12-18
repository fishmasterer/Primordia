package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.neoforge.tribe.TribeRivalry;
import dev.primordia.neoforge.util.Notices;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * What survives the world closing (foundations step 4): saved state comes back where it was, and state that needs a
 * player there ends as it would if they left. Each test has its own batch, because the world-closing hooks it calls
 * act on everything of their kind.
 */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class RestartGameTests {
    private RestartGameTests() {}

    /** Open challenges and offers are saved; a bout under way comes back as an open challenge, nobody winning. */
    @GameTest(template = "floor", batch = "restart_tribe_rivalry")
    public static void tribeChallengesAndOffersSurviveARestart(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID from = UUID.randomUUID(), to = UUID.randomUUID(), fromChief = UUID.randomUUID(), toChief = UUID.randomUUID();
        TribeRivalry.forTestsClear();
        TribeRivalry.forTestsOpen(from, to, fromChief, toChief, true, to, from);
        try {
            TribeRivalry.stopping(server);
            WorldStoreGameTests.reload(server, TribeRivalry.Open.KIND);
            TribeRivalry.forTestsClear();
            helper.assertTrue(TribeRivalry.challenge(to).isEmpty(), "The live state is gone");
            TribeRivalry.restore(server);
            var c = TribeRivalry.challenge(to).orElseThrow(() -> new AssertionError("The challenge came back"));
            helper.assertTrue(c.from.equals(from) && c.fromChief.equals(fromChief) && c.toChief.equals(toChief), "The same challenge came back");
            helper.assertFalse(c.accepted, "The bout the world closed on is an open challenge again");
            helper.assertTrue(TribeRivalry.forTestsOffer(to).filter(from::equals).isPresent(), "The offer of friendship came back");
        } finally {
            TribeRivalry.forTestsClear();
            TribeRivalry.stopping(server);
        }
        helper.succeed();
    }

    /** A recall waits for a companion in a forced chunk; closing the world ends it and lets the chunk go. */
    @GameTest(template = "floor", batch = "restart_recall")
    public static void aRecallLetsItsChunkGoWhenTheWorldCloses(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.mock(helper);
        var level = helper.getLevel();
        ChunkPos far = new ChunkPos(new net.minecraft.core.BlockPos(helper.absolutePos(new net.minecraft.core.BlockPos(0, 0, 0)))
                .offset(16 * 40, 0, 0));
        CompanionRecall.forTestsWait(p, UUID.randomUUID(), level, far);
        helper.assertTrue(level.getForcedChunks().contains(far.toLong()) && CompanionRecall.forTestsWaiting() == 1, "Waiting, chunk forced");
        CompanionRecall.reset(); // what closing the world runs
        helper.assertTrue(!level.getForcedChunks().contains(far.toLong()) && CompanionRecall.forTestsWaiting() == 0,
                "The chunk is let go, so it is not forced for good once the world is saved");
        helper.succeed();
    }

    /** Messages kept for a player are saved, shown at their next login, and then forgotten. */
    @GameTest(template = "floor", batch = "restart_notices")
    public static void noticesWaitForTheNextLogin(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ServerPlayer p = TestPlayers.mock(helper);
        Notices.later(server, List.of(p.getUUID()), Component.literal("While you were away"));
        WorldStoreGameTests.reload(server, Notices.KIND);
        helper.assertTrue(Notices.waiting(server, p.getUUID()).size() == 1, "Kept through a restart");
        Notices.deliver(p);
        helper.assertTrue(Notices.waiting(server, p.getUUID()).isEmpty(), "Shown once, then forgotten");
        helper.succeed();
    }
}

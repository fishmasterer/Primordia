package dev.primordia.neoforge.test;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Mock players for game tests. Vanilla's mock players never leave: every test's player stayed in the world for the
 * rest of the run, so a later test placed nearby could find someone else's Spawnling, creature or chief (sea life,
 * herd and guard tests failed now and then that way). These leave the world as soon as their test is done.
 */
public final class TestPlayers {
    private TestPlayers() {}

    static {
        dev.primordia.neoforge.voyage.Hulks.forTestsChance = 0.0;
        dev.primordia.neoforge.voyage.Voids.forTestsDropChance = 0.0; // no stray money from downed ships, but in the drop test
        dev.primordia.neoforge.voyage.DryDock.forTestsSeconds = 0; // ships are built at once, but for the tests of the dry dock
    }

    private record Made(ServerPlayer player, GameTestInfo test) {}

    private static final List<Made> MADE = new ArrayList<>();
    private static boolean listening;

    @SuppressWarnings("removal")
    public static ServerPlayer mock(GameTestHelper helper) {
        if (!listening) {
            listening = true;
            NeoForge.EVENT_BUS.addListener(TestPlayers::tick);
        }
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        MADE.add(new Made(p, helper.testInfo));
        return p;
    }

    private static void tick(ServerTickEvent.Post e) {
        MADE.removeIf(m -> {
            if (!m.test().isDone()) return false;
            var list = e.getServer().getPlayerList();
            if (list.getPlayer(m.player().getUUID()) == m.player()) list.remove(m.player());
            return true;
        });
    }
}

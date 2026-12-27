package dev.primordia.neoforge.util;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;

/**
 * The game test server's world is shared: dozens of tests run side by side, a few blocks apart. Background planners
 * that reshape land near a tribe or town (rival camps level and grade a 37-block square, rival cities stamp whole
 * districts) would build over the neighbouring tests' arenas there. A camp's grass once filled a test's fish pool
 * mid-test. Those planners stay off on the test server; tests that need a camp or a city build it directly.
 */
public final class SharedTestWorld {
    private SharedTestWorld() {}

    /** True on the game test server, where background land-shaping must not run. */
    public static boolean is(MinecraftServer server) {
        return server instanceof GameTestServer && !dev.primordia.neoforge.civ.rival.RealmBench.asked(); // that one has the world to itself
    }
}

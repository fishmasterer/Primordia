package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.client.moment.SleepClient;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.wild.FirstNeighbours;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;

import java.util.Locale;
import java.util.Set;

/**
 * The long sleep as the player sees it ({@code -Pshots=sleep}): the shore of {@link OpeningShots} with a herd by the water,
 * the real choice made at its Nest, and a picture at each of {@link #AT}, named by its second.
 */
final class SleepShots {
    private SleepShots() {}

    private static final BlockPos NEST = new BlockPos(0, -60, 0);
    /** Film seconds to take pictures at. */
    private static final double[] AT = {1.2, 2.2, 5, 9, 11, 13, 15, 16.4, 18.8, 20.3, 21.9, 24, 25.3, 27.5, 29.2, 30.5, 32.4, 35, 37, 41, 42.9, 44.15, 44.7, 45.3, 46.2, 47.4, 48.5};
    private static int next;

    static boolean run(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return true;
        var me = mc.player.getUUID();
        boolean begin = tick == 110;
        if (tick == 10 || begin) server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            if (p == null) return;
            ServerLevel level = p.serverLevel();
            if (begin) {
                NestBlock.chooseHatch(p, NEST, false, Opening.Length.FULL);
                return;
            }
            level.setDayTime(23600);
            OpeningShots.shore(level);
            p.setGameMode(GameType.SURVIVAL);
            p.teleportTo(level, 0.3, -60, 2.6, Set.of(), 170, 10);
            FirstNeighbours.herdAt(level, NEST, new BlockPos(-9, -60, -3), 5, 4);
        });
        double t = SleepClient.playing();
        if (next < AT.length && t >= AT[next]) {
            DevShots.shot(mc, String.format(Locale.ROOT, "sleep-%02d-%04.1f", next + 1, t));
            next++;
        }
        if (tick > 115 && next == AT.length && t < 0) {
            DevShots.shot(mc, "sleep-99-after");
            return ++next > AT.length + 1;
        }
        if (next > AT.length && ++next > AT.length + 10) return true;
        if (tick > 5000) {
            LogUtils.getLogger().error("Shots: the sleep stopped at {}", t);
            return true;
        }
        return false;
    }
}

package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.moment.OpeningClient;
import dev.primordia.neoforge.entity.NestBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import java.util.Locale;
import java.util.Set;

/**
 * The ship's opening as the player sees it ({@code -Pshots=opening}): a Nest by a pool among low hills before dawn, the real
 * choice made there, and a picture at each of {@link #AT}, named by its second.
 */
final class OpeningShots {
    private OpeningShots() {}

    private static final BlockPos NEST = new BlockPos(0, -60, 0);
    /** Film seconds to take pictures at. */
    private static final double[] AT = {2, 7, 11.5, 14, 15.3, 16.4, 18, 20.5, 23, 26.8, 31.9, 36, 39.2, 43, 45.5, 48, 51.3, 53.4, 53.9, 55.5, 58.5, 61, 63, 64.8, 66, 68.4};
    private static int next;
    /** {@code -Pshots=opening_clip}: the drop to the end instead, slowed down, a picture every two ticks to make a film of. */
    private static final boolean CLIP = "opening_clip".equals(System.getProperty("primordia.shots"));
    private static final double CLIP_FROM = 52.6;
    private static double shot;

    static boolean run(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return true;
        var me = mc.player.getUUID();
        boolean begin = tick == 80;
        if (tick == 10 || begin) server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            if (p == null) return;
            ServerLevel level = p.serverLevel();
            if (begin) {
                NestBlock.chooseHatch(p, NEST, true, Opening.Length.FULL);
                return;
            }
            level.setDayTime(22700);
            shore(level);
            p.setGameMode(GameType.SURVIVAL);
            for (var item : new net.minecraft.world.item.Item[]{Items.WOODEN_PICKAXE, Items.BREAD, Items.OAK_BOAT, Items.LEATHER, Items.APPLE, Items.WOODEN_AXE})
                p.getInventory().add(new ItemStack(item));
            p.teleportTo(level, 0.3, -60, 2.6, Set.of(), 170, 10);
        });
        double t = OpeningClient.playing();
        if (CLIP) {
            if (shot == 0 && t >= CLIP_FROM - 1) {
                server.execute(() -> server.tickRateManager().setTickRate(4));
                shot = CLIP_FROM;
            }
            if (shot > 0 && t >= shot) {
                DevShots.shot(mc, String.format(Locale.ROOT, "clip-%05.2f", t));
                shot = t + 0.099;
            }
            return shot > 0 && t < 0 || tick > 6000;
        }
        if (next < AT.length && t >= AT[next]) {
            DevShots.shot(mc, String.format(Locale.ROOT, "opening-%02d-%04.1f", next + 1, t));
            next++;
        }
        if (tick > 85 && next == AT.length && t < 0) {
            DevShots.shot(mc, "opening-99-after");
            return ++next > AT.length + 1;
        }
        if (next > AT.length && ++next > AT.length + 10) return true;
        if (tick > 6000) {
            LogUtils.getLogger().error("Shots: the opening stopped at {}", t);
            return true;
        }
        return false;
    }

    /** A lake north of the Nest with a sandy bed, and hills round it. */
    static void shore(ServerLevel level) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = -48; x <= 48; x++) for (int z = -64; z <= 48; z++) {
            double pool = Math.hypot((x - 3) / 1.6, z + 22) - 19, ripple = Math.sin(x * 0.13) * Math.cos(z * 0.11) * 3 + Math.sin(x * 0.31 + z * 0.23);
            double d = Math.hypot(x, z + 12);
            int hill = (int) Math.max(0, (d - 40) * 0.45 + ripple * Math.min(1, d / 40));
            if (pool < 0) {
                level.setBlock(at.set(x, -61, z), Blocks.WATER.defaultBlockState(), 2);
                level.setBlock(at.set(x, -62, z), pool < -2 ? Blocks.WATER.defaultBlockState() : Blocks.SAND.defaultBlockState(), 2);
                level.setBlock(at.set(x, -63, z), pool < -5 ? Blocks.WATER.defaultBlockState() : Blocks.SAND.defaultBlockState(), 2);
                level.setBlock(at.set(x, -64, z), Blocks.BEDROCK.defaultBlockState(), 2);
            } else for (int y = 0; y < hill; y++) level.setBlock(at.set(x, -60 + y, z), y == hill - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
        }
        level.setBlock(NEST, Primordia.NEST.get().defaultBlockState(), 3);
    }
}

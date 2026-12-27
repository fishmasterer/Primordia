package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.moment.Opening;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.moment.OpeningArt;
import dev.primordia.neoforge.client.moment.OpeningClient;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.network.OpeningPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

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

    /** The moments the two hulls are compared at, and where that has got to: one hull after the other at each. */
    private static final double[] COMPARE = {13.4, 15.6, 17.2, 36.9, 38.8};
    private static int compared, waited, begun;

    /** Sets the client's own copy of the scene to a second of it and takes the picture some frames later. False when done. */
    private static boolean compare(Minecraft mc) {
        if (compared >= COMPARE.length * 2) return false;
        double t = COMPARE[compared / 2];
        boolean raider = compared % 2 == 0;
        if (waited++ % 5 == 0) {
            OpeningArt.fly(raider ? OpeningArt.RAIDER : OpeningArt.LARGE);
            OpeningClient.told(new OpeningPayload(mc.player.getId(), NEST, new Vec3(3.5, -60.1, -21.5), -63, false, true, (int) Math.round(t * 20), "Shots"));
        }
        if (waited < 14 || waited % 5 != 4) return true;
        DevShots.shot(mc, String.format(Locale.ROOT, "hull-%04.1f-%s", t, raider ? "raider" : "large"));
        waited = 0;
        if (++compared == COMPARE.length * 2) {
            OpeningArt.fly(OpeningArt.RAIDER);
            OpeningClient.told(OpeningPayload.over(mc.player.getId()));
        }
        return true;
    }

    static boolean run(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return true;
        var me = mc.player.getUUID();
        if (tick > 80 && compare(mc)) return false;
        if (compared > 0 && begun == 0) begun = tick + 20;
        boolean begin = tick == begun;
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
        if (next < AT.length && t >= AT[next]) {
            DevShots.shot(mc, String.format(Locale.ROOT, "opening-%02d-%04.1f", next + 1, t));
            next++;
        }
        if (begun > 0 && tick > begun + 5 && next == AT.length && t < 0) {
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
    private static void shore(ServerLevel level) {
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

package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerForm;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.function.Consumer;

/**
 * The Tide Pool as a Spawnling sees it ({@code -Pshots=pool}, and a part of {@code -Pshots=release}): the same spot in a
 * pool at steps 0, 2 and 5, a Shellmite as a shape and once met, the surface from below, and crawling out a few ticks
 * apart. It puts the player's own body, progress and game mode back when it is done.
 */
final class PoolShots {
    private PoolShots() {}

    /** The pool's middle, high over the land, and the half-width and depth of its water. */
    private static final BlockPos AT = new BlockPos(400, 180, 400);
    private static final int HALF = 24, DEEP = 8;

    private static PlayerForm form;
    private static EvolutionData evolution;
    private static GameType mode;
    private static Vec3 from;

    static boolean run(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return true;
        var me = mc.player.getUUID();
        Consumer<Consumer<ServerPlayer>> onServer = job -> server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            if (p == null) return;
            try {
                job.accept(p);
            } catch (RuntimeException e) {
                LogUtils.getLogger().error("Shots: the Tide Pool scene at tick {}", tick, e);
            }
        });
        switch (tick) {
            case 10 -> onServer.accept(p -> {
                form = Forms.get(p);
                evolution = Evolution.get(p);
                mode = p.gameMode.getGameModeForPlayer();
                from = p.position();
                p.serverLevel().setDayTime(6000);
                p.setGameMode(GameType.CREATIVE); // nothing hunts or dries out a creative player
                p.teleportTo(p.serverLevel(), AT.getX(), AT.getY() + 3, AT.getZ(), Set.of(), 0, 30);
            });
            case 50 -> onServer.accept(p -> dig(p.serverLevel()));
            case 90 -> onServer.accept(p -> {
                if (!TidePool.startInSea(p, AT)) LogUtils.getLogger().warn("Shots: no pool to start in");
                grow(p, 0);
            });
            // The first look is long enough for the eyes to get used to the water.
            case 330 -> DevShots.shot(mc, "pool-1-hatchling");
            case 332 -> onServer.accept(p -> swimmer(p, Kind.SHELLMITE, 8));
            case 350 -> DevShots.shot(mc, "pool-2-a-shape-in-the-murk");
            case 352 -> onServer.accept(p -> swimmer(p, Kind.SHELLMITE, 2.2));
            case 420 -> DevShots.shot(mc, "pool-3-met");
            case 422 -> {
                LogUtils.getLogger().info("Shots: the News page after meeting it: {}", ClientNews.entries().stream().map(n -> n.title().getString()).toList());
                onServer.accept(p -> grow(p, 2));
            }
            case 560 -> DevShots.shot(mc, "pool-4-step-2");
            case 562 -> onServer.accept(p -> grow(p, TidePoolRules.STEPS));
            case 800 -> DevShots.shot(mc, "pool-5-full-size");
            case 802 -> onServer.accept(p -> p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() - 2, AT.getZ() + 0.5, Set.of(), 0, -60));
            case 860 -> DevShots.shot(mc, "pool-6-the-surface-from-below");
            case 862 -> onServer.accept(p -> p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() + 1, AT.getZ() + HALF + 3.5, Set.of(), 180, 5));
            case 880 -> onServer.accept(p -> {
                if (!TidePool.crawlAshore(p)) LogUtils.getLogger().warn("Shots: it did not crawl ashore");
            });
            case 885 -> DevShots.shot(mc, "pool-7-crawling-out-light");
            case 905 -> DevShots.shot(mc, "pool-8-crawling-out-breath");
            case 960 -> DevShots.shot(mc, "pool-9-crawling-out-title");
            case 1060 -> DevShots.shot(mc, "pool-10-recap-card");
            case 1070 -> onServer.accept(p -> {
                fill(p.serverLevel(), HALF + 6, -DEEP - 1, 4, Blocks.AIR);
                if (form == null) return;
                p.setData(Primordia.FORM, form);
                Evolution.set(p, evolution);
                Forms.applyStats(p);
                p.refreshDimensions();
                Forms.sync(p);
                p.setGameMode(mode);
                p.teleportTo(p.serverLevel(), from.x, from.y, from.z, Set.of(), 0, 0);
            });
            case 1100 -> {
                return true;
            }
            default -> { }
        }
        return false;
    }

    /** A box of sand with water in it, some weeds, and a shore all round. */
    private static void dig(ServerLevel level) {
        fill(level, HALF + 6, -DEEP - 1, 0, Blocks.SAND);
        fill(level, HALF, -DEEP, 0, Blocks.WATER);
        for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++)
            if (Math.floorMod(x * 31 + z * 17, 7) == 0) level.setBlock(AT.offset(x, -DEEP, z), Blocks.SEAGRASS.defaultBlockState(), 2);
    }

    private static void fill(ServerLevel level, int half, int low, int high, net.minecraft.world.level.block.Block block) {
        for (BlockPos b : BlockPos.betweenClosed(AT.offset(-half, low, -half), AT.offset(half, high, half))) level.setBlock(b, block.defaultBlockState(), 2);
    }

    /** To a growth step, near the bottom and looking along it. */
    private static void grow(ServerPlayer p, int step) {
        clear(p);
        TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.growthFor(step)));
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        TidePool.syncProgress(p);
        p.getAbilities().flying = true; // so it hangs where it is put
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() - DEEP + 1.2, AT.getZ() + 0.5, Set.of(), 0, 5);
    }

    private static void clear(ServerPlayer p) {
        p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, new AABB(AT).inflate(HALF * 2)).forEach(net.minecraft.world.entity.Entity::discard);
    }

    /** One of a kind, held still this far in front of the player. */
    private static void swimmer(ServerPlayer p, Kind kind, double off) {
        clear(p);
        MicroSwimmer m = MicroSwimmer.create(p.serverLevel(), p.getEyePosition().add(0, -0.1, off), kind);
        m.setNoAi(true);
        m.setNoGravity(true);
        p.serverLevel().addFreshEntity(m);
    }
}

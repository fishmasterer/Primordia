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
import dev.primordia.neoforge.debug.PoolScenes;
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
 * pool at steps 0, 2 and 5 and at night, a Shellmite as a shape and once met, the surface from below, and crawling out a few ticks
 * apart. It puts the player's own body, progress and game mode back when it is done.
 */
final class PoolShots {
    private PoolShots() {}

    /** The pool's middle, high over the land, and the half-width and depth of its water. */
    static final BlockPos AT = PoolScenes.AT;
    private static final int HALF = PoolScenes.HALF, DEEP = PoolScenes.DEEP;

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
            // The views of the sea itself are taken without the screen's own furniture.
            case 320, 550, 700 -> mc.options.hideGui = true;
            case 335, 565, 958 -> mc.options.hideGui = false;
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
            case 690 -> DevShots.shot(mc, "pool-5a-full-size-screen");
            case 740 -> DevShots.shot(mc, "pool-5-full-size");
            case 742 -> onServer.accept(p -> p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() - 5.5, AT.getZ() - 1.5, Set.of(), 0, -18));
            case 800 -> DevShots.shot(mc, "pool-5b-full-size-towards-the-shore");
            case 802 -> onServer.accept(p -> p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() - 2, AT.getZ() + 0.5, Set.of(), 0, -60));
            case 840 -> DevShots.shot(mc, "pool-6-the-surface-from-below");
            case 841 -> onServer.accept(p -> {
                p.serverLevel().setDayTime(18000);
                grow(p, 0);
            });
            case 860 -> {
                DevShots.shot(mc, "pool-6b-night");
                PoolPasser.start(mc.player, false, Math.PI / 2);
            }
            case 900 -> DevShots.shot(mc, "pool-6c-a-shoal-passing");
            case 901 -> PoolPasser.start(mc.player, true, Math.PI / 2);
            case 955 -> DevShots.shot(mc, "pool-6d-something-big-passing");
            case 961 -> onServer.accept(p -> {
                p.serverLevel().setDayTime(6000);
                TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.growthFor(TidePoolRules.STEPS)));
                Forms.applyStats(p);
                p.refreshDimensions();
                Forms.sync(p);
                TidePool.syncProgress(p);
            });
            case 962 -> onServer.accept(p -> p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() + 1, AT.getZ() + HALF + 3.5, Set.of(), 180, 5));
            case 980 -> onServer.accept(p -> {
                if (!TidePool.crawlAshore(p)) LogUtils.getLogger().warn("Shots: it did not crawl ashore");
            });
            case 983 -> DevShots.shot(mc, "pool-6e-breaking-the-surface");
            case 988 -> DevShots.shot(mc, "pool-7-crawling-out-light");
            case 1005 -> DevShots.shot(mc, "pool-8-crawling-out-breath");
            case 1060 -> DevShots.shot(mc, "pool-9-crawling-out-title");
            case 1160 -> DevShots.shot(mc, "pool-10-recap-card");
            case 1170 -> onServer.accept(p -> {
                PoolScenes.fill(p.serverLevel(), HALF + 6, -DEEP - 2, 4, Blocks.AIR);
                if (form == null) return;
                p.setData(Primordia.FORM, form);
                Evolution.set(p, evolution);
                Forms.applyStats(p);
                p.refreshDimensions();
                Forms.sync(p);
                p.setGameMode(mode);
                p.teleportTo(p.serverLevel(), from.x, from.y, from.z, Set.of(), 0, 0);
            });
            case 1200 -> {
                return true;
            }
            default -> { }
        }
        return false;
    }

    static void dig(ServerLevel level) { PoolScenes.dig(level); }

    /** To a growth step, near the bottom and looking along it. */
    static void grow(ServerPlayer p, int step) {
        clear(p);
        TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.growthFor(step)));
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        TidePool.syncProgress(p);
        p.getAbilities().flying = true; // so it hangs where it is put
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() - DEEP + 0.45, AT.getZ() + 0.5, Set.of(), 0, 0);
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

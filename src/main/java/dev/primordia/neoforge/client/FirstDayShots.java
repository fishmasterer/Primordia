package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.start.StartValley.Found;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.moment.OpeningClient;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.start.StartWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.util.function.BiConsumer;

/**
 * A new player's day as a human ({@code -Pshots=firstday}): waking on the ledge, the star over the valley, the ship at noon with its shadow, the dusk it
 * comes down in, its light at night, and what it does when they choose.
 */
final class FirstDayShots {
    private FirstDayShots() {}

    private static final int DAY = 24_000;
    private static long clock = -1;
    private static BlockPos nest;

    private static void server(Minecraft mc, BiConsumer<ServerPlayer, Found> what) {
        IntegratedServer s = mc.getSingleplayerServer();
        s.execute(() -> StartWorld.valley(s.overworld()).ifPresentOrElse(f -> what.accept(s.getPlayerList().getPlayer(mc.player.getUUID()), f),
                () -> LogUtils.getLogger().error("Shots: this seed has no start valley")));
    }

    /** Looks from beside the Nest spot, {@code back} blocks landward of it, at a point over it. */
    private static void look(Minecraft mc, long time, double back, double up, double over) {
        server(mc, (p, f) -> {
            p.serverLevel().setDayTime(time);
            double dx = f.start().x() - f.nest().x(), dz = f.start().z() - f.nest().z(), far = Math.hypot(dx, dz);
            double x = f.nest().x() + 0.5 + dx / far * back, z = f.nest().z() + 0.5 + dz / far * back;
            int y = Math.max(f.nest().y(), p.serverLevel().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z)));
            CivShotsWorld.view(p, x, y + up, z, f.nest().x() + 0.5, f.nest().y() + over, f.nest().z() + 0.5);
        });
    }

    private static void ledge(Minecraft mc, long time) {
        server(mc, (p, f) -> {
            p.serverLevel().setDayTime(time);
            StartWorld.stand(p, p.serverLevel(), f);
        });
    }

    static void tick(Minecraft mc, int tick) {
        if (tick == 1) {
            mc.getWindow().setWindowed(1708, 960);
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            server(mc, (p, f) -> p.setGameMode(GameType.SURVIVAL));
        }
        mc.player.getInventory().selected = 8;
        if (clock >= 0) {
            clock += 4;
            long now = clock;
            server(mc, (p, f) -> p.serverLevel().setDayTime(now));
        }
        switch (tick) {
            case 18 -> DevShots.shot(mc, "day-01-eyes-open");
            case 82 -> DevShots.shot(mc, "day-02-last-day");
            case 190 -> DevShots.shot(mc, "day-03-dawn-goal");
            case 192 -> mc.options.fov().set(30);
            case 200 -> DevShots.shot(mc, "day-04-dawn-star-near");
            case 202 -> {
                mc.options.fov().set(70);
                server(mc, (p, f) -> {
                    p.getInventory().add(new ItemStack(Items.STICK, 2));
                    p.getInventory().add(new ItemStack(Items.WHEAT_SEEDS, 2));
                });
            }
            case 230 -> DevShots.shot(mc, "day-05-it-answers");
            case 240 -> ledge(mc, DAY + 2600);
            case 340 -> DevShots.shot(mc, "day-06-morning");
            case 345 -> server(mc, (p, f) -> {
                p.setGameMode(GameType.CREATIVE);
                p.serverLevel().setDayTime(DAY + 5900);
                CivShotsWorld.view(p, f.nest().x() - 4, f.nest().y() + 42, f.nest().z() + 34, f.nest().x() - 4, f.nest().y(), f.nest().z());
            });
            case 470 -> DevShots.shot(mc, "day-07-noon-shadow");
            case 475 -> {
                server(mc, (p, f) -> p.setGameMode(GameType.SURVIVAL));
                look(mc, DAY + 5850, 22, 1, 150);
            }
            case 560 -> DevShots.shot(mc, "day-08-noon-above");
            case 565 -> ledge(mc, DAY + 11_750);
            case 660 -> clock = DAY + 11_750;
            case 760 -> DevShots.shot(mc, "day-09-dusk-starts-down");
            case 860 -> DevShots.shot(mc, "day-10-dusk-coming");
            case 940 -> DevShots.shot(mc, "day-11-dusk-lights-run");
            case 1032 -> DevShots.shot(mc, "day-12-dusk-beam");
            case 1035 -> {
                clock = -1;
                look(mc, DAY + 13_400, 24, 2, 15);
            }
            case 1100 -> DevShots.shot(mc, "day-13-beam-from-the-shore");
            case 1105 -> look(mc, DAY + 17_000, 17, 1, 9);
            case 1190 -> DevShots.shot(mc, "day-14-night");
            case 1195 -> look(mc, DAY + 17_000, 1.5, 0.2, 40);
            case 1270 -> DevShots.shot(mc, "day-15-under-it");
            case 1275 -> server(mc, (p, f) -> {
                ServerLevel level = p.serverLevel();
                nest = new BlockPos(f.nest().x(), f.nest().y(), f.nest().z());
                level.setBlock(nest, Primordia.NEST.get().defaultBlockState(), 3);
                p.awardStat(Stats.CUSTOM.get(Stats.SWIM_ONE_CM), 40_000);
                p.getInventory().add(new ItemStack(Items.OAK_LOG, 3));
                CivShotsWorld.view(p, nest.getX() + 0.5, nest.getY(), nest.getZ() + 3.5, nest.getX() + 0.5, nest.getY() + 0.4, nest.getZ() + 0.5);
                level.getBlockState(nest).useWithoutItem(level, p, new net.minecraft.world.phys.BlockHitResult(nest.getCenter(), net.minecraft.core.Direction.UP, nest, false));
            });
            case 1300 -> DevShots.shot(mc, "day-16-the-choice");
            case 1302 -> mc.setScreen(null);
            case 1330 -> DevShots.shot(mc, "day-17-nest-in-the-light");
            case 1335 -> server(mc, (p, f) -> NestBlock.chooseHatch(p, nest, true, Opening.Length.FULL));
            case 1346 -> DevShots.shot(mc, "day-18-it-goes-dark");
            case 1375 -> DevShots.shot(mc, "day-19-opening-up");
            case 1425 -> DevShots.shot(mc, "day-20-opening-light");
            case 1440 -> LogUtils.getLogger().info("Shots: the opening is at {}", OpeningClient.playing());
            case 1450 -> mc.stop();
            default -> {}
        }
    }
}

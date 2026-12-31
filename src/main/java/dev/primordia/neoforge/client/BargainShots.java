package dev.primordia.neoforge.client;

import dev.primordia.neoforge.civ.rival.Bargains;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** {@code -Pshots=bargain}: the test menu's bargaining table as a deal changes, at the usual size and at the smallest, 320 by 240. */
final class BargainShots {
    private BargainShots() {}

    /** The server has done what it was last asked. */
    private static final AtomicBoolean DONE = new AtomicBoolean(true);
    private static int at;

    static void tick(Minecraft mc, int tick) {
        if (tick < 40 || !DONE.get() || mc.getSingleplayerServer() == null) return;
        switch (at++) {
            case 0 -> {
                mc.getWindow().setWindowed(1708, 960);
                mc.options.guiScale().set(4);
                mc.resizeDisplay();
                mc.player.connection.sendCommand("primordia test try bargain fresh");
                ask(mc, p -> {});
            }
            case 210 -> ask(mc, BargainShots::open);
            case 231 -> clear(mc);
            case 232 -> DevShots.shot(mc, "bargain-1-empty");
            case 235 -> lay(mc, "short");
            case 265 -> DevShots.shot(mc, "bargain-2-short");
            case 268 -> lay(mc, "fair");
            case 298 -> DevShots.shot(mc, "bargain-3-fair");
            case 301 -> lay(mc, "ask");
            case 331 -> DevShots.shot(mc, "bargain-4-ask-for");
            case 334 -> {
                mc.getWindow().setWindowed(1280, 960);
                mc.resizeDisplay();
            }
            case 344 -> {
                mc.resizeDisplay(); // the window has its new size only now
                lay(mc, "short");
            }
            case 374 -> {
                clear(mc);
                DevShots.shot(mc, "bargain-5-smallest");
            }
            case 377 -> {
                mc.setScreen(null);
                ask(mc, Bargains::forTestsDemand);
            }
            case 380 -> ask(mc, BargainShots::open);
            case 395 -> lay(mc, "tribute");
            case 425 -> DevShots.shot(mc, "bargain-6-tribute");
            case 430 -> {
                mc.setScreen(null);
                mc.getWindow().setWindowed(1708, 960);
                mc.resizeDisplay();
                ask(mc, BargainShots::buy);
            }
            case 460 -> {
                clear(mc);
                DevShots.shot(mc, "bargain-7-buy-a-city");
            }
            case 465 -> mc.stop();
            default -> {}
        }
    }

    private static void lay(Minecraft mc, String what) {
        if (mc.screen instanceof BargainScreen s) s.forShots(what);
    }

    private static void clear(Minecraft mc) {
        mc.getToasts().clear();
    }

    private static void open(ServerPlayer p) {
        for (Entity e : p.serverLevel().getAllEntities()) if (Bargains.forTestsOpen(p, e)) return;
    }

    private static void buy(ServerPlayer p) {
        for (Entity e : p.serverLevel().getAllEntities()) if (dev.primordia.neoforge.civ.rival.CityTalk.forTestsOffer(p, e)) return;
    }

    private static void ask(Minecraft mc, Consumer<ServerPlayer> act) {
        var server = mc.getSingleplayerServer();
        var me = mc.player.getUUID();
        DONE.set(false);
        server.execute(() -> server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 2, () -> {
            try {
                act.accept(server.getPlayerList().getPlayer(me));
            } finally {
                DONE.set(true);
            }
        })));
    }
}

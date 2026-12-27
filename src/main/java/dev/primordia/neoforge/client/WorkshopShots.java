package dev.primordia.neoforge.client;

import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.rival.Workshops;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** {@code -Pshots=workshop}: the market keeper's pages about workshops, at the usual size and at the smallest, 320 by 240. */
final class WorkshopShots {
    private WorkshopShots() {}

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
                mc.player.connection.sendCommand("primordia test try workshops fresh");
                ask(mc, p -> {});
            }
            case 210 -> press(mc, CityTalk.BACK);
            case 231 -> shot(mc, "workshop-1-keeper");
            case 234 -> press(mc, CityTalk.WORKSHOP);
            case 255 -> shot(mc, "workshop-2-kinds");
            case 258 -> press(mc, CityTalk.WORKSHOP + ":buy:LEATHER");
            case 262 -> ask(mc, p -> Workshops.forTestsDawn(p.server));
            case 266 -> press(mc, CityTalk.WORKSHOP);
            case 287 -> shot(mc, "workshop-3-own");
            case 290 -> {
                mc.getWindow().setWindowed(1280, 960);
                mc.resizeDisplay();
            }
            case 300 -> {
                mc.resizeDisplay(); // the window has its new size only now
                press(mc, CityTalk.WORKSHOP + ":change");
            }
            case 330 -> shot(mc, "workshop-4-smallest");
            case 340 -> mc.stop();
            default -> {}
        }
    }

    private static void shot(Minecraft mc, String name) {
        mc.getToasts().clear();
        DevShots.shot(mc, name);
    }

    /** Presses a button of the nearest market keeper's. */
    private static void press(Minecraft mc, String action) {
        ask(mc, p -> {
            for (Entity e : p.serverLevel().getAllEntities())
                if (RivalCityWorld.KEEPER.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) {
                    if (e.distanceTo(p) > 5) p.teleportTo(e.getX() + 2, e.getY(), e.getZ());
                    CityTalk.act(p, e.getId(), action);
                    return;
                }
        });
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

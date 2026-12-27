package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.rival.MarketDesk;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** {@code -Pshots=market}: the test menu's City prices, then its keeper's talk and Market at the usual size and at the smallest, 320 by 240. */
final class MarketShots {
    private MarketShots() {}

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
                mc.player.connection.sendCommand("primordia test try city_prices fresh");
                ask(mc, p -> {});
            }
            case 200 -> ask(mc, p -> { for (Item i : List.of(Items.COAL, Items.OAK_LOG, Items.HONEYCOMB, Items.STRING, Items.LEATHER)) p.getInventory().add(new ItemStack(i, 48)); });
            case 210 -> ask(mc, MarketShots::open);
            case 238 -> clear(mc);
            case 240 -> DevShots.shot(mc, "market-1-empty");
            case 241 -> { if (mc.screen instanceof MarketScreen s) s.forShots(); }
            case 254 -> DevShots.shot(mc, "market-2-trade");
            case 255 -> {
                mc.setScreen(null);
                ask(mc, p -> RivalCities.townOf(p.server, p.getUUID()).ifPresent(t -> {
                    for (RivalCity c : RivalCityData.get(p.server).all()) MarketDesk.forTestsSaw(p, c, t);
                }));
            }
            case 260 -> ask(mc, MarketShots::open);
            case 266 -> { if (mc.screen instanceof MarketScreen s) s.forShots(); }
            case 278 -> clear(mc);
            case 280 -> DevShots.shot(mc, "market-3-seen-elsewhere");
            case 281 -> { if (mc.screen instanceof MarketScreen s) s.forShotsOrders(); }
            case 283 -> DevShots.shot(mc, "market-5-orders");
            case 285 -> {
                mc.getWindow().setWindowed(1280, 960);
                mc.resizeDisplay();
            }
            case 295 -> {
                mc.resizeDisplay(); // the window has its new size only now
                clear(mc);
                if (mc.screen instanceof MarketScreen s) s.forShots();
            }
            case 309 -> DevShots.shot(mc, "market-4-smallest");
            case 310 -> { if (mc.screen instanceof MarketScreen s) s.forShotsOrders(); }
            case 314 -> DevShots.shot(mc, "market-6-orders-smallest");
            case 315 -> mc.stop();
            default -> {}
        }
    }

    private static void clear(Minecraft mc) {
        mc.getToasts().clear();
    }

    private static void open(ServerPlayer p) {
        Entity keeper = null;
        for (Entity e : p.serverLevel().getAllEntities()) if (RivalCityWorld.KEEPER.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) keeper = e;
        MarketDesk.forTestsOpen(p, keeper == null ? p : keeper);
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

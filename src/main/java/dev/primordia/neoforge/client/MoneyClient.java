package dev.primordia.neoforge.client;

import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.MoneyPayloads;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** What the client knows of its own purse: the balance the server last sent, shown on the HUD for a moment when it changes. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class MoneyClient {
    private MoneyClient() {}

    /** How long a change stays on the HUD, in milliseconds. */
    private static final long SHOWN = 4000;

    private static int balance, moved;
    private static long movedAt;

    static int balance() {
        return balance;
    }

    static void clear() {
        balance = moved = 0;
    }

    public static void balance(MoneyPayloads.Balance msg) {
        long now = Util.getMillis();
        // Moves close together are shown as one.
        moved = msg.moved() == 0 ? 0 : (now - movedAt < SHOWN ? moved : 0) + msg.moved();
        movedAt = now;
        balance = msg.balance();
    }

    public static void show(MoneyPayloads.Show msg) {
        if (Minecraft.getInstance().screen instanceof MoneyScreen open) open.refresh(msg.screen());
        else if (msg.open()) MoneyScreen.open(msg.screen());
    }

    /** Whether money means anything to this player yet: they are in Civilization or Voyage, or have some. */
    static boolean used() {
        var player = Minecraft.getInstance().player;
        return balance > 0 || player != null && (Stage.VOYAGE.equals(Forms.get(player).stage()) || Stage.CIVILIZATION.equals(Forms.get(player).stage()));
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "money"), MoneyClient::hud);
    }

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (moved == 0 || mc.options.hideGui || Util.getMillis() - movedAt > SHOWN) return;
        Font font = Tidepool.font();
        String all = Tidepool.money(balance), by = (moved > 0 ? "+" : "") + Tidepool.number(moved);
        int w = font.width(all) + font.width(by) + 18, x = g.guiWidth() - w - 6, y = g.guiHeight() * 2 / 3;
        Tidepool.hudPanel(g, x, y, w, 16);
        g.drawString(font, by, x + 6, y + 4, moved > 0 ? Tidepool.GOOD : Tidepool.BAD_LIGHT, false);
        g.drawString(font, all, x + 12 + font.width(by), y + 4, Tidepool.TEXT, false);
    }
}

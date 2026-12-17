package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.neoforge.network.WhistleOrderPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Bone Whistle's radial (whistle-orders-design.md): held open by the Orders key, the order under the mouse is
 * given when the key is let go (or on a click). Letting go in the middle gives nothing. The game doesn't pause.
 */
public class WhistleOrdersScreen extends Screen {
    static final int RING = 70, DEAD = 18;
    private int hovered = -1;

    public WhistleOrdersScreen() {
        super(Component.translatable("key.primordia.orders"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // No dimming: you still see what you're pointing at.
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int cx = width / 2, cy = height / 2;
        WhistleRules.Order[] orders = WhistleRules.Order.values();
        hovered = WhistleRules.wedge(mouseX - cx, mouseY - cy, orders.length, DEAD);
        for (int i = 0; i < orders.length; i++) {
            double a = Math.toRadians(i * 360.0 / orders.length);
            int x = cx + (int) Math.round(Math.sin(a) * RING), y = cy - (int) Math.round(Math.cos(a) * RING);
            String label = orders[i].label;
            int w = font.width(label);
            boolean on = i == hovered;
            g.fill(x - w / 2 - 4, y - 7, x + w / 2 + 4, y + 7, on ? 0xC0B08020 : 0x90000000);
            g.drawCenteredString(font, label, x, y - 4, on ? 0xFFFFFFFF : 0xFFD8D0B0);
        }
        g.drawCenteredString(font, Component.translatable("primordia.ui.whistle.hint"), cx, cy + RING + 18, 0xFFB0B0B0);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (PlayerFormClient.ORDERS.matches(keyCode, scanCode)) {
            give();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hovered = WhistleRules.wedge(mouseX - width / 2.0, mouseY - height / 2.0, WhistleRules.Order.values().length, DEAD);
        give();
        return true;
    }

    private void give() {
        if (hovered >= 0) PacketDistributor.sendToServer(new WhistleOrderPayload(hovered));
        onClose();
    }
}

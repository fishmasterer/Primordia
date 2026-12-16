package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * An invisible, focusable stand-in for a card the screen draws itself (Nest actions, hatch choices). It makes the card
 * reachable with Tab and the arrow keys, Enter presses it, and Controlify's controller navigation and virtual-mouse
 * snapping find it like any vanilla button. The screen still draws the card; it asks {@link #isFocused()} to highlight it.
 */
public class FocusCard extends net.minecraft.client.gui.components.AbstractButton {
    private final Runnable action;

    public FocusCard(Tidepool.Rect r, Component name, Runnable action) {
        super(r.x(), r.y(), r.w(), r.h(), name);
        this.action = action;
    }

    @Override
    public void onPress() {
        action.run();
    }

    /** Drawn by the screen. */
    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }

    /** True when the card should be drawn lit: under the mouse, or focused from the keyboard or a controller. */
    public boolean lit(double mouseX, double mouseY) {
        return active && (isFocused() || isMouseOver(mouseX, mouseY));
    }
}

package dev.primordia.neoforge.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * A Tidepool button: carved stone with a gilt hover edge, or a gilded face for the one primary action on a screen
 * (Save, Evolve, Hatch). Use it exactly like a vanilla button:
 * {@code addRenderableWidget(TidepoolButton.of("Save", b -> save(), x, y, 80).primary())}.
 */
public class TidepoolButton extends Button {
    private boolean primary;

    protected TidepoolButton(int x, int y, int w, int h, Component message, OnPress onPress) {
        super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
    }

    public static TidepoolButton of(String text, OnPress onPress, int x, int y, int w) {
        return new TidepoolButton(x, y, w, Tidepool.BUTTON_H, Component.literal(text), onPress);
    }

    public static TidepoolButton of(Component text, OnPress onPress, int x, int y, int w, int h) {
        return new TidepoolButton(x, y, w, h, text, onPress);
    }

    /** A drop-in for {@code Button.builder} (named tide, since Button already has builder): same calls, builds a TidepoolButton. */
    public static Builder tide(Component text, OnPress onPress) {
        return new Builder(text, onPress);
    }

    public static final class Builder {
        private final Component text;
        private final OnPress onPress;
        private int x, y, w = 150, h = Tidepool.BUTTON_H;
        private net.minecraft.client.gui.components.Tooltip tooltip;
        private boolean primary;

        Builder(Component text, OnPress onPress) {
            this.text = text;
            this.onPress = onPress;
        }

        public Builder bounds(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; return this; }

        public Builder pos(int x, int y) { this.x = x; this.y = y; return this; }

        public Builder size(int w, int h) { this.w = w; this.h = h; return this; }

        public Builder width(int w) { this.w = w; return this; }

        public Builder tooltip(net.minecraft.client.gui.components.Tooltip t) { this.tooltip = t; return this; }

        public Builder primary() { this.primary = true; return this; }

        public TidepoolButton build() {
            TidepoolButton b = new TidepoolButton(x, y, w, h, text, onPress);
            b.setTooltip(tooltip);
            b.primary = primary;
            return b;
        }
    }

    /** Marks this the screen's primary action: sand face, dark text. */
    public TidepoolButton primary() {
        primary = true;
        return this;
    }

    public boolean isPrimary() {
        return primary;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        boolean hot = isHoveredOrFocused();
        String sprite;
        if (!active) sprite = "button_disabled";
        else if (primary) sprite = hot ? "button_primary_hover" : "button_primary";
        else sprite = hot ? "button_hover" : "button";
        g.blitSprite(Tidepool.sprite(sprite), getX(), getY(), getWidth(), getHeight());
        var font = Minecraft.getInstance().font;
        int colour = !active ? Tidepool.FAINT : primary ? 0xFF2A2214 : hot ? Tidepool.GILT : Tidepool.TEXT;
        String text = Tidepool.fit(font, getMessage().getString(), getWidth() - 8);
        int tx = getX() + (getWidth() - font.width(text)) / 2, ty = getY() + (getHeight() - 8) / 2;
        g.drawString(font, text, tx, ty, colour, !primary && active);
    }
}

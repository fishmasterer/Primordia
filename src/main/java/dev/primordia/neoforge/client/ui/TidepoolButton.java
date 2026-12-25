package dev.primordia.neoforge.client.ui;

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
    private Theme theme = Theme.STONE;
    /** A DNA cost shown right-aligned with the DNA icon (or a lock when inactive); -1 for none. */
    private int cost = -1;
    /** A sprite drawn before the label, and its size; "" for none. */
    private String icon = "";
    private int iconSize;

    protected TidepoolButton(int x, int y, int w, int h, Component message, OnPress onPress) {
        super(x, y, w, h, message, onPress, DEFAULT_NARRATION);
    }

    /** The palette's click (cohesion step 10), not vanilla's: every Primordia button sounds like Primordia. */
    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {
        Tidepool.click();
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
        private int cost = -1;
        private Theme theme = Theme.STONE;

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

        /** Draws the button in a menu skin's sprites and colours. */
        public Builder theme(Theme t) { this.theme = t; return this; }

        /** Shows a DNA cost on the right (part palettes); inactive buttons show a lock instead. */
        public Builder cost(int dna) { this.cost = dna; return this; }

        public TidepoolButton build() {
            TidepoolButton b = new TidepoolButton(x, y, w, h, text, onPress);
            b.setTooltip(tooltip);
            b.primary = primary;
            b.cost = cost;
            b.theme = theme;
            return b;
        }
    }

    /** Marks this the screen's primary action: sand face, dark text. */
    public TidepoolButton primary() {
        primary = true;
        return this;
    }

    /** Draws this button in a menu skin's sprites and colours. */
    public TidepoolButton theme(Theme t) {
        theme = t;
        return this;
    }

    /** Draws a square kit sprite ({@code "nest_evolve"}, {@code "icon_role_idle"}) before the label. */
    public TidepoolButton icon(String sprite, int size) {
        icon = sprite;
        iconSize = size;
        return this;
    }

    /** Turns the primary face on or off, for a button that is the screen's main action only some of the time. */
    public TidepoolButton primary(boolean on) {
        primary = on;
        return this;
    }

    public boolean isPrimary() {
        return primary;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        boolean hot = isHoveredOrFocused();
        boolean stone = theme == Theme.STONE;
        theme.button(g, getX(), getY(), getWidth(), getHeight(), !active ? 3 : hot ? 1 : 0, primary);
        var font = Tidepool.font();
        int colour = stone
                ? (!active ? Tidepool.FAINT : primary ? 0xFF2A2214 : hot ? Tidepool.GILT : Tidepool.TEXT)
                : theme.buttonText(primary, active);
        boolean shadow = stone && active && !primary;
        int ty = getY() + (getHeight() - 7) / 2;
        if (cost >= 0) {
            // Palette row: name on the left, cost (or a lock) on the right.
            String c = String.valueOf(cost);
            int right = getX() + getWidth() - 5;
            int reserved;
            if (active) {
                g.drawString(font, c, right - font.width(c), ty, theme.dna(), shadow);
                Tidepool.icon(g, "dna", right - font.width(c) - 11, ty - 1);
                reserved = font.width(c) + 14;
            } else {
                Tidepool.icon(g, "lock", right - 9, ty - 1);
                reserved = 13;
            }
            g.drawString(font, Tidepool.fit(font, getMessage().getString(), getWidth() - 10 - reserved), getX() + 5, ty, colour, shadow);
            return;
        }
        // A word that only just fits is shown whole, not cut to keep the margin.
        String text = getMessage().getString();
        int room = getWidth() - (icon.isEmpty() ? 0 : iconSize + 3);
        if (font.width(text) > room - 2) text = Tidepool.fit(font, text, room - 8);
        int tx = getX() + (getWidth() - font.width(text)) / 2;
        if (!icon.isEmpty()) {
            tx += (iconSize + 3) / 2;
            g.blitSprite(Tidepool.sprite(icon), tx - iconSize - 3, getY() + (getHeight() - iconSize) / 2, iconSize, iconSize);
        }
        g.drawString(font, text, tx, ty, colour, shadow);
    }
}

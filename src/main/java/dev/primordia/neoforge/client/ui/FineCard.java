package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/** One of a few choices side by side in the thin style ({@link Fine}): its name, the number it moves, and a line about it. The chosen one has a gold rim. */
public final class FineCard extends Button {
    public static final int HIGH = 27;
    private static final int DARK = 0xE6271A10, RIM = 0xFF6E5638, GOLD = 0xFFF2C75C, NAME = 0xFFFFFAEA, SOFT = 0xFFC9B894, DIM = 0xFF8A7258;
    private final String moves, under;
    private final int colour;
    private final boolean on, can;
    private double fx, fy, wide;

    /** @param moves the number, in {@code colour}; {@code can} is false for one that nobody could do now, which can still be looked at */
    public FineCard(String name, String moves, int colour, String under, boolean on, boolean can, Runnable run) {
        super(0, 0, 0, 0, Component.literal(name), b -> run.run(), n -> Component.literal(name + ". " + moves + ". " + under));
        this.moves = moves;
        this.under = under;
        this.colour = colour;
        this.on = on;
        this.can = can;
    }

    /** Lays it out in fine pixels. */
    public FineCard at(double x, double y, double wide) {
        fx = x;
        fy = y;
        this.wide = wide;
        double unit = 1 / Fine.from(1);
        setX((int) Math.floor(x * unit));
        setY((int) Math.floor(y * unit));
        setWidth((int) Math.ceil(wide * unit));
        setHeight((int) Math.ceil(HIGH * unit));
        return this;
    }

    @Override
    public void playDownSound(SoundManager sounds) { Tidepool.click(); }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        try (Fine f = Fine.open(g)) {
            f.box(fx, fy, wide, HIGH, on ? GOLD : isHoveredOrFocused() ? SOFT : RIM);
            f.box(fx + 1, fy + 1, wide - 2, HIGH - 2, DARK);
            var font = Tidepool.font();
            String name = getMessage().getString();
            boolean beside = font.width(name) + font.width(moves) + 18 <= wide;
            f.say(Component.literal(name), fx + 6, fy + 4, on ? GOLD : can ? NAME : DIM, 0);
            if (beside) f.say(Component.literal(moves), fx + wide - 6, fy + 4, colour, 1);
            // A narrow window has room for the number or the line about it.
            boolean number = !beside && !moves.isEmpty();
            f.say(Component.literal(Tidepool.fit(font, number ? moves : under, (int) wide - 12)), fx + 6, fy + 15, number ? colour : can ? SOFT : DIM, 0);
        }
    }
}

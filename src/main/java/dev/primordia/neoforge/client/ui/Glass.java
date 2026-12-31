package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The galaxy map's own look (docs/ui-kit.md): dark glass the sky shows through, a hairline frame with gold corners, and
 * flat buttons with one gold one among them. All of it is drawn, with no sprites, so it is as sharp at any size.
 */
public final class Glass {
    private Glass() {}

    public static final int GOLD = 0xFFF2C14E, TEXT = 0xFFDCE6FA, BRIGHT = 0xFFFFFFFF, KIND = 0xFFA9C4F0, LABEL = 0xFF8CA4CC;
    private static final int LINE = 0x9DBEFF;

    public static void panel(GuiGraphics g, Tidepool.Rect r) {
        int x = r.x(), y = r.y(), w = r.w(), h = r.h();
        g.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, 0xCC060914, 0xE1060914);
        frame(g, x, y, w, h, 0x4D8FB0F0);
        int tick = Math.min(7, Math.min(w, h) / 3);
        for (int cx : new int[]{0, 1}) for (int cy : new int[]{0, 1}) {
            int px = cx == 0 ? x : x + w - 1, py = cy == 0 ? y : y + h - 1;
            g.fill(cx == 0 ? px : px - tick + 1, py, cx == 0 ? px + tick : px + 1, py + 1, GOLD);
            g.fill(px, cy == 0 ? py + 1 : py - tick + 1, px + 1, cy == 0 ? py + tick : py, GOLD);
        }
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int argb) {
        g.fill(x + 1, y, x + w - 1, y + 1, argb);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, argb);
        g.fill(x, y + 1, x + 1, y + h - 1, argb);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    /** A hairline under a heading, fading to the right. */
    public static void rule(GuiGraphics g, int x, int y, int w) {
        int parts = 16;
        for (int i = 0; i < parts; i++) g.fill(x + w * i / parts, y, x + w * (i + 1) / parts, y + 1, (int) (255 * (0.5 * (1 - i / (double) parts) + 0.08)) << 24 | LINE);
    }

    /** A faint one, the same all along. */
    public static void hairline(GuiGraphics g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 1, 0x29000000 | LINE);
    }

    /** Pips for what a tank holds, drawn from x; returns where they end. */
    public static int pips(GuiGraphics g, int x, int y, int full, int of, int room) {
        int step = Math.max(3, Math.min(8, room / Math.max(1, of))), wide = Math.max(2, step - 2);
        for (int i = 0; i < of; i++, x += step) {
            g.fill(x, y, x + wide, y + 7, i < full ? GOLD : 0x29000000 | LINE);
            if (i < full) g.fill(x, y, x + wide, y + 1, 0xFFFFE9A8);
        }
        return x;
    }

    /** A button of this look. {@link TidepoolButton#primary()} makes it the gold one. */
    public static TidepoolButton button(Component text, net.minecraft.client.gui.components.Button.OnPress press, int x, int y, int w, int h) {
        return new Pane(x, y, w, h, text, press);
    }

    private static final class Pane extends TidepoolButton {
        Pane(int x, int y, int w, int h, Component text, OnPress press) {
            super(x, y, w, h, text, press);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean hot = active && isHoveredOrFocused(), gold = active && isPrimary();
            if (gold) {
                g.fill(x + 1, y + 1, x + w - 1, y + h - 1, hot ? 0xFFF2C255 : 0xF5E2AC3C);
                g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xE6FFE9A8);
                g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0xCC9A6A1E);
                frame(g, x, y, w, h, hot ? 0xFFFFF0C0 : 0xFFFFD877);
            } else {
                g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xC8060914); // out on the map there is a sky behind it
                g.fill(x + 1, y + 1, x + w - 1, y + h - 1, !active ? 0x0A8FB4FF : hot ? 0x4D8FB4FF : 0x218FB4FF);
                frame(g, x, y, w, h, !active ? 0x29000000 | LINE : hot ? 0xD9FFD877 : 0x6B000000 | LINE);
            }
            var font = Tidepool.font();
            String text = getMessage().getString();
            if (font.width(text) > w - 2) text = Tidepool.fit(font, text, w - 6);
            g.drawString(font, text, x + (w - font.width(text) + 1) / 2, y + (h - 7) / 2, !active ? 0xFF6C7C9C : gold ? 0xFF2A1A06 : hot ? 0xFFFFE9A8 : 0xFFEAF1FF, active && !gold);
        }
    }

    // ---- facts ------------------------------------------------------------------------------------------------

    /** Lays text and facts out down a column, and knows how tall it came out. */
    public static final class Column {
        private final GuiGraphics g;
        private final net.minecraft.client.gui.Font font;
        private final int x, w, top, bottom;
        private int y;

        /** {@code top} and {@code bottom} are its window: a line that is not wholly in it is left out, never cut through. */
        public Column(GuiGraphics g, net.minecraft.client.gui.Font font, int x, int y, int w, int top, int bottom) {
            this.g = g;
            this.font = font;
            this.x = x;
            this.y = y;
            this.w = w;
            this.top = top;
            this.bottom = bottom;
        }

        private boolean seen() { return y >= top && y + 9 <= bottom; }

        public GuiGraphics on() { return g; }

        public int y() { return y; }

        public void gap(int by) { y += by; }

        /** Wrapped words. */
        public void words(String s, int colour) {
            for (var line : font.split(Component.literal(s), w)) {
                if (seen()) g.drawString(font, line, x, y, colour, false);
                y += 10;
            }
        }

        /** A line after a small picture, 9 wide with its room, which {@code picture} draws from its top left corner. */
        public void marked(java.util.function.BiConsumer<Integer, Integer> picture, String s, int colour) {
            if (seen()) {
                picture.accept(x + 1, y);
                g.drawString(font, Tidepool.fit(font, s, w - 13), x + 13, y, colour, false);
            }
            y += 11;
        }

        /** A fact: what it is on the left, and how it stands on the right, or on a line of its own where both don't fit. */
        public void row(String name, String value, int colour) {
            if (seen()) g.drawString(font, name, x, y, LABEL, false);
            if (font.width(name) + 6 + font.width(value) > w) y += 10;
            String v = Tidepool.fit(font, value, w);
            if (seen()) g.drawString(font, v, x + w - font.width(v), y, colour, false);
            y += 11;
        }

        /** A bar, 0 to 100, across the column. */
        public void bar(int full, int colour) {
            if (seen()) Theme.VOYAGE.bar(g, x, y, w, full / 100.0, colour);
            y += 8;
        }

        /** A fact told in pictures with a word or two each: an icon's sprite and its name. They run on to more lines from the right. */
        public void icons(String name, List<String[]> all) {
            if (seen()) g.drawString(font, name, x, y, LABEL, false);
            int left = font.width(name) + 6, i = 0;
            while (i < all.size()) {
                int wide = 0, n = i;
                while (n < all.size() && wide + width(all.get(n)) <= w - left) wide += width(all.get(n++));
                if (n == i) {
                    if (left == 0) n++; // wider than the panel by itself
                    else {
                        left = 0;
                        y += 10;
                        continue;
                    }
                }
                int at = x + w - wide + 5;
                for (; i < n; i++) {
                    if (seen()) {
                        Tidepool.icon(g, all.get(i)[0], at, y - 1);
                        g.drawString(font, all.get(i)[1], at + 11, y, BRIGHT, false);
                    }
                    at += width(all.get(i));
                }
                if (i < all.size()) y += 10;
            }
            y += 11;
        }

        private int width(String[] one) { return 16 + font.width(one[1]); }
    }
}

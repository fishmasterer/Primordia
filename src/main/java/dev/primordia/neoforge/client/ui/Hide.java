package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/**
 * Stitched hide, carved hollows and bone (tools/art/make_ui_hide.py): the look of the creature editor's controls. A band of hide
 * runs along the bottom with tabs pinned over its edge, what can be chosen lies in hollows cut into it, and the one thing to do in
 * the end hangs from the top as a plaque of bone. Better is sea-green and worse is clay red, here as everywhere in this look.
 */
public final class Hide {
    public static final int GOLD = 0xFFF0D08C, CREAM = 0xFFF4EAD0, DIM = 0xFFCDB78F, FAINT = 0xFF8A7258, TEAL = 0xFF5CE1CF, GOOD = 0xFF7AE2CE, BAD = 0xFFF0805C, INK = 0xFF33200F;
    static final int OUTLINE = 0xFF1A0F0A, BONE = 0xFFE9DDBF, BONE_SHADE = 0xFFC4B088, BONE_DARK = 0xFF746142, RED = 0xFFBE4E30;
    /** How far a tab, and the band's own edge, stand over the line the band's contents start under. */
    public static final int TAB = 13, RIM = 6;

    private Hide() {}

    private static void sprite(GuiGraphics g, String name, int x, int y, int w, int h) { g.blitSprite(Tidepool.sprite("hide_" + name), x, y, w, h); }

    /** The band along the bottom from {@code y} (its contents' top) to the foot of the screen. */
    public static void band(GuiGraphics g, int y, int width, int height) { sprite(g, "band", 0, y - RIM, width, height - y + RIM); }

    /** A stitched piece of hide, for a card or a list. */
    public static void patch(GuiGraphics g, int x, int y, int w, int h) { sprite(g, "patch", x, y, w, h); }

    /** A plain strip of hide, for words in a row. */
    public static void strip(GuiGraphics g, int x, int y, int w, int h) { sprite(g, "button", x, y, w, h); }

    /** A hollow something lies in: {@code on} for the chosen one, with a gold line round it. */
    public static void hollow(GuiGraphics g, int x, int y, int w, int h, boolean hot, boolean on) { sprite(g, on ? "hollow_on" : hot ? "hollow_hover" : "hollow", x, y, w, h); }

    /** The two cords a plaque hangs by. */
    public static void cords(GuiGraphics g, int x, int y0, int y1, int w) {
        for (int at : new int[]{x + 12, x + w - 13}) for (int y = y0; y < y1 + 2; y++) {
            g.fill(at - 1, y, at + 2, y + 1, OUTLINE);
            g.fill(at, y, at + 1, y + 1, (y & 1) == 0 ? 0xFFD8C49A : 0xFF8F7650);
        }
    }

    /** One to four carved notches, for a tier. */
    public static void notches(GuiGraphics g, int x, int y, int n, int colour) {
        for (int i = 0; i < n; i++) {
            g.fill(x + i * 3 + 1, y + 1, x + i * 3 + 2, y + 8, 0xFF000000);
            g.fill(x + i * 3, y, x + i * 3 + 1, y + 7, colour);
        }
    }

    public static Press word(String text, Runnable run) { return new Press(text, run, Press.Kind.WORD); }

    public static Press button(String text, Runnable run) { return new Press(text, run, Press.Kind.BUTTON); }

    /** Red while it is on. */
    public static Press tab(String text, Runnable run) { return new Press(text, run, Press.Kind.TAB); }

    /** The bone plaque: once on a screen, for what it is all for. */
    public static Press plaque(String text, Runnable run) { return new Press(text, run, Press.Kind.BONE); }

    /** Something to press: a bare word (gold over a red line while it is on), a small piece of hide, a tab, or the bone plaque. */
    public static final class Press extends Button {
        enum Kind { WORD, BUTTON, TAB, BONE }

        private final Kind kind;
        private BooleanSupplier on = () -> false;

        private Press(String text, Runnable run, Kind kind) {
            super(0, 0, 0, 14, Component.literal(text), b -> run.run(), DEFAULT_NARRATION);
            this.kind = kind;
            this.width = Tidepool.font().width(text) + (kind == Kind.WORD ? 8 : kind == Kind.TAB ? 16 : 12);
        }

        public Press at(int x, int y) { setX(x); setY(y); return this; }

        public Press wide(int w) { setWidth(w); return this; }

        public Press tall(int h) { setHeight(h); return this; }

        public Press on(BooleanSupplier on) { this.on = on; return this; }

        public Press tip(String text) {
            setTooltip(Tooltip.create(Component.literal(text)));
            setTooltipDelay(java.time.Duration.ofMillis(400));
            return this;
        }

        @Override
        public void playDownSound(SoundManager sounds) { Tidepool.click(); }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            boolean hot = active && isHoveredOrFocused(), lit = on.getAsBoolean();
            var font = Tidepool.font();
            int x = getX(), y = getY();
            switch (kind) {
                case BONE -> sprite(g, !active ? "bone_off" : hot ? "bone_hover" : "bone", x, y, width, height);
                case TAB -> sprite(g, lit ? "tab_on" : hot ? "tab_hover" : "tab", x, y, width, height);
                case BUTTON -> sprite(g, !active ? "button_off" : hot ? "button_hover" : "button", x, y, width, height);
                default -> { if (isFocused()) g.fill(x, y, x + width, y + height, 0x40FFFFFF); }
            }
            boolean bone = kind == Kind.BONE;
            int colour = bone ? active ? INK : 0xFF3A2C20 : !active ? FAINT : kind == Kind.TAB ? CREAM : lit ? GOLD : hot || kind == Kind.BUTTON ? CREAM : DIM;
            String s = Tidepool.fit(font, getMessage().getString(), width - 2);
            g.drawString(font, s, x + (width - font.width(s)) / 2, y + (height - (bone ? 9 : 7)) / 2, colour, !bone);
            if (lit && kind == Kind.WORD) g.fill(x + 4, y + height - 2, x + width - 4, y + height - 1, RED);
        }
    }

    /** A box to type in: a hollow, lit round the edge while it is typed in. */
    public static final class Field extends net.minecraft.client.gui.components.EditBox {
        public Field(int x, int y, int w, String name) {
            super(Tidepool.font(), x + 5, y + 3, w - 8, 10, Component.literal(name));
            setBordered(false);
            setTextColor(CREAM);
        }

        public Field hint(String text) {
            setHint(Component.literal(Tidepool.fit(Tidepool.font(), text, width)).withColor(DIM));
            return this;
        }

        @Override
        public boolean isMouseOver(double mx, double my) { return visible && mx >= getX() - 5 && mx < getX() + width + 3 && my >= getY() - 3 && my < getY() + 11; }

        @Override
        protected boolean clicked(double mx, double my) { return active && isMouseOver(mx, my); }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            hollow(g, getX() - 5, getY() - 3, width + 8, 14, isHovered(), isFocused());
            super.renderWidget(g, mouseX, mouseY, partialTick);
        }
    }

    /** A slider with its name at the left, its value at the right and a bone rod under them, notched at each tenth. */
    public static final class Slide extends ValueSlider {
        public Slide(int x, int y, int w, String label, double min, double max, double initial, java.util.function.DoubleFunction<String> format, java.util.function.DoubleConsumer onChange) {
            super(x, y, w, 15, label, min, max, initial, format, onChange);
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            var font = Tidepool.font();
            boolean hot = active && isHoveredOrFocused();
            String now = shown();
            int x = getX(), y = getY(), w = getWidth(), ty = y + 11, at = x + (int) (value * (w - 3));
            g.drawString(font, now, x + w - font.width(now), y + 1, active ? hot ? GOLD : CREAM : FAINT, false);
            g.drawString(font, Tidepool.fit(font, label(), w - font.width(now) - 4), x, y + 1, active ? DIM : FAINT, false);
            g.fill(x - 1, ty - 1, x + w + 1, ty + 3, OUTLINE);
            g.fill(x, ty, x + w, ty + 1, active ? BONE : BONE_DARK);
            g.fill(x, ty + 1, x + w, ty + 2, active ? BONE_SHADE : BONE_DARK);
            for (int i = 1; i < 10; i++) g.fill(x + w * i / 10, ty, x + w * i / 10 + 1, ty + 1, BONE_DARK);
            if (!active) return;
            g.fill(at - 2, ty - 3, at + 5, ty + 5, hot ? 0xFFFFFFFF : OUTLINE);
            g.fill(at - 1, ty - 2, at + 4, ty + 4, RED);
            g.fill(at - 1, ty - 2, at + 4, ty - 1, 0xFFE58A62);
        }
    }
}

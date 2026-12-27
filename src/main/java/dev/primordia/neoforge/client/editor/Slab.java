package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/** The creature editor's look: plain dark slabs with cut corners and one lit edge, gold for what is chosen and teal for DNA. */
final class Slab {
    static final int GOLD = 0xFFF2C75C, CREAM = 0xFFF4EFE3, DIM = 0xFFA9B8BC, FAINT = 0xFF66757A, TEAL = 0xFF5CE1CF, GOOD = 0xFF8BE08F, BAD = 0xFFF08A80, INK = 0xFF1D1608;
    static final int DARK = 0xD00F171D, TILE = 0xC8182229, RAISED = 0xF52C3A40, BUTTON = 0xE02A3A42, HOT = 0xF03A4F59;

    private Slab() {}

    /** A slab {@code w} by {@code h} with its corners cut and its top edge lit. */
    static void draw(GuiGraphics g, int x, int y, int w, int h, int colour) {
        fill(g, x, y, w, h, colour);
        g.fill(x + 2, y, x + w - 2, y + 1, 0x30FFFFFF);
    }

    static void fill(GuiGraphics g, int x, int y, int w, int h, int colour) {
        g.fill(x + 2, y, x + w - 2, y + 1, colour);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, colour);
        g.fill(x, y + 2, x + w, y + h - 2, colour);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, colour);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, colour);
    }

    /** A line round a slab, for the chosen one. */
    static void edge(GuiGraphics g, int x, int y, int w, int h, int colour) {
        g.fill(x + 2, y, x + w - 2, y + 1, colour);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, colour);
        g.fill(x, y + 2, x + 1, y + h - 2, colour);
        g.fill(x + w - 1, y + 2, x + w, y + h - 2, colour);
        g.fill(x + 1, y + 1, x + 2, y + 2, colour);
        g.fill(x + w - 2, y + 1, x + w - 1, y + 2, colour);
        g.fill(x + 1, y + h - 2, x + 2, y + h - 1, colour);
        g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, colour);
    }

    static Press word(String text, Runnable run) { return new Press(text, run, Press.Kind.WORD); }

    static Press button(String text, Runnable run) { return new Press(text, run, Press.Kind.BUTTON); }

    static Press gold(String text, Runnable run) { return new Press(text, run, Press.Kind.GOLD); }

    /** Something to press: a bare word (gold and underlined while it is on), a small slab, or the one gold slab. */
    static final class Press extends Button {
        enum Kind { WORD, BUTTON, GOLD }

        private final Kind kind;
        private BooleanSupplier on = () -> false;
        private boolean underline;

        private Press(String text, Runnable run, Kind kind) {
            super(0, 0, 0, 14, Component.literal(text), b -> run.run(), DEFAULT_NARRATION);
            this.kind = kind;
            this.width = Tidepool.font().width(text) + (kind == Kind.WORD ? 8 : 12);
        }

        Press at(int x, int y) { setX(x); setY(y); return this; }

        Press wide(int w) { setWidth(w); return this; }

        Press tall(int h) { setHeight(h); return this; }

        Press on(BooleanSupplier on) { this.on = on; return this; }

        /** With a line under it while it is on, as a tab. */
        Press underlined() { underline = true; return this; }

        Press tip(String text) {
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
            if (kind == Kind.GOLD) fill(g, getX(), getY(), width, height, !active ? 0xC04A4A44 : hot ? 0xFFFFDC85 : GOLD);
            else if (kind == Kind.BUTTON) draw(g, getX(), getY(), width, height, !active ? 0x80202A30 : hot ? HOT : BUTTON);
            else if (isFocused()) fill(g, getX(), getY(), width, height, 0x50FFFFFF);
            int colour = kind == Kind.GOLD ? active ? INK : 0xFF8C8C84 : !active ? FAINT : lit ? GOLD : hot || kind == Kind.BUTTON ? CREAM : DIM;
            String s = Tidepool.fit(font, getMessage().getString(), width - 2);
            g.drawString(font, s, getX() + (width - font.width(s)) / 2, getY() + (height - 7) / 2, colour, kind != Kind.GOLD);
            if (lit && underline) g.fill(getX() + 3, getY() + height - 1, getX() + width - 3, getY() + height + 1, GOLD);
        }
    }

    /** A box to type in: a slab, lit round the edge while it is typed in. */
    static final class Field extends net.minecraft.client.gui.components.EditBox {
        Field(int x, int y, int w, String name) {
            super(Tidepool.font(), x + 5, y + 3, w - 8, 10, Component.literal(name));
            setBordered(false);
            setTextColor(CREAM);
        }

        Field hint(String text) {
            setHint(Component.literal(Tidepool.fit(Tidepool.font(), text, width)).withColor(DIM));
            return this;
        }

        @Override
        public boolean isMouseOver(double mx, double my) { return visible && mx >= getX() - 5 && mx < getX() + width + 3 && my >= getY() - 3 && my < getY() + 11; }

        @Override
        protected boolean clicked(double mx, double my) { return active && isMouseOver(mx, my); }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            fill(g, getX() - 5, getY() - 3, width + 8, 14, isHovered() || isFocused() ? HOT : BUTTON);
            if (isFocused()) edge(g, getX() - 5, getY() - 3, width + 8, 14, GOLD);
            super.renderWidget(g, mouseX, mouseY, partialTick);
        }
    }

    /** A slider with its name at the left, its value at the right and a thin track under them. */
    static final class Slide extends ValueSlider {
        Slide(int x, int y, int w, String label, double min, double max, double initial, java.util.function.DoubleFunction<String> format, java.util.function.DoubleConsumer onChange) {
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
            g.fill(x, ty, x + w, ty + 2, 0xFF36454C);
            if (!active) return;
            g.fill(x, ty, at + 1, ty + 2, GOLD);
            g.fill(at, ty - 2, at + 3, ty + 4, hot ? 0xFFFFFFFF : CREAM);
        }
    }
}

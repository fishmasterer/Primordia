package dev.primordia.neoforge.client.editor;

import dev.primordia.core.genome.PaintColours;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The editor's paint picker card: a shade box (left to right more colour, top to bottom darker), a hue strip, the
 * sixteen starter swatches and the colours used lately. The editor puts its own buttons (which colour, pattern,
 * hex, Revert, Done) over the card's free spaces; this widget only takes clicks on its own areas.
 */
public final class PaintPicker extends AbstractWidget implements dev.primordia.neoforge.client.Slides {
    public static final int W = 232, H = 150;
    // Areas, relative to the card's corner.
    static final int SV_X = 8, SV_Y = 26, SV_W = 150, SV_H = 48;
    static final int HUE_X = 8, HUE_Y = 80, HUE_W = 216, HUE_H = 8;
    static final int SW_X = 8, SW_Y = 94, SW = 12, SW_GAP = 1;
    static final int RECENT_X = 50, RECENT_Y = 110;
    /** The current colour's swatch, beside the shade box. */
    public static final int NOW_X = 166, NOW_Y = 26, NOW_W = 58, NOW_H = 22;

    /** What is under it in the thin style. */
    public static final int BACK = 0xE0160E0B;

    /** The skin of its card, or null for the thin style ({@link Fine}). */
    private final Theme theme;
    private final int[] palette;
    private final Supplier<List<Integer>> recent;
    private final IntConsumer onPick;
    private double hue, sat, val;
    private int colour;
    private enum Grab { NONE, SV, HUE }
    private Grab grab = Grab.NONE;

    public PaintPicker(int x, int y, Theme theme, int[] palette, Supplier<List<Integer>> recent, int colour, IntConsumer onPick) {
        super(x, y, W, H, Component.empty());
        this.theme = theme;
        this.palette = palette;
        this.recent = recent;
        this.onPick = onPick;
        show(colour);
    }

    /** Shows {@code rgb} without reporting it (when switching which colour is being painted). */
    public void show(int rgb) {
        colour = rgb & 0xFFFFFF;
        double[] hsv = PaintColours.toHsv(colour);
        // A grey has no hue of its own: keep the strip where it was.
        if (hsv[1] > 0.01 && hsv[2] > 0.01) hue = hsv[0];
        sat = hsv[1];
        val = hsv[2];
    }

    private void pick(int rgb, boolean fromSwatch) {
        if (fromSwatch) show(rgb);
        else colour = rgb & 0xFFFFFF;
        onPick.accept(colour);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY();
        if (theme != null) theme.card(g, x, y, W, H);
        else try (Fine f = Fine.open(g)) { // the thin style
            double k = Fine.from(1);
            f.box(x * k, y * k, W * k, H * k, BACK);
            f.frame("", x * k, y * k, W * k, H * k);
        }
        // Shade box: each column runs from full brightness down to black.
        for (int i = 0; i < SV_W; i++) {
            int top = 0xFF000000 | PaintColours.fromHsv(hue, i / (double) (SV_W - 1), 1);
            g.fillGradient(x + SV_X + i, y + SV_Y, x + SV_X + i + 1, y + SV_Y + SV_H, top, 0xFF000000);
        }
        ring(g, x + SV_X + (int) Math.round(sat * (SV_W - 1)), y + SV_Y + (int) Math.round((1 - val) * (SV_H - 1)));
        for (int i = 0; i < HUE_W; i++) {
            g.fill(x + HUE_X + i, y + HUE_Y, x + HUE_X + i + 1, y + HUE_Y + HUE_H, 0xFF000000 | PaintColours.fromHsv(i / (double) HUE_W, 1, 1));
        }
        int hx = x + HUE_X + (int) Math.round(hue * (HUE_W - 1));
        g.fill(hx - 1, y + HUE_Y - 2, hx + 2, y + HUE_Y + HUE_H + 2, 0xFF000000);
        g.fill(hx, y + HUE_Y - 1, hx + 1, y + HUE_Y + HUE_H + 1, 0xFFFFFFFF);

        g.fill(x + NOW_X - 1, y + NOW_Y - 1, x + NOW_X + NOW_W + 1, y + NOW_Y + NOW_H + 1, 0xFF000000);
        g.fill(x + NOW_X, y + NOW_Y, x + NOW_X + NOW_W, y + NOW_Y + NOW_H, 0xFF000000 | colour);

        for (int i = 0; i < palette.length; i++) swatch(g, x + SW_X + i * (SW + SW_GAP), y + SW_Y, palette[i], mouseX, mouseY);
        var font = Tidepool.font();
        g.drawString(font, Tidepool.tr("editor.paint.recent"), x + SW_X, y + RECENT_Y + 2, theme == null ? 0xFFC9B894 : theme.cardMuted(), false);
        List<Integer> rec = recent.get();
        for (int i = 0; i < rec.size(); i++) swatch(g, x + RECENT_X + i * (SW + SW_GAP), y + RECENT_Y, rec.get(i), mouseX, mouseY);
    }

    private void swatch(GuiGraphics g, int sx, int sy, int rgb, int mouseX, int mouseY) {
        boolean on = (rgb & 0xFFFFFF) == colour, hover = mouseX >= sx && mouseX < sx + SW && mouseY >= sy && mouseY < sy + SW;
        g.fill(sx - 1, sy - 1, sx + SW + 1, sy + SW + 1, on ? 0xFFFFFFFF : hover ? 0xFFF0D58C : 0xFF000000);
        g.fill(sx, sy, sx + SW, sy + SW, 0xFF000000 | rgb);
    }

    private static void ring(GuiGraphics g, int cx, int cy) {
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF000000);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFFFFFFFF);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF000000);
    }

    private boolean in(double mx, double my, int ax, int ay, int w, int h) {
        return mx >= getX() + ax && mx < getX() + ax + w && my >= getY() + ay && my < getY() + ay + h;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0 || !visible) return false;
        if (in(mx, my, SV_X - 2, SV_Y - 2, SV_W + 4, SV_H + 4)) { grab = Grab.SV; drag(mx, my); return true; }
        if (in(mx, my, HUE_X - 2, HUE_Y - 3, HUE_W + 4, HUE_H + 6)) { grab = Grab.HUE; drag(mx, my); return true; }
        for (int i = 0; i < palette.length; i++) {
            if (in(mx, my, SW_X + i * (SW + SW_GAP), SW_Y, SW, SW)) { pick(palette[i], true); Tidepool.click(); return true; }
        }
        List<Integer> rec = recent.get();
        for (int i = 0; i < rec.size(); i++) {
            if (in(mx, my, RECENT_X + i * (SW + SW_GAP), RECENT_Y, SW, SW)) { pick(rec.get(i), true); Tidepool.click(); return true; }
        }
        // The rest of the card is left to the buttons over it (the editor keeps such clicks off the preview).
        return false;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) { return dev.primordia.core.phone.Finger.Slide.DRAG; }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (grab == Grab.NONE) return false;
        drag(mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        boolean was = grab != Grab.NONE;
        grab = Grab.NONE;
        return was;
    }

    private void drag(double mx, double my) {
        if (grab == Grab.SV) {
            sat = Math.max(0, Math.min(1, (mx - getX() - SV_X) / (SV_W - 1)));
            val = Math.max(0, Math.min(1, 1 - (my - getY() - SV_Y) / (SV_H - 1)));
        } else if (grab == Grab.HUE) {
            hue = Math.max(0, Math.min(0.999, (mx - getX() - HUE_X) / (HUE_W - 1)));
        }
        pick(PaintColours.fromHsv(hue, sat, val), false);
    }

    /** True while the shade box or hue strip is being dragged. */
    public boolean grabbing() {
        return grab != Grab.NONE;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}

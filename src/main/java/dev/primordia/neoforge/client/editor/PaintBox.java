package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.core.genome.PaintColours;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** The colours on the editor's paint shelf: a box of shades, a strip of hues under it, and the ready and recent colours beside them. */
final class PaintBox extends AbstractWidget implements dev.primordia.neoforge.client.Slides {
    static final int H = 58, SHADE_W = 92, SHADE_H = 44, HUE_Y = 48, HUE_H = 9, SW_X = SHADE_W + 8, SW = 12, PITCH = 13, COLS = 8, W = SW_X + COLS * PITCH;

    private final int[] palette;
    private final Supplier<List<Integer>> recent;
    private final IntConsumer onPick;
    private double hue, sat, val;
    private int colour;

    private enum Grab { NONE, SHADE, HUE }

    private Grab grab = Grab.NONE;

    PaintBox(int x, int y, int[] palette, Supplier<List<Integer>> recent, int colour, IntConsumer onPick) {
        super(x, y, W, H, Component.literal(Tidepool.tr("editor.mode.paint")));
        this.palette = palette;
        this.recent = recent;
        this.onPick = onPick;
        show(colour);
    }

    /** Shows {@code rgb} without reporting it. */
    void show(int rgb) {
        colour = rgb & 0xFFFFFF;
        double[] hsv = PaintColours.toHsv(colour);
        if (hsv[1] > 0.01 && hsv[2] > 0.01) hue = hsv[0]; // a grey has no hue of its own: keep the strip where it was
        sat = hsv[1];
        val = hsv[2];
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX(), y = getY();
        // Each column runs from full brightness down to black.
        for (int i = 0; i < SHADE_W; i++)
            g.fillGradient(x + i, y, x + i + 1, y + SHADE_H, 0xFF000000 | PaintColours.fromHsv(hue, i / (double) (SHADE_W - 1), 1), 0xFF000000);
        int cx = x + (int) Math.round(sat * (SHADE_W - 1)), cy = y + (int) Math.round((1 - val) * (SHADE_H - 1));
        g.fill(cx - 3, cy - 3, cx + 4, cy + 4, 0xFF000000);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFFFFFFFF);
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF000000 | colour);
        for (int i = 0; i < SHADE_W; i++) g.fill(x + i, y + HUE_Y, x + i + 1, y + HUE_Y + HUE_H, 0xFF000000 | PaintColours.fromHsv(i / (double) SHADE_W, 1, 1));
        int hx = x + (int) Math.round(hue * (SHADE_W - 1));
        g.fill(hx - 1, y + HUE_Y - 2, hx + 2, y + HUE_Y + HUE_H + 2, 0xFF000000);
        g.fill(hx, y + HUE_Y - 1, hx + 1, y + HUE_Y + HUE_H + 1, 0xFFFFFFFF);
        int over = swatchAt(mouseX, mouseY);
        List<Integer> late = recent.get();
        for (int i = 0; i < palette.length + Math.min(COLS, late.size()); i++) {
            int rgb = i < palette.length ? palette[i] : late.get(i - palette.length), sx = swatchX(i), sy = swatchY(i);
            g.fill(sx - 1, sy - 1, sx + SW, sy + SW, (rgb & 0xFFFFFF) == colour ? 0xFFFFFFFF : i == over ? Hide.GOLD : 0xFF000000);
            g.fill(sx, sy, sx + SW - 1, sy + SW - 1, 0xFF000000 | rgb);
        }
    }

    /** The ready colours fill the first rows, and those used lately the row under them. */
    private int swatchX(int i) { return getX() + SW_X + (i < palette.length ? i % COLS : i - palette.length) * PITCH; }

    private int swatchY(int i) { return getY() + 1 + (i < palette.length ? i / COLS : palette.length / COLS) * PITCH; }

    private int swatchAt(double mx, double my) {
        for (int i = 0; i < palette.length + Math.min(COLS, recent.get().size()); i++)
            if (mx >= swatchX(i) && mx < swatchX(i) + SW && my >= swatchY(i) && my < swatchY(i) + SW) return i;
        return -1;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) { return dev.primordia.core.phone.Finger.Slide.DRAG; }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0 || !visible || !isMouseOver(mx, my)) return false;
        double x = mx - getX(), y = my - getY();
        int i = swatchAt(mx, my);
        if (i >= 0) {
            show(i < palette.length ? palette[i] : recent.get().get(i - palette.length));
            onPick.accept(colour);
            Tidepool.click();
        } else if (x < SHADE_W + 2) {
            grab = y < HUE_Y - 2 ? Grab.SHADE : Grab.HUE;
            drag(mx, my);
        } else return false; // the box for a colour's code lies in the gap
        return true;
    }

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
        double across = Math.max(0, Math.min(1, (mx - getX()) / (SHADE_W - 1)));
        if (grab == Grab.SHADE) {
            sat = across;
            val = Math.max(0, Math.min(1, 1 - (my - getY()) / (SHADE_H - 1)));
        } else hue = Math.min(0.999, across);
        colour = PaintColours.fromHsv(hue, sat, val) & 0xFFFFFF;
        onPick.accept(colour);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
}

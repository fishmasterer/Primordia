package dev.primordia.neoforge.client.editor;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartCategories;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The editor's part list: a strip of category tabs down the left, each showing a part of its kind, and beside it
 * a scrolling column of parts, each with a small 3D picture, its name and its cost (or a lock). Click a part to
 * add it where it fits; drag it out onto the creature to put it exactly there.
 */
final class PartList extends AbstractWidget {
    static final int ROW_H = 22, STRIP_W = 20;

    /** What the editor hears from the list. */
    interface Host {
        void add(PartDefinition def);
        /** The mouse is carrying {@code def} at (mx, my); the editor takes it once it's over the creature. */
        void carry(PartDefinition def, double mx, double my);
        /** The press ended without a placement: drop whatever was carried. */
        void dropCarry();
        void category(PartCategories.Category c);
    }

    private final Theme theme;
    private final List<PartDefinition> parts;
    private final List<PartCategories.Category> categories;
    private final Function<PartCategories.Category, PartDefinition> sample;
    private final PartCategories.Category current;
    private final Predicate<PartDefinition> usable;
    private final Function<PartDefinition, String> tip;
    private final Supplier<Genome> body;
    private final PartThumbs thumbs;
    private final Host host;
    private final double[] scroll;

    private PartDefinition pressed;
    private double pressX, pressY;
    private boolean carrying;

    /**
     * @param categories tabs for the strip (empty for no strip)
     * @param sample     the part shown on a category's tab
     * @param scroll     one-element holder for the scroll offset in pixels, kept by the editor across rebuilds
     */
    PartList(int x, int y, int w, int h, Theme theme, List<PartDefinition> parts, List<PartCategories.Category> categories,
             Function<PartCategories.Category, PartDefinition> sample, PartCategories.Category current,
             Predicate<PartDefinition> usable, Function<PartDefinition, String> tip, Supplier<Genome> body,
             PartThumbs thumbs, double[] scroll, Host host) {
        super(x, y, w, h, Component.literal(Tidepool.tr("editor.parts")));
        this.theme = theme;
        this.parts = parts;
        this.categories = categories;
        this.sample = sample;
        this.current = current;
        this.usable = usable;
        this.tip = tip;
        this.body = body;
        this.thumbs = thumbs;
        this.scroll = scroll;
        this.host = host;
        clampScroll();
    }

    private int stripW() { return categories.isEmpty() ? 0 : STRIP_W + 2; }
    private int listX() { return getX() + stripW(); }
    private int listW() { return width - stripW(); }
    private int tabH() { return categories.isEmpty() ? 0 : Math.max(12, Math.min(20, height / categories.size())); }
    private int maxScroll() { return Math.max(0, parts.size() * ROW_H - height); }
    private boolean scrolls() { return maxScroll() > 0; }

    private void clampScroll() {
        scroll[0] = Math.max(0, Math.min(maxScroll(), scroll[0]));
    }

    private int rowAt(double mx, double my) {
        if (mx < listX() || mx >= getX() + width || my < getY() || my >= getY() + height) return -1;
        int i = (int) ((my - getY() + scroll[0]) / ROW_H);
        return i >= 0 && i < parts.size() ? i : -1;
    }

    private int tabAt(double mx, double my) {
        if (categories.isEmpty() || mx < getX() || mx >= getX() + STRIP_W || my < getY()) return -1;
        int i = (int) ((my - getY()) / tabH());
        return i < categories.size() ? i : -1;
    }

    /** The part row under the mouse, or null (none, a category tab, or while carrying one). */
    PartDefinition partAt(double mx, double my) {
        if (carrying) return null;
        int r = rowAt(mx, my);
        return r >= 0 ? parts.get(r) : null;
    }

    /** The part (or category) under the mouse, as tooltip text, or null. */
    String hoverTip(double mx, double my) {
        if (carrying) return null;
        int t = tabAt(mx, my);
        if (t >= 0) return Tidepool.tr(categories.get(t).key());
        int r = rowAt(mx, my);
        return r >= 0 ? tip.apply(parts.get(r)) : null;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var font = Tidepool.font();
        Genome b = body.get();
        // Category tabs: a picture of a part of that kind, the open one raised.
        int th = tabH();
        for (int i = 0; i < categories.size(); i++) {
            PartCategories.Category c = categories.get(i);
            int ty = getY() + i * th;
            boolean on = c == current, hot = tabAt(mouseX, mouseY) == i;
            theme.button(g, getX(), ty, STRIP_W, th - 1, hot && !on ? 1 : 0, on);
            if (c == PartCategories.Category.ALL) {
                Tidepool.centred(g, font, "*", getX() + STRIP_W / 2, ty + (th - 8) / 2, theme.buttonText(on, true), false);
            } else {
                PartDefinition d = sample.apply(c);
                if (d != null) thumbs.draw(g, d, b, getX() + STRIP_W / 2, ty + th / 2, Math.min(14, th - 1));
            }
        }

        int lx = listX(), lw = listW() - (scrolls() ? 4 : 0);
        g.enableScissor(lx, getY(), getX() + width, getY() + height);
        int hot = carrying ? -1 : rowAt(mouseX, mouseY);
        int first = (int) (scroll[0] / ROW_H);
        for (int i = first; i < parts.size(); i++) {
            int ry = getY() + i * ROW_H - (int) scroll[0];
            if (ry >= getY() + height) break;
            PartDefinition d = parts.get(i);
            boolean ok = usable.test(d);
            theme.button(g, lx, ry, lw, ROW_H - 2, !ok ? 3 : i == hot || d == pressed ? 1 : 0, false);
            thumbs.draw(g, d, b, lx + 11, ry + 10, 16);
            int right = lx + lw - 4, ty = ry + (ROW_H - 2 - 7) / 2, reserved;
            if (ok) {
                String c = String.valueOf(d.cost());
                g.drawString(font, c, right - font.width(c), ty, theme.dna(), false);
                Tidepool.icon(g, "dna", right - font.width(c) - 11, ty - 1);
                reserved = font.width(c) + 14;
            } else {
                Tidepool.icon(g, "lock", right - 9, ty - 1);
                reserved = 12;
            }
            g.drawString(font, Tidepool.fit(font, EditorScreen.prettyName(d.id()), lw - 24 - reserved), lx + 22, ty,
                    theme.buttonText(false, ok), false);
        }
        g.disableScissor();
        if (scrolls()) {
            int track = height, knob = Math.max(10, track * height / (parts.size() * ROW_H));
            int ky = getY() + (int) ((track - knob) * scroll[0] / maxScroll());
            g.fill(getX() + width - 2, getY(), getX() + width, getY() + height, 0x30000000);
            g.fill(getX() + width - 2, ky, getX() + width, ky + knob, theme.muted());
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!active || !visible || button != 0) return false;
        int t = tabAt(mx, my);
        if (t >= 0) {
            if (categories.get(t) != current) host.category(categories.get(t));
            return true;
        }
        int r = rowAt(mx, my);
        if (r < 0) return false;
        PartDefinition d = parts.get(r);
        if (!usable.test(d)) return true;
        pressed = d;
        pressX = mx;
        pressY = my;
        carrying = false;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (pressed == null) return false;
        if (!carrying && Math.hypot(mx - pressX, my - pressY) > 4) carrying = true;
        if (carrying) host.carry(pressed, mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (pressed == null) return false;
        PartDefinition d = pressed;
        boolean wasCarrying = carrying;
        pressed = null;
        carrying = false;
        if (wasCarrying) host.dropCarry();
        else if (rowAt(mx, my) >= 0 && parts.get(rowAt(mx, my)) == d) host.add(d);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!isMouseOver(mx, my) || !scrolls()) return false;
        scroll[0] -= sy * ROW_H;
        clampScroll();
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        out.add(NarratedElementType.TITLE, getMessage());
    }
}

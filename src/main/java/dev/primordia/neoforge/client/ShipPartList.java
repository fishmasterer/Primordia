package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The Ship Editor's part list, laid out as the creature editor's is: a strip of tabs down the left, one for the hull
 * and one for each kind of mount, and beside it a scrolling column of what fits there, each with a small 3D picture
 * and its name. Click a row to fit it; drag it out onto the ship to snap it onto a mount.
 */
final class ShipPartList extends AbstractWidget {
    static final int ROW_H = 22, STRIP_W = 20;

    /** A row: a hull, or a part. */
    record Entry(Hull hull, ShipPart part) {
        String title() {
            return hull != null ? hull.title : part.title;
        }
    }

    /** What the editor hears from the list. */
    interface Host {
        void fit(Entry e);
        /** The mouse is carrying {@code e} at (mx, my). */
        void carry(Entry e, double mx, double my);
        /** The press ended: fit what was carried if it is over a mount, else drop it. */
        void drop();
        void tab(int tab);
        boolean usable(Entry e);
        boolean fitted(Entry e);
        String tip(Entry e);
        /** Draws an entry's picture centred on (cx, cy). */
        void thumb(GuiGraphics g, Entry e, int cx, int cy, int size);
    }

    private final Theme theme;
    private final List<Entry> rows;
    /** One sample entry and one name for each tab. */
    private final List<Entry> tabs;
    private final List<String> tabNames;
    private final int current;
    private final Host host;
    private final double[] scroll;

    private Entry pressed;
    private double pressX, pressY;
    private boolean carrying;

    ShipPartList(int x, int y, int w, int h, Theme theme, List<Entry> rows, List<Entry> tabs, List<String> tabNames, int current,
                 double[] scroll, Host host) {
        super(x, y, w, h, Component.literal(Tidepool.tr("voyage.editor.parts")));
        this.theme = theme;
        this.rows = rows;
        this.tabs = tabs;
        this.tabNames = tabNames;
        this.current = current;
        this.scroll = scroll;
        this.host = host;
        clampScroll();
    }

    private int listX() { return getX() + STRIP_W + 2; }
    private int listW() { return width - STRIP_W - 2; }
    private int tabH() { return Math.max(14, Math.min(22, height / Math.max(1, tabs.size()))); }
    private int maxScroll() { return Math.max(0, rows.size() * ROW_H - height); }
    private boolean scrolls() { return maxScroll() > 0; }

    private void clampScroll() {
        scroll[0] = Math.max(0, Math.min(maxScroll(), scroll[0]));
    }

    private int rowAt(double mx, double my) {
        if (mx < listX() || mx >= getX() + width || my < getY() || my >= getY() + height) return -1;
        int i = (int) ((my - getY() + scroll[0]) / ROW_H);
        return i >= 0 && i < rows.size() ? i : -1;
    }

    private int tabAt(double mx, double my) {
        if (mx < getX() || mx >= getX() + STRIP_W || my < getY()) return -1;
        int i = (int) ((my - getY()) / tabH());
        return i < tabs.size() ? i : -1;
    }

    /** The row (or tab) under the mouse, as tooltip text, or null. */
    String hoverTip(double mx, double my) {
        if (carrying) return null;
        int t = tabAt(mx, my);
        if (t >= 0) return tabNames.get(t);
        int r = rowAt(mx, my);
        return r >= 0 ? host.tip(rows.get(r)) : null;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var font = Tidepool.font();
        int th = tabH();
        for (int i = 0; i < tabs.size(); i++) {
            int ty = getY() + i * th;
            boolean on = i == current, hot = tabAt(mouseX, mouseY) == i;
            theme.button(g, getX(), ty, STRIP_W, th - 1, hot && !on ? 1 : 0, on);
            host.thumb(g, tabs.get(i), getX() + STRIP_W / 2, ty + th / 2, th - 6);
        }
        int lx = listX(), lw = listW() - (scrolls() ? 4 : 0);
        g.enableScissor(lx, getY(), getX() + width, getY() + height);
        int hot = carrying ? -1 : rowAt(mouseX, mouseY);
        int first = (int) (scroll[0] / ROW_H);
        for (int i = first; i < rows.size(); i++) {
            int ry = getY() + i * ROW_H - (int) scroll[0];
            if (ry >= getY() + height) break;
            Entry e = rows.get(i);
            boolean ok = host.usable(e), fitted = host.fitted(e);
            theme.button(g, lx, ry, lw, ROW_H - 2, !ok ? 3 : i == hot || e == pressed ? 1 : 0, fitted);
            host.thumb(g, e, lx + 11, ry + 10, 16);
            int right = lx + lw - 4, ty = ry + (ROW_H - 2 - 7) / 2, reserved = 0;
            if (!ok) {
                Tidepool.icon(g, "lock", right - 9, ty - 1);
                reserved = 12;
            }
            g.drawString(font, Tidepool.fit(font, e.title(), lw - 24 - reserved), lx + 22, ty, theme.buttonText(fitted, ok), false);
        }
        g.disableScissor();
        if (scrolls()) {
            int knob = Math.max(10, height * height / (rows.size() * ROW_H));
            int ky = getY() + (int) ((height - knob) * scroll[0] / maxScroll());
            g.fill(getX() + width - 2, getY(), getX() + width, getY() + height, 0x30000000);
            g.fill(getX() + width - 2, ky, getX() + width, ky + knob, theme.muted());
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!active || !visible || button != 0) return false;
        int t = tabAt(mx, my);
        if (t >= 0) {
            if (t != current) host.tab(t);
            return true;
        }
        int r = rowAt(mx, my);
        if (r < 0) return false;
        Entry e = rows.get(r);
        if (!host.usable(e)) return true;
        pressed = e;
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
        Entry e = pressed;
        boolean wasCarrying = carrying;
        pressed = null;
        carrying = false;
        if (wasCarrying) host.drop();
        else if (rowAt(mx, my) >= 0 && rows.get(rowAt(mx, my)) == e) host.fit(e);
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

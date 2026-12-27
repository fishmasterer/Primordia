package dev.primordia.neoforge.client;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The Shipyard's list: what can be put on the ship from the group picked above it, each with a small 3D picture, its name
 * and its class. What isn't yours yet is shown too, with a lock and how to get it. A press on a row hands it to the Shipyard.
 */
final class ShipModuleList extends AbstractWidget {
    static final int ROW_H = 24, HEAD_H = 12;

    /** A row: a module, a belt tool, or a whole ship to start from (its hull, or null for an empty build space). */
    /** A whole ship in the list that isn't a starter: one of the player's, or one on a Ship Plan. */
    record Own(Kind kind, ShipLayout ship, int row, String about) {
        enum Kind { OUT, HANGAR, NEW, PLAN, GARAGE, TOWN, LOST }
    }

    record Entry(String module, ShipPart tool, Hull ship, Own own) {
        Entry(String module, ShipPart tool, Hull ship) {
            this(module, tool, ship, null);
        }

        static Entry of(Own own) {
            return new Entry(null, null, null, own);
        }

        static Entry of(String module) {
            return new Entry(module, null, null);
        }

        static Entry of(ShipPart tool) {
            return new Entry(null, tool, null);
        }

        static Entry of(Hull ship) {
            return new Entry(null, null, ship);
        }

        ModuleVariant variant() {
            return module == null ? null : Modules.get(module).orElse(null);
        }

        String title() {
            return module != null ? variant() == null ? module : variant().name() : tool != null ? tool.title
                    : ship != null ? ship.title : own != null ? own.kind() == Own.Kind.NEW ? Tidepool.tr("voyage.hangar.new") : own.ship().name() : Tidepool.tr("voyage.editor.empty_ship");
        }
    }

    /** What the Shipyard hears from the list. */
    interface Host {
        void press(Entry e, double mx, double my);
        boolean usable(Entry e);
        /** How many of it are on the ship. */
        int aboard(Entry e);
        /** Draws the small line under the name. */
        void line(GuiGraphics g, Entry e, int x, int y, int w);
        String tip(Entry e);
        /** What stands small at the end of its row, or "". */
        String badge(Entry e);
        /** Whether it was opened to the player since they last looked. */
        boolean isNew(Entry e);
        /** Where a row's mark stands in its line and how many the line has, from 1; or null for a module on its own. */
        int[] mark(Entry e);
        /** The same row on the next mark of its line, or the one before. */
        void turn(Entry e, int by);
        /** The heading it stands under, with what that means after it, or null in a list that has none. */
        default String[] section(Entry e) {
            return null;
        }
        /** Draws an entry's picture centred on (cx, cy). */
        void thumb(GuiGraphics g, Entry e, int cx, int cy, int size);
    }

    private final Theme theme;
    private List<Entry> rows;
    /** How far down each row begins, and last how long the list is. */
    private int[] tops;
    /** The heading over a row, for the first of each section. */
    private String[][] heads;
    /** The row a controller is on. */
    private int at;
    private final Host host;
    private final double[] scroll;

    ShipModuleList(int x, int y, int w, int h, Theme theme, List<Entry> rows, double[] scroll, Host host) {
        super(x, y, w, h, Component.literal(Tidepool.tr("voyage.editor.parts")));
        this.theme = theme;
        this.rows = rows;
        this.scroll = scroll;
        this.host = host;
        lay();
        clampScroll();
    }

    private void lay() {
        tops = new int[rows.size() + 1];
        heads = new String[rows.size()][];
        String was = "";
        int y = 0;
        for (int i = 0; i < rows.size(); i++) {
            String[] s = host.section(rows.get(i));
            if (s != null && !s[0].equals(was)) {
                heads[i] = s;
                was = s[0];
                y += HEAD_H;
            }
            tops[i] = y;
            y += ROW_H;
        }
        tops[rows.size()] = y;
    }

    /** The row this far down the list, or -1 on a heading or past the end. */
    private int rowOf(double down) {
        for (int i = 0; i < rows.size(); i++) if (down >= tops[i] && down < tops[i] + ROW_H) return i;
        return -1;
    }

    /** The row under the mouse, or null. */
    Entry hovered(double mx, double my) {
        return rowAt(mx, my);
    }

    /** Shows other rows, from the top of the list down. */
    void show(List<Entry> next) {
        rows = next;
        lay();
        at = 0;
        clampScroll();
    }

    /** Moves a controller's row up or down and keeps it in sight. Returns whether there was one that way. */
    boolean step(int by) {
        if (at + by < 0 || at + by >= rows.size()) return false;
        at += by;
        scroll[0] = Math.min(tops[at] - (heads[at] != null ? HEAD_H : 0), Math.max(scroll[0], tops[at] + ROW_H - height));
        clampScroll();
        return true;
    }

    /** Takes up the row a controller is on. */
    boolean choose() {
        if (at >= rows.size() || !host.usable(rows.get(at))) return false;
        host.press(rows.get(at), getX(), getY());
        return true;
    }

    private int maxScroll() {
        return Math.max(0, tops[rows.size()] - height);
    }

    private void clampScroll() {
        scroll[0] = Math.max(0, Math.min(maxScroll(), scroll[0]));
    }

    private Entry rowAt(double mx, double my) {
        if (mx < getX() || mx >= getX() + width || my < getY() || my >= getY() + height) return null;
        int i = rowOf(my - getY() + scroll[0]);
        return i >= 0 ? rows.get(i) : null;
    }

    /** Where a row is on the screen, or null when it is scrolled out of sight. */
    int[] rowAt(int i) {
        int y = getY() + tops[Math.min(i, rows.size())] - (int) scroll[0];
        return i >= rows.size() || y < getY() || y + 10 > getY() + height ? null : new int[]{getX(), y, width, Math.min(ROW_H - 2, getY() + height - y)};
    }

    /** The row under the mouse, as tooltip text, or null. */
    String hoverTip(double mx, double my) {
        Entry e = rowAt(mx, my);
        return e == null ? null : host.tip(e);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        var font = Tidepool.font();
        boolean scrolls = maxScroll() > 0;
        int x = getX(), w = width - (scrolls ? 4 : 0);
        Entry hot = rowAt(mouseX, mouseY);
        g.enableScissor(x, getY(), x + width, getY() + height);
        for (int i = 0; i < rows.size(); i++) {
            int y = getY() + tops[i] - (int) scroll[0];
            if (y + ROW_H <= getY()) continue;
            if (heads[i] != null) {
                g.drawString(font, heads[i][0], x, y - 9, theme.head(), true);
                int from = font.width(heads[i][0]) + 5;
                g.drawString(font, Tidepool.fit(font, heads[i][1], w - from), x + from, y - 9, theme.muted(), false);
            }
            if (y >= getY() + height) break;
            Entry e = rows.get(i);
            boolean ok = host.usable(e);
            theme.button(g, x, y, w, ROW_H - 2, !ok ? 3 : e == hot || isFocused() && i == at ? 1 : 0, false);
            if (isFocused() && i == at) g.renderOutline(x, y, w, ROW_H - 2, 0xFFFFFFFF);
            host.thumb(g, e, x + 12, y + 11, 18);
            int have = host.aboard(e), room = w - 28;
            if (ok && host.isNew(e)) {
                String fresh = Tidepool.tr("voyage.editor.new");
                g.pose().pushPose();
                g.pose().translate(0, 0, 250); // over the picture
                g.fill(x + 1, y + 13, x + 3 + font.width(fresh), y + ROW_H - 3, 0xFFFFD65A);
                g.drawString(font, fresh, x + 2, y + 13, 0xFF1A2A30, false);
                g.pose().popPose();
            }
            if (!ok) {
                Tidepool.icon(g, "lock", x + w - 12, y + 1);
                room -= 12;
            } else if (e.variant() != null) {
                String n = ((have > 0 ? "x" + have + " " : "") + host.badge(e)).strip();
                g.drawString(font, n, x + w - 4 - font.width(n), y + 3, theme.cardHead(), false);
                room -= font.width(n) + 3;
            }
            g.drawString(font, Tidepool.fit(font, e.title(), room), x + 24, y + 3, theme.buttonText(false, ok), false);
            int[] mark = host.mark(e);
            int marks = 0;
            if (mark != null) {
                String s = marks(mark);
                marks = font.width(s) + 4;
                int mx = x + w - marks;
                boolean over = e == hot && mouseX >= mx && mouseY >= y + 11;
                g.drawString(font, s, mx, y + 12, over ? theme.cardText() : theme.cardHead(), false);
            }
            host.line(g, e, x + 24, y + 12, w - 28 - marks);
        }
        g.disableScissor();
        if (scrolls) {
            int knob = Math.max(10, height * height / tops[rows.size()]);
            int ky = getY() + (int) ((height - knob) * scroll[0] / maxScroll());
            g.fill(x + width - 2, getY(), x + width, getY() + height, 0x30000000);
            g.fill(x + width - 2, ky, x + width, ky + knob, theme.muted());
        }
    }

    /** "< 2/6 >": a press on its left half goes a mark back, on its right half one on. */
    private static String marks(int[] mark) {
        return "< " + mark[0] + "/" + mark[1] + " >";
    }

    /** Which way a press at this spot turns the row under it along its line, or 0 for a press on the row itself. */
    private int turns(Entry e, double mx, double my) {
        int[] mark = host.mark(e);
        if (mark == null || my - getY() + scroll[0] - tops[rows.indexOf(e)] < 11) return 0;
        int wide = Tidepool.font().width(marks(mark)) + 4, right = getX() + width - (maxScroll() > 0 ? 4 : 0);
        return mx < right - wide ? 0 : mx < right - wide / 2.0 ? -1 : 1;
    }

    /** Turns the row a controller is on along its line. Returns whether it has one. */
    boolean turn(int by) {
        if (at >= rows.size() || host.mark(rows.get(at)) == null) return false;
        host.turn(rows.get(at), by);
        return true;
    }

    /** Shows other rows with the list where it was: a row was turned to another mark. */
    void swap(List<Entry> next) {
        rows = next;
        lay();
        at = Math.min(at, Math.max(0, rows.size() - 1));
        clampScroll();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!active || !visible || button != 0) return false;
        Entry e = rowAt(mx, my);
        if (e == null) return false;
        int by = turns(e, mx, my);
        if (by != 0) {
            host.turn(e, by);
            return true;
        }
        if (host.usable(e)) host.press(e, mx, my);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!isMouseOver(mx, my)) return false;
        Entry e = rowAt(mx, my);
        if (sy != 0 && e != null && net.minecraft.client.gui.screens.Screen.hasShiftDown() && host.mark(e) != null) {
            host.turn(e, sy > 0 ? 1 : -1);
            return true;
        }
        if (maxScroll() == 0) return false;
        scroll[0] -= sy * ROW_H;
        clampScroll();
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        out.add(NarratedElementType.TITLE, getMessage());
    }
}

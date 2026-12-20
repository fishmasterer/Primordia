package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The frame both Nest tabs share (Nest and Creatures design v2): the twig panel, the title plate, the two tabs and the
 * home marker, plus the small drawing pieces both use: hollows pressed into the down lining, dashed straw outlines,
 * filled ellipses and the level eggs. The tabs and the marker stay put when the tab changes.
 */
final class NestFrame {
    private NestFrame() {}

    static final Theme T = Theme.NEST;
    static final int W = 400, H = 230;
    static final int CARD_TITLE = 0xFF6A2410, RUST = 0xFFA4472E, GOOD = 0xFF4F7F3A, HEALTH = 0xFFC8553D, FAINT = 0xFF8A6C48;
    static final int TAB_NEST = 0, TAB_CREATURES = 1, TAB_TRIBE = 2;
    /**
     * The open screen is a camp's: the Nest has grown into a founded Totem's foot, so the frame wears the Totem's carved
     * wood and a third tab goes back to the Totem's own tabs. Set by the screen as it opens.
     */
    static boolean camp;

    /** The skin for the frame, title plate and tabs: the Totem's at a camp. The cards inside keep the Nest's eggshell. */
    static Theme frameTheme() {
        return camp ? Theme.TOTEM : T;
    }

    private static int tabCount() {
        return camp ? 3 : 2;
    }
    /** The Make Home button's place, top right. */
    static final int MAKE_HOME_W = 62, MAKE_HOME_H = 17;

    static Tidepool.Rect frame(int screenW, int screenH) {
        return Tidepool.frame(screenW, screenH, W, H);
    }

    static String title(String owner) {
        return owner.isEmpty() ? Tidepool.tr("nest.title_none") : Tidepool.tr("nest.title", owner);
    }

    private static String tabName(int tab) {
        return Tidepool.tr(tab == TAB_NEST ? "nest.tab.nest" : tab == TAB_CREATURES ? "nest.tab.creatures" : "nest.tab.tribe");
    }

    static Tidepool.Rect tab(Font font, Tidepool.Rect f, int tab) {
        int x = f.x() + 11;
        for (int t = 0; t < tab; t++) x += font.width(tabName(t)) + 16 + 2;
        return new Tidepool.Rect(x, f.y() + 9, font.width(tabName(tab)) + 16, 16);
    }

    /** Which tab is under the mouse, or -1. */
    static int tabAt(Font font, Tidepool.Rect f, double mx, double my) {
        for (int t = 0; t < tabCount(); t++) if (tab(font, f, t).contains(mx, my)) return t;
        return -1;
    }

    static Tidepool.Rect makeHome(Tidepool.Rect f) {
        return new Tidepool.Rect(f.right() - 11 - MAKE_HOME_W, f.y() + 8, MAKE_HOME_W, MAKE_HOME_H);
    }

    /** The panel, title plate, tabs and (on your home) the home marker. The Make Home button is a widget. */
    static void draw(GuiGraphics g, Font font, Tidepool.Rect f, String owner, int selected, boolean home, int mouseX, int mouseY) {
        Theme F = frameTheme();
        F.panel(g, f);
        F.titlePlate(g, font, Tidepool.fit(font, title(owner), 150), f.cx(), f.y() + 4);
        for (int t = 0; t < tabCount(); t++) {
            Tidepool.Rect r = tab(font, f, t);
            boolean on = t == selected;
            F.tab(g, r.x(), r.y(), r.w(), r.h(), on || (r.contains(mouseX, mouseY)));
            Tidepool.centred(g, font, tabName(t), r.cx(), r.y() + 5, on || r.contains(mouseX, mouseY) ? F.cardText() : F.text(), false);
        }
        if (home) {
            String s = Tidepool.tr("nest.is_home");
            int x = f.right() - 12 - font.width(s);
            Tidepool.glyph(g, "nest_home", x - 19, f.y() + 8);
            g.drawString(font, s, x, f.y() + 13, T.head(), false);
        }
    }

    /** A heading in the title face, a hairline, and a note at the right end. */
    static void heading(GuiGraphics g, Font font, String s, String note, int x, int y, int w) {
        Component c = Tidepool.title(s);
        g.drawString(font, c, x, y, T.head(), false);
        int nx = x + w - font.width(note);
        if (!note.isEmpty()) g.drawString(font, note, nx, y, T.muted(), false);
        int from = x + font.width(c) + 5, to = note.isEmpty() ? x + w : nx - 5;
        if (to > from) g.fill(from, y + 4, to, y + 5, T.rule());
    }

    /** A soft cup pressed into the down lining: where a creature sits, or could. */
    static void hollow(GuiGraphics g, int x, int y, int w, int h, int tone) {
        g.fill(x + 1, y, x + w - 1, y + h, tone);
        g.fill(x, y + 1, x + w, y + h - 1, tone);
        g.fill(x + 1, y, x + w - 1, y + 1, 0xFF170E08);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, 0xFF4A3524);
    }

    static void hollow(GuiGraphics g, int x, int y, int w, int h) {
        hollow(g, x, y, w, h, 0xFF22160D);
    }

    /** A dashed straw outline: a place the picked creature can go. */
    static void dashed(GuiGraphics g, int x, int y, int w, int h, int col) {
        for (int i = x + 1; i < x + w - 1; i += 4) {
            g.fill(i, y, Math.min(i + 2, x + w - 1), y + 1, col);
            g.fill(i, y + h - 1, Math.min(i + 2, x + w - 1), y + h, col);
        }
        for (int j = y + 1; j < y + h - 1; j += 4) {
            g.fill(x, j, x + 1, Math.min(j + 2, y + h - 1), col);
            g.fill(x + w - 1, j, x + w, Math.min(j + 2, y + h - 1), col);
        }
    }

    /** A filled ellipse in the box x0..x1, y0..y1 (inclusive), drawn a row at a time. */
    static void ellipse(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        double cx = (x0 + x1) / 2.0, cy = (y0 + y1) / 2.0, rx = (x1 - x0) / 2.0 + 0.5, ry = (y1 - y0) / 2.0 + 0.5;
        for (int y = y0; y <= y1; y++) {
            double t = (y + 0.5 - cy) / ry;
            if (Math.abs(t) > 1) continue;
            int half = (int) Math.round(rx * Math.sqrt(1 - t * t));
            g.fill((int) Math.round(cx - half), y, (int) Math.round(cx + half), y + 1, col);
        }
    }

    /** A filled ellipse with a one-pixel rim. */
    static void ellipse(GuiGraphics g, int x0, int y0, int x1, int y1, int fill, int rim) {
        ellipse(g, x0, y0, x1, y1, rim);
        ellipse(g, x0 + 1, y0 + 1, x1 - 1, y1 - 1, fill);
    }

    /** One level egg, 7x9: gold when the level is reached, pale when not. */
    static void egg(GuiGraphics g, int x, int y, boolean reached) {
        ellipse(g, x, y, x + 6, y + 8, reached ? 0xFFE2B85A : 0xFFE2D4B4, reached ? 0xFF6A2410 : 0xFFB09870);
    }

    /** A thin health bar on a dark trough. */
    static void health(GuiGraphics g, int x, int y, int w, double frac, int h) {
        g.fill(x, y, x + w, y + h, 0xFF3B2A1A);
        int fw = (int) Math.round((w - 2) * Math.max(0, Math.min(1, frac)));
        if (fw > 0) g.fill(x + 1, y + 1, x + 1 + fw, y + h - 1, HEALTH);
    }

    /** An item's icon drawn at 9x9, for cost lines. */
    static void smallItem(GuiGraphics g, net.minecraft.world.item.ItemStack stack, int x, int y) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(9 / 16f, 9 / 16f, 1);
        g.renderFakeItem(stack, 0, 0);
        g.pose().popPose();
    }
}

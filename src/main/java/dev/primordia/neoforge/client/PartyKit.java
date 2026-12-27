package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * What every screen with troops on it is drawn from (docs/squads.md), so that they always look the same: whoever has a name is a
 * navy card with a gold edge, and a stack of troops is a cream row with its tier in pips.
 */
final class PartyKit {
    private PartyKit() {}

    static final int BAD = 0xFFB0362B, NAVY = 0xFF2D4A7A, BRASS = 0xFFE9C46A, CREAM = 0xFFF3E2C2, ADDED = 0xFF1F8A7C;
    private static final int PALE = 0xFFCBB98F;
    private static final Theme T = Theme.CIV;
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI"};

    static String roman(int tier) {
        return ROMAN[Math.max(1, Math.min(ROMAN.length, tier)) - 1];
    }

    static String name(Squad s) {
        return s.troop().map(t -> Tidepool.tr("troop." + t.id())).orElseGet(() -> Tidepool.tr("army.tier." + s.rank().tier()));
    }

    /** Six pips, as many of them dark as the tier. */
    static void pips(GuiGraphics g, int x, int y, int tier) {
        for (int i = 0; i < ROMAN.length; i++) pip(g, x + 2 + i * 6, y + 2, i < tier ? NAVY : PALE);
    }

    static void pip(GuiGraphics g, int x, int y, int colour) {
        g.fill(x - 1, y - 2, x + 1, y + 2, colour);
        g.fill(x - 2, y - 1, x + 2, y + 1, colour);
    }

    /**
     * A stack: what it looks like, its name and tier, how many are well and how many hurt, and how far the next of them is.
     *
     * @param inset how much of its right end its buttons take
     * @param added whether some of it is only there since the screen was opened, and {@code fresh} whether all of it is
     */
    static void row(GuiGraphics g, Font font, Tidepool.Rect r, Squad s, @org.jetbrains.annotations.Nullable Genome body, int colour, long day, int inset, boolean lit, boolean added, boolean fresh) {
        if (lit) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
        else T.card(g, r.x(), r.y(), r.w(), r.h());
        if (added) g.renderOutline(r.x(), r.y(), r.w(), r.h(), ADDED);
        NestFrame.portraitWell(g, r.x() + 2, r.y() + 2, 18, r.h() - 4);
        if (body != null) TroopLooks.portrait(g, body, s.troop().orElse(null), colour, r.x() + 2, r.y() + 2, 18, r.h() - 4);
        int fit = s.fit(day), hurt = s.size() - fit, x = r.x() + 23, right = r.right() - inset;
        String well = (added && fresh ? "+" : "") + fit, ill = String.valueOf(hurt);
        int hurts = hurt == 0 ? 0 : font.width(ill) + 9;
        if (hurt > 0) {
            Tidepool.right(g, font, ill, right, r.y() + 2, BAD, false);
            drop(g, right - hurts + 3, r.y() + 3);
        }
        Tidepool.right(g, font, well, right - hurts, r.y() + 2, added ? ADDED : T.cardHead(), false);
        g.drawString(font, Tidepool.fit(font, name(s), right - x - font.width(well) - hurts - 4), x, r.y() + 2, T.cardHead(), false);
        pips(g, x, r.y() + 12, s.rank().tier());
        int learnt = SquadRules.raises(s);
        if (s.unpaid() > 0) Tidepool.right(g, font, Tidepool.tr("party.unpaid"), right, r.y() + 10, BAD, false);
        else if (SquadRules.needs(s) > 0 && s.troop().isPresent() && right - x > 72)
            T.bar(g, right - 28, r.y() + 11, 28, learnt > 0 ? 1 : (double) s.xp() / Math.max(1, s.rank().lesson()), learnt > 0 ? BRASS : ADDED);
    }

    /** A stack and what became of it: how many are left, and one thing to know under that. */
    static void told(GuiGraphics g, Font font, Tidepool.Rect r, Squad s, @org.jetbrains.annotations.Nullable Genome body, int colour, int left, String says, int with) {
        T.card(g, r.x(), r.y(), r.w(), r.h());
        NestFrame.portraitWell(g, r.x() + 2, r.y() + 2, 18, r.h() - 4);
        if (body != null) TroopLooks.portrait(g, body, s.troop().orElse(null), colour, r.x() + 2, r.y() + 2, 18, r.h() - 4);
        said(g, font, r, s, 5, left, T.cardHead(), says, with);
    }

    /** The words on a row: name, tier, a number, and what is said under it. */
    private static void said(GuiGraphics g, Font font, Tidepool.Rect r, Squad s, int inset, int number, int colour, String says, int with) {
        int x = r.x() + 23, right = r.right() - inset, room = right - x - 6 * ROMAN.length - 3;
        String n = String.valueOf(number);
        Tidepool.right(g, font, n, right, r.y() + 2, colour, false);
        g.drawString(font, Tidepool.fit(font, name(s), right - x - font.width(n) - 4), x, r.y() + 2, T.cardHead(), false);
        pips(g, x, r.y() + 12, s.rank().tier());
        if (!says.isEmpty() && room > 16) Tidepool.right(g, font, Tidepool.fit(font, says, room), right, r.y() + 10, with, false);
    }

    /** Some captives: what they are, how many, and one thing to know of them. Greyer than troops, so that they aren't taken for any. */
    static void captives(GuiGraphics g, Font font, Tidepool.Rect r, Squad s, @org.jetbrains.annotations.Nullable Genome body, int inset, boolean lit, boolean added, String says, int with) {
        if (lit) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
        else T.card(g, r.x(), r.y(), r.w(), r.h());
        if (added) g.renderOutline(r.x(), r.y(), r.w(), r.h(), ADDED);
        NestFrame.portraitWell(g, r.x() + 2, r.y() + 2, 18, r.h() - 4);
        if (body != null) TroopLooks.portrait(g, body, s.troop().orElse(null), 0x8A8274, r.x() + 2, r.y() + 2, 18, r.h() - 4);
        for (int x = r.x() + 5; x < r.x() + 19; x += 4) g.fill(x, r.y() + 2, x + 1, r.bottom() - 2, 0xFF4A4336); // the bars of a Jail
        said(g, font, r, s, inset, s.size(), added ? ADDED : T.cardHead(), says, with);
    }

    /** The mark before how many are hurt: a drop of blood. */
    private static void drop(GuiGraphics g, int x, int y) {
        g.fill(x + 2, y, x + 3, y + 2, BAD);
        g.fill(x + 1, y + 2, x + 4, y + 3, BAD);
        g.fill(x, y + 3, x + 5, y + 5, BAD);
        g.fill(x + 1, y + 5, x + 4, y + 6, BAD);
    }

    /** Somebody with a name, and what they are; only their face where there is no room for words. */
    static void hero(GuiGraphics g, Font font, Tidepool.Rect r, String name, String role, Genome body, int colour) {
        well(g, r);
        TroopLooks.portrait(g, body, null, colour, r.x() + 2, r.y() + 2, Math.min(17, r.w() - 4), r.h() - 4);
        if (r.w() < 42) return;
        g.drawString(font, Tidepool.fit(font, name, r.w() - 23), r.x() + 21, r.y() + 2, 0xFFFFE7A3, false);
        g.drawString(font, Tidepool.fit(font, role, r.w() - 23), r.x() + 21, r.y() + 11, 0xFFD5DDEA, false);
    }

    private static void well(GuiGraphics g, Tidepool.Rect r) {
        g.fill(r.x(), r.y(), r.right(), r.bottom(), BRASS);
        g.fill(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1, NAVY);
        g.fill(r.x() + 2, r.y() + 2, r.x() + 2 + Math.min(17, r.w() - 4), r.bottom() - 2, CREAM);
    }

    /** A cream tile: a word over a number. Returns where it is. */
    static Tidepool.Rect stat(GuiGraphics g, Font font, int x, int y, int w, String label, String value, int colour) {
        Tidepool.Rect r = new Tidepool.Rect(x, y, w - 2, 24);
        T.card(g, r.x(), r.y(), r.w(), r.h());
        g.drawString(font, Tidepool.fit(font, label, w - 9), x + 5, y + 3, T.muted(), false);
        g.drawString(font, Tidepool.fit(font, value, w - 9), x + 5, y + 13, colour, false);
        return r;
    }

    /** The mark beside a list of {@code all} rows of which {@code fits} show, each {@code row} high. */
    static void bar(GuiGraphics g, int x, int y, int fits, int row, int all, int scroll) {
        if (all <= fits) return;
        int h = fits * row - 2, th = h * fits / all, ty = y + (h - th) * scroll / (all - fits);
        g.fill(x, y, x + 3, y + h, 0xFFBFAE88);
        g.fill(x, ty, x + 3, ty + th, 0xFF7A5A22);
    }
}

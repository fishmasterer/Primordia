package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.core.social.Feeling;
import dev.primordia.core.social.Reputation;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What lies over the land of the Atlas (docs/atlas.md): the names with the bars of who is winning each city, who holds the cities that
 * count, and the dotted ways of those on the move. {@code T} is what a name belongs to. Everything is in fine pixels.
 */
final class AtlasMarks<T> {
    private static final int EDGE = PlaceScreen.EDGE, WHITE = PlaceScreen.WHITE, SOFT = PlaceScreen.SOFT, GOLD = PlaceScreen.GOLD, GOOD = PlaceScreen.GOOD, BAD = PlaceScreen.BAD;
    private static final int INK = 0xFF1A110B, TROUGH = 0xFF4A3828, UNKNOWN = 0x5A5148;
    /** How high a row of the nations is, how much a bar adds to a name, and how wide a name with one is at least. */
    private static final int ROW = 12, BAR = 10, BAR_WIDE = 54;

    /** A name over something: up to two lines, and a bar. */
    private record Tag<T>(double x, double y, double w, String line, int colour, String under, int underColour, @Nullable AtlasRace.Lead lead, @Nullable T of) {
        int words() { return under.isEmpty() ? 12 : 22; }

        int high() { return words() + (lead == null ? 0 : BAR); }

        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + high(); }
    }

    private final List<Tag<T>> tags = new ArrayList<>();
    private AtlasRace.Tally tally = AtlasRace.Tally.NONE;
    private double w, h;
    private boolean narrow;
    private int news;
    /** What the tally says where it isn't of cities; null for the Atlas's own words. */
    @Nullable private Told told;

    /**
     * The words of a tally of something else than cities.
     *
     * @param squares the colour of each square
     * @param hold    the line after them
     * @param nation  the key of the line on one nation: its name, how many it holds, how it feels
     * @param bands   how those feel whose own word says more than their standing does, by name
     */
    record Told(List<Integer> squares, String hold, String nation, java.util.Map<String, String> bands) {}

    /**
     * Before the names of a frame are laid.
     *
     * @param tally who holds what, or nothing while that isn't told
     * @param news  how many lines stand at the top right
     */
    void start(double w, double h, boolean narrow, int news, AtlasRace.Tally tally) {
        this.w = w;
        this.h = h;
        this.narrow = narrow;
        this.news = news;
        this.tally = tally;
        tags.clear();
    }

    void told(Told told) { this.told = told; }

    // ---- names ------------------------------------------------------------------------------------------------------

    /** The thing whose name is at a spot. */
    @Nullable
    T at(double mx, double my) {
        for (Tag<T> t : tags) if (t.of() != null && t.has(mx, my)) return t.of();
        return null;
    }

    /** Whether any name is at a spot, also one that belongs to nothing. */
    boolean over(double mx, double my) { return tags.stream().anyMatch(t -> t.has(mx, my)); }

    /** Lays a name with its foot at a spot. One that has no room is left out, unless it {@code must} be there. */
    void tag(Font font, double px, double py, String line, int colour, String under, int underColour, @Nullable AtlasRace.Lead lead, @Nullable T of, boolean must) {
        String fit = Tidepool.fit(font, line, 130);
        double tw = Math.max(Math.max(font.width(fit), font.width(under)) + 8, lead == null ? 0 : BAR_WIDE), high = (under.isEmpty() ? 12 : 22) + (lead == null ? 0 : BAR), tx = px - tw / 2, ty = py - high - 1;
        if (must) {
            tx = Math.clamp(tx, EDGE, Math.max(EDGE, w - EDGE - tw));
            ty = Math.clamp(ty, 46, Math.max(46, h - 60 - high));
        } else if (lead != null) { // a contest is moved down from under the words at the top before it is left out
            double low = tx < w * 0.45 ? 34 : tx + tw > w * 0.5 ? 14 + 11 * news : 2;
            if (ty < low && low - ty < 26) ty = low;
        }
        if (!must && (tx < 2 || tx + tw > w - 2 || ty < 2 || ty + high > h - 36 || ty < 34 && tx < w * 0.45 || ty < 14 + 11 * news && tx + tw > w * 0.5)) return;
        double[] p = panel(font);
        if (p != null && tx < p[0] + p[2] + 2 && ty < p[1] + p[3] + 2 && ty + high > p[1]) {
            if (!must) return;
            tx = Math.min(p[0] + p[2] + 2, Math.max(EDGE, w - EDGE - tw));
        }
        for (Tag<T> t : tags) if (tx < t.x() + t.w() + 2 && t.x() < tx + tw + 2 && ty < t.y() + t.high() + 1 && t.y() < ty + high + 1) {
            if (!must) return;
            ty = t.y() - high - 2;
        }
        tags.add(new Tag<>(tx, ty, tw, fit, colour, under, underColour, lead, of));
    }

    void drawTags(Fine f, @Nullable T hot, @Nullable T picked) {
        for (Tag<T> t : tags) {
            boolean on = t.of() != null && t.of() == hot;
            f.box(t.x(), t.y(), t.w(), t.high(), on ? 0xC0281A12 : 0x96160F0B);
            if (t.of() != null && t.of() == picked) f.box(t.x(), t.y() + t.high(), t.w(), 1, GOLD);
            f.say(Component.literal(t.line()), t.x() + t.w() / 2, t.y() + 2, on ? GOLD : t.colour(), 0.5);
            if (!t.under().isEmpty()) f.say(Component.literal(t.under()), t.x() + t.w() / 2, t.y() + 12, t.underColour(), 0.5);
            if (t.lead() != null) bar(f, t.x() + 3, t.y() + t.words() + 1, t.w() - 6, t.lead());
        }
    }

    /** How far a way of winning a city has come, in that way's colour, with the flag of whoever leads it at its end; empty if nobody does. */
    static void bar(Fine f, double x, double y, double wide, @Nullable AtlasRace.Lead lead) {
        f.box(x, y, wide, 6, INK);
        f.box(x + 1, y + 1, wide - 2, 4, TROUGH);
        if (lead == null) return;
        double full = Math.max(1, Math.round((wide - 2) * Math.min(100, lead.points()) / 100.0));
        f.box(x + 1, y + 1, full, 4, lead.bar().colour());
        f.box(x + 1, y + 1, full, 1, Tidepool.mix(lead.bar().colour(), 0xFFFFFFFF, 0.3));
        double pole = x + full;
        int flag = 0xFF000000 | lead.colour();
        f.box(pole - 0.5, y - 3.5, 7, 5, INK);
        f.box(pole - 0.5, y - 3.5, 2, 9.5, INK);
        f.box(pole, y - 3, 6, 4, flag);
        f.box(pole, y - 3, 1, 9, flag);
    }

    // ---- who holds what ---------------------------------------------------------------------------------------------

    /** Where the squares of the cities stand: under the line about the clouds, which a narrow window has no room for. */
    private double top() { return narrow ? 24 : 38; }

    /** How many nations have a row. If there are more, the last row counts them. */
    private int rows() {
        int most = narrow ? 3 : 5, n = tally.others().size();
        return n > most ? most - 1 : n;
    }

    private int nameWide(Font font) {
        int wide = 0;
        for (int i = 0; i < rows(); i++) wide = Math.max(wide, font.width(name(font, tally.others().get(i))));
        return wide;
    }

    private String name(Font font, AtlasRace.Nation n) { return Tidepool.fit(font, n.name(), narrow ? 70 : 90); }

    /** The panel of the nations: x, y, how wide and how high. Null while the town has met none. */
    @Nullable
    private double[] panel(Font font) {
        int rows = rows(), all = tally.others().size();
        if (rows == 0) return null;
        double wide = 15 + nameWide(font) + 5 + 13;
        if (!narrow) {
            int band = 0;
            for (int i = 0; i < rows; i++) band = Math.max(band, font.width(band(tally.others().get(i))));
            wide += 14 + band + 4;
        }
        return new double[]{EDGE - 4, top() + 11, wide, (all > rows ? rows + 1 : rows) * ROW + 4};
    }

    /** The nation whose row is at a spot. */
    @Nullable
    AtlasRace.Nation nation(Font font, double mx, double my) {
        double[] p = tally.total() == 0 ? null : panel(font);
        if (p == null || mx < p[0] || mx >= p[0] + p[2]) return null;
        int i = (int) Math.floor((my - p[1] - 2) / ROW);
        return i < 0 || i >= rows() ? null : tally.others().get(i);
    }

    /** Draws the squares and the nations, with the one that is {@code chosen} marked. Returns what the mouse is over there, in words, or null. */
    @Nullable
    List<String> drawTally(Fine f, Font font, double mx, double my, @Nullable AtlasRace.Nation chosen) {
        if (tally.total() == 0) return null;
        double x = EDGE, y = top(), step = Math.min(11, w * 0.42 / tally.total());
        for (int colour : told == null ? tally.squares(UNKNOWN) : told.squares()) {
            f.box(x, y, step - 1, 8, INK);
            f.box(x + 1, y + 1, step - 3, 6, 0xFF000000 | colour);
            x += step;
        }
        String hold = told == null ? Tidepool.tr("atlas.hold", tally.yours(), tally.total()) : told.hold();
        if (!narrow) f.say(Component.literal(hold), x + 5, y, WHITE, 0);
        List<String> tip = narrow && mx >= EDGE && mx < x && my >= y - 1 && my < y + 9 ? List.of(hold) : null;
        double[] p = panel(font);
        if (p == null) return tip;
        f.box(p[0], p[1], p[2], p[3], 0x96160F0B);
        int rows = rows(), nameWide = nameWide(font);
        List<AtlasRace.Nation> all = tally.others();
        for (int i = 0; i < rows; i++) {
            AtlasRace.Nation n = all.get(i);
            double ry = p[1] + 4 + i * ROW, at = EDGE + 11;
            f.box(EDGE - 0.5, ry - 0.5, 8, 8, INK);
            f.box(EDGE, ry, 7, 7, 0xFF000000 | n.colour());
            boolean on = chosen != null && n.name().equals(chosen.name()) && n.colour() == chosen.colour(), over = told == null && n == nation(font, mx, my);
            if (on) f.box(p[0] - 2, ry - 2, 2, ROW, GOLD);
            f.say(Component.literal(name(font, n)), at, ry - 1, on || over ? GOLD : WHITE, 0);
            at += nameWide + 5;
            if (!narrow) {
                f.say(Component.literal("" + n.cities()), at + 10, ry - 1, SOFT, 1);
                at += 14;
            }
            f.icon(Feeling.of(n.standing()).icon, at, ry - 1);
            if (!narrow) f.say(Component.literal(band(n)), at + 13, ry - 1, colour(n.standing()), 0);
            // Only the Atlas's own nations can be turned to.
            if (mx >= p[0] && mx < p[0] + p[2] && my >= ry - 2 && my < ry + ROW - 2) tip = told == null ? List.of(told(n), Tidepool.tr(on ? "atlas.nation.close" : "atlas.nation.open", n.name())) : List.of(told(n));
        }
        if (all.size() > rows) {
            double ry = p[1] + 4 + rows * ROW;
            f.say(Component.literal(Tidepool.fit(font, Tidepool.tr("atlas.more", all.size() - rows), (int) p[2] - 8)), EDGE, ry - 1, SOFT, 0);
            if (mx >= p[0] && mx < p[0] + p[2] && my >= ry - 2 && my < ry + ROW - 2) tip = all.subList(rows, all.size()).stream().map(this::told).toList();
        }
        return tip;
    }

    private String told(AtlasRace.Nation n) { return Tidepool.tr(told == null ? "atlas.nation" : told.nation(), n.name(), n.cities(), band(n)); }

    private String band(AtlasRace.Nation n) { return told != null && told.bands().containsKey(n.name()) ? told.bands().get(n.name()) : Tidepool.bandName(n.standing()); }

    private static int colour(int standing) {
        return switch (Reputation.band(standing)) { case HOSTILE -> BAD; case WARY -> GOLD; case NEUTRAL -> SOFT; default -> GOOD; };
    }

    // ---- those on the move ------------------------------------------------------------------------------------------

    /** The dotted way along a line on the screen. */
    void way(Fine f, List<double[]> line, int colour) {
        for (double[] d : AtlasRace.dots(line, narrow ? 10 : 8)) {
            if (d[0] < 0 || d[0] > w || d[1] < 0 || d[1] > h) continue;
            f.box(d[0] - 2.5, d[1] - 2.5, 5, 5, INK);
            f.box(d[0] - 1.5, d[1] - 1.5, 3, 3, 0xFF000000 | colour);
        }
    }
}

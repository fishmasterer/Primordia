package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.PartyHudPayload;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The bottom left corner in the Civilization stage: the party you lead (how many, how long its food lasts, its morale), or with none your town
 * while you are on its land (its food, money and materials). Where the window has no room there it is the last row of your companions.
 */
final class CivCorner {
    private CivCorner() {}

    private static final int PLAIN = 0xFFFFFAEA, SOFT = 0xFFD5DDD3, BAD = 0xFFFFB09A, GILT = 0xFFFFE7A3;
    /** Morale under this is told in red, as on the Party screen. */
    private static final int LOW = 40;
    private static final double X = 6, WORDS = Fine.MEDAL + 6;

    private record Bit(String icon, String says, int colour, boolean beats) {
        int wide() { return 9 + Tidepool.font().width(says); }
    }

    private record Corner(String icon, String head, String rest, int ink, List<Bit> bits, double alpha) {
        double wide(int most) {
            int row = 0;
            for (int i = 0; i < Math.min(most, bits.size()); i++) row += bits.get(i).wide() + (i > 0 ? 5 : 0);
            return WORDS + Math.max(row, Tidepool.font().width(head) + (rest.isEmpty() ? 0 : 3 + Tidepool.font().width(rest)));
        }
    }

    /** What stands there now, or null. */
    private static Corner now() {
        PartyHudPayload p = ClientState.party;
        var town = ClientState.tribe;
        boolean home = town.shown() && !town.goods().isEmpty();
        List<Bit> bits = new ArrayList<>();
        if (p.shown()) {
            boolean hurt = p.fit() < p.troops();
            bits.add(new Bit("food", String.valueOf(Math.min(99, p.days())), p.days() == 0 ? BAD : PLAIN, p.days() == 0));
            bits.add(new Bit(p.morale() < LOW ? "face_upset" : p.morale() < RosterRules.MORALE ? "face_calm" : "face_pleased", String.valueOf(p.morale()), p.morale() < LOW ? BAD : PLAIN, false));
            if (home) money(bits);
            return new Corner("banner", String.valueOf(hurt ? p.fit() : p.troops()), Tidepool.tr(hurt ? "hud.party.fit" : "hud.party.of", hurt ? p.troops() : p.most()), PLAIN, bits, p.near() ? 1 : 0.55);
        }
        if (!home) return null;
        bits.add(new Bit("food", Tidepool.number(town.food()), town.starving() ? BAD : PLAIN, town.starving()));
        money(bits);
        for (var g : town.goods()) if (g.id().equals("materials")) bits.add(new Bit("materials", Tidepool.number((int) Math.min(Integer.MAX_VALUE, g.amount())), PLAIN, false));
        return new Corner("materials", Tidepool.fit(Tidepool.font(), town.name(), 90), "", GILT, bits, 1);
    }

    private static void money(List<Bit> bits) {
        for (var g : ClientState.tribe.goods()) if (g.id().equals("money")) bits.add(new Bit("coin", Tidepool.number((int) Math.min(Integer.MAX_VALUE, g.amount())), PLAIN, false));
    }

    /** How far right it reaches in the corner, in fine pixels, when the words beside it may start at {@code free} at the furthest left; 0 when it isn't there. */
    static double right(double free) {
        Corner c = now();
        if (c == null) return 0;
        int n = fits(c, free);
        return n < 0 ? 0 : X + c.wide(n);
    }

    /** How many of its numbers fit, all but the first two of which can go, or -1 when it has no room at all. */
    private static int fits(Corner c, double free) {
        for (int n = c.bits.size(); n >= Math.min(2, c.bits.size()); n--) if (X + c.wide(n) + 6 <= free) return n;
        return -1;
    }

    /** Draws it in the corner. */
    static void corner(Fine f, double free) {
        Corner c = now();
        int n = c == null ? -1 : fits(c, free);
        if (n >= 0) draw(f, c, n, X, f.h - 21);
    }

    /** Draws it as a row under the companions where the corner has no room for it. Returns whether it did. */
    static boolean row(Fine f, double free, double y) {
        Corner c = now();
        if (c == null || fits(c, free) >= 0) return false;
        draw(f, c, 2, X, y);
        return true;
    }

    private static void draw(Fine f, Corner c, int most, double x, double y) {
        f.alpha(c.alpha);
        f.sprite("ring_us", x, y, 38, 40);
        f.box(x + 3.5, y + 3.5, 11, 11, 0x78140D0B);
        f.icon(c.icon, x + 5.5, y + 5.5);
        double at = x + WORDS;
        f.say(Component.literal(c.head), at, y - 2, c.ink, 0);
        if (!c.rest.isEmpty()) f.say(Component.literal(c.rest), at + Tidepool.font().width(c.head) + 3, y - 2, SOFT, 0);
        for (int i = 0; i < Math.min(most, c.bits.size()); i++) {
            Bit b = c.bits.get(i);
            f.alpha(b.beats ? c.alpha * (0.6 + 0.4 * Math.abs(Math.sin(System.currentTimeMillis() / 300.0))) : c.alpha);
            f.icon(b.icon, at, y + 9.5);
            f.say(Component.literal(b.says), at + 9, y + 9, b.colour, 0);
            at += b.wide() + 5;
        }
        f.alpha(1);
    }
}

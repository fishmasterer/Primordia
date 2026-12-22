package dev.primordia.neoforge.client.ui;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.neoforge.job.Jobs;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;
import java.util.Map;

/**
 * Work pips on screen (Nest system design): a role's 9x9 mark ({@code icon_role_<role>}) and one to three round pips
 * for how good a body is at it. The Look card, the journal's species page, the editor's summary and the Nest all draw
 * them through here.
 */
public final class WorkPips {
    private WorkPips() {}

    /** Three pips with their gaps. */
    public static final int W = 17, H = 5;
    /** Lit and unlit pips on a dark panel, and on a pale card or page. */
    public static final int ON = 0xFFE2B85A, OFF = 0x50FFFFFF, CARD_ON = 0xFFB07A1C, CARD_OFF = 0xFFD0BC96;

    private static Genome lastBody;
    private static Map<String, NestRoles.Rating> lastRated = Map.of();

    /** A body's ratings; the last body asked for is kept, since cards ask every frame. */
    public static Map<String, NestRoles.Rating> of(Genome body) {
        if (body != lastBody) {
            lastRated = Jobs.rate(body);
            lastBody = body;
        }
        return lastRated;
    }

    /** The best roles of a body, for a small card. */
    public static List<NestRoles.Rating> best(Genome body) {
        return NestRoles.shown(of(body));
    }

    public static String name(String role) {
        return Tidepool.tr("journal.pack.job." + role);
    }

    /** A fourth pip, which only long service gives, crowns all three with light. */
    private static final int CROWN = 0xFFFFF3C4;

    /** Three round pips, {@code n} of them lit. */
    public static void draw(GuiGraphics g, int n, int x, int y, int on, int off) {
        for (int k = 0; k < NestRoles.MAX_PIPS; k++) {
            int c = k < n ? on : off, px = x + k * 6;
            g.fill(px + 1, y, px + 4, y + 1, c);
            g.fill(px, y + 1, px + 5, y + 4, c);
            g.fill(px + 1, y + 4, px + 4, y + 5, c);
            if (n > NestRoles.MAX_PIPS) g.fill(px + 1, y + 1, px + 3, y + 3, CROWN);
        }
    }

    /** "mark Name pips" for each rating, side by side. Returns the width drawn. */
    public static int row(GuiGraphics g, Font font, List<NestRoles.Rating> ratings, int x, int y, int text, int on, int off) {
        int cx = x;
        for (NestRoles.Rating r : ratings) {
            Tidepool.icon(g, "role_" + r.role(), cx, y - 1);
            g.drawString(font, name(r.role()), cx + 11, y, text, false);
            cx += 11 + font.width(name(r.role())) + 3;
            draw(g, r.pips(), cx, y + 1, on, off);
            cx += W + 8;
        }
        return Math.max(0, cx - 8 - x);
    }

    /** How wide {@link #row} draws these. */
    public static int rowWidth(Font font, List<NestRoles.Rating> ratings) {
        int w = 0;
        for (NestRoles.Rating r : ratings) w += 11 + font.width(name(r.role())) + 3 + W + 8;
        return Math.max(0, w - 8);
    }

    /** "Gatherer 3 of 3, Hauler 2 of 3": for the narrator and tooltips. */
    public static String words(List<NestRoles.Rating> ratings) {
        return String.join(", ", ratings.stream().map(r -> name(r.role()) + " " + Tidepool.tr("of", r.pips(), Math.max(r.pips(), NestRoles.MAX_PIPS))).toList());
    }
}

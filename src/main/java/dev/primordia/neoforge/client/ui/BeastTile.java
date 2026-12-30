package dev.primordia.neoforge.client.ui;

import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** A creature on a card: its whole body in the land it comes from, its name under it, and what is marked on it. */
public final class BeastTile {
    private BeastTile() {}

    /** How high the plate with the name is. */
    public static final int PLATE = 11;
    private static final int DARK = 0xFF1A110B, EDGE = 0xFF8A7450, GOLD = 0xFFEFC765, PLAIN = 0xFF2B1E14;
    private static final String[] STAR = {"....#....", "....#....", "...###...", "#########", ".#######.", "..#####..", "..#####..", ".##...##.", ".#.....#."};

    /** How it is shown: chosen, under the pointer, or one that can be tapped now. */
    public enum How { PLAIN, HOT, ON, ASKED }

    /**
     * Draws one at a place in fine pixels. {@code more}: how many lie in the bunch it is on top of, itself counted; {@code name} is what
     * the plate says, or "" for no plate.
     */
    public static void draw(Fine f, GuiGraphics g, Row r, String name, double x, double y, double wide, double high, How how, int more, boolean fresh, String note) {
        if (more > 1) for (int q = 4; q > 0; q -= 2) {
            f.box(x + q - 0.5, y - q - 0.5, wide + 1, high + 1, DARK);
            f.box(x + q, y - q, wide, high, q == 2 ? EDGE : 0xFF66553A);
        }
        boolean on = how == How.ON;
        f.box(x - 0.5, y - 0.5, wide + 1, high + 1, DARK);
        f.box(x, y, wide, high, on || how == How.ASKED ? GOLD : how == How.HOT ? 0xFFF7EDD6 : EDGE);
        double foot = name.isEmpty() ? 0 : PLATE, w = wide - 2, h = high - 2 - foot;
        String land = r.marks().land();
        boolean drawn = r.genome().isPresent() && BodyStills.draw(g, r.genome().get(), land, x + 1, y + 1, w, h, dots(g), r.here() ? 1 : 0.5f);
        if (!drawn) {
            int[] c = BodyStills.colours(land);
            f.box(x + 1, y + 1, w, h * 0.7, c[1]);
            f.box(x + 1, y + 1 + h * 0.7, w, h * 0.3, c[2]);
        }
        if (!name.isEmpty()) {
            f.box(x + 1, y + high - 1 - foot, w, foot, on ? GOLD : PLAIN);
            Component said = Component.literal(Tidepool.fit(Tidepool.font(), name, (int) w - 2));
            if (on) f.ink(said, x + wide / 2, y + high - foot + 0.5, 0.5);
            else f.say(said, x + wide / 2, y + high - foot + 0.5, 0xFFF7EDD6, 0.5);
        }
        double low = y + high - 1 - foot, left = x + 2;
        if (fresh) {
            Component word = Component.literal(Tidepool.tr("creatures.new"));
            int long_ = Tidepool.font().width(word) + 3;
            f.box(left - 0.5, y + 1.5, long_ + 1, 10, DARK);
            f.box(left, y + 2, long_, 9, 0xFF7FD0C4);
            f.ink(word, left + 2, y + 2.5, 0);
            left += long_ + 2;
        }
        if (r.alpha()) f.icon("crown", left, y + 2);
        if (r.star()) star(f, x + wide - 11, y + 2, true);
        else if (!r.role().isEmpty()) f.icon("role_" + r.role(), x + wide - 10, y + 2);
        if (more > 1) {
            Component many = Component.literal("×" + more);
            int long_ = Tidepool.font().width(many) + 4;
            f.box(x + wide - 1 - long_, low - 10, long_, 10, DARK);
            f.say(many, x + wide + 1 - long_, low - 9, 0xFFF0C766, 0);
        } else if (!note.isEmpty()) f.say(Component.literal(note), x + wide / 2, y + 1 + h / 2 - 4, Fine.THEM_TEXT, 0.5);
        else if (r.health() >= 0 && r.health() < 0.99) f.bar(4, x + 2.5, low - 4, (int) wide - 6, r.health() < 0.5 ? Fine.THEM : Fine.YOU, r.health());
    }

    /** A body in its land in a frame, with nothing else on it. */
    public static void scene(Fine f, GuiGraphics g, dev.primordia.core.genome.Genome body, String land, double x, double y, double wide, double high, How how) {
        f.box(x - 0.5, y - 0.5, wide + 1, high + 1, DARK);
        f.box(x, y, wide, high, how == How.ON ? GOLD : how == How.HOT ? 0xFFF7EDD6 : EDGE);
        if (!BodyStills.draw(g, body, land, x + 1, y + 1, wide - 2, high - 2, dots(g), 1)) f.box(x + 1, y + 1, wide - 2, high - 2, BodyStills.colours(land)[1]);
    }

    /** A place nobody has. */
    public static void free(Fine f, double x, double y, double wide, double high, boolean locked) {
        f.box(x - 0.5, y - 0.5, wide + 1, high + 1, DARK);
        f.box(x, y, wide, high, 0xFF4A3A2A);
        f.box(x + 1, y + 1, wide - 2, high - 2, 0xFF241A12);
        if (locked) f.icon("lock", x + wide / 2 - 4, y + high / 2 - 4);
    }

    /** A star of 9 fine pixels, gold or not lit. */
    public static void star(Fine f, double x, double y, boolean lit) {
        for (int pass = 0; pass < 2; pass++) for (int j = 0; j < STAR.length; j++) {
            String row = STAR[j];
            for (int i = 0; i < row.length(); i++) {
                int from = i;
                while (i < row.length() && row.charAt(i) == '#') i++;
                if (i > from) f.box(x + from + (pass == 0 ? 1 : 0), y + j + (pass == 0 ? 1 : 0), i - from, 1, pass == 0 ? DARK : lit ? 0xFFF0C766 : 0xFF7A6A50);
            }
        }
    }

    private static double dots(GuiGraphics g) {
        return g.pose().last().pose().m00() * Minecraft.getInstance().getWindow().getGuiScale();
    }
}

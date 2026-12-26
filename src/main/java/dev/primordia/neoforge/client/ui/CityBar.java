package dev.primordia.neoforge.client.ui;

import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.Bars;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.social.Feeling;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The one bar a city has on every screen, and the face for how it feels (docs/glossary.md, "Relationship meters"). A
 * city you hold fills it with its loyalty. At any other the way you are furthest along fills it in that way's colour,
 * and the other two are marks on it, since the three never add up. Numbers and reasons are for the tooltip.
 */
public final class CityBar {
    private CityBar() {}

    public static final int H = 5;
    private static final int GOLD = 0xFFC9A227;

    /** What your town has won at a city it doesn't hold; past {@code cap} the trough is shaded, as nothing fills it now. */
    public static void free(GuiGraphics g, Theme t, int x, int y, int w, Bars bars, int cap) {
        t.bar(g, x, y, w, bars.most() / 100.0, bars.lead().colour());
        int inner = w - 2;
        if (cap < 100) {
            int at = x + 1 + inner * cap / 100;
            g.fill(at, y + 1, x + w - 1, y + 4, 0x70000000);
            g.fill(at, y, at + 1, y + H, Tidepool.INK);
        }
        for (Bar b : bars.behind()) {
            int at = Math.max(x + 3, x + 1 + inner * bars.get(b) / 100);
            g.fill(at - 3, y, at + 1, y + H, Tidepool.INK);
            g.fill(at - 2, y, at, y + H, b.colour());
        }
    }

    /** The loyalty of a city your town holds, in the colour of how it was won. */
    public static void held(GuiGraphics g, Theme t, int x, int y, int w, int loyalty, Path how) {
        t.bar(g, x, y, w, loyalty / 100.0, how.hasIcon() ? how.colour : GOLD);
    }

    public static Path path(String heldId) {
        return HeldKind.byId(heldId).map(Path::of).orElse(Path.NONE);
    }

    /** The way that leads, by name, or that nothing is won there yet. */
    public static String label(Bars bars) {
        return bars.most() == 0 ? Tidepool.tr("city.bar.none") : bars.lead().displayName;
    }

    /** A feeling: its face, and its word beside it. Returns its width. */
    public static int feeling(GuiGraphics g, Font font, int x, int y, Feeling f, String word) {
        Tidepool.icon(g, f.icon, x, y - 1);
        g.drawString(font, word, x + 12, y, Tidepool.mix(f.colour(), 0xFF000000, 0.35), false);
        return 12 + font.width(word);
    }

    /** How a city or town feels about yours. */
    public static int relation(GuiGraphics g, Font font, int x, int y, int relation) {
        return feeling(g, font, x, y, Feeling.of(relation), Tidepool.bandName(relation));
    }
}

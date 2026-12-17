package dev.primordia.neoforge.client;

import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The recap card at a stage change (cohesion design, proposal F): the Lineage page's entry for the stage just left,
 * shown on the HUD for a few seconds after the title: what you were, the mark you earned, and what it does next.
 * It doesn't stop play; the journal's Lineage tab keeps it.
 */
public final class RecapCard {
    private RecapCard() {}

    static final long SHOW_MS = 9000, FADE_MS = 800;
    private static final int W = 230, H = 58;
    private static final Theme T = Theme.JOURNAL;

    private static LineageRules.Mark mark;
    private static String detail = "";
    private static long shownAt;

    public static void show(String markName, String how) {
        try {
            mark = LineageRules.Mark.valueOf(markName);
        } catch (IllegalArgumentException e) {
            return;
        }
        detail = how;
        shownAt = net.minecraft.Util.getMillis();
    }

    public static void render(GuiGraphics g, Minecraft mc) {
        if (mark == null) return;
        long age = net.minecraft.Util.getMillis() - shownAt;
        if (age > SHOW_MS) {
            mark = null;
            return;
        }
        var font = Tidepool.font();
        int x = (mc.getWindow().getGuiScaledWidth() - W) / 2, y = 34;
        // Slide in from above, fade by sliding back out.
        if (age < FADE_MS) y -= (int) ((FADE_MS - age) * (H + 34) / FADE_MS);
        else if (age > SHOW_MS - FADE_MS) y -= (int) ((age - (SHOW_MS - FADE_MS)) * (H + 34) / FADE_MS);
        T.card(g, x, y, W, H);
        String stage = Stage.byId(mark.stage).map(Stage::title).orElse(mark.stage);
        Tidepool.centred(g, font, Tidepool.tr("recap.title", stage), x + W / 2, y + 5, T.cardMuted(), false);
        Path path = Path.of(mark);
        int nameW = font.width(mark.displayName) + (path.hasIcon() ? 12 : 0);
        int nx = x + (W - nameW) / 2;
        if (path.hasIcon()) {
            Tidepool.icon(g, path.icon, nx, y + 17);
            nx += 12;
        }
        g.drawString(font, mark.displayName, nx, y + 18, path.colour, false);
        Tidepool.centred(g, font, Tidepool.fit(font, detail, W - 12), x + W / 2, y + 30, T.cardText(), false);
        Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("recap.next", mark.effect), W - 12), x + W / 2, y + 43, T.cardMuted(), false);
    }
}

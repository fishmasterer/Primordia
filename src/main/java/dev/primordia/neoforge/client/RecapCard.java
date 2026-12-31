package dev.primordia.neoforge.client;

import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.neoforge.network.RecapPayload;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * The recap card at a stage change (cohesion design, proposal F): the Your past page's entry for the stage just left,
 * shown on the HUD for a few seconds after the title: what you were, the mark you earned, and what it does next.
 * It doesn't stop play; the Journal's Your past page keeps it.
 */
public final class RecapCard {
    private RecapCard() {}

    static final long SHOW_MS = 9000, FADE_MS = 800;
    private static final int W = 230, H = 58;
    private static final Theme T = Theme.CREATURE;

    private static LineageRules.Mark mark;
    /** On entering Voyage the card shows the philosophy the four earlier stages made instead of a mark. */
    private static Philosophy philosophy;
    private static String detail = "";
    private static long shownAt, drawnAt;

    /** A card that came while another was up: the end of Civilization brings two, the stage's mark and what all four made. */
    private static RecapPayload waiting;

    public static void show(String markName, String how) {
        if (up()) {
            waiting = new RecapPayload(markName, how);
            return;
        }
        philosophy = null;
        mark = null;
        if (markName.startsWith(RecapPayload.PHILOSOPHY)) {
            philosophy = Philosophy.byId(markName.substring(RecapPayload.PHILOSOPHY.length())).orElse(null);
            shownAt = net.minecraft.Util.getMillis();
            return;
        }
        try {
            mark = LineageRules.Mark.valueOf(markName);
        } catch (IllegalArgumentException e) {
            return;
        }
        detail = how;
        shownAt = net.minecraft.Util.getMillis();
    }

    /** Whether the card is up: the goal lines leave it the top of the screen. */
    static boolean showing() { return up() && !flying(); }

    /** At the stick of a ship under a sky there is a launch or a landing to look at: the card waits until space, or until they step out. */
    private static boolean flying() {
        var player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() instanceof dev.primordia.neoforge.voyage.ShipEntity && !dev.primordia.neoforge.voyage.space.Deep.is(player.level());
    }

    private static boolean up() {
        return (mark != null || philosophy != null) && net.minecraft.Util.getMillis() - shownAt <= SHOW_MS;
    }

    public static void render(GuiGraphics g, Minecraft mc) {
        if (mark == null && philosophy == null) return;
        long now = net.minecraft.Util.getMillis(), last = Math.max(shownAt, drawnAt);
        drawnAt = now;
        boolean waits = flying() || !Turns.may(dev.primordia.core.moment.Turn.RECAP);
        if (waits || now - last > 250) shownAt += now - last; // it waits for its turn, or a scene had the whole screen: it isn't missed
        if (waits) return;
        long age = now - shownAt;
        if (age > SHOW_MS) {
            mark = null;
            philosophy = null;
            RecapPayload then = waiting;
            waiting = null;
            if (then != null) show(then.mark(), then.detail());
            return;
        }
        var font = Tidepool.font();
        int x = (mc.getWindow().getGuiScaledWidth() - W) / 2, y = Math.max(34, Hud.cardTop());
        // Slide in from above, fade by sliding back out.
        if (age < FADE_MS) y -= (int) ((FADE_MS - age) * (H + 34) / FADE_MS);
        else if (age > SHOW_MS - FADE_MS) y -= (int) ((age - (SHOW_MS - FADE_MS)) * (H + 34) / FADE_MS);
        T.card(g, x, y, W, H);
        Hud.takeTop(y + H);
        String title = philosophy != null ? Tidepool.tr("recap.philosophy")
                : Tidepool.tr("recap.title", Stage.byId(mark.stage).map(Stage::title).orElse(mark.stage));
        String name = philosophy != null ? Tidepool.tr("philosophy." + philosophy.id()) : mark.displayName;
        String line = philosophy != null ? Tidepool.tr("philosophy." + philosophy.id() + ".why") : detail;
        String next = philosophy != null ? Tidepool.tr("recap.power", Tidepool.tr("philosophy." + philosophy.id() + ".short")) : Tidepool.tr("recap.next", mark.effect);
        Tidepool.centred(g, font, title, x + W / 2, y + 5, T.cardMuted(), false);
        Path path = philosophy != null ? philosophy.path : Path.of(mark);
        int nameW = font.width(name) + (path.hasIcon() ? 12 : 0);
        int nx = x + (W - nameW) / 2;
        if (path.hasIcon()) {
            Tidepool.icon(g, path.icon, nx, y + 17);
            nx += 12;
        }
        g.drawString(font, name, nx, y + 18, path.colour, false);
        Tidepool.centred(g, font, Tidepool.fit(font, line, W - 12), x + W / 2, y + 30, T.cardText(), false);
        Tidepool.centred(g, font, Tidepool.fit(font, next, W - 12), x + W / 2, y + 43, T.cardMuted(), false);
    }
}

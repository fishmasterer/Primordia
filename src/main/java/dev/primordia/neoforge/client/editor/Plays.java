package dev.primordia.neoforge.client.editor;

import dev.primordia.core.editor.BodyReading;
import dev.primordia.core.progress.Diet;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** How a body plays, in sentences: what it survives, how fast it kills, runs and jumps. Used for the panel and for what a part would change. */
final class Plays {
    private Plays() {}

    /**
     * One sentence with its number picked out.
     *
     * @param before the words before the number, {@code after} those after it
     * @param change 1 better than it was, -1 worse, 0 the same
     * @param was    what the number was, or "" if it is the same
     */
    record Row(String icon, String before, String number, String after, int change, String was) {
        int colour() { return change > 0 ? Slab.GOOD : change < 0 ? Slab.BAD : Slab.CREAM; }

        String text() { return before + number + after + (was.isEmpty() ? "" : Tidepool.tr("editor.plays.was", was)); }

        void draw(GuiGraphics g, Font font, int x, int y, int w) {
            Tidepool.icon(g, icon, x, y - 1);
            x += 12;
            g.drawString(font, before, x, y, Slab.DIM, false);
            x += font.width(before);
            g.drawString(font, number, x, y, colour(), false);
            x += font.width(number);
            g.drawString(font, Tidepool.fit(font, after + (was.isEmpty() ? "" : Tidepool.tr("editor.plays.was", was)), w - x), x, y, Slab.DIM, false);
        }
    }

    /**
     * The sentences of a body, in the order of the stats they come from.
     *
     * @param own the player's own body, whose senses go to its kin
     */
    static List<Row> of(BodyReading was, BodyReading now, Diet ate, Diet eats, boolean own) {
        List<Row> out = new ArrayList<>();
        out.add(row("health", now.survives() == 1 ? "survives_one" : "survives", was.survives(), now.survives(), "%.0f", 1));
        boolean harmless = now.kills() > 99;
        out.add(harmless ? new Row("attack", Tidepool.tr("editor.plays.harmless"), "", "", was.kills() > 99 ? 0 : -1, "")
                : row("attack", now.kills() == 1 ? "kills_one" : "kills", was.kills() > 99 ? now.kills() : was.kills(), now.kills(), "%.0f", -1));
        out.add(row("speed", "runs", was.runs(), now.runs(), "%.1f", 1));
        out.add(row("senses", own ? "kin_sees" : "sees", was.sees(), now.sees(), "%.0f", 1));
        out.add(row("jump", "jumps", was.jumps(), now.jumps(), "%.1f", 1));
        String[] eat = split("editor.plays.eats");
        out.add(new Row(eats == Diet.CARNIVORE ? "diet_meat" : eats == Diet.OMNIVORE ? "diet_omni" : "diet_plant", eat[0], food(eats), eat[1],
                eats == ate ? 0 : eats == Diet.NONE ? -1 : 1, eats == ate ? "" : food(ate)));
        return out;
    }

    private static String food(Diet d) { return Tidepool.tr("editor.plays.eats." + d.id()); }

    private static Row row(String icon, String key, double was, double now, String format, int better) {
        String a = String.format(Locale.ROOT, format, was), b = String.format(Locale.ROOT, format, now);
        String[] words = split("editor.plays." + key);
        int change = a.equals(b) ? 0 : now > was ? better : -better;
        return new Row(icon, words[0], b, words[1], change, change == 0 ? "" : a);
    }

    /** The words before and after a sentence's number, wherever the language puts it. */
    private static String[] split(String key) {
        String s = Tidepool.tr(key, "\u0001");
        int at = s.indexOf('\u0001');
        return at < 0 ? new String[]{s + " ", ""} : new String[]{s.substring(0, at), s.substring(at + 1)};
    }
}

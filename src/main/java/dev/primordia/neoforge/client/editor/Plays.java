package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.core.editor.BodyReading;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.work.BodyWork.Kind;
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
     * @param label  a few words that go beside the number when it stands alone
     */
    record Row(String icon, String before, String number, String after, int change, String was, String label) {
        int colour() { return change > 0 ? Hide.GOOD : change < 0 ? Hide.BAD : Hide.CREAM; }

        String text() { return before + number + after + (was.isEmpty() ? "" : Tidepool.tr("editor.plays.was", was)); }

        void draw(GuiGraphics g, Font font, int x, int y, int w) {
            Tidepool.icon(g, icon, x, y - 1);
            x += 12;
            g.drawString(font, before, x, y, Hide.DIM, false);
            x += font.width(before);
            g.drawString(font, number, x, y, colour(), false);
            x += font.width(number);
            g.drawString(font, Tidepool.fit(font, after + (was.isEmpty() ? "" : Tidepool.tr("editor.plays.was", was)), w - x), x, y, Hide.DIM, false);
        }

        /** Whether the icon stands for it, since it has no number or its words say it. */
        private boolean inWords() { return number.isEmpty() || label.contains(number) || Character.isLetter(number.charAt(0)); }

        /** The number big, its few words beside it: the numbers stand in a column {@code column} wide. */
        void drawBig(GuiGraphics g, Font font, int x, int y, int w, int column) {
            if (inWords()) Tidepool.icon(g, icon, x + column - 11, y - 1);
            else {
                var big = Tidepool.title(number);
                g.drawString(font, big, x + column - font.width(big), y, colour(), true);
            }
            String s = label + (was.isEmpty() ? "" : Tidepool.tr("editor.plays.was", was));
            g.drawString(font, Tidepool.fit(font, s, w - column - 5), x + column + 5, y, change != 0 && inWords() ? colour() : Hide.CREAM, true);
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
        out.add(harmless ? new Row("attack", Tidepool.tr("editor.plays.harmless"), "", "", was.kills() > 99 ? 0 : -1, "", Tidepool.tr("editor.plays.harmless"))
                : row("attack", now.kills() == 1 ? "kills_one" : "kills", was.kills() > 99 ? now.kills() : was.kills(), now.kills(), "%.0f", -1));
        out.add(row("speed", "runs", was.runs(), now.runs(), "%.1f", 1));
        out.add(row("senses", own ? "kin_sees" : "sees", was.sees(), now.sees(), "%.0f", 1));
        out.add(row("jump", "jumps", was.jumps(), now.jumps(), "%.1f", 1));
        String[] eat = split("editor.plays.eats");
        out.add(new Row(eats == Diet.CARNIVORE ? "diet_meat" : eats == Diet.OMNIVORE ? "diet_omni" : "diet_plant", eat[0], food(eats), eat[1],
                eats == ate ? 0 : eats == Diet.NONE ? -1 : 1, eats == ate ? "" : food(ate), eat[0] + food(eats) + eat[1]));
        for (Kind k : Kind.values()) if (now.work().containsKey(k)) out.add(work(k, was.work().getOrDefault(k, 0), now.work().get(k)));
        return out;
    }

    /** What a body does with no tool: "Digs earth like a stone shovel", and beside the icon "Earth: stone shovel". */
    private static Row work(Kind k, int was, int now) {
        if (k == Kind.GRAZE) {
            String says = Tidepool.tr("editor.plays.work.graze");
            return new Row(GRAZES, says, "", "", was == 0 ? 1 : 0, "", Tidepool.tr("editor.plays.label.work.graze"));
        }
        String[] words = split("editor.plays.work." + k.id());
        return new Row(WORK_ICONS[k.ordinal()], words[0], Tidepool.tr("editor.plays.work.like." + now), words[1], Integer.compare(now, was),
                was == now || was == 0 ? "" : Tidepool.tr("editor.plays.work.like." + was), Tidepool.tr("editor.plays.label.work." + k.id(), Tidepool.tr("editor.plays.work.material." + now)));
    }

    /** By {@link Kind}: a spade, an axe, a blade and a pickaxe. */
    private static final String[] WORK_ICONS = {"role_earthworks", "role_builder", "blade", "role_miner"};

    private static final String GRAZES = "path_peaceful";

    /** What is said under a sentence about a body's work when it is pointed at. */
    static String workTip(Row r) { return Tidepool.tr(r.icon().equals(GRAZES) ? "editor.plays.work.graze.tip" : "editor.plays.work.tip"); }

    private static String food(Diet d) { return Tidepool.tr("editor.plays.eats." + d.id()); }

    private static Row row(String icon, String key, double was, double now, String format, int better) {
        String a = String.format(Locale.ROOT, format, was), b = String.format(Locale.ROOT, format, now);
        String[] words = split("editor.plays." + key);
        int change = a.equals(b) ? 0 : now > was ? better : -better;
        return new Row(icon, words[0], b, words[1], change, change == 0 ? "" : a, Tidepool.tr("editor.plays.label." + key));
    }

    /** The words before and after a sentence's number, wherever the language puts it. */
    private static String[] split(String key) {
        String s = Tidepool.tr(key, "\u0001");
        int at = s.indexOf('\u0001');
        return at < 0 ? new String[]{s + " ", ""} : new String[]{s.substring(0, at), s.substring(at + 1)};
    }
}

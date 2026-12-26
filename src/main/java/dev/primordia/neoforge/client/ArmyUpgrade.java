package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TownArmyPayload.Next;
import dev.primordia.neoforge.network.TownArmyPayload.Squad;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Upgrade view of the Army page (docs/squads.md): what the picked squad was, is and can become, drawn on its own bodies, and
 * under that what the next step takes. A step is for good, so the way not taken is gone.
 */
final class ArmyUpgrade {
    private static final Theme T = Theme.CIV;
    private static final int TREE_H = 104, LINE = 0xFF7A5A22;

    /** The troop that is asked about, one of those it can become next. */
    private static String wanted = "";

    private final TownArmyPage page;

    ArmyUpgrade(TownArmyPage page) {
        this.page = page;
    }

    private static Next next(Squad s) {
        for (Next n : s.next()) if (n.troop().equals(wanted)) return n;
        return s.next().isEmpty() ? null : s.next().get(0);
    }

    /** Where each troop of the squad's line stands: a column for each tier, and a row for each end. */
    private Map<Troop, Tidepool.Rect> places(Troop now) {
        Map<Troop, Double> rows = new LinkedHashMap<>();
        double[] ends = {0};
        row(now, rows, ends);
        Troop first = now;
        while (!first.first()) {
            Troop was = first.from().get(0);
            rows.put(was, rows.get(now));
            first = was;
        }
        int least = first.tier(), columns = rows.keySet().stream().mapToInt(Troop::tier).max().orElse(least) - least + 1;
        int w = Math.min(92, (page.right() - page.x() + 8) / columns), h = Math.min(52, (int) (TREE_H / ends[0]));
        int top = page.y() + (int) (TREE_H - h * ends[0]) / 2;
        Map<Troop, Tidepool.Rect> out = new LinkedHashMap<>();
        rows.forEach((t, at) -> out.put(t, new Tidepool.Rect(page.x() + (t.tier() - least) * w, top + (int) Math.round(at * h), w - 8, h - 2)));
        return out;
    }

    private static double row(Troop t, Map<Troop, Double> rows, double[] ends) {
        double at = 0;
        for (Troop n : t.next()) at += row(n, rows, ends);
        at = t.next().isEmpty() ? ends[0]++ : at / t.next().size();
        rows.put(t, at);
        return at;
    }

    void init() {
        Squad s = TownArmyPage.squad();
        Troop now = Troop.byId(s.troop()).orElseThrow();
        places(now).forEach((t, r) -> {
            if (now.next().contains(t)) page.screen.add(new FocusCard(r, Component.translatable("primordia.ui.troop." + t.id()), () -> {
                wanted = t.id();
                page.screen.rebuild();
            }));
        });
        Next n = next(s);
        int bx = page.right() - 136, by = page.y() + TREE_H + 7;
        if (n != null && TotemScreen.tabs.command()) page.screen.add(TidepoolButton.of(Component.literal(Tidepool.tr("army.become", Tidepool.tr("troop." + n.troop()))),
                b -> page.act("upgrade", s.id().toString(), n.troop()), bx, by, 129, 18).theme(T).primary()).active = n.stops().isEmpty();
        page.screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> page.show(TownArmyPage.View.ARMY), bx, by + 22, 129, 15).theme(T));
    }

    void render(GuiGraphics g, Font font, int mx, int my) {
        Squad s = TownArmyPage.squad();
        if (s == null) return;
        Troop now = Troop.byId(s.troop()).orElse(null);
        if (now == null) return;
        Next n = next(s);
        Map<Troop, Tidepool.Rect> at = places(now);
        at.forEach((t, r) -> {
            for (Troop to : t.next()) if (at.containsKey(to)) {
                Tidepool.Rect q = at.get(to);
                int y0 = r.y() + r.h() / 2, y1 = q.y() + q.h() / 2, mid = r.right() + 4;
                g.fill(r.right(), y0, mid, y0 + 1, LINE);
                g.fill(mid, Math.min(y0, y1), mid + 1, Math.max(y0, y1) + 1, LINE);
                g.fill(mid, y1, q.x(), y1 + 1, LINE);
            }
        });
        at.forEach((t, r) -> {
            boolean can = now.next().contains(t);
            if (t == now || can && (r.contains(mx, my) || n != null && n.troop().equals(t.id()))) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else T.card(g, r.x(), r.y(), r.w(), r.h());
            TownArmyPage.body(s.body()).ifPresent(b -> TroopLooks.portrait(g, b, t, TownArmyPage.view.colour(), r.x() + 18, r.y() + 10, r.w() - 20, r.h() - 11));
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("troop." + t.id()), r.w() - 6), r.x() + 4, r.y() + 2, t == now || can ? T.cardHead() : T.cardMuted(), false);
            g.drawString(font, TownArmyPage.roman(t.tier()), r.x() + 4, r.y() + 12, WARM, false);
        });
        int x = page.x(), y = page.y() + TREE_H + 3, w = page.right() - x;
        T.card(g, x, y, w, 50);
        if (n == null) {
            g.drawString(font, Tidepool.tr("army.next.none"), x + 7, y + 7, T.cardText(), false);
            return;
        }
        Troop to = Troop.byId(n.troop()).orElseThrow();
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.to_become", Tidepool.tr("troop." + n.troop())), w - 150), x + 7, y + 5, T.cardHead(), false);
        int need = SquadRules.winsNeeded(dev.primordia.core.civ.war.Squad.Rank.at(s.rank() + 1)), days = SquadTuning.now().drillDays();
        boolean drill = s.rank() == 0 && s.wins() < need;
        int col = (w - 150) / 2;
        need(g, font, Tidepool.tr(drill ? "army.need.drill" : "army.need.wins", Math.min(drill ? s.drill() : s.wins(), drill ? days : need), drill ? days : need), !n.stops().contains("learn"), x + 7, y + 17, col);
        need(g, font, Tidepool.tr("army.need.part", TownArmyPage.roman(to.partTier())), !n.stops().contains("part"), x + 7 + col, y + 17, col);
        need(g, font, Tidepool.tr("army.need.barracks", SquadRules.barracksFor(dev.primordia.core.civ.war.Squad.Rank.at(to.tier()))), !n.stops().contains("barracks"), x + 7, y + 27, col);
        need(g, font, Tidepool.tr("army.need.body"), !n.stops().contains("body"), x + 7 + col, y + 27, col);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.need.cost", Tidepool.number(n.price()), s.size()), w - 150), x + 7, y + 37, T.cardText(), false);
    }

    private static final int WARM = 0xFFB07A1C;

    /** One thing the step takes: a tick in green, or a cross in red while it is missing. */
    private static void need(GuiGraphics g, Font font, String s, boolean met, int x, int y, int w) {
        g.drawString(font, Tidepool.fit(font, (met ? "\u2714 " : "\u2718 ") + s, w - 4), x, y, met ? TownArmyPage.GOOD : TownArmyPage.BAD, false);
    }
}

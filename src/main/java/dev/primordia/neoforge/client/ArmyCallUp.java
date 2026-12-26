package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.network.TownArmyPayload.Species;
import dev.primordia.neoforge.network.TownArmyPayload.Squad;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Call up view of the Army page (docs/squads.md): the species whose families could serve, what each is best as and how good
 * a body it has for it, and beside them the squads, which take one more or let one go. The picked species is the one that comes;
 * without one, the best body does.
 */
final class ArmyCallUp {
    private static final Theme T = Theme.CIV;
    private static final int LIST_W = 176, ROW = 24, ROWS = 5;

    /** The species to call up, or null for whoever is best. */
    private static UUID species;
    private static int scroll, squadScroll;

    private final TownArmyPage page;

    ArmyCallUp(TownArmyPage page) {
        this.page = page;
    }

    private static List<Species> able() {
        return TownArmyPage.view.able();
    }

    private static List<Squad> squads() {
        return TownArmyPage.view.squads();
    }

    private Tidepool.Rect family(int i) {
        return new Tidepool.Rect(page.x(), page.y() + 12 + i * ROW, LIST_W - 5, ROW - 2);
    }

    private int squadsX() {
        return page.x() + LIST_W + 5;
    }

    private Tidepool.Rect squad(int i) {
        return new Tidepool.Rect(squadsX(), page.y() + 12 + i * ROW, page.right() - squadsX() - 5, ROW - 2);
    }

    void init() {
        if (able().stream().noneMatch(a -> a.id().equals(species))) species = null;
        scroll = Math.max(0, Math.min(scroll, able().size() - ROWS));
        squadScroll = Math.max(0, Math.min(squadScroll, squads().size() - ROWS));
        for (int i = 0; i < Math.min(ROWS, able().size()); i++) {
            Species a = able().get(i + scroll);
            page.screen.add(new FocusCard(family(i), Component.literal(a.name()), () -> {
                species = a.id().equals(species) ? null : a.id();
                page.screen.rebuild();
            }));
        }
        if (!TotemScreen.tabs.command()) return;
        boolean room = TownArmyPage.view.serving() < TownArmyPage.view.most() && !able().isEmpty();
        for (int i = 0; i < Math.min(ROWS, squads().size()); i++) {
            Squad s = squads().get(i + squadScroll);
            Tidepool.Rect c = squad(i);
            var less = page.screen.add(TidepoolButton.of(Component.literal("-"), b -> page.act("remove", s.id().toString(), ""), c.right() - 33, c.y() + 4, 14, 14).theme(T));
            less.active = s.size() > 0;
            less.setTooltip(Tooltip.create(Component.translatable("primordia.ui.army.remove.tip")));
            var more = page.screen.add(TidepoolButton.of(Component.literal("+"), b -> page.act(species == null ? "fill" : "add", s.id().toString(), species == null ? "" : species.toString()),
                    c.right() - 17, c.y() + 4, 14, 14).theme(T));
            more.active = room && s.size() < TownArmyPage.size();
            more.setTooltip(Tooltip.create(Component.translatable(species == null ? "primordia.ui.army.fill.tip" : "primordia.ui.army.add.tip")));
            if (s.size() > 0) continue;
            // Nobody has joined, so what it is to be can still be chosen.
            var line = page.screen.add(TidepoolButton.of(Component.translatable(s.troop().isEmpty() ? "primordia.ui.army.any" : "primordia.ui.army.other"),
                    b -> page.act("line", s.id().toString(), after(s.troop())), c.right() - 83, c.y() + 4, 48, 14).theme(T));
            line.active = !lines().isEmpty();
            line.setTooltip(Tooltip.create(Component.translatable("primordia.ui.army.line.tip")));
        }
        if (squads().isEmpty()) return;
        boolean auto = squads().stream().allMatch(Squad::auto);
        page.screen.add(TidepoolButton.of(Component.translatable(auto ? "primordia.ui.army.auto_on" : "primordia.ui.army.auto_off"), b -> page.act("auto", "", auto ? "0" : "1"),
                squadsX(), page.y() + 14 + ROWS * ROW, 54, 14).theme(T));
    }

    /** What the bodies here, or the picked one, can begin as, in the order of the list of troops. */
    private static List<String> lines() {
        return Troop.all().stream().map(Troop::id).filter(t -> able().stream().anyMatch(a -> (species == null || a.id().equals(species)) && a.lines().contains(t))).toList();
    }

    private static String after(String troop) {
        List<String> all = new ArrayList<>(lines());
        return all.isEmpty() ? "" : all.get((all.indexOf(troop) + 1) % all.size());
    }

    boolean scrolled(double mx, int by) {
        if (mx < squadsX()) scroll += by;
        else squadScroll += by;
        page.screen.rebuild();
        return true;
    }

    void render(GuiGraphics g, Font font, int mx, int my) {
        int x = page.x(), y = page.y(), sx = squadsX();
        String all = String.valueOf(able().stream().mapToInt(Species::count).sum());
        T.heading(g, font, Tidepool.tr("army.families"), x, y, LIST_W - 10 - font.width(all));
        Tidepool.right(g, font, all, x + LIST_W - 5, y + 1, T.muted(), false);
        if (able().isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("army.families.none"), x, y + 16, LIST_W - 10, T.muted());
        for (int i = 0; i < Math.min(ROWS, able().size()); i++) {
            Species a = able().get(i + scroll);
            Tidepool.Rect c = family(i);
            if (a.id().equals(species) || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
            else T.card(g, c.x(), c.y(), c.w(), c.h());
            NestFrame.portraitWell(g, c.x() + 3, c.y() + 3, 24, 16);
            TownArmyPage.body(a.id()).ifPresent(b -> TroopLooks.portrait(g, b, null, TownArmyPage.view.colour(), c.x() + 3, c.y() + 3, 24, 16));
            String count = String.valueOf(a.count());
            g.drawString(font, Tidepool.fit(font, a.name(), c.w() - 46 - font.width(count)), c.x() + 31, c.y() + 3, T.cardHead(), false);
            Tidepool.right(g, font, count, c.right() - 6, c.y() + 3, T.cardText(), false);
            if (a.lines().isEmpty()) continue;
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("troop." + a.lines().get(0)), c.w() - 60), c.x() + 31, c.y() + 12, T.cardMuted(), false);
            WorkPips.draw(g, a.quality(), c.right() - 23, c.y() + 14, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        }
        TownArmyPage.bar(g, x + LIST_W - 3, y + 12, ROWS, ROW, able().size(), scroll);
        NestFrame.wrapped(g, font, Tidepool.tr("army.families.note"), x, y + 14 + ROWS * ROW, LIST_W - 8, T.muted());

        String serving = Tidepool.tr("army.serving", TownArmyPage.view.serving(), TownArmyPage.view.most());
        T.heading(g, font, Tidepool.tr("army.squads"), sx, y, page.right() - sx - 6 - font.width(serving));
        Tidepool.right(g, font, serving, page.right(), y + 1, T.muted(), false);
        if (squads().isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("army.none"), sx, y + 16, page.right() - sx - 4, T.muted());
        for (int i = 0; i < Math.min(ROWS, squads().size()); i++) {
            Squad s = squads().get(i + squadScroll);
            Tidepool.Rect c = squad(i);
            T.card(g, c.x(), c.y(), c.w(), c.h());
            TownArmyPage.face(g, s, c.x() + 3, c.y() + 3, 24, 16);
            g.drawString(font, Tidepool.fit(font, TownArmyPage.title(s), c.w() - (s.size() > 0 ? 66 : 116)), c.x() + 31, c.y() + 3, T.cardHead(), false);
            if (s.size() == 0) continue;
            for (int k = 0; k < TownArmyPage.size(); k++) {
                int px = c.x() + 31 + k * 7, py = c.y() + 14;
                g.fill(px, py, px + 6, py + 5, 0xFF7A5A22);
                g.fill(px + 1, py + 1, px + 5, py + 4, k >= s.size() ? 0xFFF4E9CC : k >= s.size() - s.hurt() ? TownArmyPage.BAD : WorkPips.CARD_ON);
            }
            g.drawString(font, TownArmyPage.roman(s.rank() + 1), c.x() + 34 + TownArmyPage.size() * 7, c.y() + 12, T.cardMuted(), false);
        }
        TownArmyPage.bar(g, page.right() - 3, y + 12, ROWS, ROW, squads().size(), squadScroll);
        if (!squads().isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("army.auto.note"), sx + 60, y + 14 + ROWS * ROW, page.right() - sx - 60, T.muted());
    }
}

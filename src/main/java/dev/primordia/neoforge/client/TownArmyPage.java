package dev.primordia.neoforge.client;

import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import dev.primordia.neoforge.network.TownArmyPayload;
import dev.primordia.neoforge.network.TownArmyPayload.Squad;
import dev.primordia.neoforge.network.TownCrewsPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * A town's Army page (docs/squads.md), beside Citizens: a card for each squad and each empty Barracks, what they cost and who
 * would meet a raid; beside them the picked squad, its leader and what can be decided about it. {@link TotemScreen} shows
 * it, and it sends that screen's actions.
 */
final class TownArmyPage {
    /** The town's squads, sent just before the screen opens. */
    static TownArmyPayload view = TownArmyPayload.NONE;

    private static final Theme T = Theme.CIV;
    private static final int LIST_W = 214, ROW = 28, ROWS = 4, PICKS = 6;
    private static final int BAD = 0xFFB0362B, GOOD = 0xFF3E7A34;
    private static final String[] RANKS = {"levy", "guard", "veteran"};

    /** The picked squad, kept while the game runs; whether its next leader is being chosen, and whether Stand down was clicked once. */
    private static UUID picked;
    private boolean choosing, sure;
    private int scroll, pickScroll;

    private final TotemScreen screen;

    TownArmyPage(TotemScreen screen) {
        this.screen = screen;
    }

    // ---- what it shows -----------------------------------------------------------------------------------------------

    private Squad squad() {
        for (Squad s : view.squads()) if (s.id().equals(picked)) return s;
        return view.squads().isEmpty() ? null : view.squads().get(0);
    }

    private static int cards() {
        return view.squads().size() + view.empty().size();
    }

    private static String name(UUID id) {
        return TotemScreen.tabs.workers().stream().filter(w -> w.id().equals(id)).map(Worker::name).findFirst().orElse("?");
    }

    private static String kind(Squad s) {
        return Tidepool.tr("army.kind." + (s.kind().isEmpty() ? RANKS[s.rank()] : s.kind().toLowerCase(java.util.Locale.ROOT)));
    }

    /** "Thorn's Wardens", or "2nd squad: Levies" as "Levies 2" while nobody leads it. */
    static String title(Squad s) {
        return s.leader().isPresent() ? Tidepool.tr("army.of", name(s.leader().get()), kind(s)) : kind(s) + " " + (view.squads().indexOf(s) + 1);
    }

    private float skill(UUID id) {
        for (Worker w : TotemScreen.tabs.workers()) if (w.id().equals(id)) return screen.skillOf(w, Roles.GUARD);
        return 1;
    }

    private List<UUID> candidates() {
        List<UUID> out = new ArrayList<>(TownCrewsPage.view.friends().stream().filter(f -> f.can().contains(Roles.GUARD)).map(TownCrewsPayload.Friend::id).toList());
        out.sort(Comparator.comparingDouble(id -> -skill(id)));
        return out;
    }

    // ---- layout ------------------------------------------------------------------------------------------------------

    private int x() {
        return screen.frame().x() + 12;
    }

    private int y() {
        return screen.frame().y() + TownTabs.TOP_PAGED;
    }

    private Tidepool.Rect card(int i) {
        return new Tidepool.Rect(x(), y() + 12 + i * ROW, LIST_W - 5, ROW - 2);
    }

    private Tidepool.Rect panel() {
        int px = x() + LIST_W + 6;
        return new Tidepool.Rect(px, y(), screen.frame().right() - 12 - px, 158);
    }

    private Tidepool.Rect pick(int i) {
        Tidepool.Rect p = panel();
        return new Tidepool.Rect(p.x() + 6, p.y() + 20 + i * 18, p.w() - 12, 17);
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    void init() {
        boolean cmd = TotemScreen.tabs.command();
        scroll = Math.max(0, Math.min(scroll, cards() - ROWS));
        for (int i = 0; i < Math.min(ROWS, cards()); i++) {
            int at = i + scroll;
            if (at < view.squads().size()) {
                Squad s = view.squads().get(at);
                screen.add(new FocusCard(card(i), Component.literal(title(s)), () -> {
                    picked = s.id();
                    choosing = sure = false;
                    screen.rebuild();
                }));
            } else if (cmd) {
                String plot = view.empty().get(at - view.squads().size());
                Tidepool.Rect c = card(i);
                screen.add(TidepoolButton.of(Component.translatable("primordia.ui.army.raise"), b -> act("raise", "", plot), c.right() - 66, c.y() + 6, 60, 14).theme(T));
            }
        }
        Squad s = squad();
        if (s == null || !cmd) return;
        Tidepool.Rect p = panel();
        int half = (p.w() - 18) / 2, by = p.bottom() - 21;
        if (choosing) {
            List<UUID> can = candidates();
            pickScroll = Math.max(0, Math.min(pickScroll, can.size() - PICKS));
            for (int i = 0; i < Math.min(PICKS, can.size()); i++) {
                UUID id = can.get(i + pickScroll);
                screen.add(new FocusCard(pick(i), Component.literal(name(id)), () -> lead(s, id.toString())));
            }
            screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> choose(false), p.x() + 7, by, half, 15).theme(T));
            screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.nobody"), b -> lead(s, ""), p.right() - 7 - half, by, half, 15).theme(T)).active = s.leader().isPresent();
            return;
        }
        if (s.rank() > 0 && s.kind().isEmpty()) {
            GuardRules.Kit[] kits = GuardRules.Kit.values();
            for (int i = 0; i < kits.length; i++) {
                GuardRules.Kit k = kits[i];
                String key = "primordia.ui.army.kind." + k.name().toLowerCase(java.util.Locale.ROOT);
                screen.add(TidepoolButton.of(Component.translatable(key), b -> act("kind", s.id().toString(), k.name()), p.x() + 7, p.y() + 84 + i * 17, p.w() - 14, 15).theme(T))
                        .setTooltip(Tooltip.create(Component.translatable(key + ".does")));
            }
        }
        var change = screen.add(TidepoolButton.of(Component.translatable(s.leader().isPresent() ? "primordia.ui.crews.change" : "primordia.ui.crews.choose"),
                b -> choose(true), p.x() + 7, by, half, 15).theme(T));
        change.active = s.leader().isPresent() || !candidates().isEmpty();
        if (!change.active) change.setTooltip(Tooltip.create(Component.translatable("primordia.ui.army.no_friends")));
        screen.add(TidepoolButton.of(Component.translatable(sure ? "primordia.ui.army.sure" : "primordia.ui.army.stand_down"), b -> {
            if (sure) act("stand_down", s.id().toString(), "");
            sure = !sure;
            screen.rebuild();
        }, p.right() - 7 - half, by, half, 15).theme(T)).setTooltip(Tooltip.create(Component.translatable("primordia.ui.army.stand_down.tip")));
    }

    private void act(String what, String squad, String arg) {
        screen.send(TotemActionPayload.ARMY, what + "|" + squad + "|" + arg);
    }

    private void choose(boolean on) {
        choosing = on;
        pickScroll = 0;
        screen.rebuild();
    }

    private void lead(Squad s, String who) {
        screen.send(TotemActionPayload.LEAD, CrewShares.squad(s.id()) + "|" + who);
        choose(false);
    }

    boolean scrolled(double mx, double my, double dy) {
        int by = (int) -Math.signum(dy);
        if (choosing && panel().contains(mx, my)) pickScroll += by;
        else if (mx < x() + LIST_W && cards() > ROWS) scroll += by;
        else return false;
        screen.rebuild();
        return true;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    void render(GuiGraphics g, Font font, int mx, int my) {
        int x = x(), y = y();
        String count = Tidepool.tr("army.barracks", view.squads().size(), view.barracks());
        T.heading(g, font, Tidepool.tr("army.squads"), x, y, LIST_W - 10 - font.width(count));
        Tidepool.right(g, font, count, x + LIST_W - 5, y + 1, T.muted(), false);
        Tidepool.right(g, font, Tidepool.tr("army.serving", view.serving(), view.most()), screen.frame().right() - 12, screen.frame().y() + TownTabs.PAGE_Y + 2, T.muted(), false);
        for (int i = 0; i < Math.min(ROWS, cards()); i++) {
            int at = i + scroll;
            Tidepool.Rect c = card(i);
            if (at < view.squads().size()) drawSquad(g, font, c, view.squads().get(at), mx, my);
            else {
                T.card(g, c.x(), c.y(), c.w(), c.h());
                g.drawString(font, Tidepool.tr("army.empty"), c.x() + 8, c.y() + 9, T.cardMuted(), false);
            }
        }
        if (cards() > ROWS) {
            int bx = x + LIST_W - 3, by = y + 12, bh = ROWS * ROW - 2, th = bh * ROWS / cards();
            g.fill(bx, by, bx + 3, by + bh, 0xFFBFAE88);
            int ty = by + (bh - th) * scroll / (cards() - ROWS);
            g.fill(bx, ty, bx + 3, ty + th, 0xFF7A5A22);
        }
        int fy = y + 14 + ROWS * ROW;
        if (cards() == 0) NestFrame.wrapped(g, font, Tidepool.tr("army.none"), x, y + 16, LIST_W - 10, T.muted());
        else {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.costs", view.wages(), view.food()), LIST_W - 6), x, fy, T.text(), false);
            int hurt = view.squads().stream().mapToInt(Squad::hurt).sum();
            if (hurt > 0) Tidepool.right(g, font, Tidepool.tr("army.hurt", hurt), x + LIST_W - 5, fy, BAD, false);
        }
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.raid", view.guards(), view.militia()), LIST_W - 6), x, fy + 12, T.muted(), false);
        Squad s = squad();
        if (s == null) return;
        Tidepool.Rect p = panel();
        T.card(g, p.x(), p.y(), p.w(), p.h());
        String size = s.size() + "/" + dev.primordia.core.civ.war.SquadTuning.now().size();
        T.heading(g, font, Tidepool.fitTitle(font, title(s), p.w() - 24 - font.width(size)), p.x() + 7, p.y() + 6, p.w() - 20 - font.width(size));
        Tidepool.right(g, font, size, p.right() - 7, p.y() + 7, T.cardMuted(), false);
        if (choosing) drawChoosing(g, font, s, mx, my);
        else drawPanel(g, font, p, s);
    }

    private void drawSquad(GuiGraphics g, Font font, Tidepool.Rect c, Squad s, int mx, int my) {
        if (s == squad() || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        if (s.leader().isPresent()) TownCrewsPage.face(g, s.leader().get(), c.x() + 4, c.y() + 4, 22, 18);
        else NestFrame.dashed(g, c.x() + 4, c.y() + 4, 22, 18, 0xFF9C8A66);
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, title(s), c.w() - 64)), c.x() + 31, c.y() + 4, T.cardHead(), false);
        WorkPips.draw(g, s.rank() + 1, c.x() + 31, c.y() + 16, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        g.drawString(font, Tidepool.tr("army.rank." + RANKS[s.rank()]), c.x() + 53, c.y() + 15, T.cardMuted(), false);
        Tidepool.right(g, font, s.size() + "/" + dev.primordia.core.civ.war.SquadTuning.now().size(), c.right() - 6, c.y() + 5, T.cardText(), false);
        boolean pick = s.rank() > 0 && s.kind().isEmpty();
        String state = Tidepool.tr(s.unpaid() > 0 ? "army.unpaid" : pick ? "army.pick" : s.rank() == 0 ? "army.training" : "army.home");
        Tidepool.right(g, font, state, c.right() - 6, c.y() + 15, s.unpaid() > 0 ? BAD : pick ? T.cardHead() : T.cardMuted(), false);
    }

    private void drawPanel(GuiGraphics g, Font font, Tidepool.Rect p, Squad s) {
        int x = p.x() + 7, w = p.w() - 14, y = p.y();
        if (s.leader().isPresent()) {
            TownCrewsPage.face(g, s.leader().get(), x, y + 20, 40, 32);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.leads", name(s.leader().get())), w - 46), x + 46, y + 21, T.cardText(), false);
        } else {
            NestFrame.dashed(g, x, y + 20, 40, 32, 0xFF9C8A66);
            g.drawString(font, Tidepool.tr("crews.no_leader"), x + 46, y + 21, T.cardMuted(), false);
        }
        WorkPips.draw(g, s.rank() + 1, x + 46, y + 33, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        g.drawString(font, Tidepool.tr("army.rank." + RANKS[s.rank()]), x + 68, y + 32, T.cardMuted(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.wage", s.wage()), w - 46), x + 46, y + 43, T.cardMuted(), false);
        int ly = y + 57;
        ly += lines(font, g, next(s), x, ly, w, T.cardText());
        if (s.hurt() > 0) ly += lines(font, g, Tidepool.tr(s.back() == 1 ? "army.hurt_back_one" : "army.hurt_back", s.hurt(), s.back()), x, ly, w, BAD);
        if (s.unpaid() > 0) lines(font, g, Tidepool.tr("army.unpaid_left", Math.max(1, dev.primordia.core.civ.war.SquadTuning.now().unpaidDays() - s.unpaid())), x, ly, w, BAD);
        else if (!s.kind().isEmpty()) {
            String key = "army.kind." + s.kind().toLowerCase(java.util.Locale.ROOT);
            ly += lines(font, g, Tidepool.tr(key + ".does"), x, ly, w, T.cardMuted());
            lines(font, g, Tidepool.tr(key + ".move"), x, ly, w, s.rank() == 2 ? GOOD : T.cardMuted());
        }
    }

    private static int lines(Font font, GuiGraphics g, String s, int x, int y, int w, int colour) {
        NestFrame.wrapped(g, font, s, x, y, w, colour);
        return font.split(Component.literal(s), w).size() * 10 + 1;
    }

    /** What the squad needs for its next rank, or that someone has to pick its kind. */
    private static String next(Squad s) {
        if (s.rank() > 0 && s.kind().isEmpty()) return Tidepool.tr("army.pick_kind");
        return s.rank() == 0 ? Tidepool.tr("army.next.guard", s.have(), s.need()) : s.rank() == 1 ? Tidepool.tr("army.next.veteran", s.have(), s.need())
                : Tidepool.tr("army.next.none", s.wins());
    }

    private void drawChoosing(GuiGraphics g, Font font, Squad s, int mx, int my) {
        List<UUID> can = candidates();
        for (int i = 0; i < Math.min(PICKS, can.size()); i++) {
            UUID id = can.get(i + pickScroll);
            Tidepool.Rect c = pick(i);
            if (s.leader().filter(id::equals).isPresent() || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
            else T.card(g, c.x(), c.y(), c.w(), c.h());
            TownCrewsPage.face(g, id, c.x() + 2, c.y() + 1, 17, 15);
            g.drawString(font, Tidepool.fit(font, name(id), c.w() - 44), c.x() + 23, c.y() + 5, T.cardText(), false);
            WorkPips.draw(g, TownCrewsPage.pips(Roles.GUARD, skill(id)), c.right() - 20, c.y() + 6, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        }
    }
}

package dev.primordia.neoforge.client;

import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * A town's Army page (docs/squads.md), beside Citizens: its companions, who lead and are never lost, in a row of their own;
 * under them a row for each squad and each empty Barracks, what they cost and who would meet a raid; beside those the picked
 * squad, its leader and what can be decided about it. {@link ArmyCallUp} and {@link ArmyUpgrade} are its other two views.
 * {@link TotemScreen} shows it, and it sends that screen's actions.
 */
final class TownArmyPage {
    /** The town's squads, sent just before the screen opens. */
    static TownArmyPayload view = TownArmyPayload.NONE;

    private static final Theme T = Theme.CIV;
    private static final int LIST_W = 214, ROW = 19, ROWS = 4, PICKS = 4, LEADERS = 5, LEADER_H = 31, TROOPS = 46;
    static final int BAD = 0xFFB0362B, GOOD = 0xFF3E7A34;
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI"};

    /** What the page shows: the squads, who could be called up to them, or what the picked one can become. */
    enum View { ARMY, CALL_UP, UPGRADE }

    /** Kept while the game runs, as every action opens the screen anew. */
    private static View shown = View.ARMY;

    /** The picked squad, kept while the game runs; whether its next leader is being chosen, and whether Stand down was clicked once. */
    private static UUID picked;
    private boolean choosing, sure;
    private int pickScroll, leaderScroll;
    private static int scroll;

    final TotemScreen screen;
    private final ArmyCallUp callUp = new ArmyCallUp(this);
    private final ArmyUpgrade upgrade = new ArmyUpgrade(this);

    /** Another world has another army. */
    static void forget() {
        view = TownArmyPayload.NONE;
        shown = View.ARMY;
        picked = null;
        scroll = 0;
    }

    TownArmyPage(TotemScreen screen) {
        this.screen = screen;
    }

    // ---- what it shows -----------------------------------------------------------------------------------------------

    static Squad squad() {
        for (Squad s : view.squads()) if (s.id().equals(picked)) return s;
        return view.squads().isEmpty() ? null : view.squads().get(0);
    }

    private static int cards() {
        return view.squads().size() + view.empty().size();
    }

    private static String name(UUID id) {
        return TotemScreen.tabs.workers().stream().filter(w -> w.id().equals(id)).map(Worker::name).findFirst().orElse("?");
    }

    static void pick(Squad s) {
        picked = s.id();
    }

    static String kind(Squad s) {
        return Tidepool.tr(s.troop().isEmpty() ? "army.nobody" : "troop." + s.troop());
    }

    static String roman(int tier) {
        return ROMAN[Math.max(1, Math.min(ROMAN.length, tier)) - 1];
    }

    /** The body of a species that is shown here. */
    static Optional<Genome> body(UUID species) {
        return view.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    /** What a squad looks like: one of them, as the troop they are. */
    static void face(GuiGraphics g, Squad s, int x, int y, int w, int h) {
        NestFrame.portraitWell(g, x, y, w, h);
        body(s.body()).ifPresent(b -> TroopLooks.portrait(g, b, Troop.byId(s.troop()).orElse(null), view.colour(), x, y, w, h));
    }

    /** The town's befriended creatures: those who lead a squad first, then the best at guarding. */
    private List<TownCrewsPayload.Friend> companions() {
        List<TownCrewsPayload.Friend> out = new ArrayList<>(TownCrewsPage.view.friends());
        out.sort(Comparator.comparing((TownCrewsPayload.Friend f) -> led(f.id()).isEmpty()).thenComparingDouble(f -> -skill(f.id())));
        return out;
    }

    private static Optional<Squad> led(UUID who) {
        return view.squads().stream().filter(s -> s.leader().filter(who::equals).isPresent()).findFirst();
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

    int x() {
        return screen.frame().x() + 12;
    }

    int right() {
        return screen.frame().right() - 12;
    }

    int y() {
        return screen.frame().y() + TownTabs.TOP_PAGED;
    }

    private Tidepool.Rect card(int i) {
        return new Tidepool.Rect(x(), y() + TROOPS + 11 + i * ROW, LIST_W - 5, ROW - 1);
    }

    private Tidepool.Rect companion(int i) {
        int w = (right() - x() + 3) / LEADERS;
        return new Tidepool.Rect(x() + i * w, y() + 11, w - 3, LEADER_H);
    }

    private Tidepool.Rect panel() {
        int px = x() + LIST_W + 6;
        return new Tidepool.Rect(px, y() + TROOPS, right() - px, 113);
    }

    private Tidepool.Rect pick(int i) {
        Tidepool.Rect p = panel();
        return new Tidepool.Rect(p.x() + 6, p.y() + 19 + i * 18, p.w() - 12, 17);
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    /** Which part of the page is shown, at the end of the row of pages. */
    private void switches() {
        Font font = Minecraft.getInstance().font;
        int px = right();
        for (View v : List.of(View.CALL_UP, View.ARMY)) {
            Component name = Component.translatable("primordia.ui.army.view." + v.name().toLowerCase(Locale.ROOT));
            int w = font.width(name) + 10;
            px -= w;
            screen.add(TidepoolButton.of(name, b -> show(v), px, screen.frame().y() + TownTabs.PAGE_Y, w, TownTabs.PAGE_H).theme(T)).active = shown != v;
            px -= 2;
        }
    }

    void show(View v) {
        shown = v;
        choosing = sure = false;
        screen.rebuild();
    }

    void init() {
        switches();
        if (shown == View.UPGRADE && (squad() == null || squad().troop().isEmpty())) shown = View.ARMY;
        if (shown == View.CALL_UP) callUp.init();
        else if (shown == View.UPGRADE) upgrade.init();
        else army();
    }

    private void army() {
        boolean cmd = TotemScreen.tabs.command();
        List<TownCrewsPayload.Friend> friends = companions();
        leaderScroll = Math.max(0, Math.min(leaderScroll, friends.size() - LEADERS));
        for (int i = 0; i < Math.min(LEADERS, friends.size()); i++) {
            UUID who = friends.get(i + leaderScroll).id();
            if (led(who).isPresent()) screen.add(new FocusCard(companion(i), Component.literal(name(who)), () -> {
                led(who).ifPresent(TownArmyPage::pick);
                choosing = sure = false;
                screen.rebuild();
            }));
        }
        scroll = Math.max(0, Math.min(scroll, cards() - ROWS));
        for (int i = 0; i < Math.min(ROWS, cards()); i++) {
            int at = i + scroll;
            if (at < view.squads().size()) {
                Squad s = view.squads().get(at);
                screen.add(new FocusCard(card(i), Component.literal(title(s)), () -> {
                    pick(s);
                    choosing = sure = false;
                    screen.rebuild();
                }));
            } else if (cmd) {
                String plot = view.empty().get(at - view.squads().size());
                Tidepool.Rect c = card(i);
                screen.add(TidepoolButton.of(Component.translatable("primordia.ui.army.raise"), b -> act("raise", "", plot), c.right() - 53, c.y() + 2, 50, 14).theme(T));
            }
        }
        Squad s = squad();
        if (s == null) return;
        Tidepool.Rect p = panel();
        int half = (p.w() - 18) / 2, third = 44, by = p.bottom() - 20;
        if (choosing && cmd) {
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
        var up = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.army.upgrade"), b -> show(View.UPGRADE), p.right() - 7 - half, cmd ? by - 17 : by, half, 15).theme(T).primary(ready(s)));
        up.active = !s.troop().isEmpty() && s.out() == 0;
        if (!cmd) return;
        var fill = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.army.fill"), b -> act("fill", s.id().toString(), ""), p.x() + 7, by - 17, half, 15).theme(T));
        fill.active = s.out() == 0 && s.size() < size() && view.serving() < view.most();
        fill.setTooltip(Tooltip.create(Component.translatable("primordia.ui.army.fill.tip")));
        var change = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.leader"), b -> choose(true), p.x() + 7, by, third, 15).theme(T));
        change.active = s.leader().isPresent() || !candidates().isEmpty();
        change.setTooltip(Tooltip.create(Component.translatable(change.active ? "primordia.ui.crews.choose" : "primordia.ui.army.no_friends")));
        boolean out = s.out() != 0;
        var march = screen.add(TidepoolButton.of(Component.translatable(out ? "primordia.ui.army.go_home" : "primordia.ui.army.march"), b -> act(out ? "home" : "march", s.id().toString(), ""), p.right() - 7 - third, by, third, 15).theme(T));
        march.active = out ? s.out() != 3 : s.size() > s.hurt();
        march.setTooltip(Tooltip.create(Component.translatable(out ? "primordia.ui.army.go_home.tip" : "primordia.ui.army.march.tip")));
        var down = screen.add(TidepoolButton.of(Component.translatable(sure ? "primordia.ui.army.sure" : "primordia.ui.army.stand_down"), b -> {
            if (sure) act("stand_down", s.id().toString(), "");
            sure = !sure;
            screen.rebuild();
        }, p.x() + 7 + third + 3, by, p.w() - 14 - 2 * third - 6, 15).theme(T));
        down.active = !out;
        down.setTooltip(Tooltip.create(Component.translatable("primordia.ui.army.stand_down.tip")));
    }

    static int size() {
        return SquadTuning.now().size();
    }

    /** Whether nothing but money stops it from becoming something better. */
    static boolean ready(Squad s) {
        return s.next().stream().anyMatch(n -> n.stops().isEmpty());
    }

    void act(String what, String squad, String arg) {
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
        if (shown == View.CALL_UP) return callUp.scrolled(mx, by);
        if (shown == View.UPGRADE) return false;
        if (choosing && panel().contains(mx, my)) pickScroll += by;
        else if (my < y() + TROOPS && TownCrewsPage.view.friends().size() > LEADERS) leaderScroll += by;
        else if (my >= y() + TROOPS && mx < x() + LIST_W && cards() > ROWS) scroll += by;
        else return false;
        screen.rebuild();
        return true;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    void render(GuiGraphics g, Font font, int mx, int my) {
        if (shown == View.CALL_UP) callUp.render(g, font, mx, my);
        else if (shown == View.UPGRADE) upgrade.render(g, font, mx, my);
        else renderArmy(g, font, mx, my);
    }

    private void renderArmy(GuiGraphics g, Font font, int mx, int my) {
        int x = x(), y = y();
        String never = Tidepool.tr("army.companions.note");
        T.heading(g, font, Tidepool.tr("army.companions"), x, y, right() - x - 6 - font.width(never));
        Tidepool.right(g, font, never, right(), y + 1, T.muted(), false);
        List<TownCrewsPayload.Friend> friends = companions();
        if (friends.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("army.no_friends"), x, y + 14, right() - x, T.muted());
        for (int i = 0; i < Math.min(LEADERS, friends.size()); i++) drawCompanion(g, font, companion(i), friends.get(i + leaderScroll).id(), mx, my);
        if (friends.size() > LEADERS) Tidepool.right(g, font, Tidepool.tr("army.more", friends.size() - LEADERS), right(), y + TROOPS - 3, T.muted(), false);
        y += TROOPS;
        String count = Tidepool.tr("army.serving", view.serving(), view.most());
        T.heading(g, font, Tidepool.tr("army.troops"), x, y, LIST_W - 10 - font.width(count));
        Tidepool.right(g, font, count, x + LIST_W - 5, y + 1, T.muted(), false);
        for (int i = 0; i < Math.min(ROWS, cards()); i++) {
            int at = i + scroll;
            Tidepool.Rect c = card(i);
            if (at < view.squads().size()) drawSquad(g, font, c, view.squads().get(at), mx, my);
            else {
                T.card(g, c.x(), c.y(), c.w(), c.h());
                g.drawString(font, Tidepool.tr("army.empty"), c.x() + 8, c.y() + 5, T.cardMuted(), false);
            }
        }
        bar(g, x + LIST_W - 3, y + 11, ROWS, ROW, cards(), scroll);
        int fy = y + 13 + ROWS * ROW;
        if (cards() == 0) NestFrame.wrapped(g, font, Tidepool.tr("army.none"), x, y + 16, LIST_W - 10, T.muted());
        else g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.costs", view.wages(), view.food()), LIST_W - 6), x, fy, T.text(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.raid", view.guards(), view.militia()), LIST_W - 6), x, fy + 11, T.muted(), false);
        Squad s = squad();
        if (s == null) return;
        Tidepool.Rect p = panel();
        T.card(g, p.x(), p.y(), p.w(), p.h());
        String size = s.size() + "/" + size();
        T.heading(g, font, Tidepool.fitTitle(font, title(s), p.w() - 24 - font.width(size)), p.x() + 7, p.y() + 5, p.w() - 20 - font.width(size));
        Tidepool.right(g, font, size, p.right() - 7, p.y() + 6, T.cardMuted(), false);
        if (choosing && TotemScreen.tabs.command()) drawChoosing(g, font, s, mx, my);
        else drawPanel(g, font, p, s);
    }

    /** The mark beside a list of more than fits. */
    static void bar(GuiGraphics g, int x, int y, int rows, int row, int all, int scroll) {
        if (all <= rows) return;
        int h = rows * row - 2, th = h * rows / all, ty = y + (h - th) * scroll / (all - rows);
        g.fill(x, y, x + 3, y + h, 0xFFBFAE88);
        g.fill(x, ty, x + 3, ty + th, 0xFF7A5A22);
    }

    /** One companion: its face, how good a leader of guards it is, and what it does. */
    private void drawCompanion(GuiGraphics g, Font font, Tidepool.Rect c, UUID who, int mx, int my) {
        Optional<Squad> leads = led(who);
        if (leads.isPresent() && (leads.get() == squad() || c.contains(mx, my))) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        TownCrewsPage.face(g, who, c.x() + 3, c.y() + 3, 20, 15);
        g.drawString(font, Tidepool.fit(font, name(who), c.w() - 30), c.x() + 26, c.y() + 3, T.cardHead(), false);
        WorkPips.draw(g, TownCrewsPage.pips(Roles.GUARD, skill(who)), c.x() + 26, c.y() + 13, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        String job = TotemScreen.tabs.workers().stream().filter(w -> w.id().equals(who)).map(Worker::job).findFirst().orElse(Roles.IDLE);
        boolean free = leads.isEmpty() && job.equals(Roles.IDLE);
        String does = leads.isPresent() ? Tidepool.tr("army.leads_these", kind(leads.get())) : free ? Tidepool.tr("army.free") : TotemScreen.jobName(job);
        g.drawString(font, Tidepool.fit(font, does, c.w() - 8), c.x() + 4, c.y() + 20, free ? GOOD : leads.isPresent() ? T.cardText() : T.cardMuted(), false);
    }

    private void drawSquad(GuiGraphics g, Font font, Tidepool.Rect c, Squad s, int mx, int my) {
        if (s == squad() || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        face(g, s, c.x() + 3, c.y() + 2, 20, 14);
        int size = c.right() - 6, state = size - 26, tier = c.x() + 122;
        g.drawString(font, Tidepool.fit(font, title(s), tier - c.x() - 32), c.x() + 28, c.y() + 5, T.cardHead(), false);
        g.drawString(font, roman(s.rank() + 1), tier, c.y() + 5, T.cardText(), false);
        String says = s.out() != 0 ? Tidepool.tr("army.out." + s.out()) : s.unpaid() > 0 ? Tidepool.tr("army.unpaid") : ready(s) ? Tidepool.tr("army.ready") : s.hurt() > 0 ? Tidepool.tr("army.hurt", s.hurt()) : "";
        Tidepool.right(g, font, says, state, c.y() + 5, s.out() != 0 || ready(s) && s.unpaid() == 0 ? GOOD : BAD, false);
        Tidepool.right(g, font, s.size() + "/" + size(), size, c.y() + 5, T.cardText(), false);
    }

    private void drawPanel(GuiGraphics g, Font font, Tidepool.Rect p, Squad s) {
        int x = p.x() + 7, w = p.w() - 14, y = p.y();
        face(g, s, x, y + 18, 36, 26);
        String sort = Troop.byId(s.troop()).map(t -> Tidepool.tr("army.group." + t.role().group().name().toLowerCase(Locale.ROOT))).orElse("");
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.tier." + (s.rank() + 1)) + (sort.isEmpty() ? "" : " \u00b7 " + sort), w - 41), x + 41, y + 18, T.cardText(), false);
        g.drawString(font, Tidepool.fit(font, s.leader().map(l -> Tidepool.tr("army.leads", name(l))).orElseGet(() -> Tidepool.tr("crews.no_leader")), w - 41), x + 41, y + 27, T.cardMuted(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("army.wage", s.wage()), w - 41), x + 41, y + 36, T.cardMuted(), false);
        int ly = y + 47;
        if (s.unpaid() > 0) ly += lines(font, g, Tidepool.tr("army.unpaid_left", Math.max(1, SquadTuning.now().unpaidDays() - s.unpaid())), x, ly, w, BAD);
        else if (s.hurt() > 0) ly += lines(font, g, Tidepool.tr(s.back() == 1 ? "army.hurt_back_one" : "army.hurt_back", s.hurt(), s.back()), x, ly, w, BAD);
        if (ly < y + 58) lines(font, g, s.size() == 0 ? Tidepool.tr("army.next.empty") : ready(s) ? Tidepool.tr("army.next.ready") : next(s), x, ly, w, ready(s) ? GOOD : T.cardText());
    }

    private static int lines(Font font, GuiGraphics g, String s, int x, int y, int w, int colour) {
        NestFrame.wrapped(g, font, s, x, y, w, colour);
        return font.split(Component.literal(s), w).size() * 10 + 1;
    }

    /** What the squad has to learn before it can be upgraded. */
    private static String next(Squad s) {
        if (s.next().isEmpty()) return Tidepool.tr("army.next.none");
        return Tidepool.tr("army.next.xp", Tidepool.number(s.xp()), Tidepool.number(s.need()));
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

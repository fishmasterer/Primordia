package dev.primordia.neoforge.client;

import dev.primordia.core.civ.crew.CrewGoals;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.crew.Specialty;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Role;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import dev.primordia.neoforge.network.TownCrewsPayload;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A town's Jobs page (town people design, Dec 2026, picture 3): a row for each crew with its leader, its share of the
 * town in blocks, how many that comes to and what they are doing; beside it the picked crew, its leader and the way to
 * change them. {@link TotemScreen} shows it in place of the tribe's Jobs tab, and it sends that screen's actions.
 */
final class TownCrewsPage {
    /** The town's crews, sent just before the screen opens. */
    static TownCrewsPayload view = TownCrewsPayload.NONE;

    private static final Theme T = Theme.CIV;
    private static final int LIST_W = 222, ROW = 17, ROWS = 9, PANEL_H = 161;
    private static final int LEADER_X = 80, SHARE_X = 104, BLOCK = 8, COUNT_X = 152, LIVE_X = 158;
    private static final int BAD = 0xFFB0362B, GOOD = 0xFF3E7A34;
    /** The candidates for leader shown at once. */
    private static final int PICKS = 6;

    /** The picked crew, kept while the game runs; whether its next leader is being chosen, and how far that list is scrolled. */
    private static String picked = Roles.GATHERER;
    private static boolean choosing;
    /** Whether the panel shows the picked crew's goal and speciality. */
    private static boolean goals;
    private int scroll, pickScroll;

    private final TotemScreen screen;

    TownCrewsPage(TotemScreen screen) {
        this.screen = screen;
    }

    /** Whether this Totem is a town's, with crews to show. */
    static boolean shown() {
        return view.town();
    }

    // ---- what it shows -----------------------------------------------------------------------------------------------

    private List<Role> roles() {
        return TotemScreen.tabs.roles();
    }

    private Role role() {
        for (Role r : roles()) if (r.role().equals(picked)) return r;
        return roles().isEmpty() ? null : roles().get(0);
    }

    private static Optional<TownCrewsPayload.Crew> crew(String job) {
        return view.crews().stream().filter(c -> c.job().equals(job)).findFirst();
    }

    private static Optional<UUID> leader(String job) {
        return crew(job).flatMap(TownCrewsPayload.Crew::leader);
    }

    private static Optional<TownCrewsPayload.Friend> friend(UUID id) {
        return view.friends().stream().filter(f -> f.id().equals(id)).findFirst();
    }

    private static String name(UUID id) {
        return TotemScreen.tabs.workers().stream().filter(w -> w.id().equals(id)).map(Worker::name).findFirst().orElse("?");
    }

    private float skill(UUID id, String job) {
        for (Worker w : TotemScreen.tabs.workers()) if (w.id().equals(id)) return screen.skillOf(w, job);
        return 1;
    }

    /** One to three pips for a skill, by the job's own marks where it has them. */
    static int pips(String job, float skill) {
        if (NestRoles.ALL.contains(job)) return Math.min(NestRoles.MAX_PIPS, NestRoles.pips(job, skill));
        return skill >= 1.25f ? 3 : skill >= 1 ? 2 : 1;
    }

    /** Who could lead the picked crew, the best at its work first. */
    private List<TownCrewsPayload.Friend> candidates() {
        List<TownCrewsPayload.Friend> out = new ArrayList<>(view.friends().stream().filter(f -> f.can().contains(picked)).toList());
        out.sort(Comparator.comparingDouble(f -> -skill(f.id(), picked)));
        return out;
    }

    private static long idle() {
        return TotemScreen.tabs.workers().stream().filter(w -> w.here() && w.job().equals(Roles.IDLE)).count();
    }

    // ---- layout ------------------------------------------------------------------------------------------------------

    private int x() {
        return screen.frame().x() + 12;
    }

    private int y() {
        return screen.frame().y() + TownTabs.TOP_FLAT;
    }

    private Tidepool.Rect row(int i) {
        return new Tidepool.Rect(x(), y() + 9 + i * ROW, LIST_W - 5, ROW - 1);
    }

    private Tidepool.Rect panel() {
        int px = x() + LIST_W + 6;
        return new Tidepool.Rect(px, y(), screen.frame().right() - 12 - px, PANEL_H);
    }

    private Tidepool.Rect block(int row, int i) {
        return new Tidepool.Rect(x() + SHARE_X + i * BLOCK, row(row).y() + 4, BLOCK, 8);
    }

    private Tidepool.Rect pick(int i) {
        Tidepool.Rect p = panel();
        return new Tidepool.Rect(p.x() + 6, p.y() + 21 + i * 18, p.w() - 12, 17);
    }

    private int clampScroll() {
        return scroll = Math.max(0, Math.min(scroll, roles().size() - ROWS));
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    void init(Font font) {
        boolean cmd = TotemScreen.tabs.command();
        Role sel = role();
        if (sel == null) return;
        picked = sel.role();
        // The rows, and in each the leader's place and the blocks: reachable from the keyboard like any button.
        clampScroll();
        for (int i = 0; i < Math.min(ROWS, roles().size()); i++) {
            Role r = roles().get(i + scroll);
            Tidepool.Rect row = row(i);
            if (cmd && r.unlocked()) for (int k = 0; k < CrewShares.MAX; k++) {
                final int at = k + 1;
                screen.add(new FocusCard(block(i, k), Component.translatable("primordia.ui.crews.share_of", at, CrewShares.MAX), () -> share(r.role(), at)));
            }
            if (cmd && r.unlocked()) screen.add(new FocusCard(new Tidepool.Rect(row.x() + LEADER_X - 4, row.y(), 22, row.h()),
                    Component.translatable("primordia.ui.crews.choose"), () -> pick(r.role(), true)));
            screen.add(new FocusCard(row, Component.translatable("primordia.ui.jobs.plural." + r.role()), () -> pick(r.role(), false)));
        }
        Tidepool.Rect p = panel();
        if (cmd && sel.unlocked()) {
            if (choosing) choosingWidgets(p);
            else if (goals && !aim(sel.role()).state().isEmpty()) goalWidgets(p);
            else panelWidgets(p, sel);
        }
        Tidepool.Rect f = screen.frame();
        int fy = f.bottom() - 22;
        if (!cmd) return;
        boolean auto = TotemScreen.tabs.auto();
        screen.add(TidepoolButton.of(Component.translatable(auto ? "primordia.ui.jobs.auto_on" : "primordia.ui.jobs.auto_off"),
                b -> screen.send(TotemActionPayload.AUTO, auto ? "off" : "on"), x(), fy, 50, 14).theme(T))
                .setTooltip(Tooltip.create(Component.translatable("primordia.ui.crews.auto_tip")));
        screen.kinTraining(x() + 54, fy, 150, 14);
        long idle = idle();
        if (idle > 0) {
            Component label = Component.translatable("primordia.ui.crews.put_to_work", idle);
            int w = font.width(label) + 14;
            screen.add(TidepoolButton.of(label, b -> screen.send(TotemActionPayload.PUT_TO_WORK, ""), f.right() - 12 - w, fy - 1, w, 16).theme(T).primary());
        }
    }

    private void panelWidgets(Tidepool.Rect p, Role sel) {
        String job = sel.role();
        boolean led = leader(job).isPresent();
        int third = (p.w() - 14 - 6) / 3;
        var change = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.leader"),
                b -> pick(job, true), p.x() + 7, p.y() + 82, third, 15).theme(T));
        change.setTooltip(Tooltip.create(Component.translatable(led ? "primordia.ui.crews.change" : "primordia.ui.crews.choose")));
        boolean ready = mayPick(aim(job), job);
        var goal = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.goal"), b -> showGoals(true), p.x() + 10 + third, p.y() + 82, third, 15).theme(T));
        if (ready) goal.primary();
        goal.active = !aim(job).state().isEmpty();
        goal.setTooltip(Tooltip.create(Component.translatable(ready ? "primordia.ui.crews.goal_ready" : "primordia.ui.crews.goal_tip")));
        screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.call"), b -> {
                    screen.send(TotemActionPayload.CALL, job);
                    screen.onClose(); // to watch them come
                }, p.right() - 7 - third, p.y() + 82, third, 15).theme(T))
                .active = sel.count() > 0;
        change.active = led || !candidates().isEmpty();
        if (!change.active) change.setTooltip(Tooltip.create(Component.translatable("primordia.ui.crews.no_friends")));
        // A number of the player's own, held whatever the share says.
        int by = p.y() + 126, right = p.right() - 7;
        screen.add(TidepoolButton.of(Component.literal("+"), b -> screen.send(TotemActionPayload.ROLE, job + ":" + (sel.target() + 1)), right - 14, by, 14, 12).theme(T));
        screen.add(TidepoolButton.of(Component.literal("-"), b -> screen.send(TotemActionPayload.ROLE, job + ":" + (sel.target() - 1)), right - 30, by, 14, 12).theme(T))
                .active = sel.target() > 0;
        if (sel.locked() && TotemScreen.tabs.auto())
            screen.add(TidepoolButton.of(Component.literal("\u26BF"), b -> screen.send(TotemActionPayload.UNLOCK_JOB, job), right - 45, by, 13, 12).theme(T))
                    .setTooltip(Tooltip.create(Component.translatable("primordia.ui.crews.let_go")));
        screen.mastery(sel, p.x() + 7, p.y() + 142, p.w() - 14, 14);
    }

    private static TownCrewsPayload.Aim aim(String job) {
        return crew(job).map(TownCrewsPayload.Crew::aim).orElse(new TownCrewsPayload.Aim("", 0, "", 0, 0, ""));
    }

    /** Whether the crew has met its goals and not picked its speciality yet. */
    private static boolean mayPick(TownCrewsPayload.Aim a, String job) {
        return a.goals() >= CrewGoals.FULL && a.specialty().isEmpty() && !Specialty.of(job).isEmpty();
    }

    private void showGoals(boolean on) {
        goals = on;
        screen.rebuild();
    }

    private void goalWidgets(Tidepool.Rect p) {
        var a = aim(picked);
        int w = p.w() - 14;
        if (a.state().equals("open")) screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.goal_set"),
                b -> screen.send(TotemActionPayload.GOAL, picked), p.x() + 7, p.y() + 60, w, 15).theme(T).primary());
        if (a.specialty().isEmpty()) {
            List<Specialty> two = Specialty.of(picked);
            int half = (w - 4) / 2;
            for (int i = 0; i < two.size(); i++) {
                Specialty s = two.get(i);
                var b = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.special." + s.id()),
                        k -> screen.send(TotemActionPayload.SPECIALTY, s.id()), p.x() + 7 + i * (half + 4), p.y() + 118, half, 15).theme(T));
                b.active = mayPick(a, picked);
                b.setTooltip(Tooltip.create(Component.translatable("primordia.ui.crews.special_does." + s.id())));
            }
        }
        screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> showGoals(false), p.x() + 7, p.y() + 141, w, 15).theme(T));
    }

    /** What a goal is: "120 food" or "the Market". */
    private static String goal(TownCrewsPayload.Aim a, String job) {
        return a.building().isEmpty() ? Tidepool.tr("crews.goal_of." + job, a.target()) : Tidepool.tr("crews.goal_of.builder", a.building());
    }

    private void drawGoals(GuiGraphics g, Font font, Tidepool.Rect p, String job) {
        var a = aim(job);
        int x = p.x() + 7, w = p.w() - 14;
        String line = Tidepool.tr("crews.goal_state." + a.state(), goal(a, job), a.got());
        if (a.state().equals("set") && a.target() == 0) line = Tidepool.tr("crews.goal_state.raising", a.building());
        NestFrame.wrapped(g, font, line, x, p.y() + 25, w, a.state().equals("met") ? GOOD : T.cardText());
        g.fill(x, p.y() + 81, x + w, p.y() + 82, T.rule());
        if (Specialty.of(job).isEmpty()) {
            NestFrame.wrapped(g, font, Tidepool.tr("crews.special_none"), x, p.y() + 87, w, T.cardMuted());
            return;
        }
        if (!a.specialty().isEmpty()) {
            T.heading(g, font, Tidepool.tr("crews.special." + a.specialty()), x, p.y() + 87, w);
            NestFrame.wrapped(g, font, Tidepool.tr("crews.special_does." + a.specialty()), x, p.y() + 101, w, T.cardText());
            return;
        }
        NestFrame.wrapped(g, font, mayPick(a, job) ? Tidepool.tr("crews.special_pick") : Tidepool.tr("crews.special_count", a.goals(), CrewGoals.FULL),
                x, p.y() + 87, w, mayPick(a, job) ? GOOD : T.cardMuted());
    }

    private void choosingWidgets(Tidepool.Rect p) {
        List<TownCrewsPayload.Friend> can = candidates();
        pickScroll = Math.max(0, Math.min(pickScroll, can.size() - PICKS));
        for (int i = 0; i < Math.min(PICKS, can.size()); i++) {
            UUID id = can.get(i + pickScroll).id();
            screen.add(new FocusCard(pick(i), Component.literal(name(id)), () -> lead(id.toString())));
        }
        int half = (p.w() - 18) / 2;
        screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> pick(picked, false), p.x() + 7, p.y() + 141, half, 15).theme(T));
        screen.add(TidepoolButton.of(Component.translatable("primordia.ui.crews.nobody"), b -> lead(""), p.right() - 7 - half, p.y() + 141, half, 15).theme(T))
                .active = leader(picked).isPresent();
    }

    private void pick(String job, boolean choose) {
        picked = job;
        choosing = choose;
        goals &= !choose;
        pickScroll = 0;
        screen.rebuild();
    }

    /** Clicking the last lit block puts it out, so a crew can go down to nobody. */
    private void share(String job, int blocks) {
        picked = job;
        int now = crew(job).map(TownCrewsPayload.Crew::share).orElse(0);
        screen.send(TotemActionPayload.SHARE, job + ":" + (blocks == now ? blocks - 1 : blocks));
    }

    private void lead(String who) {
        choosing = false;
        screen.send(TotemActionPayload.LEAD, CrewShares.group(picked) + "|" + who);
        screen.rebuild();
    }

    boolean scrolled(double mx, double my, double dy) {
        int by = (int) -Math.signum(dy);
        if (choosing && panel().contains(mx, my)) pickScroll += by;
        else if (mx < x() + LIST_W && roles().size() > ROWS) scroll += by;
        else return false;
        screen.rebuild();
        return true;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    void render(GuiGraphics g, Font font, int mx, int my) {
        int x = x(), y = y();
        var n = TotemScreen.tabs.needs();
        if (!n.pulling().isEmpty())
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("jobs.pulling." + n.pulling(), n.hands()), LIST_W - 6), x, y - 1, BAD, false);
        else {
            Tidepool.centred(g, font, Tidepool.tr("crews.leader"), x + LEADER_X + 2, y - 1, T.muted(), false);
            g.drawString(font, Tidepool.tr("crews.share"), x + SHARE_X, y - 1, T.muted(), false);
            Tidepool.right(g, font, Tidepool.tr("crews.now"), x + COUNT_X, y - 1, T.muted(), false);
        }
        for (int i = 0; i < Math.min(ROWS, roles().size()); i++) drawRow(g, font, i, roles().get(i + scroll), mx, my);
        if (roles().size() > ROWS) { // where in the list this is
            int bx = x + LIST_W - 3, by = y + 9, bh = ROWS * ROW - 1, th = bh * ROWS / roles().size();
            g.fill(bx, by, bx + 3, by + bh, 0xFFBFAE88);
            int ty = by + (bh - th) * scroll / (roles().size() - ROWS);
            g.fill(bx, ty, bx + 3, ty + th, 0xFF7A5A22);
        }
        Role sel = role();
        Tidepool.Rect p = panel();
        T.card(g, p.x(), p.y(), p.w(), p.h());
        if (sel == null) return;
        NestFrame.medal(g, sel.role(), p.x() + 5, p.y() + 4, !sel.unlocked());
        String count = String.valueOf(sel.count());
        String title = Tidepool.tr("jobs.plural." + sel.role()) + (sel.mastery() > 0 ? " " + "\u2605".repeat(sel.mastery()) : "");
        T.heading(g, font, title, p.x() + 23, p.y() + 8, p.w() - 34 - font.width(count));
        Tidepool.right(g, font, count, p.right() - 7, p.y() + 9, T.cardMuted(), false);
        if (!sel.unlocked()) {
            NestFrame.wrapped(g, font, TotemScreen.does(sel.role()), p.x() + 7, p.y() + 26, p.w() - 14, T.cardText());
            NestFrame.wrapped(g, font, sel.hint(), p.x() + 7, p.y() + 70, p.w() - 14, BAD);
        } else if (choosing) drawChoosing(g, font, mx, my);
        else if (goals && !aim(sel.role()).state().isEmpty()) drawGoals(g, font, p, sel.role());
        else drawPanel(g, font, p, sel);
        if (!TotemScreen.tabs.command()) g.drawString(font, Tidepool.tr("tribe.no_command"), x, screen.frame().bottom() - 18, T.muted(), false);
    }

    private void drawRow(GuiGraphics g, Font font, int i, Role r, int mx, int my) {
        Tidepool.Rect c = row(i);
        boolean on = r.role().equals(picked);
        if (on || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        NestFrame.medal(g, r.role(), c.x() + 3, c.y(), !r.unlocked());
        int ty = c.y() + 4;
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("jobs.plural." + r.role()), LEADER_X - 24), c.x() + 21, ty, r.unlocked() ? T.cardText() : T.cardMuted(), false);
        if (!r.unlocked()) {
            g.drawString(font, Tidepool.fit(font, r.hint(), c.w() - LEADER_X - 6), c.x() + LEADER_X, ty, T.cardMuted(), false);
            return;
        }
        var lead = leader(r.role());
        if (lead.isPresent()) face(g, lead.get(), c.x() + LEADER_X, c.y() + 1, 16, 14);
        else if (TotemScreen.tabs.command()) {
            NestFrame.dashed(g, c.x() + LEADER_X, c.y() + 2, 16, 12, 0xFF9C8A66);
            Tidepool.centred(g, font, "+", c.x() + LEADER_X + 8, ty, T.cardMuted(), false);
        }
        int share = crew(r.role()).map(TownCrewsPayload.Crew::share).orElse(0);
        boolean held = r.locked() || !TotemScreen.tabs.auto(); // the blocks don't count while the player holds a number
        for (int k = 0; k < CrewShares.MAX; k++) {
            Tidepool.Rect b = block(i, k);
            g.fill(b.x(), b.y() + 1, b.x() + 7, b.y() + 7, b.contains(mx, my) && TotemScreen.tabs.command() ? 0xFF2D4A7A : 0xFF7A5A22);
            g.fill(b.x() + 1, b.y() + 2, b.x() + 6, b.y() + 6, k >= share ? 0xFFE4D8B8 : held ? 0xFFB7AA8B : 0xFFC9A227);
        }
        Tidepool.right(g, font, String.valueOf(r.count()), c.x() + COUNT_X, ty, T.cardText(), false);
        Live live = live(r);
        g.drawString(font, Tidepool.fit(font, live.text(), c.w() - LIVE_X - 3), c.x() + LIVE_X, ty, live.bad() ? BAD : T.cardMuted(), false);
    }

    /** A row's few words on how the crew is doing. */
    private record Live(String text, boolean bad) {}

    private Live live(Role r) {
        long waiting = screen.workersIn(r.role()).stream().filter(w -> w.here() && !w.reason().isEmpty()).count();
        if (r.count() > 0 && waiting * 2 > r.count()) return new Live(Tidepool.tr("crews.waiting", waiting), true);
        var a = aim(r.role());
        if (a.state().equals("set")) return new Live(a.target() > 0 ? Tidepool.tr("crews.goal_live", a.got(), a.target()) : Tidepool.tr("crews.goal"), false);
        if (r.today() > 0) return new Live(TotemScreen.today(r).replace(Tidepool.tr("crews.today_word"), "").strip(), false);
        if (r.count() == 0) return new Live(Tidepool.tr("crews.nobody_at_it"), false);
        return new Live(TotemScreen.does(r.role()).isEmpty() ? "" : busiest(r.role()), false);
    }

    /** What most of a crew is doing now: "Hauling". */
    private String busiest(String job) {
        return screen.workersIn(job).stream().filter(w -> !w.task().isEmpty())
                .collect(java.util.stream.Collectors.groupingBy(Worker::task, java.util.stream.Collectors.counting())).entrySet().stream()
                .max(java.util.Map.Entry.comparingByValue()).map(e -> Tidepool.tr("jobs.task." + e.getKey())).orElse("");
    }

    private void drawPanel(GuiGraphics g, Font font, Tidepool.Rect p, Role sel) {
        String job = sel.role();
        int x = p.x() + 7, w = p.w() - 14;
        var lead = leader(job);
        String line;
        if (lead.isPresent()) {
            face(g, lead.get(), x, p.y() + 23, 40, 34);
            g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, name(lead.get()), w - 46)), x + 46, p.y() + 26, T.cardHead(), false);
            g.drawString(font, Tidepool.tr("crews.leads"), x + 46, p.y() + 37, T.cardMuted(), false);
            WorkPips.draw(g, pips(job, skill(lead.get(), job)), x + 46, p.y() + 48, WorkPips.CARD_ON, WorkPips.CARD_OFF);
            int bonus = crew(job).map(TownCrewsPayload.Crew::bonus).orElse(0);
            line = bonus > 0 ? Tidepool.tr("crews.bonus", bonus) : Tidepool.tr("crews.leader_away");
            if (bonus > 0 && crew(job).filter(TownCrewsPayload.Crew::better).isPresent()) line = Tidepool.tr("crews.bonus_goal", bonus);
        } else {
            NestFrame.dashed(g, x, p.y() + 23, 40, 34, 0xFF9C8A66);
            Tidepool.centred(g, font, "+", x + 20, p.y() + 36, T.cardMuted(), false);
            NestFrame.wrapped(g, font, Tidepool.tr("crews.no_leader"), x + 46, p.y() + 31, w - 46, T.cardMuted());
            line = Tidepool.tr("crews.why_leader");
        }
        NestFrame.wrapped(g, font, line, x, p.y() + 61, w, T.cardText());
        g.fill(x, p.y() + 101, x + w, p.y() + 102, T.rule());
        List<Worker> in = screen.workersIn(job);
        long waiting = in.stream().filter(k -> k.here() && !k.reason().isEmpty()).count();
        String doing = busiest(job);
        long busy = in.stream().filter(k -> k.here() && k.reason().isEmpty() && !k.task().isEmpty()).count();
        g.drawString(font, Tidepool.fit(font, in.isEmpty() ? Tidepool.tr("jobs.nobody") : busy == 0 ? TotemScreen.today(sel)
                : Tidepool.tr("crews.doing", busy, doing.toLowerCase(java.util.Locale.ROOT)), w), x, p.y() + 105, busy == 0 ? T.cardMuted() : GOOD, false);
        if (waiting > 0) {
            String why = in.stream().filter(k -> !k.reason().isEmpty()).collect(java.util.stream.Collectors.groupingBy(Worker::reason, java.util.stream.Collectors.counting()))
                    .entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(e -> TotemScreen.reasonText(e.getKey())).orElse("");
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("jobs.live_waiting", waiting, why), w), x, p.y() + 115, BAD, false);
        }
        boolean auto = TotemScreen.tabs.auto();
        g.drawString(font, Tidepool.fit(font, auto && !sel.locked() ? Tidepool.tr("crews.by_share", sel.target()) : Tidepool.tr("crews.held", sel.target()), w - 48),
                x, p.y() + 128, T.cardText(), false);
    }

    private void drawChoosing(GuiGraphics g, Font font, int mx, int my) {
        List<TownCrewsPayload.Friend> can = candidates();
        for (int i = 0; i < Math.min(PICKS, can.size()); i++) {
            UUID id = can.get(i + pickScroll).id();
            Tidepool.Rect c = pick(i);
            if (leader(picked).filter(id::equals).isPresent() || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
            else T.card(g, c.x(), c.y(), c.w(), c.h());
            face(g, id, c.x() + 2, c.y() + 1, 17, 15);
            g.drawString(font, Tidepool.fit(font, name(id), c.w() - 44), c.x() + 23, c.y() + 5, T.cardText(), false);
            WorkPips.draw(g, pips(picked, skill(id, picked)), c.right() - 20, c.y() + 6, WorkPips.CARD_ON, WorkPips.CARD_OFF);
        }
        if (can.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("crews.no_friends"), panel().x() + 7, panel().y() + 26, panel().w() - 14, T.cardMuted());
    }

    /** A friend's portrait in a small sunken frame. */
    static void face(GuiGraphics g, UUID id, int x, int y, int w, int h) {
        NestFrame.portraitWell(g, x, y, w, h);
        portrait(g, id, x, y, w, h);
    }

    /** The same with no frame, for a card that is one already. */
    static void portrait(GuiGraphics g, UUID id, int x, int y, int w, int h) {
        friend(id).flatMap(TownCrewsPayload.Friend::genome).ifPresent(b -> CreaturePortrait.draw(g, b, x + 1, y + 1, x + w - 1, y + h - 1,
                CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, b.name().hashCode(), false, true)));
    }
}

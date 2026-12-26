package dev.primordia.neoforge.client;

import dev.primordia.core.civ.family.Step;
import dev.primordia.core.civ.family.Trade;
import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TownCrewsPayload;
import dev.primordia.neoforge.network.TownCrewsPayload.Family;
import dev.primordia.neoforge.network.TownCrewsPayload.Home;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a town's Citizens page opens over itself: the families, each with its step and its wants, and the two that wait at
 * the gate (docs/town-families.md). {@link TownPeoplePage} says when each shows.
 */
final class TownFamilyPage {
    private static final Theme T = Theme.CIV;
    private static final int GOOD = 0xFF3E7A34, BAD = 0xFFB0362B, GOLD = 0xFFC9971F, EDGE = 0xFF7A5A22;
    private static final int LIST_W = 162, ROW = 24, ROWS = 6, FACES = 6;

    enum View { NONE, FAMILY, GATE }

    /** Which one shows, and the House picked. Kept while the page is open. */
    View view = View.NONE;
    private String plot = "";
    /** Whether the family is being moved: the list shows the Houses it can swap with. */
    private boolean moving;
    private int scroll;

    /** The gate as last sent, and when, to count down from. */
    private Optional<TownCrewsPayload.Gate> seen = Optional.empty();
    private long seenAt;

    private final TotemScreen screen;

    TownFamilyPage(TotemScreen screen) {
        this.screen = screen;
    }

    static Optional<TownCrewsPayload.Gate> gate() {
        return TownCrewsPage.view.gate().filter(g -> g.families().size() == 2);
    }

    void openGate() {
        view = View.GATE;
        screen.rebuild();
    }

    void openFamily(String at) {
        view = View.FAMILY;
        plot = at;
        moving = false;
        scroll = Math.max(0, families().stream().map(Home::plot).toList().indexOf(at) - ROWS + 1);
        screen.rebuild();
    }

    private void close() {
        view = View.NONE;
        screen.rebuild();
    }

    /** Whether one of the two shows now. A gate nobody waits at any more, or a family that is gone, closes. */
    boolean shown() {
        if (view == View.GATE && gate().isEmpty() || view == View.FAMILY && picked().isEmpty()) view = View.NONE;
        return view != View.NONE;
    }

    // ---- what it shows -----------------------------------------------------------------------------------------------

    private static Step step(Family f) {
        for (Step s : Step.values()) if (s.id().equals(f.step())) return s;
        return Step.NEW;
    }

    /** How far a family is from its next step: wants to meet first, then days to wait. The Rooted ones come last. */
    private static int away(Home h) {
        Family f = h.family().orElseThrow();
        Step s = step(f), next = s.next();
        return s == next ? 1000 : Math.max(0, next.wants - f.met()) * 10 + next.days - f.days();
    }

    private static List<Home> families() {
        return TownCrewsPage.view.homes().stream().filter(h -> h.family().isPresent()).sorted(Comparator.comparingInt(TownFamilyPage::away)).toList();
    }

    private Optional<Home> picked() {
        return families().stream().filter(h -> h.plot().equals(plot)).findFirst();
    }

    private List<Home> listed() {
        if (!moving) return families();
        Home me = picked().orElseThrow();
        return TownCrewsPage.view.homes().stream().filter(h -> !h.plot().equals(plot) && h.places() >= me.living().size() && me.places() >= h.living().size()).toList();
    }

    /** What to do for a family next, or how it stands: "Garden nearby", "Rooted". */
    static String note(Family f) {
        Step s = step(f);
        if (s == Step.ROOTED) return Tidepool.tr("family.step.rooted");
        if (f.met() >= s.next().wants) return Tidepool.tr("family.soon", Tidepool.tr("family.step." + s.next().id()));
        return f.wants().stream().filter(w -> !w.met()).findFirst().map(w -> Tidepool.tr("family.want." + w.id())).orElse("");
    }

    static boolean rooted(Family f) {
        return step(f) == Step.ROOTED;
    }

    private static String help(Family f) {
        return Trade.byJob(f.trade()).map(t -> Tidepool.tr("family.help." + t.help.id())).orElse("");
    }

    private static Optional<TownCrewsPayload.Kind> kind(Family f) {
        return TownCrewsPage.view.kinds().stream().filter(k -> k.city().equals(f.city())).findFirst();
    }

    private static String from(Family f) {
        return f.city().isEmpty() ? "" : kind(f).map(k -> Tidepool.tr("family.from", k.name())).orElse("");
    }

    // ---- layout ------------------------------------------------------------------------------------------------------

    private int x() { return screen.frame().x() + 12; }

    private int y() { return screen.frame().y() + TownTabs.TOP_PAGED; }

    private int right() { return screen.frame().right() - 12; }

    private int bottom() { return screen.frame().bottom() - 9; }

    private Tidepool.Rect row(int i) {
        return new Tidepool.Rect(x(), y() + 14 + i * ROW, LIST_W, ROW - 2);
    }

    private Tidepool.Rect card() {
        return new Tidepool.Rect(x() + LIST_W + 12, y(), right() - x() - LIST_W - 12, bottom() - y());
    }

    private Tidepool.Rect waiting(int i) {
        int w = (right() - x() - 8) / 2, top = y() + 26;
        return new Tidepool.Rect(x() + i * (w + 8), top, w, bottom() - top);
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    void init(Font font) {
        if (view == View.GATE) gateWidgets();
        else familyWidgets();
    }

    private void gateWidgets() {
        TownCrewsPayload.Gate g = gate().orElseThrow();
        for (int i = 0; i < 2; i++) {
            var w = g.families().get(i);
            Tidepool.Rect c = waiting(i);
            var b = TidepoolButton.of(Component.translatable("primordia.ui.family.welcome"), x -> screen.send(TotemActionPayload.WELCOME, w.word() + "|" + w.nth()),
                    c.right() - 6 - 78, c.bottom() - 21, 78, 16).theme(T);
            if (suits() == i) b = b.primary();
            screen.add(b).active = TotemScreen.tabs.command() && g.picked() != i;
        }
        screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> close(), x(), y() + 12, 36, 13).theme(T));
    }

    /** The one that has more of its wants here: the one that comes if nobody picks. */
    private static int suits() {
        var two = gate().orElseThrow().families();
        return dev.primordia.core.civ.family.Family.better(two.get(0).family().met(), two.get(1).family().met());
    }

    private void familyWidgets() {
        List<Home> list = listed();
        scroll = Math.max(0, Math.min(scroll, list.size() - ROWS));
        for (int i = 0; i < Math.min(ROWS, list.size()); i++) {
            Home h = list.get(i + scroll);
            screen.add(new FocusCard(row(i), Component.literal(TownPeoplePage.title(h)), () -> {
                if (moving) {
                    screen.send(TotemActionPayload.HOME, "home:" + plot + "|" + h.plot());
                    plot = h.plot();
                    moving = false;
                } else plot = h.plot();
                screen.rebuild();
            }));
        }
        Tidepool.Rect c = card();
        boolean cmd = TotemScreen.tabs.command();
        int w = (c.w() - 12 - 9) / 4, by = c.bottom() - 21, bx = c.x() + 6;
        screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> {
            if (moving) moving(false);
            else close();
        }, bx, by, w, 16).theme(T));
        var move = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.family.move"), b -> moving(!moving), bx + w + 3, by, w, 16).theme(T));
        move.active = cmd && !moving;
        move.setTooltip(Tooltip.create(Component.translatable("primordia.ui.family.move_tip")));
        String who = "home:" + plot;
        var find = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.people.find"), b -> away(TotemActionPayload.FIND, who), bx + 2 * (w + 3), by, w, 16).theme(T));
        find.active = cmd;
        find.setTooltip(Tooltip.create(Component.translatable("primordia.ui.people.find_tip")));
        var call = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.people.call"), b -> away(TotemActionPayload.CALL, who), bx + 3 * (w + 3), by, w, 16).theme(T).primary());
        call.active = cmd;
        call.setTooltip(Tooltip.create(Component.translatable("primordia.ui.people.call_tip")));
    }

    private void moving(boolean on) {
        moving = on;
        scroll = 0;
        screen.rebuild();
    }

    private void away(int action, String who) {
        screen.send(action, who);
        screen.onClose();
    }

    void scrolled(double dy) {
        scroll += (int) -Math.signum(dy);
        screen.rebuild();
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    void render(GuiGraphics g, Font font, int mx, int my) {
        if (view == View.GATE) gate(g, font);
        else family(g, font, mx, my);
    }

    private void gate(GuiGraphics g, Font font) {
        TownCrewsPayload.Gate gate = gate().orElseThrow();
        if (seen.filter(s -> s == gate).isEmpty()) {
            seen = Optional.of(gate);
            seenAt = Util.getMillis();
        }
        int left = Math.max(0, gate.left() / 20 - (int) ((Util.getMillis() - seenAt) / 1000));
        String when = !gate.held().isEmpty() ? Tidepool.tr("family.held." + gate.held()) : gate.picked() >= 0 ? Tidepool.tr("family.coming")
                : Tidepool.tr("family.alone", left / 60 + ":" + String.format("%02d", left % 60));
        T.heading(g, font, Tidepool.tr("family.gate"), x(), y(), right() - x() - 6 - font.width(when));
        Tidepool.right(g, font, when, right(), y() + 1, gate.held().isEmpty() ? T.muted() : BAD, false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("family.who"), right() - x() - 42), x() + 42, y() + 15, T.text(), false);
        for (int i = 0; i < 2; i++) {
            var w = gate.families().get(i);
            Family f = w.family();
            Tidepool.Rect c = waiting(i);
            if (gate.picked() == i || gate.picked() < 0 && suits() == i) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
            else T.card(g, c.x(), c.y(), c.w(), c.h());
            NestFrame.medal(g, f.trade(), c.x() + 6, c.y() + 4, false);
            Component name = Tidepool.title(Tidepool.fitTitle(font, TownPeoplePage.family(w.word(), w.nth()), 100));
            g.drawString(font, name, c.x() + 24, c.y() + 8, T.cardHead(), false);
            int room = c.w() - 24 - 8 - font.width(name) - 6;
            Tidepool.right(g, font, Tidepool.fit(font, Tidepool.tr("jobs.plural." + f.trade()), room), c.right() - 8, c.y() + 9, T.cardMuted(), false);
            faces(g, f, gate.people(), c.x() + 7, c.y() + 24, List.of());
            int y = wants(g, font, f, c.x() + 8, c.y() + 52, c.w() - 16);
            String home = from(f);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("family.met", f.met(), f.wants().size()) + (home.isEmpty() ? "" : ", " + home), c.w() - 16), c.x() + 8, y + 2, f.met() > 0 ? GOOD : T.cardMuted(), false);
            NestFrame.wrapped(g, font, Tidepool.tr("family.gives", help(f)), c.x() + 8, y + 13, c.w() - 16, T.cardHead());
        }
    }

    private void family(GuiGraphics g, Font font, int mx, int my) {
        List<Home> list = listed();
        String n = Tidepool.tr("people.homes", list.size());
        T.heading(g, font, Tidepool.tr(moving ? "family.swap" : "people.families"), x(), y() + 1, LIST_W - 5 - font.width(n));
        Tidepool.right(g, font, n, x() + LIST_W, y() + 2, T.muted(), false);
        for (int i = 0; i < Math.min(ROWS, list.size()); i++) row(g, font, row(i), list.get(i + scroll), mx, my);
        if (list.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("family.no_swap"), x() + 2, y() + 18, LIST_W - 4, T.muted());
        if (list.size() > ROWS) TownPeoplePage.scrollbar(g, x() + LIST_W + 3, y() + 14, ROWS * ROW - 2, scroll, ROWS, list.size());

        Home h = picked().orElseThrow();
        Family f = h.family().orElseThrow();
        Step s = step(f), next = s.next();
        Tidepool.Rect c = card();
        T.card(g, c.x(), c.y(), c.w(), c.h());
        NestFrame.medal(g, f.trade(), c.x() + 6, c.y() + 4, false);
        String lives = Tidepool.tr("family.of", h.living().size(), h.places());
        T.heading(g, font, TownPeoplePage.title(h), c.x() + 24, c.y() + 8, c.w() - 24 - 14 - font.width(lives));
        Tidepool.right(g, font, lives, c.right() - 8, c.y() + 9, T.cardMuted(), false);
        int tx = c.x() + 7, w = (c.w() - 14 - 6) / 3;
        for (Step k : Step.values()) {
            boolean now = k == s;
            T.tab(g, tx + k.ordinal() * (w + 3), c.y() + 22, w, 13, now);
            Tidepool.centred(g, font, Tidepool.tr("family.step." + k.id()), tx + k.ordinal() * (w + 3) + w / 2, c.y() + 25, now ? T.text() : k.atLeast(s) ? T.muted() : GOOD, false);
        }
        faces(g, f, h.living().size(), tx, c.y() + 38, h.living());
        int y = wants(g, font, f, tx + 1, c.y() + 66, c.w() - 16);
        String how = s == next ? Tidepool.tr("family.done") : Tidepool.tr("family.next", Tidepool.tr("family.step." + next.id()), next.wants, f.days(), next.days);
        y = NestFrame.wrapped(g, font, how, tx + 1, y + 2, c.w() - 16, T.cardText());
        NestFrame.wrapped(g, font, s == Step.ROOTED ? Tidepool.tr(f.helps() ? "family.helps" : "family.enough", help(f)) : Tidepool.tr("family.gives", help(f)), tx + 1, y + 2, c.w() - 16, T.cardHead());
    }

    private void row(GuiGraphics g, Font font, Tidepool.Rect c, Home h, int mx, int my) {
        if (!moving && h.plot().equals(plot) || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        h.family().ifPresent(f -> NestFrame.medal(g, f.trade(), c.x() + 4, c.y() + 3, false));
        g.drawString(font, Tidepool.fit(font, TownPeoplePage.title(h), c.w() - 52), c.x() + 22, c.y() + 2, T.cardText(), false);
        String note = moving ? Tidepool.tr("people.lives", h.living().size(), h.places()) : h.family().map(TownFamilyPage::note).orElse("");
        boolean good = !moving && h.family().filter(f -> f.met() >= step(f).next().wants).isPresent();
        g.drawString(font, Tidepool.fit(font, note, c.w() - 52), c.x() + 22, c.y() + 11, good ? GOOD : T.cardMuted(), false);
        h.family().ifPresent(f -> {
            for (int i = 0; i < f.wants().size(); i++) box(g, c.right() - 26 + i * 7, c.y() + 8, 5, f.wants().get(i).met() ? GOLD : 0);
        });
    }

    /** A small square, filled with {@code colour} or empty with 0. */
    private static void box(GuiGraphics g, int x, int y, int size, int colour) {
        g.fill(x, y, x + size, y + size, EDGE);
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, colour == 0 ? 0xFFEFE3C6 : colour);
    }

    private static int wants(GuiGraphics g, Font font, Family f, int x, int y, int w) {
        for (TownCrewsPayload.Want want : f.wants()) {
            box(g, x, y, 8, want.met() ? 0xFF4F9A6B : 0);
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("family.want." + want.id()), w - 13), x + 13, y, want.met() ? T.cardText() : T.cardMuted(), false);
            y += 11;
        }
        return y;
    }

    /** One portrait for each of the family, its friends as they are. */
    private static void faces(GuiGraphics g, Family f, int n, int x, int y, List<UUID> living) {
        for (int i = 0; i < Math.min(n, FACES); i++) {
            int at = x + i * 29;
            NestFrame.portraitWell(g, at, y, 27, 25);
            UUID who = i < living.size() ? living.get(i) : null;
            if (who != null && TotemScreen.tabs.workers().stream().anyMatch(w -> !w.kin() && w.id().equals(who))) {
                TownCrewsPage.portrait(g, who, at, y, 27, 25);
                continue;
            }
            kind(f).flatMap(TownCrewsPayload.Kind::body).ifPresent(b -> CreaturePortrait.draw(g, b, at + 1, y + 1, at + 26, y + 24,
                    CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, b.name().hashCode(), false, true)));
        }
    }
}

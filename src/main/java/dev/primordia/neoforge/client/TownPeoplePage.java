package dev.primordia.neoforge.client;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import dev.primordia.neoforge.network.TownCrewsPayload.Home;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A town's Citizens page (town people design, Dec 2026, picture 1): the befriended creatures as portrait cards, the
 * families in a line for each House, and at the foot whoever is picked with what can be done with them.
 * {@link TotemScreen} shows it in place of the tribe's Members tab.
 */
final class TownPeoplePage {
    private static final Theme T = Theme.CIV;
    private static final int BAD = 0xFFB0362B, GOOD = 0xFF3E7A34;
    private static final int COLS = 3, CARD_W = 48, CARD_H = 34, GAP = 3, CARD_ROWS = 3;
    private static final int LIST_X = 159, ROW = 16, ROWS = 6, MEDALS = 4;
    /** A citizen under this much of its health counts as hurt; the menders take them in at the same mark. */
    private static final float HURT = 0.5f;
    /** The line of citizens who live in no House. Its plot is the empty one. */
    private static final String CAMP = "";

    private static final int FAMILY_W = 40;

    private enum Filter {
        ALL, NO_JOB, HURT, ROOM;

        String key() { return "people.filter." + name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** One line of the list: a House, or the camp, and those who live there. */
    private record Line(Home home, List<Worker> people) {
        boolean camp() { return home.plot().equals(CAMP); }

        long idle() { return people.stream().filter(TownPeoplePage::idle).count(); }

        long hurt() { return people.stream().filter(TownPeoplePage::hurt).count(); }
    }

    private static Filter filter = Filter.ALL;
    /** The citizen picked, or else the House. Kept while the game runs. */
    private static UUID member;
    private static String plot;
    /** Whether the picked citizen is being given a House: the list shows those with room, and a click moves it there. */
    private boolean moving;
    private int friendScroll, listScroll;

    private final TotemScreen screen;
    /** The families' own pages, over this one. */
    private final TownFamilyPage families;

    TownPeoplePage(TotemScreen screen) {
        this.screen = screen;
        families = new TownFamilyPage(screen);
    }

    // ---- what it shows -----------------------------------------------------------------------------------------------

    private static List<Worker> all() {
        return TotemScreen.tabs.workers();
    }

    private static List<Worker> friends() {
        return all().stream().filter(w -> !w.kin()).toList();
    }

    private static boolean idle(Worker w) {
        return w.here() && w.job().equals(Roles.IDLE);
    }

    private static boolean hurt(Worker w) {
        return w.here() && w.maxHealth() > 0 && w.health() < w.maxHealth() * HURT;
    }

    private static List<Line> lines() {
        Map<UUID, Worker> by = new HashMap<>();
        for (Worker w : all()) by.put(w.id(), w);
        List<Line> out = new ArrayList<>();
        for (Home h : TownCrewsPage.view.homes()) {
            out.add(new Line(h, h.living().stream().map(by::remove).filter(java.util.Objects::nonNull).toList()));
        }
        List<Worker> camp = by.values().stream().filter(Worker::kin).toList();
        if (!camp.isEmpty()) out.add(new Line(new Home(CAMP, "", 1, 0, List.of(), Optional.empty()), camp));
        return out;
    }

    private List<Line> shown() {
        return lines().stream().filter(l -> moving ? l.home().free() > 0 : switch (filter) {
            case ALL -> true;
            case NO_JOB -> l.idle() > 0;
            case HURT -> l.hurt() > 0;
            case ROOM -> l.home().free() > 0;
        }).toList();
    }

    private static long count(Filter f) {
        return switch (f) {
            case ALL -> 0;
            case NO_JOB -> lines().stream().mapToLong(Line::idle).sum();
            case HURT -> lines().stream().mapToLong(Line::hurt).sum();
            case ROOM -> lines().stream().filter(l -> l.home().free() > 0).count();
        };
    }

    private static String word(Home h) {
        return Tidepool.tr("people.house." + h.word()) + (h.nth() > 1 ? " " + h.nth() : "");
    }

    private static String house(Home h) {
        return h.plot().equals(CAMP) ? Tidepool.tr("people.camp") : Tidepool.tr("people.house", word(h));
    }

    /** A family's House goes by the family; one with nobody in it, or only friends, is just a House. */
    static String title(Home h) {
        return h.family().isPresent() ? family(h.word(), h.nth()) : house(h);
    }

    static String family(String word, int nth) {
        return Tidepool.tr("people.family", Tidepool.tr("people.house." + word) + (nth > 1 ? " " + nth : ""));
    }

    private static String title(Line l) {
        return !l.camp() && l.people().stream().anyMatch(Worker::kin) ? Tidepool.tr("people.family", word(l.home())) : house(l.home());
    }

    private static Optional<Line> homeOf(UUID id) {
        return lines().stream().filter(l -> l.people().stream().anyMatch(w -> w.id().equals(id))).findFirst();
    }

    private static Optional<Worker> pickedMember() {
        return member == null ? Optional.empty() : all().stream().filter(w -> w.id().equals(member)).findFirst();
    }

    private static Optional<Line> pickedLine() {
        return plot == null ? Optional.empty() : lines().stream().filter(l -> l.home().plot().equals(plot)).findFirst();
    }

    // ---- layout ------------------------------------------------------------------------------------------------------

    private int x() { return screen.frame().x() + 12; }

    private int y() { return screen.frame().y() + TownTabs.TOP_PAGED; }

    private int right() { return screen.frame().right() - 12; }

    private Tidepool.Rect card(int i) {
        return new Tidepool.Rect(x() + i % COLS * (CARD_W + GAP), y() + 14 + i / COLS * (CARD_H + GAP), CARD_W, CARD_H);
    }

    private Tidepool.Rect row(int i) {
        return new Tidepool.Rect(x() + LIST_X, y() + 29 + i * ROW, right() - x() - LIST_X - 6, ROW - 1);
    }

    private Tidepool.Rect strip() {
        return new Tidepool.Rect(x(), screen.frame().bottom() - 41, right() - x(), 32);
    }

    /** How many rows of friends there are, with the way to bring one in as the last card. */
    private static int friendRows() {
        return (friends().size() + 1 + COLS - 1) / COLS;
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    void init(Font font) {
        if (families.shown()) {
            families.init(font);
            return;
        }
        TownFamilyPage.gate().ifPresent(g -> {
            Component label = Component.translatable("primordia.ui.family.gate");
            int w = font.width(label) + 12;
            screen.add(TidepoolButton.of(label, b -> families.openGate(), right() - font.width(roomText()) - 8 - w, y() - 17, w, 13).theme(T).primary())
                    .setTooltip(Tooltip.create(Component.translatable("primordia.ui.family.gate_tip")));
        });
        friendScroll = Math.max(0, Math.min(friendScroll, friendRows() - CARD_ROWS));
        List<Worker> friends = friends();
        for (int i = 0; i < COLS * CARD_ROWS; i++) {
            int at = i + friendScroll * COLS;
            if (at > friends.size()) break;
            if (at == friends.size()) {
                screen.add(new FocusCard(card(i), Component.translatable("primordia.ui.people.bring"), () -> TownTabs.go(HallDoors.NEST)));
                break;
            }
            Worker w = friends.get(at);
            screen.add(new FocusCard(card(i), Component.literal(w.name()), () -> pick(w.id(), null)));
        }
        int fx = x() + LIST_X;
        if (!moving) for (Filter f : Filter.values()) {
            long n = count(f);
            Component label = Component.literal(Tidepool.tr(f.key()) + (n > 0 ? " " + n : ""));
            int w = font.width(label) + 10;
            var chip = screen.add(TidepoolButton.of(label, b -> {
                filter = f;
                listScroll = 0;
                screen.rebuild();
            }, fx, y() + 13, w, 13).theme(T));
            chip.active = f != filter;
            fx += w + 3;
        }
        List<Line> lines = shown();
        listScroll = Math.max(0, Math.min(listScroll, lines.size() - ROWS));
        for (int i = 0; i < Math.min(ROWS, lines.size()); i++) {
            Line l = lines.get(i + listScroll);
            screen.add(new FocusCard(row(i), Component.literal(title(l)), () -> {
                if (moving) move(l.home().plot());
                else pick(null, l.home().plot());
            }));
        }
        stripWidgets();
    }

    private void stripWidgets() {
        Tidepool.Rect s = strip();
        boolean cmd = TotemScreen.tabs.command();
        Optional<Worker> one = pickedMember();
        Optional<Line> line = pickedLine();
        int bx = s.right() - 6;
        if (one.isEmpty() && line.isEmpty()) {
            screen.hatchButton(s.right() - 6 - 90, s.y() + 7, 90);
            return;
        }
        if (moving) {
            screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> moving(false), bx - 44, s.y() + 8, 44, 16).theme(T));
            return;
        }
        String who = one.map(w -> w.id().toString()).orElseGet(() -> "home:" + line.orElseThrow().home().plot());
        boolean here = one.map(Worker::here).orElseGet(() -> line.orElseThrow().people().stream().anyMatch(Worker::here));
        var call = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.people.call"), b -> away(TotemActionPayload.CALL, who), bx - 32, s.y() + 8, 32, 16).theme(T).primary());
        call.active = here && cmd;
        call.setTooltip(Tooltip.create(Component.translatable("primordia.ui.people.call_tip")));
        var find = screen.add(TidepoolButton.of(Component.translatable("primordia.ui.people.find"), b -> away(TotemActionPayload.FIND, who), bx - 67, s.y() + 8, 32, 16).theme(T));
        find.active = here && cmd;
        find.setTooltip(Tooltip.create(Component.translatable("primordia.ui.people.find_tip")));
        if (one.isPresent()) {
            screen.add(TidepoolButton.of(Component.translatable("primordia.ui.people.home"), b -> moving(true), bx - 102, s.y() + 8, 32, 16).theme(T))
                    .active = cmd && lines().stream().anyMatch(l -> l.home().free() > 0);
            screen.add(TidepoolButton.of(Component.translatable("primordia.ui.people.job"), b -> screen.openMember(one.get().id()), bx - 137, s.y() + 8, 32, 16).theme(T));
            return;
        }
        if (line.orElseThrow().home().family().isPresent())
            screen.add(TidepoolButton.of(Component.translatable("primordia.ui.family.open"), b -> families.openFamily(line.get().home().plot()), bx - 67 - FAMILY_W - 3, s.y() + 8, FAMILY_W, 16).theme(T).primary());
        // A House's people, each to be picked by its medal.
        List<Worker> people = line.orElseThrow().people();
        for (int i = 0; i < Math.min(people.size(), stripMedals()); i++) {
            Worker w = people.get(i);
            screen.add(new FocusCard(medalAt(i), Component.literal(w.name()), () -> pick(w.id(), null)))
                    .setTooltip(Tooltip.create(Component.literal(w.name() + ", " + TotemScreen.activityText(w))));
        }
    }

    private int stripMedals() {
        return (strip().w() - 28 - 80 - FAMILY_W) / 17;
    }

    private Tidepool.Rect medalAt(int i) {
        return new Tidepool.Rect(strip().x() + 26 + i * 17, strip().y() + 14, 16, 16);
    }

    private void pick(UUID who, String house) {
        member = who;
        plot = house;
        moving(false);
    }

    private void moving(boolean on) {
        moving = on;
        listScroll = 0;
        screen.rebuild();
    }

    private void move(String to) {
        screen.send(TotemActionPayload.HOME, member + "|" + to);
        moving(false);
    }

    /** Sends an order that is watched in the world, so the page closes. */
    private void away(int action, String who) {
        screen.send(action, who);
        screen.onClose();
    }

    boolean scrolled(double mx, double my, double dy) {
        if (families.shown()) {
            families.scrolled(dy);
            return true;
        }
        int by = (int) -Math.signum(dy);
        if (my > strip().y()) return false;
        if (mx < x() + LIST_X) friendScroll += by;
        else listScroll += by;
        screen.rebuild();
        return true;
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    void render(GuiGraphics g, Font font, int mx, int my) {
        if (families.shown()) {
            families.render(g, font, mx, my);
            return;
        }
        int x = x(), y = y(), r = right();
        Tidepool.right(g, font, roomText(), r, y - 14, T.muted(), false);

        List<Worker> friends = friends();
        String here = Tidepool.tr("people.here", friends.size());
        T.heading(g, font, Tidepool.tr("people.friends"), x, y + 1, LIST_X - 14 - font.width(here));
        Tidepool.right(g, font, here, x + LIST_X - 9, y + 2, T.muted(), false);
        for (int i = 0; i < COLS * CARD_ROWS; i++) {
            int at = i + friendScroll * COLS;
            if (at > friends.size()) break;
            Tidepool.Rect c = card(i);
            if (at < friends.size()) friend(g, font, c, friends.get(at), mx, my);
            else {
                NestFrame.dashed(g, c.x(), c.y(), c.w(), c.h(), c.contains(mx, my) ? T.cardHead() : 0xFF9C8A66);
                NestFrame.wrapped(g, font, Tidepool.tr("people.bring"), c.x() + 4, c.y() + 8, c.w() - 6, T.cardHead());
            }
        }
        if (friendRows() > CARD_ROWS) scrollbar(g, x + LIST_X - 8, y + 14, CARD_ROWS * (CARD_H + GAP) - GAP, friendScroll, CARD_ROWS, friendRows());

        int lx = x + LIST_X;
        String homes = Tidepool.tr("people.homes", TownCrewsPage.view.homes().size());
        T.heading(g, font, Tidepool.tr(moving ? "people.pick_home" : "people.families"), lx, y + 1, r - lx - 5 - font.width(homes));
        Tidepool.right(g, font, homes, r, y + 2, T.muted(), false);
        List<Line> lines = shown();
        for (int i = 0; i < Math.min(ROWS, lines.size()); i++) line(g, font, row(i), lines.get(i + listScroll), mx, my);
        if (lines.isEmpty())
            NestFrame.wrapped(g, font, Tidepool.tr(TownCrewsPage.view.homes().isEmpty() ? "people.no_houses" : "people.none"), lx + 2, y + 34, r - lx - 10, T.muted());
        if (lines.size() > ROWS) scrollbar(g, r - 3, y + 29, ROWS * ROW - 1, listScroll, ROWS, lines.size());
        strip(g, font);
    }

    static void scrollbar(GuiGraphics g, int x, int y, int h, int at, int shown, int total) {
        int th = h * shown / total, ty = y + (h - th) * at / (total - shown);
        g.fill(x, y, x + 3, y + h, 0xFFBFAE88);
        g.fill(x, ty, x + 3, ty + th, 0xFF7A5A22);
    }

    private String roomText() {
        return Tidepool.tr("people.room", screen.totem().population(), screen.totem().cap());
    }

    private static void medal(GuiGraphics g, String job, int x, int y) {
        if (RoleSkills.JOBS.contains(job)) NestFrame.medal(g, job, x, y, false);
        else Tidepool.icon(g, "role_idle", x + 3, y + 3);
    }

    private static void friend(GuiGraphics g, Font font, Tidepool.Rect c, Worker w, int mx, int my) {
        if (w.id().equals(member) || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        TownCrewsPage.portrait(g, w.id(), c.x() + 9, c.y() + 2, c.w() - 20, 21);
        g.blitSprite(FriendTags.HEART_SPRITE, c.x() + 2, c.y() + 2, 9, 9);
        medal(g, w.job(), c.right() - 16, c.y() + 1);
        Tidepool.centred(g, font, Tidepool.fit(font, w.name(), c.w() - 6), c.x() + c.w() / 2, c.y() + 23, hurt(w) ? BAD : w.here() ? T.cardText() : T.cardMuted(), false);
    }

    /** A little House: green while it has room, red-roofed when it is full. */
    private static void houseIcon(GuiGraphics g, int x, int y, boolean room) {
        int roof = room ? 0xFF2E6B4A : 0xFF8A3A2C, wall = room ? 0xFF4F9A6B : 0xFF9C5A3A;
        for (int i = 0; i < 5; i++) g.fill(x + 4 - i, y + i, x + 5 + i, y + i + 1, roof);
        g.fill(x + 1, y + 5, x + 8, y + 10, wall);
        g.fill(x + 4, y + 7, x + 6, y + 10, 0xFF3A2416);
    }

    private void line(GuiGraphics g, Font font, Tidepool.Rect c, Line l, int mx, int my) {
        if (!moving && l.home().plot().equals(plot) || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        int ty = c.y() + 4;
        if (!l.camp()) houseIcon(g, c.x() + 5, c.y() + 2, l.home().free() > 0);
        g.drawString(font, Tidepool.fit(font, title(l), 58), c.x() + 18, ty, T.cardText(), false);
        Tidepool.right(g, font, l.camp() ? String.valueOf(l.people().size()) : l.people().size() + "/" + l.home().places(), c.x() + 97, ty, T.cardMuted(), false);
        // Their jobs, the commonest first.
        Map<String, Long> jobs = new HashMap<>();
        for (Worker w : l.people()) if (RoleSkills.JOBS.contains(w.job())) jobs.merge(w.job(), 1L, Long::sum);
        List<String> top = jobs.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(MEDALS).map(Map.Entry::getKey).toList();
        for (int i = 0; i < top.size(); i++) NestFrame.medal(g, top.get(i), c.x() + 100 + i * 14, c.y(), false);
        String note = l.hurt() > 0 ? Tidepool.tr("people.hurt", l.hurt()) : l.idle() > 0 ? Tidepool.tr("people.no_job", l.idle())
                : l.home().free() > 0 ? Tidepool.tr("people.open", l.home().free()) : l.home().family().map(TownFamilyPage::note).orElse("");
        Tidepool.right(g, font, Tidepool.fit(font, note, c.w() - 104 - top.size() * 14), c.right() - 5, ty, l.hurt() + l.idle() > 0 ? BAD : l.home().free() > 0 || l.home().family().filter(TownFamilyPage::rooted).isPresent() ? GOOD : T.cardMuted(), false);
    }

    private void strip(GuiGraphics g, Font font) {
        Tidepool.Rect s = strip();
        T.card(g, s.x(), s.y(), s.w(), s.h());
        Optional<Worker> one = pickedMember();
        Optional<Line> line = pickedLine();
        int tx = s.x() + 36, w = s.w() - 36 - 148;
        if (one.isPresent()) {
            Worker k = one.get();
            Optional<Line> home = homeOf(k.id());
            if (k.kin()) medal(g, k.job(), s.x() + 11, s.y() + 8);
            else TownCrewsPage.face(g, k.id(), s.x() + 4, s.y() + 3, 28, 26);
            Component name = Tidepool.title(Tidepool.fitTitle(font, k.name(), w - 50));
            g.drawString(font, name, tx, s.y() + 6, T.cardHead(), false);
            String kind = k.kin() ? home.map(l -> l.camp() ? "" : title(l)).orElse("") : Tidepool.tr("people.your_friend");
            g.drawString(font, Tidepool.fit(font, kind, w - font.width(name) - 6), tx + font.width(name) + 6, s.y() + 7, T.cardMuted(), false);
            String does = moving ? Tidepool.tr("people.pick_home_for", k.name()) : says(k, home);
            g.drawString(font, Tidepool.fit(font, does, moving ? s.w() - 90 : w), tx, s.y() + 19, hurt(k) ? BAD : T.cardText(), false);
        } else if (line.isPresent()) {
            Line l = line.get();
            if (!l.camp()) houseIcon(g, s.x() + 9, s.y() + 6, l.home().free() > 0);
            Component name = Tidepool.title(title(l));
            g.drawString(font, name, s.x() + 27, s.y() + 5, T.cardHead(), false);
            g.drawString(font, Tidepool.fit(font, l.camp() ? Tidepool.tr("people.camp_why") : Tidepool.tr("people.lives", l.people().size(), l.home().places()),
                    s.w() - 40 - 72 - FAMILY_W - font.width(name)), s.x() + 33 + font.width(name), s.y() + 6, T.cardMuted(), false);
            for (int i = 0; i < Math.min(l.people().size(), stripMedals()); i++) medal(g, l.people().get(i).job(), medalAt(i).x(), medalAt(i).y());
        } else {
            NestFrame.wrapped(g, font, Tidepool.tr("people.hint"), s.x() + 8, s.y() + 7, s.w() - 116, T.cardMuted());
        }
    }

    /** "Leads the Builders, lives in Fern House", or what it does where it leads nobody. */
    private static String says(Worker k, Optional<Line> home) {
        Optional<String> leads = TownCrewsPage.view.crews().stream().filter(c -> c.leader().filter(k.id()::equals).isPresent()).map(c -> c.job()).findFirst();
        String does = leads.map(j -> Tidepool.tr("people.leads", Tidepool.tr("jobs.plural." + j))).orElseGet(() -> TotemScreen.activityText(k));
        return home.filter(l -> !l.camp()).map(l -> Tidepool.tr("people.lives_in", does, house(l.home()))).orElseGet(() -> Tidepool.tr("people.no_home", does));
    }
}

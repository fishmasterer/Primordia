package dev.primordia.neoforge.client;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.FocusCard;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import dev.primordia.neoforge.network.TownCrewsPayload;
import dev.primordia.neoforge.network.TownCrewsPayload.Home;
import dev.primordia.neoforge.network.TownCrewsPayload.Lodger;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;

/**
 * What a town's Citizens page opens over itself: its Houses, each with who lives there and whether it is comfortable
 * (docs/townsfolk.md). {@link TownPeoplePage} says when it shows.
 */
final class TownHousePage {
    private static final Theme T = Theme.CIV;
    private static final int GOOD = 0xFF3E7A34, BAD = 0xFFB0362B;
    private static final int LIST_W = 162, ROW = 24, ROWS = 6, FACE_W = 29, FACE_H = 38;

    /** Whether it is open, and the House picked. Kept while the page is open. */
    private boolean open;
    private String plot = "";
    /** Whether its people are being moved: the list shows the Houses they can change with. */
    private boolean moving;
    private int scroll;

    private final TotemScreen screen;

    TownHousePage(TotemScreen screen) {
        this.screen = screen;
    }

    void open(String at) {
        open = true;
        plot = at;
        moving = false;
        scroll = Math.max(0, houses().stream().map(Home::plot).toList().indexOf(at) - ROWS + 1);
        screen.rebuild();
    }

    private void close() {
        open = false;
        screen.rebuild();
    }

    /** Whether it shows now. A House that is gone closes it. */
    boolean shown() {
        open &= picked().isPresent();
        return open;
    }

    // ---- what it shows -----------------------------------------------------------------------------------------------

    /** The ones that could be better come first. */
    private static List<Home> houses() {
        return TownCrewsPage.view.homes().stream().sorted(java.util.Comparator.comparing(Home::comfortable)).toList();
    }

    private Optional<Home> picked() {
        return houses().stream().filter(h -> h.plot().equals(plot)).findFirst();
    }

    private List<Home> listed() {
        if (!moving) return houses();
        Home me = picked().orElseThrow();
        return TownCrewsPage.view.homes().stream().filter(h -> !h.plot().equals(plot) && h.places() >= me.living().size() && me.places() >= h.living().size()).toList();
    }

    private static Optional<Worker> worker(Lodger l) {
        return TotemScreen.tabs.workers().stream().filter(w -> w.id().equals(l.id())).findFirst();
    }

    private static Optional<TownCrewsPayload.Kind> kind(Lodger l) {
        return TownCrewsPage.view.kinds().stream().filter(k -> k.city().equals(l.city())).findFirst();
    }

    /** "Bram, Builder. Skilled at it. From Dunhollow." */
    private static Component about(Lodger l) {
        StringBuilder s = new StringBuilder();
        worker(l).ifPresent(w -> s.append(w.name()).append(", ").append(TotemScreen.activityText(w)).append(". "));
        if (!l.skill().isEmpty()) s.append(Tidepool.tr("house.skilled", Tidepool.tr("jobs.plural." + l.skill()))).append(' ');
        if (!l.city().isEmpty()) kind(l).filter(k -> !k.name().isEmpty()).ifPresent(k -> s.append(Tidepool.tr("house.from", k.name())));
        return Component.literal(s.toString().trim());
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

    private int perRow() {
        return Math.max(1, (card().w() - 12) / FACE_W);
    }

    private Tidepool.Rect face(int i) {
        return new Tidepool.Rect(card().x() + 7 + i % perRow() * FACE_W, card().y() + 48 + i / perRow() * FACE_H, FACE_W - 2, FACE_H - 2);
    }

    /** As many faces as leave room for the buttons. */
    private int faces(Home h) {
        return Math.min(h.living().size(), perRow() * Math.max(1, (card().bottom() - 24 - (card().y() + 48)) / FACE_H));
    }

    // ---- widgets -----------------------------------------------------------------------------------------------------

    void init() {
        List<Home> list = listed();
        scroll = Math.max(0, Math.min(scroll, list.size() - ROWS));
        for (int i = 0; i < Math.min(ROWS, list.size()); i++) {
            Home h = list.get(i + scroll);
            screen.add(new FocusCard(row(i), Component.literal(TownPeoplePage.title(h)), () -> {
                if (moving) {
                    screen.send(TotemActionPayload.HOME, "home:" + plot + "|" + h.plot());
                    moving = false;
                }
                plot = h.plot();
                screen.rebuild();
            }));
        }
        Home me = picked().orElseThrow();
        for (int i = 0; i < faces(me); i++) {
            Lodger l = me.living().get(i);
            screen.add(new FocusCard(face(i), about(l), () -> screen.openMember(l.id()))).setTooltip(Tooltip.create(about(l)));
        }
        Tidepool.Rect c = card();
        boolean cmd = TotemScreen.tabs.command(), lived = !me.living().isEmpty();
        int w = (c.w() - 12 - 9) / 4, by = c.bottom() - 21, bx = c.x() + 6;
        screen.add(TidepoolButton.of(Component.translatable("primordia.ui.jobs.back"), b -> {
            if (moving) moving(false);
            else close();
        }, bx, by, w, 16).theme(T));
        String who = "home:" + plot;
        button("house.move", bx + w + 3, by, w, cmd && lived && !moving, () -> moving(true));
        button("people.find", bx + 2 * (w + 3), by, w, cmd && lived, () -> away(TotemActionPayload.FIND, who));
        button("people.call", bx + 3 * (w + 3), by, w, cmd && lived, () -> away(TotemActionPayload.CALL, who));
    }

    private void button(String key, int x, int y, int w, boolean active, Runnable does) {
        var b = screen.add(TidepoolButton.of(Component.translatable("primordia.ui." + key), z -> does.run(), x, y, w, 16).theme(T));
        b.active = active;
        b.setTooltip(Tooltip.create(Component.translatable("primordia.ui." + key + "_tip")));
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

    /** Why a House is comfortable, or what would make it so. */
    static String comfort(Home h) {
        return !h.comfortable() ? Tidepool.tr("house.plain") : Tidepool.tr("house.comfort." + h.quality().comfort());
    }

    void render(GuiGraphics g, Font font, int mx, int my) {
        List<Home> list = listed();
        String n = Tidepool.tr("people.homes", list.size());
        T.heading(g, font, Tidepool.tr(moving ? "house.swap" : "people.houses"), x(), y() + 1, LIST_W - 5 - font.width(n));
        Tidepool.right(g, font, n, x() + LIST_W, y() + 2, T.muted(), false);
        for (int i = 0; i < Math.min(ROWS, list.size()); i++) row(g, font, row(i), list.get(i + scroll), mx, my);
        if (list.isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("house.no_swap"), x() + 2, y() + 18, LIST_W - 4, T.muted());
        if (list.size() > ROWS) TownPeoplePage.scrollbar(g, x() + LIST_W + 3, y() + 14, ROWS * ROW - 2, scroll, ROWS, list.size());

        Home h = picked().orElseThrow();
        Tidepool.Rect c = card();
        T.card(g, c.x(), c.y(), c.w(), c.h());
        TownPeoplePage.houseIcon(g, c.x() + 8, c.y() + 6, h.free() > 0);
        String lives = Tidepool.tr("people.lives", h.living().size(), h.places());
        T.heading(g, font, TownPeoplePage.title(h), c.x() + 24, c.y() + 8, c.w() - 24 - 14 - font.width(lives));
        Tidepool.right(g, font, lives, c.right() - 8, c.y() + 9, T.cardMuted(), false);
        String level = h.quality().next() > 0 ? Tidepool.tr("house.level", h.quality().level(), h.quality().next()) : Tidepool.tr("house.level.best", h.quality().level());
        g.drawString(font, Tidepool.fit(font, level, c.w() - 16), c.x() + 8, c.y() + 23, T.cardText(), false);
        g.drawString(font, Tidepool.fit(font, comfort(h), c.w() - 16), c.x() + 8, c.y() + 34, h.comfortable() ? GOOD : T.cardMuted(), false);
        for (int i = 0; i < faces(h); i++) face(g, face(i), h.living().get(i), mx, my);
        if (h.living().isEmpty()) NestFrame.wrapped(g, font, Tidepool.tr("house.empty"), c.x() + 8, c.y() + 52, c.w() - 16, T.cardMuted());
    }

    private void row(GuiGraphics g, Font font, Tidepool.Rect c, Home h, int mx, int my) {
        if (!moving && h.plot().equals(plot) || c.contains(mx, my)) T.cardSelected(g, c.x(), c.y(), c.w(), c.h());
        else T.card(g, c.x(), c.y(), c.w(), c.h());
        TownPeoplePage.houseIcon(g, c.x() + 6, c.y() + 5, h.free() > 0);
        String lives = h.living().size() + "/" + h.places();
        g.drawString(font, Tidepool.fit(font, TownPeoplePage.title(h), c.w() - 32 - font.width(lives)), c.x() + 22, c.y() + 2, T.cardText(), false);
        Tidepool.right(g, font, lives, c.right() - 5, c.y() + 2, T.cardMuted(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("house.level.short", h.quality().level()) + ", " + Tidepool.tr(h.comfortable() ? "house.comfortable" : "house.not_comfortable"), c.w() - 28), c.x() + 22, c.y() + 11,
                h.comfortable() ? GOOD : T.cardMuted(), false);
    }

    /** A portrait with the job under it, on gold when they are skilled at it. */
    private static void face(GuiGraphics g, Tidepool.Rect c, Lodger l, int mx, int my) {
        Optional<Worker> w = worker(l);
        NestFrame.portraitWell(g, c.x(), c.y(), c.w(), 25);
        if (c.contains(mx, my)) g.renderOutline(c.x() - 1, c.y() - 1, c.w() + 2, 27, T.cardHead());
        if (w.filter(x -> !x.kin()).isPresent()) TownCrewsPage.portrait(g, l.id(), c.x(), c.y(), c.w(), 25);
        else kind(l).flatMap(TownCrewsPayload.Kind::body).ifPresent(b -> CreaturePortrait.draw(g, b, c.x() + 1, c.y() + 1, c.right() - 1, c.y() + 24,
                CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, b.name().hashCode(), false, true)));
        String job = w.map(Worker::job).orElse(Roles.IDLE);
        int mx0 = c.x() + (c.w() - 14) / 2;
        if (!l.skill().isEmpty() && l.skill().equals(job)) g.fill(mx0 - 2, c.y() + 25, mx0 + 16, c.y() + 26, 0xFFC9971F);
        TownPeoplePage.medal(g, job, mx0, c.y() + 25);
    }
}

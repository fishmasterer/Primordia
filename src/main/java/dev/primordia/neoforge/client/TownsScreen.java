package dev.primordia.neoforge.client;

import dev.primordia.core.social.Feeling;
import dev.primordia.neoforge.client.ui.CityBar;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.OpenTownsPayload;
import dev.primordia.neoforge.network.TownsActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The "Other towns" menu, on the Hall's skin: on the left a card for every rival city and player town yours has met,
 * with a face for how it feels and, for a city, its one bar; on the right the selected one, with what can be done about it as buttons. Each press goes to
 * the server, which sends the menu back with the same card selected. A button that can't be used now is greyed and
 * says why on hover.
 */
public class TownsScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226, LIST_W = 150, ROW_H = 30, TOP = 24, FOOT = 22, TUNE_W = 72;
    private static final int GOOD = 0xFF3E8E4E;

    private OpenTownsPayload towns;
    private int selected, scroll;
    /** Where the foot's buttons start, so the mode line stops short of them. */
    private int footLeft;
    /** Each button's hover text, since a disabled vanilla button shows no tooltip. */
    private final Map<TidepoolButton, String> hints = new IdentityHashMap<>();

    public TownsScreen(OpenTownsPayload towns) {
        super(Component.literal("Other towns"));
        this.towns = towns;
        select(towns.focus());
    }

    /** Opens the menu, or refreshes it in place and keeps the list where it was scrolled. */
    static void open(OpenTownsPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TownsScreen s) {
            String keep = msg.focus().isEmpty() && s.selected < s.towns.entries().size() ? s.towns.entries().get(s.selected).id() : msg.focus();
            s.towns = msg;
            s.select(keep);
            s.rebuildWidgets();
        } else {
            mc.setScreen(new TownsScreen(msg));
        }
    }

    private void select(String id) {
        selected = 0;
        for (int i = 0; i < towns.entries().size(); i++) if (towns.entries().get(i).id().equals(id)) selected = i;
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int rows(Tidepool.Rect f) {
        return Math.max(1, (f.h() - TOP - FOOT - 8) / ROW_H);
    }

    private OpenTownsPayload.Entry entry() {
        return selected < towns.entries().size() ? towns.entries().get(selected) : null;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        hints.clear();
        Tidepool.Rect f = frame();
        int rows = rows(f);
        scroll = Math.max(0, Math.min(scroll, towns.entries().size() - rows));
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + rows) scroll = selected - rows + 1;

        // The foot: Close on the right, your own town's buttons before it, and the mode line taking the rest.
        int by = f.bottom() - FOOT - 4, bx = f.right() - 12 - 50;
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("towns.close"), b -> onClose(), bx, by, 50).theme(T));
        footLeft = bx;
        for (var a : towns.header()) {
            int w = Math.min(150, font.width(a.label()) + 16);
            int cut = a.id().indexOf(':');
            bx -= w + 4;
            add(TidepoolButton.of(a.label(), b -> send(cut < 0 ? "" : a.id().substring(cut + 1), cut < 0 ? a.id() : a.id().substring(0, cut)), bx, by, w), a);
            footLeft = bx;
        }

        // The selected card's actions, stacked at the foot of the detail panel.
        var e = entry();
        if (e == null) return;
        int dx = f.x() + 12 + LIST_W + 6, dw = f.right() - 12 - dx;
        // Whether this player hears its anthem: a setting of their own, so it never goes to the server.
        try {
            java.util.UUID place = java.util.UUID.fromString(e.id());
            boolean off = AnthemPlayer.muted(place);
            // Low enough to end above the line that says what the place is.
            var tune = TidepoolButton.tide(Component.literal(Tidepool.tr(off ? "towns.anthem_off" : "towns.anthem_on")), b -> {
                AnthemPlayer.mute(place, !off);
                rebuildWidgets();
            }).bounds(dx + dw - 6 - TUNE_W, f.y() + TOP + 2, TUNE_W, 13).build();
            hints.put(tune.theme(T), Tidepool.tr("towns.anthem_tip"));
            addRenderableWidget(tune);
        } catch (IllegalArgumentException notATown) {
            // an entry with no town or city behind it has no anthem
        }
        int ay = f.bottom() - FOOT - 10 - e.actions().size() * (Tidepool.BUTTON_H + 3);
        for (var a : e.actions()) {
            var b = TidepoolButton.of(Tidepool.fit(font, a.label(), dw - 24), x -> send(e.id(), a.id()), dx + 6, ay, dw - 12);
            if (a.enabled() && a == e.actions().get(0)) b.primary();
            add(b, a);
            ay += Tidepool.BUTTON_H + 3;
        }
    }

    private void add(TidepoolButton b, OpenTownsPayload.Action a) {
        b.theme(T);
        b.active = a.enabled();
        hints.put(b, a.hint());
        addRenderableWidget(b);
    }

    private void send(String target, String action) {
        PacketDistributor.sendToServer(new TownsActionPayload(target, action));
        if (action.equals("acts")) onClose(); // the answer is in the chat
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("towns.title"), f.cx(), f.y() + 4);

        int lx = f.x() + 12, top = f.y() + TOP, listH = f.h() - TOP - FOOT - 8, rows = rows(f);
        if (towns.entries().isEmpty()) {
            T.card(g, lx, top, f.w() - 24, listH);
            int y = top + 8;
            for (var line : font.split(Component.literal(Tidepool.tr("towns.none")), f.w() - 40)) {
                g.drawString(font, line, lx + 8, y, T.cardText(), false);
                y += 10;
            }
        } else {
            for (int i = scroll; i < Math.min(towns.entries().size(), scroll + rows); i++) row(g, towns.entries().get(i), lx, top + (i - scroll) * ROW_H, i == selected);
            if (towns.entries().size() > rows)
                g.drawString(font, Tidepool.tr("towns.scroll", scroll + 1, Math.min(towns.entries().size(), scroll + rows), towns.entries().size()),
                        lx + 2, top + rows * ROW_H, T.muted(), false);
            detail(g, f, entry());
        }
        String mode = towns.pending().isEmpty() ? Tidepool.tr("towns.mode", towns.town(), towns.mode())
                : Tidepool.tr("towns.mode_pending", towns.town(), towns.mode(), towns.pending());
        g.drawString(font, Tidepool.fit(font, mode, footLeft - f.x() - 18), f.x() + 12, f.bottom() - FOOT + 1, T.text(), false);

        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        for (var h : hints.entrySet())
            if (h.getKey().isHovered() && !h.getValue().isEmpty()) T.tooltip(g, font, wrapped(h.getValue(), 190), mouseX, mouseY, width, height);
        var e = entry();
        if (e != null && faceAt != null && faceAt.contains(mouseX, mouseY)) T.tooltip(g, font, e.feeling(), mouseX, mouseY, width, height);
        if (e != null && barAt != null && barAt.contains(mouseX, mouseY)) T.tooltip(g, font, e.progress(), mouseX, mouseY, width, height);
    }

    /** One card in the list: name, what it is, a state chip, its face and its bar. */
    private void row(GuiGraphics g, OpenTownsPayload.Entry e, int x, int y, boolean sel) {
        if (sel) T.cardSelected(g, x, y, LIST_W, ROW_H - 2);
        else T.card(g, x, y, LIST_W, ROW_H - 2);
        Tidepool.icon(g, e.city() ? "banner" : "crown", x + 5, y + 4);
        g.drawString(font, Tidepool.fit(font, e.name(), LIST_W - 34), x + 17, y + 3, T.head(), false);
        g.drawString(font, Tidepool.fit(font, e.state().isEmpty() ? e.sub() : e.state(), LIST_W - 12), x + 6, y + 12, e.state().isEmpty() ? T.cardMuted() : GOOD, false);
        Tidepool.icon(g, Feeling.of(e.relation()).icon, x + LIST_W - 14, y + 3);
        bar(g, e, x + 6, y + ROW_H - 8, LIST_W - 12);
    }

    /** A city's one bar; another town has none. */
    private static void bar(GuiGraphics g, OpenTownsPayload.Entry e, int x, int y, int w) {
        if (e.loyalty() >= 0) CityBar.held(g, T, x, y, w, e.loyalty(), CityBar.path(e.held()));
        else if (e.city()) CityBar.free(g, T, x, y, w, e.bars(), e.cap());
    }

    /** Where the selected one's face and bar were drawn, for their tooltips. */
    private Tidepool.Rect faceAt, barAt;

    /** The selected city or town: its face and its bar, what is known of it, and (from {@link #init}) its buttons. */
    private void detail(GuiGraphics g, Tidepool.Rect f, OpenTownsPayload.Entry e) {
        int x = f.x() + 12 + LIST_W + 6, top = f.y() + TOP, w = f.right() - 12 - x, h = f.h() - TOP - FOOT - 8;
        T.card(g, x, top, w, h);
        faceAt = barAt = null;
        if (e == null) return;
        T.heading(g, font, e.name(), x + 6, top + 4, w - 16 - TUNE_W);
        int y = top + 16;
        g.drawString(font, Tidepool.fit(font, e.sub() + (e.state().isEmpty() ? "" : "  ·  " + e.state()), w - 12), x + 6, y, T.cardMuted(), false);
        y += 12;
        CityBar.relation(g, font, x + 6, y, e.relation());
        faceAt = new Tidepool.Rect(x + 6, y - 2, w - 12, 11);
        y += 11;
        if (e.city()) {
            g.drawString(font, e.loyalty() >= 0 ? Tidepool.tr("city.bar.loyalty") : CityBar.label(e.bars()), x + 6, y, T.cardText(), false);
            bar(g, e, x + 90, y + 2, w - 96);
            barAt = new Tidepool.Rect(x + 6, y - 1, w - 12, 11);
            y += 11;
        }
        y += 3;
        int limit = f.bottom() - FOOT - 12 - e.actions().size() * (Tidepool.BUTTON_H + 3);
        for (String para : e.lines())
            for (var line : font.split(Component.literal(para), w - 12)) {
                if (y + 9 > limit) return;
                g.drawString(font, line, x + 6, y, T.cardText(), false);
                y += 10;
            }
        if (e.city() && y + 9 <= limit) g.drawString(font, Tidepool.fit(font, towns.guests(), w - 12), x + 6, y, T.cardMuted(), false);
    }

    private List<String> wrapped(String s, int w) {
        List<String> out = new ArrayList<>();
        for (var line : font.getSplitter().splitLines(s, w, net.minecraft.network.chat.Style.EMPTY)) out.add(line.getString());
        return out;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Tidepool.Rect f = frame();
        int lx = f.x() + 12, top = f.y() + TOP;
        if (button == 0 && mx >= lx && mx < lx + LIST_W && my >= top) {
            int i = scroll + (int) ((my - top) / ROW_H);
            if (i < Math.min(towns.entries().size(), scroll + rows(f)) && i != selected) {
                selected = i;
                Tidepool.click();
                rebuildWidgets();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int max = Math.max(0, towns.entries().size() - rows(frame()));
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(dy)));
        return true;
    }
}

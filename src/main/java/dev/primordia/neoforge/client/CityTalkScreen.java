package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.CityBar;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkActionPayload;
import dev.primordia.neoforge.network.CityTalkPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Talking to a rival city's chief or market keeper (playtest 19 Dec): the speaker stands on the left, turning its
 * head and eyes after the cursor; its words sit on a plain card on the right in large, dark type, with what you can
 * do there under them and its buttons at the foot. A greyed button says why on hover. Each press goes to the server,
 * which sends the talk back refreshed.
 */
public class CityTalkScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 220, FIG_W = 124, LINE = 11, TOP = 26;

    private CityTalkPayload talk;
    private List<FormattedCharSequence> said = List.of(), notes = List.of();
    private int scroll;
    private final Map<TidepoolButton, String> hints = new IdentityHashMap<>();

    public CityTalkScreen(CityTalkPayload talk) {
        super(talk.title());
        this.talk = talk;
    }

    /** Opens the talk, or refreshes it in place after a button. */
    public static void open(CityTalkPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CityTalkScreen s && s.talk.entity() == msg.entity()) {
            s.talk = msg;
            s.rebuildWidgets();
        } else {
            mc.setScreen(new CityTalkScreen(msg));
        }
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int textX(Tidepool.Rect f) { return f.x() + 12 + FIG_W + 8; }

    private int textW(Tidepool.Rect f) { return f.right() - 12 - textX(f); }

    private int buttonsTop(Tidepool.Rect f) {
        int rows = (talk.actions().size() + 1) / 2 + 1; // two to a row, then Close
        return f.bottom() - 10 - rows * (Tidepool.BUTTON_H + 3);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        hints.clear();
        Tidepool.Rect f = frame();
        int tx = textX(f), tw = textW(f);
        said = font.split(Component.literal("\u201C").append(named(talk.said())).append("\u201D"), tw - 16);
        List<FormattedCharSequence> n = new ArrayList<>();
        for (Component c : talk.notes()) n.addAll(font.split(named(c), tw - 16));
        notes = n;

        int y = buttonsTop(f) + 3, half = (tw - 4) / 2;
        for (int i = 0; i < talk.actions().size(); i++) {
            var a = talk.actions().get(i);
            int bx = tx + (i % 2) * (half + 4);
            boolean wide = i == talk.actions().size() - 1 && i % 2 == 0;
            var b = TidepoolButton.of(Tidepool.fit(font, Tidepool.named(a.label()), (wide ? tw : half) - 12), x -> send(a.id()), bx, y, wide ? tw : half);
            b.theme(T);
            b.active = a.enabled();
            if (a.enabled() && i == 0) b.primary();
            hints.put(b, Tidepool.named(a.hint()));
            addRenderableWidget(b);
            if (i % 2 == 1 || wide) y += Tidepool.BUTTON_H + 3;
        }
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("towns.close"), b -> onClose(), f.right() - 12 - 60, f.bottom() - 10 - Tidepool.BUTTON_H, 60).theme(T));
        scroll = Math.min(scroll, maxScroll());
    }

    /** The words with the money's name in them, where they leave room for it. */
    private static Component named(Component c) {
        return c.getString().contains("[money]") ? Component.literal(Tidepool.named(c.getString())).withStyle(c.getStyle()) : c;
    }

    private void send(String action) {
        PacketDistributor.sendToServer(new CityTalkActionPayload(talk.entity(), action));
        if (action.endsWith(CityTalkPayload.CLOSES)) onClose();
    }

    private int bodyTop(Tidepool.Rect f) { return f.y() + TOP + 8 + said.size() * LINE + 8; }

    private int visibleNotes(Tidepool.Rect f) { return Math.max(1, (buttonsTop(f) - 6 - bodyTop(f)) / LINE); }

    private int maxScroll() { return Math.max(0, notes.size() - visibleNotes(frame())); }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.fit(font, getTitle().getString(), W - 60), f.cx(), f.y() + 2);

        // The speaker, following the cursor with its head and eyes.
        int fx0 = f.x() + 12, fy0 = f.y() + TOP, fx1 = fx0 + FIG_W, fy1 = f.bottom() - 10;
        T.card(g, fx0, fy0, FIG_W, fy1 - fy0);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(talk.entity()) instanceof CreatureEntity c && c.genome().isPresent()) {
            double cx = (fx0 + fx1) / 2.0, cy = fy0 + (fy1 - fy0) * 0.4;
            double lookYaw = Math.max(-0.6, Math.min(0.6, (mx - cx) / 150.0));
            double lookPitch = Math.max(-0.3, Math.min(0.3, (my - cy) / 200.0));
            float turn = (float) Math.max(-25, Math.min(25, (mx - cx) / 8.0));
            CreaturePortrait.draw(g, c.genome().get(), fx0 + 4, fy0 + 4, fx1 - 4, fy1 - (talk.feeling().isEmpty() ? 4 : 18), CreaturePortrait.FRONT - turn, 10, true,
                    new FaceInput(lookYaw, lookPitch, c.getUUID().hashCode(), false, false));
        }

        // How its city feels about your town, under the speaker; why is the tooltip.
        if (!talk.feeling().isEmpty()) {
            int fw = 12 + font.width(Tidepool.bandName(talk.relation()));
            CityBar.relation(g, font, (fx0 + fx1 - fw) / 2, fy1 - 14, talk.relation());
        }

        // The words, on a plain card so they read (the brick panel behind made them hard to).
        int tx = textX(f), tw = textW(f), ty = f.y() + TOP;
        int cardBottom = buttonsTop(f) - 2;
        T.card(g, tx, ty, tw, cardBottom - ty);
        int y = ty + 8;
        for (FormattedCharSequence line : said) {
            g.drawString(font, line, tx + 8, y, T.cardText(), false);
            y += LINE;
        }
        y += 4;
        if (!notes.isEmpty()) g.fill(tx + 8, y, tx + tw - 8, y + 1, T.cardMuted());
        y += 4;
        int end = Math.min(notes.size(), scroll + visibleNotes(f));
        for (int i = scroll; i < end; i++, y += LINE) g.drawString(font, notes.get(i), tx + 8, y, T.cardMuted(), false);
        if (maxScroll() > 0) Tidepool.right(g, font, (scroll + 1) + "-" + end + " / " + notes.size(), tx + tw - 6, cardBottom - 10, T.cardMuted(), false);

        for (var r : renderables) r.render(g, mx, my, pt);
        for (var h : hints.entrySet())
            if (h.getKey().isHovered() && !h.getValue().isEmpty()) T.tooltip(g, font, wrapped(h.getValue(), 190), mx, my, width, height);
        if (!talk.feeling().isEmpty() && mx >= fx0 && mx < fx1 && my >= fy1 - 18 && my < fy1) T.tooltip(g, font, talk.feeling(), mx, my, width, height);
    }

    private List<String> wrapped(String s, int w) {
        List<String> out = new ArrayList<>();
        for (var line : font.getSplitter().splitLines(s, w, net.minecraft.network.chat.Style.EMPTY)) out.add(line.getString());
        return out;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(dy)));
        return true;
    }
}

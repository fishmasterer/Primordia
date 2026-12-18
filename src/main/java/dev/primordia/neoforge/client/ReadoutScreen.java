package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.ReadoutPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A small read-only card for a list or status readout ({@code util.Notify.Readout}): who your citizens are, which
 * towns you've met, the festival menu. It replaces the walls of chat those used to be. Buttons inside a line (click
 * events) still work, shown in the skin's heading colour and underlined; other chat colours are dropped so the text
 * reads on the card. Scrolls with the wheel; Esc closes it.
 */
public class ReadoutScreen extends Screen {
    private static final int W = 300, H = 196, PAD = 12, LINE = 10;

    private final Theme T;
    private final List<Component> source;
    private List<FormattedCharSequence> lines = List.of();
    private int scroll;

    public ReadoutScreen(ReadoutPayload msg) {
        super(msg.title());
        this.T = skin(msg.skin());
        this.source = msg.lines();
    }

    public static void open(ReadoutPayload msg) {
        Minecraft.getInstance().setScreen(new ReadoutScreen(msg));
    }

    private static Theme skin(String name) {
        return switch (name) {
            case "hall" -> Theme.HALL;
            case "totem" -> Theme.CAMP;
            case "atlas" -> Theme.ATLAS;
            default -> Theme.JOURNAL;
        };
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component c : source) {
            List<FormattedCharSequence> split = font.split(recolour(c), W - PAD * 2);
            if (split.isEmpty()) out.add(FormattedCharSequence.EMPTY);
            out.addAll(split);
        }
        lines = out;
        scroll = Math.min(scroll, maxScroll());
    }

    /** The same text with chat colours dropped, and buttons (click events) in the heading colour, underlined. */
    private Component recolour(Component c) {
        MutableComponent out = Component.empty();
        c.visit((style, text) -> {
            Style s = style.withColor((net.minecraft.network.chat.TextColor) null);
            if (style.getClickEvent() != null) s = s.withColor(T.head() & 0xFFFFFF).withUnderlined(true);
            out.append(Component.literal(text).withStyle(s));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int top() { return frame().y() + 26; }

    private int visible() { return (frame().bottom() - 10 - top()) / LINE; }

    private int maxScroll() { return Math.max(0, lines.size() - visible()); }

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
        super.render(g, mx, my, pt);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.fit(font, getTitle().getString(), W - 60), f.cx(), f.y() + 2);
        int y = top();
        int end = Math.min(lines.size(), scroll + visible());
        for (int i = scroll; i < end; i++, y += LINE) g.drawString(font, lines.get(i), f.x() + PAD, y, T.text(), false);
        if (maxScroll() > 0) {
            String more = (scroll + 1) + "-" + end + " / " + lines.size();
            Tidepool.right(g, font, more, f.right() - PAD, f.bottom() - 11, T.muted(), false);
        }
        Style hover = styleAt(mx, my);
        if (hover != null) g.renderComponentHoverEffect(font, hover, mx, my);
    }

    private Style styleAt(double mx, double my) {
        Tidepool.Rect f = frame();
        int i = scroll + (int) Math.floor((my - top()) / LINE);
        if (my < top() || i < scroll || i >= Math.min(lines.size(), scroll + visible())) return null;
        int x = (int) mx - (f.x() + PAD);
        if (x < 0) return null;
        return font.getSplitter().componentStyleAtWidth(lines.get(i), x);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        Style s = styleAt(mx, my);
        if (button == 0 && s != null && s.getClickEvent() != null && handleComponentClicked(s)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(dy) * 3));
        return true;
    }
}

package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenAxis;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.IntPredicate;

/**
 * One row of pictures in thin frames along the foot of a screen, in the thin style ({@link Fine}). It runs past the edge and scrolls: with the
 * wheel, or by going from card to card with the arrow keys or a stick while it is in focus. Cards may stand under headings.
 */
public final class CardRow extends AbstractWidget {
    /**
     * A card.
     *
     * @param key   what its picture is kept under
     * @param name  for those who have it read out
     * @param head  the heading it stands under, or ""
     * @param pip   whether it has a gold mark in its corner
     * @param mark  a few letters in its corner, or ""
     */
    public record Card(Object key, String name, String head, boolean locked, boolean pip, Pictures.Painter painter, String mark) {
        public Card(Object key, String name, String head, boolean locked, boolean pip, Pictures.Painter painter) {
            this(key, name, head, locked, pip, painter, "");
        }
    }

    /** What a screen hears of it. */
    public interface Host {
        /** A press on a card, or a choice of the one in focus; the mouse is where it was pressed. */
        void press(int card, double mouseX, double mouseY);

        /** The arrow keys or a stick went to a card. */
        void step(int card);
    }

    private static final int BETWEEN = 8, BACK = 0x96160E0B, HEAD = 14, NAME = 11;
    private static final int DIM = 0xFFC9B894;
    private final int wide, high, gap;
    private final Pictures pictures;
    private final Host host;
    private final IntPredicate chosen;
    private List<Card> cards = List.of();
    private double[] at = {};
    private double fx, fy, room, scroll, to;
    /** The card the keys are at, and whether they were used last, and not the mouse. */
    private int focus;
    private boolean keys;
    private boolean named;

    /** Cards {@code wide} by {@code high} fine pixels; {@code chosen} says which has the gold frame. */
    public CardRow(int wide, int high, int gap, Pictures pictures, IntPredicate chosen, Host host) {
        super(0, 0, 0, 0, Component.empty());
        this.wide = wide;
        this.high = high;
        this.gap = gap;
        this.pictures = pictures;
        this.chosen = chosen;
        this.host = host;
    }

    /** With each card's name on it, under its picture. */
    public CardRow named() {
        named = true;
        return this;
    }

    /** Puts it at a place in fine pixels, from there to the right edge of a screen {@code screen} wide. */
    public CardRow at(double x, double y, double screen) {
        fx = x;
        fy = y;
        room = screen - x;
        double unit = 1 / Fine.from(1);
        setX((int) Math.floor(x * unit));
        setY((int) Math.floor(y * unit));
        setWidth((int) Math.ceil(room * unit));
        setHeight((int) Math.ceil(high * unit));
        limit();
        return this;
    }

    /** Other cards. {@code from} is the one that is shown first of all, or -1 to stay where it is. */
    public void show(List<Card> all, int from) {
        cards = List.copyOf(all);
        at = new double[cards.size()];
        double x = 0;
        for (int i = 0; i < at.length; i++) {
            if (i > 0) x += wide + gap + (cards.get(i).head().equals(cards.get(i - 1).head()) ? 0 : BETWEEN);
            at[i] = x;
        }
        if (from >= 0) {
            focus = from;
            to = scroll = 0;
            see(from);
            scroll = to;
        }
        focus = Math.clamp(focus, 0, Math.max(0, at.length - 1));
        limit();
    }

    public int focus() {
        return focus;
    }

    public int size() {
        return cards.size();
    }

    private double most() {
        return at.length == 0 ? 0 : Math.max(0, at[at.length - 1] + wide + 9 - room);
    }

    private void limit() {
        to = Math.clamp(to, 0, most());
        scroll = Math.clamp(scroll, 0, most());
    }

    /** Scrolls until a card can be seen, with some of the next. */
    private void see(int i) {
        if (i < 0 || i >= at.length || room <= 0) return;
        double spare = wide * 0.6;
        if (at[i] - spare < to) to = at[i] - spare;
        else if (at[i] + wide + spare > to + room) to = at[i] + wide + spare - room;
        limit();
    }

    /** Goes so many cards along. Returns whether there was one. */
    public boolean step(int by) {
        int next = focus + by;
        if (next < 0 || next >= at.length) return false;
        focus = next;
        keys = true;
        see(focus);
        host.step(focus);
        return true;
    }

    /** The card under the mouse, or -1. */
    public int over(double mouseX, double mouseY) {
        double x = Fine.from(mouseX) - fx + scroll, y = Fine.from(mouseY) - fy;
        if (y < 0 || y >= high) return -1;
        for (int i = 0; i < at.length; i++) if (x >= at[i] && x < at[i] + wide) return i;
        return -1;
    }

    /** Where a card begins on the screen, in fine pixels. */
    public double left(int i) {
        return fx + at[i] - scroll;
    }

    /** Where a card is on the screen, in its own pixels: x, y, across and down. Scrolls to it. */
    public int[] box(int i) {
        see(i);
        double unit = 1 / Fine.from(1);
        return new int[]{(int) (left(i) * unit), (int) (fy * unit), (int) Math.ceil(wide * unit), (int) Math.ceil(high * unit)};
    }

    // ---- input ----------------------------------------------------------------------------------------------------

    /** Its cards can be pressed left of where it begins too, once it is scrolled. */
    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return active && visible && over(mouseX, mouseY) >= 0;
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY) {
        return isMouseOver(mouseX, mouseY);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        focus = over(mouseX, mouseY);
        keys = false;
        host.press(focus, mouseX, mouseY);
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sideways, double by) {
        double y = Fine.from(mouseY);
        if (!visible || y < fy - HEAD || y > fy + high + 9 || most() == 0) return false;
        to -= (by + sideways) * (wide + gap) * 1.5;
        limit();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!active || !visible || at.length == 0 || !CommonInputs.selected(key)) return false;
        host.press(focus, getX(), getY());
        return true;
    }

    /** While it is in focus the arrow keys and a stick go along it, and up or down leaves it. */
    @Nullable
    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent e) {
        if (isFocused() && e instanceof FocusNavigationEvent.ArrowNavigation a && a.direction().getAxis() == ScreenAxis.HORIZONTAL) {
            step(a.direction() == ScreenDirection.RIGHT ? 1 : -1);
            return ComponentPath.leaf(this);
        }
        return at.length == 0 ? null : super.nextFocusPath(e);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        scroll += (to - scroll) * 0.35;
        if (Math.abs(to - scroll) < 0.25) scroll = to;
        int hot = over(mouseX, mouseY), tall = named ? high - NAME : high; // the picture's share of a card
        try (Fine f = Fine.open(g)) {
            for (int i = 0; i < at.length; i++) {
                double x = left(i);
                if (x + wide < 0 || x > fx + room) continue;
                Card c = cards.get(i);
                f.box(x, fy, wide, high, BACK);
                g.flush();
                pictures.draw(g, c.key(), (int) Math.round(x + wide / 2.0), (int) Math.round(fy + tall / 2.0), Math.min(wide, tall) - 2, c.painter());
                if (c.locked()) f.box(x, fy, wide, high, 0xA0160E0B);
                f.frame(chosen.test(i) ? "on" : i == hot || keys && isFocused() && i == focus ? "hot" : "", x, fy, wide, high);
                if (named) f.say(Component.literal(Tidepool.fit(Tidepool.font(), c.name(), wide - 4)), x + wide / 2.0, fy + high - NAME, c.locked() ? DIM : 0xFFFFFAEA, 0.5);
                if (!c.mark().isEmpty()) f.say(Component.literal(c.mark()), x + 3, fy + 3, DIM, 0);
                if (c.locked()) f.icon("lock", x + wide - 9, fy + tall - 9);
                if (c.pip()) f.sprite("pip_gold", x + wide - 7, fy + 3, 8, 10);
            }
            // A heading stays in sight for as long as any of its cards does.
            for (int i = 0; i < at.length; i++) {
                String head = cards.get(i).head();
                if (head.isEmpty() || i > 0 && cards.get(i - 1).head().equals(head)) continue;
                int last = i;
                while (last + 1 < at.length && cards.get(last + 1).head().equals(head)) last++;
                double end = left(last) + wide, x = Math.min(Math.max(left(i), fx), end - Tidepool.font().width(head));
                if (end > fx && x < fx + room) f.say(Component.literal(head), x, fy - HEAD, Fine.NEWS, 0);
            }
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        if (focus < cards.size()) out.add(NarratedElementType.TITLE, Component.literal(cards.get(focus).name()));
    }
}

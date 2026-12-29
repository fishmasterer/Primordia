package dev.primordia.neoforge.client.ui;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What stands on one of a screen's panels, in the thin style ({@link Fine}): words, rows, pictures and buttons, one under the other or side by side.
 * It scrolls when there is more than there is room for. The mouse, the arrow keys and a stick all go over the same items. Lay it out anew by
 * {@link #clear} and then adding to it from the top; it keeps its place.
 */
public final class Board extends AbstractWidget implements dev.primordia.neoforge.client.Slides {
    public static final int WHITE = 0xFFFFFAEA, SOFT = 0xFFC9B894, GOLD = Fine.NEWS;
    private static final ResourceLocation PLANKS = ResourceLocation.withDefaultNamespace("textures/block/dark_oak_planks.png");

    public interface Painter {
        /** Draws an item with its corner at x, y; {@code hot} while it is pointed at or in focus. */
        void draw(Fine f, double x, double y, double wide, boolean hot);
    }

    public interface Press {
        /** The mouse is where it was pressed, in the screen's own pixels. */
        void press(double mouseX, double mouseY);
    }

    public interface Drag {
        /** Where on the item the mouse is, 0 to 1 across and down. */
        void to(double across, double down);
    }

    /** One of the things on it, where it is and what a press on it does. */
    public static final class Item {
        final double x, y, wide, high;
        final String name;
        final Painter painter;
        /** What it stands for, for the screen. */
        @Nullable public Object key;
        @Nullable private Press press;
        @Nullable private Drag drag;
        @Nullable public String tip;

        private Item(double x, double y, double wide, double high, String name, Painter painter) {
            this.x = x;
            this.y = y;
            this.wide = wide;
            this.high = high;
            this.name = name;
            this.painter = painter;
        }

        public Item press(@Nullable Press p) {
            press = p;
            return this;
        }

        public Item press(Runnable p) {
            press = (mx, my) -> p.run();
            return this;
        }

        public Item drag(Drag d) {
            drag = d;
            return this;
        }

        public Item key(Object k) {
            key = k;
            return this;
        }

        public Item tip(@Nullable String s) {
            tip = s;
            return this;
        }
    }

    private final List<Item> items = new ArrayList<>();
    private double fx, fy, wide, high, scroll, to;
    /** Where the next item goes. */
    private double down;
    private int focus = -1;
    private boolean keys;
    @Nullable private Item held;
    @Nullable private Object shown;

    public Board() {
        super(0, 0, 0, 0, Component.empty());
    }

    /** Puts it at a place, all in fine pixels. */
    public Board at(double x, double y, double wide, double high) {
        fx = x;
        fy = y;
        this.wide = wide;
        this.high = Math.max(10, high);
        double unit = 1 / Fine.from(1);
        setX((int) Math.floor(x * unit));
        setY((int) Math.floor(y * unit));
        setWidth((int) Math.ceil(wide * unit));
        setHeight((int) Math.ceil(this.high * unit));
        return this;
    }

    public void clear() {
        items.clear();
        down = 0;
        held = null;
    }

    /** Scrolled to its top, with nothing in focus. */
    public void top() {
        scroll = to = 0;
        focus = -1;
        shown = null;
    }

    // ---- putting things on it -------------------------------------------------------------------------------------

    public double wide() {
        return wide;
    }

    /** Where the next line begins. */
    public double down() {
        return down;
    }

    public void gap(double by) {
        down += by;
    }

    /** At a place of its own; the next line begins no higher than its foot. */
    public Item put(double x, double y, double wide, double high, String name, Painter painter) {
        Item i = new Item(x, y, wide, high, name, painter);
        items.add(i);
        down = Math.max(down, y + high);
        return i;
    }

    /** A whole line. */
    public Item line(double high, String name, Painter painter) {
        return put(0, down, wide, high, name, painter);
    }

    /** A heading, with something at its other end. */
    public void head(String text, String right, int colour) {
        line(12, text, (f, x, y, w, hot) -> {
            f.say(Component.literal(text), x, y, GOLD, 0);
            f.say(Component.literal(right), x + w, y, colour, 1);
        });
    }

    /** What something is called and how much of it there is. */
    public Item row(String name, String value, int colour) {
        return line(10.5, name + " " + value, (f, x, y, w, hot) -> {
            f.say(Component.literal(name), x, y, SOFT, 0);
            f.say(Component.literal(Tidepool.fit(Tidepool.font(), value, (int) (w - Tidepool.font().width(name) - 6))), x + w, y, colour, 1);
        });
    }

    /** Words, over as many lines as they take. */
    public void words(String text, int colour) {
        List<String> lines = split(text, wide);
        line(lines.size() * 10 + 1, text, (f, x, y, w, hot) -> {
            for (int i = 0; i < lines.size(); i++) f.say(Component.literal(lines.get(i)), x, y + i * 10, colour, 0);
        });
    }

    public static List<String> split(String s, double room) {
        List<String> out = new ArrayList<>();
        for (String part : s.split("\n"))
            for (var l : Tidepool.font().getSplitter().splitLines(part, (int) Math.max(20, room), net.minecraft.network.chat.Style.EMPTY)) out.add(l.getString());
        return out;
    }

    public static double buttonWide(String text) {
        return Tidepool.font().width(text) + 15;
    }

    /** A bone button with its corner here. */
    public Item button(String text, double x, double y, boolean on, Runnable run) {
        int w = (int) buttonWide(text);
        Item i = put(x, y, w, Fine.PLAQUE_H + 1, text, (f, ax, ay, aw, hot) -> {
            f.plaque(!on ? "off" : hot ? "hot" : "", ax, ay, w);
            f.ink(Component.literal(text), ax + w / 2.0, ay + 3.5, 0.5);
        });
        return on ? i.press(() -> {
            Tidepool.click();
            run.run();
        }) : i;
    }

    /** Buttons side by side, over as many lines as they take: a word, what it does, and if there is more to say of it a tip, by turns. */
    public void buttons(Object... of) {
        double x = 0, y = down;
        for (int i = 0; i < of.length; i += 2) {
            String text = (String) of[i];
            if (x > 0 && x + buttonWide(text) > wide) {
                x = 0;
                y += Fine.PLAQUE_H + 4;
            }
            Item made = button(text, x, y, true, (Runnable) of[i + 1]);
            if (i + 2 < of.length && of[i + 2] instanceof String tip && (i + 3 == of.length || of[i + 3] instanceof String)) {
                made.tip(tip);
                i++;
            }
            x += buttonWide(text) + 5;
        }
    }

    // ---- what a screen asks of it ---------------------------------------------------------------------------------

    private double most() {
        return Math.max(0, down - high);
    }

    /** What is under the mouse, or null. */
    @Nullable
    public Item over(double mouseX, double mouseY) {
        double x = Fine.from(mouseX) - fx, y = Fine.from(mouseY) - fy;
        if (!visible || x < -3 || x > wide + 3 || y < 0 || y >= high) return null;
        // What was put on last lies on top.
        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            if (x >= it.x - 2 && x < it.x + it.wide + 2 && y + scroll >= it.y && y + scroll < it.y + it.high && (it.press != null || it.drag != null || it.tip != null || it.key != null)) return it;
        }
        return null;
    }

    /** What has the keys, or null. */
    @Nullable
    public Item focused() {
        return isFocused() && keys && focus >= 0 && focus < items.size() ? items.get(focus) : null;
    }

    /** Where the item for this is on the screen, in its own pixels: x, y, across and down; or null where it isn't in sight. Scrolls to it the first time. */
    @Nullable
    public int[] box(Object key) {
        for (int i = 0; i < items.size(); i++) if (key.equals(items.get(i).key)) {
            Item it = items.get(i);
            if (!key.equals(shown)) see(it);
            shown = key;
            if (it.y + it.high / 2 < scroll || it.y + it.high / 2 > scroll + high) return null;
            double unit = 1 / Fine.from(1);
            return new int[]{(int) ((fx + it.x) * unit), (int) ((fy + it.y - scroll) * unit), (int) Math.ceil(it.wide * unit), (int) Math.ceil(it.high * unit)};
        }
        return null;
    }

    /** Presses what has the keys. Returns whether there was something to press. */
    public boolean pressFocused() {
        Item i = focused();
        if (i == null || i.press == null) return false;
        double unit = 1 / Fine.from(1);
        i.press.press((fx + i.x + i.wide / 2) * unit, (fy + i.y + i.high / 2 - scroll) * unit);
        return true;
    }

    /** Gives the first thing that can be pressed the keys. */
    public void first() {
        keys = true;
        if (focus >= 0 && focus < items.size() && items.get(focus).press != null) return;
        for (int i = 0; i < items.size(); i++) if (items.get(i).press != null) {
            focus = i;
            return;
        }
    }

    private void see(Item i) {
        if (i.y - 6 < to) to = i.y - 6;
        else if (i.y + i.high + 6 > to + high) to = i.y + i.high + 6 - high;
        to = Math.clamp(to, 0, most());
    }

    // ---- input ----------------------------------------------------------------------------------------------------

    @Override
    protected boolean clicked(double mouseX, double mouseY) {
        return active && visible && isMouseOver(mouseX, mouseY);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        keys = false;
        Item i = over(mouseX, mouseY);
        if (i == null) return;
        focus = items.indexOf(i);
        if (i.drag != null) {
            held = i;
            drag(mouseX, mouseY);
        } else if (i.press != null) i.press.press(mouseX, mouseY);
    }

    private void drag(double mouseX, double mouseY) {
        held.drag.to(Math.clamp((Fine.from(mouseX) - fx - held.x) / held.wide, 0, 1), Math.clamp((Fine.from(mouseY) - fy + scroll - held.y) / held.high, 0, 1));
    }

    /** What is there to be dragged is, and the rest is swiped. */
    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        Item i = over(x, y);
        return i != null && i.drag != null ? dev.primordia.core.phone.Finger.Slide.DRAG : dev.primordia.core.phone.Finger.Slide.WHEEL;
    }

    /** Whether something on it is being dragged. */
    public boolean dragging() {
        return held != null;
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dx, double dy) {
        if (held != null) drag(mouseX, mouseY);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        held = null;
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager sounds) {}

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sideways, double by) {
        if (!isMouseOver(mouseX, mouseY)) return false;
        to = Math.clamp(to - by * 32, 0, most());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        return active && visible && CommonInputs.selected(key) && pressFocused();
    }

    /** The arrow keys and a stick go to the nearest thing that way, and past the last of them leave it. */
    @Nullable
    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent e) {
        if (!active || !visible || items.stream().noneMatch(i -> i.press != null)) return null;
        if (!isFocused() || !(e instanceof FocusNavigationEvent.ArrowNavigation a)) {
            if (isFocused()) return null;
            first();
            return ComponentPath.leaf(this);
        }
        if (!keys || focus < 0 || focus >= items.size()) {
            first();
            return ComponentPath.leaf(this);
        }
        Item here = items.get(focus);
        boolean across = a.direction() == ScreenDirection.LEFT || a.direction() == ScreenDirection.RIGHT;
        int way = a.direction().isPositive() ? 1 : -1, best = -1;
        double least = 1e9, hx = here.x + here.wide / 2, hy = here.y + here.high / 2;
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            if (it.press == null || it == here) continue;
            double dx = it.x + it.wide / 2 - hx, dy = it.y + it.high / 2 - hy, on = (across ? dx : dy) * way, off = Math.abs(across ? dy : dx);
            if (on < 2 || across && off > here.high) continue;
            double far = on + off * (across ? 4 : 0.5);
            if (far < least) {
                least = far;
                best = i;
            }
        }
        if (best < 0) return null;
        focus = best;
        see(items.get(best));
        return ComponentPath.leaf(this);
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    /** The steel-edged board of dark planks that a panel is, its inside at this place. */
    public static void planks(Fine f, double x, double y, double wide, double high) {
        f.box(x - 3, y - 3, wide + 6, high + 6, 0xFF0E0A09);
        f.box(x - 2, y - 2, wide + 4, high + 4, 0xFF736B6E);
        f.box(x - 2, y - 2, wide + 4, 0.5, 0xFF968D90);
        f.box(x - 0.5, y - 0.5, wide + 1, high + 1, 0xFF0E0A09);
        GuiGraphics g = f.g;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.setColor(0.34f, 0.31f, 0.31f, 1);
        g.blit(PLANKS, 0, 0, 0, 0, 0, (int) Math.round(wide), (int) Math.round(high), 16, 16);
        g.setColor(1, 1, 1, 1);
        g.pose().popPose();
        for (double a : new double[]{x - 1.5, x + wide + 0.5}) for (double b : new double[]{y - 1.5, y + high + 0.5}) f.box(a, b, 1, 1, 0xFFD8B070);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        to = Math.clamp(to, 0, most());
        scroll += (to - scroll) * 0.4;
        if (Math.abs(to - scroll) < 0.25) scroll = to;
        Item hot = held != null ? held : isMouseOver(mouseX, mouseY) ? over(mouseX, mouseY) : null, at = focused();
        double unit = 1 / Fine.from(1);
        g.flush();
        g.enableScissor((int) Math.floor((fx - 4) * unit), (int) Math.floor(fy * unit), (int) Math.ceil((fx + wide + 4) * unit), (int) Math.ceil((fy + high) * unit));
        try (Fine f = Fine.open(g)) {
            for (Item i : items) {
                double y = fy + i.y - scroll;
                if (y + i.high < fy || y > fy + high) continue;
                i.painter.draw(f, fx + i.x, y, i.wide, i.press != null && (i == hot || i == at));
            }
        }
        g.flush();
        g.disableScissor();
        if (most() > 0) try (Fine f = Fine.open(g)) {
            double share = high / down, long_ = Math.max(14, high * share), top = fy + (high - long_) * scroll / most();
            f.box(fx + wide + 4, fy, 1.5, high, 0x60000000);
            f.box(fx + wide + 4, top, 1.5, long_, 0xFFC8B18A);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        if (focus >= 0 && focus < items.size()) out.add(NarratedElementType.TITLE, Component.literal(items.get(focus).name));
    }
}

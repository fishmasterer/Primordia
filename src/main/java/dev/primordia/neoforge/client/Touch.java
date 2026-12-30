package dev.primordia.neoforge.client;

import dev.primordia.core.phone.Finger;
import dev.primordia.core.phone.Finger.Slide;
import dev.primordia.core.phone.TouchWords;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What playing by touch changes in the game's own screens (docs/phone.md). While a phone is connected a finger taps, swipes, drags and holds ({@link Finger}), a
 * tap a little beside a button still presses it, what a mouse would show by resting there shows while the finger rests, and hints speak of taps and of the
 * phone's buttons. With no phone nothing here does anything.
 */
@EventBusSubscriber(modid = dev.primordia.neoforge.Primordia.MODID, value = Dist.CLIENT)
public final class Touch {
    private Touch() {}

    /** How long a finger rests before what it is on is told, and how close two taps are to be a double one, in milliseconds. */
    private static final long READ = 260, TWICE = 350;
    /** How far beside a button, in GUI pixels, a tap still means it: with something else there, and with nothing. */
    private static final double BESIDE = 4, NEAR = 10;
    /** What counts as a button, and not as a list. */
    private static final int BUTTON_HIGH = 26;

    /** For pictures: as if a phone were connected. */
    static boolean shown;
    static TouchWords.Scheme scheme = TouchWords.Scheme.CROSSHAIR;
    /** Whether this phone passes on a finger on the state's `card`, whatever its scheme. */
    static boolean card;

    /** The screen that is touched, and the finger on it. */
    @Nullable private static Screen on;
    private static final Finger finger = new Finger(new OnScreen());
    private static long since;
    /** Whether what is under the pointer is told although no finger is there, after a hold or a tap on something that only tells. */
    private static boolean telling;
    private static boolean shift, sliding;
    @Nullable private static Slot tapped;
    private static long tappedAt;

    /** Whether the game is played by touch now. */
    public static boolean on() {
        return shown || PhoneBridge.connected();
    }

    /** Whether a second press on something that asks twice is meant, this long after the first: two quick taps of a finger are one. */
    public static boolean meant(long after) {
        return !on() || after >= 800;
    }

    /** Whether a tap stands for one with Shift held ({@link Slides#holdIsShift}). */
    public static boolean shift() {
        return shift;
    }

    /** Whether the press the screen hears now is the start of a slide, so that it need not pick what lies under it. */
    public static boolean sliding() {
        return sliding;
    }

    /** Whether to keep quiet about what is under the pointer: the finger may only be tapping it, or is gone. */
    public static boolean quiet() {
        if (!on() || shown) return false;
        return finger.down() ? !finger.resting() || Util.getMillis() - since < READ : !telling;
    }

    // ---- words ------------------------------------------------------------------------------------------------------

    private static final Map<String, String> SAID = new ConcurrentHashMap<>();
    private static TouchWords.Scheme saidFor = scheme;

    /** The game's words as somebody with a phone reads them. */
    public static String words(String key, String words) {
        if (words == null || !key.contains("primordia") || !on()) return words;
        if (saidFor != scheme) {
            SAID.clear();
            saidFor = scheme;
        }
        return SAID.computeIfAbsent(key, k -> TouchWords.say(k, words, scheme));
    }

    /** What the phone's button for a key says. */
    public static String label(KeyMapping k) {
        String now = PhoneButtons.label(k);
        return now != null ? now : TouchWords.label(k.getName(), Component.translatable(k.getName()).getString());
    }

    private static final java.util.Set<String> KEYS = java.util.Set.of("Esc", "Del", "Tab", "PgUp", "PgDn", "Shift", "Ctrl", "Enter", "1 2 3 4");

    /** Whether the picture of a key is worth drawing: there are no letters on a phone, but its buttons have names. */
    public static boolean noKey(String letter) {
        return on() && (letter.length() < 3 ? !letter.equals("<") && !letter.equals(">") : KEYS.contains(letter));
    }

    // ---- fingers ----------------------------------------------------------------------------------------------------

    /** A new screen has not been touched yet. */
    private static void look(Screen s) {
        if (on == s) return;
        on = s;
        finger.forget();
        telling = false;
        tapped = null;
    }

    static void down(Screen s, double x, double y) {
        look(s);
        telling = false;
        since = Util.getMillis();
        finger.down(x, y);
    }

    static void move(Screen s, double x, double y) {
        look(s);
        finger.move(x, y);
    }

    static void up(Screen s, double x, double y) {
        look(s);
        finger.up(x, y);
        if (Minecraft.getInstance().screen == s && !carries(s, x, y)) park(s);
    }

    /** What was just taken up from a slot is seen over the finger's place, and not on the slot as if it were still there. */
    static boolean carries(Screen s, double x, double y) {
        if (!(s instanceof AbstractContainerScreen<?> c) || c.getMenu().getCarried().isEmpty()) return false;
        PhoneBridge.point(x, y - 12);
        return true;
    }

    static void cancel(Screen s) {
        look(s);
        finger.cancel();
        if (Minecraft.getInstance().screen == s) park(s);
    }

    /** A finger held still, which the phone sends as the right button. */
    static boolean held(Screen s) {
        look(s);
        telling = true;
        return s instanceof Slides w && w.holdIsShift();
    }

    /** The same on a screen where it stands for Shift. */
    static void heldTap(Screen s, double x, double y) {
        shift = true;
        try {
            tap(s, x, y);
        } finally {
            shift = false;
        }
        telling = true;
    }

    /** A finger that is gone points at nothing: the pointer waits just over the screen, or in a wheel's middle. */
    private static void park(Screen s) {
        if (telling || s instanceof Slides w && w.keepsPointer()) return;
        PhoneBridge.point(s.width / 2.0, s instanceof PadWheel ? s.height / 2.0 : -30);
    }

    /** A new screen opens with no finger on it. */
    static void opened(Screen s) {
        look(s);
        park(s);
    }

    /** A click as a mouse would make it, with its release. True if the screen did something with it. */
    static boolean click(Screen s, double x, double y, int button) {
        boolean[] did = {false};
        Screen.wrapScreenError(() -> {
            s.mouseMoved(x, y);
            did[0] = press(s, x, y, button);
        }, "touch mouseClicked", s.getClass().getCanonicalName());
        // As with a mouse, what comes up is told of the release even if the press opened it.
        Screen now = Minecraft.getInstance().screen;
        if (now == s) release(s, x, y, button);
        return did[0] || now != s;
    }

    static boolean press(Screen s, double x, double y, int button) {
        if (ClientHooks.onScreenMouseClickedPre(s, x, y, button)) return true;
        return ClientHooks.onScreenMouseClickedPost(s, x, y, button, s.mouseClicked(x, y, button));
    }

    static void release(Screen s, double x, double y, int button) {
        Screen.wrapScreenError(() -> {
            if (!ClientHooks.onScreenMouseReleasedPre(s, x, y, button)) ClientHooks.onScreenMouseReleasedPost(s, x, y, button, s.mouseReleased(x, y, button));
        }, "touch mouseReleased", s.getClass().getCanonicalName());
    }

    private static void tap(Screen s, double x, double y) {
        if (s instanceof AbstractContainerScreen<?> c && twice(c, x, y)) return;
        double[] at = Slides.covered(s, x, y) ? null : beside(s, x, y, BESIDE);
        if (at == null && s instanceof PadWheel) at = new double[] {x, y};
        if (at != null) {
            click(s, at[0], at[1], 0);
            return;
        }
        if (click(s, x, y, 0)) return;
        at = beside(s, x, y, NEAR);
        if (at != null) click(s, at[0], at[1], 0);
        else telling = true; // nothing to press: perhaps it has something to tell
    }

    /** Where the nearest button is touched that lies within {@code reach} of a place, or null. */
    @Nullable
    private static double[] beside(Screen s, double x, double y, double reach) {
        double[] best = null;
        double near = reach;
        for (GuiEventListener l : s.children()) {
            if (!(l instanceof AbstractWidget w) || !w.visible || !w.active || w.getHeight() > BUTTON_HIGH) continue;
            double px = Math.clamp(x, w.getX() + 1, Math.max(w.getX() + 1, w.getX() + w.getWidth() - 1)), py = Math.clamp(y, w.getY() + 1, Math.max(w.getY() + 1, w.getY() + w.getHeight() - 1));
            double d = Math.hypot(px - x, py - y);
            if (d <= near && w.isMouseOver(px, py)) {
                near = d;
                best = new double[] {px, py};
            }
        }
        return best;
    }

    /** The second of two quick taps on a slot sends its stack across, as Shift and a click do. The first took it up, so it is put back first. */
    private static boolean twice(AbstractContainerScreen<?> c, double x, double y) {
        Slot slot = c.getSlotUnderMouse();
        long now = Util.getMillis();
        boolean again = slot != null && slot == tapped && now - tappedAt < TWICE;
        tapped = again ? null : slot;
        tappedAt = now;
        if (!again) return false;
        var carried = c.getMenu().getCarried();
        if (!carried.isEmpty() && slot.hasItem() && !net.minecraft.world.item.ItemStack.isSameItemSameComponents(carried, slot.getItem())) return false;
        if (!carried.isEmpty()) ((dev.primordia.neoforge.mixin.ContainerScreenInvoker) c).primordia$slotClicked(slot, slot.index, 0, ClickType.PICKUP);
        if (slot.hasItem()) ((dev.primordia.neoforge.mixin.ContainerScreenInvoker) c).primordia$slotClicked(slot, slot.index, 0, ClickType.QUICK_MOVE);
        return true;
    }

    /** What a finger does on the screen that is up. */
    private static final class OnScreen implements Finger.Screen {
        private double startX, startY;
        /** A stack is dragged from a slot to where the finger is lifted. */
        private boolean stack;

        @Override
        public Slide slide(double x, double y, double dx, double dy) {
            Screen s = on;
            if (s instanceof PadWheel) return Slide.POINT;
            for (GuiEventListener l : s.children()) {
                if (!l.isMouseOver(x, y)) continue;
                if (l instanceof Slides w) return w.slide(x, y, dx, dy);
                if (l instanceof AbstractSliderButton) return Slide.DRAG;
            }
            if (s instanceof Slides w) return w.slide(x, y, dx, dy);
            if (s instanceof AbstractContainerScreen<?> c && c.getSlotUnderMouse() != null && (c.getSlotUnderMouse().hasItem() || !c.getMenu().getCarried().isEmpty())) return Slide.DRAG;
            return Slide.WHEEL;
        }

        @Override
        public void tap(double x, double y) {
            Touch.tap(on, x, y);
        }

        @Override
        public void press(double x, double y) {
            startX = x;
            startY = y;
            stack = on instanceof AbstractContainerScreen<?> c && c.getMenu().getCarried().isEmpty();
            Screen s = on;
            sliding = true;
            try {
                Screen.wrapScreenError(() -> {
                    s.mouseMoved(x, y);
                    Touch.press(s, x, y, 0);
                }, "touch mouseClicked", s.getClass().getCanonicalName());
            } finally {
                sliding = false;
            }
        }

        @Override
        public void drag(double x, double y, double dx, double dy) {
            Screen s = on;
            Screen.wrapScreenError(() -> {
                s.mouseMoved(x, y);
                if (!ClientHooks.onScreenMouseDragPre(s, x, y, 0, dx, dy) && !s.mouseDragged(x, y, 0, dx, dy)) ClientHooks.onScreenMouseDragPost(s, x, y, 0, dx, dy);
            }, "touch mouseDragged", s.getClass().getCanonicalName());
        }

        @Override
        public void release(double x, double y) {
            Screen s = on;
            Touch.release(s, x, y, 0);
            if (!stack || !(s instanceof AbstractContainerScreen<?> c) || c.getMenu().getCarried().isEmpty() || Minecraft.getInstance().screen != s) return;
            // Taken up by this drag: it is put down where the finger leaves, or back if there is no slot for it.
            Slot from = slot(c, startX, startY), to = slot(c, x, y);
            if (to == null || !to.mayPlace(c.getMenu().getCarried())) to = from;
            if (to != null) ((dev.primordia.neoforge.mixin.ContainerScreenInvoker) c).primordia$slotClicked(to, to.index, 0, ClickType.PICKUP);
            if (from != null && !c.getMenu().getCarried().isEmpty()) ((dev.primordia.neoforge.mixin.ContainerScreenInvoker) c).primordia$slotClicked(from, from.index, 0, ClickType.PICKUP);
        }

        @Override
        public void wheel(double x, double y, int by) {
            PhoneBridge.wheel(on, x, y, 0, by);
        }
    }

    @Nullable
    private static Slot slot(AbstractContainerScreen<?> c, double x, double y) {
        double sx = x - c.getGuiLeft(), sy = y - c.getGuiTop();
        for (Slot s : c.getMenu().slots) if (s.isActive() && sx >= s.x - 1 && sx < s.x + 17 && sy >= s.y - 1 && sy < s.y + 17) return s;
        return null;
    }

    // ---- what rests under the finger ----------------------------------------------------------------------------------

    /** Where a box of words goes beside a finger, so that the hand is not over it: above it, or beside it at the top of the screen. */
    public static int[] clear(int x, int y, int wide, int high, int screenWide, int screenHigh) {
        int top = y - high - 16, left = x - wide / 2;
        if (top < 2) {
            top = Math.clamp(y - high / 2, 2, Math.max(2, screenHigh - 2 - high));
            left = x > screenWide / 2 ? x - wide - 24 : x + 24;
        }
        return new int[] {Math.clamp(left, 2, Math.max(2, screenWide - 2 - wide)), top};
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void tooltip(RenderTooltipEvent.Pre e) {
        if (!on()) return;
        if (quiet()) e.setCanceled(true);
        else e.setY(Math.max(12, e.getY() - 18));
    }
}

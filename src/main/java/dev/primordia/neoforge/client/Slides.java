package dev.primordia.neoforge.client;

import dev.primordia.core.phone.Finger;
import dev.primordia.neoforge.client.ui.Fine;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;

/**
 * A screen or widget where a finger's slide is more than a swipe over a list (docs/phone.md, "A finger on a screen"): a map that moves, a ship that turns, a
 * slider. Without it a slide turns the wheel. Nobody asks but {@link Touch}: a mouse works as ever.
 */
public interface Slides {
    /** What a slide does that begins there and sets off {@code dx} across and {@code dy} down, in GUI pixels. */
    Finger.Slide slide(double x, double y, double dx, double dy);

    /** Whether holding a finger still is a tap with Shift, and not the right button. */
    default boolean holdIsShift() { return false; }

    /** Whether the pointer stays where the finger was lifted, as something follows it. */
    default boolean keepsPointer() { return false; }

    /** Whether something of the screen's own is there, so that the picture behind is not what a finger there means. */
    static boolean covered(ContainerEventHandler screen, double x, double y) {
        for (GuiEventListener w : screen.children()) if (w.isMouseOver(x, y)) return true;
        return false;
    }

    /** For a picture that a drag turns, down to {@code foot} fine pixels: its buttons and lists are swiped as everywhere. */
    static Finger.Slide picture(ContainerEventHandler screen, double x, double y, double foot) {
        return Fine.from(y) < foot && !covered(screen, x, y) ? Finger.Slide.DRAG : Finger.Slide.WHEEL;
    }
}

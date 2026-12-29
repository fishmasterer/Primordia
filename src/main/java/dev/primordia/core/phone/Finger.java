package dev.primordia.core.phone;

/**
 * One finger on a screen (docs/phone.md, "A finger on a screen"). A mouse says at once whether it presses; a finger only shows by what it does next whether it was
 * a tap, a drag or a swipe over a list. So nothing is pressed when it comes down: a tap presses where it came down once it is lifted, and what a slide means is
 * asked of the screen when it begins. Distances are GUI pixels.
 */
public final class Finger {
    /** How far a finger may slip and still tap, and how far it goes for each notch of the wheel. */
    public static final double SLIP = 5, NOTCH = 13;

    /** What a slide does: moves what is under it, turns the wheel over it, only points until it is lifted, or nothing. */
    public enum Slide { DRAG, WHEEL, POINT, NONE }

    public interface Screen {
        /** What a slide from there means that sets off {@code dx} across and {@code dy} down. */
        Slide slide(double x, double y, double dx, double dy);

        void tap(double x, double y);

        /** The start of a drag, its steps, and its end. */
        void press(double x, double y);

        void drag(double x, double y, double dx, double dy);

        void release(double x, double y);

        /** The wheel over a place, one notch: 1 is up, as with a mouse. */
        void wheel(double x, double y, int by);
    }

    private final Screen screen;
    private boolean down;
    private double fromX, fromY, x, y, rest;
    /** What it does, or null while it may still be a tap. */
    private Slide slide;
    private boolean across;

    public Finger(Screen screen) {
        this.screen = screen;
    }

    /** Whether a finger is on the screen. */
    public boolean down() {
        return down;
    }

    /** Whether it may still be a tap. */
    public boolean resting() {
        return down && slide == null;
    }

    public void down(double px, double py) {
        if (down) cancel();
        down = true;
        slide = null;
        rest = 0;
        fromX = x = px;
        fromY = y = py;
    }

    public void move(double px, double py) {
        if (!down) return;
        double dx = px - x, dy = py - y;
        if (slide == null) {
            dx = px - fromX;
            dy = py - fromY;
            if (Math.hypot(dx, dy) <= SLIP) {
                x = px;
                y = py;
                return;
            }
            across = Math.abs(dx) > Math.abs(dy);
            slide = screen.slide(fromX, fromY, dx, dy);
            if (slide == Slide.DRAG) screen.press(fromX, fromY);
        }
        x = px;
        y = py;
        switch (slide) {
            case DRAG -> screen.drag(x, y, dx, dy);
            case WHEEL -> {
                rest += across ? dx : dy;
                // A list goes with the finger: up or to the left shows what comes after.
                for (; Math.abs(rest) >= NOTCH; rest -= Math.signum(rest) * NOTCH) screen.wheel(fromX, fromY, (int) Math.signum(rest));
            }
            default -> {}
        }
    }

    public void up(double px, double py) {
        if (!down) return;
        move(px, py);
        down = false;
        if (slide == null) screen.tap(fromX, fromY);
        else if (slide == Slide.DRAG) screen.release(x, y);
        else if (slide == Slide.POINT) screen.tap(x, y);
    }

    /** It turned out to be something else: nothing is tapped, and what was dragged is let go where it is. */
    public void cancel() {
        if (!down) return;
        down = false;
        if (slide == Slide.DRAG) screen.release(x, y);
    }

    /** The screen under it is gone: nothing more comes of it. */
    public void forget() {
        down = false;
    }
}

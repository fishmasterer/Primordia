package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.WhistleRules;

/**
 * A wheel screen that a controller can point at (the order wheel, the job wheel, the action wheel). The mouse points
 * as before; a stick pushed past half way points instead, and keeps pointing there when it springs back, so the held
 * button can be let go after the stick. Moving the mouse hands pointing back to it.
 */
public interface PadWheel {
    /** A stick's direction, x right and y down, each from -1 to 1. Small pushes are ignored. */
    void padAim(float x, float y);

    /** Give what is pointed at (nothing if nothing is) and close. */
    void padConfirm();

    /** The bumpers: the next of whatever else there is to pick, or with -1 the one before. */
    default void padStep(int by) {}

    /** The top button: the rest of what the wheel holds, where that is more than fits at once. */
    default void padMore() {}

    /** The phone's button that opened the wheel is let go ({@link Touch}): gives what the finger slid to, and stays open if it slid nowhere. */
    default void touchLetGo() {
        if (touchPoints()) padConfirm();
    }

    /** Whether anything is pointed at that letting go would give. */
    boolean touchPoints();

    /** Pointing state shared by the wheels. */
    final class Aim {
        private static final float PUSH = 0.5f;
        private float x, y;
        private boolean pad;
        private double lastMouseX = Double.NaN, lastMouseY = Double.NaN;

        public void stick(float sx, float sy) {
            if (sx * sx + sy * sy < PUSH * PUSH) return;
            x = sx;
            y = sy;
            pad = true;
        }

        /** The wedge under the stick if it last pointed, else under the mouse. */
        public int wedge(double mouseX, double mouseY, int cx, int cy, int n, int dead) {
            if (!Double.isNaN(lastMouseX) && (Math.abs(mouseX - lastMouseX) > 2 || Math.abs(mouseY - lastMouseY) > 2)) pad = false;
            if (Double.isNaN(lastMouseX) || !pad) {
                lastMouseX = mouseX;
                lastMouseY = mouseY;
            }
            if (pad) return WhistleRules.wedge(x * 100, y * 100, n, dead);
            return WhistleRules.wedge(mouseX - cx, mouseY - cy, n, dead);
        }
    }
}

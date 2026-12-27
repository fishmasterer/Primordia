package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.api.bind.InputBindingSupplier;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.primordia.neoforge.client.PadWheel;
import net.minecraft.client.gui.screens.Screen;

/**
 * The order, job and action wheels on a controller: either stick points (whichever is pushed further), and the wheel
 * gives what is pointed at when the button that opened it is let go, or on A. B closes it with nothing, as on any
 * screen. The bumpers and the top button turn what a wheel shows, for those with more than fits.
 */
final class WheelScreenProcessor<T extends Screen & PadWheel> extends ScreenProcessor<T> {
    private final InputBindingSupplier held;
    private boolean sawHeld;

    WheelScreenProcessor(T screen, InputBindingSupplier held) {
        super(screen);
        this.held = held;
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        super.onControllerUpdate(controller);
        float lx = ControlifyBindings.GUI_NAVI_RIGHT.on(controller).analogueNow() - ControlifyBindings.GUI_NAVI_LEFT.on(controller).analogueNow();
        float ly = ControlifyBindings.GUI_NAVI_DOWN.on(controller).analogueNow() - ControlifyBindings.GUI_NAVI_UP.on(controller).analogueNow();
        float rx = ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT.on(controller).analogueNow() - ControlifyBindings.GUI_SECONDARY_NAVI_LEFT.on(controller).analogueNow();
        float ry = ControlifyBindings.GUI_SECONDARY_NAVI_DOWN.on(controller).analogueNow() - ControlifyBindings.GUI_SECONDARY_NAVI_UP.on(controller).analogueNow();
        if (rx * rx + ry * ry > lx * lx + ly * ly) screen.padAim(rx, ry);
        else screen.padAim(lx, ly);

        if (held != null) {
            var binding = held.onOrNull(controller);
            if (binding != null) {
                if (binding.digitalNow()) sawHeld = true;
                else if (sawHeld) {
                    sawHeld = false;
                    screen.padConfirm();
                }
            }
        }
    }

    /** The sticks point; they don't move focus (a wheel has no widgets). */
    @Override
    protected boolean handleComponentNavOverride(ControllerEntity controller) {
        return true;
    }

    @Override
    protected void handleTabNavigation(ControllerEntity controller) {
        if (ControlifyBindings.GUI_NEXT_TAB.on(controller).justPressed()) screen.padStep(1);
        else if (ControlifyBindings.GUI_PREV_TAB.on(controller).justPressed()) screen.padStep(-1);
    }

    @Override
    protected boolean handleComponentButtonOverride(ControllerEntity controller) {
        if (ControlifyBindings.GUI_PRESS.on(controller).justPressed()) {
            playClackSound();
            screen.padConfirm();
            return true;
        }
        if (ControlifyBindings.GUI_ABSTRACT_ACTION_2.on(controller).justPressed()) {
            screen.padMore();
            return true;
        }
        return super.handleComponentButtonOverride(controller);
    }
}

package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.isxander.controlify.utils.HoldRepeatHelper;
import dev.isxander.controlify.virtualmouse.VirtualMouseHandler;
import dev.primordia.neoforge.client.JournalScreen;
import org.lwjgl.glfw.GLFW;

/**
 * The journal is driven by keys, so a controller just presses those: left stick or d-pad left and right along the shelf, up and
 * down through the lessons or a page's groups, bumpers for the words, right stick to move an open group or read a lesson on. A
 * opens the search result, or presses the page's main button; X types, in the search box or your note. B closes, as on any
 * screen, and View brings the pointer for the rest.
 */
final class JournalScreenProcessor extends ScreenProcessor<JournalScreen> {
    private final HoldRepeatHelper rows = new HoldRepeatHelper(10, 3);
    private final HoldRepeatHelper page = new HoldRepeatHelper(6, 2);
    private boolean typing;

    JournalScreenProcessor(JournalScreen screen) {
        super(screen);
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        if (typing) { // this runs again only once the keys on the screen are gone
            typing = false;
            screen.padTyped();
        }
        super.onControllerUpdate(controller);
    }

    private void type(ControllerEntity controller) {
        if (!PadTyping.allowed(controller)) return;
        typing = true;
        PadTyping.open(screen);
    }

    @Override
    protected boolean handleComponentButtonOverride(ControllerEntity controller) {
        if (ControlifyBindings.GUI_ABSTRACT_ACTION_1.on(controller).justPressed() && PadTyping.allowed(controller) && screen.padType()) {
            type(controller);
            return true;
        }
        return ControlifyBindings.GUI_PRESS.on(controller).justPressed() && screen.padPress() || super.handleComponentButtonOverride(controller);
    }

    @Override
    protected void handleScreenVMouse(ControllerEntity controller, VirtualMouseHandler pointer) {
        super.handleScreenVMouse(controller, pointer);
        if (PadTyping.clicked(controller) && minecraft.screen == screen && screen.padTypes(PadTyping.mouseX(), PadTyping.mouseY())) type(controller);
    }

    @Override
    protected void handleComponentNavigation(ControllerEntity controller) {
        var up = ControlifyBindings.GUI_NAVI_UP.on(controller);
        var down = ControlifyBindings.GUI_NAVI_DOWN.on(controller);
        if (rows.shouldAction(up)) { press(GLFW.GLFW_KEY_UP, 0); rows.onNavigate(); }
        else if (rows.shouldAction(down)) { press(GLFW.GLFW_KEY_DOWN, 0); rows.onNavigate(); }
        // Left and right move along a row of the species grid.
        var left = ControlifyBindings.GUI_NAVI_LEFT.on(controller);
        var right = ControlifyBindings.GUI_NAVI_RIGHT.on(controller);
        if (rows.shouldAction(left)) { press(GLFW.GLFW_KEY_LEFT, 0); rows.onNavigate(); }
        else if (rows.shouldAction(right)) { press(GLFW.GLFW_KEY_RIGHT, 0); rows.onNavigate(); }

        var pageUp = ControlifyBindings.GUI_SECONDARY_NAVI_UP.on(controller);
        var pageDown = ControlifyBindings.GUI_SECONDARY_NAVI_DOWN.on(controller);
        if (page.shouldAction(pageUp)) { press(GLFW.GLFW_KEY_PAGE_UP, 0); page.onNavigate(); }
        else if (page.shouldAction(pageDown)) { press(GLFW.GLFW_KEY_PAGE_DOWN, 0); page.onNavigate(); }
    }

    @Override
    protected void handleTabNavigation(ControllerEntity controller) {
        if (ControlifyBindings.GUI_NEXT_TAB.on(controller).justPressed()) press(GLFW.GLFW_KEY_TAB, 0);
        else if (ControlifyBindings.GUI_PREV_TAB.on(controller).justPressed()) press(GLFW.GLFW_KEY_TAB, GLFW.GLFW_MOD_SHIFT);
    }

    private void press(int key, int mods) {
        screen.keyPressed(key, 0, mods);
        playFocusChangeSound();
    }
}

package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.isxander.controlify.screenop.keyboard.InputTarget;
import dev.isxander.controlify.screenop.keyboard.KeyboardLayouts;
import dev.isxander.controlify.screenop.keyboard.KeyboardOverlayScreen;
import dev.primordia.neoforge.client.JournalScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/** Controlify's keys on the screen, where it doesn't bring them up itself: for a box clicked with the pointer, and in the Journal, which has no box. */
final class PadTyping {
    private PadTyping() {}

    /** Whether the pointer clicked just now. */
    static boolean clicked(ControllerEntity controller) {
        return Controlify.instance().virtualMouseHandler().isVirtualMouseEnabled() && ControlifyBindings.VMOUSE_LCLICK.on(controller).justPressed();
    }

    static double mouseX() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
    }

    static double mouseY() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
    }

    /** After the pointer has done its work this tick: a click into a box to type in brings the keys up. */
    static void afterClick(ScreenProcessor<?> on, ControllerEntity controller) {
        if (clicked(controller) && Minecraft.getInstance().screen == on.screen && on.screen.getFocused() instanceof EditBox box && box.isMouseOver(mouseX(), mouseY()))
            on.tryOpenKeyboard(controller, box);
    }

    static boolean allowed(ControllerEntity controller) {
        return controller.settings().generic.keyboard.showOnScreenKeyboard;
    }

    static void open(JournalScreen journal) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new KeyboardOverlayScreen(journal, KeyboardLayouts.simple(), new InputTarget() {
            @Override
            public boolean supportsCharInput() {
                return true;
            }

            @Override
            public boolean acceptChar(char c, int modifiers) {
                return journal.charTyped(c, modifiers);
            }

            @Override
            public boolean supportsKeyCodeInput() {
                return true;
            }

            @Override
            public boolean acceptKeyCode(int key, int scan, int modifiers) {
                return journal.keyPressed(key, scan, modifiers);
            }
        }, KeyboardOverlayScreen.aboveOrBelowWidgetPositioner((int) (journal.width * 0.8f), (int) (journal.height * 0.4f), 2, () -> {
            var r = journal.padTypeBox();
            return new ScreenRectangle(r.x(), r.y(), r.w(), r.h());
        })));
    }
}

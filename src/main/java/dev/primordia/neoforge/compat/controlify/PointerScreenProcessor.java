package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.isxander.controlify.virtualmouse.VirtualMouseBehaviour;
import dev.isxander.controlify.virtualmouse.VirtualMouseHandler;
import net.minecraft.client.gui.screens.Screen;

/**
 * Screens whose rows, cards, map markers or mounts are clicked rather than focused (the Atlas, the galaxy map, the
 * town, team, envoy and Totem lists, the workshops): Controlify's virtual mouse turns on by itself when they open, so
 * the left stick moves a pointer, A clicks, X right-clicks and the right stick scrolls. The d-pad snaps the pointer
 * between buttons, and a click into a box to type in brings up the keys. Without this, a controller could reach their buttons but not their lists.
 */
final class PointerScreenProcessor extends ScreenProcessor<Screen> {
    PointerScreenProcessor(Screen screen) {
        super(screen);
    }

    @Override
    protected void handleScreenVMouse(ControllerEntity controller, VirtualMouseHandler pointer) {
        super.handleScreenVMouse(controller, pointer);
        PadTyping.afterClick(this, controller);
    }

    @Override
    public VirtualMouseBehaviour virtualMouseBehaviour() {
        return VirtualMouseBehaviour.ENABLED;
    }
}

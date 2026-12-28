package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.primordia.neoforge.client.DockScreen;

/** The dock on a controller, as the Yard is: the left stick goes along the ships and up to the words, the right one round the ship, and the triggers zoom. */
final class DockScreenProcessor extends ScreenProcessor<DockScreen> {
    DockScreenProcessor(DockScreen screen) {
        super(screen);
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        super.onControllerUpdate(controller);
        if (Controlify.instance().virtualMouseHandler().isVirtualMouseEnabled()) return;
        float x = ShipEditorScreenProcessor.axis(ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_LEFT.on(controller));
        float y = ShipEditorScreenProcessor.axis(ControlifyBindings.GUI_SECONDARY_NAVI_DOWN.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_UP.on(controller));
        if (x != 0 || y != 0) screen.turn(x * 5, y * 3);
        if (PrimordiaControlify.editorZoomIn == null) return;
        float z = ShipEditorScreenProcessor.axis(PrimordiaControlify.editorZoomIn.on(controller), PrimordiaControlify.editorZoomOut.on(controller));
        if (z != 0) screen.near(1 + z * 0.04);
    }
}

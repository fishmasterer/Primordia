package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.primordia.neoforge.client.YardScreen;

/**
 * The Yard on a controller. Its cards and words are plain widgets: the left stick goes along the row of cards and up to the words,
 * and A presses. The bumpers go from list to list, the right stick goes round the vehicle and the triggers zoom.
 */
final class YardScreenProcessor extends ScreenProcessor<YardScreen> {
    YardScreenProcessor(YardScreen screen) {
        super(screen);
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        super.onControllerUpdate(controller);
        if (ControlifyBindings.GUI_NEXT_TAB.on(controller).justPressed()) screen.padTab(1);
        else if (ControlifyBindings.GUI_PREV_TAB.on(controller).justPressed()) screen.padTab(-1);
        if (Controlify.instance().virtualMouseHandler().isVirtualMouseEnabled()) return;
        float x = ShipEditorScreenProcessor.axis(ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_LEFT.on(controller));
        float y = ShipEditorScreenProcessor.axis(ControlifyBindings.GUI_SECONDARY_NAVI_DOWN.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_UP.on(controller));
        if (x != 0 || y != 0) screen.turn(x * 5, y * 3);
        if (PrimordiaControlify.editorZoomIn == null) return;
        float z = ShipEditorScreenProcessor.axis(PrimordiaControlify.editorZoomIn.on(controller), PrimordiaControlify.editorZoomOut.on(controller));
        if (z != 0) screen.near(1 + z * 0.04);
    }
}

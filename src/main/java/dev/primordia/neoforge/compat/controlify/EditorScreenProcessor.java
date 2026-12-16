package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.api.bind.InputBinding;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.primordia.neoforge.client.editor.EditorScreen;
import net.minecraft.client.gui.components.AbstractSliderButton;
import org.lwjgl.glfw.GLFW;

/**
 * Body editor on a controller. The panels are vanilla widgets, so the left stick / d-pad moves between them, A presses,
 * and the right stick nudges a focused slider (all Controlify's own handling). On top of that:
 * <ul>
 *   <li>Right stick turns and tilts the preview (when no slider is focused); triggers zoom.</li>
 *   <li>Bumpers select the previous / next part, as clicking it in the preview would.</li>
 *   <li>X undoes, Y redoes, left stick click deletes the selected part or vertebra.</li>
 *   <li>Test pen: left stick walks, A jumps, B leaves the pen (instead of closing the editor).</li>
 * </ul>
 * Dragging the sculpt handles still needs a pointer: Controlify's virtual mouse (View/Back by default) works for that.
 */
final class EditorScreenProcessor extends ScreenProcessor<EditorScreen> {
    private static final float DEAD = 0.15f;

    EditorScreenProcessor(EditorScreen screen) {
        super(screen);
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        super.onControllerUpdate(controller);
        if (Controlify.instance().virtualMouseHandler().isVirtualMouseEnabled()) {
            screen.padWalk(0, 0, false);
            return;
        }
        boolean pen = screen.inTestPen();

        if (pen || !(screen.getFocused() instanceof AbstractSliderButton)) {
            float x = axis(ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_LEFT.on(controller));
            float y = axis(ControlifyBindings.GUI_SECONDARY_NAVI_DOWN.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_UP.on(controller));
            if (x != 0 || y != 0) screen.padOrbit(x * 5, y * 3);
        }
        if (PrimordiaControlify.editorZoomIn != null) {
            float z = axis(PrimordiaControlify.editorZoomIn.on(controller), PrimordiaControlify.editorZoomOut.on(controller));
            if (z != 0) screen.padZoom(1 + z * 0.04);
        }

        if (pen) {
            float fwd = axis(ControlifyBindings.GUI_NAVI_UP.on(controller), ControlifyBindings.GUI_NAVI_DOWN.on(controller));
            float turn = axis(ControlifyBindings.GUI_NAVI_LEFT.on(controller), ControlifyBindings.GUI_NAVI_RIGHT.on(controller));
            screen.padWalk((int) Math.signum(fwd), (int) Math.signum(turn), ControlifyBindings.GUI_PRESS.on(controller).digitalNow());
            return;
        }
        screen.padWalk(0, 0, false);
        if (ControlifyBindings.GUI_NEXT_TAB.on(controller).justPressed()) screen.padCycleSelection(1);
        else if (ControlifyBindings.GUI_PREV_TAB.on(controller).justPressed()) screen.padCycleSelection(-1);
        if (ControlifyBindings.GUI_ABSTRACT_ACTION_1.on(controller).justPressed()) screen.padUndo();
        else if (ControlifyBindings.GUI_ABSTRACT_ACTION_2.on(controller).justPressed()) screen.padRedo();
        else if (ControlifyBindings.GUI_ABSTRACT_ACTION_3.on(controller).justPressed()) screen.keyPressed(GLFW.GLFW_KEY_DELETE, 0, 0);
    }

    /** In the test pen the sticks drive the creature, not the focus, and B leaves the pen. */
    @Override
    protected boolean handleComponentNavOverride(ControllerEntity controller) {
        return screen.inTestPen() || super.handleComponentNavOverride(controller);
    }

    @Override
    protected boolean handleComponentButtonOverride(ControllerEntity controller) {
        if (screen.inTestPen()) {
            if (ControlifyBindings.GUI_BACK.on(controller).justPressed()) {
                playClackSound();
                screen.padLeaveTestPen();
            }
            return true;
        }
        return super.handleComponentButtonOverride(controller);
    }

    /** Positive minus negative analogue, with a small dead zone. */
    private static float axis(InputBinding positive, InputBinding negative) {
        float v = positive.analogueNow() - negative.analogueNow();
        return Math.abs(v) < DEAD ? 0 : v;
    }
}

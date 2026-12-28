package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.api.bind.InputBinding;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.isxander.controlify.utils.HoldRepeatHelper;
import dev.isxander.controlify.virtualmouse.VirtualMouseHandler;
import dev.primordia.neoforge.client.ShipEditorScreen;
import org.lwjgl.glfw.GLFW;

/**
 * The Shipyard on a controller, with no pointer. All its words are plain widgets, so the left stick goes from one to the next
 * and A presses. On top of that:
 * <ul>
 *   <li>Bumpers go from place to place on the Shipyard: the left stick goes over what is on the panel, A opens or takes up what it is on, and on a list left and
 *       right turn a part to another mark of its line. On a Workshop they go from shelf to shelf, and the stick from card to card. B goes one step back.</li>
 *   <li>With a module in the hand the left stick moves it from place to place on the ship, A puts it down and B lets go.
 *       X turns it and Y flips it.</li>
 *   <li>The right stick turns the ship, the triggers zoom, and the d-pad goes up and down the decks.</li>
 *   <li>With empty hands X undoes and Y redoes. A click of the left stick takes off what is picked.</li>
 * </ul>
 * Controlify's virtual mouse still works for the rest: picking on the ship and drawing a box.
 */
final class ShipEditorScreenProcessor extends ScreenProcessor<ShipEditorScreen> {
    private static final float DEAD = 0.15f;
    private final HoldRepeatHelper steps = new HoldRepeatHelper(8, 3);

    ShipEditorScreenProcessor(ShipEditorScreen screen) {
        super(screen);
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        super.onControllerUpdate(controller);
        if (Controlify.instance().virtualMouseHandler().isVirtualMouseEnabled()) return;
        float x = axis(ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_LEFT.on(controller));
        float y = axis(ControlifyBindings.GUI_SECONDARY_NAVI_DOWN.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_UP.on(controller));
        if (x != 0 || y != 0) screen.padOrbit(x * 5, y * 3);
        if (PrimordiaControlify.editorZoomIn != null) {
            float z = axis(PrimordiaControlify.editorZoomIn.on(controller), PrimordiaControlify.editorZoomOut.on(controller));
            if (z != 0) screen.padZoom(1 + z * 0.04);
        }
        if (PrimordiaControlify.deckUp != null) {
            if (PrimordiaControlify.deckUp.on(controller).justPressed()) screen.padDeck(1);
            else if (PrimordiaControlify.deckDown.on(controller).justPressed()) screen.padDeck(-1);
        }
        if (ControlifyBindings.GUI_NEXT_TAB.on(controller).justPressed()) screen.padGroup(1);
        else if (ControlifyBindings.GUI_PREV_TAB.on(controller).justPressed()) screen.padGroup(-1);
        boolean one = ControlifyBindings.GUI_ABSTRACT_ACTION_1.on(controller).justPressed(), two = ControlifyBindings.GUI_ABSTRACT_ACTION_2.on(controller).justPressed();
        if (one || two) {
            if (screen.padHolds()) screen.keyPressed(one ? GLFW.GLFW_KEY_R : GLFW.GLFW_KEY_F, 0, 0);
            else screen.padUndo(two);
        } else if (ControlifyBindings.GUI_ABSTRACT_ACTION_3.on(controller).justPressed()) screen.keyPressed(GLFW.GLFW_KEY_DELETE, 0, 0);
    }

    @Override
    protected void handleScreenVMouse(ControllerEntity controller, VirtualMouseHandler pointer) {
        super.handleScreenVMouse(controller, pointer);
        PadTyping.afterClick(this, controller);
    }

    /** With a module in the hand the stick moves it, and on the list left and right turn a part to another mark. */
    @Override
    protected boolean handleComponentNavOverride(ControllerEntity controller) {
        int dx = 0, dy = 0;
        if (steps.shouldAction(ControlifyBindings.GUI_NAVI_UP.on(controller))) dy = -1;
        else if (steps.shouldAction(ControlifyBindings.GUI_NAVI_DOWN.on(controller))) dy = 1;
        else if (steps.shouldAction(ControlifyBindings.GUI_NAVI_LEFT.on(controller))) dx = -1;
        else if (steps.shouldAction(ControlifyBindings.GUI_NAVI_RIGHT.on(controller))) dx = 1;
        if (screen.padHolds()) {
            if (dx != 0 || dy != 0) {
                screen.padMove(dx, dy);
                steps.onNavigate();
                playFocusChangeSound();
            }
            return true;
        }
        if (dx != 0 && screen.padMark(dx)) {
            steps.onNavigate();
            playFocusChangeSound();
            return true;
        }
        return super.handleComponentNavOverride(controller);
    }

    @Override
    protected boolean handleComponentButtonOverride(ControllerEntity controller) {
        boolean press = ControlifyBindings.GUI_PRESS.on(controller).justPressed();
        if (screen.padHolds()) {
            if (press) screen.padPlace();
            else if (ControlifyBindings.GUI_BACK.on(controller).justPressed()) screen.padLetGo();
            return true;
        }
        if (ControlifyBindings.GUI_BACK.on(controller).justPressed() && screen.padBack()) return true;
        return press && screen.padPick() || super.handleComponentButtonOverride(controller);
    }

    /** Positive minus negative analogue, with a small dead zone. */
    static float axis(InputBinding positive, InputBinding negative) {
        float v = positive.analogueNow() - negative.analogueNow();
        return Math.abs(v) < DEAD ? 0 : v;
    }
}

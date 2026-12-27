package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.bind.InputBinding;
import dev.isxander.controlify.api.bind.InputBindingSupplier;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Body editor on a controller:
 * <ul>
 *   <li>Left stick moves along the shelf and A puts on the part it is at. Triggers change the group, bumpers go between
 *       Build, Paint and Test.</li>
 *   <li>Right stick turns and tilts the creature; the left stick or d-pad up and down zooms.</li>
 *   <li>X undoes, a click of the left stick redoes, Y goes to the tools for the selected or newest part and back.</li>
 *   <li>Among the tools and the colours the left stick moves between the controls, as on any screen (Controlify's own handling).</li>
 *   <li>Test pen: left stick walks, A jumps, B leaves the pen (instead of closing the editor).</li>
 * </ul>
 * Dragging the sculpt handles still needs a pointer: Controlify's virtual mouse works for that.
 */
final class EditorScreenProcessor extends ScreenProcessor<EditorScreen> {
    private static final float DEAD = 0.15f;
    /** Ticks the stick is held along the shelf before it runs, and then ticks a tile. */
    private static final int RUN_AFTER = 7, RUN_EVERY = 2;

    private int heldDir, heldFor;

    EditorScreenProcessor(EditorScreen screen) {
        super(screen);
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        boolean pointing = Controlify.instance().virtualMouseHandler().isVirtualMouseEnabled();
        // Before the buttons: the shelf must know that the controller points before one puts something on.
        screen.padInUse(!pointing && ControlifyApi.get().currentInputMode().isController(), keys());
        super.onControllerUpdate(controller);
        if (pointing) {
            screen.padWalk(0, 0, false);
            return;
        }
        boolean pen = screen.inTestPen(), shelf = screen.padOnShelf();

        if (pen || shelf || !(screen.getFocused() instanceof AbstractSliderButton)) {
            float x = axis(ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_LEFT.on(controller));
            float y = axis(ControlifyBindings.GUI_SECONDARY_NAVI_DOWN.on(controller), ControlifyBindings.GUI_SECONDARY_NAVI_UP.on(controller));
            if (x != 0 || y != 0) screen.padOrbit(x * 5, y * 3);
        }
        if (ControlifyBindings.GUI_NEXT_TAB.on(controller).justPressed()) screen.padMode(1);
        else if (ControlifyBindings.GUI_PREV_TAB.on(controller).justPressed()) screen.padMode(-1);

        float up = axis(ControlifyBindings.GUI_NAVI_UP.on(controller), ControlifyBindings.GUI_NAVI_DOWN.on(controller));
        float right = axis(ControlifyBindings.GUI_NAVI_RIGHT.on(controller), ControlifyBindings.GUI_NAVI_LEFT.on(controller));
        if (screen.inTestPen()) {
            screen.padWalk((int) Math.signum(up), (int) Math.signum(-right), ControlifyBindings.GUI_PRESS.on(controller).digitalNow());
            return;
        }
        screen.padWalk(0, 0, false);
        if (screen.padOnShelf()) onShelf(controller, right, up);
        if (ControlifyBindings.GUI_ABSTRACT_ACTION_1.on(controller).justPressed()) screen.padUndo();
        else if (ControlifyBindings.GUI_ABSTRACT_ACTION_2.on(controller).justPressed()) screen.padTools();
        else if (ControlifyBindings.GUI_ABSTRACT_ACTION_3.on(controller).justPressed()) screen.padRedo();
    }

    /** One tile a push along the shelf, then a steady run while the stick is held. */
    private void onShelf(ControllerEntity controller, float right, float up) {
        int dir = Math.abs(right) < 0.5f || Math.abs(right) < Math.abs(up) ? 0 : (int) Math.signum(right);
        heldFor = dir == 0 || dir != heldDir ? 0 : heldFor + 1;
        if (dir != 0 && (dir != heldDir || heldFor > RUN_AFTER && heldFor % RUN_EVERY == 0)) {
            screen.padStep(dir);
            playFocusChangeSound();
        }
        heldDir = dir;
        if (dir == 0 && Math.abs(up) > 0.5f) screen.padZoom(1 + up * 0.04);
        if (PrimordiaControlify.editorZoomIn == null) return;
        if (PrimordiaControlify.editorZoomIn.on(controller).justPressed()) screen.padGroup(1);
        else if (PrimordiaControlify.editorZoomOut.on(controller).justPressed()) screen.padGroup(-1);
    }

    /** What the buttons do now, each with its picture. */
    private List<Component> keys() {
        List<Component> out = new ArrayList<>();
        if (!screen.inTestPen()) key(out, ControlifyBindings.GUI_PRESS, screen.padOnShelf() ? "put_on" : "press");
        key(out, ControlifyBindings.GUI_BACK, "back");
        if (screen.padOnShelf() || screen.padInTools()) {
            key(out, ControlifyBindings.GUI_ABSTRACT_ACTION_1, "undo");
            key(out, ControlifyBindings.GUI_ABSTRACT_ACTION_2, screen.padInTools() ? "shelf" : "tools");
        }
        if (screen.padOnShelf() && PrimordiaControlify.editorZoomIn != null) key(out, PrimordiaControlify.editorZoomIn, "group");
        key(out, ControlifyBindings.GUI_NEXT_TAB, "mode");
        return out;
    }

    private static void key(List<Component> out, InputBindingSupplier binding, String does) {
        PrimordiaControlify.glyph(binding).ifPresent(g -> out.add(Component.empty().append(g).append(" " + Tidepool.tr("editor.pad." + does))));
    }

    /** On the shelf and in the test pen the sticks are the editor's own; anywhere else they move the focus as on any screen. */
    @Override
    protected boolean handleComponentNavOverride(ControllerEntity controller) {
        return screen.inTestPen() || screen.padOnShelf() || super.handleComponentNavOverride(controller);
    }

    @Override
    protected boolean handleComponentButtonOverride(ControllerEntity controller) {
        boolean back = ControlifyBindings.GUI_BACK.on(controller).justPressed();
        if (screen.inTestPen()) {
            if (back) {
                playClackSound();
                screen.padLeaveTestPen();
            }
            return true;
        }
        if (screen.padInTools() && back) {
            playClackSound();
            screen.padTools();
            return true;
        }
        if (screen.padOnShelf() && ControlifyBindings.GUI_PRESS.on(controller).justPressed()) {
            screen.padPutOn();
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

package dev.primordia.neoforge.compat.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.bind.InputBindingSupplier;
import dev.isxander.controlify.bindings.ControlifyBindings;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.primordia.neoforge.client.editor.ShapeScreen;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** The Shape view on a controller: bumpers change the piece, X the kind of blade, Y tries it on the post, the right stick makes the piece bigger or smaller. */
final class ShapeScreenProcessor extends ScreenProcessor<ShapeScreen> {
    private int held;

    ShapeScreenProcessor(ShapeScreen screen) {
        super(screen);
    }

    @Override
    public void onControllerUpdate(ControllerEntity controller) {
        super.onControllerUpdate(controller);
        boolean pointing = Controlify.instance().virtualMouseHandler().isVirtualMouseEnabled();
        screen.padInUse(!pointing && ControlifyApi.get().currentInputMode().isController(), keys());
        if (pointing) return;
        if (ControlifyBindings.GUI_NEXT_TAB.on(controller).justPressed()) screen.padTab(1);
        else if (ControlifyBindings.GUI_PREV_TAB.on(controller).justPressed()) screen.padTab(-1);
        else if (ControlifyBindings.GUI_ABSTRACT_ACTION_1.on(controller).justPressed()) screen.padKind();
        else if (ControlifyBindings.GUI_ABSTRACT_ACTION_2.on(controller).justPressed()) screen.padTry();
        float x = ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT.on(controller).analogueNow() - ControlifyBindings.GUI_SECONDARY_NAVI_LEFT.on(controller).analogueNow();
        held = Math.abs(x) < .5f ? 0 : held + 1;
        if (held > 0 && held % 2 == 1) screen.padSize((int) Math.signum(x));
    }

    private static List<Component> keys() {
        List<Component> out = new ArrayList<>();
        key(out, ControlifyBindings.GUI_PRESS, "press");
        key(out, ControlifyBindings.GUI_BACK, "back");
        key(out, ControlifyBindings.GUI_NEXT_TAB, "tab");
        key(out, ControlifyBindings.GUI_ABSTRACT_ACTION_1, "kind");
        key(out, ControlifyBindings.GUI_ABSTRACT_ACTION_2, "try");
        key(out, ControlifyBindings.GUI_SECONDARY_NAVI_RIGHT, "size");
        return out;
    }

    private static void key(List<Component> out, InputBindingSupplier binding, String does) {
        PrimordiaControlify.glyph(binding).ifPresent(g -> out.add(Component.empty().append(g).append(" " + Tidepool.tr("shape.pad." + does))));
    }
}

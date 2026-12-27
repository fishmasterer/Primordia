package dev.primordia.neoforge.mixin.controlify;

import dev.isxander.controlify.Controlify;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.primordia.neoforge.compat.controlify.SplitPads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Controlify turns to whichever controller was pressed last. With several windows open, each keeps its own ({@link SplitPads}). */
@Mixin(value = Controlify.class, remap = false)
public abstract class ControlifyMixin {
    @ModifyVariable(method = "setCurrentController", at = @At("HEAD"), argsOnly = true)
    private ControllerEntity primordia$ownPad(ControllerEntity wanted) {
        return SplitPads.choose((Controlify) (Object) this, wanted);
    }
}

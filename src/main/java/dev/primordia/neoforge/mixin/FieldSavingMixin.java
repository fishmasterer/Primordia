package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.civ.field.FieldLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/** Once it has unloaded what is due, a server looks through every chunk for one to save. A battlefield's are never saved, so that look, the last thing done there, is left out. */
@Mixin(ChunkMap.class)
public abstract class FieldSavingMixin {
    @Shadow @Final ServerLevel level;

    @Inject(method = "processUnloads", at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;values()Lit/unimi/dsi/fastutil/objects/ObjectCollection;"), cancellable = true)
    private void primordia$nothingToSave(BooleanSupplier hasTime, CallbackInfo ci) {
        if (level instanceof FieldLevel) ci.cancel();
    }
}

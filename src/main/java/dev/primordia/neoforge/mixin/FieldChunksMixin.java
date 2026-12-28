package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.civ.field.FieldLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A battlefield's few thousand chunks are left alone while nothing changes in them ({@link FieldLevel#still}). Its creatures are ticked elsewhere. */
@Mixin(ServerChunkCache.class)
public abstract class FieldChunksMixin {
    @Shadow @Final ServerLevel level;

    @Inject(method = "tickChunks", at = @At("HEAD"), cancellable = true)
    private void primordia$still(CallbackInfo ci) {
        if (level instanceof FieldLevel f && f.still()) ci.cancel();
    }
}

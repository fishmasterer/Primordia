package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.WorldTouch;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a finger holds something in the world, that is what is looked at, and not what the crosshair is on ({@link WorldTouch}). */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void primordia$finger(float partial, CallbackInfo ci) {
        WorldTouch.picked(partial);
    }
}

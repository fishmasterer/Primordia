package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.WorldTouch;
import dev.primordia.neoforge.client.ground.ShaderPack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While a finger holds something in the world, that is what is looked at, and not what the crosshair is on ({@link WorldTouch}). */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void primordia$finger(float partial, CallbackInfo ci) {
        WorldTouch.picked(partial);
    }

    /** Iris asks this of whoever looks on and tells the shader pack: so it learns how evenly the Deep is lit. The game asks only when they have the effect. */
    @Inject(method = "getNightVisionScale", at = @At("HEAD"), cancellable = true)
    private static void primordia$space(LivingEntity who, float partial, CallbackInfoReturnable<Float> cir) {
        float even = ShaderPack.evenLight(who);
        if (even >= 0) cir.setReturnValue(even);
    }
}

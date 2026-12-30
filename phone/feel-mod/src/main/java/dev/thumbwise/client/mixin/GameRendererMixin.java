package dev.thumbwise.client.mixin;

import dev.thumbwise.client.Fighting;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A tap in the world asks what is under it and then decides what a tap does, so a near miss has to count there already. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void thumbwise$near(float partial, CallbackInfo ci) { Fighting.looked(partial); }
}

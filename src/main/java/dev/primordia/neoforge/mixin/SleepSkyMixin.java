package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.moment.SleepSky;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While the player sleeps through a winter, their sky is the scene's: its stars are drawn as circles and its day is pale. */
@Mixin(ClientLevel.class)
public abstract class SleepSkyMixin {
    @Inject(method = "getStarBrightness", at = @At("RETURN"), cancellable = true)
    private void primordia$circles(float partial, CallbackInfoReturnable<Float> cir) {
        float k = SleepSky.stars(partial);
        if (k < 1) cir.setReturnValue(cir.getReturnValueF() * k);
    }

    @Inject(method = "getSkyDarken(F)F", at = @At("RETURN"), cancellable = true)
    private void primordia$starlit(float partial, CallbackInfoReturnable<Float> cir) {
        float k = SleepSky.starlight(partial);
        if (k > 0) cir.setReturnValue(Math.max(cir.getReturnValueF(), 0.5f * k));
    }

    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void primordia$pale(Vec3 at, float partial, CallbackInfoReturnable<Vec3> cir) {
        float k = SleepSky.pale(partial), night = SleepSky.starlight(partial);
        if (night > 0) cir.setReturnValue(cir.getReturnValue().lerp(SleepSky.NIGHT, night));
        if (k > 0) cir.setReturnValue(cir.getReturnValue().lerp(SleepSky.PALE, k * 0.75));
    }
}

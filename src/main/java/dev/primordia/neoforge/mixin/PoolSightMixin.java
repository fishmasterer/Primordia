package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.primordia.neoforge.client.CampView;
import dev.primordia.neoforge.client.PoolView;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A screen that shows a dark place lifts it a little (CampView). A Spawnling's eyes are made for its water: it sees the seabed a little brighter, the way a conduit's power does. */
@Mixin(LightTexture.class)
abstract class PoolSightMixin {
    @ModifyExpressionValue(method = "updateLightTexture", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getWaterVision()F"))
    private float primordia$sight(float vision) {
        float own = Math.max(PoolView.sight(), CampView.sight());
        return own > 0 ? own : vision;
    }

    @ModifyExpressionValue(method = "updateLightTexture", require = 0, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/player/LocalPlayer;hasEffect(Lnet/minecraft/core/Holder;)Z"))
    private boolean primordia$conduit(boolean has) {
        return has || PoolView.sight() > 0 || CampView.sight() > 0;
    }
}

package dev.primordia.neoforge.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.neoforge.client.DoorView;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Who and what is seen through a ship's open door is lit by the light over there, not by that of the place the player stands in. */
@Mixin(LightTexture.class)
abstract class DoorLightMixin {
    @Inject(method = "turnOnLightLayer", at = @At("TAIL"), require = 0)
    private void primordia$there(CallbackInfo ci) {
        if (DoorView.litBy() != 0) RenderSystem.setShaderTexture(2, DoorView.litBy());
    }
}

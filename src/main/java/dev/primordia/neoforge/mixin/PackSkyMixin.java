package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.DoorView;
import dev.primordia.neoforge.client.ground.PackSky;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * With a shader pack on, the moment between what is solid and what is see-through, for which there is no event: Iris has
 * lit the one by then, held things too. The sixth layer drawn is water and glass on any graphics but Fabulous, which Iris never uses.
 */
@Mixin(LevelRenderer.class)
abstract class PackSkyMixin {
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 5,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void primordia$solidDone(CallbackInfo ci) {
        PackSky.solidDone();
        DoorView.solidDone();
    }
}

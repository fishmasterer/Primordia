package dev.primordia.neoforge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.client.LairMapPainter;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A map to an apex's lair is a painted hide in the hand, not Minecraft's paper. */
@Mixin(ItemInHandRenderer.class)
abstract class LairMapMixin {
    @Inject(method = "renderMap", at = @At("HEAD"), cancellable = true, require = 0)
    private void primordia$hide(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack, CallbackInfo ci) {
        if (LairMapPainter.inHand(pose, buffers, light, stack)) ci.cancel();
    }
}

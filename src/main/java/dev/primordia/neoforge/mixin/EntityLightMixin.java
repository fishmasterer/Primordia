package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.GlowLightClient;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Whoever stands near a body that glows is lit by it, as is the glowing body itself. */
@Mixin(EntityRenderer.class)
abstract class EntityLightMixin {
    @Inject(method = "getBlockLightLevel(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/BlockPos;)I", at = @At("RETURN"), cancellable = true, require = 0)
    private void primordia$glow(Entity entity, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int was = cir.getReturnValueI(), now = GlowLightClient.level(pos, was);
        if (now != was) cir.setReturnValue(now);
    }
}

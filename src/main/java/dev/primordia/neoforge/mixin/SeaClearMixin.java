package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.primordia.neoforge.client.PoolWater;
import net.minecraft.client.renderer.block.LiquidBlockRenderer;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The sea is built thinner than the game's own water, so its surface can be seen through from both sides ({@link PoolWater#thin}). Another mod's water renderer leaves this out. */
@Mixin(LiquidBlockRenderer.class)
abstract class SeaClearMixin {
    @ModifyExpressionValue(method = "tesselate", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/client/extensions/common/IClientFluidTypeExtensions;getTintColor(Lnet/minecraft/world/level/material/FluidState;Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"))
    private int primordia$thin(int colour, @Local(argsOnly = true) FluidState fluid) {
        return PoolWater.thin(colour, fluid);
    }
}

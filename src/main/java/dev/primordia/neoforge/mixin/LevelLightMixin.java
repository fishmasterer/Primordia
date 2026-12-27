package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.GlowLightClient;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Blocks, water and particles are lit by the bodies that glow near them. Without it they are only as dark as they were. */
@Mixin(LevelRenderer.class)
abstract class LevelLightMixin {
    @Inject(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At("RETURN"), cancellable = true, require = 0)
    private static void primordia$glow(BlockAndTintGetter level, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        int was = cir.getReturnValueI(), now = GlowLightClient.blocks(level, pos, was);
        if (now != was) cir.setReturnValue(now);
    }
}

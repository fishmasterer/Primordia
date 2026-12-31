package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.moment.BannerTurn;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A city's new banners wait for the light that turns them. */
@Mixin(ClientLevel.class)
abstract class HeldBannersMixin {
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"), cancellable = true)
    private void primordia$held(BlockPos at, BlockState state, int flags, CallbackInfo ci) {
        if (BannerTurn.keeps((ClientLevel) (Object) this, at, state)) ci.cancel();
    }
}

package dev.primordia.neoforge.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A carved pumpkin that is put down looks for a golem's body around it, and Minecraft crashes if some of that ground isn't loaded. Nobody can
 * build there by hand, but a rival city's scarecrows go up as far as the land is loaded.
 */
@Mixin(CarvedPumpkinBlock.class)
public abstract class PumpkinGolemMixin {
    /** How far the search for a golem's body looks, and a block to spare. */
    private static final int primordia$LOOKS = 5;

    @Inject(method = "trySpawnGolem", at = @At("HEAD"), cancellable = true)
    private void primordia$onlyOnLoadedGround(Level level, BlockPos pos, CallbackInfo ci) {
        if (!level.hasChunksAt(pos.offset(-primordia$LOOKS, 0, -primordia$LOOKS), pos.offset(primordia$LOOKS, 0, primordia$LOOKS))) ci.cancel();
    }
}

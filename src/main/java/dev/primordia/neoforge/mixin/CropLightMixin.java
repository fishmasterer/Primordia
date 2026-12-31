package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Crops and stems grow in the dark by a colony in sinkhole karst ({@link GiftedWorlds}). */
@Mixin({CropBlock.class, StemBlock.class})
public abstract class CropLightMixin {
    @ModifyExpressionValue(method = "randomTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;getRawBrightness(Lnet/minecraft/core/BlockPos;I)I"))
    private int primordia$inTheDark(int light, @Local(argsOnly = true) ServerLevel level, @Local(argsOnly = true) BlockPos pos) {
        return light < 9 && GiftedWorlds.gift(level, pos, WorldGifts.KARST) ? 9 : light;
    }
}

package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.CropBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** And they can be planted there without light. */
@Mixin(CropBlock.class)
public abstract class CropStandsMixin {
    @ModifyReturnValue(method = "hasSufficientLight", at = @At("RETURN"))
    private static boolean primordia$inTheDark(boolean light, LevelReader level, BlockPos pos) {
        return light || GiftedWorlds.gift(level, pos, WorldGifts.KARST);
    }
}

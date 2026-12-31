package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FarmBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** On a dune sea that isn't Settled, water must touch farmland to keep it wet ({@link GiftedWorlds#dry}). */
@Mixin(FarmBlock.class)
public abstract class FarmlandGiftMixin {
    @ModifyReturnValue(method = "isNearWater", at = @At("RETURN"))
    private static boolean primordia$touching(boolean near, LevelReader level, BlockPos pos) {
        return near && !GiftedWorlds.dry(level, pos);
    }
}

package dev.primordia.neoforge.mixin;

import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Brewing stands in strange highlands need no blaze powder and are fast ({@link GiftedWorlds}). */
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingGiftMixin {
    @Shadow int brewTime;
    @Shadow int fuel;

    @Inject(method = "serverTick", at = @At("HEAD"))
    private static void primordia$highlands(Level level, BlockPos pos, BlockState state, BrewingStandBlockEntity stand, CallbackInfo ci) {
        if (!GiftedWorlds.gift(level, pos, WorldGifts.HIGHLANDS)) return;
        BrewingGiftMixin s = (BrewingGiftMixin) (Object) stand;
        if (s.fuel <= 0) s.fuel = 1;
        if (s.brewTime > 1) s.brewTime = Math.max(1, s.brewTime - (WorldGifts.FASTER - 1));
    }
}

package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Water poured on a volcano world dries up until the planet is Settled, and stays after that ({@link GiftedWorlds#dries}). */
@Mixin(BucketItem.class)
public abstract class BucketGiftMixin {
    private static final String primordia$POUR = "emptyContents(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/item/ItemStack;)Z";

    @Shadow @Final public Fluid content;

    @ModifyExpressionValue(method = primordia$POUR, at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/fluids/FluidType;isVaporizedOnPlacement(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/neoforged/neoforge/fluids/FluidStack;)Z"))
    private boolean primordia$dries(boolean dries, @Local(argsOnly = true) Player by, @Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos) {
        return content.is(FluidTags.WATER) ? GiftedWorlds.dries(level, pos, dries, by) : dries;
    }

    /** The game's own check, which comes after the one above and only for water that was not dried by it. */
    @ModifyExpressionValue(method = primordia$POUR, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/dimension/DimensionType;ultraWarm()Z"))
    private boolean primordia$stays(boolean dries, @Local(argsOnly = true) Player by, @Local(argsOnly = true) Level level, @Local(argsOnly = true) BlockPos pos) {
        return content.is(FluidTags.WATER) ? GiftedWorlds.dries(level, pos, dries, by) : dries;
    }
}

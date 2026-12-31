package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Furnaces, smokers and blast furnaces on a volcano world (heated by the ground), on a moon (out) and in a sinkhole's damp (fuel lasts half): {@link GiftedWorlds}. */
@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class FurnaceGiftMixin {
    /** Ticks of heat the ground gives at a time. */
    private static final int primordia$HEAT = 20;

    @Shadow protected NonNullList<ItemStack> items;
    @Shadow int litTime;
    @Shadow int litDuration;
    @Shadow int cookingProgress;
    @Shadow int cookingTotalTime;

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private static void primordia$byWorld(Level level, BlockPos pos, BlockState state, AbstractFurnaceBlockEntity furnace, CallbackInfo ci) {
        FurnaceGiftMixin f = (FurnaceGiftMixin) (Object) furnace;
        if (f.litTime <= 0 && f.items.get(0).isEmpty()) return;
        if (GiftedWorlds.hard(level, pos, WorldGifts.MOON)) {
            f.litTime = 0;
            if (state.getValue(AbstractFurnaceBlock.LIT)) level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, false), 3);
            ci.cancel();
            return;
        }
        if (f.items.get(0).isEmpty() || !GiftedWorlds.heated(level, pos)) return;
        if (f.litTime <= 1) {
            f.litTime = f.litDuration = primordia$HEAT;
            if (!state.getValue(AbstractFurnaceBlock.LIT)) level.setBlock(pos, state.setValue(AbstractFurnaceBlock.LIT, true), 3);
        }
        f.cookingProgress = WorldGifts.sooner(f.cookingProgress, f.cookingTotalTime);
    }

    @ModifyReturnValue(method = "getBurnDuration", at = @At("RETURN"))
    private int primordia$damp(int ticks) {
        AbstractFurnaceBlockEntity f = (AbstractFurnaceBlockEntity) (Object) this;
        return ticks > 1 && f.getLevel() != null && GiftedWorlds.hard(f.getLevel(), f.getBlockPos(), WorldGifts.KARST) ? ticks / WorldGifts.DAMP : ticks;
    }
}

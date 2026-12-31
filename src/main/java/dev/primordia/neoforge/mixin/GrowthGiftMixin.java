package dev.primordia.neoforge.mixin;

import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.neoforge.voyage.GiftedWorlds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Amethyst and dripstone on a moon, kelp and sugar cane on an archipelago: each turn to grow is several ({@link GiftedWorlds#fast}). */
@Mixin({BuddingAmethystBlock.class, PointedDripstoneBlock.class, SugarCaneBlock.class, GrowingPlantHeadBlock.class})
public abstract class GrowthGiftMixin {
    /** Set while the extra turns are taken, on the server thread. */
    private static boolean primordia$again;

    @Inject(method = "randomTick", at = @At("HEAD"))
    private void primordia$faster(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (primordia$again || !GiftedWorlds.fast(level, pos, (Block) (Object) this)) return;
        primordia$again = true;
        try {
            for (int i = 1; i < WorldGifts.FASTER; i++) {
                BlockState now = level.getBlockState(pos);
                if (!now.is((Block) (Object) this)) break;
                now.randomTick(level, pos, random);
            }
        } finally {
            primordia$again = false;
        }
    }
}

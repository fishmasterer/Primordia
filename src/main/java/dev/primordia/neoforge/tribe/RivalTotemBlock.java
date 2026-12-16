package dev.primordia.neoforge.tribe;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A rival tribe's Totem at the heart of its camp (placeholder art: {@code primordia:block/rival_totem}). Use it to
 * see what the rival wants, give food as a gift, or sneak with an empty hand to steal from their store. Breaking it
 * is one of the two steps of conquering them. It drops nothing.
 */
public final class RivalTotemBlock extends Block {
    public RivalTotemBlock(Properties props) {
        super(props);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer sp && Rivals.use(sp, pos, stack)
                ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        return player instanceof ServerPlayer sp && Rivals.use(sp, pos, ItemStack.EMPTY) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) Rivals.totemBroken(sl, pos, sp);
        return super.playerWillDestroy(level, pos, state, player);
    }
}

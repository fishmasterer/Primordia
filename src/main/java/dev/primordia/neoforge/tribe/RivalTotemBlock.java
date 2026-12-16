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

    /**
     * However the Totem goes (a player's blow, a command, any mod), the rival's record sees it fall, so the raid route
     * never sticks with a Totem that is gone (0.16.4). Explosions can't break it: the block is blast-proof, so a stray
     * creeper or an outsider's TNT can't win a rival for anyone.
     */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) Rivals.totemBroken(sl, pos, null);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}

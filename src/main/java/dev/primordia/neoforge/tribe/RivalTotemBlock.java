package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.RivalKind;
import dev.primordia.core.tribe.RivalTribe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A rival tribe's Totem at the heart of its camp: a two-block carved pole like the player's, with the head of its kind in
 * its own colour. The lower half is the Totem the
 * rival's record points at; the upper half passes uses and breaks down to it. Use it to
 * see what the rival wants, give food as a gift, or sneak with an empty hand to steal from their store. Breaking it
 * is one of the two steps of conquering them. It drops nothing.
 */
public final class RivalTotemBlock extends Block {
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    /** Which carved head it has: 1 to 5 by the rival's {@link RivalKind}, the same that joins the winner's own pole; 0 the old plain face, until its camp is seen again. */
    public static final IntegerProperty CARVING = IntegerProperty.create("carving", 0, RivalKind.values().length);
    /** Which way its two faces look: along the way from the camp's gap to its fire. */
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;

    public RivalTotemBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(CARVING, 0).setValue(AXIS, Direction.Axis.Z));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(HALF, CARVING, AXIS);
    }

    /** Puts up a whole Totem with its lower half at {@code at}. */
    public static void place(Level level, BlockPos at) {
        BlockState lower = dev.primordia.neoforge.Primordia.RIVAL_TOTEM.get().defaultBlockState();
        level.setBlock(at, lower, Block.UPDATE_ALL);
        if (level.getBlockState(at.above()).canBeReplaced() || level.getBlockState(at.above()).isAir())
            level.setBlock(at.above(), lower.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
    }

    /** Gives this rival's Totem, if it stands, the head of its kind, facing the way into the camp. */
    static void carve(ServerLevel level, RivalTribe r) {
        BlockPos lower = RivalCamps.campPos(r);
        int carving = RivalKind.ofIndex(r.index()).ordinal() + 1;
        Direction.Axis axis = RivalCampBuilder.turns(r) % 2 == 0 ? Direction.Axis.Z : Direction.Axis.X;
        for (BlockPos p : new BlockPos[]{lower, lower.above()}) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof RivalTotemBlock && (s.getValue(CARVING) != carving || s.getValue(AXIS) != axis))
                level.setBlock(p, s.setValue(CARVING, carving).setValue(AXIS, axis), Block.UPDATE_CLIENTS);
        }
    }

    /** The lower half's position for either half. */
    public static BlockPos base(BlockState state, BlockPos pos) {
        return state.hasProperty(HALF) && state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer sp && Rivals.use(sp, base(state, pos), stack)
                ? ItemInteractionResult.SUCCESS : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        return player instanceof ServerPlayer sp && Rivals.use(sp, base(state, pos), ItemStack.EMPTY) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    /**
     * However the Totem goes (a player's blow, a command, any mod), the rival's record sees it fall, so the raid route
     * never sticks with a Totem that is gone (0.16.4). Explosions can't break it: the block is blast-proof, so a stray
     * creeper or an outsider's TNT can't win a rival for anyone.
     */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) {
            // Either half going takes the other with it; the record hears of it once, from the lower half.
            BlockPos other = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
            if (level.getBlockState(other).is(this)) level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (state.getValue(HALF) == DoubleBlockHalf.LOWER) Rivals.totemBroken(sl, pos, null);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}

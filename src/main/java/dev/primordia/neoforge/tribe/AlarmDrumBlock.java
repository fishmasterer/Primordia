package dev.primordia.neoforge.tribe;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * The Alarm Drum (brief T5, Spore's Defense tool): crafted, and put down on the tribe's land, best beside the Watch
 * Post. Struck by a player of the tribe's side, or by a guard when raiders are seen, it calls every grown member to take
 * a weapon and hold the Totem until the raid ends ({@link TribeTools#sound}). Anyone else's blow is only a boom.
 * <p>
 * It gives a redstone signal: full strength for as long as the tribe is called to arms, and a one-second pulse on any
 * blow, so lamps, bells and doors can be wired to it. The drum still works the same without any wiring.
 */
public final class AlarmDrumBlock extends Block {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** How long a blow with no raid on keeps the signal, ticks. */
    static final int PULSE = 20;

    public AlarmDrumBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(POWERED);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return state.getValue(POWERED) ? 15 : 0;
    }

    /** Sets the drum's signal on or off, if a drum still stands there and is loaded. */
    static void power(ServerLevel level, BlockPos pos, boolean on) {
        if (!level.isLoaded(pos)) return;
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof AlarmDrumBlock && s.getValue(POWERED) != on) level.setBlock(pos, s.setValue(POWERED, on), Block.UPDATE_ALL);
    }

    /** A blow: the signal for {@link #PULSE} ticks, or for as long as the alarm lasts. */
    public static void pulse(ServerLevel level, BlockPos pos) {
        power(level, pos, true);
        level.scheduleTick(pos, TribeTools.ALARM_DRUM.get(), PULSE);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(POWERED) && !TribeTools.toArmsAt(level, pos)) power(level, pos, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext ctx, java.util.List<net.minecraft.network.chat.Component> lines,
                                net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("block.primordia.alarm_drum.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl) {
            TribeTools.strike(sp, sl, pos);
            pulse(sl, pos);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel sl) TribeTools.drumPlaced(sl, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) TribeTools.drumRemoved(sl, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}

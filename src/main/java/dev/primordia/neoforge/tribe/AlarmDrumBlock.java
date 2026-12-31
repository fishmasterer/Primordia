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
 * Redstone that reaches it calls the tribe to this drum ({@link DrumPosts}); how strong the signal is makes no difference. It gives a
 * signal too: full strength for as long as the tribe is called to it, and a one-second pulse on any blow, so lamps, bells and doors can
 * be wired to it. A signal from below, which never calls, sends those who stand there charging.
 * A comparator reads 15 from every drum while the tribe is called to arms. While a drum gives its signal it hears no call, so its own
 * wires never set it off. It works the same without any wiring.
 */
public final class AlarmDrumBlock extends Block {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** Whether redstone reached it when it last listened: only a new signal calls. */
    public static final BooleanProperty TRIGGERED = BlockStateProperties.TRIGGERED;
    /** Whether redstone reached it from below when it last listened: a new signal there sends the line charging. */
    public static final BooleanProperty BELOW = BooleanProperty.create("below");
    /** How many it calls ({@link dev.primordia.core.tribe.DrumRules#crew}); everyone unless told otherwise. */
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty CREW =
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("crew", 0, dev.primordia.core.tribe.DrumRules.SETTINGS - 1);
    /** How long a blow with no raid on keeps the signal, ticks. */
    static final int PULSE = 20;

    public AlarmDrumBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(POWERED, false).setValue(TRIGGERED, false).setValue(CREW, 0).setValue(BELOW, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(POWERED, TRIGGERED, CREW, BELOW);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return state.getValue(POWERED) && side != Direction.UP ? 15 : 0; // none to the block it stands on, which is where it hears Charge
    }

    /** Sets the drum's signal on or off, if a drum still stands there and is loaded. */
    static void power(ServerLevel level, BlockPos pos, boolean on) {
        if (!level.isLoaded(pos)) return;
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof AlarmDrumBlock)) return;
        if (s.getValue(POWERED) != on) {
            // What is left of its own signal in the wires as it falls quiet is no call.
            level.setBlock(pos, s.setValue(POWERED, on).setValue(TRIGGERED, true), Block.UPDATE_ALL);
            if (!on) listen(level, pos);
        }
        if (on) level.scheduleTick(pos, s.getBlock(), PULSE);
        level.updateNeighbourForOutputSignal(pos, s.getBlock());
    }

    /** Notes whether redstone reaches it now. Returns whether that is new. */
    private static boolean listen(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof AlarmDrumBlock) || s.getValue(POWERED)) return false;
        boolean in = false;
        for (Direction d : Direction.values()) in |= d != Direction.DOWN && level.hasSignal(pos.relative(d), d);
        if (in == s.getValue(TRIGGERED)) return false;
        level.setBlock(pos, s.setValue(TRIGGERED, in), Block.UPDATE_CLIENTS);
        return in;
    }

    /** The same for the block it stands on. It hears that one while it gives its own signal too. */
    private static boolean listenBelow(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        boolean in = level.hasSignal(pos.below(), Direction.DOWN);
        if (!(s.getBlock() instanceof AlarmDrumBlock) || in == s.getValue(BELOW)) return false;
        level.setBlock(pos, s.setValue(BELOW, in), Block.UPDATE_CLIENTS);
        return in;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block from, BlockPos fromPos, boolean moved) {
        if (!(level instanceof ServerLevel sl)) return;
        if (listen(level, pos)) DrumPosts.signal(sl, pos);
        if (listenBelow(level, pos)) DrumPosts.charge(sl, pos);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return state.getValue(POWERED) || level instanceof ServerLevel sl && TribeTools.toArmsAt(sl, pos) ? 15 : 0;
    }

    /** A blow: the signal for {@link #PULSE} ticks, or for as long as the tribe is called to it. */
    public static void pulse(ServerLevel level, BlockPos pos) {
        power(level, pos, true);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(POWERED)) power(level, pos, DrumPosts.calledTo(TribeTools.spot(level, pos)));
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
            if (sp.isSecondaryUseActive()) {
                if (TribeTools.mayUseDrum(sp, sl, pos)) set(sp, sl, pos, state);
                return InteractionResult.CONSUME;
            }
            TribeTools.strike(sp, sl, pos);
            pulse(sl, pos);
        }
        return InteractionResult.CONSUME;
    }

    /** Sneaking, its next setting: how many it calls from now on. Whoever it has called stays called. */
    private static void set(ServerPlayer p, ServerLevel level, BlockPos pos, BlockState state) {
        BlockState next = state.cycle(CREW);
        level.setBlock(pos, next, Block.UPDATE_CLIENTS);
        int many = dev.primordia.core.tribe.DrumRules.crew(next.getValue(CREW));
        level.playSound(null, pos, net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HAT.value(), net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, 0.8f + next.getValue(CREW) * 0.15f);
        if (many == 0) dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, "tribe.tools.drum_calls_all");
        else dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, "tribe.tools.drum_calls", many);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel sl) {
            TribeTools.drumPlaced(sl, pos);
            listenBelow(sl, pos);
            listen(sl, pos); // put down by a wire that is on already, it waits for the next signal
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) TribeTools.drumRemoved(sl, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}

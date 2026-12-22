package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.Optional;

/**
 * The Dock Panel: a desk that stands beside a landing deck, or near an outpost, and is that pad for whoever uses it. The ship may
 * then stand on the pad itself.
 */
public final class DockPanel {
    private DockPanel() {}

    /** How far from its pad a panel works, in blocks: past the biggest deck's edge. */
    static final int REACH = 12;

    public static final DeferredBlock<PanelBlock> BLOCK = Voyage.BLOCKS.register("dock_panel", () -> new PanelBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(1.5f, 1200f).sound(SoundType.COPPER).noOcclusion().lightLevel(s -> 7)));
    public static final DeferredItem<BlockItem> ITEM = Voyage.ITEMS.register("dock_panel", () -> new BlockItem(BLOCK.get(), new Item.Properties()));

    /** Loads the class, so that its block is registered with the rest. */
    static void register() {}

    /** The Launch Pad or the Outpost a panel here works for: the nearest within reach. */
    static Optional<BlockPos> pad(ServerLevel level, BlockPos at) {
        BlockPos best = null;
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-REACH, -4, -REACH), at.offset(REACH, 4, REACH))) {
            BlockState s = level.getBlockState(b);
            if ((s.is(Voyage.LAUNCH_PAD.get()) || s.getBlock() instanceof Outposts.OutpostBlock) && (best == null || b.distSqr(at) < best.distSqr(at))) best = b.immutable();
        }
        return Optional.ofNullable(best);
    }

    /** Whoever uses a pad that has no panel yet learns to make one, and is told once. */
    static void gift(ServerPlayer p, ServerLevel level, BlockPos pad) {
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "dock_panel");
        if (!p.getRecipeBook().contains(id)) {
            p.awardRecipesByKey(java.util.List.of(id));
            Notify.chat(p, Notify.Tone.NOTE, "voyage.panel.hint");
        }
    }

    static void use(ServerPlayer p, ServerLevel level, BlockPos at) {
        Optional<BlockPos> pad = pad(level, at);
        if (pad.isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "voyage.panel.no_pad", REACH);
        else if (level.getBlockState(pad.get()).is(Voyage.LAUNCH_PAD.get())) Voyage.usePad(p, level, pad.get());
        else Outposts.use(p, level, pad.get());
    }

    public static class PanelBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<PanelBlock> CODEC = simpleCodec(PanelBlock::new);
        private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 14, 15);

        public PanelBlock(Properties props) {
            super(props);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!stack.is(ShipPlans.PLAN.get())) return super.useItemOn(stack, state, level, pos, player, hand, hit);
            if (player instanceof ServerPlayer p) pad(p.serverLevel(), pos).ifPresent(pad -> ShipPlans.usedOnPad(p, pad, stack));
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl) use(p, sl, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    public static void forTestsUse(ServerPlayer p, ServerLevel level, BlockPos at) {
        use(p, level, at);
    }
}

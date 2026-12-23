package dev.primordia.neoforge.voyage.people;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The Monolith ({@link Monoliths}): a dark slab three blocks tall, set down by hand or let out of a ship's bay. */
public class MonolithBlock extends Block {
    public static final int TALL = 3;
    /** Which of its blocks this is, from the ground. */
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, TALL - 1);
    private static final VoxelShape SHAPE = Shapes.box(1 / 16.0, 0, 5 / 16.0, 15 / 16.0, 1, 11 / 16.0);

    public MonolithBlock(Properties p) {
        super(p);
        registerDefaultState(stateDefinition.any().setValue(PART, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(PART);
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
        return SHAPE;
    }

    /** The lowest of the three blocks one belongs to. */
    static BlockPos foot(BlockState s, BlockPos pos) {
        return pos.below(s.getValue(PART));
    }

    /** Whichever block of it goes, the rest goes with it. */
    @Override
    protected BlockState updateShape(BlockState s, net.minecraft.core.Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos from) {
        int part = s.getValue(PART);
        boolean up = side == net.minecraft.core.Direction.UP && part < TALL - 1, down = side == net.minecraft.core.Direction.DOWN && part > 0;
        if ((up || down) && !other.is(this)) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        return super.updateShape(s, side, other, level, pos, from);
    }

    /** On foot it is set down where the player points; from a seat of a ship with a bay it is let down to the ground below. */
    public static class Item extends BlockItem {
        public Item(Block block, Properties p) {
            super(block, p);
        }

        @Override
        public InteractionResult place(BlockPlaceContext c) {
            if (!(c.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return InteractionResult.SUCCESS;
            if (!(c.getPlayer() instanceof ServerPlayer p) || !Monoliths.setDown(p, level, c.getClickedPos())) return InteractionResult.FAIL;
            c.getItemInHand().consume(1, p);
            return InteractionResult.CONSUME;
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack held = player.getItemInHand(hand);
            if (!Monoliths.aboard(player)) return InteractionResultHolder.pass(held);
            if (player instanceof ServerPlayer p && Monoliths.letDown(p)) held.consume(1, p);
            return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
        }
    }
}

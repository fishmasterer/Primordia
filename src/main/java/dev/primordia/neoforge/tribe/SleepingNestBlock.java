package dev.primordia.neoforge.tribe;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * A sleeping nest woven for one night round a tribe's Totem (tribe playtest, Dec 2026): the chief and members who
 * have no bed in a Den or House sleep on these. It drops nothing and unravels by itself once it is day and nobody
 * lies on it, so the camp doesn't fill up with bowls.
 */
public class SleepingNestBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<SleepingNestBlock> CODEC = simpleCodec(SleepingNestBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** How often the nest checks whether the night is over, in ticks. */
    static final int CHECK = 100;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);

    public SleepingNestBlock(Properties props) {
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbour, net.minecraft.world.level.LevelAccessor level,
                                     BlockPos pos, BlockPos neighbourPos) {
        return dir == Direction.DOWN && !canSurvive(state, level, pos) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                : super.updateShape(state, dir, neighbour, level, pos, neighbourPos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        super.onPlace(state, level, pos, old, moved);
        if (!level.isClientSide) level.scheduleTick(pos, this, CHECK);
    }

    /** By day, with nobody asleep on it, the nest unravels; otherwise it looks again later. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.isDay() && !occupied(level, pos, null)) level.removeBlock(pos, false);
        else level.scheduleTick(pos, this, CHECK);
    }

    /** True if someone other than {@code except} sleeps on the nest at {@code pos}. */
    public static boolean occupied(Level level, BlockPos pos, @Nullable LivingEntity except) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(2),
                e -> e != except && e.isSleeping() && e.getSleepingPos().filter(pos::equals).isPresent()).isEmpty();
    }

    // Sleeps like a bed, with no occupied state of its own (the same as the Nest).
    @Override
    public boolean isBed(BlockState state, BlockGetter level, BlockPos pos, @Nullable LivingEntity sleeper) {
        return true;
    }

    @Override
    public Direction getBedDirection(BlockState state, LevelReader level, BlockPos pos) {
        return state.getValue(FACING);
    }

    @Override
    public void setBedOccupied(BlockState state, Level level, BlockPos pos, LivingEntity sleeper, boolean occupied) {
    }
}

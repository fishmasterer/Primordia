package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * One rung of a siege ladder against a city's wall. It stands only while a siege keeps track of it: every few seconds
 * each rung asks {@link SiegeLadders}, and one that no assault knows any more takes itself away, so none is left in a
 * city even after a crash. Its {@code FACING} looks away from the wall.
 */
public class SiegeLadderBlock extends HorizontalDirectionalBlock implements dev.primordia.neoforge.claim.ClaimExempt {
    public static final MapCodec<SiegeLadderBlock> CODEC = simpleCodec(SiegeLadderBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Map.of(
            Direction.NORTH, Block.box(0, 0, 13, 16, 16, 16), Direction.SOUTH, Block.box(0, 0, 0, 16, 16, 3),
            Direction.WEST, Block.box(13, 0, 0, 16, 16, 16), Direction.EAST, Block.box(0, 0, 0, 3, 16, 16));
    /** Ticks between one look and the next at whether it still belongs to an assault. */
    static final int LOOKS = 60;

    public SiegeLadderBlock(Properties props) {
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
        return SHAPES.getOrDefault(state.getValue(FACING), Shapes.block());
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide) level.scheduleTick(pos, this, LOOKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (SiegeLadders.known(level, pos)) level.scheduleTick(pos, this, LOOKS);
        else level.removeBlock(pos, false);
    }

    /** Sneak and use it to take the ladder down again. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p) SiegeLadders.takeDown(p, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}

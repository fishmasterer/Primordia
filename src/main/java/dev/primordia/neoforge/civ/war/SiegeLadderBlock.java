package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.RenderShape;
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


/**
 * One rung of a siege ladder that leans on a city's wall, for whoever climbs it. It stands only while a siege keeps track of it: every few seconds
 * each rung asks {@link SiegeLadders}, and one that no assault knows any more takes itself away, so none is left in a
 * city even after a crash. Its {@code FACING} looks away from the wall.
 */
public class SiegeLadderBlock extends HorizontalDirectionalBlock implements dev.primordia.neoforge.claim.ClaimExempt {
    public static final MapCodec<SiegeLadderBlock> CODEC = simpleCodec(SiegeLadderBlock::new);
    /** How far from the wall's side of its block the ladder leans there, in quarters. */
    public static final IntegerProperty DEPTH = IntegerProperty.create("depth", 0, 3);
    /** Whether it is only the air before the ladder, or over its top, where somebody on it is: nothing to run into, but to hold on in. */
    public static final BooleanProperty BEFORE = BooleanProperty.create("before");
    /** Ticks between one look and the next at whether it still belongs to an assault. */
    static final int LOOKS = 60;

    public SiegeLadderBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(DEPTH, 0).setValue(BEFORE, false));
    }

    @Override
    protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, DEPTH, BEFORE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if (state.getValue(BEFORE)) return Shapes.empty();
        int d = state.getValue(DEPTH) * 4;
        return switch (state.getValue(FACING)) {
            case NORTH -> Block.box(0, 0, 13 - d, 16, 16, 16 - d);
            case SOUTH -> Block.box(0, 0, d, 16, 16, d + 3);
            case WEST -> Block.box(13 - d, 0, 0, 16 - d, 16, 16);
            default -> Block.box(d, 0, 0, d + 3, 16, 16);
        };
    }

    /** The ladder that is seen leans through all of its blocks ({@link SiegeLadderEntity}). */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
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

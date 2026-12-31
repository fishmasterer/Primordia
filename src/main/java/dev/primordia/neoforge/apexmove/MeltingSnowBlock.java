package dev.primordia.neoforge.apexmove;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.claim.ClaimExempt;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A piece of a Snow Ramp, whole or its lower half. It crumbles for its last seconds, and then it is gone: it gives nothing. */
public final class MeltingSnowBlock extends Block implements ClaimExempt {
    public static final MapCodec<MeltingSnowBlock> CODEC = simpleCodec(MeltingSnowBlock::new);
    public static final BooleanProperty HALF = BooleanProperty.create("half"), CRUMBLES = BooleanProperty.create("crumbles");
    private static final VoxelShape LOW = Block.box(0, 0, 0, 16, 8, 16);

    public MeltingSnowBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(HALF, false).setValue(CRUMBLES, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(HALF, CRUMBLES); }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return s.getValue(HALF) ? LOW : Shapes.block(); }

    @Override
    protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, ApexMove.SNOW_LASTS + level.random.nextInt(20));
    }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
        if (s.getValue(CRUMBLES)) {
            level.destroyBlock(pos, false);
            return;
        }
        level.setBlock(pos, s.setValue(CRUMBLES, true), Block.UPDATE_ALL);
        level.scheduleTick(pos, this, ApexMove.SNOW_CRUMBLES);
    }
}

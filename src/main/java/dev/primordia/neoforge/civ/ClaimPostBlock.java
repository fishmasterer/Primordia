package dev.primordia.neoforge.civ;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A Claim Post: a fence post with a flag. Breaking it frees the node and the chunk it claimed. */
public class ClaimPostBlock extends Block {
    public static final MapCodec<ClaimPostBlock> CODEC = simpleCodec(ClaimPostBlock::new);
    static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 16, 10);

    public ClaimPostBlock(Properties props) {
        super(props);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level.getServer() != null) ClaimPosts.removed(level.getServer(), level, pos);
        super.onRemove(state, level, pos, now, moved);
    }
}

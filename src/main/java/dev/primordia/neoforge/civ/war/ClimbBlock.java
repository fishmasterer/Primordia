package dev.primordia.neoforge.civ.war;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The air before a city's wall where a player whose body climbs holds on: nothing to see or to run into. It stands only while an assault keeps track of
 * it: every few seconds each asks {@link Climbs}, and one that no assault knows any more takes itself away, so none is left at a city even after
 * a crash.
 */
public class ClimbBlock extends Block implements dev.primordia.neoforge.claim.ClaimExempt {
    /** Ticks between one look and the next at whether it still belongs to an assault. */
    static final int LOOKS = 60;

    public ClimbBlock(Properties props) {
        super(props);
    }

    /** Only a body that climbs holds on to a bare wall. */
    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return entity instanceof Player p && Limbs.climbs(p);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return Shapes.empty();
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide) level.scheduleTick(pos, this, LOOKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (Climbs.known(level, pos)) level.scheduleTick(pos, this, LOOKS);
        else level.removeBlock(pos, false);
    }
}

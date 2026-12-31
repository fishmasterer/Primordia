package dev.primordia.neoforge.apexmove;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.claim.ClaimExempt;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.TribeGoals;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A piece of the Vine up to a ledge. Companions and tribe whose player is up there climb it too. After a while it is gone, and it gives nothing. */
public final class ClimbingVineBlock extends Block implements ClaimExempt {
    public static final MapCodec<ClimbingVineBlock> CODEC = simpleCodec(ClimbingVineBlock::new);
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);
    private static final double CLIMB = 0.2, LEAD = 24;

    public ClimbingVineBlock(Properties props) { super(props); }

    @Override
    protected MapCodec<? extends Block> codec() { return CODEC; }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

    @Override
    protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!level.isClientSide && !old.is(this)) level.scheduleTick(pos, this, ApexMove.VINE_LASTS);
    }

    @Override
    protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) { level.destroyBlock(pos, false); }

    @Override
    protected void entityInside(BlockState s, Level level, BlockPos pos, Entity e) {
        if (level.isClientSide || !(e instanceof CreatureEntity c) || c.isPassenger()) return;
        for (Player p : level.players()) {
            if (p.getY() < c.getY() + 0.8 || p.distanceTo(c) > LEAD || !(c.isOwnedBy(p) && c.travelsWithOwner() || Ownership.allied(c, p) && TribeGoals.follows(c))) continue;
            Vec3 way = p.position().subtract(c.position()).multiply(1, 0, 1);
            if (way.lengthSqr() > 1) way = way.normalize();
            c.setDeltaMovement(way.x * 0.1, CLIMB, way.z * 0.1);
            c.fallDistance = 0;
            return;
        }
    }
}

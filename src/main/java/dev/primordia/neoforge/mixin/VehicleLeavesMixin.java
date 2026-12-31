package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

/** A vehicle on land drives through the leaves of wild trees (docs/vehicles.md, "Over rough ground"); nothing breaks. To anyone else they are as they were. */
@Mixin(LeavesBlock.class)
public abstract class VehicleLeavesMixin extends Block {
    private VehicleLeavesMixin(Properties p) {
        super(p);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext e && e.getEntity() instanceof VehicleEntity v && v.parts(state)) return Shapes.empty();
        return super.getCollisionShape(state, level, pos, context);
    }
}

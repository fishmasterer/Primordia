package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A block that changes what it holds tells any comparator beside it, or behind the block beside it. At the edge of the loaded
 * world the game took a neighbouring chunk that was only asked for as one that is there, and the whole server then stood still
 * until it was made: up to a second at a time near a trial chamber's vaults and spawners. A chunk that isn't there yet is
 * passed over, as one that nobody asked for is.
 */
@Mixin(Level.class)
public abstract class OutputSignalMixin {
    @WrapOperation(method = "updateNeighbourForOutputSignal", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;hasChunkAt(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean primordia$beside(Level level, BlockPos at, Operation<Boolean> there) {
        return there.call(level, at) && !primordia$onItsWay(level, at);
    }

    @WrapOperation(method = "updateNeighbourForOutputSignal", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;", ordinal = 1))
    private BlockState primordia$behind(Level level, BlockPos at, Operation<BlockState> state) {
        return primordia$onItsWay(level, at) ? Blocks.AIR.defaultBlockState() : state.call(level, at);
    }

    /** Whether looking at a block would make the server wait for its chunk. */
    @Unique
    private static boolean primordia$onItsWay(Level level, BlockPos at) {
        return level instanceof ServerLevel s && s.getServer().isSameThread() && s.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null;
    }
}

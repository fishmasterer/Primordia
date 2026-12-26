package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.voyage.people.PlanetPeoples;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Water or lava poured outside a planet's camp never flows into its held ground (docs/planet-peoples.md, "Held
 * ground"), nor onto the locked ground of a siege (docs/sieges.md). NeoForge has no event for a fluid spreading, so this
 * asks before each spread.
 */
@Mixin(FlowingFluid.class)
public abstract class HeldGroundFluidMixin {
    @Inject(method = "canSpreadTo", at = @At("HEAD"), cancellable = true)
    private void primordia$heldGround(BlockGetter level, BlockPos from, BlockState fromState, Direction dir, BlockPos to, BlockState toState,
                                      FluidState toFluid, Fluid fluid, CallbackInfoReturnable<Boolean> cir) {
        if (level instanceof Level l && !l.isClientSide() && (PlanetPeoples.fluidRefused(l, from, to) || dev.primordia.neoforge.civ.war.SiegeGround.fluidRefused(l, to))) cir.setReturnValue(false);
    }
}

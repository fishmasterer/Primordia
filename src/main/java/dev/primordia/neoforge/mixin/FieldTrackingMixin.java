package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.civ.field.FieldLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** On a battlefield a player sees the other army from their own line: the largest fields are wider than a creature is seen from elsewhere. Their render distance still limits it. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class FieldTrackingMixin {
    /** Blocks: from the back of one zone to the back of the other on the largest field. */
    private static final int ACROSS = 256;

    @Shadow @Final Entity entity;

    @Inject(method = "getEffectiveRange", at = @At("RETURN"), cancellable = true)
    private void primordia$across(CallbackInfoReturnable<Integer> cir) {
        if (entity.level() instanceof FieldLevel && cir.getReturnValue() < ACROSS) cir.setReturnValue(ACROSS);
    }
}

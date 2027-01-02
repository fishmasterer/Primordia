package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.vanilla.LoweredCrossbow;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Pillager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A pillager that holds back from somebody lets its crossbow hang ({@link LoweredCrossbow}). Minecraft's always has it up. */
@Mixin(Pillager.class)
public abstract class PillagerMixin implements LoweredCrossbow {
    @Unique
    private boolean primordia$lowered;

    @Override
    public boolean primordia$isLowered() { return primordia$lowered; }

    @Override
    public void primordia$lower(boolean lowered) { primordia$lowered = lowered; }

    @Inject(method = "getArmPose", at = @At("RETURN"), cancellable = true)
    private void primordia$armsDown(CallbackInfoReturnable<AbstractIllager.IllagerArmPose> cir) {
        if (primordia$lowered && cir.getReturnValue() == AbstractIllager.IllagerArmPose.CROSSBOW_HOLD) cir.setReturnValue(AbstractIllager.IllagerArmPose.NEUTRAL);
    }
}

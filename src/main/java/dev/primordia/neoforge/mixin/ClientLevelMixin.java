package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.ground.Air;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The sky of the home world takes a little of the air's colour. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @Inject(method = "getSkyColor", at = @At("RETURN"), cancellable = true)
    private void primordia$air(Vec3 at, float partial, CallbackInfoReturnable<Vec3> cir) {
        Vec3 c = Air.sky((ClientLevel) (Object) this, cir.getReturnValue());
        if (c != null) cir.setReturnValue(c);
    }
}

package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Looking about aboard a ship is as smooth as on foot. For anyone who rides, the game takes the view's heading from the head,
 * which follows the mouse only once a tick: twenty steps a second, however many pictures there are.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "getViewYRot", at = @At("HEAD"), cancellable = true)
    private void primordia$aboard(float partial, CallbackInfoReturnable<Float> cir) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        // The mouse moves both at once; what the ship's own turn adds is spread over the tick.
        if (p.getVehicle() instanceof ShipEntity) cir.setReturnValue(p.yRotO + (p.getYRot() - p.yRotO) * partial);
    }
}

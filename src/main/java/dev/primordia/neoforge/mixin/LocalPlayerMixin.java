package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.neoforge.client.AutoJump;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.player.LocalPlayer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Looking about aboard a ship is as smooth as on foot. For anyone who rides, the game takes the view's heading from the head,
 * which follows the mouse only once a tick: twenty steps a second, however many pictures there are.
 * And auto-jump knows a body's legs ({@link AutoJump}).
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "getViewYRot", at = @At("HEAD"), cancellable = true)
    private void primordia$aboard(float partial, CallbackInfoReturnable<Float> cir) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        // The mouse moves both at once; what the ship's own turn adds is spread over the tick.
        if (p.getVehicle() instanceof ShipEntity) cir.setReturnValue(p.yRotO + (p.getYRot() - p.yRotO) * partial);
    }

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void primordia$noAutoJump(CallbackInfo ci) { AutoJump.now = false; }

    /** Where auto-jump is about to press jump for the player, who may be holding it already: then the jump is their own, at full strength. */
    @Inject(method = "aiStep", at = @At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;autoJumpTime:I", opcode = Opcodes.PUTFIELD))
    private void primordia$autoJump(CallbackInfo ci) { AutoJump.now = !((LocalPlayer) (Object) this).input.jumping; }

    /** Long legs walk up a whole block, so auto-jump has nothing to do there. The first 0.5 in the method is half a body's width. */
    @ModifyExpressionValue(method = "updateAutoJump", at = @At(value = "CONSTANT", args = "floatValue=0.5", ordinal = 1))
    private float primordia$walkedStep(float half) { return CompanionRules.walkedStep(((LocalPlayer) (Object) this).maxUpStep()); }
}

package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.client.moment.SleepArt;
import dev.primordia.neoforge.client.ground.Grounding;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player who is a creature casts a shadow of that body's shape ({@link Grounding}), so vanilla's round one goes. */
@Mixin(LivingEntityRenderer.class)
abstract class LivingShadowMixin {
    @Inject(method = "getShadowRadius(Lnet/minecraft/world/entity/LivingEntity;)F", at = @At("HEAD"), cancellable = true)
    private void primordia$ownShadow(LivingEntity e, CallbackInfoReturnable<Float> to) {
        if (e instanceof Player p && (SleepArt.lies(p) || Grounding.shadows() && ClientForms.get(p).isPresent())) to.setReturnValue(0f);
    }
}

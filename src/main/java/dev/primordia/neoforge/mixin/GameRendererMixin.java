package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.PlantBlows;
import dev.primordia.neoforge.client.WorldTouch;
import dev.primordia.neoforge.client.ground.ShaderPack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While a finger holds something in the world, that is what is looked at, and not what the crosshair is on ({@link WorldTouch}). */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "pick(F)V", at = @At("TAIL"))
    private void primordia$finger(float partial, CallbackInfo ci) {
        WorldTouch.picked(partial);
    }

    /** Whoever stands behind the grass or wheat that is looked at is noted, for a blow ({@link PlantBlows}). */
    @Inject(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;", at = @At("RETURN"))
    private void primordia$behindPlants(Entity eyes, double blocks, double reach, float partial, CallbackInfoReturnable<HitResult> cir) {
        PlantBlows.looked(eyes, reach, partial, cir.getReturnValue());
    }

    /** Iris asks this of whoever looks on and tells the shader pack: so it learns how evenly the Deep is lit. The game asks only when they have the effect. */
    @Inject(method = "getNightVisionScale", at = @At("HEAD"), cancellable = true)
    private static void primordia$space(LivingEntity who, float partial, CallbackInfoReturnable<Float> cir) {
        float even = ShaderPack.evenLight(who);
        if (even >= 0) cir.setReturnValue(even);
    }

    /** The view of a creature's last scene stands by itself: it doesn't tip over with the body ({@code client.death.DeathView}). */
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void primordia$lastScene(com.mojang.blaze3d.vertex.PoseStack pose, float partial, CallbackInfo ci) {
        if (dev.primordia.neoforge.client.death.DeathView.stands()) ci.cancel();
    }
}

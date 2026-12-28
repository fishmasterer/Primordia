package dev.primordia.neoforge.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.neoforge.client.CampView;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.SingleQuadParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The Totem's screen has people standing behind the fire on some pages, and its smoke would hide them ({@link CampView#noSmoke}). */
@Mixin(SingleQuadParticle.class)
public abstract class CampSmokeMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void primordia$clear(VertexConsumer buffer, Camera camera, float partialTick, CallbackInfo ci) {
        if ((Object) this instanceof CampfireSmokeParticle && CampView.noSmoke()) ci.cancel();
    }
}

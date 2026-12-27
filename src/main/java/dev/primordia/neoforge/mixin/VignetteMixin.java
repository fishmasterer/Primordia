package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.primordia.neoforge.client.GlowLightClient;
import net.minecraft.client.gui.Gui;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Minecraft blackens the edge of the view by how dark it is at the eyes; the light of a body that glows counts there too. */
@Mixin(Gui.class)
abstract class VignetteMixin {
    @ModifyExpressionValue(method = "updateVignetteBrightness", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getMaxLocalRawBrightness(Lnet/minecraft/core/BlockPos;)I"))
    private int primordia$glow(int light, Entity viewer) {
        return GlowLightClient.level(BlockPos.containing(viewer.getX(), viewer.getEyeY(), viewer.getZ()), light);
    }
}

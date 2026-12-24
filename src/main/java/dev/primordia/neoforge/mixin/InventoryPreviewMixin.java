package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.ui.InventoryBodyPreview;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The survival and creative inventories draw the player in a box sized for a human; a creature body is drawn by
 * {@link InventoryBodyPreview} instead, fitted to its real shape. The mouse-follow
 * method hands its angles to this one, so hooking here covers both, and other mods that pass angles directly.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryPreviewMixin {
    @Inject(method = "renderEntityInInventoryFollowsAngle", at = @At("HEAD"), cancellable = true)
    private static void primordia$creatureBody(GuiGraphics g, int x1, int y1, int x2, int y2, int scale, float yOffset,
                                               float angleX, float angleY, LivingEntity entity, CallbackInfo ci) {
        if (InventoryBodyPreview.draw(g, x1, y1, x2, y2, angleX, angleY, entity)) ci.cancel();
    }
}

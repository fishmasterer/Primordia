package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.MenuSkin;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Vanilla-drawn buttons in the title look: maroon lettering, and a gold face for a screen's main action. */
@Mixin(AbstractButton.class)
public abstract class AbstractButtonMixin {
    @ModifyArg(method = "renderWidget", index = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"))
    private ResourceLocation primordia$sprite(ResourceLocation sprite) {
        return MenuSkin.buttonSprite((AbstractButton) (Object) this, sprite);
    }

    /** Maroon (or ink on gold) lettering with no drop shadow; buttons that draw their own label keep it. */
    @Redirect(method = "renderWidget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/AbstractButton;renderString(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;I)V"))
    private void primordia$text(AbstractButton self, GuiGraphics g, Font font, int colour) {
        if (!MenuSkin.buttonLabel(self, g, font, colour)) self.renderString(g, font, colour);
    }
}

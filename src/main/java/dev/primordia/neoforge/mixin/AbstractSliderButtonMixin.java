package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.MenuSkin;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sliders in the title look: a gold fill up to the teal knob, dark lettering. */
@Mixin(AbstractSliderButton.class)
public abstract class AbstractSliderButtonMixin {
    @Shadow
    protected double value;

    @Inject(method = "renderWidget", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"))
    private void primordia$fill(GuiGraphics g, int mx, int my, float pt, CallbackInfo ci) {
        MenuSkin.sliderFill(g, (AbstractSliderButton) (Object) this, value);
    }

    @Redirect(method = "renderWidget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/AbstractSliderButton;renderScrollingString(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;II)V"))
    private void primordia$text(AbstractSliderButton self, GuiGraphics g, Font font, int inset, int colour) {
        if (!MenuSkin.sliderLabel(self, g, font, inset, colour)) ((AbstractWidgetInvoker) self).primordia$renderScrollingString(g, font, inset, colour);
    }
}

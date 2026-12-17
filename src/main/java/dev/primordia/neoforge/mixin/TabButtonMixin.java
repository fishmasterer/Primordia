package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.MenuSkin;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.TabButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Tabs in the title look: dark lettering on tan or gold, with no dark well inside the selected tab. */
@Mixin(TabButton.class)
public abstract class TabButtonMixin {
    @ModifyArg(method = "renderWidget", index = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/TabButton;renderString(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;I)V"))
    private int primordia$text(int colour) {
        return MenuSkin.darkText(colour);
    }

    @Redirect(method = "renderWidget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/TabButton;renderMenuBackground(Lnet/minecraft/client/gui/GuiGraphics;IIII)V"))
    private void primordia$noWell(TabButton self, GuiGraphics g, int x0, int y0, int x1, int y1) {
    }
}

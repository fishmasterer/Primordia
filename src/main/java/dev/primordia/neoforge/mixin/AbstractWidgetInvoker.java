package dev.primordia.neoforge.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets the slider mixin fall back to vanilla's own label drawing. */
@Mixin(AbstractWidget.class)
public interface AbstractWidgetInvoker {
    @Invoker("renderScrollingString")
    void primordia$renderScrollingString(GuiGraphics g, Font font, int inset, int colour);
}

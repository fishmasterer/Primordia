package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.primordia.neoforge.client.HeartsHud;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Hearts, hunger and armour in Primordia's colours, and the hearts a blow just took held in view ({@link HeartsHud}). */
@Mixin(Gui.class)
public abstract class GuiMixin {
    private static final String ICON = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V";

    @WrapOperation(method = {"renderHeart", "renderFood", "renderVehicleHealth"}, at = @At(value = "INVOKE", target = ICON))
    private void primordia$icon(GuiGraphics g, ResourceLocation icon, int x, int y, int w, int h, Operation<Void> blit) {
        HeartsHud.draw(g, icon, x, y, i -> blit.call(g, i, x, y, w, h));
    }

    @WrapOperation(method = "renderArmor", at = @At(value = "INVOKE", target = ICON))
    private static void primordia$armour(GuiGraphics g, ResourceLocation icon, int x, int y, int w, int h, Operation<Void> blit) {
        HeartsHud.draw(g, icon, x, y, i -> blit.call(g, i, x, y, w, h));
    }

    @WrapOperation(method = "renderHealthLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;renderHearts(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/entity/player/Player;IIIIFIIIZ)V"))
    private void primordia$lost(Gui gui, GuiGraphics g, Player p, int x, int y, int row, int hops, float most, int health, int before, int gold, boolean flash, Operation<Void> hearts) {
        hearts.call(gui, g, p, x, y, row, hops, most, health, before, gold, HeartsHud.shows(health, before, flash));
    }
}

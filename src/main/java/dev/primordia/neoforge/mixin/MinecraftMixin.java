package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.primordia.neoforge.client.DoorView;
import dev.primordia.neoforge.client.ElementsClient;
import dev.primordia.neoforge.client.PhoneBridge;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Antennae's echo outlines creatures for the player who has them, and for nobody else. In a colosseum the player's own side has an outline. And on the way through a ship's open
 * doorway ({@link DoorView}) the change of world shows no loading screen, nor a frame without the world.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
    private void primordia$echo(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && (ElementsClient.echoes(entity) || entity instanceof CreatureEntity c && c.ringSide().ours())) cir.setReturnValue(true);
    }

    @WrapWithCondition(method = "setLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;updateScreenAndTick(Lnet/minecraft/client/gui/screens/Screen;)V"))
    private boolean primordia$throughDoorway(Minecraft mc, Screen s) {
        return !DoorView.seamless();
    }

    /** A phone's attack button is held although the game's window has no mouse. */
    @ModifyExpressionValue(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;isMouseGrabbed()Z"))
    private boolean primordia$held(boolean grabbed) {
        return grabbed || PhoneBridge.connected();
    }
}

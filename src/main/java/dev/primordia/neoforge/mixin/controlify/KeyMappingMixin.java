package dev.primordia.neoforge.mixin.controlify;

import dev.primordia.neoforge.client.PadKeys;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** While a controller is in use, a hint that names a key names the button instead. */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Inject(method = "getTranslatedKeyMessage", at = @At("HEAD"), cancellable = true)
    private void primordia$button(CallbackInfoReturnable<Component> cir) {
        PadKeys.button((KeyMapping) (Object) this).ifPresent(cir::setReturnValue);
    }
}

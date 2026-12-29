package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.Touch;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Whoever plays by touch reads of taps, and not of clicks and keys ({@link Touch#words}). */
@Mixin(ClientLanguage.class)
public abstract class ClientLanguageMixin {
    @Inject(method = "getOrDefault", at = @At("RETURN"), cancellable = true)
    private void primordia$touch(String key, String or, CallbackInfoReturnable<String> cir) {
        String words = cir.getReturnValue(), say = Touch.words(key, words);
        if (say != words) cir.setReturnValue(say);
    }
}

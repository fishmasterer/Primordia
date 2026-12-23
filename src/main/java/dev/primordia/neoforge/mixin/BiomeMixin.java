package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.client.PlanetSkies;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Rain is drawn on a planet made wet, though its land was made without any ({@link PlanetSkies#rainsIn}). Only a client's own biomes are ever in that list. */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Inject(method = "hasPrecipitation", at = @At("HEAD"), cancellable = true)
    private void primordia$wet(CallbackInfoReturnable<Boolean> ci) {
        if (PlanetSkies.rainsIn((Biome) (Object) this)) ci.setReturnValue(true);
    }
}

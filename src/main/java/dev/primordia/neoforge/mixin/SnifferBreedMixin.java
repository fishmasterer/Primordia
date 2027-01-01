package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.progress.Progression;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Whoever breeds two sniffers learns their snout. Sniffers lay an egg in place of a young one, so NeoForge's event for a birth never tells of it. */
@Mixin(Sniffer.class)
public abstract class SnifferBreedMixin {
    @Inject(method = "spawnChildFromBreeding", at = @At("HEAD"))
    private void primordia$teachesItsSnout(ServerLevel level, Animal mate, CallbackInfo ci) {
        ServerPlayer by = ((Animal) (Object) this).getLoveCause();
        if (by == null) by = mate.getLoveCause();
        if (by != null) Progression.bred(by, "minecraft:sniffer");
    }
}

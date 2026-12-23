package dev.primordia.neoforge.mixin;

import dev.primordia.neoforge.voyage.PlanetRain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Every world shares the overworld's weather. A story planet's rain follows its water gauge too ({@link PlanetRain}): asked
 * where the game turns the shared answer into this world's own rain, so clients, crops and creatures all follow.
 */
@Mixin(ServerLevel.class)
public abstract class PlanetRainMixin {
    @Redirect(method = "advanceWeatherCycle", at = @At(value = "INVOKE", ordinal = 1, target = "Lnet/minecraft/world/level/storage/WritableLevelData;isRaining()Z"))
    private boolean primordia$rain(WritableLevelData data) {
        return PlanetRain.raining((ServerLevel) (Object) this, data.isRaining());
    }

    @Redirect(method = "advanceWeatherCycle", at = @At(value = "INVOKE", ordinal = 1, target = "Lnet/minecraft/world/level/storage/WritableLevelData;isThundering()Z"))
    private boolean primordia$thunder(WritableLevelData data) {
        return data.isThundering() && PlanetRain.raining((ServerLevel) (Object) this, data.isRaining());
    }
}

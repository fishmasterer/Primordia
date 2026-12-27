package dev.primordia.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.primordia.neoforge.client.PoolWater;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game's own bubbles, glints and dust are made for eyes a hundred times the size: a Spawnling sees them small. */
@Mixin(ParticleEngine.class)
abstract class PoolBitsMixin {
    @ModifyReturnValue(method = "createParticle", require = 0, at = @At("RETURN"))
    private Particle primordia$small(Particle made, ParticleOptions kind) {
        return PoolWater.small(made, kind.getType());
    }
}

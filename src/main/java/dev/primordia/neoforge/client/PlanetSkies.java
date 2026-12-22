package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.worldgen.PlanetAir;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;

/**
 * Each generated planet's own sky, fog and water. Those colours belong to a biome, and a biome is learned at login and
 * shared by many planets. A client is only ever in one world, though, and a generated planet is one biome all over, so
 * on arrival this client's copy of that biome is given the planet's colours. Everything that asks the biome then
 * follows, the game's own renderer and a replacement like Sodium alike.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlanetSkies {
    private PlanetSkies() {}

    /** The sky of a planet with no air: stars and sun as the overworld's, and no clouds. */
    private static final ResourceLocation AIRLESS = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "airless");

    @SubscribeEvent
    public static void effects(RegisterDimensionSpecialEffectsEvent e) {
        e.register(AIRLESS, new DimensionSpecialEffects.OverworldEffects() {
            @Override
            public float getCloudHeight() {
                return Float.NaN;
            }

            @Override
            public float[] getSunriseColor(float time, float partialTick) {
                return null;
            }
        });
    }

    public static void arrive(PlanetAir msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(msg.dimension())) return;
        Biome biome = mc.level.registryAccess().registryOrThrow(Registries.BIOME).get(msg.biome());
        if (biome == null) return;
        biome.specialEffects = tinted(biome.specialEffects, msg);
        mc.level.clearTintCaches(); // sent before the first chunks, so nothing is drawn in the old colours yet
    }

    /** The same effects (particles, sounds) in the planet's colours. */
    private static BiomeSpecialEffects tinted(BiomeSpecialEffects e, PlanetAir msg) {
        var b = new BiomeSpecialEffects.Builder().skyColor(msg.sky().sky()).fogColor(msg.sky().fog()).waterColor(msg.sky().water()).waterFogColor(msg.sky().waterFog())
                .grassColorModifier(e.getGrassColorModifier());
        e.getGrassColorOverride().ifPresent(b::grassColorOverride);
        e.getFoliageColorOverride().ifPresent(b::foliageColorOverride);
        e.getAmbientParticleSettings().ifPresent(b::ambientParticle);
        e.getAmbientLoopSoundEvent().ifPresent(b::ambientLoopSound);
        e.getAmbientMoodSettings().ifPresent(b::ambientMoodSound);
        e.getAmbientAdditionsSettings().ifPresent(b::ambientAdditionsSound);
        b.backgroundMusic(e.getBackgroundMusic().orElse(null));
        return b.build();
    }
}

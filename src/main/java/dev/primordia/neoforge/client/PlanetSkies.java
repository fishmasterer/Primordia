package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.worldgen.PlanetAir;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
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
        var look = biome.getSpecialEffects(); // changed in place: NeoForge keeps the biome's own field to itself
        look.skyColor = msg.sky().sky();
        look.fogColor = msg.sky().fog();
        look.waterColor = msg.sky().water();
        look.waterFogColor = msg.sky().waterFog();
        mc.level.clearTintCaches(); // sent before the first chunks, so nothing is drawn in the old colours yet
    }
}

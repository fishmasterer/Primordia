package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.core.galaxy.PlanetSky;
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
 * shared by many planets. A client is only ever in one world, though, so on arrival this client's copies of the
 * planet's biomes, one for each of its regions, are given its colours. Everything that asks a biome then follows, the
 * game's own renderer and a replacement like Sodium alike, and the game blends one region's air into the next.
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

    /** What was chosen for the world this client is in, and what every biome looked like before it was laid over them. */
    private static dev.primordia.neoforge.voyage.VoyagePayloads.Tint tint;
    private static final java.util.Map<net.minecraft.world.level.biome.BiomeSpecialEffects, PlanetSky> PLAIN = new java.util.IdentityHashMap<>();

    /**
     * A team's colours for a whole planet, over whatever air each part of it has. Biomes are shared by many worlds, so
     * they are put back as soon as this client is anywhere else: the server says so on every arrival.
     */
    public static void tint(dev.primordia.neoforge.voyage.VoyagePayloads.Tint msg) {
        Minecraft mc = Minecraft.getInstance();
        RideSky.undress(); // it keeps a biome's colours of its own
        boolean had = !PLAIN.isEmpty();
        plain();
        tint = msg;
        boolean has = lay(mc);
        if (mc.level != null && (had || has)) {
            mc.level.clearTintCaches();
            mc.levelRenderer.allChanged(); // water is coloured when a section is built
        }
    }

    private static void plain() {
        PLAIN.forEach(PlanetSkies::set);
        PLAIN.clear();
    }

    private static boolean lay(Minecraft mc) {
        if (tint == null || tint.strength() == 0 || mc.level == null || !mc.level.dimension().location().equals(tint.dimension())) return false;
        var colours = new dev.primordia.core.voyage.PlanetTint(tint.sky(), tint.water(), tint.strength());
        for (Biome b : mc.level.registryAccess().registryOrThrow(Registries.BIOME)) {
            var look = b.getSpecialEffects();
            PlanetSky own = new PlanetSky(look.skyColor, look.fogColor, look.waterColor, look.waterFogColor);
            if (PLAIN.putIfAbsent(look, own) == null) set(look, colours.over(own));
        }
        return true;
    }

    private static void set(net.minecraft.world.level.biome.BiomeSpecialEffects look, PlanetSky to) {
        look.skyColor = to.sky();
        look.fogColor = to.fog();
        look.waterColor = to.water();
        look.waterFogColor = to.waterFog();
    }

    /** Leaving the server: the next one's biomes are its own. */
    static void left() {
        plain();
        tint = null;
    }

    public static void arrive(PlanetAir msg) {
        plain(); // these are the planet's own colours; the server sends the team's after them
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().equals(msg.dimension())) return;
        var biomes = mc.level.registryAccess().registryOrThrow(Registries.BIOME);
        for (PlanetAir.Region region : msg.regions()) {
            Biome biome = biomes.get(region.biome());
            if (biome == null) continue;
            set(biome.getSpecialEffects(), region.sky()); // changed in place: NeoForge keeps the biome's own field to itself
        }
        mc.level.clearTintCaches(); // sent before the first chunks, so nothing is drawn in the old colours yet
    }
}

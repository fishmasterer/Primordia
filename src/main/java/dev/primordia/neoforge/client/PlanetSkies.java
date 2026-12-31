package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.core.galaxy.PlanetSky;
import dev.primordia.core.voyage.WaterRules;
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

import java.util.Optional;
import java.util.Set;

/**
 * Each generated planet's own sky, fog, water, grass and leaves. Those colours belong to a biome, and a biome is learned at login and
 * shared by many planets. A client is only ever in one world, though, so on arrival this client's copies of the
 * planet's biomes, one for each of its regions, are given its colours. Everything that asks a biome then follows, the
 * game's own renderer and a replacement like Sodium alike, and the game blends one region's air into the next.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlanetSkies {
    private PlanetSkies() {}

    /** The sky of a planet with no air: stars and sun as the overworld's, and no clouds. */
    private static final ResourceLocation AIRLESS = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "airless");
    /** The sky of a planet with air: the overworld's, with the planet's own sun, moons, ring and giant. */
    private static final ResourceLocation PLANET = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "planet");

    /** The sky of a story planet: the overworld's, with its own star's sun. */
    private static final ResourceLocation STORY = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "story");

    @SubscribeEvent
    public static void effects(RegisterDimensionSpecialEffectsEvent e) {
        e.register(AIRLESS, new PlanetSkyEffects(false));
        e.register(PLANET, new PlanetSkyEffects(true));
        e.register(STORY, new PlanetSkyEffects(true));
    }

    /** What was chosen for the world this client is in, and what every biome looked like before it was laid over them. */
    private static dev.primordia.neoforge.voyage.VoyagePayloads.Tint tint;
    private static final java.util.Map<net.minecraft.world.level.biome.BiomeSpecialEffects, PlanetSky> PLAIN = new java.util.IdentityHashMap<>();

    /**
     * A team's colours for a whole planet, over whatever air each part of it has. Biomes are shared by many worlds, so
     * they are put back as soon as this client is anywhere else: the server says so on every arrival.
     */
    public static void tint(dev.primordia.neoforge.voyage.VoyagePayloads.Tint msg) {
        ThinAir.told(msg.dimension(), msg.air());
        Minecraft mc = Minecraft.getInstance();
        // Water counts only as far as it shows: a gauge that moves a point must not draw the world again.
        String shows = msg.dimension() + " " + msg.sky() + " " + msg.water() + " " + msg.strength() + " " + dryness(msg.gauge()) + " " + (msg.gauge() > WaterRules.RAINS);
        if (shows.equals(laid)) return;
        RideSky.undress(); // it keeps a biome's colours of its own
        boolean had = !PLAIN.isEmpty();
        plain();
        tint = msg;
        boolean has = lay(mc);
        laid = shows;
        if (mc.level != null && (had || has)) {
            mc.level.clearTintCaches();
            mc.levelRenderer.allChanged(); // water is coloured when a section is built
        }
    }

    /** What is laid over the biomes now, or null. */
    private static String laid;

    /** How dry a planet's plants look, in eight steps. */
    private static double dryness(int gauge) {
        return Math.round(WaterRules.dry(gauge) * 8) / 8.0;
    }

    /** What a biome's plants looked like before their planet dried. */
    private record Plants(Optional<Integer> grass, Optional<Integer> leaves) {}

    private static final java.util.Map<net.minecraft.world.level.biome.BiomeSpecialEffects, Plants> GREEN = new java.util.IdentityHashMap<>();
    /** The biomes of a story planet so wet that rain falls on it, whatever its land was made for. Never changed once set: chunks are drawn on other threads. */
    private static volatile Set<Biome> wet = Set.of();

    /** Whether this client sees rain in a biome that has none of its own. */
    public static boolean rainsIn(Biome biome) {
        return wet.contains(biome);
    }

    /** Dead grass, which is what a dry planet's comes to. */
    private static final int STRAW = 0xC2A860;

    private static void dry(Biome b, net.minecraft.world.level.biome.BiomeSpecialEffects look, double how) {
        GREEN.put(look, new Plants(look.grassColorOverride, look.foliageColorOverride));
        var climate = b.getModifiedClimateSettings();
        double warm = net.minecraft.util.Mth.clamp(climate.temperature(), 0, 1), rain = net.minecraft.util.Mth.clamp(climate.downfall(), 0, 1);
        look.grassColorOverride = Optional.of(WaterRules.mix(look.grassColorOverride.orElseGet(() -> net.minecraft.world.level.GrassColor.get(warm, rain)), STRAW, how));
        look.foliageColorOverride = Optional.of(WaterRules.mix(look.foliageColorOverride.orElseGet(() -> net.minecraft.world.level.FoliageColor.get(warm, rain)), STRAW, how));
    }

    private static void plain() {
        PLAIN.forEach(PlanetSkies::set);
        PLAIN.clear();
        GREEN.forEach((look, was) -> {
            look.grassColorOverride = was.grass;
            look.foliageColorOverride = was.leaves;
        });
        GREEN.clear();
        laid = null;
        wet = Set.of();
    }

    private static boolean lay(Minecraft mc) {
        wet = Set.of();
        if (tint == null || mc.level == null || !mc.level.dimension().location().equals(tint.dimension())) return false;
        double dry = dryness(tint.gauge());
        // A generated planet's storms are drawn by PlanetWeatherClient, inside their cells only.
        boolean rains = tint.gauge() > WaterRules.RAINS && dev.primordia.core.galaxy.PlanetId.ofDimension(tint.dimension().toString()).isEmpty();
        if (tint.strength() == 0 && dry == 0 && !rains) return false;
        Set<Biome> rainy = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        var colours = new dev.primordia.core.voyage.PlanetTint(tint.sky(), tint.water(), tint.strength());
        for (Biome b : mc.level.registryAccess().registryOrThrow(Registries.BIOME)) {
            var look = b.getSpecialEffects();
            PlanetSky own = new PlanetSky(look.skyColor, look.fogColor, look.waterColor, look.waterFogColor);
            if (rains) rainy.add(b);
            if (PLAIN.putIfAbsent(look, own) != null) continue;
            if (tint.strength() > 0) set(look, colours.over(own));
            if (dry > 0) dry(b, look, dry);
        }
        wet = rainy;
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
        PlanetLeaves.painted(null);
        ThinAir.told(null, true);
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
            var look = biome.getSpecialEffects();
            set(look, region.sky()); // changed in place: NeoForge keeps the biome's own field to itself
            look.grassColorOverride = region.plants().map(dev.primordia.core.galaxy.PlanetPlants::grass);
            look.foliageColorOverride = region.plants().map(dev.primordia.core.galaxy.PlanetPlants::leaves);
        }
        PlanetLeaves.painted(msg.regions().stream().anyMatch(r -> r.plants().isPresent()) ? msg.dimension() : null);
        mc.level.clearTintCaches(); // sent before the first chunks, so nothing is drawn in the old colours yet
    }
}

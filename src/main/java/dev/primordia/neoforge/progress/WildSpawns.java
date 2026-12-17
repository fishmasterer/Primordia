package dev.primordia.neoforge.progress;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.wild.PlayerDesigns;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Builds a wild creature's design from the biome it spawns in: starter parts plus that biome's native parts. Some
 * herds are instead players' own designs living wild ({@link PlayerDesigns}).
 */
public final class WildSpawns {
    private WildSpawns() {}

    /** How many wild species live in each biome. */
    public static final int SPECIES_PER_BIOME = 4;

    /** Players this close to a new herd never see their own species in it (beyond the spawner's far range). */
    public static final int NO_OWN_DESIGNS_RANGE = 128;


    /**
     * A design for a new wild creature: one of the biome's few species, so creatures of a species look alike and
     * share a species id (the genome id), which reputation is tracked by.
     */
    public static Genome designFor(ServerLevel level, BlockPos pos, long seed) {
        var player = playerDesign(level, pos, seed);
        if (player.isPresent()) return player.get();
        var biome = level.getBiome(pos);
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        return designFor(level, biomeId, biome, Math.floorMod(seed, SPECIES_PER_BIOME));
    }

    /** A herd member for one of the biome's species slots (0 to 3), or a player's design living wild if allowed. */
    public static Genome designForSlot(ServerLevel level, BlockPos pos, long seed, int slot, boolean playerDesigns) {
        if (playerDesigns) {
            var player = playerDesign(level, pos, seed);
            if (player.isPresent()) return player.get();
        }
        var biome = level.getBiome(pos);
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("unknown");
        return designFor(level, biomeId, biome, Math.floorMod(slot, SPECIES_PER_BIOME));
    }

    /**
     * Whether a herd is a player's design ({@link PlayerDesigns}). Only on the server thread: chunk generation
     * spawns run on worker threads, where the species registry isn't safe to read, so those herds stay native.
     */
    public static java.util.Optional<Genome> playerDesign(ServerLevel level, BlockPos pos, long seed) {
        var server = level.getServer();
        if (server == null || !server.isSameThread()) return java.util.Optional.empty();
        double chance = dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.WILD_PLAYER_DESIGNS);
        if (chance <= 0) return java.util.Optional.empty();
        SpeciesRegistry registry = SpeciesRegistry.get(server);
        // Never a nearby player's own species: you meet other players' creatures, not copies of yourself.
        var nearby = new java.util.HashSet<java.util.UUID>();
        for (var p : level.players())
            if (p.blockPosition().distSqr(pos) <= NO_OWN_DESIGNS_RANGE * NO_OWN_DESIGNS_RANGE) nearby.add(p.getUUID());
        var design = PlayerDesigns.pick(seed, chance, registry.all(), nearby, PartDataLoader.INSTANCE);
        design.ifPresent(g -> registry.ensureWild(g, g.name())); // so the journal and reputation can name the wild line
        return design;
    }

    /** Species number {@code index} (0 to SPECIES_PER_BIOME - 1) of a biome: the same design every time. */
    public static Genome designFor(ServerLevel level, String biomeId, net.minecraft.core.Holder<Biome> biome, int index) {
        long seed = level.getSeed() * 31 + biomeId.hashCode() * 0x9E3779B97F4A7C15L + index;
        List<PartDefinition> common = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            if (def.unlock().type() == UnlockRule.Type.STARTER) common.add(def);
        }
        var climate = climate(biome);
        return WildDesigns.generate(new Random(seed), dev.primordia.core.wild.BodyPlan.forSpecies(level.getSeed(), biomeId, index, climate),
                climate, common, nativeParts(biome), PartDataLoader.INSTANCE);
    }

    /**
     * The species of a niche no original species fills (a slot-less niche): its own design, the same every time in a
     * world, built on one of the niche's allowed body plans.
     */
    public static Genome designForNiche(ServerLevel level, String biomeId, net.minecraft.core.Holder<Biome> biome,
                                        dev.primordia.core.wild.spawn.Niche niche) {
        long seed = level.getSeed() * 31 + biomeId.hashCode() * 0x9E3779B97F4A7C15L + niche.id().hashCode() * 0x632BE59BD9B4E019L;
        List<PartDefinition> common = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            if (def.unlock().type() == UnlockRule.Type.STARTER) common.add(def);
        }
        var climate = climate(biome);
        List<Integer> allowed = new ArrayList<>();
        var plans = dev.primordia.core.wild.BodyPlan.ALL;
        for (int i = 0; i < plans.size(); i++) if (niche.body().plans().contains(plans.get(i).name())) allowed.add(i);
        int plan = allowed.isEmpty()
                ? dev.primordia.core.wild.BodyPlan.forSpecies(level.getSeed(), biomeId, SPECIES_PER_BIOME + Math.floorMod(niche.id().hashCode(), 8), climate)
                : allowed.get(Math.floorMod(seed, allowed.size()));
        Genome g = WildDesigns.generate(new Random(seed), plan, climate, common, nativeParts(biome), PartDataLoader.INSTANCE);
        boolean water = niche.context() == dev.primordia.core.wild.spawn.Niche.Context.WATER
                || niche.context() == dev.primordia.core.wild.spawn.Niche.Context.SURFACE;
        if (water && !dev.primordia.core.part.StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities()
                .contains(dev.primordia.core.companion.Abilities.SWIM)) { // a school always has a swim part
            var fin = PartDataLoader.INSTANCE.get("primordia:fin_tail");
            if (fin.isPresent()) g = dev.primordia.core.genome.GenomeEdits.addPart(g, fin.get());
        }
        if (niche.context() == dev.primordia.core.wild.spawn.Niche.Context.AIR && !dev.primordia.core.part.StatCalculator
                .profile(g, PartDataLoader.INSTANCE).abilities().contains(dev.primordia.core.companion.Abilities.GLIDE)) { // a glider always has wings
            var wings = PartDataLoader.INSTANCE.get("primordia:wing_membrane");
            if (wings.isPresent()) g = dev.primordia.core.genome.GenomeEdits.addPart(g, wings.get());
        }
        return g;
    }

    /** A biome's climate: a Nether biome's own, or from NeoForge's common hot and cold overworld tags (see {@link dev.primordia.core.wild.Climate}). */
    public static dev.primordia.core.wild.Climate climate(net.minecraft.core.Holder<Biome> biome) {
        // The five Nether biomes each have their own coat and body plans (see NetherRules).
        var nether = biome.unwrapKey().flatMap(k -> dev.primordia.core.wild.NetherRules.climateOf(k.location().toString()));
        if (nether.isPresent()) return nether.get();
        if (biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_COLD_OVERWORLD)) return dev.primordia.core.wild.Climate.COLD;
        if (biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_HOT_OVERWORLD)) return dev.primordia.core.wild.Climate.HOT;
        return dev.primordia.core.wild.Climate.TEMPERATE;
    }

    /** The fossil parts native to a biome. */
    public static List<PartDefinition> nativeParts(net.minecraft.core.Holder<Biome> biome) {
        List<PartDefinition> out = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            UnlockRule r = def.unlock();
            if (r.type() != UnlockRule.Type.FOSSIL) continue;
            ResourceLocation tag = ResourceLocation.tryParse(r.where());
            if (tag != null && biome.is(TagKey.<Biome>create(Registries.BIOME, tag))) out.add(def);
        }
        return out;
    }
}

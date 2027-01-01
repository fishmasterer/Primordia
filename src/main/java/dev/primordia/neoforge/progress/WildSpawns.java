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
        var biome = dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, pos);
        String biomeId = dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeId(biome);
        return designFor(level, biomeId, biome, Math.floorMod(seed, SPECIES_PER_BIOME));
    }

    /** A herd member for one of the biome's species slots (0 to 3), or a player's design living wild if allowed. */
    public static Genome designForSlot(ServerLevel level, BlockPos pos, long seed, int slot, boolean playerDesigns) {
        if (playerDesigns) {
            var player = playerDesign(level, pos, seed);
            if (player.isPresent()) return player.get();
        }
        var biome = dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, pos);
        String biomeId = dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeId(biome);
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
        if (level instanceof dev.primordia.neoforge.worldgen.PlanetLevel planet && !planet.recipe().life().homes().isEmpty()) {
            var here = dev.primordia.core.wild.PlanetNatives.on(planet.recipe(), dev.primordia.neoforge.worldgen.RegionBiomes.regionOf(biome));
            if (here.isEmpty()) here = dev.primordia.core.wild.PlanetNatives.of(planet.recipe());
            if (!here.isEmpty()) return designForNative(planet.recipe(), here.get(Math.floorMod(index, here.size())));
        }
        return designFor(level.getSeed(), biomeId, biome, index);
    }

    /** The same, for a world by its seed: a generated planet's species can be told while it is closed. */
    public static Genome designFor(long world, String biomeId, net.minecraft.core.Holder<Biome> biome, int index) {
        long seed = world * 31 + biomeId.hashCode() * 0x9E3779B97F4A7C15L + index;
        List<PartDefinition> common = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            if (def.unlock().type() == UnlockRule.Type.STARTER) common.add(def);
        }
        var climate = climate(biome);
        var land = land(biome);
        return dev.primordia.core.wild.WildPatterns.wear(WildDesigns.generate(new Random(seed), dev.primordia.core.wild.BodyPlan.forSpecies(world, biomeId, index, climate, land, WildLooks.pool()),
                climate, land, WildLooks.pool(), common, nativeParts(biome), PartDataLoader.INSTANCE), land);
    }

    /**
     * A rival city's own people: a design of their land's climate and parts, but drawn from the city's seed rather
     * than the biome's four species slots, so two cities in the same biome don't share one body (0.24.6 playtest:
     * "the people from 2 different cities look the exact same"). The same every time for the same city.
     */
    public static Genome designForCity(ServerLevel level, String biomeId, net.minecraft.core.Holder<Biome> biome, long citySeed) {
        long seed = level.getSeed() * 31 + citySeed * 0x9E3779B97F4A7C15L + 0x2545F4914F6CDD1DL;
        List<PartDefinition> common = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            if (def.unlock().type() == UnlockRule.Type.STARTER) common.add(def);
        }
        var climate = climate(biome);
        var land = land(biome);
        int plan = dev.primordia.core.wild.BodyPlan.forSpecies(level.getSeed(), biomeId, (int) Math.floorMod(citySeed, 1L << 20), climate, land, WildLooks.pool());
        return WildDesigns.generate(new Random(seed), plan, climate, land, WildLooks.pool(), common, nativeParts(biome), PartDataLoader.INSTANCE);
    }

    /**
     * The species of a niche no original species fills (a slot-less niche): its own design, the same every time in a
     * world, built on one of the niche's allowed body plans.
     */
    public static Genome designForNiche(ServerLevel level, String biomeId, net.minecraft.core.Holder<Biome> biome,
                                        dev.primordia.core.wild.spawn.Niche niche) {
        if (level instanceof dev.primordia.neoforge.worldgen.PlanetLevel planet && !planet.recipe().life().homes().isEmpty()) {
            var who = dev.primordia.core.wild.PlanetNatives.byNiche(planet.recipe(), niche.id());
            if (who.isPresent()) return designForNative(planet.recipe(), who.get());
        }
        return designForNiche(level.getSeed(), biomeId, biome, niche);
    }

    /** A species of a generated planet whose regions have creatures of their own. */
    public static Genome designForNative(dev.primordia.core.galaxy.PlanetRecipe planet, dev.primordia.core.wild.PlanetNatives.Native who) {
        return dev.primordia.core.wild.PlanetNatives.design(planet, who, PartDataLoader.INSTANCE.all().values(), PartDataLoader.INSTANCE);
    }

    public static Genome designForNiche(long world, String biomeId, net.minecraft.core.Holder<Biome> biome,
                                        dev.primordia.core.wild.spawn.Niche niche) {
        long seed = world * 31 + biomeId.hashCode() * 0x9E3779B97F4A7C15L + niche.id().hashCode() * 0x632BE59BD9B4E019L;
        List<PartDefinition> common = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            if (def.unlock().type() == UnlockRule.Type.STARTER) common.add(def);
        }
        var climate = climate(biome);
        int era = WildLooks.era(niche);
        var pool = WildLooks.pool(era);
        var land = land(biome, era);
        List<Integer> allowed = new ArrayList<>();
        var plans = dev.primordia.core.wild.BodyPlan.ALL;
        // A plan younger than the world's species is not one of theirs, whatever a niche lists.
        for (int i = 0; i < pool.plans(); i++) if (niche.body().plans().contains(plans.get(i).name())) allowed.add(i);
        // In a land, the niche's plan that suits the land best comes up most; before lands, any of them alike.
        int plan = allowed.isEmpty()
                ? dev.primordia.core.wild.BodyPlan.forSpecies(world, biomeId, SPECIES_PER_BIOME + Math.floorMod(niche.id().hashCode(), 8), climate, land, pool)
                : land != null && !climate.isNether() ? dev.primordia.core.wild.BodyPlan.inLand(seed, allowed, land, pool).get(0)
                : allowed.get(Math.floorMod(seed, allowed.size()));
        // A niche's diet and abilities are part of what it is: try a few designs until one fits (else keep the first).
        var natives = nativeParts(biome, pool);
        Genome g = WildDesigns.generate(new Random(seed), plan, climate, land, pool, common, natives, PartDataLoader.INSTANCE);
        for (int i = 1; i < DESIGN_TRIES && !fits(g, niche); i++) {
            Genome next = WildDesigns.generate(new Random(seed + i * 0x9E3779B97F4A7C15L), plan, climate, land, pool, common, natives, PartDataLoader.INSTANCE);
            if (fits(next, niche)) g = next;
        }
        if (!niche.body().diet().isEmpty() && !fits(g, niche)) g = withDiet(g, niche.body().diet(), common, natives, pool, seed);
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
        if (dev.primordia.core.wild.DeepLife.of(niche.id()) == dev.primordia.core.wild.DeepLife.Way.LISTEN)
            g = g.withParts(g.parts().stream().filter(p -> PartDataLoader.INSTANCE.get(p.partId()).map(d -> !d.slot().is(dev.primordia.core.part.PartSlot.EYES)).orElse(true)).toList());
        for (String id : niche.body().parts()) { // what every one of this niche wears
            var part = PartDataLoader.INSTANCE.get(id);
            if (part.isEmpty() || g.parts().stream().anyMatch(p -> p.partId().equals(id))) continue;
            if (part.get().slot().is(dev.primordia.core.part.PartSlot.MOUTH))
                g = g.withParts(g.parts().stream().filter(p -> PartDataLoader.INSTANCE.get(p.partId()).map(d -> !d.slot().is(dev.primordia.core.part.PartSlot.MOUTH)).orElse(true)).toList());
            g = dev.primordia.core.genome.GenomeEdits.addPart(g, part.get());
        }
        return dev.primordia.core.wild.WildPatterns.wear(g, land);
    }

    /** How many designs a niche tries for one that matches its diet and abilities. */
    static final int DESIGN_TRIES = 24;

    /** The design with its mouths swapped for a wild mouth of one of {@code diets} (same placement), if there is one. */
    /**
     * A wild event's creature (brief L): one fixed body plan ({@code plan}, a {@link dev.primordia.core.wild.BodyPlan}
     * name) in the style of the land at {@code pos}, with a meat-eater's mouth, and a swim part when {@code swims}. The
     * same body every time for one biome and {@code salt}, so a place's Night Lurker always looks the part.
     */
    public static Genome designForEvent(ServerLevel level, BlockPos pos, String plan, String salt, boolean swims) {
        var biome = dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(level, pos);
        String biomeId = dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeId(biome);
        long seed = level.getSeed() * 31 + biomeId.hashCode() * 0x9E3779B97F4A7C15L + salt.hashCode() * 0x632BE59BD9B4E019L;
        List<PartDefinition> common = new ArrayList<>();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values())
            if (def.unlock().type() == UnlockRule.Type.STARTER) common.add(def);
        var climate = climate(biome);
        var plans = dev.primordia.core.wild.BodyPlan.ALL;
        int index = -1;
        for (int i = 0; i < plans.size(); i++) if (plans.get(i).name().equals(plan)) index = i;
        var natives = nativeParts(biome);
        Genome g = WildDesigns.generate(new Random(seed), index, climate, land(biome), WildLooks.pool(), common, natives, PartDataLoader.INSTANCE);
        if (!dev.primordia.core.progress.Diet.of(g, PartDataLoader.INSTANCE).eatsMeat())
            g = withDiet(g, List.of("carnivore", "omnivore"), common, natives, WildLooks.pool(), seed);
        if (swims && !dev.primordia.core.part.StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities()
                .contains(dev.primordia.core.companion.Abilities.SWIM)) {
            var fin = PartDataLoader.INSTANCE.get("primordia:fin_tail");
            if (fin.isPresent()) g = dev.primordia.core.genome.GenomeEdits.addPart(g, fin.get());
        }
        return g;
    }

    static Genome withDiet(Genome g, List<String> diets, List<PartDefinition> common, List<PartDefinition> natives,
                           dev.primordia.core.wild.WildPool pool, long seed) {
        List<PartDefinition> mouths = new ArrayList<>();
        for (List<PartDefinition> from : List.of(common, natives))
            for (PartDefinition d : from)
                if (d.slot().is(dev.primordia.core.part.PartSlot.MOUTH) && diets.contains(d.diet().id()) && !mouths.contains(d)) mouths.add(d);
        if (mouths.isEmpty()) // none in this biome's pool: any mouth wild life may carry (starter and fossil parts)
            for (PartDefinition d : pool.of(PartDataLoader.INSTANCE.all().values()))
                if (d.slot().is(dev.primordia.core.part.PartSlot.MOUTH) && diets.contains(d.diet().id())
                        && dev.primordia.core.wild.PlayerDesigns.wildPart(d, PartDataLoader.INSTANCE)) mouths.add(d);
        if (mouths.isEmpty()) return g;
        mouths.sort(java.util.Comparator.comparing(PartDefinition::id));
        PartDefinition mouth = mouths.get(Math.floorMod(seed, mouths.size()));
        List<dev.primordia.core.genome.PartPlacement> parts = new ArrayList<>();
        for (var p : g.parts()) {
            var def = PartDataLoader.INSTANCE.get(p.partId());
            parts.add(def.isPresent() && def.get().slot().is(dev.primordia.core.part.PartSlot.MOUTH)
                    ? new dev.primordia.core.genome.PartPlacement(mouth.id(), p.seg(), p.angleDeg(), p.offset(), p.scale(), p.mirror(), p.shape())
                    : p);
        }
        Genome out = g.withParts(parts);
        if (dev.primordia.core.progress.Diet.of(out, PartDataLoader.INSTANCE) == dev.primordia.core.progress.Diet.NONE)
            out = dev.primordia.core.genome.GenomeEdits.addPart(out, mouth); // it had no mouth at all
        return out;
    }

    /** Whether a design has a diet the niche allows and every ability it asks for, and for a newcomer whether the draw gave it the niche's parts, on an animal such a mouth belongs to. */
    static boolean fits(Genome g, dev.primordia.core.wild.spawn.Niche niche) {
        var body = niche.body();
        if (!body.diet().isEmpty() && !body.diet().contains(dev.primordia.core.progress.Diet.of(g, PartDataLoader.INSTANCE).id())) return false;
        if (niche.newcomer()) {
            var worn = g.parts().stream().map(dev.primordia.core.genome.PartPlacement::partId).collect(java.util.stream.Collectors.toSet());
            if (!worn.containsAll(body.parts())) return false;
            if (body.parts().stream().anyMatch(id -> PartDataLoader.INSTANCE.get(id).filter(d -> d.slot().is(dev.primordia.core.part.PartSlot.MOUTH)).isPresent())
                    && !WildDesigns.faceSuits(g, PartDataLoader.INSTANCE)) return false;
        }
        if (body.abilities().isEmpty()) return true;
        var have = dev.primordia.core.part.StatCalculator.profile(g, PartDataLoader.INSTANCE).abilities();
        for (String a : body.abilities()) if (!have.contains(a)) return false;
        return true;
    }

    /** A biome's climate: a Nether biome's own, or from NeoForge's common hot and cold overworld tags (see {@link dev.primordia.core.wild.Climate}). */
    public static dev.primordia.core.wild.Climate climate(net.minecraft.core.Holder<Biome> biome) {
        // The five Nether biomes each have their own coat and body plans (see NetherRules).
        var nether = biome.unwrapKey().flatMap(k -> dev.primordia.core.wild.NetherRules.climateOf(k.location().toString()));
        if (nether.isPresent()) return nether.get();
        for (var planet : PLANET_CLIMATES.entrySet()) if (biome.is(planet.getKey())) return planet.getValue();
        if (biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_COLD_OVERWORLD)) return dev.primordia.core.wild.Climate.COLD;
        if (biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_HOT_OVERWORLD)) return dev.primordia.core.wild.Climate.HOT;
        return dev.primordia.core.wild.Climate.TEMPERATE;
    }

    /**
     * The land a biome's species are made for ({@link dev.primordia.core.wild.Land}), or null: in a world begun before
     * lands ({@link WildLooks}), in the Nether and on the planets, which have looks of their own, and in the sea and caves.
     */
    public static dev.primordia.core.wild.Land land(net.minecraft.core.Holder<Biome> biome) { return land(biome, WildLooks.era()); }

    /** The same for species made the way {@code era} says. */
    static dev.primordia.core.wild.Land land(net.minecraft.core.Holder<Biome> biome, int era) {
        if (!WildLooks.lands(era) || climate(biome).isNether()) return null;
        String id = biome.unwrapKey().map(k -> k.location().toString()).orElse("");
        return dev.primordia.core.wild.Land.of(id, dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeTags(biome)).orElse(null);
    }

    /** The planets' biome tags (Voyage) with the climate their species take. */
    static final java.util.Map<TagKey<Biome>, dev.primordia.core.wild.Climate> PLANET_CLIMATES = java.util.Map.of(
            planetTag("is_hush"), dev.primordia.core.wild.Climate.HUSH, planetTag("is_selke"), dev.primordia.core.wild.Climate.SELKE,
            planetTag("is_scald"), dev.primordia.core.wild.Climate.SCALD, planetTag("is_brumal"), dev.primordia.core.wild.Climate.BRUMAL,
            planetTag("is_verdance"), dev.primordia.core.wild.Climate.VERDANCE, planetTag("is_loft"), dev.primordia.core.wild.Climate.LOFT);

    private static TagKey<Biome> planetTag(String path) {
        return TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("primordia", path));
    }

    /**
     * The parts native to a biome: its fossil parts, and on a planet the parts of the planet's own family (which only
     * its apex gives up, so the planet's species wear them but befriending one doesn't unlock them).
     */
    public static List<PartDefinition> nativeParts(net.minecraft.core.Holder<Biome> biome) { return nativeParts(biome, WildLooks.pool()); }

    /** The same, of the parts that {@code pool} knows. */
    static List<PartDefinition> nativeParts(net.minecraft.core.Holder<Biome> biome, dev.primordia.core.wild.WildPool pool) {
        List<PartDefinition> out = new ArrayList<>();
        boolean alien = climate(biome).isAlien();
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values()) {
            UnlockRule r = def.unlock();
            if (r.type() != UnlockRule.Type.FOSSIL && !(alien && dev.primordia.core.voyage.SurveyRules.apexOnly(def))) continue;
            ResourceLocation tag = ResourceLocation.tryParse(r.where());
            if (tag != null && biome.is(TagKey.<Biome>create(Registries.BIOME, tag))) out.add(def);
        }
        return pool.of(out);
    }
}

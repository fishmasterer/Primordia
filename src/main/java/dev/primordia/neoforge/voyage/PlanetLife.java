package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.galaxy.PlanetMinerals;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.journal.PlanetPage;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.progress.PlanetArenas;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Life on the planets (space-stage-plan.md step 3), built from what the home world already has. A planet's species
 * come from the species generator and the wild spawner, through its biome's habitat file and its own climate, and wear
 * the planet's part family. The Survey Lens writes them into the journal's Planets tab. The planet's apex is an
 * ordinary apex ({@link ApexDesigns}) at the Waymark: defeat it, or survey every species and calm it with the Impress
 * displays. Either way it gives up the family's Genetic Samples and the Waymark gives its mark.
 * Rules: {@link SurveyRules}. Saved in {@link Voyage.Data}.
 */
public final class PlanetLife {
    private PlanetLife() {}

    static void register() {
        WorldClock.everyPlayer(20, PlanetLife::second);
    }

    // ---- who and what ------------------------------------------------------------------------------------------

    /** Whether a player has Voyage's tools: their own Civilization finished. A passenger can still survey. */
    public static boolean tools(ServerPlayer p) {
        return StageRules.allows(Voyage.holdings(p), StageRules.Feature.VOYAGE_TOOLS);
    }

    /** Every planet a player has landed on that still has a recipe or a file, those from before firsts were kept too. */
    public static List<Planet> landedOn(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Set<String> ids = new java.util.LinkedHashSet<>();
        for (String id : d.planetsOf(p.getUUID())) if (d.firsts(p.getUUID(), id).contains(SurveyRules.LANDED)) ids.add(id);
        Set<String> marks = d.drives(p.getUUID());
        for (String id : Planets.all().keySet()) if (marks.contains(dev.primordia.core.voyage.PlanetRules.landedMark(id))) ids.add(id);
        return ids.stream().flatMap(id -> Planets.get(id).stream()).toList();
    }

    public static void forTestsLanded(ServerPlayer p, String planet) {
        Voyage.Data.get(p.server).addFirst(p.getUUID(), planet, SurveyRules.LANDED);
    }

    public static Set<String> firsts(ServerPlayer p, String planet) {
        return Voyage.Data.get(p.server).firsts(p.getUUID(), planet);
    }

    /**
     * A planet's species: one for each niche of its biome's habitat, exactly as the wild spawner fills them (a niche
     * matched to one of the biome's four original species, or a species of the niche's own). The same in every world
     * of one seed.
     */
    public static List<Genome> species(ServerLevel level, Planet planet) {
        // A species lost to sickness is gone from that planet (Sicknesses).
        return species0(level, planet).stream().filter(g -> !Sicknesses.gone(level.getServer(), planet.dimension(), g.id().toString())).toList();
    }

    private static List<Genome> species0(ServerLevel level, Planet planet) {
        Planet.Life life = planet.life();
        // A place with an apex but no family (the Kiln) has no species of its own.
        ResourceLocation id = life.isNone() || life.tag().isEmpty() ? null : ResourceLocation.tryParse(life.biome());
        if (id == null) return List.of();
        // A generated planet has its own seed and biome, whatever world this is asked in.
        var made = RuntimePlanets.recipe(level.getServer(), planet.dimension());
        if (made.isPresent() && !made.get().life().homes().isEmpty())
            return dev.primordia.core.wild.PlanetNatives.of(made.get()).stream().map(n -> WildSpawns.designForNative(made.get(), n)).toList();
        long world = made.map(PlanetRecipe::seed).orElseGet(() -> level.getServer().overworld().getSeed());
        if (made.isPresent()) id = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, made.get().archetype());
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolder(ResourceKey.create(Registries.BIOME, id));
        if (biome.isEmpty()) return List.of();
        List<Genome> out = new ArrayList<>();
        Set<UUID> seen = new LinkedHashSet<>();
        for (var niche : dev.primordia.neoforge.wild.spawn.NicheSpecies.resolveFor(level.getServer(), made, biome.get()).niches()) {
            Genome g = niche.slot() >= 0 ? WildSpawns.designFor(world, life.biome(), biome.get(), niche.slot())
                    : WildSpawns.designForNiche(world, life.biome(), biome.get(), niche);
            if (seen.add(g.id())) out.add(g);
        }
        return out;
    }

    static List<String> speciesIds(ServerLevel level, Planet planet) {
        return species(level, planet).stream().map(g -> g.id().toString()).toList();
    }

    /** The parts of a planet's family: the ones whose unlock names the planet's biome tag. */
    public static List<String> family(Planet planet) {
        List<String> out = new ArrayList<>();
        if (planet.life().tag().isEmpty()) return out;
        for (PartDefinition def : PartDataLoader.INSTANCE.all().values())
            if (SurveyRules.apexOnly(def) && def.unlock().where().equals(planet.life().tag())) out.add(def.id());
        out.sort(null);
        return out;
    }

    /**
     * A planet's voice: the display its family's strongest display part makes (Hush: Glow, Selke: Dance, Scald: Flare,
     * Brumal: Call). Its apex answers that display alone, so the part you sample on one world is a voice you carry on.
     */
    public static Optional<dev.primordia.core.social.Display> voice(Planet planet) {
        return voices(planet).stream().findFirst();
    }

    /**
     * Every voice of a planet, strongest first: the displays its family's parts make at power 2 or more. The ring
     * planets have one. The outer planets have two (Verdance: Glow and Flare, Loft: Dance and Call), so their apexes
     * ask for both.
     */
    public static List<dev.primordia.core.social.Display> voices(Planet planet) {
        List<PartDefinition> parts = new ArrayList<>();
        for (String id : family(planet)) {
            PartDefinition def = PartDataLoader.INSTANCE.all().get(id);
            if (def != null && def.display().power() >= 2 && dev.primordia.core.social.Display.of(def.display().type()).isPresent()) parts.add(def);
        }
        parts.sort(java.util.Comparator.comparingInt((PartDefinition d) -> -d.display().power()).thenComparing(PartDefinition::id));
        List<dev.primordia.core.social.Display> out = new ArrayList<>();
        for (PartDefinition def : parts) {
            var d = dev.primordia.core.social.Display.of(def.display().type()).orElseThrow();
            if (!out.contains(d)) out.add(d);
        }
        return out;
    }

    /** A planet's voices as words: "Glow", or "Glow and Flare". */
    static String voiceWords(Planet planet) {
        return String.join(" and ", voices(planet).stream().map(v -> v.displayName).toList());
    }

    /** Whether a player's town has a colony on this planet and the planet is Living. */
    public static boolean living(ServerPlayer p, String planetId) {
        return Voyage.town(p).map(t -> Voyage.Data.get(p.server).outposts(t.id()).get(planetId))
                .map(o -> Climates.stage(p.server, planetId) == dev.primordia.core.voyage.TerraRules.Stage.LIVING).orElse(false);
    }

    /** The planet whose apex this creature is, if it is one. */
    public static Optional<Map.Entry<String, Planet>> apexOf(CreatureEntity c) {
        if (!c.isApex() || c.genome().isEmpty()) return Optional.empty();
        UUID id = c.genome().get().id();
        if (c.level() instanceof PlanetLevel made) { // the same families' apexes live on many planets: this one's is the one here
            ResourceLocation file = made.planet().life().hasApex() ? ResourceLocation.tryParse(made.planet().life().apex()) : null;
            return file != null && ApexDesigns.idOf(file).equals(id) ? Planets.entryAt(made) : Optional.empty();
        }
        for (var e : Planets.all().entrySet()) {
            ResourceLocation file = e.getValue().life().hasApex() && e.getValue().life().hasWaymark() ? ResourceLocation.tryParse(e.getValue().life().apex()) : null;
            if (file != null && ApexDesigns.idOf(file).equals(id)) return Optional.of(e);
        }
        return Optional.empty();
    }

    public static boolean isApex(CreatureEntity c) {
        return apexOf(c).isPresent();
    }

    /** Whether sound carries where this is: on an airless planet only light displays reach anyone. */
    public static boolean silent(Level level) {
        return Planets.at(level).map(Planet::silent).orElse(false);
    }

    // ---- firsts ------------------------------------------------------------------------------------------------

    /** Records a first and pays it, once. True if it was new. */
    static boolean first(ServerPlayer p, String planetId, Planet planet, String first) {
        if (!Voyage.Data.get(p.server).addFirst(p.getUUID(), planetId, first)) return false;
        int dna = SurveyRules.dna(first);
        if (dna > 0 && SurveyRules.scan(first)) dna += Labs.more(p, dna); // a Lab aboard the ship they came in
        if (dna > 0) Progression.giveDna(p, dna, "a first on " + planet.name());
        return true;
    }

    /** Once a second: the first landing, and the Waymark waking as you come near. */
    static void second(ServerPlayer p) {
        var here = Planets.entryAt(p.level());
        if (here.isEmpty() || p.isSpectator()) return;
        String id = here.get().getKey();
        Planet planet = here.get().getValue();
        if (first(p, id, planet, SurveyRules.LANDED) // opens the planet's page; the jump pays the landing (Jumps.firstLanding)
                && Deeds.holds(p, dev.primordia.core.voyage.StagePower.GRACIOUS_GREETING) && ShipPowers.befriendNear(p) > 0)
            Notify.bar(p, Notify.Tone.NEWS, "voyage.stage_power.kindred");
        dev.primordia.neoforge.progress.BodyGrowthEvents.on(p, planet);
        Planet.Life life = planet.life();
        if (p.level() instanceof PlanetLevel made) reach(p, made, id, planet);
        if (p.level() instanceof PlanetLevel made && life.hasApex()) {
            PlanetRecipe.Life own = made.recipe().life();
            if (Math.hypot(own.lairX() + 0.5 - p.getX(), own.lairZ() + 0.5 - p.getZ()) <= SurveyRules.WAKE_RANGE)
                apexComes(p, made, id, planet, waymarkSpot(made, own.lairX(), own.lairZ()));
            return;
        }
        if (!life.hasWaymark()) return;
        Optional<BlockPos> built = Voyage.Data.get(p.server).waymark(id).map(Voyage.Site::pos);
        int x = built.map(BlockPos::getX).orElse(life.waymark().get(0)), z = built.map(BlockPos::getZ).orElse(life.waymark().get(1));
        double dx = x + 0.5 - p.getX(), dz = z + 0.5 - p.getZ();
        if (dx * dx + dz * dz > (double) SurveyRules.WAKE_RANGE * SurveyRules.WAKE_RANGE) return;
        ServerLevel level = p.serverLevel();
        BlockPos at = built.orElseGet(() -> levelSpot(level, waymarkSpot(level, x, z), WAYMARK_RADIUS));
        wake(p, level, id, planet, at);
    }

    /** A player at one of a generated planet's sites has found it: its journal line, what it tells, and its DNA. */
    private static void reach(ServerPlayer p, PlanetLevel level, String id, Planet planet) {
        if (dev.primordia.core.galaxy.HiddenHome.is(level.recipe()) && dev.primordia.core.galaxy.HiddenHome.atCamp(p.getX(), p.getZ())
                && first(p, id, planet, dev.primordia.core.galaxy.HiddenHome.FIRST)) {
            Notify.Toast.of("planet_firsts").title("voyage.home.found").detail(Notify.text("voyage.home.found.1")).icon(net.minecraft.world.item.Items.JUKEBOX).send(p);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.primordia.api.event.DeedEvent(p, dev.primordia.api.event.DeedEvent.HIDDEN_HOME, id));
        }
        List<Site> sites = level.recipe().sites();
        int at = SurveyRules.siteAt(sites, p.getX(), p.getZ());
        if (at >= 0) RelicHunt.site(p, id, at); // a relic there is the team's, found once
        if (at < 0 || !first(p, id, planet, SurveyRules.SITE + at)) return;
        Site site = sites.get(at);
        Notify.Toast.of("planet_firsts").title("voyage.life.site." + site.kind().id())
                .detail(Notify.text("voyage.life.site." + site.kind().id() + "." + (Math.floorMod(site.seed(), SITE_LINES) + 1))).icon(Voyage.SURVEY_LENS.get()).send(p);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 0.9f);
        Set<String> firsts = firsts(p, id);
        for (int i = 0; i < sites.size(); i++) if (!firsts.contains(SurveyRules.SITE + i)) return;
        if (first(p, id, planet, SurveyRules.ALL_SITES)) Notify.event(p, "voyage", "voyage.life.all_sites", planet.name());
    }

    /** How many lines each kind of site has to tell. */
    public static final int SITE_LINES = 3;

    /** Blocks from a Waymark to its standing stones, those built before the floor was a place to fight on, and the Kiln's floor. */
    private static final int WAYMARK_RADIUS = ArenaRules.RADIUS, OLD_WAYMARK_RADIUS = 7, FORGE_RADIUS = 11;
    /** Blocks cleared above a Waymark's floor. */
    private static final int CLEAR_ABOVE = 24;

    /** How far out the standing stones of the Waymark at {@code at} are. */
    static int waymarkRing(ServerLevel level, BlockPos at) {
        int stones = 0;
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) if (level.getBlockState(at.relative(side, WAYMARK_RADIUS)).is(Blocks.CALCITE)) stones++;
        return stones >= 2 ? WAYMARK_RADIUS : OLD_WAYMARK_RADIUS;
    }

    /** The levelest ground within a few steps of {@code spot}, one above the ground like it. */
    private static BlockPos levelSpot(ServerLevel level, BlockPos spot, int radius) {
        BlockPos near = LairSites.near(level, spot.getX(), spot.getZ(), 16, radius);
        return near.getY() > level.getMinBuildHeight() + 1 ? near.above() : spot;
    }

    /**
     * Where a Waymark is built: on the ground at its spot. On a world with open sky under it (Loft's islands) the
     * nearest ground within 64 blocks is used instead, and failing that it is built in the air at island height,
     * where its own dais holds it up.
     */
    static BlockPos waymarkSpot(ServerLevel level, int x, int z) {
        for (int r = 0; r <= 64; r += 4) {
            for (int dx = -r; dx <= r; dx += 4) for (int dz = -r; dz <= r; dz += 4) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x + dx, 0, z + dz));
                if (top.getY() > level.getMinBuildHeight() + 1) return top.above();
            }
        }
        return new BlockPos(x, Math.max(level.getSeaLevel(), 64) + 32, z);
    }

    // ---- the Survey Lens ---------------------------------------------------------------------------------------

    /** The lens on a creature: a species of this planet is written into the journal, and its apex is too. */
    public static void survey(ServerPlayer p, CreatureEntity c) {
        var here = Planets.entryAt(p.level());
        if (here.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.home");
            return;
        }
        survey(p, here.get().getKey(), here.get().getValue(), c);
    }

    public static void survey(ServerPlayer p, String planetId, Planet planet, CreatureEntity c) {
        if (c.genome().isEmpty()) return;
        String name = c.genome().get().name();
        if (c.roams()) {
            if (first(p, planetId, planet, SurveyRules.GIANT)) recorded(p, c, "voyage.life.lens.giant", name, planet.name());
            else Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.known", name);
            return;
        }
        var apex = apexOf(c);
        if (apex.isPresent() && apex.get().getKey().equals(planetId)) {
            if (first(p, planetId, planet, SurveyRules.APEX_SEEN)) recorded(p, c, "voyage.life.lens.apex", name, planet.name());
            else Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.known", name);
            return;
        }
        List<String> ids = speciesIds(p.serverLevel(), planet);
        String species = c.genome().get().id().toString();
        if (c.isTame() || !ids.contains(species)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.not_native", name, planet.name());
            return;
        }
        if (!first(p, planetId, planet, SurveyRules.SPECIES + species)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.known", name);
            return;
        }
        dev.primordia.neoforge.data.Journals.met(p, species, name);
        int n = SurveyRules.surveyed(firsts(p, planetId), ids);
        recorded(p, c, "voyage.life.lens.species", name, n, ids.size());
        if (n >= ids.size() && Voyage.Data.get(p.server).addFirst(p.getUUID(), planetId, SurveyRules.ALL_SPECIES)) {
            int all = SurveyRules.allSpeciesDna(ids.size());
            Progression.giveDna(p, all + Labs.more(p, all), "a first on " + planet.name());
            Notify.event(p, "voyage", planet.life().hasApex() ? "voyage.life.all_species_apex" : "voyage.life.all_species", planet.name());
        }
    }

    private static void recorded(ServerPlayer p, CreatureEntity c, String key, Object... args) {
        Notify.Toast.of("planet_firsts").title("voyage.life.toast.surveyed").detail(Notify.text(key, args)).icon(Voyage.SURVEY_LENS.get()).send(p);
        p.serverLevel().sendParticles(ParticleTypes.GLOW, c.getX(), c.getY() + c.getBbHeight() * 0.6, c.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** The lens on nothing: it points at the planet's Waymark, or says how the survey stands. */
    static void point(ServerPlayer p) {
        var here = Planets.entryAt(p.level());
        if (here.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.home");
            return;
        }
        PlanetCompass.pulse(p); // whatever else it says, everything unknown near by is on the strip for a minute
        Planet planet = here.get().getValue();
        Planet.Life life = planet.life();
        dev.primordia.neoforge.progress.Prompts.done(p, dev.primordia.core.journal.InstinctPrompts.Prompt.WAYMARK);
        if (Finds.readTomb(p)) return; // the lens at an ice tomb reads the creature in it
        if (RelicHunt.lens(p, here.get().getKey(), false)) return; // standing on a buried relic brings it up
        // A camp not yet seen comes first: people are the news of a planet.
        if (!p.isShiftKeyDown() && dev.primordia.neoforge.voyage.people.PlanetPeoples.point(p)) return;
        // Crouching looks for sites; so does a lens with nothing left to say about what lives here.
        if (p.level() instanceof PlanetLevel made) {
            Set<String> firsts = firsts(p, here.get().getKey());
            boolean read = life.isNone() || (firsts.contains(SurveyRules.ALL_SPECIES) || animalless(made.recipe())) && (!life.hasApex() || firsts.contains(SurveyRules.APEX));
            int next = SurveyRules.nextSite(made.recipe().sites(), firsts, p.getX(), p.getZ());
            if (next >= 0 && (read || p.isShiftKeyDown())) {
                Site site = made.recipe().sites().get(next);
                double dx = site.x() + 0.5 - p.getX(), dz = site.z() + 0.5 - p.getZ();
                Notify.bar(p, Notify.Tone.HINT, "voyage.life.lens.site", (int) Math.round(Math.hypot(dx, dz)), Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)));
                return;
            }
            if ((read || p.isShiftKeyDown()) && RelicHunt.lens(p, here.get().getKey(), true)) return; // then a buried relic
            if (p.isShiftKeyDown()) {
                Notify.bar(p, Notify.Tone.NOTE, made.recipe().sites().isEmpty() ? "voyage.life.lens.no_sites" : "voyage.life.lens.sites_done", planet.name());
                return;
            }
        }
        if (life.isNone()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.nothing", planet.name());
            return;
        }
        if (p.level() instanceof PlanetLevel made && animalless(made.recipe())) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.lens.garden", planet.name());
            return;
        }
        List<String> ids = speciesIds(p.serverLevel(), planet);
        int n = SurveyRules.surveyed(firsts(p, here.get().getKey()), ids);
        var look = p.level() instanceof PlanetLevel made ? unseen(p, made, here.get().getKey()) : Optional.<net.minecraft.network.chat.Component>empty();
        if (p.level() instanceof PlanetLevel made && life.hasApex() && !firsts(p, here.get().getKey()).contains(SurveyRules.APEX)) {
            double dx = made.recipe().life().lairX() + 0.5 - p.getX(), dz = made.recipe().life().lairZ() + 0.5 - p.getZ();
            Notify.bar(p, Notify.Tone.HINT, look.isPresent() ? "voyage.life.lens.lair_look" : "voyage.life.lens.lair", (int) Math.round(Math.hypot(dx, dz)),
                    Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)), n, ids.size(), look.orElse(net.minecraft.network.chat.Component.empty()));
            return;
        }
        if (!life.hasWaymark()) {
            Notify.bar(p, Notify.Tone.HINT, look.isPresent() ? "voyage.life.lens.count_look" : "voyage.life.lens.count", n, ids.size(), look.orElse(net.minecraft.network.chat.Component.empty()));
            return;
        }
        // Once built, the Waymark is where it stands (on Loft that can be the nearest island, not the charted spot).
        BlockPos built = Voyage.Data.get(p.server).waymark(here.get().getKey()).map(Voyage.Site::pos).orElse(null);
        double dx = (built != null ? built.getX() : life.waymark().get(0)) + 0.5 - p.getX(), dz = (built != null ? built.getZ() : life.waymark().get(1)) + 0.5 - p.getZ();
        Notify.bar(p, Notify.Tone.HINT, "voyage.life.lens.waymark", (int) Math.round(Math.sqrt(dx * dx + dz * dz)),
                Notify.text("voyage.life.compass." + SurveyRules.compass(dx, dz)), n, ids.size());
    }

    /**
     * Where to look for a species of a generated planet this player hasn't surveyed: the region they stand in if one
     * lives there, or else the first that has one.
     */
    private static boolean animalless(PlanetRecipe recipe) {
        return !recipe.life().homes().isEmpty() && dev.primordia.core.wild.PlanetNatives.of(recipe).isEmpty();
    }

    static Optional<net.minecraft.network.chat.Component> unseen(ServerPlayer p, PlanetLevel level, String planetId) {
        PlanetRecipe recipe = level.recipe();
        if (recipe.life().homes().isEmpty()) return Optional.empty();
        Set<String> firsts = firsts(p, planetId);
        int here = dev.primordia.neoforge.worldgen.RegionBiomes.regionOf(TerraChunks.firstBiome(level, p.blockPosition()));
        var ecology = dev.primordia.core.wild.PlanetNatives.ecology(recipe);
        long hour = Math.floorMod(dev.primordia.neoforge.worldgen.PlanetDays.hours(level), 24000L);
        if (ecology == dev.primordia.core.galaxy.PlanetCharacter.Ecology.NIGHT && hour >= 1000 && hour < 11000
                && !firsts.contains(SurveyRules.ALL_SPECIES)) return Optional.of(Notify.text("voyage.life.lens.home_night"));
        return dev.primordia.core.wild.PlanetNatives.of(recipe).stream()
                .filter(n -> !firsts.contains(SurveyRules.SPECIES + WildSpawns.designForNative(recipe, n).id()))
                .min(java.util.Comparator.comparing(n -> n.home() != here))
                .map(n -> n.home() == dev.primordia.core.wild.PlanetNatives.CLIFFS ? Notify.text("voyage.life.lens.home_cliffs")
                        : n.home() == here || ecology == dev.primordia.core.galaxy.PlanetCharacter.Ecology.SWARM ? Notify.text("voyage.life.lens.home_here")
                        : n.home() == dev.primordia.core.wild.PlanetNatives.SEA ? Notify.text("voyage.life.lens.home_sea")
                        : n.home() == 0 ? Notify.text("voyage.life.lens.home_open")
                        : Notify.text("voyage.life.lens.home_in", recipe.script().regions().get(n.home() - 1).name()));
    }

    /** The Survey Lens: look at a creature and use it, up to {@link SurveyRules#LENS_RANGE} blocks away. */
    public static class SurveyLensItem extends Item {
        public SurveyLensItem(Properties props) {
            super(props);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer p && !StoryFlights.scan(p, dev.primordia.core.voyage.FirstFlights.LENS)) {
                Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f), end = eye.add(look.scale(SurveyRules.LENS_RANGE));
                EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, p, eye, end, new AABB(eye, end).inflate(1),
                        e -> e instanceof CreatureEntity && e.isAlive() && p.hasLineOfSight(e));
                if (hit != null && hit.getEntity() instanceof CreatureEntity c) survey(p, c);
                else point(p);
                p.getCooldowns().addCooldown(this, 10);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        @Override
        public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
            if (!(target instanceof CreatureEntity c)) return InteractionResult.PASS;
            if (player instanceof ServerPlayer p) {
                survey(p, c);
                p.getCooldowns().addCooldown(this, 10);
            }
            return InteractionResult.sidedSuccess(player.level().isClientSide);
        }
    }

    // ---- the apex and the Waymark ------------------------------------------------------------------------------

    /**
     * A player is near the Waymark's place: the Waymark is built if it isn't there, and the planet's apex is there
     * for anyone who still has to deal with it.
     *
     * @param at where the Waymark block stands, one above the ground
     */
    static void wake(ServerPlayer p, ServerLevel level, String planetId, Planet planet, BlockPos at) {
        Voyage.Data d = Voyage.Data.get(p.server);
        boolean kiln = planet.ring() == 0;
        if (!level.getBlockState(at).is(Voyage.WAYMARK.get())) {
            if (kiln) buildForge(level, at, kilnBurns(p.server));
            // One that was found and broken goes back up no wider than it was.
            else {
                boolean found = d.waymark(planetId).isPresent();
                PlanetArenas.Kind kind = PlanetArenas.Kind.of(planet.life().apex());
                if (found && !PlanetArenas.stands(level, at, kind)) kind = PlanetArenas.Kind.PLAIN;
                build(level, at, found ? waymarkRing(level, at) : WAYMARK_RADIUS, kind);
            }
            d.setWaymark(planetId, new Voyage.Site(Planets.dim(level), at));
        }
        if (!planet.life().hasApex()) { // a dead world: no apex, and the Waymark wakes when the outpost's land is Living
            if (tools(p) && living(p, planetId) && first(p, planetId, planet, SurveyRules.LIVING))
                Notify.event(p, "voyage", "voyage.life.living", planet.name());
            return;
        }
        apexComes(p, level, planetId, planet, at);
    }

    /** The planet's apex is at its place, for a player near it who still has to deal with it. */
    private static void apexComes(ServerPlayer p, ServerLevel level, String planetId, Planet planet, BlockPos at) {
        boolean kiln = planet.ring() == 0;
        if (!tools(p) || firsts(p, planetId).contains(SurveyRules.APEX)) return;
        var here = level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(SurveyRules.WAKE_RANGE, 32, SurveyRules.WAKE_RANGE),
                c -> c.isAlive() && apexOf(c).map(e -> e.getKey().equals(planetId)).orElse(false));
        for (CreatureEntity a : here) if (a.bossUnstick().lair() == null) a.bossUnstick().setLair(at.offset(0, 0, 3)); // from before lairs were kept
        if (!here.isEmpty()) return;
        // A made planet has no Waymark's floor to stand on, only the land: the best of it.
        if (level instanceof PlanetLevel) at = levelSpot(level, at, 4);
        int ring = kiln ? FORGE_RADIUS : level instanceof PlanetLevel ? WAYMARK_RADIUS : waymarkRing(level, at);
        CreatureEntity apex = Primordia.CREATURE.get().create(level);
        if (apex == null) return;
        apex.setGenome(ApexDesigns.load(level, ResourceLocation.parse(planet.life().apex())));
        // Undertow wakes at the bottom of its pool.
        int down = PlanetArenas.stands(level, at, PlanetArenas.Kind.POOL) ? ArenaRules.DEEPEST : 0;
        apex.moveTo(at.getX() + 0.5, at.getY() - down, at.getZ() + 3.5, level.getRandom().nextFloat() * 360, 0);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        if (planet.hazards().contains(dev.primordia.core.voyage.Hazard.HEAT.id)) apex.setHeatproof(true); // it lives by the lava
        LairSites.settle(level, apex, apex.blockPosition(), apex.blockPosition(), at, ring);
        level.addFreshEntity(apex);
        boolean calm = mayCalm(p, apex);
        if (kiln) Notify.alert(p, Notify.text("voyage.kiln.keeper_wakes", apex.getName().getString()));
        else Notify.alert(p, Notify.text(calm ? "voyage.life.apex_wakes_calm" : planet.life().hasWaymark() ? "voyage.life.apex_wakes" : "voyage.life.apex_wakes_lair", apex.getName().getString(), planet.name(),
                voiceWords(planet)));
    }

    /**
     * The Waymark: a low dais of dark stone, the mark on a plinth at its centre, and a ring of standing stones tipped
     * with amethyst, tall enough to see across a crater. The floor inside the stones is where its apex is fought.
     * Claimed land and anything people built stays, but for the middle few blocks. Selke's and Loft's are then made
     * into a pool and a shelf in the sky ({@link PlanetArenas}).
     */
    static void build(ServerLevel level, BlockPos at, int r, PlanetArenas.Kind kind) {
        BlockState dais = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), rim = Blocks.SMOOTH_BASALT.defaultBlockState();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double dist = Math.sqrt(x * x + z * z);
            if (dist > r + 0.5 || dist > 2.5 && LairSites.taken(level, at.offset(x, 0, z))) continue;
            BlockPos ground = at.offset(x, -1, z);
            level.setBlock(ground, dist <= 2.5 || Math.abs(dist - 5) < 0.6 || Math.abs(dist - 10) < 0.6 ? dais : rim, 3);
            for (int below = 1; below <= 4 && level.getBlockState(ground.below(below)).canBeReplaced(); below++) level.setBlock(ground.below(below), rim, 3);
            for (int up = 1; up <= CLEAR_ABOVE; up++) if (!level.getBlockState(ground.above(up)).isAir()) level.setBlock(ground.above(up), Blocks.AIR.defaultBlockState(), 3);
        }
        LairSites.skirt(level, at.below(), r, rim);
        level.setBlock(at, Voyage.WAYMARK.get().defaultBlockState(), 3);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            BlockPos foot = at.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
            if (LairSites.taken(level, foot)) continue;
            int h = i % 2 == 0 ? 6 : 4;
            for (int up = 0; up < h; up++) level.setBlock(foot.above(up), Blocks.CALCITE.defaultBlockState(), 3);
            level.setBlock(foot.above(h), Blocks.AMETHYST_BLOCK.defaultBlockState(), 3);
            level.setBlock(foot.above(h + 1), Blocks.AMETHYST_CLUSTER.defaultBlockState(), 3);
        }
        PlanetArenas.build(level, at, kind);
    }

    /**
     * The Kiln's forge: a wide floor of dark stone, the hearth on a stepped plinth at its centre, and eight tall
     * pillars whose caps are cold until the Kiln is rekindled. The hearth is the same block as a Waymark, so it is
     * found, guarded and used the same way.
     */
    static void buildForge(ServerLevel level, BlockPos at, boolean lit) {
        int r = FORGE_RADIUS;
        BlockState floor = Blocks.POLISHED_BLACKSTONE.defaultBlockState(), line = Blocks.GILDED_BLACKSTONE.defaultBlockState();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double dist = Math.sqrt(x * x + z * z);
            if (dist > r + 0.5) continue;
            BlockPos ground = at.offset(x, -2, z);
            level.setBlock(ground, Math.abs(dist - 6) < 0.6 || (x == 0 || z == 0) && dist > 2.5 ? line : floor, 3);
            for (int up = 1; up <= 16; up++) if (!level.getBlockState(ground.above(up)).isAir()) level.setBlock(ground.above(up), Blocks.AIR.defaultBlockState(), 3);
        }
        LairSites.skirt(level, at.below(2), r, floor);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setBlock(at.offset(x, -1, z), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 3);
        level.setBlock(at, Voyage.WAYMARK.get().defaultBlockState(), 3);
        for (BlockPos cap : forgeCaps(at)) {
            for (BlockPos b = cap.below(); b.getY() >= at.getY() - 1; b = b.below()) level.setBlock(b, Blocks.POLISHED_BASALT.defaultBlockState(), 3);
            level.setBlock(cap, lit ? Voyage.KILN_FIRE.get().defaultBlockState() : Blocks.COAL_BLOCK.defaultBlockState(), 3);
        }
    }

    /** The tops of the forge's eight pillars, where its fire burns once it is rekindled. */
    static List<BlockPos> forgeCaps(BlockPos at) {
        return dev.primordia.core.moment.KilnBeats.CAPS.stream().map(c -> at.offset(c[0], c[1], c[2])).toList();
    }

    /** Whether this planet's apex will watch a player's displays: they have surveyed every species it rules. */
    public static boolean mayCalm(ServerPlayer p, CreatureEntity apex) {
        var e = apexOf(apex);
        if (e.isEmpty() || !(apex.level() instanceof ServerLevel level)) return false;
        return SurveyRules.mayCalm(firsts(p, e.get().getKey()), speciesIds(level, e.get().getValue()));
    }

    /** The planet's apex defeated or calmed, the first time: DNA, and a Genetic Sample of every part of its family. */
    public static void apexDealt(ServerPlayer p, CreatureEntity apex, String how) {
        var e = apexOf(apex);
        if (e.isEmpty()) return;
        String id = e.get().getKey();
        Planet planet = e.get().getValue();
        if (!tools(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.no_tools");
            return;
        }
        Voyage.Data d = Voyage.Data.get(p.server);
        if (d.firsts(p.getUUID(), id).contains(SurveyRules.APEX)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.life.apex_already", planet.name());
            return;
        }
        if (how.equals("calmed")) d.addFirst(p.getUUID(), id, SurveyRules.APEX_CALMED);
        first(p, id, planet, SurveyRules.APEX);
        for (String part : family(planet)) dev.primordia.neoforge.progress.Samples.give(p, part, apex);
        p.serverLevel().playSound(null, apex.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 0.9f);
        if (planet.ring() == 0) Notify.event(p, "voyage", how.equals("calmed") ? "voyage.kiln.keeper_calmed" : "voyage.kiln.keeper_defeated", apex.getName().getString());
        else if (!planet.life().hasWaymark()) Notify.event(p, "voyage", how.equals("calmed") ? "voyage.life.apex_calmed_lair" : "voyage.life.apex_defeated_lair",
                apex.getName().getString(), planet.life().family());
        else Notify.event(p, "voyage", how.equals("calmed") ? "voyage.life.apex_calmed" : "voyage.life.apex_defeated",
                apex.getName().getString(), planet.life().family(), planet.name());
    }

    /** Using the Waymark: once its apex is dealt with, you take its mark. */
    static void useWaymark(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Voyage.Data d = Voyage.Data.get(p.server);
        String id = d.planetOfWaymark(Planets.dim(level), pos).orElse(null);
        Planet planet = id == null ? null : Planets.get(id).orElse(null);
        if (planet == null) return;
        if (!planet.life().hasApex() && tools(p) && living(p, id) && first(p, id, planet, SurveyRules.LIVING))
            Notify.event(p, "voyage", "voyage.life.living", planet.name());
        var refusal = SurveyRules.waymarkRefusal(tools(p), d.firsts(p.getUUID(), id), planet.life().hasApex());
        if (refusal.isPresent() && refusal.get() == SurveyRules.WaymarkRefusal.TAKEN && planet.ring() == 0) {
            // Lit once before, and in another town since, or before the Kiln gave anyone the Kindling: the hearth is lit for
            // this team too, past the same guard. The rewards are paid once.
            if (!kilnLit(p) || !Kiln.kindled(p)) {
                if (barred(p, id)) return;
                Kiln.relit(p);
                tellLit(p, false);
                VoyageMoments.kilnLit(p, pos, true, false);
            }
            Kiln.speak(p); // the forge speaks again to anyone who lit it
            return;
        }
        if (refusal.isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, switch (refusal.get()) {
                case NO_TOOLS -> "voyage.life.no_tools";
                case APEX_GUARDS -> "voyage.life.waymark.guarded";
                case TAKEN -> "voyage.life.waymark.taken";
                case LAND_DEAD -> "voyage.life.waymark.dead";
            }, planet.name(), waymarks(p), waymarkPlanets());
            return;
        }
        if (planet.ring() == 0) {
            if (barred(p, id)) return;
            rekindle(p, level, pos, id, planet);
            return;
        }
        first(p, id, planet, SurveyRules.WAYMARK);
        RelicHunt.waymark(p, id);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 60, 0.4, 1.5, 0.4, 0.05);
        level.playSound(null, pos, PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.BLOCKS, 1.0f, 1.2f);
        Notify.event(p, "voyage", "voyage.life.waymark.took", planet.name(), waymarks(p), waymarkPlanets());
    }

    // ---- the Kiln ----------------------------------------------------------------------------------------------

    /** Whether the Gloam hold the hearth against this player, until their guard is beaten or peace is made; they are told. */
    private static boolean barred(ServerPlayer p, String id) {
        if (!Empires.cordonBars(p, id)) return false;
        Notify.bar(p, Notify.Tone.DANGER, "voyage.empire.cordon_bars");
        return true;
    }

    /** Tells the rest of the player's town that the Kiln is lit for it, and, the first time ever, everyone else that it burns. */
    private static void tellLit(ServerPlayer p, boolean firstEver) {
        UUID town = Voyage.town(p).map(dev.primordia.core.civ.Town::id).orElse(null);
        for (ServerPlayer other : p.server.getPlayerList().getPlayers()) {
            if (other == p) continue;
            if (town != null && Voyage.town(other).filter(t -> t.id().equals(town)).isPresent()) Notify.event(other, "voyage", "voyage.kiln.rekindled_town", p.getName().getString());
            else if (firstEver) Notify.event(other, "voyage", "voyage.kiln.rekindled_by", p.getName().getString());
        }
    }

    /** How many planets have a Waymark to take the mark of. */
    public static int waymarkPlanets() {
        int n = 0;
        for (Planet planet : Planets.all().values()) if (planet.ring() != 0 && planet.reachable() && planet.life().hasWaymark()) n++;
        return n;
    }

    /**
     * Whether a town has lit the Kiln. That is its own ending, not the server's: the Gloam let it pass from then on, and
     * go on holding the way against every town that hasn't. No town, no passage.
     */
    public static boolean kilnLit(MinecraftServer server, @javax.annotation.Nullable UUID town) {
        return town != null && Kiln.passes(server, town);
    }

    /** Whether the Kiln is lit for this player: their town lit it, or they did themselves and are in no town. */
    public static boolean kilnLit(ServerPlayer p) {
        return Voyage.town(p).map(t -> kilnLit(p.server, t.id())).orElseGet(() -> Planets.all().entrySet().stream()
                .anyMatch(e -> e.getValue().ring() == 0 && firsts(p, e.getKey()).contains(SurveyRules.WAYMARK)));
    }

    /** Whether anyone on this server has rekindled the Kiln, so that its fire is there to see. What a town gets for it is {@link #kilnLit}. */
    public static boolean kilnBurns(MinecraftServer server) {
        Voyage.Data d = Voyage.Data.get(server);
        for (var e : Planets.all().entrySet()) {
            if (e.getValue().ring() != 0) continue;
            for (var byPlanet : d.firsts.values()) if (byPlanet.getOrDefault(e.getKey(), Set.of()).contains(SurveyRules.WAYMARK)) return true;
        }
        return false;
    }

    /**
     * Rekindling: the Keeper dealt with, a player lays a hand on the hearth. The forge's eight fires light and stay
     * lit, the town is let past the Gloam from then on (everyone is told of the first lighting), and the player gets the Kiln's rewards once: the Starseed, a Kiln Fire to
     * carry home, and the Kindler mark on their Lineage. The stage is finished later, with what the Kiln gives ({@link Kiln#finish}).
     */
    static void rekindle(ServerPlayer p, ServerLevel level, BlockPos pos, String id, Planet planet) {
        boolean firstEver = !kilnBurns(p.server), forTown = !kilnLit(p) || !Kiln.kindled(p);
        Voyage.Data d = Voyage.Data.get(p.server);
        boolean calmed = d.firsts(p.getUUID(), id).contains(SurveyRules.APEX_CALMED);
        first(p, id, planet, SurveyRules.WAYMARK);
        for (BlockPos cap : forgeCaps(pos)) {
            if (!level.getBlockState(cap).is(Blocks.COAL_BLOCK)) continue; // only where the forge stands
            level.setBlock(cap, Voyage.KILN_FIRE.get().defaultBlockState(), 3);
            if (!forTown) level.sendParticles(ParticleTypes.FLAME, cap.getX() + 0.5, cap.getY() + 1.2, cap.getZ() + 0.5, 30, 0.3, 0.6, 0.3, 0.02);
        }
        if (!forTown) { // their town's own scene has light and sound of its own
            level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 2, pos.getZ() + 0.5, 200, 1.5, 4, 1.5, 0.1);
            level.playSound(null, pos, PrimordiaSounds.STAGE_ADVANCE.get(), SoundSource.BLOCKS, 1.5f, 0.7f);
        }
        for (ItemStack reward : List.of(new ItemStack(Voyage.STARSEED.get()), new ItemStack(Voyage.KILN_FIRE_ITEM.get())))
            if (!p.getInventory().add(reward)) p.drop(reward, false);
        dev.primordia.neoforge.stage.Lineage.voyageDone(p, calmed);
        if (!forTown) Notify.title(p, Notify.text("voyage.kiln.rekindled_title"), Notify.text("voyage.kiln.rekindled_sub"));
        Notify.event(p, "voyage", "voyage.kiln.rekindled");
        if (forTown) tellLit(p, firstEver);
        Kiln.rekindled(p);
        if (forTown) VoyageMoments.kilnLit(p, pos, !firstEver, firstEver);
        Kiln.speak(p); // once the scene is over
    }

    /** The Waymarks a player's team holds: their own and their town's. */
    public static int waymarks(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Set<UUID> team = new LinkedHashSet<>();
        team.add(p.getUUID());
        Voyage.town(p).ifPresent(t -> team.addAll(dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, t)));
        Set<String> marks = new LinkedHashSet<>();
        for (UUID member : team)
            for (String planet : d.planetsOf(member))
                if (d.firsts(member, planet).contains(SurveyRules.WAYMARK) && Planets.get(planet).map(x -> x.ring() != 0).orElse(false)) marks.add(planet);
        return marks.size();
    }

    /** A planet's Waymark. Using it takes the mark; it can't be broken or carried. */
    public static class WaymarkBlock extends Block {
        public static final MapCodec<WaymarkBlock> CODEC = simpleCodec(WaymarkBlock::new);
        static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);

        public WaymarkBlock(Properties props) {
            super(props);
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && level instanceof ServerLevel sl) useWaymark(p, sl, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource r) {
            if (r.nextInt(2) == 0)
                level.addParticle(ParticleTypes.GLOW, pos.getX() + 0.2 + r.nextDouble() * 0.6, pos.getY() + 1.05, pos.getZ() + 0.2 + r.nextDouble() * 0.6, 0, 0.03, 0);
        }
    }

    /**
     * The Starseed: used on or beside water, it starts a new generation there (the Nest's new generation, without the
     * Nest), on the home world or a planet's sea. It is never used up.
     */
    public static class StarseedItem extends Item {
        public StarseedItem(Properties props) {
            super(props);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer p) {
                String blocked = dev.primordia.neoforge.tidepool.TidePool.starseedBlocked(p);
                if (!blocked.isEmpty()) Notify.bar(p, net.minecraft.network.chat.Component.translatable("primordia.ui." + blocked));
                else dev.primordia.neoforge.tidepool.TidePool.startStarseed(p);
                p.getCooldowns().addCooldown(this, 40);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        @Override
        public boolean isFoil(ItemStack stack) {
            return true;
        }
    }

    // ---- the journal's Planets tab -----------------------------------------------------------------------------

    /** The Planets tab for a player: every planet they have a first on. */
    public static PlanetPage page(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        List<PlanetPage.Entry> out = new ArrayList<>();
        // The old chart's planets first, then the generated ones, those of one star together.
        List<String> ids = new ArrayList<>(d.planetsOf(p.getUUID()));
        ids.sort(java.util.Comparator.comparing((String id) -> Landings.star(p.server, id).map(dev.primordia.core.galaxy.Star::name).orElse("")).thenComparing(id -> id));
        for (String id : ids) {
            Planet planet = Planets.get(id).orElse(null);
            if (planet == null) continue;
            List<String[]> species = species(p.serverLevel(), planet).stream().map(g -> new String[]{g.id().toString(), g.name()}).toList();
            Optional<PlanetRecipe> recipe = RuntimePlanets.recipe(p.server, id);
            out.add(SurveyRules.page(id, planet, species, recipe.map(dev.primordia.core.wild.PlanetNatives::giant).orElse(Optional.empty()).isPresent(), recipe.map(PlanetRecipe::sites).orElse(List.of()), d.firsts(p.getUUID(), id), Planets.cover(p, planet))
                    .withTraits(recipe.map(dev.primordia.core.galaxy.PlanetTraits::lines).orElseGet(() -> dev.primordia.core.galaxy.WorldGifts.ofStory(planet.dimension()).map(dev.primordia.core.galaxy.WorldGifts::lines).orElse(List.of())))
                    .withLines(small(p.server, planet, recipe, d.firsts(p.getUUID(), id)))
                    .withLines(mineral(planet, recipe, d.firsts(p.getUUID(), id))));
        }
        return new PlanetPage(out, waymarks(p), waymarkPlanets());
    }

    /** How many of a planet's kinds of small find a player has come upon. */
    private static List<PlanetPage.Line> small(MinecraftServer server, Planet planet, Optional<PlanetRecipe> recipe, Set<String> firsts) {
        ResourceLocation dim = ResourceLocation.tryParse(planet.dimension());
        ServerLevel level = dim == null || planet.dimension().isEmpty() ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
        var deck = recipe.isPresent() ? dev.primordia.core.galaxy.HiddenHome.is(recipe.get()) ? null : dev.primordia.core.galaxy.SmallFinds.of(recipe.get())
                : level == null ? null : Underfoot.deck(level).orElse(null); // a planet that is shut has its recipe still
        if (deck == null) return List.of();
        int known = dev.primordia.core.galaxy.SmallFinds.known(deck, firsts), of = deck.kinds().size();
        return List.of(new PlanetPage.Line("small", known + " / " + of, known >= of, dev.primordia.core.galaxy.SmallFinds.ALL_DNA));
    }

    /** A planet's mineral, by name once the player has broken a seam of it there. */
    private static List<PlanetPage.Line> mineral(Planet planet, Optional<PlanetRecipe> recipe, Set<String> firsts) {
        boolean known = firsts.contains(PlanetMinerals.FIRST);
        return recipe.map(PlanetMinerals::of).orElseGet(() -> PlanetMinerals.ofStory(planet.dimension()))
                .map(m -> new PlanetPage.Line("mineral." + (known ? m.id : "unknown"), "", known, PlanetMinerals.FIRST_DNA)).stream().toList();
    }

    /** The Planets tab with the team's relics under {@code Relics}, for the Relics tab. */
    public static CompoundTag writeWithRelics(ServerPlayer p) {
        CompoundTag t = write(page(p));
        t.put("Relics", RelicHunt.page(p));
        return t;
    }

    public static CompoundTag write(PlanetPage page) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Waymarks", page.waymarks());
        tag.putInt("Needed", page.waymarksNeeded());
        ListTag list = new ListTag();
        for (PlanetPage.Entry e : page.planets()) {
            CompoundTag t = new CompoundTag();
            t.putString("Id", e.id());
            t.putString("Name", e.name());
            t.putString("Blurb", e.blurb());
            t.putString("Family", e.family());
            t.putInt("Cover", e.cover());
            ListTag lines = new ListTag();
            for (PlanetPage.Line l : e.lines()) {
                CompoundTag lt = new CompoundTag();
                lt.putString("Key", l.key());
                lt.putString("Arg", l.arg());
                lt.putBoolean("Done", l.done());
                lt.putInt("Dna", l.dna());
                lines.add(lt);
            }
            t.put("Lines", lines);
            ListTag traits = new ListTag();
            for (String line : e.traits()) traits.add(net.minecraft.nbt.StringTag.valueOf(line));
            t.put("Traits", traits);
            list.add(t);
        }
        tag.put("Planets", list);
        return tag;
    }

    public static PlanetPage read(CompoundTag tag) {
        List<PlanetPage.Entry> out = new ArrayList<>();
        for (Tag x : tag.getList("Planets", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            List<PlanetPage.Line> lines = new ArrayList<>();
            for (Tag y : t.getList("Lines", Tag.TAG_COMPOUND)) {
                CompoundTag lt = (CompoundTag) y;
                lines.add(new PlanetPage.Line(lt.getString("Key"), lt.getString("Arg"), lt.getBoolean("Done"), lt.getInt("Dna")));
            }
            out.add(new PlanetPage.Entry(t.getString("Id"), t.getString("Name"), t.getString("Blurb"), t.getString("Family"), t.getInt("Cover"), lines,
                    t.getList("Traits", Tag.TAG_STRING).stream().map(Tag::getAsString).toList()));
        }
        return new PlanetPage(out, tag.getInt("Waymarks"), tag.getInt("Needed"));
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    /** Builds a new Waymark, and says how far out its stones are found to be. */
    public static int forTestsBuild(ServerLevel level, BlockPos at) {
        return forTestsBuild(level, at, PlanetArenas.Kind.PLAIN);
    }

    public static int forTestsBuild(ServerLevel level, BlockPos at, PlanetArenas.Kind kind) {
        build(level, at, WAYMARK_RADIUS, kind);
        return waymarkRing(level, at);
    }

    /** Wakes a planet's Waymark at {@code at} with the block alone standing in for the built structure. */
    public static void forTestsWake(ServerPlayer p, ServerLevel level, String planetId, BlockPos at) {
        level.setBlockAndUpdate(at, Voyage.WAYMARK.get().defaultBlockState());
        Voyage.Data.get(p.server).setWaymark(planetId, new Voyage.Site(Planets.dim(level), at));
        wake(p, level, planetId, Planets.get(planetId).orElseThrow(), at);
    }

    /** Comes back to a Waymark that was found at {@code at} and has gone since. */
    public static void forTestsRepair(ServerPlayer p, ServerLevel level, String planetId, BlockPos at) {
        Voyage.Data.get(p.server).setWaymark(planetId, new Voyage.Site(Planets.dim(level), at));
        wake(p, level, planetId, Planets.get(planetId).orElseThrow(), at);
    }

    /** Gives a player a planet's mark as if they had dealt with its apex and used its Waymark. */
    public static void forTestsGiveMark(ServerPlayer p, String planetId) {
        Voyage.Data d = Voyage.Data.get(p.server);
        d.addFirst(p.getUUID(), planetId, SurveyRules.APEX);
        d.addFirst(p.getUUID(), planetId, SurveyRules.WAYMARK);
    }

    public static void forTestsUseWaymark(ServerPlayer p, ServerLevel level, BlockPos pos) {
        useWaymark(p, level, pos);
    }

    public static void forTestsForget(MinecraftServer server, UUID player, String planetId) {
        Voyage.Data d = Voyage.Data.get(server);
        d.firsts.remove(player);
        d.waymarks.remove(planetId);
        d.setDirty();
    }
}

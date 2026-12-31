package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.YoungEmpire;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.faction.DeedKind;
import dev.primordia.core.faction.DeedTuning;
import dev.primordia.core.faction.Bands;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.Temperament;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * The galaxy's empires in the world: the written ones and those made from the seed ({@link EmpireGen}), who holds
 * which star ({@link EmpireLand}), and what each town has with each empire. Trade Posts, war parties and stances are
 * in {@link Empires}; what is done at a hail is in {@link EmpireHails}.
 */
public final class EmpireRealms {
    private EmpireRealms() {}

    static final Codec<Temperament> TEMPERAMENT = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Temperament::name),
            Codec.BOOL.optionalFieldOf("common", true).forGetter(Temperament::common),
            Codec.intRange(-100, 100).optionalFieldOf("start", 0).forGetter(Temperament::start),
            Codec.DOUBLE.optionalFieldOf("gifts", 1.0).forGetter(Temperament::gifts),
            Codec.INT.optionalFieldOf("drift", 0).forGetter(Temperament::drift),
            Codec.INT.optionalFieldOf("war_at", -60).forGetter(Temperament::warAt),
            Codec.INT.optionalFieldOf("declares_at", -60).forGetter(Temperament::declaresAt),
            Codec.BOOL.optionalFieldOf("fights", false).forGetter(Temperament::fights),
            Codec.BOOL.optionalFieldOf("brokers", false).forGetter(Temperament::brokers),
            Codec.BOOL.optionalFieldOf("demands", false).forGetter(Temperament::demands),
            Codec.INT.optionalFieldOf("bored_after", 0).forGetter(Temperament::boredAfter),
            Codec.STRING.listOf().optionalFieldOf("cools", List.of()).forGetter(Temperament::cools),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("likes", Map.of()).forGetter(Temperament::likes),
            Codec.STRING.listOf().optionalFieldOf("titles", List.of()).forGetter(Temperament::titles),
            Codec.STRING.optionalFieldOf("blurb", "").forGetter(Temperament::blurb)
    ).apply(i, Temperament::new));

    static final Codec<DeedTuning> DEED_ROW = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("base").forGetter(DeedTuning::base),
            Codec.DOUBLE.optionalFieldOf("repeat", 1.0).forGetter(DeedTuning::repeat),
            Codec.DOUBLE.fieldOf("min").forGetter(DeedTuning::min),
            Codec.DOUBLE.fieldOf("max").forGetter(DeedTuning::max),
            Codec.DOUBLE.fieldOf("decay").forGetter(DeedTuning::decay),
            Codec.DOUBLE.optionalFieldOf("size", 1.0).forGetter(DeedTuning::size)
    ).apply(i, DeedTuning::new));
    static final Codec<DeedKind> DEED_KIND = RecordCodecBuilder.create(i -> i.group(
            DEED_ROW.fieldOf("default").forGetter(DeedKind::fallback),
            Codec.unboundedMap(Codec.STRING, DEED_ROW).optionalFieldOf("by_temperament", Map.of()).forGetter(DeedKind::byTemperament)
    ).apply(i, DeedKind::new));
    static final Codec<Bands> BANDS = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.listOf().fieldOf("thresholds").forGetter(Bands::thresholds)
    ).apply(i, Bands::new));

    /** Everything worked out from the seed and the data, and the data it came from (a reload makes it again). */
    private record Made(Map<String, Empire> empires, Map<String, Temperament> temperaments, Map<String, EmpireGen.Realm> realms, Map<String, Empire> all,
                        List<YoungEmpire> young, Map<String, EmpireGen.Realm> reach) {}

    private static final ServerScoped<Map<String, Made>> made = ServerScoped.of(HashMap::new); // memory-only: worked out from the seed (one entry)
    private static final ServerScoped<Map<String, Genome>> people = ServerScoped.of(HashMap::new); // memory-only: worked out from the seed

    static void register() {
        Talks.register();
        Standing.register();
        EmpireMinds.register();
        EmpireDeals.register();
        Temperament.REGISTRY.validator((id, t, all, problem) -> t.likes().keySet().forEach(f -> {
            if (dev.primordia.core.voyage.Philosophy.byId(f).isEmpty()) problem.accept("unknown philosophy " + f);
        }));
        DeedKind.REGISTRY.validator((id, k, all, problem) -> {
            String bare = id.startsWith("primordia:") ? id.substring(10) : id;
            if (id.startsWith("primordia:") && !EmpireDeeds.ALL.contains(bare)) problem.accept("unknown deed " + bare);
            k.fallback().problems("default", problem);
            k.byTemperament().forEach((trait, row) -> row.problems(trait, problem));
        });
        ContentPipeline.register(ContentType.of("empire_deeds", DEED_KIND, DeedKind.REGISTRY));
        Bands.REGISTRY.validator((id, b, all, problem) -> b.problems(problem));
        ContentPipeline.register(ContentType.of("empire_bands", BANDS, Bands.REGISTRY));
        // The mod's own go by their bare names, as an empire's "trait" has always written them.
        ContentPipeline.register(new ContentType<>("temperaments", TEMPERAMENT, (all, problems) -> {
            Map<String, Temperament> bare = new LinkedHashMap<>();
            all.forEach((id, t) -> bare.put(id.startsWith("primordia:") ? id.substring(10) : id, t));
            return Temperament.REGISTRY.load(bare, problems);
        }));
    }

    private static Made made(MinecraftServer server) {
        Map<String, Empire> written = Empires.REGISTRY.all();
        Map<String, Temperament> temperaments = Temperament.REGISTRY.all();
        List<YoungEmpire> young = Data.get(server).young;
        Made m = made.get().get("");
        if (m == null || m.empires != written || m.temperaments != temperaments || m.young != young) {
            Map<String, Empire> cast = EmpireGen.cast(written, Empires.seed(server), Galaxies.Data.get(server).empiresVary());
            Map<String, EmpireGen.Realm> realms = new LinkedHashMap<>(EmpireGen.generate(Galaxies.galaxy(server), Empires.seed(server), cast));
            // The Reach's thousands don't depend on the young ones, so one more of those doesn't make them all again.
            Map<String, EmpireGen.Realm> reach = m != null && m.empires == written && m.temperaments == temperaments ? m.reach
                    : EmpireGen.reach(Galaxies.galaxy(server), Empires.seed(server));
            realms.putAll(reach);
            // Empires that began in this world come after the ones it was made with.
            young.forEach(y -> realms.put(y.id(), y.realm()));
            Map<String, Empire> all = new LinkedHashMap<>(cast);
            realms.forEach((id, r) -> all.put(id, r.empire()));
            m = new Made(written, temperaments, realms, java.util.Collections.unmodifiableMap(all), young, reach);
            made.get().put("", m);
            people.get().clear();
        }
        return m;
    }

    /** Every empire but the Gloam, with its home star and the stars it began with. */
    public static Map<String, EmpireGen.Realm> realms(MinecraftServer server) {
        return made(server).realms;
    }

    /** Every empire in this world, by id: the written ones, the Gloam's included, and the ones made from the seed. */
    public static Map<String, Empire> everyone(MinecraftServer server) {
        return made(server).all;
    }

    /** An empire as it is in the world of the running server; empty with no world open. */
    static Optional<Empire> here(String id) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null || server.overworld() == null ? Optional.empty() : Optional.ofNullable(everyone(server).get(id));
    }

    /** The body an empire's people have: its design where it has one in this world, or one from the species generator in its colour. */
    public static Genome body(ServerLevel level, String id) {
        Empire e = everyone(level.getServer()).get(id);
        if (!e.body().isEmpty()) return ApexDesigns.load(level, ResourceLocation.parse(e.body()));
        return people.get().computeIfAbsent(id, k -> YoungEmpires.body(level.getServer(), id).orElseGet(() -> people(e, peopleSeed(level.getServer(), id, e))));
    }

    private static long peopleSeed(MinecraftServer server, String id, Empire e) {
        return e.names().isEmpty() ? realms(server).get(id).people() : EmpireGen.castPeople(Empires.seed(server), id);
    }

    private static Genome people(Empire e, long seed) {
        List<PartDefinition> common = new ArrayList<>(), found = new ArrayList<>();
        for (PartDefinition def : new TreeMap<>(PartDataLoader.INSTANCE.all()).values()) (def.unlock().type() == UnlockRule.Type.STARTER ? common : found).add(def);
        Genome g = null;
        for (int tries = 0; tries < 24; tries++) { // most first tries walk; the rest are drawn again
            Random r = new Random(seed + tries * 0x9E3779B97F4A7C15L);
            // Its own handful of parts, as a biome's species share the ones native to it.
            List<PartDefinition> theirs = new ArrayList<>(found);
            java.util.Collections.shuffle(theirs, r);
            g = WildDesigns.generate(r, -1, common, theirs.subList(0, Math.min(12, theirs.size())), PartDataLoader.INSTANCE);
            if (WildDesigns.valid(g, PartDataLoader.INSTANCE) && StatCalculator.profile(g, PartDataLoader.INSTANCE).canMove()) break;
        }
        int c = e.colour();
        Paint paint = new Paint(c, shade(c, 0.45), shade(c, 1.35), g.paint().pattern());
        return new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(), paint, g.generation(), g.dnaSpent(), g.build());
    }

    private static int shade(int c, double k) {
        int r = (int) Math.min(255, (c >> 16 & 255) * k), g = (int) Math.min(255, (c >> 8 & 255) * k), b = (int) Math.min(255, (c & 255) * k);
        return r << 16 | g << 8 | b;
    }

    // ---- who holds which star ---------------------------------------------------------------------------------

    /** Who holds each star, by address: an empire's id, or {@link EmpireLand#TOWN} and a town's. The Gloam's aren't here. */
    static Map<Integer, String> land(MinecraftServer server) {
        Data d = Data.get(server);
        Map<String, EmpireGen.Realm> realms = realms(server);
        if (d.mended != realms) d.free(); // before mending, which drops the stars of empires that are gone
        if (d.land.isEmpty()) {
            d.land.putAll(EmpireLand.start(realms));
            d.land.keySet().removeAll(d.ended);
            d.setDirty();
        } else if (d.mended != realms) EmpireLand.mend(realms, d.land, d.ended);
        if (d.mended != realms) d.fill(EmpireLand.start(made(server).reach));
        d.mended = realms;
        return d.land;
    }

    /** Names the stars a town holds through what it has built. A star goes to whichever town names it most. */
    @FunctionalInterface
    public interface Territory {
        /** Calls {@code colony} once for each colony, with its star's address and its town. */
        void colonies(MinecraftServer server, BiConsumer<Integer, UUID> colony);
    }

    /** Where colonies are read from. Track D (colonies on made planets): set this, or call it from your own founding. */
    private static volatile Territory territory = EmpireRealms::outposts;

    public static void territory(Territory t) {
        territory = t;
    }

    private static void outposts(MinecraftServer server, BiConsumer<Integer, UUID> colony) {
        for (Town t : TownSavedData.get(server).all())
            for (String planet : Voyage.Data.get(server).outposts(t.id()).keySet())
                Planets.get(planet).ifPresent(p -> colony.accept(Galaxies.galaxy(server).role(p.starRole()).address(), t.id()));
    }

    /** Every colony of every town, by its star's address. */
    static void colonies(MinecraftServer server, BiConsumer<Integer, UUID> colony) {
        territory.colonies(server, colony);
    }

    /** The stars towns hold: bought, given or ceded ones, and those no empire holds where a town has the most colonies. */
    public static Map<Integer, UUID> townStars(MinecraftServer server) {
        Map<Integer, Map<UUID, Integer>> count = new TreeMap<>();
        territory.colonies(server, (star, town) -> count.computeIfAbsent(star, k -> new HashMap<>()).merge(town, 1, Integer::sum));
        Map<Integer, UUID> out = new TreeMap<>();
        count.forEach((star, by) -> {
            int most = by.values().stream().mapToInt(n -> n).max().orElse(0);
            List<UUID> first = by.entrySet().stream().filter(e -> e.getValue() == most).map(Map.Entry::getKey).toList();
            if (first.size() == 1) out.put(star, first.get(0)); // level: nobody's
        });
        land(server).forEach((star, holder) -> {
            if (holder.startsWith(EmpireLand.TOWN)) out.put(star, UUID.fromString(holder.substring(EmpireLand.TOWN.length())));
            else out.remove(star);
        });
        return out;
    }

    /** Every held star's holder for the map: {@link #land} and {@link #townStars} together. */
    static Map<Integer, String> holders(MinecraftServer server) {
        Map<Integer, String> out = new TreeMap<>(land(server));
        townStars(server).forEach((star, town) -> out.put(star, EmpireLand.TOWN + town));
        return out;
    }

    /** The empire that holds a star as a town finds it: the Gloam's, round the centre, are free to one that has lit the Kiln. */
    public static Optional<String> empireAt(MinecraftServer server, int address, @javax.annotation.Nullable UUID town) {
        return empireAt(server, address).filter(e -> !PlanetLife.kilnLit(server, town) || Empires.core().filter(c -> c.getKey().equals(e)).isEmpty());
    }

    /** The empire that holds a star, whoever asks: the Gloam always hold theirs. With a town at hand, ask for it ({@link #empireAt(MinecraftServer, int, UUID)}). */
    static Optional<String> empireAt(MinecraftServer server, int address) {
        Galaxy g = Galaxies.galaxy(server);
        Star s = g.star(address).orElse(null);
        if (s == null) return Optional.empty();
        if (g.gloam(s)) return Empires.core().map(Map.Entry::getKey);
        return Optional.ofNullable(land(server).get(address)).filter(h -> !h.startsWith(EmpireLand.TOWN));
    }

    /**
     * The planet an empire has raised at a star, by id: Spore's empires turn the world they live on fit to live on. The
     * star is one an empire has developed, or a town got from one that had.
     */
    public static Optional<String> raisedPlanet(MinecraftServer server, int address) {
        String holder = land(server).get(address);
        Data d = Data.get(server);
        boolean developed = holder != null && !holder.startsWith(EmpireLand.TOWN) && !d.raw.contains(address);
        if (!developed && !d.raised.contains(address)) return Optional.empty();
        return Galaxies.galaxy(server).star(address).map(EmpireLand::raisedPlanet).filter(i -> i >= 0)
                .map(i -> dev.primordia.core.galaxy.StarPlanets.id(address, i).dimension());
    }

    public static void forTestsEmbassy(MinecraftServer server, UUID town, String empire) {
        Data.get(server).embassies.add(Empires.key(town, empire));
    }

    public static void forTestsBuy(MinecraftServer server, int address, UUID town) {
        give(server, address, town, true);
    }

    /** Forgets the cities of a planet, and how a star was passed on (none for -1). */
    public static void forTestsUnsettle(MinecraftServer server, int address, String planet) {
        Data.get(server).settled.remove(planet);
        Data.get(server).passed.remove(address);
    }

    public static Optional<String> forTestsRaised(MinecraftServer server, int address) {
        return raisedPlanet(server, address);
    }

    /** Gives a star to a town, out of whoever's hands it was in. A world raised there stays raised. */
    static void give(MinecraftServer server, int address, UUID town) {
        give(server, address, town, false);
    }

    /** {@code bought}: only a share of its cities stay (Spore), and the rest of its people leave with their empire. */
    static void give(MinecraftServer server, int address, UUID town, boolean bought) {
        if (raisedPlanet(server, address).isPresent()) Data.get(server).raised.add(address);
        String had = land(server).get(address);
        if (had != null && !had.startsWith(EmpireLand.TOWN)) Data.get(server).passed.put(address, (Data.get(server).raw.contains(address) ? "raw|" : bought ? "bought|" : "given|") + had);
        land(server).put(address, EmpireLand.TOWN + town);
        dev.primordia.neoforge.voyage.people.EmpireCities.passed(server, address, town, bought);
        Jobs.withdraw(server, town, address);
        Data.get(server).setDirty();
    }

    /** The star a place on the hail screen is at: "#" and an address, or a planet's. */
    static Optional<Star> starOf(MinecraftServer server, String place) {
        Galaxy g = Galaxies.galaxy(server);
        if (place.startsWith(EmpireLand.STAR)) return Galaxies.starTarget(place).flatMap(g::star);
        return Planets.get(place).map(Planet::starRole).map(g::role);
    }

    // ---- what a player's map shows ----------------------------------------------------------------------------

    /** The empires a player's town knows of: the written ones, those it has met, and those whose stars are on its map. */
    static Set<String> knownTo(ServerPlayer p) {
        Set<String> out = new LinkedHashSet<>(Empires.all().keySet());
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        Map<Integer, Charting.State> known = Galaxies.known(p);
        Map<Integer, String> land = land(p.server);
        known.keySet().forEach(a -> { if (land.containsKey(a) && !land.get(a).startsWith(EmpireLand.TOWN)) out.add(land.get(a)); });
        if (town != null) for (String id : realms(p.server).keySet()) if (Relations.ledger(p.server).known(Side.town(town), Empire.side(id))) out.add(id);
        return out;
    }

    static CompoundTag describe(Empire e, int stars) {
        CompoundTag t = new CompoundTag();
        t.putString("Name", e.name());
        t.putInt("Colour", e.colour());
        t.putString("Trait", e.temperament().name());
        t.putString("Blurb", e.blurb());
        t.putBoolean("Core", e.core());
        t.putInt("Stars", stars);
        return t;
    }

    /** The towns that hold stars, by {@link EmpireLand#TOWN} and id: name, colour and how many. */
    static CompoundTag teams(MinecraftServer server) {
        Map<UUID, Integer> n = new LinkedHashMap<>();
        townStars(server).values().forEach(t -> n.merge(t, 1, Integer::sum));
        CompoundTag out = new CompoundTag();
        n.forEach((id, stars) -> TownSavedData.get(server).get(id).ifPresent(t -> out.put(EmpireLand.TOWN + id, team(t.name(), id, stars))));
        return out;
    }

    static CompoundTag team(String name, UUID id, int stars) {
        CompoundTag t = new CompoundTag();
        t.putString("Name", name);
        t.putInt("Colour", Mth.hsvToRgb(Math.floorMod(id.hashCode(), 360) / 360f, 0.35f, 1f) & 0xFFFFFF);
        t.putInt("Stars", stars);
        return t;
    }

    // ---- saved state ------------------------------------------------------------------------------------------

    /** Who met an empire first, by the name they had then, and the day of the world. */
    public record Contact(String player, long day) {}

    /** The jobs one giver has open for one town, how many it ever opened, and how many were done. */
    static final class Board {
        int serial, done;
        final List<EmpireJob> open = new ArrayList<>();
        /** Where the town stands with each of this giver's chains of jobs, by chain id. */
        final Map<String, dev.primordia.core.voyage.JobChain.State> chains = new TreeMap<>();
    }

    /** World data {@code primordia_realms}. Keys of two parts are {@link Empires#key}: town, then empire unless said. */
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_realms";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        /** Star address to its holder ({@link EmpireRealms#land}); empty until first asked for. */
        final Map<Integer, String> land = new TreeMap<>();
        /** The Reach's stars and who held each when the world was made: worked out, so {@link #land} is saved without what is still so. Null until it is. */
        private Map<Integer, String> begun;
        /** Those of them nobody holds any more. */
        private final Set<Integer> freed = new java.util.TreeSet<>();
        /** The home stars of empires that were ended at their headquarters, or whose world was broken: they never get them back by themselves. */
        final Set<Integer> ended = new java.util.TreeSet<>();
        /** The realms {@link #land} was last checked against. Not saved. */
        private Map<String, EmpireGen.Realm> mended;
        /** The first player of a town to meet each empire, and the first of anyone (keyed by the empire alone). */
        final Map<String, Contact> contacts = new TreeMap<>();
        /**
         * Each trade pact's bar toward buying a star, in hundredths of {@link dev.primordia.core.voyage.Deals#BAR_FULL}
         * (0 to 10000); a pact is there while its key is. Before brief H this was lots sold (realms v4 turns it).
         */
        final Map<String, Integer> pacts = new TreeMap<>();
        /** The day of a town's last ask of a kind, by town|empire|kind (ally, star|address, sale): one a day. */
        final Map<String, Long> offers = new TreeMap<>();
        final Set<String> embassies = new java.util.TreeSet<>();
        /** Where each embassy that is a building stands, by town|empire: the level, | and the block. */
        final Map<String, String> embassyAt = new TreeMap<>();
        /** The allies whose gift of a star has been given. */
        final Set<String> starGifts = new java.util.TreeSet<>();
        /** The day of the last demand, and of the last dealing. */
        final Map<String, Long> demands = new TreeMap<>(), dealt = new TreeMap<>();
        /** Town id to every war party it ever beat. */
        final Map<String, Integer> wins = new TreeMap<>();
        /** Who paid for a raid that is under way, by raider|star: the town|empire; and how many of an ally's paid strikes have failed since it won one. */
        final Map<String, String> paidStrikes = new TreeMap<>();
        final Map<String, Integer> strikeFails = new TreeMap<>();
        /** player|empire for each ally whose ship flies with a player; the day they last lost that ship, by the same key; and the day the Gloam last raided a player. */
        final Set<String> lent = new java.util.TreeSet<>();
        /** Allies that have sent a pilot a ship since they allied, as player|empire: one comes by itself once, and is asked for after. */
        final Set<String> sent = new java.util.TreeSet<>();
        final Map<String, Long> shipLost = new TreeMap<>(), raided = new TreeMap<>();
        final Map<String, Board> boards = new TreeMap<>();
        /** town|empire to what that empire remembers of the town ({@link Standing}). */
        final Map<String, dev.primordia.core.faction.Memories.Bond> bonds = new TreeMap<>();
        /** Player id to the calls that wait for them. */
        final Map<String, List<dev.primordia.core.voyage.talk.Calls.Call>> calls = new TreeMap<>();
        /** Things that happen once between a town and an empire, as what|town|empire to the day: its greeting, the town's first words, its warning. */
        final Map<String, Long> marks = new TreeMap<>();
        /** Town id to the stars empires have told it of. */
        final Map<String, Set<Integer>> told = new TreeMap<>();
        /** Empires with minds ({@link EmpireMinds}): stars settled and not yet developed, what one empire remembers of another
         *  (keyed {@link dev.primordia.core.voyage.mind.EmpireTurns#mind}), means and raids under way. */
        final Set<Integer> raw = new java.util.TreeSet<>();
        /** Stars a town got from an empire that had raised a world there: the world stays raised for whoever lands first. */
        final Set<Integer> raised = new java.util.TreeSet<>();
        /** Planets with an empire's own cities, and the empire that built them. */
        final Map<String, String> settled = new TreeMap<>();
        /** Stars a town got from an empire: how ("bought", "given" or, either way, "raw" for a colony not grown yet), a bar, and which. Its cities come with it, seen or not. */
        final Map<Integer, String> passed = new TreeMap<>();
        final Map<String, dev.primordia.core.faction.Memories.Bond> minds = new TreeMap<>();
        final Map<String, dev.primordia.core.voyage.mind.Means> means = new TreeMap<>();
        final List<dev.primordia.core.voyage.mind.EmpireTurns.Raid> raids = new ArrayList<>();

        /** Empires that began in this world, the oldest first; a new list each time one does ({@link EmpireRealms#made}). */
        List<YoungEmpire> young = List.of();

        /** Gives the Reach's empires the stars they began with, but for any that changed hands or were given up. */
        void fill(Map<Integer, String> start) {
            begun = start;
            start.forEach((star, holder) -> { if (!freed.contains(star)) land.putIfAbsent(star, holder); });
        }

        /** Notes which of the stars the Reach's empires began with nobody holds. Before the first fill, what was loaded stands. */
        private void free() {
            if (begun == null) return;
            freed.clear();
            for (int star : begun.keySet()) if (!land.containsKey(star)) freed.add(star);
        }

        void began(YoungEmpire y) {
            List<YoungEmpire> all = new ArrayList<>(young);
            all.add(y);
            young = List.copyOf(all);
            setDirty();
        }

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        public Optional<Contact> contact(UUID town, String empire) {
            return Optional.ofNullable(contacts.get(Empires.key(town, empire)));
        }

        public Optional<Contact> firstContact(String empire) {
            return Optional.ofNullable(contacts.get(empire));
        }

        private static CompoundTag longs(Map<String, Long> m) {
            CompoundTag t = new CompoundTag();
            m.forEach(t::putLong);
            return t;
        }

        private static CompoundTag ints(Map<String, Integer> m) {
            CompoundTag t = new CompoundTag();
            m.forEach(t::putInt);
            return t;
        }

        private static ListTag strings(Set<String> s) {
            ListTag l = new ListTag();
            s.forEach(x -> l.add(StringTag.valueOf(x)));
            return l;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            CompoundTag l = new CompoundTag(), c = new CompoundTag(), b = new CompoundTag();
            free();
            land.forEach((star, holder) -> { if (begun == null || !holder.equals(begun.get(star))) l.putString(String.valueOf(star), holder); });
            if (!freed.isEmpty()) tag.put("Freed", new net.minecraft.nbt.IntArrayTag(List.copyOf(freed)));
            if (!ended.isEmpty()) tag.put("Ended", new net.minecraft.nbt.IntArrayTag(List.copyOf(ended)));
            contacts.forEach((k, v) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Player", v.player());
                e.putLong("Day", v.day());
                c.put(k, e);
            });
            boards.forEach((k, v) -> {
                CompoundTag e = new CompoundTag();
                e.putInt("Serial", v.serial);
                e.putInt("Done", v.done);
                ListTag open = new ListTag();
                v.open.forEach(j -> open.add(Jobs.write(j)));
                e.put("Open", open);
                if (!v.chains.isEmpty()) {
                    CompoundTag ch = new CompoundTag();
                    v.chains.forEach((id, st) -> {
                        CompoundTag x = new CompoundTag();
                        x.putInt("Step", st.step());
                        x.putLong("Failed", st.failed());
                        x.putBoolean("Finished", st.finished());
                        ch.put(id, x);
                    });
                    e.put("Chains", ch);
                }
                b.put(k, e);
            });
            tag.put("Land", l);
            tag.put("Contacts", c);
            tag.put("Pacts", ints(pacts));
            tag.put("Embassies", strings(embassies));
            if (!embassyAt.isEmpty()) {
                CompoundTag at = new CompoundTag();
                embassyAt.forEach(at::putString);
                tag.put("EmbassyAt", at);
            }
            tag.put("StarGifts", strings(starGifts));
            tag.put("Demands", longs(demands));
            tag.put("Dealt", longs(dealt));
            tag.put("Offers", longs(offers));
            tag.put("Wins", ints(wins));
            if (!strikeFails.isEmpty()) tag.put("StrikeFails", ints(strikeFails));
            if (!paidStrikes.isEmpty()) {
                CompoundTag paid = new CompoundTag();
                paidStrikes.forEach(paid::putString);
                tag.put("PaidStrikes", paid);
            }
            tag.put("Lent", strings(lent));
            if (!sent.isEmpty()) tag.put("ShipsSent", strings(sent));
            tag.put("ShipLost", longs(shipLost));
            tag.put("Raided", longs(raided));
            tag.put("Boards", b);
            CompoundTag h = new CompoundTag(), cl = new CompoundTag(), tl = new CompoundTag();
            bonds.forEach((k, bond) -> h.put(k, writeBond(bond)));
            calls.forEach((k, v) -> {
                ListTag list = new ListTag();
                for (var x : v) {
                    CompoundTag e = new CompoundTag();
                    e.putString("Empire", x.empire());
                    e.putString("Kind", x.kind().id);
                    e.putLong("Day", x.day());
                    e.putString("Arg", x.arg());
                    e.putInt("Delta", x.delta());
                    list.add(e);
                }
                if (!list.isEmpty()) cl.put(k, list);
            });
            told.forEach((k, v) -> { if (!v.isEmpty()) tl.putIntArray(k, v.stream().mapToInt(Integer::intValue).toArray()); });
            // Written only when there is something, so a world that never talked saves as it always did.
            if (!h.isEmpty()) tag.put("Memories", h);
            if (!cl.isEmpty()) tag.put("Calls", cl);
            if (!marks.isEmpty()) tag.put("Marks", longs(marks));
            if (!tl.isEmpty()) tag.put("Told", tl);
            // Empires with minds (v4), each only when there is something.
            if (!raised.isEmpty()) tag.putIntArray("Raised", raised.stream().mapToInt(Integer::intValue).toArray());
            CompoundTag st = new CompoundTag(), ps = new CompoundTag();
            settled.forEach(st::putString);
            passed.forEach((k, v) -> ps.putString(Integer.toString(k), v));
            if (!st.isEmpty()) tag.put("Settled", st);
            if (!ps.isEmpty()) tag.put("Passed", ps);
            if (!raw.isEmpty()) tag.putIntArray("Raw", raw.stream().mapToInt(Integer::intValue).toArray());
            CompoundTag mi = new CompoundTag(), me = new CompoundTag();
            minds.forEach((k, bond) -> mi.put(k, writeBond(bond)));
            means.forEach((k, m) -> {
                CompoundTag e = new CompoundTag();
                e.putString("Quirk", m.quirk().id);
                e.putInt("Arms", m.arms());
                e.putInt("Fighters", m.fighters());
                e.putInt("Bombers", m.bombers());
                e.putInt("TurretDamage", m.turretDamage());
                e.putInt("TurretHealth", m.turretHealth());
                e.putDouble("Travel", m.travel());
                e.putInt("SueSum", m.sueSum());
                e.putDouble("SueChance", m.sueChance());
                me.put(k, e);
            });
            ListTag ra = new ListTag();
            for (var r : raids) {
                CompoundTag e = new CompoundTag();
                e.putString("Raider", r.raider());
                e.putString("Victim", r.victim());
                e.putInt("Star", r.star());
                e.putLong("Day", r.day());
                ra.add(e);
            }
            if (!mi.isEmpty()) tag.put("Minds", mi);
            if (!me.isEmpty()) tag.put("Means", me);
            if (!ra.isEmpty()) tag.put("Raids", ra);
            ListTag yo = new ListTag();
            for (YoungEmpire y : young) {
                CompoundTag e = new CompoundTag();
                e.putString("Planet", y.planet());
                e.putString("Name", y.name());
                e.putString("Trait", y.trait());
                e.putInt("Colour", y.colour());
                e.putString("Craves", y.craves());
                e.putInt("Home", y.home());
                if (!y.raised().isEmpty()) e.putString("Raised", y.raised());
                e.putLong("Day", y.day());
                yo.add(e);
            }
            if (!yo.isEmpty()) tag.put("Young", yo);
            return Versioned.stamp(tag, SaveFormats.REALMS);
        }

        /** What one side remembers of another: its memories, and for a town's bond the fit, the last meter written and the demands. */
        private static CompoundTag writeBond(dev.primordia.core.faction.Memories.Bond bond) {
            CompoundTag e = new CompoundTag();
            if (bond.fit != null) e.putInt("Fit", bond.fit);
            if (bond.synced != null) e.putInt("Synced", bond.synced);
            if (!bond.asked.isEmpty()) e.putLongArray("Asked", bond.asked.stream().mapToLong(Long::longValue).toArray());
            ListTag rows = new ListTag();
            for (var m : bond.memories.values()) {
                CompoundTag r = new CompoundTag();
                r.putString("Kind", m.kind());
                r.putDouble("Value", m.value());
                r.putLong("Day", m.day());
                r.putInt("Times", m.times());
                if (!m.by().isEmpty()) r.putString("By", m.by());
                rows.add(r);
            }
            e.put("Rows", rows);
            return e;
        }

        private static dev.primordia.core.faction.Memories.Bond readBond(CompoundTag e) {
            var bond = new dev.primordia.core.faction.Memories.Bond();
            if (e.contains("Fit")) bond.fit = e.getInt("Fit");
            if (e.contains("Synced")) bond.synced = e.getInt("Synced");
            for (long day : e.getLongArray("Asked")) bond.asked.add(day);
            for (Tag t : e.getList("Rows", Tag.TAG_COMPOUND)) {
                CompoundTag r = (CompoundTag) t;
                bond.memories.put(r.getString("Kind"), new dev.primordia.core.faction.Memory(r.getString("Kind"), r.getDouble("Value"), r.getLong("Day"), r.getInt("Times"), r.getString("By")));
            }
            return bond;
        }

        private static void longs(CompoundTag t, Map<String, Long> into) {
            for (String k : t.getAllKeys()) into.put(k, t.getLong(k));
        }

        private static void ints(CompoundTag t, Map<String, Integer> into) {
            for (String k : t.getAllKeys()) into.put(k, t.getInt(k));
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.REALMS);
            Data d = new Data();
            CompoundTag l = tag.getCompound("Land"), c = tag.getCompound("Contacts"), b = tag.getCompound("Boards");
            for (String k : l.getAllKeys()) d.land.put(Integer.parseInt(k), l.getString(k));
            for (int a : tag.getIntArray("Freed")) d.freed.add(a);
            for (int a : tag.getIntArray("Ended")) d.ended.add(a);
            for (String k : c.getAllKeys()) d.contacts.put(k, new Contact(c.getCompound(k).getString("Player"), c.getCompound(k).getLong("Day")));
            for (Tag t : tag.getList("Lent", Tag.TAG_STRING)) d.lent.add(t.getAsString());
            for (Tag t : tag.getList("ShipsSent", Tag.TAG_STRING)) d.sent.add(t.getAsString());
            for (String k : b.getAllKeys()) {
                Board board = new Board();
                board.serial = b.getCompound(k).getInt("Serial");
                board.done = b.getCompound(k).getInt("Done");
                for (Tag t : b.getCompound(k).getList("Open", Tag.TAG_COMPOUND)) Jobs.read((CompoundTag) t).ifPresent(board.open::add);
                CompoundTag ch = b.getCompound(k).getCompound("Chains");
                for (String id : ch.getAllKeys()) {
                    CompoundTag x = ch.getCompound(id);
                    board.chains.put(id, new dev.primordia.core.voyage.JobChain.State(x.getInt("Step"), x.getLong("Failed"), x.getBoolean("Finished")));
                }
                d.boards.put(k, board);
            }
            ints(tag.getCompound("Pacts"), d.pacts);
            for (Tag t : tag.getList("Embassies", Tag.TAG_STRING)) d.embassies.add(t.getAsString());
            for (String k : tag.getCompound("EmbassyAt").getAllKeys()) d.embassyAt.put(k, tag.getCompound("EmbassyAt").getString(k));
            for (Tag t : tag.getList("StarGifts", Tag.TAG_STRING)) d.starGifts.add(t.getAsString());
            longs(tag.getCompound("Demands"), d.demands);
            longs(tag.getCompound("Dealt"), d.dealt);
            longs(tag.getCompound("Offers"), d.offers);
            ints(tag.getCompound("Wins"), d.wins);
            ints(tag.getCompound("StrikeFails"), d.strikeFails);
            for (String k : tag.getCompound("PaidStrikes").getAllKeys()) d.paidStrikes.put(k, tag.getCompound("PaidStrikes").getString(k));
            longs(tag.getCompound("ShipLost"), d.shipLost);
            longs(tag.getCompound("Raided"), d.raided);
            CompoundTag h = tag.getCompound("Memories"), cl = tag.getCompound("Calls"), tl = tag.getCompound("Told");
            for (String k : h.getAllKeys()) d.bonds.put(k, readBond(h.getCompound(k)));
            for (String k : cl.getAllKeys()) {
                List<dev.primordia.core.voyage.talk.Calls.Call> list = new ArrayList<>();
                for (Tag t : cl.getList(k, Tag.TAG_COMPOUND)) {
                    CompoundTag e = (CompoundTag) t;
                    dev.primordia.core.voyage.talk.Calls.Kind.byId(e.getString("Kind")).ifPresent(kind ->
                            list.add(new dev.primordia.core.voyage.talk.Calls.Call(e.getString("Empire"), kind, e.getLong("Day"), e.getString("Arg"), e.getInt("Delta"))));
                }
                d.calls.put(k, list);
            }
            longs(tag.getCompound("Marks"), d.marks);
            for (int a : tag.getIntArray("Raw")) d.raw.add(a);
            for (int a : tag.getIntArray("Raised")) d.raised.add(a);
            CompoundTag st = tag.getCompound("Settled"), ps = tag.getCompound("Passed");
            for (String k : st.getAllKeys()) d.settled.put(k, st.getString(k));
            for (String k : ps.getAllKeys()) d.passed.put(Integer.parseInt(k), ps.getString(k));
            CompoundTag mi = tag.getCompound("Minds"), me = tag.getCompound("Means");
            for (String k : mi.getAllKeys()) d.minds.put(k, readBond(mi.getCompound(k)));
            for (String k : me.getAllKeys()) {
                CompoundTag e = me.getCompound(k);
                d.means.put(k, new dev.primordia.core.voyage.mind.Means(dev.primordia.core.voyage.mind.Quirk.byId(e.getString("Quirk")).orElse(dev.primordia.core.voyage.mind.Quirk.NONE),
                        e.getInt("Arms"), e.getInt("Fighters"), e.getInt("Bombers"), e.getInt("TurretDamage"), e.getInt("TurretHealth"), e.getDouble("Travel"),
                        e.getInt("SueSum"), e.getDouble("SueChance")));
            }
            for (Tag t : tag.getList("Raids", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.raids.add(new dev.primordia.core.voyage.mind.EmpireTurns.Raid(e.getString("Raider"), e.getString("Victim"), e.getInt("Star"), e.getLong("Day")));
            }
            for (Tag t : tag.getList("Young", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                d.began(new YoungEmpire(e.getString("Planet"), e.getString("Name"), e.getString("Trait"), e.getInt("Colour"), e.getString("Craves"), e.getInt("Home"),
                        e.getString("Raised"), e.getLong("Day")));
            }
            d.setDirty(false);
            for (String k : tl.getAllKeys()) {
                Set<Integer> stars = new java.util.TreeSet<>();
                for (int a : tl.getIntArray(k)) stars.add(a);
                d.told.put(k, stars);
            }
            return d;
        }

        /** Everything kept of talks with empires, in one line, to compare before and after a restart. */
        public String forTestsTalks() {
            Map<String, Object> waits = new TreeMap<>(calls);
            waits.values().removeIf(v -> ((List<?>) v).isEmpty()); // a list with nothing waiting is not saved
            Map<String, Object> kept = new TreeMap<>();
            bonds.forEach((k, b) -> kept.put(k, b.fit + "/" + b.synced + "/" + b.asked + "/" + b.memories));
            return kept + " " + waits + " " + marks + " " + told;
        }

        public List<YoungEmpire> forTestsYoung() {
            return young;
        }

        /** Everything kept of empires with minds, in one line, to compare before and after a restart. */
        public String forTestsMinds() {
            Map<String, Object> kept = new TreeMap<>();
            minds.forEach((k, b) -> kept.put(k, b.memories));
            return raw + " " + kept + " " + means + " " + raids;
        }

        /** Written out and read back, as a server restart would. */
        /** Tests: one that has these stars held, and the Reach's empires given those they began with. */
        public static Data forTestsReach(Map<Integer, String> held, Map<Integer, String> start) {
            Data d = new Data();
            d.land.putAll(held);
            d.fill(start);
            return d;
        }

        /** Tests: who holds which star here, and the same data saved and read back, before the Reach is worked out again. */
        public Map<Integer, String> forTestsLand() { return land; }

        /** Tests: the home stars of ended empires. */
        public Set<Integer> forTestsEnded() { return ended; }

        public Data forTestsAgain(HolderLookup.Provider reg) { return load(save(new CompoundTag(), reg), reg); }

        /** Tests: the Reach's empires given the stars they began with again, as when a world is opened. */
        public void forTestsFill(Map<Integer, String> start) {
            free();
            fill(start);
        }

        public static Data forTestsReload(MinecraftServer server) {
            return load(get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        }
    }

    // ---- for tests and pictures -------------------------------------------------------------------------------

    /** The land of a galaxy with no world open, as it begins. */
    static Map<Integer, String> devLand(Galaxy g, long seed, Map<String, Empire> into) {
        Map<String, EmpireGen.Realm> realms = EmpireGen.generate(g, seed, EmpireGen.cast(Empires.all(), seed, true));
        realms.forEach((id, r) -> into.put(id, r.empire()));
        return EmpireLand.start(realms);
    }

    /** A generated empire's people, with no world open. */
    static Genome devBody(Empire e, long seed) {
        return people(e, seed);
    }

    /** The nearest star an empire holds that isn't its home, given one if it has none. */
    public static int forTestsBorderStar(MinecraftServer server, String empire) {
        EmpireGen.Realm r = realms(server).get(empire);
        return EmpireLand.of(land(server), empire).stream().filter(a -> a != r.home()).findFirst().orElseGet(() -> {
            Galaxy g = Galaxies.galaxy(server);
            int a = g.stars().stream().filter(s -> EmpireGen.holdable(g, s) && !land(server).containsKey(s.address()))
                    .min(Comparator.comparingDouble(s -> s.distance(g.star(r.home()).orElseThrow()))).orElseThrow().address();
            land(server).put(a, empire);
            return a;
        });
    }

    public static Map<Integer, String> forTestsLand(MinecraftServer server) {
        return land(server);
    }

    /** Drops everything a test's town and player had with the empires, and gives its stars back to {@code holder}. */
    public static void forTestsForget(MinecraftServer server, UUID town, UUID player, String holder) {
        Data d = Data.get(server);
        String t = town.toString();
        List<Map<String, ?>> maps = List.of(d.contacts, d.pacts, d.demands, d.dealt, d.wins, d.boards, d.offers, d.strikeFails);
        maps.forEach(m -> m.keySet().removeIf(k -> k.startsWith(t)));
        d.paidStrikes.values().removeIf(k -> k.startsWith(t));
        d.embassies.removeIf(k -> k.startsWith(t));
        d.embassyAt.keySet().removeIf(k -> k.startsWith(t));
        d.starGifts.removeIf(k -> k.startsWith(t));
        d.lent.removeIf(k -> k.startsWith(player.toString()));
        d.sent.removeIf(k -> k.startsWith(player.toString()));
        d.shipLost.keySet().removeIf(k -> k.startsWith(player.toString()));
        d.raided.remove(player.toString());
        d.bonds.keySet().removeIf(k -> k.startsWith(t));
        d.calls.remove(player.toString());
        d.marks.keySet().removeIf(k -> k.contains("|" + t + "|"));
        d.told.remove(t);
        land(server).replaceAll((star, h) -> h.equals(EmpireLand.TOWN + town) ? holder : h);
        d.setDirty();
    }

    /** Tests: how many raids are under way, and those made since a count dropped. */
    public static int forTestsRaids(MinecraftServer server) {
        return Data.get(server).raids.size();
    }

    public static void forTestsDropRaids(MinecraftServer server, int keep) {
        Data d = Data.get(server);
        while (d.raids.size() > keep) d.raids.remove(d.raids.size() - 1);
        d.setDirty();
    }

    static long today(MinecraftServer server) {
        return WorldClock.day(server);
    }
}

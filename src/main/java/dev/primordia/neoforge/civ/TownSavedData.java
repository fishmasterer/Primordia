package dev.primordia.neoforge.civ;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.ClaimNodes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.sheet.StandingWork;
import dev.primordia.core.civ.sheet.TownSheet;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Every player town in the world ({@code primordia_towns}), keyed by town id (the id of the tribe it grew from), and
 * each town's goods ledger (materials, and today's Town Chest intake, {@link TownGoods.Ledger}).
 *
 * <p>Version 2 added the ledgers; a version 1 file reads with every ledger empty.
 */
public final class TownSavedData extends WorldStore<TownSavedData.Towns> {
    public static final String NAME = "primordia_towns";

    /**
     * Everything saved, immutable: towns, ledgers, buildings and Claim Posts per town, days a member was online, and
     * each town's look when it isn't the timber look (TownForms), its mood, the colour it
     * chose, and what its sheet keeps.
     */
    public record Towns(Map<UUID, Town> towns, Map<UUID, TownGoods.Ledger> ledgers, Map<UUID, List<TownBuilding.Placed>> buildings,
                        Map<UUID, List<ClaimNodes.Post>> posts, Map<UUID, Long> onlineDays, Map<UUID, CityKit.Look> looks, Map<UUID, MoodState> moods,
                        Map<UUID, Dress> dress, Map<UUID, TownSheet> sheets) {
        static final Towns EMPTY = new Towns(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());

        Towns withTowns(Map<UUID, Town> m) { return m == towns ? this : new Towns(m, ledgers, buildings, posts, onlineDays, looks, moods, dress, sheets); }
        Towns withLedgers(Map<UUID, TownGoods.Ledger> m) { return m == ledgers ? this : new Towns(towns, m, buildings, posts, onlineDays, looks, moods, dress, sheets); }
        Towns withBuildings(Map<UUID, List<TownBuilding.Placed>> m) { return m == buildings ? this : new Towns(towns, ledgers, m, posts, onlineDays, looks, moods, dress, sheets); }
        Towns withPosts(Map<UUID, List<ClaimNodes.Post>> m) { return m == posts ? this : new Towns(towns, ledgers, buildings, m, onlineDays, looks, moods, dress, sheets); }
        Towns withOnlineDays(Map<UUID, Long> m) { return m == onlineDays ? this : new Towns(towns, ledgers, buildings, posts, m, looks, moods, dress, sheets); }
        Towns withLooks(Map<UUID, CityKit.Look> m) { return m == looks ? this : new Towns(towns, ledgers, buildings, posts, onlineDays, m, moods, dress, sheets); }
        Towns withMoods(Map<UUID, MoodState> m) { return m == moods ? this : new Towns(towns, ledgers, buildings, posts, onlineDays, looks, m, dress, sheets); }
        Towns withDress(Map<UUID, Dress> m) { return m == dress ? this : new Towns(towns, ledgers, buildings, posts, onlineDays, looks, moods, m, sheets); }
        Towns withSheets(Map<UUID, TownSheet> m) { return m == sheets ? this : new Towns(towns, ledgers, buildings, posts, onlineDays, looks, moods, dress, m); }
    }

    /**
     * A town's palette beside its look: the colour it flies when that isn't the look's own ("" when it is), and whether
     * its citizens are changing its standing buildings to the palette.
     *
     * @param land the name of the land whose style it builds in ({@link dev.primordia.core.civ.Land}), or "" for its look's
     *             own materials: what every town from before the land styles has, until its leader says otherwise
     */
    public record Dress(String colour, boolean redress, String land) {
        public static final Dress NONE = new Dress("", false, "");
    }

    // ---- the file's shape ------------------------------------------------------------------------------------

    public static final Codec<Town> TOWN = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Id").forGetter(Town::id),
            WorldCodecs.UUID.fieldOf("Leader").forGetter(Town::leader),
            WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Town::name),
            WorldCodecs.field(Codec.STRING, "Dim", "").forGetter(t -> t.hall().dim()),
            WorldCodecs.XYZ.fieldOf("Hall").forGetter(t -> new int[]{t.hall().x(), t.hall().y(), t.hall().z()}),
            WorldCodecs.field(Codec.STRING.xmap(TownStyle::parse, TownStyle::name), "Style", TownStyle.parse("")).forGetter(Town::style),
            WorldCodecs.field(Codec.INT, "CitizensAtFounding", 0).forGetter(Town::citizensAtFounding),
            WorldCodecs.field(Codec.LONG, "FoundedDay", 0L).forGetter(Town::foundedDay),
            WorldCodecs.field(Codec.INT, "Level", 0).forGetter(Town::level),
            WorldCodecs.flag("Great").forGetter(Town::great),
            WorldCodecs.flag("Capital").forGetter(Town::capital)
    ).apply(i, (id, leader, name, dim, hall, style, citizens, day, level, great, capital) ->
            new Town(id, leader, name, new Town.Hall(dim, hall[0], hall[1], hall[2]), style, citizens, day, level, great, capital)));

    static final Codec<Pair<UUID, TownGoods.Ledger>> LEDGER = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Town").forGetter(Pair::getFirst),
            WorldCodecs.field(Codec.LONG, "Materials", 0L).forGetter(p -> p.getSecond().goods().amount(Resource.MATERIALS)),
            WorldCodecs.field(Codec.LONG, "Wealth", 0L).forGetter( // only a town from before one money has any (TownStores.fold)
                    p -> p.getSecond().goods().amount(Resource.WEALTH)),
            WorldCodecs.field(Codec.LONG, "Cap", Stockpile.DEFAULT_CAP).forGetter(p -> p.getSecond().goods().cap()),
            WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(p -> p.getSecond().day()),
            WorldCodecs.field(Codec.INT, "MaterialsToday", 0).forGetter(p -> p.getSecond().materialsToday()),
            WorldCodecs.field(Codec.INT, "MoneyToday", 0).forGetter(p -> p.getSecond().moneyToday()),
            WorldCodecs.field(Codec.INT, "MaterialsOver", 0).forGetter(p -> p.getSecond().materialsOver()),
            WorldCodecs.field(Codec.INT, "MoneyOver", 0).forGetter(p -> p.getSecond().moneyOver())
    ).apply(i, (town, materials, wealth, cap, day, mToday, wToday, mOver, wOver) -> {
        Map<Resource, Long> amounts = new EnumMap<>(Resource.class);
        amounts.put(Resource.MATERIALS, materials);
        amounts.put(Resource.WEALTH, wealth);
        return Pair.of(town, new TownGoods.Ledger(Stockpile.of(amounts, cap), day, mToday, wToday, mOver, wOver));
    }));

    static final Codec<Pair<UUID, TownBuilding.Placed>> BUILDING = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Town").forGetter(Pair::getFirst),
            WorldCodecs.byId(TownBuilding::byId, b -> b.id, "building").fieldOf("Kind").forGetter(p -> p.getSecond().kind()),
            WorldCodecs.byName(CityPlan.Quarter.class).fieldOf("Quarter").forGetter(p -> p.getSecond().plot().quarter()),
            WorldCodecs.field(Codec.INT, "Ex", 0).forGetter(p -> p.getSecond().plot().ex()),
            WorldCodecs.field(Codec.INT, "Ez", 0).forGetter(p -> p.getSecond().plot().ez()),
            WorldCodecs.UUID.fieldOf("Order").forGetter(p -> p.getSecond().order()),
            WorldCodecs.field(Codec.BOOL, "Done", false).forGetter(p -> p.getSecond().done()),
            WorldCodecs.flag("Ward").forGetter(p -> p.getSecond().ward()),
            WorldCodecs.flag("Repairing").forGetter(p -> p.getSecond().repairing()),
            WorldCodecs.optional(Codec.STRING, "From").forGetter(p -> Optional.of(p.getSecond().from()).filter(f -> !f.isEmpty())),
            WorldCodecs.field(Codec.INT, "Level", 1).forGetter(p -> p.getSecond().level())
    ).apply(i, (town, kind, quarter, ex, ez, order, done, ward, repairing, from, level) ->
            Pair.of(town, new TownBuilding.Placed(kind, new CityPlan.Plot(quarter, ex, ez), order, done, ward, repairing, from.orElse(""), level))));

    static final Codec<Pair<UUID, Dress>> DRESS = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Town").forGetter(Pair::getFirst),
            WorldCodecs.field(Codec.STRING, "Colour", "").forGetter(p -> p.getSecond().colour()),
            WorldCodecs.flag("Redress").forGetter(p -> p.getSecond().redress()),
            WorldCodecs.optional(Codec.STRING, "Land").forGetter(p -> Optional.of(p.getSecond().land()).filter(l -> !l.isEmpty()))
    ).apply(i, (town, colour, redress, land) -> Pair.of(town, new Dress(TownForms.COLOURS.contains(colour) ? colour : "", redress,
            land.flatMap(dev.primordia.core.civ.Land::named).map(dev.primordia.core.civ.Land::name).orElse("")))));

    static final Codec<Pair<UUID, TownSheet>> SHEET = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Town").forGetter(Pair::getFirst),
            WorldCodecs.field(Codec.DOUBLE, "Security", TownSheet.UNSEEN).forGetter(p -> p.getSecond().security()),
            WorldCodecs.field(Codec.STRING.xmap(StandingWork::byId, StandingWork::id), "Work", StandingWork.FIELDS).forGetter(p -> p.getSecond().work()),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "Food", Map.of()).forGetter(p -> p.getSecond().food())
    ).apply(i, (town, security, work, food) -> Pair.of(town, new TownSheet(security, work, food))));

    static final Codec<Pair<UUID, ClaimNodes.Post>> POST = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Town").forGetter(Pair::getFirst),
            WorldCodecs.UUID.fieldOf("Id").forGetter(p -> p.getSecond().id()),
            WorldCodecs.field(Codec.STRING, "Dim", "").forGetter(p -> p.getSecond().dim()),
            WorldCodecs.XYZ.fieldOf("Pos").forGetter(p -> new int[]{p.getSecond().x(), p.getSecond().y(), p.getSecond().z()}),
            WorldCodecs.byId(ClaimNodes.Kind::byId, k -> k.id, "claim post").fieldOf("Kind").forGetter(p -> p.getSecond().kind()),
            WorldCodecs.field(Codec.LONG, "LastVisit", 0L).forGetter(p -> p.getSecond().lastVisit()),
            WorldCodecs.field(Codec.BOOL, "OwnChunk", false).forGetter(p -> p.getSecond().ownChunk())
    ).apply(i, (town, id, dim, pos, kind, visit, own) ->
            Pair.of(town, new ClaimNodes.Post(id, dim, pos[0], pos[1], pos[2], kind, visit, own))));

    private static final Codec<MoodState.Timed> TIMED = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.LONG, "FestivalDay", -1L).forGetter(MoodState.Timed::festivalDay),
            WorldCodecs.field(Codec.INT, "FestivalStars", 0).forGetter(MoodState.Timed::festivalStars),
            WorldCodecs.field(Codec.LONG, "PartyDay", -1L).forGetter(MoodState.Timed::partyDay),
            WorldCodecs.field(Codec.LONG, "RaidDay", -1L).forGetter(MoodState.Timed::raidDay),
            WorldCodecs.field(Codec.BOOL, "RaidBeaten", false).forGetter(MoodState.Timed::raidBeaten)
    ).apply(i, MoodState.Timed::new));

    private static final Codec<MoodState.Unrest> UNREST = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.byName(MoodState.Kind.class).fieldOf("Kind").forGetter(MoodState.Unrest::kind),
            WorldCodecs.field(Codec.LONG, "Since", -1L).forGetter(MoodState.Unrest::since),
            WorldCodecs.field(Codec.INT, "Days", 0).forGetter(MoodState.Unrest::days),
            WorldCodecs.field(Codec.BOOL, "Held", false).forGetter(MoodState.Unrest::held),
            WorldCodecs.byName(TownMood.Source.class).fieldOf("Cause").forGetter(MoodState.Unrest::cause),
            WorldCodecs.field(Codec.INT, "Value", 0).forGetter(MoodState.Unrest::value)
    ).apply(i, MoodState.Unrest::new));

    private static final Codec<MoodState.Promise> PROMISE = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.byName(TownMood.Source.class).fieldOf("Source").forGetter(MoodState.Promise::source),
            WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(MoodState.Promise::day),
            WorldCodecs.field(Codec.INT, "Value", 0).forGetter(MoodState.Promise::value)
    ).apply(i, MoodState.Promise::new));

    static final Codec<Pair<UUID, MoodState>> MOOD = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Town").forGetter(Pair::getFirst),
            WorldCodecs.field(Codec.DOUBLE, "Mood", MoodState.NEW.mood()).forGetter(p -> p.getSecond().mood()),
            WorldCodecs.field(Codec.INT, "Angry", 0).forGetter(p -> p.getSecond().angry()),
            WorldCodecs.field(Codec.INT, "Low", 0).forGetter(p -> p.getSecond().low()),
            WorldCodecs.field(Codec.INT, "Civic", 0).forGetter(p -> p.getSecond().civic().all()),
            WorldCodecs.field(Codec.INT, "CivicCount", 0).forGetter(p -> p.getSecond().civic().count()),
            WorldCodecs.field(Codec.BOOL, "Walls", false).forGetter(p -> p.getSecond().walls()),
            WorldCodecs.field(TIMED, "Timed", MoodState.Timed.NONE).forGetter(p -> p.getSecond().timed()),
            WorldCodecs.field(UNREST, "Unrest", MoodState.Unrest.NONE).forGetter(p -> p.getSecond().unrest()),
            WorldCodecs.optional(PROMISE, "Promise").forGetter(p -> p.getSecond().promise())
    ).apply(i, (town, mood, angry, low, civic, count, walls, timed, unrest, promise) ->
            Pair.of(town, new MoodState(mood, angry, low, new TownMood.Civic(civic, count), walls, timed, unrest, promise))));

    /**
     * {@code Towns}, {@code Ledgers}, flat {@code Buildings} and {@code Posts} lists, {@code OnlineDays}, {@code Looks},
     * {@code Moods}, {@code Dress}, {@code Sheets}, and {@code Version} 2 (the old field; the format's own version is in {@link SaveFormats#TOWNS}).
     */
    static final Codec<Towns> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(TOWN), "Towns", List.of()).forGetter(d -> List.copyOf(d.towns().values())),
            WorldCodecs.field(WorldCodecs.list(LEDGER), "Ledgers", List.of()).forGetter(d -> pairs(d.ledgers())),
            WorldCodecs.field(WorldCodecs.list(BUILDING), "Buildings", List.of()).forGetter(d -> flatten(d.buildings())),
            WorldCodecs.field(WorldCodecs.list(POST), "Posts", List.of()).forGetter(d -> flatten(d.posts())),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG), "OnlineDays", Map.of()).forGetter(Towns::onlineDays),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.byName(CityKit.Look.class)), "Looks", Map.of()).forGetter(Towns::looks),
            WorldCodecs.field(WorldCodecs.list(MOOD), "Moods", List.of()).forGetter(d -> pairs(d.moods())),
            WorldCodecs.optional(WorldCodecs.list(DRESS), "Dress").forGetter(d -> Optional.of(pairs(d.dress())).filter(l -> !l.isEmpty())),
            WorldCodecs.optional(WorldCodecs.list(SHEET), "Sheets").forGetter(d -> Optional.of(pairs(d.sheets())).filter(l -> !l.isEmpty())),
            WorldCodecs.field(Codec.INT, "Version", 2).forGetter(d -> 2)
    ).apply(i, (towns, ledgers, buildings, posts, days, looks, moods, dress, sheets, version) -> {
        Map<UUID, Town> byId = new LinkedHashMap<>();
        towns.forEach(t -> byId.put(t.id(), t));
        Map<UUID, TownGoods.Ledger> books = new LinkedHashMap<>();
        ledgers.forEach(p -> books.put(p.getFirst(), p.getSecond()));
        Map<UUID, MoodState> felt = new LinkedHashMap<>();
        moods.forEach(p -> felt.put(p.getFirst(), p.getSecond()));
        Map<UUID, Dress> worn = new LinkedHashMap<>();
        dress.orElse(List.of()).forEach(p -> worn.put(p.getFirst(), p.getSecond()));
        Map<UUID, TownSheet> kept = new LinkedHashMap<>();
        sheets.orElse(List.of()).forEach(p -> kept.put(p.getFirst(), p.getSecond()));
        return new Towns(byId, books, group(buildings), group(posts), days, looks, felt, worn, kept);
    }));

    public static final Kind<Towns, TownSavedData> KIND = WorldStore.kind(NAME, SaveFormats.TOWNS, CODEC, () -> Towns.EMPTY, TownSavedData::new);
    public static final Factory<TownSavedData> FACTORY = KIND.factory();

    private TownSavedData(Towns towns) {
        super(KIND, towns);
    }

    public static TownSavedData get(MinecraftServer server) {
        return KIND.get(server);
    }

    // ---- reading -------------------------------------------------------------------------------------------

    public Optional<Town> get(UUID id) {
        return Optional.ofNullable(get().towns().get(id));
    }

    public Optional<Town> ledBy(UUID leader) {
        for (Town t : get().towns().values()) if (t.leader().equals(leader)) return Optional.of(t);
        return Optional.empty();
    }

    public Collection<Town> all() {
        return List.copyOf(get().towns().values());
    }

    /** The town's goods ledger (empty for a town that has none yet). */
    public TownGoods.Ledger ledger(UUID town) {
        return get().ledgers().getOrDefault(town, TownGoods.Ledger.EMPTY);
    }

    /** The town's buildings, planned and finished, in the order they were placed. */
    public List<TownBuilding.Placed> buildings(UUID town) {
        return get().buildings().getOrDefault(town, List.of());
    }

    /** The town's Claim Posts. */
    public List<ClaimNodes.Post> posts(UUID town) {
        return get().posts().getOrDefault(town, List.of());
    }

    /** Every town's posts, for spacing. */
    public List<ClaimNodes.Post> allPosts() {
        List<ClaimNodes.Post> out = new ArrayList<>();
        get().posts().values().forEach(out::addAll);
        return out;
    }

    /** Days on which someone from the town was online: the clock Claim Posts fade by. */
    public long onlineDays(UUID town) {
        return get().onlineDays().getOrDefault(town, 0L);
    }

    /** The town's look: the timber look unless it chose a trait's. */
    public CityKit.Look look(UUID town) {
        return get().looks().getOrDefault(town, CityKit.Look.HEARTH);
    }

    /** Its colour and whether it is being redressed; nothing of its own for a town that never chose. */
    public Dress dress(UUID town) {
        return get().dress().getOrDefault(town, Dress.NONE);
    }

    /** The colour the town flies, or null for its look's own. */
    public String colour(UUID town) {
        String c = dress(town).colour();
        return c.isEmpty() ? null : c;
    }

    /** The blueprint a building is being rebuilt from, by the work order rebuilding it; empty for any other order. */
    public Optional<String> refitFrom(UUID order) {
        var buildings = get().buildings();
        if (buildings != refitsOf) {
            Map<UUID, String> found = new java.util.HashMap<>();
            buildings.values().forEach(l -> l.forEach(b -> { if (b.refitting()) found.put(b.order(), b.from()); }));
            refits = found;
            refitsOf = buildings;
        }
        return Optional.ofNullable(refits.get(order));
    }

    private Map<UUID, List<TownBuilding.Placed>> refitsOf = Map.of();
    private Map<UUID, String> refits = Map.of();

    /** How the town's citizens feel: neutral for a new town. */
    public MoodState mood(UUID town) {
        return get().moods().getOrDefault(town, MoodState.NEW);
    }

    /** What the town keeps for its sheet; what every town starts with for one that has none yet. */
    public TownSheet sheet(UUID town) {
        return get().sheets().getOrDefault(town, TownSheet.NEW);
    }

    // ---- changes -------------------------------------------------------------------------------------------

    public void put(Town t) {
        update(d -> d.withTowns(WorldCodecs.with(d.towns(), t.id(), t)));
    }

    public void remove(UUID id) {
        update(d -> d.withTowns(WorldCodecs.without(d.towns(), id)).withLedgers(WorldCodecs.without(d.ledgers(), id))
                .withBuildings(WorldCodecs.without(d.buildings(), id)).withPosts(WorldCodecs.without(d.posts(), id))
                .withOnlineDays(WorldCodecs.without(d.onlineDays(), id)).withLooks(WorldCodecs.without(d.looks(), id))
                .withMoods(WorldCodecs.without(d.moods(), id)).withDress(WorldCodecs.without(d.dress(), id))
                .withSheets(WorldCodecs.without(d.sheets(), id)));
    }

    public void addBuilding(UUID town, TownBuilding.Placed b) {
        update(d -> d.withBuildings(WorldCodecs.with(d.buildings(), town, WorldCodecs.plus(d.buildings().getOrDefault(town, List.of()), b))));
    }

    /** Replaces the building with the same work order. */
    public void putBuilding(UUID town, TownBuilding.Placed b) {
        editList(town, Towns::buildings, Towns::withBuildings, l -> l.stream().map(x -> x.order().equals(b.order()) ? b : x).toList());
    }

    /** Puts {@code b} where the building raised by {@code was} is listed, though its work order is another. */
    public void replaceBuilding(UUID town, UUID was, TownBuilding.Placed b) {
        editList(town, Towns::buildings, Towns::withBuildings, l -> l.stream().map(x -> x.order().equals(was) ? b : x).toList());
    }

    public void removeBuilding(UUID town, UUID order) {
        editList(town, Towns::buildings, Towns::withBuildings, l -> l.stream().filter(x -> !x.order().equals(order)).toList());
    }

    /** Adds or replaces (by id) a post. */
    public void putPost(UUID town, ClaimNodes.Post post) {
        update(d -> {
            List<ClaimNodes.Post> l = new ArrayList<>(d.posts().getOrDefault(town, List.of()));
            l.removeIf(p -> p.id().equals(post.id()));
            l.add(post);
            return d.withPosts(WorldCodecs.with(d.posts(), town, List.copyOf(l)));
        });
    }

    public void removePost(UUID town, UUID post) {
        editList(town, Towns::posts, Towns::withPosts, l -> l.stream().filter(p -> !p.id().equals(post)).toList());
    }

    public void tickOnlineDay(UUID town) {
        update(d -> d.withOnlineDays(WorldCodecs.with(d.onlineDays(), town, d.onlineDays().getOrDefault(town, 0L) + 1)));
    }

    public void setLook(UUID town, CityKit.Look look) {
        update(d -> d.withLooks(look == CityKit.Look.HEARTH ? WorldCodecs.without(d.looks(), town) : WorldCodecs.with(d.looks(), town, look)));
    }

    /** Sets the colour ("" or null for the look's own), the land's style it builds in ("" for none) and whether standing buildings follow the palette. */
    public void setDress(UUID town, String colour, String land, boolean redress) {
        Dress to = new Dress(colour == null ? "" : colour, redress, land);
        if (!to.equals(dress(town)))
            update(d -> d.withDress(to.equals(Dress.NONE) ? WorldCodecs.without(d.dress(), town) : WorldCodecs.with(d.dress(), town, to)));
    }

    public void putMood(UUID town, MoodState mood) {
        if (!mood.equals(get().moods().get(town))) update(d -> d.withMoods(WorldCodecs.with(d.moods(), town, mood)));
    }

    public void putSheet(UUID town, TownSheet sheet) {
        if (!sheet.equals(sheet(town))) update(d -> d.withSheets(WorldCodecs.with(d.sheets(), town, sheet)));
    }

    public void putLedger(UUID town, TownGoods.Ledger ledger) {
        update(d -> d.withLedgers(WorldCodecs.with(d.ledgers(), town, ledger)));
    }

    /** Changes one town's list; leaves the value alone (and the store clean) when nothing in it changed. */
    private <A> void editList(UUID town, java.util.function.Function<Towns, Map<UUID, List<A>>> read,
                              java.util.function.BiFunction<Towns, Map<UUID, List<A>>, Towns> write, UnaryOperator<List<A>> change) {
        update(d -> {
            List<A> old = read.apply(d).get(town);
            if (old == null) return d;
            List<A> next = change.apply(old);
            return next.equals(old) ? d : write.apply(d, WorldCodecs.with(read.apply(d), town, next));
        });
    }

    // ---- helpers -------------------------------------------------------------------------------------------

    private static <A> List<Pair<UUID, A>> pairs(Map<UUID, A> m) {
        List<Pair<UUID, A>> out = new ArrayList<>();
        m.forEach((k, v) -> out.add(Pair.of(k, v)));
        return out;
    }

    private static <A> List<Pair<UUID, A>> flatten(Map<UUID, List<A>> m) {
        List<Pair<UUID, A>> out = new ArrayList<>();
        m.forEach((k, l) -> l.forEach(v -> out.add(Pair.of(k, v))));
        return out;
    }

    private static <A> Map<UUID, List<A>> group(List<Pair<UUID, A>> pairs) {
        Map<UUID, List<A>> out = new LinkedHashMap<>();
        for (var p : pairs) out.computeIfAbsent(p.getFirst(), k -> new ArrayList<>()).add(p.getSecond());
        out.replaceAll((k, l) -> List.copyOf(l));
        return out;
    }

    /** One ledger as saved, for tests. */
    public static CompoundTag writeLedger(UUID town, TownGoods.Ledger l) {
        return (CompoundTag) LEDGER.encodeStart(NbtOps.INSTANCE, Pair.of(town, l)).getOrThrow();
    }

    public static TownGoods.Ledger readLedger(CompoundTag c) {
        return LEDGER.parse(NbtOps.INSTANCE, c).getOrThrow().getSecond();
    }
}

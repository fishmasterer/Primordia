package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

/**
 * Rival cities (world-level), each town's standing with each city, and each town's Atlas (the cities in its ring).
 * Version 1.
 */
public final class RivalCityData extends WorldStore<RivalCityData.Book> {
    public static final String NAME = "primordia_rival_cities";

    /** Changed only inside {@link #edit}. */
    public static final class Book {
        final Map<UUID, RivalCity> cities = new LinkedHashMap<>();
        final Map<String, CityStanding> standings = new LinkedHashMap<>();
        final Map<UUID, List<UUID>> atlas = new LinkedHashMap<>();
        /** Server day a want was first filled, keyed "city|item". */
        final Map<String, Long> wantFilled = new HashMap<>();
        /** The online day a town's mop-up countdown started, and the threshold fixed then. */
        final Map<UUID, long[]> mopUp = new HashMap<>();
        /** What of a city stands in the world: buildings placed (in its list's order) and the wall built (a {@code Wall} ordinal). */
        final Map<UUID, int[]> shown = new HashMap<>();
        /** Nodes a town's members surveyed with the Atlas, marked on its map. */
        final Map<UUID, List<Node>> nodes = new LinkedHashMap<>();
        /** Other towns a town's members have met, by town. */
        final Map<UUID, Set<UUID>> metTowns = new LinkedHashMap<>();
        /** Cities each town founded by Charter, kept off its Atlas; and how many Charters it has taken from its Hall. */
        final Map<UUID, List<UUID>> charters = new LinkedHashMap<>();
        final Map<UUID, Integer> chartersTaken = new HashMap<>();

        Book copy() {
            Book b = new Book();
            b.cities.putAll(cities);
            b.standings.putAll(standings);
            atlas.forEach((k, v) -> b.atlas.put(k, new ArrayList<>(v)));
            b.wantFilled.putAll(wantFilled);
            b.mopUp.putAll(mopUp);
            b.shown.putAll(shown);
            nodes.forEach((k, v) -> b.nodes.put(k, new ArrayList<>(v)));
            metTowns.forEach((k, v) -> b.metTowns.put(k, new LinkedHashSet<>(v)));
            charters.forEach((k, v) -> b.charters.put(k, new ArrayList<>(v)));
            b.chartersTaken.putAll(chartersTaken);
            return b;
        }
    }

    /** A surveyed node: where, and its ClaimNodes kind name. */
    public record Node(String dim, int x, int z, String kind) {}

    /** Nodes kept per town, newest last; the oldest drop off. */
    public static final int MAX_NODES = 64;

    private static final Codec<List<UUID>> IDS = WorldCodecs.list(WorldCodecs.UUID_TEXT);
    private static final Codec<Node> NODE = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(Codec.STRING, "Dim", "").forGetter(Node::dim),
            WorldCodecs.field(Codec.INT, "X", 0).forGetter(Node::x),
            WorldCodecs.field(Codec.INT, "Z", 0).forGetter(Node::z),
            WorldCodecs.field(Codec.STRING, "Kind", "").forGetter(Node::kind)
    ).apply(i, Node::new));
    /** Shown is {placed, wall} or {placed, wall, version}; anything shorter is dropped. */
    private static final Codec<int[]> SHOWN = Codec.INT_STREAM.comapFlatMap(st -> {
        int[] v = st.toArray();
        return v.length >= 2 ? com.mojang.serialization.DataResult.success(v) : com.mojang.serialization.DataResult.error(() -> "Too short");
    }, IntStream::of);

    /** The whole file; rival and standing records (past a codec builder's 16 fields) keep their field-by-field read and write. */
    private record Saved(List<RivalCity> cities, List<CityStanding> standings, Map<UUID, List<UUID>> atlas, Map<String, Long> wantFilled,
                         Map<UUID, long[]> mopUp, Map<UUID, int[]> shown, Map<UUID, List<Node>> nodes, Map<UUID, List<UUID>> metTowns,
                         Map<UUID, List<UUID>> charters, Map<UUID, Integer> chartersTaken, int version) {}

    static final Codec<Book> CODEC = RecordCodecBuilder.<Saved>create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.compound(RivalCityData::readCity, RivalCityData::write, "rival city")), "Cities", List.of()).forGetter(Saved::cities),
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.compound(RivalCityData::readStanding, RivalCityData::write, "city standing")), "Standings", List.of()).forGetter(Saved::standings),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, IDS), "Atlas", Map.of()).forGetter(Saved::atlas),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.LONG), "WantFilled", Map.of()).forGetter(Saved::wantFilled),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.LONG_STREAM.xmap(LongStream::toArray, LongStream::of)), "MopUp", Map.of()).forGetter(Saved::mopUp),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, SHOWN), "Shown", Map.of()).forGetter(Saved::shown),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, WorldCodecs.list(NODE)), "Nodes", Map.of()).forGetter(Saved::nodes),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, IDS), "MetTowns", Map.of()).forGetter(Saved::metTowns),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, IDS), "Charters", Map.of()).forGetter(Saved::charters),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "ChartersTaken", Map.of()).forGetter(Saved::chartersTaken),
            WorldCodecs.field(Codec.INT, "Version", 1).forGetter(Saved::version)
    ).apply(i, Saved::new)).xmap(sv -> {
        Book b = new Book();
        for (RivalCity c : sv.cities()) b.cities.put(c.id(), c);
        for (CityStanding st : sv.standings()) b.standings.put(key(st.city(), st.town()), st);
        sv.atlas().forEach((k, v) -> b.atlas.put(k, new ArrayList<>(v)));
        b.wantFilled.putAll(sv.wantFilled());
        b.mopUp.putAll(sv.mopUp());
        b.shown.putAll(sv.shown());
        sv.nodes().forEach((k, v) -> b.nodes.put(k, new ArrayList<>(v)));
        sv.metTowns().forEach((k, v) -> b.metTowns.put(k, new LinkedHashSet<>(v)));
        sv.charters().forEach((k, v) -> b.charters.put(k, new ArrayList<>(v)));
        b.chartersTaken.putAll(sv.chartersTaken());
        return b;
    }, b -> {
        Map<UUID, List<UUID>> met = new LinkedHashMap<>();
        b.metTowns.forEach((k, v) -> met.put(k, List.copyOf(v)));
        return new Saved(List.copyOf(b.cities.values()), List.copyOf(b.standings.values()), b.atlas, b.wantFilled, b.mopUp, b.shown,
                b.nodes, met, b.charters, b.chartersTaken, 1);
    });

    public static final Kind<Book, RivalCityData> KIND = WorldStore.kind(NAME, dev.primordia.neoforge.save.SaveFormats.RIVAL_CITIES, CODEC,
            Book::new, RivalCityData::new).copyOnWrite(Book::copy);
    public static final Factory<RivalCityData> FACTORY = KIND.factory();

    private RivalCityData(Book book) {
        super(KIND, book);
    }

    public static RivalCityData get(MinecraftServer server) {
        return KIND.get(server);
    }

    public List<UUID> charters(UUID town) {
        return List.copyOf(get().charters.getOrDefault(town, List.of()));
    }

    public boolean isCharter(UUID city) {
        for (List<UUID> l : get().charters.values()) if (l.contains(city)) return true;
        return false;
    }

    public void addCharter(UUID town, UUID city) {
        edit(b -> b.charters.computeIfAbsent(town, k -> new ArrayList<>()).add(city));
    }

    public int chartersTaken(UUID town) {
        return get().chartersTaken.getOrDefault(town, 0);
    }

    public void tookCharter(UUID town) {
        edit(b -> b.chartersTaken.merge(town, 1, Integer::sum));
    }

    /** The cities a town holds or may hold: its Atlas, then its Charter cities. */
    public List<UUID> citiesOf(UUID town) {
        List<UUID> out = new ArrayList<>(atlas(town));
        out.addAll(charters(town));
        return out;
    }

    static String key(UUID city, UUID town) {
        return city + "|" + town;
    }

    public List<RivalCity> all() {
        return List.copyOf(get().cities.values());
    }

    public Optional<RivalCity> get(UUID id) {
        return Optional.ofNullable(get().cities.get(id));
    }

    public void put(RivalCity c) {
        edit(b -> b.cities.put(c.id(), c));
    }

    /** The cities on a town's Atlas, in the order they joined it. */
    public List<UUID> atlas(UUID town) {
        return List.copyOf(get().atlas.getOrDefault(town, List.of()));
    }

    public void addToAtlas(UUID town, UUID city) {
        if (atlas(town).contains(city)) return;
        edit(b -> b.atlas.computeIfAbsent(town, k -> new ArrayList<>()).add(city));
    }

    public Map<UUID, List<UUID>> atlases() {
        Map<UUID, List<UUID>> out = new LinkedHashMap<>();
        get().atlas.forEach((k, v) -> out.put(k, List.copyOf(v)));
        return Map.copyOf(out);
    }

    public CityStanding standing(UUID city, UUID town, long today) {
        return get().standings.getOrDefault(key(city, town), CityStanding.fresh(city, town, today));
    }

    public Optional<CityStanding> existing(UUID city, UUID town) {
        return Optional.ofNullable(get().standings.get(key(city, town)));
    }

    public void put(CityStanding s) {
        edit(b -> b.standings.put(key(s.city(), s.town()), s));
    }

    /** Every town's standing with a city. */
    public List<CityStanding> standingsOf(UUID city) {
        List<CityStanding> out = new ArrayList<>();
        for (CityStanding s : get().standings.values()) if (s.city().equals(city)) out.add(s);
        return out;
    }

    public long wantFilled(UUID city, String item) {
        return get().wantFilled.getOrDefault(city + "|" + item, -1L);
    }

    public void markWant(UUID city, String item, long day) {
        edit(b -> b.wantFilled.put(city + "|" + item, day));
    }

    public Optional<long[]> mopUp(UUID town) {
        return Optional.ofNullable(get().mopUp.get(town)).map(long[]::clone);
    }

    public void setMopUp(UUID town, long[] startAndThreshold) {
        edit(b -> startAndThreshold == null ? b.mopUp.remove(town) : b.mopUp.put(town, startAndThreshold.clone()));
    }

    /** Buildings placed and the wall built for a city: {placed, wall ordinal}. */
    public int[] shown(UUID city) {
        int[] s = get().shown.getOrDefault(city, new int[]{0, 0, 0});
        return s.length >= 3 ? s.clone() : new int[]{s[0], s[1], 0};
    }

    public void setShown(UUID city, int placed, int wall) {
        setShown(city, placed, wall, shown(city)[2]);
    }

    /** As above, and the plan version the standing city was built to (RivalCityLayout.PLAN_VERSION). */
    public void setShown(UUID city, int placed, int wall, int version) {
        edit(b -> b.shown.put(city, new int[]{placed, wall, version}));
    }

    public List<Node> nodes(UUID town) {
        return List.copyOf(get().nodes.getOrDefault(town, List.of()));
    }

    /** Marks a node; one within 16 blocks of a marked one replaces it. */
    public void addNode(UUID town, Node n) {
        edit(b -> {
            List<Node> l = b.nodes.computeIfAbsent(town, k -> new ArrayList<>());
            l.removeIf(o -> o.dim().equals(n.dim()) && Math.abs(o.x() - n.x()) <= 16 && Math.abs(o.z() - n.z()) <= 16);
            l.add(n);
            while (l.size() > MAX_NODES) l.remove(0);
            return null;
        });
    }

    public Set<UUID> metTowns(UUID town) {
        return Set.copyOf(get().metTowns.getOrDefault(town, Set.of()));
    }

    /** Returns whether this is the first meeting. */
    public boolean meetTown(UUID town, UUID other) {
        return editIf(b -> b.metTowns.computeIfAbsent(town, k -> new LinkedHashSet<>()).add(other));
    }

    /** A city is gone (tests): its record, its standings, its place on every Atlas. */
    public void forgetCity(UUID city) {
        edit(b -> {
            b.cities.remove(city);
            b.standings.values().removeIf(s -> s.city().equals(city));
            b.atlas.values().forEach(l -> l.remove(city));
            b.charters.values().forEach(l -> l.remove(city));
            return b.shown.remove(city);
        });
    }

    /** A town is gone: its Atlas and standings go; the cities stay for others. */
    public void forgetTown(UUID town) {
        edit(b -> {
            b.atlas.remove(town);
            b.charters.remove(town);
            b.chartersTaken.remove(town);
            b.standings.values().removeIf(s -> s.town().equals(town));
            b.mopUp.remove(town);
            b.nodes.remove(town);
            b.metTowns.remove(town);
            b.metTowns.values().forEach(set -> set.remove(town));
            return null;
        });
    }

    static CompoundTag write(RivalCity c) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", c.id());
        t.putString("Name", c.name());
        t.putUUID("Species", c.species());
        t.putInt("Colour", c.colour());
        t.putString("Trait", c.trait().name());
        t.putString("Dim", c.dim());
        t.putIntArray("Pos", new int[]{c.x(), c.y(), c.z()});
        t.putInt("RingLevel", c.ringLevel());
        t.putInt("Level", c.level());
        t.putInt("Citizens", c.citizens());
        ListTag b = new ListTag();
        for (TownBuilding k : c.buildings()) b.add(StringTag.valueOf(k.id));
        t.put("Buildings", b);
        for (Resource r : Resource.values()) t.putLong("Stock" + r.name(), c.stock().amount(r));
        t.putInt("GuardBonus", c.guardBonus());
        t.putLong("GuardsDownUntil", c.guardsDownUntil());
        t.putInt("GuardsDown", c.guardsDown());
        t.putLong("LastDefeat", c.lastDefeatDay());
        ListTag w = new ListTag();
        for (String s : c.wants()) w.add(StringTag.valueOf(s));
        t.put("Wants", w);
        t.putString("Speciality", c.speciality());
        t.putLong("WantsDay", c.wantsDay());
        t.putLong("LastDay", c.lastDay());
        t.putBoolean("Met", c.met());
        return t;
    }

    static RivalCity readCity(CompoundTag t) {
        if (!t.hasUUID("Id") || !t.hasUUID("Species")) return null;
        int[] p = t.getIntArray("Pos");
        if (p.length != 3) return null;
        RivalTrait trait;
        try { trait = RivalTrait.valueOf(t.getString("Trait")); } catch (IllegalArgumentException e) { trait = RivalTrait.BUILDER; }
        List<TownBuilding> b = new ArrayList<>();
        for (Tag x : t.getList("Buildings", Tag.TAG_STRING)) TownBuilding.byId(x.getAsString()).ifPresent(b::add);
        Map<Resource, Long> s = new EnumMap<>(Resource.class);
        for (Resource r : Resource.values()) s.put(r, t.getLong("Stock" + r.name()));
        List<String> w = new ArrayList<>();
        for (Tag x : t.getList("Wants", Tag.TAG_STRING)) w.add(x.getAsString());
        return new RivalCity(t.getUUID("Id"), t.getString("Name"), t.getUUID("Species"), t.getInt("Colour"), trait, t.getString("Dim"),
                p[0], p[1], p[2], t.getInt("RingLevel"), t.getInt("Level"), t.getInt("Citizens"), b, Stockpile.of(s, Stockpile.DEFAULT_CAP),
                t.getInt("GuardBonus"), t.getLong("GuardsDownUntil"), t.getInt("GuardsDown"), t.getLong("LastDefeat"),
                w, t.getString("Speciality"), t.getLong("WantsDay"), t.getLong("LastDay"), t.getBoolean("Met"));
    }

    static CompoundTag write(CityStanding s) {
        CompoundTag t = new CompoundTag();
        t.putUUID("City", s.city());
        t.putUUID("Town", s.town());
        t.putBoolean("Met", s.met());
        t.putInt("Loyalty", s.loyalty());
        s.held().ifPresent(h -> {
            CompoundTag x = new CompoundTag();
            x.putString("Kind", h.kind().name());
            x.putLong("Since", h.since());
            x.putBoolean("Seat", h.seat());
            x.putBoolean("OwnWin", h.ownWin());
            t.put("Held", x);
        });
        t.putLong("LastGain", s.lastGainDay());
        t.putLong("LastVisit", s.lastVisitDay());
        t.putLong("LastDecay", s.lastDecayDay());
        t.putLong("NoVisitorsUntil", s.noVisitorsUntil());
        t.putBoolean("Attacked", s.attacked());
        t.putBoolean("Treaty", s.treaty());
        t.putLong("CutSince", s.cutSince());
        ListTag ev = new ListTag();
        for (CityStanding.Event e : s.events()) {
            CompoundTag x = new CompoundTag();
            x.putLong("Day", e.day());
            x.putInt("Amount", e.amount());
            x.putString("What", e.what());
            x.putBoolean("Relation", e.relation());
            ev.add(x);
        }
        t.put("Events", ev);
        CompoundTag pr = new CompoundTag();
        s.progress().forEach((route, m) -> {
            CompoundTag x = new CompoundTag();
            m.forEach(x::putInt);
            pr.put(route, x);
        });
        t.put("Progress", pr);
        return t;
    }

    static CityStanding readStanding(CompoundTag t) {
        if (!t.hasUUID("City") || !t.hasUUID("Town")) return null;
        Optional<CityStanding.Held> held = Optional.empty();
        if (t.contains("Held")) {
            CompoundTag x = t.getCompound("Held");
            try {
                held = Optional.of(new CityStanding.Held(HeldKind.valueOf(x.getString("Kind")), x.getLong("Since"), x.getBoolean("Seat"), x.getBoolean("OwnWin")));
            } catch (IllegalArgumentException ignored) {}
        }
        List<CityStanding.Event> ev = new ArrayList<>();
        for (Tag e : t.getList("Events", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) e;
            ev.add(new CityStanding.Event(x.getLong("Day"), x.getInt("Amount"), x.getString("What"), x.getBoolean("Relation")));
        }
        Map<String, Map<String, Integer>> pr = new HashMap<>();
        CompoundTag p = t.getCompound("Progress");
        for (String route : p.getAllKeys()) {
            Map<String, Integer> m = new HashMap<>();
            CompoundTag x = p.getCompound(route);
            for (String k : x.getAllKeys()) m.put(k, x.getInt(k));
            pr.put(route, m);
        }
        return new CityStanding(t.getUUID("City"), t.getUUID("Town"), t.getBoolean("Met"), t.getInt("Loyalty"), held,
                t.getLong("LastGain"), t.getLong("LastVisit"), t.getLong("LastDecay"), t.getLong("NoVisitorsUntil"),
                t.getBoolean("Attacked"), t.getBoolean("Treaty"), t.getLong("CutSince"), ev, pr);
    }
}

package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.CityRace;
import dev.primordia.core.civ.rival.CityRoster;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.civ.war.SquadNbt;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rival cities (world-level), each town's standing with each city, and each town's Atlas (the cities in its ring).
 * Version 1.
 */
public final class RivalCityData extends SavedData {
    public static final String NAME = "primordia_rival_cities";
    public static final Factory<RivalCityData> FACTORY = new Factory<>(RivalCityData::new, RivalCityData::load, null);

    private final Map<UUID, RivalCity> cities = new LinkedHashMap<>();
    private final Map<UUID, RivalCity> castles = new LinkedHashMap<>();
    /** castle id → the city whose lord holds it. */
    private final Map<UUID, UUID> lords = new HashMap<>();
    /** Each standing's bars are kept as the city's race has them ({@link #setRace}), so that they can be read off it. */
    private final Map<String, CityStanding> standings = new LinkedHashMap<>();
    /** How far anybody has come in winning each city. One nobody has begun with isn't here. */
    private final Map<UUID, CityRace> races = new LinkedHashMap<>();
    /** The towns that weren't furthest along when bars became the city's, with the cities it cost them something at: each is told once. */
    private final Map<UUID, List<UUID>> moved = new LinkedHashMap<>();
    private final Map<UUID, List<UUID>> atlas = new LinkedHashMap<>();
    /** Before cities had stock ({@link Markets}): crates more or fewer of a good than a city usually has, and the server day that was so ({@link CityPrices}). */
    private record Shelf(int over, long day) {}

    /** By city, then by item. A good a city has its usual share of isn't here. */
    private final Map<UUID, Map<String, Shelf>> shelves = new HashMap<>();
    /** The online day a town's mop-up countdown started, and the threshold fixed then. */
    private final Map<UUID, long[]> mopUp = new HashMap<>();
    /** What of a city stands in the world: buildings placed (in its list's order) and the wall built (a {@code Wall} ordinal). */
    private final Map<UUID, int[]> shown = new HashMap<>();
    /** The ground each place was laid on, from its middle. One laid before this was kept has the width all cities had then. */
    private final Map<UUID, dev.primordia.core.civ.rival.Extent> halves = new HashMap<>();
    @org.jetbrains.annotations.Nullable private dev.primordia.core.civ.rival.Rings rings;
    private final Map<UUID, BigCityWorld.Work> works = new HashMap<>();
    private final java.util.Set<UUID> settled = new java.util.HashSet<>();
    private final java.util.Set<UUID> conquest = new java.util.LinkedHashSet<>();
    /** Cities past each town's ring: on its Atlas, but not among those of its stage. */
    private final Map<UUID, java.util.Set<UUID>> far = new LinkedHashMap<>();
    private final java.util.Set<UUID> farCastles = new java.util.LinkedHashSet<>();
    /** Whether this world began with far cities. An older one gets none. */
    private boolean farOn;
    /** Nodes a town's members surveyed with the Atlas, marked on its map. */
    private final Map<UUID, List<Node>> nodes = new LinkedHashMap<>();
    /** Other towns a town's members have met, by town. */
    private final Map<UUID, java.util.Set<UUID>> metTowns = new LinkedHashMap<>();

    /** Cities each town founded by Charter, kept off its Atlas; and how many Charters it has taken from its Hall. */
    private final Map<UUID, List<UUID>> charters = new LinkedHashMap<>();
    private final Map<UUID, Integer> chartersTaken = new HashMap<>();

    public List<UUID> charters(UUID town) {
        return List.copyOf(charters.getOrDefault(town, List.of()));
    }

    public boolean isCharter(UUID city) {
        for (List<UUID> l : charters.values()) if (l.contains(city)) return true;
        return false;
    }

    public void addCharter(UUID town, UUID city) {
        charters.computeIfAbsent(town, k -> new ArrayList<>()).add(city);
        setDirty();
    }

    public int chartersTaken(UUID town) {
        return chartersTaken.getOrDefault(town, 0);
    }

    public void tookCharter(UUID town) {
        chartersTaken.merge(town, 1, Integer::sum);
        setDirty();
    }

    /** How many cities a town holds, its own not counted, nor its castles. */
    public int held(UUID town) {
        int n = 0;
        for (UUID id : citiesOf(town)) if (!castles.containsKey(id) && existing(id, town).map(CityStanding::holds).orElse(false)) n++;
        return n;
    }

    /** What a town holds or may hold: the cities of its Atlas, its Charter cities, and the castles it holds. */
    public List<UUID> citiesOf(UUID town) {
        List<UUID> out = new ArrayList<>(atlas(town));
        out.addAll(charters(town));
        for (UUID id : castles.keySet()) if (existing(id, town).map(CityStanding::holds).orElse(false)) out.add(id);
        return out;
    }

    /** A surveyed node: where, and its ClaimNodes kind name. */
    public record Node(String dim, int x, int z, String kind) {}

    /** Nodes kept per town, newest last; the oldest drop off. */
    public static final int MAX_NODES = 64;

    public static RivalCityData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    static String key(UUID city, UUID town) {
        return city + "|" + town;
    }

    /** Every city. Castles are apart ({@link #castles}): they are on no Atlas, trade with nobody and don't count toward the end of the stage. */
    public List<RivalCity> all() {
        return List.copyOf(cities.values());
    }

    public List<RivalCity> castles() {
        return List.copyOf(castles.values());
    }

    /** The city whose lord holds a castle; empty for a city, and for a castle whose lord has lost theirs. */
    public Optional<UUID> lord(UUID castle) {
        return Optional.ofNullable(lords.get(castle));
    }

    /** Gives a castle to a city's lord, or to nobody. */
    public void setLord(UUID castle, UUID city) {
        if (city == null ? lords.remove(castle) != null : !city.equals(lords.put(castle, city))) setDirty();
    }

    /** Whether a city or castle came with the conquest of the world ({@link Conquest}), and is no town's to win in its Civilization stage. */
    public boolean conquest(UUID place) {
        return conquest.contains(place);
    }

    /** Takes places off a town's Atlas: they went with the conquest it left. */
    void offAtlas(UUID town, java.util.Collection<UUID> places) {
        List<UUID> l = atlas.get(town);
        if (l != null && l.removeAll(java.util.Set.copyOf(places))) setDirty();
    }

    /** The cities of a town's Civilization stage: its Atlas without those of the conquest, and without the far ones. */
    public List<UUID> stageAtlas(UUID town) {
        List<UUID> all = atlas(town);
        java.util.Set<UUID> out = far(town);
        return conquest.isEmpty() && out.isEmpty() ? all : all.stream().filter(c -> !conquest.contains(c) && !out.contains(c)).toList();
    }

    /** The cities past a town's ring ({@link FarCities}). */
    public java.util.Set<UUID> far(UUID town) {
        return java.util.Collections.unmodifiableSet(far.getOrDefault(town, java.util.Set.of()));
    }

    /** Puts a city past a town's ring on its Atlas. */
    void addFar(UUID town, UUID city) {
        far.computeIfAbsent(town, k -> new java.util.LinkedHashSet<>()).add(city);
        addToAtlas(town, city);
        setDirty();
    }

    /** Whether a city is past some town's ring and in no town's: it fights by its lord and its side's wars alone. */
    public boolean outer(UUID city) {
        return pastARing(city) && atlas.keySet().stream().noneMatch(t -> atlas.get(t).contains(city) && !far(t).contains(city));
    }

    private boolean pastARing(UUID city) {
        for (java.util.Set<UUID> s : far.values()) if (s.contains(city)) return true;
        return false;
    }

    void markFarCastle(UUID castle) {
        if (farCastles.add(castle)) setDirty();
    }

    /** This world has none (RealmBench). */
    void forBenchNoFar() {
        farOn = false;
    }

    /** Whether towns of this world have far cities. */
    public boolean farOn() {
        return farOn;
    }

    /**
     * Whether a place is there for lords, wars and roads. The places of the conquest are from the day it opens, though each is only built when
     * somebody first comes near, and so are the far ones, as few ever go there; any other city once it is built.
     */
    public boolean onMap(RivalCity c) {
        return c.placed() || conquest.contains(c.id()) || pastARing(c.id()) || farCastles.contains(c.id());
    }

    /** Every place that came with it. Kept here beside the places themselves, so that the world knows of its conquest whatever becomes of the other file. */
    public java.util.Set<UUID> conquest() {
        return java.util.Collections.unmodifiableSet(conquest);
    }

    void markConquest(UUID place) {
        if (conquest.add(place)) setDirty();
    }

    /** Every city and castle: whatever stands behind a wall. */
    public List<RivalCity> places() {
        List<RivalCity> out = new ArrayList<>(cities.values());
        out.addAll(castles.values());
        return out;
    }

    public Optional<RivalCity> get(UUID id) {
        return Optional.ofNullable(cities.getOrDefault(id, castles.get(id)));
    }

    public void put(RivalCity c) {
        (c.castle() ? castles : cities).put(c.id(), c);
        setDirty();
    }

    /** The cities on a town's Atlas, in the order they joined it. */
    public List<UUID> atlas(UUID town) {
        return List.copyOf(atlas.getOrDefault(town, List.of()));
    }

    public void addToAtlas(UUID town, UUID city) {
        List<UUID> l = atlas.computeIfAbsent(town, k -> new ArrayList<>());
        if (!l.contains(city)) { l.add(city); setDirty(); }
    }

    public Map<UUID, List<UUID>> atlases() {
        return Map.copyOf(atlas);
    }

    public CityStanding standing(UUID city, UUID town, long today) {
        CityStanding s = standings.get(key(city, town));
        return s != null ? s : CityStanding.fresh(city, town, today).withBars(race(city).bars(town));
    }

    public Optional<CityStanding> existing(UUID city, UUID town) {
        return Optional.ofNullable(standings.get(key(city, town)));
    }

    /** Keeps a standing. Its bars are not taken from it: they are the city's, and only {@link #setRace} changes them. */
    public void put(CityStanding s) {
        standings.put(key(s.city(), s.town()), s.withBars(race(s.city()).bars(s.town())));
        setDirty();
    }

    public CityRace race(UUID city) {
        return races.getOrDefault(city, CityRace.NONE);
    }

    public void setRace(UUID city, CityRace race) {
        if (race.equals(race(city))) return;
        if (race.leads().isEmpty()) races.remove(city);
        else races.put(city, race);
        standings.replaceAll((k, s) -> s.city().equals(city) ? s.withBars(race.bars(s.town())) : s);
        setDirty();
    }

    /** Who is to be told of what the move to one race a city cost them, and forgets it. */
    Map<UUID, List<UUID>> takeMoved() {
        if (moved.isEmpty()) return Map.of();
        Map<UUID, List<UUID>> out = new LinkedHashMap<>(moved);
        moved.clear();
        setDirty();
        return out;
    }

    /** Every town's standing with a city. */
    public List<CityStanding> standingsOf(UUID city) {
        List<CityStanding> out = new ArrayList<>();
        for (CityStanding s : standings.values()) if (s.city().equals(city)) out.add(s);
        return out;
    }

    /** Whether any town has come so far with any city: what is kept of one player goes by the player's id in its key, whichever town they were of. */
    public boolean progressed(String route, String key) { return standings.values().stream().anyMatch(s -> s.progress(route, key) > 0); }

    /** Crates more of a good than the city usually has today, or fewer below 0. */
    public int over(RivalCity c, String item, long today) {
        Shelf s = shelves.getOrDefault(c.id(), Map.of()).get(item);
        return s == null ? 0 : CityPrices.after(s.over(), today - s.day(), item.equals(c.speciality()));
    }

    /** Every good away from its usual share, from before cities had stock ({@link Markets}). Nothing adds to them any more, and they run out by themselves. */
    Map<String, Integer> legacyShelves(RivalCity c, long today) {
        Map<String, Integer> out = new HashMap<>();
        for (String item : shelves.getOrDefault(c.id(), Map.of()).keySet()) out.put(item, over(c, item, today));
        return out;
    }

    /** Sets a good as an older version left it (tests). */
    public void forTestsLegacyShelf(UUID city, String item, int over, long day) {
        shelves.computeIfAbsent(city, k -> new HashMap<>()).put(item, new Shelf(over, day));
        setDirty();
    }

    /** Forgets the goods a city has evened out by today. */
    public void evenOut(RivalCity c, long today) {
        Map<String, Shelf> of = shelves.get(c.id());
        if (of == null) return;
        if (of.keySet().removeIf(item -> over(c, item, today) == 0)) setDirty();
        if (of.isEmpty()) shelves.remove(c.id());
    }

    public Optional<long[]> mopUp(UUID town) {
        return Optional.ofNullable(mopUp.get(town));
    }

    public void setMopUp(UUID town, long[] startAndThreshold) {
        if (startAndThreshold == null) mopUp.remove(town); else mopUp.put(town, startAndThreshold);
        setDirty();
    }

    /** Buildings placed and the wall built for a city: {placed, wall ordinal}. */
    public int[] shown(UUID city) {
        int[] s = shown.getOrDefault(city, new int[]{0, 0, 0});
        return s.length >= 3 ? s.clone() : new int[]{s[0], s[1], 0};
    }

    public void setShown(UUID city, int placed, int wall) {
        setShown(city, placed, wall, shown(city)[2]);
    }

    /** As above, and the plan version the standing city was built to (RivalCityLayout.PLAN_VERSION). */
    public void setShown(UUID city, int placed, int wall, int version) {
        shown.put(city, new int[]{placed, wall, version});
        setDirty();
    }

    /** Whether a city without a plan has been asked for one: it is never asked again. */
    boolean settled(UUID city) {
        return settled.contains(city);
    }

    void settle(UUID city) {
        if (settled.add(city)) setDirty();
    }

    /** How far a city on a plan is with growing. */
    public BigCityWorld.Work work(UUID city) {
        return works.getOrDefault(city, BigCityWorld.Work.NONE);
    }

    void setWork(UUID city, BigCityWorld.Work w) {
        if (w.equals(BigCityWorld.Work.NONE)) works.remove(city);
        else works.put(city, w);
        setDirty();
    }

    /** How wide this world's rings are. */
    public dev.primordia.core.civ.rival.Rings rings() {
        return rings == null ? dev.primordia.core.civ.rival.Rings.USUAL : rings;
    }

    /** Settles how wide this world's rings are, and that it has far cities, as its first city is about to be placed; a world that has any, or has settled it, keeps what it has. */
    void settleRings(boolean wide) {
        if (!cities.isEmpty()) return;
        if (!farOn) {
            farOn = true;
            setDirty();
        }
        if (rings != null || !wide) return;
        rings = dev.primordia.core.civ.rival.Rings.WIDE;
        setDirty();
    }

    /** What is read back once this is saved (tests). */
    public static RivalCityData forTestsAgain(RivalCityData d, HolderLookup.Provider registries) {
        return load(d.save(new CompoundTag(), registries), registries);
    }

    /** Sets the rings, whatever stands; null for none settled (tests). */
    public void forTestsRings(@org.jetbrains.annotations.Nullable dev.primordia.core.civ.rival.Rings r) {
        rings = r;
        setDirty();
    }

    /** The ground a place holds: what it was laid on, or what it will be laid on at its size. */
    public dev.primordia.core.civ.rival.Extent extent(RivalCity c) {
        if (c.ground().planned()) {
            var b = c.ground().bounds(dev.primordia.core.civ.CitySize.CITY);
            return new dev.primordia.core.civ.rival.Extent(Math.max(-b.x0(), b.x1()), Math.max(-b.z0(), b.z1()));
        }
        var laid = halves.get(c.id());
        return laid != null ? laid : dev.primordia.core.civ.rival.RivalCityLayout.extent(c.size());
    }

    /** As far as any of it lies from its middle, along an axis. */
    public int half(RivalCity c) {
        return extent(c).most();
    }

    void setExtent(UUID city, dev.primordia.core.civ.rival.Extent e) {
        halves.put(city, e);
        setDirty();
    }

    public List<Node> nodes(UUID town) {
        return List.copyOf(nodes.getOrDefault(town, List.of()));
    }

    /** Marks a node; one within 16 blocks of a marked one replaces it. */
    public void addNode(UUID town, Node n) {
        List<Node> l = nodes.computeIfAbsent(town, k -> new ArrayList<>());
        l.removeIf(o -> o.dim().equals(n.dim()) && Math.abs(o.x() - n.x()) <= 16 && Math.abs(o.z() - n.z()) <= 16);
        l.add(n);
        while (l.size() > MAX_NODES) l.remove(0);
        setDirty();
    }

    public java.util.Set<UUID> metTowns(UUID town) {
        return java.util.Set.copyOf(metTowns.getOrDefault(town, java.util.Set.of()));
    }

    /** Returns whether this is the first meeting. */
    public boolean meetTown(UUID town, UUID other) {
        boolean first = metTowns.computeIfAbsent(town, k -> new java.util.LinkedHashSet<>()).add(other);
        if (first) setDirty();
        return first;
    }

    /** A city is gone (tests): its record, its standings, its place on every Atlas. */
    public void forgetCity(UUID city) {
        cities.remove(city);
        settled.remove(city);
        conquest.remove(city);
        works.remove(city);
        castles.remove(city);
        farCastles.remove(city);
        lords.remove(city);
        lords.values().removeIf(city::equals);
        standings.values().removeIf(s -> s.city().equals(city));
        races.remove(city);
        atlas.values().forEach(l -> l.remove(city));
        far.values().forEach(l -> l.remove(city));
        charters.values().forEach(l -> l.remove(city));
        shown.remove(city);
        halves.remove(city);
        shelves.remove(city);
        setDirty();
    }

    /** A town is gone: its Atlas and standings go; the cities stay for others. */
    public void forgetTown(UUID town) {
        atlas.remove(town);
        far.remove(town);
        charters.remove(town);
        chartersTaken.remove(town);
        standings.values().removeIf(s -> s.town().equals(town));
        races.replaceAll((city, r) -> r.without(town));
        races.values().removeIf(r -> r.leads().isEmpty());
        moved.remove(town);
        mopUp.remove(town);
        nodes.remove(town);
        metTowns.remove(town);
        metTowns.values().forEach(set -> set.remove(town));
        setDirty();
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag cs = new ListTag();
        for (RivalCity c : cities.values()) cs.add(write(c));
        tag.put("Cities", cs);
        ListTag forts = new ListTag();
        for (RivalCity c : castles.values()) forts.add(write(c));
        tag.put("Castles", forts);
        CompoundTag of = new CompoundTag();
        lords.forEach((castle, lord) -> of.putUUID(castle.toString(), lord));
        tag.put("Lords", of);
        ListTag ss = new ListTag();
        for (CityStanding s : standings.values()) ss.add(write(s));
        tag.put("Standings", ss);
        ListTag rs = new ListTag();
        races.forEach((city, r) -> {
            CompoundTag t = new CompoundTag();
            t.putUUID("City", city);
            r.leads().forEach((b, l) -> {
                CompoundTag x = new CompoundTag();
                x.putUUID("Who", l.who());
                x.putInt("At", l.at());
                t.put(b.name(), x);
            });
            rs.add(t);
        });
        tag.put("Races", rs);
        CompoundTag mv = new CompoundTag();
        moved.forEach((town, list) -> {
            ListTag l = new ListTag();
            for (UUID id : list) l.add(StringTag.valueOf(id.toString()));
            mv.put(town.toString(), l);
        });
        tag.put("RacesMoved", mv);
        CompoundTag at = new CompoundTag();
        atlas.forEach((town, list) -> {
            ListTag l = new ListTag();
            for (UUID id : list) l.add(StringTag.valueOf(id.toString()));
            at.put(town.toString(), l);
        });
        tag.put("Atlas", at);
        CompoundTag sv = new CompoundTag();
        shelves.forEach((city, goods) -> {
            CompoundTag x = new CompoundTag();
            goods.forEach((item, s) -> x.putLongArray(item, new long[]{s.over(), s.day()}));
            sv.put(city.toString(), x);
        });
        tag.put("Shelves", sv);
        CompoundTag mu = new CompoundTag();
        mopUp.forEach((town, v) -> mu.putLongArray(town.toString(), v));
        tag.put("MopUp", mu);
        CompoundTag sh = new CompoundTag();
        shown.forEach((city, v) -> sh.putIntArray(city.toString(), v));
        tag.put("Shown", sh);
        CompoundTag hv = new CompoundTag();
        halves.forEach((city, v) -> hv.putIntArray(city.toString(), new int[]{v.x(), v.z()}));
        tag.put("Halves", hv);
        CompoundTag nd = new CompoundTag();
        nodes.forEach((town, list) -> {
            ListTag l = new ListTag();
            for (Node n : list) {
                CompoundTag t = new CompoundTag();
                t.putString("Dim", n.dim());
                t.putInt("X", n.x());
                t.putInt("Z", n.z());
                t.putString("Kind", n.kind());
                l.add(t);
            }
            nd.put(town.toString(), l);
        });
        tag.put("Nodes", nd);
        CompoundTag mt = new CompoundTag();
        metTowns.forEach((town, set) -> {
            ListTag l = new ListTag();
            for (UUID id : set) l.add(StringTag.valueOf(id.toString()));
            mt.put(town.toString(), l);
        });
        tag.put("MetTowns", mt);
        CompoundTag ch = new CompoundTag();
        charters.forEach((town, list) -> {
            ListTag l = new ListTag();
            for (UUID id : list) l.add(StringTag.valueOf(id.toString()));
            ch.put(town.toString(), l);
        });
        tag.put("Charters", ch);
        CompoundTag ct = new CompoundTag();
        chartersTaken.forEach((town, n) -> ct.putInt(town.toString(), n));
        tag.put("ChartersTaken", ct);
        ListTag asked = new ListTag();
        for (UUID id : settled) asked.add(StringTag.valueOf(id.toString()));
        tag.put("Settled", asked);
        ListTag big = new ListTag();
        for (UUID id : conquest) big.add(StringTag.valueOf(id.toString()));
        tag.put("Conquest", big);
        CompoundTag fr = new CompoundTag();
        far.forEach((town, list) -> {
            ListTag l = new ListTag();
            for (UUID id : list) l.add(StringTag.valueOf(id.toString()));
            fr.put(town.toString(), l);
        });
        tag.put("Far", fr);
        ListTag fc = new ListTag();
        for (UUID id : farCastles) fc.add(StringTag.valueOf(id.toString()));
        tag.put("FarCastles", fc);
        tag.putBoolean("FarOn", farOn);
        CompoundTag wk = new CompoundTag();
        works.forEach((city, w) -> {
            CompoundTag t = new CompoundTag();
            w.to().ifPresent(size -> t.putString("To", size.name()));
            w.from().ifPresent(p -> t.putString("From", p));
            t.putInt("Part", w.part());
            t.putLong("Due", w.due());
            t.putBoolean("Read", w.read());
            t.putLongArray("Kept", w.kept().stream().mapToLong(Long::longValue).toArray());
            wk.put(city.toString(), t);
        });
        tag.put("Works", wk);
        if (rings != null) tag.putString("Rings", rings.name()); // without it, the usual ones
        tag.putInt("Version", 1);
        tag.putInt(GARRISONS, 2);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.RIVAL_CITIES);
    }

    /** In a file whose cities have garrisons of today's size. */
    public static final String GARRISONS = "GarrisonSize";

    static RivalCityData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.RIVAL_CITIES);
        RivalCityData d = new RivalCityData();
        for (Tag t : tag.getList("Cities", Tag.TAG_COMPOUND)) {
            RivalCity c = readCity((CompoundTag) t);
            if (c != null) d.cities.put(c.id(), c);
        }
        for (Tag t : tag.getList("Castles", Tag.TAG_COMPOUND)) {
            RivalCity c = readCity((CompoundTag) t);
            if (c != null) d.castles.put(c.id(), c.asCastle());
        }
        CompoundTag of = tag.getCompound("Lords");
        for (String k : of.getAllKeys()) d.lords.put(UUID.fromString(k), of.getUUID(k));
        for (Tag t : tag.getList("Standings", Tag.TAG_COMPOUND)) {
            CityStanding s = readStanding((CompoundTag) t);
            if (s != null) d.standings.put(key(s.city(), s.town()), s);
        }
        for (Tag t : tag.getList("Races", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) t;
            if (!x.hasUUID("City")) continue;
            CityRace r = CityRace.NONE;
            for (Bar b : Bar.values()) if (x.getCompound(b.name()).hasUUID("Who")) r = r.set(b, x.getCompound(b.name()).getUUID("Who"), x.getCompound(b.name()).getInt("At"));
            if (!r.leads().isEmpty()) d.races.put(x.getUUID("City"), r);
        }
        d.standings.replaceAll((k, s) -> s.withBars(d.race(s.city()).bars(s.town())));
        CompoundTag mv = tag.getCompound("RacesMoved");
        for (String k : mv.getAllKeys()) d.moved.put(UUID.fromString(k), mv.getList(k, Tag.TAG_STRING).stream().map(t -> UUID.fromString(t.getAsString())).toList());
        // Garrisons grew from about ten to hundreds. A city a town holds keeps what the town pays for.
        if (!tag.contains(GARRISONS)) {
            java.util.Set<UUID> held = new java.util.HashSet<>();
            for (CityStanding x : d.standings.values()) if (x.held().isPresent()) held.add(x.city());
            d.cities.replaceAll((id, c) -> held.contains(id) ? c : c.regarrisoned());
        }
        CompoundTag at = tag.getCompound("Atlas");
        for (String k : at.getAllKeys()) {
            List<UUID> l = new ArrayList<>();
            for (Tag t : at.getList(k, Tag.TAG_STRING)) l.add(UUID.fromString(t.getAsString()));
            d.atlas.put(UUID.fromString(k), l);
        }
        CompoundTag sv = tag.getCompound("Shelves");
        for (String k : sv.getAllKeys()) {
            Map<String, Shelf> goods = new HashMap<>();
            for (String item : sv.getCompound(k).getAllKeys()) {
                long[] v = sv.getCompound(k).getLongArray(item);
                if (v.length == 2) goods.put(item, new Shelf((int) v[0], v[1]));
            }
            d.shelves.put(UUID.fromString(k), goods);
        }
        CompoundTag ch = tag.getCompound("Charters");
        for (String k : ch.getAllKeys()) {
            List<UUID> l = new ArrayList<>();
            for (Tag t : ch.getList(k, Tag.TAG_STRING)) l.add(UUID.fromString(t.getAsString()));
            d.charters.put(UUID.fromString(k), l);
        }
        CompoundTag ct = tag.getCompound("ChartersTaken");
        for (String k : ct.getAllKeys()) d.chartersTaken.put(UUID.fromString(k), ct.getInt(k));
        CompoundTag mu = tag.getCompound("MopUp");
        for (String k : mu.getAllKeys()) d.mopUp.put(UUID.fromString(k), mu.getLongArray(k));
        CompoundTag nd = tag.getCompound("Nodes");
        for (String k : nd.getAllKeys()) {
            List<Node> l = new ArrayList<>();
            for (Tag x : nd.getList(k, Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                l.add(new Node(t.getString("Dim"), t.getInt("X"), t.getInt("Z"), t.getString("Kind")));
            }
            d.nodes.put(UUID.fromString(k), l);
        }
        CompoundTag mt = tag.getCompound("MetTowns");
        for (String k : mt.getAllKeys()) {
            java.util.Set<UUID> set = new java.util.LinkedHashSet<>();
            for (Tag x : mt.getList(k, Tag.TAG_STRING)) set.add(UUID.fromString(x.getAsString()));
            d.metTowns.put(UUID.fromString(k), set);
        }
        for (Tag t : tag.getList("Settled", Tag.TAG_STRING)) d.settled.add(UUID.fromString(t.getAsString()));
        for (Tag t : tag.getList("Conquest", Tag.TAG_STRING)) d.conquest.add(UUID.fromString(t.getAsString()));
        for (Tag t : tag.getList("FarCastles", Tag.TAG_STRING)) d.farCastles.add(UUID.fromString(t.getAsString()));
        d.farOn = tag.getBoolean("FarOn");
        CompoundTag fr = tag.getCompound("Far");
        for (String k : fr.getAllKeys()) {
            java.util.Set<UUID> set = new java.util.LinkedHashSet<>();
            for (Tag x : fr.getList(k, Tag.TAG_STRING)) set.add(UUID.fromString(x.getAsString()));
            d.far.put(UUID.fromString(k), set);
        }
        CompoundTag wk = tag.getCompound("Works");
        for (String k : wk.getAllKeys()) {
            CompoundTag t = wk.getCompound(k);
            java.util.Set<Long> kept = new java.util.HashSet<>();
            for (long chunk : t.getLongArray("Kept")) kept.add(chunk);
            d.works.put(UUID.fromString(k), new BigCityWorld.Work(t.contains("To") ? Optional.of(dev.primordia.core.civ.CitySize.valueOf(t.getString("To"))) : Optional.empty(),
                    t.getInt("Part"), t.getLong("Due"), t.getBoolean("Read"), java.util.Set.copyOf(kept), t.contains("From") ? Optional.of(t.getString("From")) : Optional.empty()));
        }
        if (tag.contains("Rings")) d.rings = dev.primordia.core.civ.rival.Rings.valueOf(tag.getString("Rings"));
        CompoundTag hv = tag.getCompound("Halves");
        for (String k : hv.getAllKeys()) if (hv.getIntArray(k).length == 2) d.halves.put(UUID.fromString(k), new dev.primordia.core.civ.rival.Extent(hv.getIntArray(k)[0], hv.getIntArray(k)[1]));
        for (RivalCity c : d.cities.values()) if (c.placed()) d.halves.putIfAbsent(c.id(), dev.primordia.core.civ.rival.Extent.square(dev.primordia.core.civ.rival.RivalCityLayout.USUAL_HALF));
        CompoundTag sh = tag.getCompound("Shown");
        for (String k : sh.getAllKeys()) if (sh.getIntArray(k).length >= 2) d.shown.put(UUID.fromString(k), sh.getIntArray(k));
        return d;
    }

    public static CompoundTag write(RivalCity c) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", c.id());
        t.putString("Name", c.name());
        t.putUUID("Species", c.species());
        t.putInt("Colour", c.colour());
        t.putString("Trait", c.trait().name());
        if (c.founded() != c.trait()) t.putString("Founded", c.founded().name()); // only a city whose ways were changed
        if (c.dwelling() != dev.primordia.core.dwell.Dwelling.LAND) t.putString("Dwelling", c.dwelling().id());
        if (c.ground().planned()) { // the square city is what a city without this is
            CompoundTag g = new CompoundTag();
            g.putString("Shape", c.ground().shape().get().name());
            g.putInt("Turn", c.ground().turn());
            g.putString("Open", c.ground().open().name());
            t.put("Ground", g);
        }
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
        t.putLong("LastDefeat", c.lastDefeatDay());
        ListTag w = new ListTag();
        for (String s : c.wants()) w.add(StringTag.valueOf(s));
        t.put("Wants", w);
        t.putString("Speciality", c.speciality());
        t.putLong("WantsDay", c.wantsDay());
        t.putLong("LastDay", c.lastDay());
        t.putBoolean("Met", c.met());
        t.put("Garrison", SquadNbt.writeAll(c.roster().garrison()));
        ListTag voices = new ListTag();
        for (Voice v : c.roster().voices()) {
            CompoundTag x = new CompoundTag();
            x.putString("Role", v.role().id());
            ListTag tempers = new ListTag();
            for (Voice.Temper k : v.tempers()) tempers.add(StringTag.valueOf(k.id()));
            x.put("Tempers", tempers);
            x.putInt("OfChief", v.ofChief());
            voices.add(x);
        }
        t.put("Voices", voices);
        c.roster().army().ifPresent(a -> {
            CompoundTag x = new CompoundTag();
            x.putUUID("Id", a.id());
            x.putUUID("Town", a.town());
            ListTag squads = new ListTag();
            for (UUID s : a.squads()) squads.add(net.minecraft.nbt.NbtUtils.createUUID(s));
            x.put("Squads", squads);
            x.putBoolean("Home", a.home());
            x.putDouble("X", a.x());
            x.putDouble("Z", a.z());
            t.put("Army", x);
        });
        return t;
    }

    /** The voices saved with a city; one of a role this version doesn't know is left out. */
    private static List<Voice> readVoices(CompoundTag t) {
        List<Voice> out = new ArrayList<>();
        for (Tag e : t.getList("Voices", Tag.TAG_COMPOUND)) {
            CompoundTag x = (CompoundTag) e;
            List<Voice.Temper> tempers = new ArrayList<>();
            for (Tag k : x.getList("Tempers", Tag.TAG_STRING)) Voice.Temper.byId(k.getAsString()).ifPresent(tempers::add);
            Voice.Role.byId(x.getString("Role")).ifPresent(r -> out.add(new Voice(r, tempers, x.getInt("OfChief"))));
        }
        return out;
    }

    /** The army saved with a city; one that can't be read is none, and its squads are at home. */
    private static Optional<dev.primordia.core.civ.rival.CityArmy> readArmy(CompoundTag t) {
        CompoundTag x = t.getCompound("Army");
        if (!x.hasUUID("Id") || !x.hasUUID("Town")) return Optional.empty();
        List<UUID> squads = new ArrayList<>();
        for (Tag s : x.getList("Squads", Tag.TAG_INT_ARRAY)) if (((net.minecraft.nbt.IntArrayTag) s).size() == 4) squads.add(net.minecraft.nbt.NbtUtils.loadUUID(s));
        return squads.isEmpty() ? Optional.empty()
                : Optional.of(new dev.primordia.core.civ.rival.CityArmy(x.getUUID("Id"), x.getUUID("Town"), squads, x.getBoolean("Home"), x.getDouble("X"), x.getDouble("Z")));
    }

    private static CityGround readGround(CompoundTag t) {
        if (!t.contains("Ground")) return CityGround.SQUARE;
        CompoundTag g = t.getCompound("Ground");
        try {
            return new CityGround(Optional.of(dev.primordia.core.civ.CityShape.valueOf(g.getString("Shape"))), g.getInt("Turn"), CityGround.Open.valueOf(g.getString("Open")));
        } catch (IllegalArgumentException e) {
            return CityGround.SQUARE;
        }
    }

    public static RivalCity readCity(CompoundTag t) {
        if (!t.hasUUID("Id") || !t.hasUUID("Species")) return null;
        int[] p = t.getIntArray("Pos");
        if (p.length != 3) return null;
        RivalTrait trait;
        try { trait = RivalTrait.valueOf(t.getString("Trait")); } catch (IllegalArgumentException e) { trait = RivalTrait.BUILDER; }
        RivalTrait founded = trait;
        if (t.contains("Founded")) try { founded = RivalTrait.valueOf(t.getString("Founded")); } catch (IllegalArgumentException e) { founded = trait; }
        List<TownBuilding> b = new ArrayList<>();
        for (Tag x : t.getList("Buildings", Tag.TAG_STRING)) TownBuilding.byId(x.getAsString()).ifPresent(b::add);
        Map<Resource, Long> s = new EnumMap<>(Resource.class);
        for (Resource r : Resource.values()) s.put(r, t.getLong("Stock" + r.name()));
        List<String> w = new ArrayList<>();
        for (Tag x : t.getList("Wants", Tag.TAG_STRING)) w.add(x.getAsString());
        RivalCity c = new RivalCity(t.getUUID("Id"), t.getString("Name"), t.getUUID("Species"), t.getInt("Colour"), trait, t.getString("Dim"),
                p[0], p[1], p[2], t.getInt("RingLevel"), t.getInt("Level"), t.getInt("Citizens"), b, Stockpile.of(s, Stockpile.DEFAULT_CAP),
                t.getInt("GuardBonus"), t.getLong("LastDefeat"),
                w, t.getString("Speciality"), t.getLong("WantsDay"), t.getLong("LastDay"), t.getBoolean("Met"), founded, null,
                dev.primordia.core.dwell.Dwelling.byId(t.getString("Dwelling")), false, readGround(t));
        // A city saved before it had a garrison or voices keeps those it is given above, the same each time. Its guards who were
        // down are the only ones such a file tells of; since v3 a squad keeps its own.
        if (!t.contains("Garrison")) c = c.withHurt(t.getInt("GuardsDown"), t.getLong("GuardsDownUntil"), Long.MIN_VALUE);
        return c.withRoster(new CityRoster(t.contains("Garrison") ? SquadNbt.readAll(t, "Garrison") : c.roster().garrison(),
                Voice.complete(readVoices(t), c.id().getMostSignificantBits()), readArmy(t)));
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
        return new CityStanding(t.getUUID("City"), t.getUUID("Town"), t.getBoolean("Met"), t.getInt("Loyalty"),
                dev.primordia.core.civ.rival.Bars.NONE, held,
                t.getLong("LastGain"), t.getLong("LastVisit"), t.getLong("LastDecay"), t.getLong("NoVisitorsUntil"),
                t.getBoolean("Attacked"), t.getBoolean("Treaty"), t.getLong("CutSince"), ev, pr);
    }
}

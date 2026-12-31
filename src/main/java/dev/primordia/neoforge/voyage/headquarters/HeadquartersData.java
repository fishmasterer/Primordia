package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.voyage.headquarters.CommissionRules;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * World data {@code primordia_headquarters}: where each empire's headquarters stands: its station from the first time anyone came
 * to its home star, its capital city from the first time anyone came near it. Kept so that it never moves, whatever is
 * built round it later or changes in how its place is chosen. An old world has none, and gets each on that first visit.
 */
public final class HeadquartersData extends SavedData {
    public static final String NAME = "primordia_headquarters";
    public static final Factory<HeadquartersData> FACTORY = new Factory<>(HeadquartersData::new, HeadquartersData::load, null);

    /** By the address of the star it is at, so that one stays held and whole whatever a data pack does to its empire. */
    private final Map<Integer, Stations.Station> stations = new TreeMap<>();
    /** By the planet it is on. */
    private final Map<String, Capital> capitals = new TreeMap<>();

    /** By town and empire: the day the empire's leader received the town. */
    private final Map<String, Long> received = new TreeMap<>();
    /** By town and empire: the commissions done, and the bars they filled. */
    private final Map<String, int[]> bars = new TreeMap<>();
    /** By town and empire: the commission done that its leader has yet to pay. */
    private final Map<String, String> owed = new TreeMap<>();
    /** By town and empire: the day the town last had something of the place only that headquarters has. */
    private final Map<String, Long> used = new TreeMap<>();
    /** By town and empire: the day lots were last sold at its Exchange, and how many of that day count. */
    private final Map<String, int[]> lots = new TreeMap<>();
    /** By town and empire: what they have signed. */
    private final Map<String, String> bonds = new TreeMap<>();
    /** By player and empire: the day a hired ship goes home. */
    private final Map<String, Long> hired = new TreeMap<>();
    /** Shipmates a Stage has taught, as their id and the job. */
    private final java.util.Set<String> trained = new java.util.TreeSet<>();
    /** The empires whose station found no free place when somebody last came. */
    private final java.util.Set<String> none = new java.util.TreeSet<>();
    /** The day this world got headquarters; -1 until it is known. */
    private long since = -1;

    public static HeadquartersData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    Optional<Stations.Station> station(int star) {
        return Optional.ofNullable(stations.get(star));
    }

    void put(int star, Stations.Station s) {
        stations.put(star, s);
        none.remove(s.empire());
        setDirty();
    }

    void forget(int star) {
        if (stations.remove(star) != null) setDirty();
    }

    public Optional<Capital> capital(String planet) {
        return Optional.ofNullable(capitals.get(planet));
    }

    public void put(String planet, Capital c) {
        capitals.put(planet, c);
        setDirty();
    }

    public void forget(String planet) {
        if (capitals.remove(planet) != null) setDirty();
    }

    Optional<Long> received(UUID town, String empire) {
        return Optional.ofNullable(received.get(town + "|" + empire));
    }

    void receive(UUID town, String empire, long day) {
        received.put(town + "|" + empire, day);
        setDirty();
    }

    /** How many commissions a town has been paid for by an empire. */
    public int commissions(UUID town, String empire) {
        return bars.getOrDefault(town + "|" + empire, NONE)[0];
    }

    /** How full a bar of an empire's home is for a town, of a hundred. */
    public int bar(UUID town, String empire, CommissionRules.Bar bar) {
        return bars.getOrDefault(town + "|" + empire, NONE)[1 + bar.ordinal()];
    }

    private static final int[] NONE = new int[1 + CommissionRules.Bar.values().length];

    public Optional<String> owed(UUID town, String empire) {
        return Optional.ofNullable(owed.get(town + "|" + empire));
    }

    /** Everything owed: by town and empire, as "town|empire". */
    public java.util.Set<String> owed() {
        return java.util.Set.copyOf(owed.keySet());
    }

    public void owe(UUID town, String empire, String commission) {
        owed.put(town + "|" + empire, commission);
        setDirty();
    }

    /** What was owed is paid, and counts for a bar. */
    public void paid(UUID town, String empire, @javax.annotation.Nullable CommissionRules.Bar bar) {
        if (owed.remove(town + "|" + empire) == null) return;
        int[] had = bars.computeIfAbsent(town + "|" + empire, k -> NONE.clone());
        had[0]++;
        if (bar != null) had[1 + bar.ordinal()] = Math.min(100, had[1 + bar.ordinal()] + CommissionRules.WORTH);
        setDirty();
    }

    /** A bar of an empire's home fills for a town by something other than a commission. */
    public void fill(UUID town, String empire, CommissionRules.Bar bar, int by) {
        if (by <= 0) return;
        int[] had = bars.computeIfAbsent(town + "|" + empire, k -> NONE.clone());
        had[1 + bar.ordinal()] = Math.min(100, had[1 + bar.ordinal()] + by);
        setDirty();
    }

    /** Of so many lots sold today, how many still count, up to so many a day: they are counted now. */
    public int lots(UUID town, String empire, int n, int most, long day) {
        int[] had = lots.get(town + "|" + empire);
        int today = had != null && had[0] == (int) day ? had[1] : 0, counts = Math.max(0, Math.min(n, most - today));
        if (counts == 0) return 0;
        lots.put(town + "|" + empire, new int[]{(int) day, today + counts});
        setDirty();
        return counts;
    }

    /** What a town and an empire have signed at its headquarters. */
    public Optional<dev.primordia.core.voyage.headquarters.HomeRules.Bond> bond(UUID town, String empire) {
        return Optional.ofNullable(bonds.get(town + "|" + empire)).flatMap(dev.primordia.core.voyage.headquarters.HomeRules.Bond::byId);
    }

    public void bind(UUID town, String empire, dev.primordia.core.voyage.headquarters.HomeRules.Bond bond) {
        bonds.put(town + "|" + empire, bond.id());
        setDirty();
    }

    /** The empires a town has signed something with. */
    public java.util.List<String> bonds(UUID town) {
        return bonds.keySet().stream().filter(k -> k.startsWith(town + "|")).map(k -> k.substring(k.indexOf('|') + 1)).toList();
    }

    /** The towns that have signed something with an empire. */
    public java.util.List<UUID> bound(String empire) {
        return bonds.keySet().stream().filter(k -> k.endsWith("|" + empire)).map(k -> UUID.fromString(k.substring(0, k.indexOf('|')))).toList();
    }

    /** The day a town last had something of an empire's own place, or -1. */
    public long used(UUID town, String empire) {
        return used.getOrDefault(town + "|" + empire, -1L);
    }

    public void use(UUID town, String empire, long day) {
        used.put(town + "|" + empire, day);
        setDirty();
    }

    /** The day an empire's hired ship leaves a player: 0 if none was. */
    public long hired(UUID player, String empire) {
        return hired.getOrDefault(player + "|" + empire, 0L);
    }

    public void hire(UUID player, String empire, long until) {
        hired.values().removeIf(day -> day <= until - dev.primordia.core.voyage.headquarters.OwnRules.WING_DAYS); // those that are over
        hired.put(player + "|" + empire, until);
        setDirty();
    }

    public boolean trained(UUID mate, dev.primordia.core.voyage.ship.CrewWork.Job job) {
        return trained.contains(mate + "|" + job.id());
    }

    public void train(UUID mate, dev.primordia.core.voyage.ship.CrewWork.Job job) {
        trained.add(mate + "|" + job.id());
        setDirty();
    }

    boolean none(String empire) {
        return none.contains(empire);
    }

    void none(String empire, boolean is) {
        if (is ? none.add(empire) : none.remove(empire)) setDirty();
    }

    long since() {
        return since;
    }

    void begun(long day) {
        if (since >= 0) return;
        since = day;
        setDirty();
    }

    private static CompoundTag write(String empire, HqKind kind, BlockPos at, HqPlan.Box r) {
        CompoundTag e = new CompoundTag();
        e.putString("Empire", empire);
        e.putString("Kind", kind.trait);
        if (at == null) return e;
        e.putInt("X", at.getX());
        e.putInt("Y", at.getY());
        e.putInt("Z", at.getZ());
        e.putIntArray("Room", new int[]{r.x0(), r.y0(), r.z0(), r.x1(), r.y1(), r.z1()});
        return e;
    }

    private static HqPlan.Box room(CompoundTag e, HqPlan.Box otherwise) {
        int[] r = e.getIntArray("Room");
        return r.length == 6 && r[0] <= r[3] && r[1] <= r[4] && r[2] <= r[5] ? new HqPlan.Box(r[0], r[1], r[2], r[3], r[4], r[5]) : otherwise;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag all = new ListTag();
        stations.forEach((star, s) -> {
            CompoundTag e = write(s.empire(), s.kind(), s.at(), s.room());
            e.putInt("Star", star);
            all.add(e);
        });
        tag.put("Stations", all);
        ListTag cities = new ListTag();
        capitals.forEach((planet, c) -> {
            CompoundTag e = write(c.empire(), c.kind(), c.at(), c.room());
            e.putString("Planet", planet);
            e.putInt("City", c.city());
            e.putInt("Turn", c.turn());
            cities.add(e);
        });
        tag.put("Capitals", cities);
        CompoundTag met = new CompoundTag();
        received.forEach(met::putLong);
        tag.put("Received", met);
        tag.putLong("Since", since);
        CompoundTag full = new CompoundTag(), due = new CompoundTag();
        bars.forEach(full::putIntArray);
        owed.forEach(due::putString);
        tag.put("Commissions", full);
        tag.put("Owed", due);
        CompoundTag last = new CompoundTag();
        used.forEach(last::putLong);
        tag.put("Used", last);
        CompoundTag sold = new CompoundTag(), signed = new CompoundTag();
        lots.forEach(sold::putIntArray);
        bonds.forEach(signed::putString);
        tag.put("Lots", sold);
        tag.put("Bonds", signed);
        CompoundTag until = new CompoundTag();
        hired.forEach(until::putLong);
        tag.put("Hired", until);
        ListTag taught = new ListTag();
        for (String t : trained) taught.add(net.minecraft.nbt.StringTag.valueOf(t));
        tag.put("Trained", taught);
        ListTag without = new ListTag();
        none.forEach(e -> without.add(net.minecraft.nbt.StringTag.valueOf(e)));
        tag.put("NoPlace", without);
        return Versioned.stamp(tag, SaveFormats.HEADQUARTERS);
    }

    static HeadquartersData load(CompoundTag saved, HolderLookup.Provider reg) {
        HeadquartersData d = new HeadquartersData();
        CompoundTag up = Versioned.upgrade(saved, SaveFormats.HEADQUARTERS);
        for (Tag t : up.getList("Stations", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            HqKind.of(e.getString("Kind")).ifPresent(k -> d.stations.put(e.getInt("Star"),
                    new Stations.Station(e.getString("Empire"), k, new BlockPos(e.getInt("X"), e.getInt("Y"), e.getInt("Z")), room(e, HqPlan.STATION))));
        }
        for (Tag t : up.getList("Capitals", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            int turn = e.getInt("Turn");
            HqKind.of(e.getString("Kind")).ifPresent(k -> d.capitals.put(e.getString("Planet"), new Capital(e.getString("Empire"), k, e.getInt("City"),
                    e.contains("X") ? new BlockPos(e.getInt("X"), e.getInt("Y"), e.getInt("Z")) : null, turn, room(e, HqPlan.CITY.turned(turn)))));
        }
        CompoundTag met = up.getCompound("Received");
        for (String k : met.getAllKeys()) d.received.put(k, met.getLong(k));
        CompoundTag full = up.getCompound("Commissions"), due = up.getCompound("Owed");
        for (String k : full.getAllKeys()) d.bars.put(k, java.util.Arrays.copyOf(full.getIntArray(k), NONE.length));
        for (String k : due.getAllKeys()) d.owed.put(k, due.getString(k));
        CompoundTag last = up.getCompound("Used");
        for (String k : last.getAllKeys()) d.used.put(k, last.getLong(k));
        CompoundTag sold = up.getCompound("Lots"), signed = up.getCompound("Bonds");
        for (String k : sold.getAllKeys()) d.lots.put(k, java.util.Arrays.copyOf(sold.getIntArray(k), 2));
        for (String k : signed.getAllKeys()) d.bonds.put(k, signed.getString(k));
        CompoundTag until = up.getCompound("Hired");
        for (String k : until.getAllKeys()) d.hired.put(k, until.getLong(k));
        for (Tag t : up.getList("Trained", Tag.TAG_STRING)) d.trained.add(t.getAsString());
        for (Tag t : up.getList("NoPlace", Tag.TAG_STRING)) d.none.add(t.getAsString());
        if (up.contains("Since")) d.since = up.getLong("Since");
        return d;
    }
}

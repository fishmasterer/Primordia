package dev.primordia.neoforge.voyage.headquarters;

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
        if (up.contains("Since")) d.since = up.getLong("Since");
        return d;
    }
}

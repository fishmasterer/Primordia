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

/**
 * World data {@code primordia_headquarters}: where each empire's station stands, from the first time anyone came to its
 * home star. Kept so that it never moves, whatever is built round it later or changes in how its place is chosen. A
 * world from before there were stations has none, and gets each on that first visit.
 */
public final class HeadquartersData extends SavedData {
    public static final String NAME = "primordia_headquarters";
    public static final Factory<HeadquartersData> FACTORY = new Factory<>(HeadquartersData::new, HeadquartersData::load, null);

    /** By the address of the star it is at, so that one stays held and whole whatever a data pack does to its empire. */
    private final Map<Integer, Stations.Station> stations = new TreeMap<>();

    static HeadquartersData get(MinecraftServer server) {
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

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag all = new ListTag();
        stations.forEach((star, s) -> {
            CompoundTag e = new CompoundTag();
            e.putInt("Star", star);
            e.putString("Empire", s.empire());
            e.putString("Kind", s.kind().trait);
            e.putInt("X", s.at().getX());
            e.putInt("Y", s.at().getY());
            e.putInt("Z", s.at().getZ());
            HqPlan.Box r = s.room();
            e.putIntArray("Room", new int[]{r.x0(), r.y0(), r.z0(), r.x1(), r.y1(), r.z1()});
            all.add(e);
        });
        tag.put("Stations", all);
        return Versioned.stamp(tag, SaveFormats.HEADQUARTERS);
    }

    static HeadquartersData load(CompoundTag saved, HolderLookup.Provider reg) {
        HeadquartersData d = new HeadquartersData();
        for (Tag t : Versioned.upgrade(saved, SaveFormats.HEADQUARTERS).getList("Stations", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            int[] r = e.getIntArray("Room");
            HqPlan.Box room = r.length == 6 && r[0] <= r[3] && r[1] <= r[4] && r[2] <= r[5] ? new HqPlan.Box(r[0], r[1], r[2], r[3], r[4], r[5]) : HqPlan.STATION;
            HqKind.of(e.getString("Kind")).ifPresent(k -> d.stations.put(e.getInt("Star"),
                    new Stations.Station(e.getString("Empire"), k, new BlockPos(e.getInt("X"), e.getInt("Y"), e.getInt("Z")), room)));
        }
        return d;
    }
}

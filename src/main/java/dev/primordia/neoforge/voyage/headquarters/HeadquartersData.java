package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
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

    /** @param at its middle, in the Deep */
    record Station(HqKind kind, BlockPos at) {}

    private final Map<String, Station> stations = new TreeMap<>();

    static HeadquartersData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    Optional<Station> station(String empire) {
        return Optional.ofNullable(stations.get(empire));
    }

    void put(String empire, Station s) {
        stations.put(empire, s);
        setDirty();
    }

    void forget(String empire) {
        if (stations.remove(empire) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        CompoundTag all = new CompoundTag();
        stations.forEach((empire, s) -> {
            CompoundTag e = new CompoundTag();
            e.putString("Kind", s.kind().trait);
            e.putInt("X", s.at().getX());
            e.putInt("Y", s.at().getY());
            e.putInt("Z", s.at().getZ());
            all.put(empire, e);
        });
        tag.put("Stations", all);
        return Versioned.stamp(tag, SaveFormats.HEADQUARTERS);
    }

    static HeadquartersData load(CompoundTag saved, HolderLookup.Provider reg) {
        CompoundTag all = Versioned.upgrade(saved, SaveFormats.HEADQUARTERS).getCompound("Stations");
        HeadquartersData d = new HeadquartersData();
        for (String empire : all.getAllKeys()) {
            CompoundTag e = all.getCompound(empire);
            HqKind.of(e.getString("Kind")).ifPresent(k -> d.stations.put(empire, new Station(k, new BlockPos(e.getInt("X"), e.getInt("Y"), e.getInt("Z")))));
        }
        return d;
    }
}

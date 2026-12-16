package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Every player town in the world ({@code primordia_towns}), keyed by town id (the id of the tribe it grew from). */
public final class TownSavedData extends SavedData {
    public static final String NAME = "primordia_towns";
    public static final Factory<TownSavedData> FACTORY = new Factory<>(TownSavedData::new, TownSavedData::load, null);

    private final Map<UUID, Town> towns = new LinkedHashMap<>();

    public static TownSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Optional<Town> get(UUID id) {
        return Optional.ofNullable(towns.get(id));
    }

    public Optional<Town> ledBy(UUID leader) {
        for (Town t : towns.values()) if (t.leader().equals(leader)) return Optional.of(t);
        return Optional.empty();
    }

    public Collection<Town> all() {
        return List.copyOf(towns.values());
    }

    public void put(Town t) {
        towns.put(t.id(), t);
        setDirty();
    }

    public void remove(UUID id) {
        if (towns.remove(id) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Town t : towns.values()) list.add(write(t));
        tag.put("Towns", list);
        tag.putInt("Version", 1);
        return tag;
    }

    static TownSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        TownSavedData d = new TownSavedData();
        for (Tag t : tag.getList("Towns", Tag.TAG_COMPOUND)) {
            Town town = read((CompoundTag) t);
            if (town != null) d.towns.put(town.id(), town);
        }
        return d;
    }

    static CompoundTag write(Town t) {
        CompoundTag c = new CompoundTag();
        c.putUUID("Id", t.id());
        c.putUUID("Leader", t.leader());
        c.putString("Name", t.name());
        c.putString("Dim", t.hall().dim());
        c.putIntArray("Hall", new int[]{t.hall().x(), t.hall().y(), t.hall().z()});
        c.putString("Style", t.style().name());
        c.putInt("CitizensAtFounding", t.citizensAtFounding());
        c.putLong("FoundedDay", t.foundedDay());
        return c;
    }

    static Town read(CompoundTag c) {
        if (!c.hasUUID("Id") || !c.hasUUID("Leader")) return null;
        int[] pos = c.getIntArray("Hall");
        if (pos.length != 3) return null;
        return new Town(c.getUUID("Id"), c.getUUID("Leader"), c.getString("Name"), new Town.Hall(c.getString("Dim"), pos[0], pos[1], pos[2]),
                TownStyle.parse(c.getString("Style")), c.getInt("CitizensAtFounding"), c.getLong("FoundedDay"));
    }
}

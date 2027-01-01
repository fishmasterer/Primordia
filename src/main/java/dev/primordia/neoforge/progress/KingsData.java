package dev.primordia.neoforge.progress;

import dev.primordia.core.crown.Crown;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The world's roll of kings ({@code primordia_kings}): who became King of creatures, in the order they did. */
public final class KingsData extends SavedData {
    public static final String NAME = "primordia_kings";
    public static final Factory<KingsData> FACTORY = new Factory<>(KingsData::new, KingsData::load, null);

    private final Map<UUID, Crown.King> kings = new LinkedHashMap<>();

    public static KingsData get(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME); }

    public List<Crown.King> roll() { return List.copyOf(kings.values()); }

    /** Writes a king down, once. Returns whether they are new. */
    public boolean add(UUID who, Crown.King king) {
        if (kings.putIfAbsent(who, king) != null) return false;
        setDirty();
        return true;
    }

    /** Strikes a king off: only the Test menu takes a crown away. */
    void remove(UUID who) { if (kings.remove(who) != null) setDirty(); }

    static KingsData load(CompoundTag saved, HolderLookup.Provider registries) {
        KingsData d = new KingsData();
        for (Tag t : Versioned.upgrade(saved, SaveFormats.KINGS).getList("Kings", Tag.TAG_COMPOUND)) {
            CompoundTag k = (CompoundTag) t;
            d.kings.put(k.getUUID("Id"), new Crown.King(k.getString("Name"), k.getString("Route"), k.getLong("Day")));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        kings.forEach((id, king) -> {
            CompoundTag k = new CompoundTag();
            k.putUUID("Id", id);
            k.putString("Name", king.name());
            k.putString("Route", king.route());
            k.putLong("Day", king.day());
            list.add(k);
        });
        tag.put("Kings", list);
        return Versioned.stamp(tag, SaveFormats.KINGS);
    }
}

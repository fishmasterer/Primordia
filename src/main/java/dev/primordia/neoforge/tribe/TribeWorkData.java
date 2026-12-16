package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWork;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Each tribe's work settings ({@code primordia_tribe_work}): role targets and the current order. Kept apart from
 * {@link TribeSavedData} so the shared tribe record keeps its shape. A tribe with no entry gets the defaults.
 */
public final class TribeWorkData extends SavedData {
    public static final String NAME = "primordia_tribe_work";
    public static final Factory<TribeWorkData> FACTORY = new Factory<>(TribeWorkData::new, TribeWorkData::load, null);

    private final Map<UUID, TribeWork> work = new LinkedHashMap<>();

    public static TribeWorkData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public TribeWork of(Tribe t) {
        return work.computeIfAbsent(t.id(), id -> TribeWork.fresh(id, t.copy().diet()));
    }

    public void put(TribeWork w) {
        work.put(w.tribe(), w);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (TribeWork w : work.values()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Tribe", w.tribe());
            c.putString("Order", w.order().name());
            CompoundTag targets = new CompoundTag();
            w.targets().forEach(targets::putInt);
            c.put("Targets", targets);
            list.add(c);
        }
        tag.put("Work", list);
        tag.putInt("Version", 1);
        return tag;
    }

    static TribeWorkData load(CompoundTag tag, HolderLookup.Provider registries) {
        TribeWorkData d = new TribeWorkData();
        for (Tag t : tag.getList("Work", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("Tribe")) continue;
            Map<String, Integer> targets = new HashMap<>();
            CompoundTag tt = c.getCompound("Targets");
            for (String k : tt.getAllKeys()) targets.put(k, tt.getInt(k));
            d.work.put(c.getUUID("Tribe"), new TribeWork(c.getUUID("Tribe"), targets, TribeOrder.parse(c.getString("Order"))));
        }
        return d;
    }
}

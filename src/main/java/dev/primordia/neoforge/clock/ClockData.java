package dev.primordia.neoforge.clock;

import dev.primordia.core.clock.Schedule;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The world clock's saved jobs ({@code data/primordia_clock.dat} in the overworld). */
public final class ClockData extends SavedData {
    public static final String NAME = "primordia_clock";
    public static final Factory<ClockData> FACTORY = new Factory<>(ClockData::new, ClockData::load, null);

    final Schedule<CompoundTag> schedule = new Schedule<>();

    public static ClockData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    static ClockData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(saved, SaveFormats.CLOCK);
        ClockData d = new ClockData();
        for (Tag t : tag.getList("Jobs", Tag.TAG_COMPOUND)) {
            CompoundTag j = (CompoundTag) t;
            d.schedule.restore(j.getLong("Seq"), j.getString("Kind"), j.getString("Key"), j.getLong("Due"), j.getCompound("Data"));
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag jobs = new ListTag();
        for (Schedule.Job<CompoundTag> j : schedule.all()) {
            CompoundTag t = new CompoundTag();
            t.putLong("Seq", j.seq());
            t.putString("Kind", j.kind());
            t.putString("Key", j.key());
            t.putLong("Due", j.due());
            t.put("Data", j.payload().copy());
            jobs.add(t);
        }
        tag.put("Jobs", jobs);
        return Versioned.stamp(tag, SaveFormats.CLOCK);
    }
}

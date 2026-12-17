package dev.primordia.neoforge.civ.influence;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Each town's Influence plans ({@code primordia_influence}): its guests of honour for the next festival, when it last
 * held one, and whether its free Hearthbound festival is spent. Per-city progress (honoured, impressed visitors,
 * envoys, migrants) lives on the city's standing under the route key {@code influence}.
 */
public final class InfluenceData extends SavedData {
    public static final String NAME = "primordia_influence";
    public static final Factory<InfluenceData> FACTORY = new Factory<>(InfluenceData::new, InfluenceData::load, null);
    /** Never held a festival. */
    public static final long NEVER = Long.MIN_VALUE / 4;

    /** One town's plans. */
    public record Plan(List<UUID> guests, long lastFestival, boolean freeUsed) {
        public static final Plan EMPTY = new Plan(List.of(), NEVER, false);

        public Plan {
            guests = List.copyOf(guests);
        }

        public Plan withGuests(List<UUID> g) {
            return new Plan(g, lastFestival, freeUsed);
        }

        public Plan held(long day, boolean free) {
            return new Plan(List.of(), day, freeUsed || free);
        }
    }

    private final Map<UUID, Plan> plans = new LinkedHashMap<>();

    public static InfluenceData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Plan plan(UUID town) {
        return plans.getOrDefault(town, Plan.EMPTY);
    }

    public void put(UUID town, Plan p) {
        plans.put(town, p);
        setDirty();
    }

    public void forget(UUID town) {
        if (plans.remove(town) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        plans.forEach((id, p) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Town", id);
            ListTag g = new ListTag();
            for (UUID u : p.guests()) g.add(NbtUtils.createUUID(u));
            c.put("Guests", g);
            c.putLong("LastFestival", p.lastFestival());
            c.putBoolean("FreeUsed", p.freeUsed());
            list.add(c);
        });
        tag.put("Towns", list);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.INFLUENCE);
    }

    static InfluenceData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.INFLUENCE);
        InfluenceData d = new InfluenceData();
        for (Tag t : tag.getList("Towns", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            List<UUID> guests = new ArrayList<>();
            for (Tag u : c.getList("Guests", Tag.TAG_INT_ARRAY)) guests.add(NbtUtils.loadUUID(u));
            d.plans.put(c.getUUID("Town"), new Plan(guests, c.contains("LastFestival") ? c.getLong("LastFestival") : NEVER, c.getBoolean("FreeUsed")));
        }
        return d;
    }
}

package dev.primordia.neoforge.tribe;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Per-rival alliance state ({@code primordia_alliances}): weapons given, the last war party and call for help, and
 * the open call. Kept apart from {@link RivalSavedData} so the rival record stays unchanged (docs/rival-relations.md).
 */
public final class AllianceSavedData extends SavedData {
    public static final String NAME = "primordia_alliances";
    public static final Factory<AllianceSavedData> FACTORY = new Factory<>(AllianceSavedData::new, AllianceSavedData::load, null);

    /**
     * One ally's state. {@code callDay} is the day of the open call ({@code -1} for none); {@code attacker} the rival
     * attacking in it, empty for a wild alpha.
     */
    public record Ally(int weapons, long partyDay, long lastCallDay, long callDay, Optional<UUID> attacker) {
        public static final Ally NONE = new Ally(0, -1, -1, -1, Optional.empty());

        public boolean callOpen() { return callDay >= 0; }
        public Ally withWeapons(int w) { return new Ally(w, partyDay, lastCallDay, callDay, attacker); }
        public Ally withParty(long day) { return new Ally(weapons, day, lastCallDay, callDay, attacker); }
        public Ally called(long day, Optional<UUID> by) { return new Ally(weapons, partyDay, day, day, by); }
        public Ally callClosed() { return new Ally(weapons, partyDay, lastCallDay, -1, Optional.empty()); }
    }

    private final Map<UUID, Ally> allies = new HashMap<>();

    public static AllianceSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Ally get(UUID rival) {
        return allies.getOrDefault(rival, Ally.NONE);
    }

    public void put(UUID rival, Ally a) {
        if (a.equals(Ally.NONE)) allies.remove(rival);
        else allies.put(rival, a);
        setDirty();
    }

    public Map<UUID, Ally> all() {
        return Map.copyOf(allies);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        allies.forEach((id, a) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("Rival", id);
            c.putInt("Weapons", a.weapons());
            c.putLong("PartyDay", a.partyDay());
            c.putLong("LastCallDay", a.lastCallDay());
            c.putLong("CallDay", a.callDay());
            a.attacker().ifPresent(u -> c.putUUID("Attacker", u));
            list.add(c);
        });
        tag.put("Allies", list);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.ALLIANCES);
    }

    public static AllianceSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.ALLIANCES);
        AllianceSavedData d = new AllianceSavedData();
        for (Tag t : tag.getList("Allies", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("Rival")) continue;
            d.allies.put(c.getUUID("Rival"), new Ally(c.getInt("Weapons"), c.getLong("PartyDay"), c.getLong("LastCallDay"),
                    c.getLong("CallDay"), c.hasUUID("Attacker") ? Optional.of(c.getUUID("Attacker")) : Optional.empty()));
        }
        return d;
    }
}

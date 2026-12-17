package dev.primordia.neoforge.ownership;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.Roster;
import dev.primordia.core.ownership.Settlement;
import dev.primordia.core.save.Migrations;
import dev.primordia.neoforge.save.Versioned;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * World data for shared ownership: every owned creature (with a snapshot of the ones in unloaded chunks) and
 * every settlement. Lives with the overworld's data, so it is there whoever is online.
 */
public final class OwnershipData extends SavedData {
    public static final String NAME = "primordia_ownership";
    public static final Factory<OwnershipData> FACTORY = new Factory<>(OwnershipData::new, OwnershipData::load, null);
    /** Its save format lives with the others in {@link dev.primordia.neoforge.save.SaveFormats#OWNERSHIP}. */
    static final Migrations<CompoundTag> MIGRATIONS = dev.primordia.neoforge.save.SaveFormats.OWNERSHIP;

    final Roster<CompoundTag> roster = new Roster<>();
    final Map<UUID, Settlement> settlements = new LinkedHashMap<>();

    public static OwnershipData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Roster<CompoundTag> roster() { return roster; }

    public Optional<Settlement> settlement(UUID id) { return Optional.ofNullable(settlements.get(id)); }

    public Collection<Settlement> settlements() { return settlements.values(); }

    public void putSettlement(Settlement s) {
        settlements.put(s.id(), s);
        setDirty();
    }

    public Optional<Settlement> settlementNamed(String name) {
        return settlements.values().stream().filter(s -> s.name().equalsIgnoreCase(name)).findFirst();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag members = new ListTag();
        for (Roster.Entry<CompoundTag> e : roster.all()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Entity", e.entity());
            t.putString("Owner", e.owner().encode());
            t.putString("Name", e.name());
            t.putString("Dimension", e.dimension());
            t.putDouble("X", e.x());
            t.putDouble("Y", e.y());
            t.putDouble("Z", e.z());
            t.putString("State", e.state().name());
            t.putLong("LastSeen", e.lastSeen());
            if (e.data() != null) t.put("Data", e.data());
            members.add(t);
        }
        tag.put("Members", members);
        ListTag towns = new ListTag();
        for (Settlement s : settlements.values()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", s.id());
            t.putString("Name", s.name());
            t.putUUID("Species", s.species());
            s.leader().ifPresent(l -> t.putUUID("Leader", l));
            t.putString("Dimension", s.dimension());
            t.putInt("X", s.x());
            t.putInt("Y", s.y());
            t.putInt("Z", s.z());
            towns.add(t);
        }
        tag.put("Settlements", towns);
        return Versioned.stamp(tag, MIGRATIONS);
    }

    static OwnershipData load(CompoundTag raw, HolderLookup.Provider registries) {
        CompoundTag tag = Versioned.upgrade(raw, MIGRATIONS);
        OwnershipData d = new OwnershipData();
        for (Tag x : tag.getList("Members", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            Optional<Owner> owner = Owner.parse(t.getString("Owner"));
            if (owner.isEmpty() || !t.hasUUID("Entity")) continue;
            Roster.State state;
            try {
                state = Roster.State.valueOf(t.getString("State"));
            } catch (IllegalArgumentException e) {
                state = Roster.State.UNLOADED;
            }
            d.roster.put(new Roster.Entry<>(t.getUUID("Entity"), owner.get(), t.getString("Name"), t.getString("Dimension"),
                    t.getDouble("X"), t.getDouble("Y"), t.getDouble("Z"), state, t.getLong("LastSeen"),
                    t.contains("Data") ? t.getCompound("Data") : null));
        }
        for (Tag x : tag.getList("Settlements", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) x;
            if (!t.hasUUID("Id") || !t.hasUUID("Species")) continue;
            d.settlements.put(t.getUUID("Id"), new Settlement(t.getUUID("Id"), t.getString("Name"), t.getUUID("Species"),
                    t.hasUUID("Leader") ? Optional.of(t.getUUID("Leader")) : Optional.empty(),
                    t.getString("Dimension"), t.getInt("X"), t.getInt("Y"), t.getInt("Z")));
        }
        return d;
    }
}

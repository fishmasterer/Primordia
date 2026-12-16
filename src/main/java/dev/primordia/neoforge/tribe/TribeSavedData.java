package dev.primordia.neoforge.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Every tribe in the world ({@code primordia_tribes}), keyed by tribe id. The Totem block entity holds only the id,
 * so breaking and re-placing a Totem never loses the record.
 */
public final class TribeSavedData extends SavedData {
    public static final String NAME = "primordia_tribes";
    public static final Factory<TribeSavedData> FACTORY = new Factory<>(TribeSavedData::new, TribeSavedData::load, null);

    private final Map<UUID, Tribe> tribes = new LinkedHashMap<>();

    public static TribeSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Optional<Tribe> get(UUID id) {
        return Optional.ofNullable(tribes.get(id));
    }

    public Optional<Tribe> ledBy(UUID chief) {
        for (Tribe t : tribes.values()) if (t.chief().equals(chief)) return Optional.of(t);
        return Optional.empty();
    }

    public Optional<Tribe> withMember(UUID member) {
        for (Tribe t : tribes.values()) if (t.has(member)) return Optional.of(t);
        return Optional.empty();
    }

    public Collection<Tribe> all() {
        return List.copyOf(tribes.values());
    }

    public void put(Tribe t) {
        tribes.put(t.id(), t);
        setDirty();
    }

    public void remove(UUID id) {
        if (tribes.remove(id) != null) setDirty();
    }

    // ---- saving -----------------------------------------------------------------------------------------------

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Tribe t : tribes.values()) list.add(write(t));
        tag.put("Tribes", list);
        tag.putInt("Version", 1);
        return tag;
    }

    static TribeSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        TribeSavedData d = new TribeSavedData();
        for (Tag t : tag.getList("Tribes", Tag.TAG_COMPOUND)) {
            Tribe tribe = read((CompoundTag) t);
            if (tribe != null) d.tribes.put(tribe.id(), tribe);
        }
        return d;
    }

    static CompoundTag write(Tribe t) {
        CompoundTag c = new CompoundTag();
        c.putUUID("Id", t.id());
        c.putUUID("Chief", t.chief());
        c.putString("Name", t.name());
        c.putString("Dim", t.totem().dim());
        c.putIntArray("Totem", new int[]{t.totem().x(), t.totem().y(), t.totem().z()});
        CompoundTag copy = new CompoundTag();
        if (t.copy().body() != null)
            GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, t.copy().body()).result().ifPresent(g -> copy.put("Body", g));
        copy.putString("Diet", t.copy().diet().name());
        ListTag tags = new ListTag();
        for (String s : t.copy().abilityTags()) tags.add(StringTag.valueOf(s));
        copy.put("Abilities", tags);
        copy.putString("Style", t.copy().style().name());
        c.put("Copy", copy);
        c.putInt("Food", t.food());
        ListTag members = new ListTag();
        for (TribeMember m : t.members()) {
            CompoundTag mt = new CompoundTag();
            mt.putUUID("Id", m.id());
            mt.putString("Kind", m.kind().name());
            mt.putString("Role", m.role());
            mt.putLong("Joined", m.joined());
            members.add(mt);
        }
        c.put("Members", members);
        c.putInt("Dens", t.dens());
        c.putInt("Larders", t.larders());
        c.putInt("FinishedHuts", t.finishedHuts());
        c.putInt("FreeHatched", t.freeHatched());
        c.putLong("NextFreeHatch", t.nextFreeHatch());
        c.putInt("StarvingDays", t.starvingDays());
        c.putLong("FoundedDay", t.foundedDay());
        c.putLong("JoinCounter", t.joinCounter());
        return c;
    }

    static Tribe read(CompoundTag c) {
        if (!c.hasUUID("Id") || !c.hasUUID("Chief")) return null;
        int[] pos = c.getIntArray("Totem");
        if (pos.length != 3) return null;
        CompoundTag copy = c.getCompound("Copy");
        Genome body = copy.contains("Body") ? GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, copy.get("Body")).result().orElse(null) : null;
        Diet diet;
        try {
            diet = Diet.valueOf(copy.getString("Diet"));
        } catch (IllegalArgumentException e) {
            diet = Diet.OMNIVORE;
        }
        Set<String> abilities = new HashSet<>();
        for (Tag t : copy.getList("Abilities", Tag.TAG_STRING)) abilities.add(t.getAsString());
        StageGoals.Style style = StageGoals.Style.parse(copy.getString("Style"));
        List<TribeMember> members = new ArrayList<>();
        for (Tag t : c.getList("Members", Tag.TAG_COMPOUND)) {
            CompoundTag mt = (CompoundTag) t;
            if (!mt.hasUUID("Id")) continue;
            TribeMember.Kind kind = "COMPANION".equals(mt.getString("Kind")) ? TribeMember.Kind.COMPANION : TribeMember.Kind.KIN;
            members.add(new TribeMember(mt.getUUID("Id"), kind, mt.getString("Role"), mt.getLong("Joined")));
        }
        return new Tribe(c.getUUID("Id"), c.getUUID("Chief"), c.getString("Name"), new Tribe.Totem(c.getString("Dim"), pos[0], pos[1], pos[2]),
                new ChiefCopy(body, diet, abilities, style), c.getInt("Food"), members, c.getInt("Dens"), c.getInt("Larders"),
                c.getInt("FinishedHuts"), c.getInt("FreeHatched"), c.getLong("NextFreeHatch"), c.getInt("StarvingDays"),
                c.getLong("FoundedDay"), c.getLong("JoinCounter"));
    }

}

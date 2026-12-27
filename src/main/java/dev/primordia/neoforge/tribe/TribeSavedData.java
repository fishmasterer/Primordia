package dev.primordia.neoforge.tribe;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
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
    /** Per chief: the largest member milestone already paid ({@link TribeRules#milestonesDue}), so re-founding can't farm it. */
    private final Map<UUID, Integer> milestonesPaid = new LinkedHashMap<>();
    /** Per tribe: the day and food points taken in by hand or hopper that day ({@link TribeRules#dailyIntakeCap}). */
    private final Map<UUID, long[]> intake = new LinkedHashMap<>();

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

    /** Saves a tribe. Its peak never goes down, even if the caller built the record afresh. */
    public void put(Tribe t) {
        Tribe old = tribes.get(t.id());
        if (old != null) t = t.withPeak(old.peak());
        tribes.put(t.id(), t);
        setDirty();
    }

    public int milestonePaid(UUID chief) {
        return milestonesPaid.getOrDefault(chief, 0);
    }

    public void payMilestone(UUID chief, int members) {
        if (members <= milestonePaid(chief)) return;
        milestonesPaid.put(chief, members);
        setDirty();
    }

    /** Hand and hopper food room left today for this tribe. */
    public int intakeRoom(Tribe t, long today) {
        long[] i = intake.getOrDefault(t.id(), new long[]{-1, 0});
        return TribeRules.intakeRoom(t.population(), today, i[0], (int) i[1]);
    }

    public void noteIntake(UUID tribe, long today, int points) {
        if (points <= 0) return;
        long[] i = intake.get(tribe);
        if (i == null || i[0] != today) intake.put(tribe, new long[]{today, points});
        else i[1] += points;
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
        CompoundTag paid = new CompoundTag();
        milestonesPaid.forEach((k, v) -> paid.putInt(k.toString(), v));
        tag.put("MilestonesPaid", paid);
        CompoundTag in = new CompoundTag();
        intake.forEach((k, v) -> in.putLongArray(k.toString(), v));
        tag.put("Intake", in);
        tag.putInt("Version", 1);
        return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TRIBES);
    }

    public static TribeSavedData load(CompoundTag saved, HolderLookup.Provider registries) {
        CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TRIBES);
        TribeSavedData d = new TribeSavedData();
        for (Tag t : tag.getList("Tribes", Tag.TAG_COMPOUND)) {
            Tribe tribe = read((CompoundTag) t);
            if (tribe != null) d.tribes.put(tribe.id(), tribe);
        }
        CompoundTag in = tag.getCompound("Intake");
        for (String k : in.getAllKeys()) {
            long[] v = in.getLongArray(k);
            try {
                if (v.length == 2) d.intake.put(UUID.fromString(k), v);
            } catch (IllegalArgumentException ignored) {
                // a hand-edited key: skip it
            }
        }
        CompoundTag paid = tag.getCompound("MilestonesPaid");
        for (String k : paid.getAllKeys()) {
            try {
                d.milestonesPaid.put(UUID.fromString(k), paid.getInt(k));
            } catch (IllegalArgumentException ignored) {
                // a hand-edited key: skip it
            }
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
            if (!m.home().isEmpty()) mt.putString("Home", m.home());
            if (m.newcomer()) mt.putBoolean("Family", true);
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
        c.putInt("Peak", t.peak());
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
            members.add(new TribeMember(mt.getUUID("Id"), kind, mt.getString("Role"), mt.getLong("Joined"), mt.getString("Home"), mt.getBoolean("Family")));
        }
        return new Tribe(c.getUUID("Id"), c.getUUID("Chief"), c.getString("Name"), new Tribe.Totem(c.getString("Dim"), pos[0], pos[1], pos[2]),
                new ChiefCopy(body, diet, abilities, style), c.getInt("Food"), members, c.getInt("Dens"), c.getInt("Larders"),
                c.getInt("FinishedHuts"), c.getInt("FreeHatched"), c.getLong("NextFreeHatch"), c.getInt("StarvingDays"),
                c.getLong("FoundedDay"), c.getLong("JoinCounter"), c.getInt("Peak"));
    }

}

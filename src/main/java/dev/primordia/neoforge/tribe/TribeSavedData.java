package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.data.GenomeCodecs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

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
public final class TribeSavedData extends WorldStore<TribeSavedData.Tribes> {
    public static final String NAME = "primordia_tribes";

    /**
     * Every tribe by id; per chief, the largest member milestone already paid ({@link TribeRules#milestonesDue}), so
     * re-founding can't farm it; per tribe, the day and food points taken in by hand or hopper that day
     * ({@link TribeRules#dailyIntakeCap}), as {@code [day, points]}.
     */
    public record Tribes(Map<UUID, Tribe> tribes, Map<UUID, Integer> milestonesPaid, Map<UUID, long[]> intake) {
        static final Tribes EMPTY = new Tribes(Map.of(), Map.of(), Map.of());

        Tribes withTribes(Map<UUID, Tribe> t) { return t == tribes ? this : new Tribes(t, milestonesPaid, intake); }
    }

    private static final Codec<long[]> DAY_AND_POINTS = Codec.LONG_STREAM.comapFlatMap(s -> {
        long[] v = s.toArray();
        return v.length == 2 ? DataResult.success(v) : DataResult.error(() -> "Expected [day, points]");
    }, java.util.Arrays::stream);

    static final Codec<Tribes> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(WorldCodecs.compound(TribeSavedData::read, TribeSavedData::write, "tribe")), "Tribes", List.of())
                    .forGetter(d -> List.copyOf(d.tribes().values())),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "MilestonesPaid", Map.of()).forGetter(Tribes::milestonesPaid),
            WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, DAY_AND_POINTS), "Intake", Map.of()).forGetter(Tribes::intake),
            WorldCodecs.field(Codec.INT, "Version", 1).forGetter(d -> 1)
    ).apply(i, (list, paid, intake, version) -> {
        Map<UUID, Tribe> tribes = new LinkedHashMap<>();
        for (Tribe t : list) tribes.put(t.id(), t);
        return new Tribes(java.util.Collections.unmodifiableMap(tribes), paid, intake);
    }));

    public static final Kind<Tribes, TribeSavedData> KIND = WorldStore.kind(NAME, dev.primordia.neoforge.save.SaveFormats.TRIBES, CODEC,
            () -> Tribes.EMPTY, TribeSavedData::new);
    public static final Factory<TribeSavedData> FACTORY = KIND.factory();

    private TribeSavedData(Tribes tribes) {
        super(KIND, tribes);
    }

    public static TribeSavedData get(MinecraftServer server) {
        return KIND.get(server);
    }

    public Optional<Tribe> get(UUID id) {
        return Optional.ofNullable(get().tribes().get(id));
    }

    public Optional<Tribe> ledBy(UUID chief) {
        for (Tribe t : get().tribes().values()) if (t.chief().equals(chief)) return Optional.of(t);
        return Optional.empty();
    }

    public Optional<Tribe> withMember(UUID member) {
        for (Tribe t : get().tribes().values()) if (t.has(member)) return Optional.of(t);
        return Optional.empty();
    }

    public Collection<Tribe> all() {
        return List.copyOf(get().tribes().values());
    }

    /** Saves a tribe. Its peak never goes down, even if the caller built the record afresh. */
    public void put(Tribe t) {
        Tribe old = get().tribes().get(t.id());
        Tribe kept = old != null ? t.withPeak(old.peak()) : t;
        update(d -> kept.equals(old) ? d : d.withTribes(WorldCodecs.with(d.tribes(), kept.id(), kept)));
    }

    public int milestonePaid(UUID chief) {
        return get().milestonesPaid().getOrDefault(chief, 0);
    }

    public void payMilestone(UUID chief, int members) {
        if (members <= milestonePaid(chief)) return;
        update(d -> new Tribes(d.tribes(), WorldCodecs.with(d.milestonesPaid(), chief, members), d.intake()));
    }

    /** Hand and hopper food room left today for this tribe. */
    public int intakeRoom(Tribe t, long today) {
        long[] i = get().intake().getOrDefault(t.id(), new long[]{-1, 0});
        return TribeRules.intakeRoom(t.population(), today, i[0], (int) i[1]);
    }

    public void noteIntake(UUID tribe, long today, int points) {
        if (points <= 0) return;
        long[] i = get().intake().get(tribe);
        long[] now = i == null || i[0] != today ? new long[]{today, points} : new long[]{today, i[1] + points};
        update(d -> new Tribes(d.tribes(), d.milestonesPaid(), WorldCodecs.with(d.intake(), tribe, now)));
    }

    public void remove(UUID id) {
        update(d -> d.withTribes(WorldCodecs.without(d.tribes(), id)));
    }

    // ---- saving -----------------------------------------------------------------------------------------------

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
            members.add(new TribeMember(mt.getUUID("Id"), kind, mt.getString("Role"), mt.getLong("Joined")));
        }
        return new Tribe(c.getUUID("Id"), c.getUUID("Chief"), c.getString("Name"), new Tribe.Totem(c.getString("Dim"), pos[0], pos[1], pos[2]),
                new ChiefCopy(body, diet, abilities, style), c.getInt("Food"), members, c.getInt("Dens"), c.getInt("Larders"),
                c.getInt("FinishedHuts"), c.getInt("FreeHatched"), c.getLong("NextFreeHatch"), c.getInt("StarvingDays"),
                c.getLong("FoundedDay"), c.getLong("JoinCounter"), c.getInt("Peak"));
    }

}

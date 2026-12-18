package dev.primordia.neoforge.tribe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import net.minecraft.server.MinecraftServer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Each tribe's work settings ({@code primordia_tribe_work}): job counts, the current order, staked huts, and Auto, locked
 * counts, pins and the job order (v2). Kept apart from
 * {@link TribeSavedData} so the shared tribe record keeps its shape. A tribe with no entry gets the defaults.
 */
public final class TribeWorkData extends WorldStore<TribeWorkData.Book> {
    public static final String NAME = "primordia_tribe_work";

    /** Every tribe's work, and the tribes loaded from a save made before starting tools (they get theirs on first use). */
    public record Book(Map<UUID, TribeWork> work, Set<UUID> noStartTool) {
        static final Book EMPTY = new Book(Map.of(), Set.of());
    }

    private static final Codec<HutPlan> HUT = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.byId(HutKind::parse, HutKind::id, "hut kind").fieldOf("Kind").forGetter(HutPlan::kind),
            WorldCodecs.UUID.fieldOf("Order").forGetter(HutPlan::order),
            WorldCodecs.field(Codec.BOOL, "Done", false).forGetter(HutPlan::done),
            WorldCodecs.flag("Repair").forGetter(HutPlan::repairing)
    ).apply(i, HutPlan::new));

    /** One tribe's entry; {@code StartTool} is missing in saves made before starting tools. */
    private record Entry(UUID tribe, String order, Map<String, Integer> targets, List<HutPlan> huts, Optional<String> startTool,
                         boolean auto, List<String> locked, Map<UUID, String> pins, List<String> jobOrder) {
        static Entry of(TribeWork w) {
            return new Entry(w.tribe(), w.order().name(), w.targets(), w.huts(), Optional.of(w.startTool()),
                    w.auto(), List.copyOf(w.locked()), w.pins(), w.jobOrder());
        }

        TribeWork work() {
            return new TribeWork(tribe, targets, TribeOrder.parse(order), huts, startTool.orElse(""),
                    auto, Set.copyOf(locked), pins, jobOrder);
        }
    }

    /** A pin's job; an empty one is skipped, as the hand-written load did. */
    private static final Codec<String> JOB = Codec.STRING.validate(j -> j.isEmpty()
            ? com.mojang.serialization.DataResult.error(() -> "empty job") : com.mojang.serialization.DataResult.success(j));

    private static final Codec<Entry> ENTRY = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.UUID.fieldOf("Tribe").forGetter(Entry::tribe),
            WorldCodecs.field(Codec.STRING, "Order", "").forGetter(Entry::order),
            WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "Targets", Map.of()).forGetter(Entry::targets),
            WorldCodecs.field(WorldCodecs.list(HUT), "Huts", List.of()).forGetter(Entry::huts),
            WorldCodecs.optional(Codec.STRING, "StartTool").forGetter(Entry::startTool),
            WorldCodecs.field(Codec.BOOL, "Auto", false).forGetter(Entry::auto),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "Locked", List.of()).forGetter(Entry::locked),
            WorldCodecs.field(WorldCodecs.keyed(WorldCodecs.UUID.fieldOf("Member"), JOB.fieldOf("Job")), "Pins", Map.of()).forGetter(Entry::pins),
            WorldCodecs.field(WorldCodecs.list(Codec.STRING), "JobOrder", List.of()).forGetter(Entry::jobOrder)
    ).apply(i, Entry::new));

    static final Codec<Book> CODEC = RecordCodecBuilder.<Book>create(i -> i.group(
            WorldCodecs.field(WorldCodecs.list(ENTRY), "Work", List.of())
                    .forGetter(b -> b.work().values().stream().map(Entry::of).toList()),
            WorldCodecs.field(Codec.INT, "Version", 1).forGetter(b -> 1)
    ).apply(i, (entries, version) -> {
        Map<UUID, TribeWork> work = new LinkedHashMap<>();
        Set<UUID> old = new java.util.HashSet<>();
        for (Entry e : entries) {
            work.put(e.tribe(), e.work());
            if (e.startTool().isEmpty()) old.add(e.tribe());
        }
        return new Book(java.util.Collections.unmodifiableMap(work), Set.copyOf(old));
    }));

    public static final Kind<Book, TribeWorkData> KIND = WorldStore.kind(NAME, SaveFormats.TRIBE_WORK, CODEC, () -> Book.EMPTY, TribeWorkData::new);
    public static final Factory<TribeWorkData> FACTORY = KIND.factory();

    private TribeWorkData(Book book) {
        super(KIND, book);
    }

    public static TribeWorkData get(MinecraftServer server) {
        return KIND.get(server);
    }

    /** The tribe's work; a tribe with no entry yet gets the defaults (not saved until something changes). */
    public TribeWork of(Tribe t) {
        Book b = get();
        if (b.noStartTool().contains(t.id())) {
            TribeWork old = b.work().get(t.id());
            Set<UUID> rest = new java.util.HashSet<>(b.noStartTool());
            rest.remove(t.id());
            update(x -> new Book(old == null ? x.work() : WorldCodecs.with(x.work(), t.id(),
                    old.withStartTool(HutKind.startingRole(t.copy().diet()))), Set.copyOf(rest)));
        }
        TribeWork w = get().work().get(t.id());
        return w != null ? w : TribeWork.fresh(t.id(), t.copy().diet());
    }

    public void put(TribeWork w) {
        update(b -> w.equals(b.work().get(w.tribe())) ? b : new Book(WorldCodecs.with(b.work(), w.tribe(), w), b.noStartTool()));
    }
}

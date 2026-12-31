package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.voyage.ColonyIncome;
import dev.primordia.core.voyage.ColonyMood;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.StagePower;
import dev.primordia.core.voyage.WaterRules;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The mood of each colony, in the world ({@link ColonyMood}). It moves at each dawn that someone of its town is online for.
 * Saved in {@code primordia_colony_moods} by {@link ColonyGovernors#place}; a colony with nothing saved is as {@link ColonyMood#first} says.
 */
public final class ColonyMoods {
    private ColonyMoods() {}

    /** How a colony feels now. With town moods turned off every colony stays neutral. */
    public static double of(MinecraftServer server, Outpost o) {
        if (!Moods.enabled()) return ColonyMood.middle();
        Double kept = Data.KIND.get(server).get().moods.get(ColonyGovernors.place(o));
        return kept != null ? kept : ColonyMood.first(rows(server, o));
    }

    /** What makes it. */
    static List<TownMood.Row> rows(MinecraftServer server, Outpost o) {
        return ColonyMood.rows(o, Climates.stage(server, o.planet()), ColonyGovernors.mood(server, o), feast(server, o));
    }

    static int feast(MinecraftServer server, Outpost o) {
        return Deeds.townHolds(server, o.town(), StagePower.PLEASING_PERFORMANCE) ? StagePower.PERFORMANCE_CHEER : 0;
    }

    /** A dawn: the mood moves if someone of the town is on, and the town hears of a colony that turns unhappy. */
    static void dawn(MinecraftServer server, Outpost o) {
        var town = Outposts.town(server, o);
        if (town.isEmpty()) return;
        var members = RivalCities.members(server, town.get());
        if (!Climates.anyOnline(server, members)) return;
        oldDawn(server, o, members);
        if (!Moods.enabled()) return;
        double was = of(server, o), now = ColonyMood.dawn(was, rows(server, o));
        put(server, o, now);
        if (ColonyMood.unhappy(now) && !ColonyMood.unhappy(was)) Notify.chatAll(server, members, Notify.Tone.NOTE, "voyage.outpost.unhappy", ColonyGovernors.name(o));
    }

    /** The colony is gone, and its mood with it. */
    static void forget(MinecraftServer server, Outpost o) {
        UUID place = ColonyGovernors.place(o);
        Data.KIND.get(server).update(b -> {
            if (!b.moods.containsKey(place) && !b.old.containsKey(place) && !b.swaps.containsKey(place)) return b;
            Map<UUID, Double> m = new LinkedHashMap<>(b.moods);
            m.remove(place);
            return new Book(m, without(b.old, place), b.kept, without(b.swaps, place));
        });
    }

    // ---- what old colonies made ----------------------------------------------------------------------------------

    /**
     * Once in a world from before the new income: what each colony makes by the old rules is written down, so that it falls slowly, and how many
     * Works it has, each of which may become a House for nothing. One that sleeps or is under water is written down as it is awake and dry.
     */
    static void keepOld(MinecraftServer server) {
        Data.KIND.get(server).update(b -> {
            if (b.kept) return b;
            Map<UUID, Old> old = new LinkedHashMap<>();
            Map<UUID, Integer> swaps = new LinkedHashMap<>();
            for (Outpost o : Voyage.Data.get(server).allOutposts()) {
                int was = Outposts.spiceOnce(server, o);
                if (was > Outposts.spiceADawn(server, o)) old.put(ColonyGovernors.place(o), new Old(was, 0));
                int works = (int) o.buildings().stream().filter(p -> p.kind() == TownBuilding.WORKSHOP).count();
                if (works > 0) swaps.put(ColonyGovernors.place(o), works);
            }
            return new Book(b.moods, old, true, swaps);
        });
    }

    /** What an old colony makes at least, for now. */
    static int oldFloor(MinecraftServer server, Outpost o) {
        Old old = Data.KIND.get(server).get().old.get(ColonyGovernors.place(o));
        return old == null ? 0 : now(server, o, ColonyIncome.oldFloor(old.rate, Math.max(0, old.dawns - 1)));
    }

    private static int now(MinecraftServer server, Outpost o, int dry) {
        return Climates.flooded(server, o) ? WaterRules.flooded(dry) : dry;
    }

    /** How many more of its Works an old colony may turn into Houses for nothing. */
    static int swaps(MinecraftServer server, Outpost o) {
        return Data.KIND.get(server).get().swaps.getOrDefault(ColonyGovernors.place(o), 0);
    }

    static void swapped(MinecraftServer server, Outpost o) {
        UUID place = ColonyGovernors.place(o);
        int left = swaps(server, o) - 1;
        Data.KIND.get(server).update(b -> {
            Map<UUID, Integer> m = without(b.swaps, place);
            if (left > 0) m.put(place, left);
            return new Book(b.moods, b.old, b.kept, m);
        });
    }

    /** A dawn of an old colony with someone of its town on. At the first they are told, and it still makes what it did; from the second on it comes down. */
    private static void oldDawn(MinecraftServer server, Outpost o, java.util.Collection<UUID> members) {
        UUID place = ColonyGovernors.place(o);
        Old old = Data.KIND.get(server).get().old.get(place);
        if (old == null) return;
        int now = Outposts.spiceADawn(server, o), own = Outposts.spiceOwn(server, o);
        if (now == 0) return; // asleep: it waits with it
        boolean over = own >= now(server, o, old.rate) || ColonyIncome.oldFloor(old.rate, old.dawns) <= 0;
        Data.KIND.get(server).update(b -> {
            Map<UUID, Old> m = without(b.old, place);
            if (!over) m.put(place, new Old(old.rate, old.dawns + 1));
            return new Book(b.moods, m, b.kept, b.swaps);
        });
        if (over) return;
        if (old.dawns == 0) Notify.chatAll(server, members, Notify.Tone.NOTE, "voyage.outpost.income", ColonyGovernors.name(o), now, own);
    }

    private static <V> Map<UUID, V> without(Map<UUID, V> old, UUID place) {
        Map<UUID, V> m = new LinkedHashMap<>(old);
        m.remove(place);
        return m;
    }

    private static void put(MinecraftServer server, Outpost o, double mood) {
        UUID place = ColonyGovernors.place(o);
        Data.KIND.get(server).update(b -> {
            if (Double.valueOf(mood).equals(b.moods.get(place))) return b;
            Map<UUID, Double> m = new LinkedHashMap<>(b.moods);
            m.put(place, mood);
            return new Book(m, b.old, b.kept, b.swaps);
        });
    }

    /** What the colony's screen shows of it. */
    static void screen(MinecraftServer server, Outpost o, CompoundTag t) {
        List<TownMood.Row> rows = rows(server, o);
        t.putDouble("Mood", of(server, o));
        t.putInt("Swaps", swaps(server, o));
        if (Data.KIND.get(server).get().old.containsKey(ColonyGovernors.place(o))) t.putInt("FallsTo", Outposts.spiceOwn(server, o));
        t.putDouble("MoodHeads", Moods.enabled() ? TownMood.target(rows) : ColonyMood.middle());
        ListTag l = new ListTag();
        for (TownMood.Row r : rows) {
            CompoundTag e = new CompoundTag();
            e.putString("Source", r.source().id());
            e.putInt("Value", r.value());
            e.putInt("Have", r.have());
            e.putInt("Need", r.need());
            l.add(e);
        }
        t.put("MoodRows", l);
    }

    public static void forTestsSet(MinecraftServer server, Outpost o, double mood) {
        put(server, o, mood);
    }

    /** Puts a colony on the books as one that made this much by the old rules, with one Works to swap. */
    public static void forTestsOld(MinecraftServer server, Outpost o, int rate) {
        Data.KIND.get(server).update(b -> {
            Map<UUID, Old> m = new LinkedHashMap<>(b.old);
            m.put(ColonyGovernors.place(o), new Old(rate, 0));
            Map<UUID, Integer> w = without(b.swaps, ColonyGovernors.place(o));
            w.put(ColonyGovernors.place(o), 1);
            return new Book(b.moods, m, b.kept, w);
        });
    }

    /** What a colony made a dawn by the old rules, and the dawns since then with someone of its town on: its town was told at the first. */
    record Old(int rate, int dawns) {
        static final Codec<Old> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("Rate").forGetter(Old::rate),
                WorldCodecs.field(Codec.INT, "Dawns", 0).forGetter(Old::dawns)).apply(i, Old::new));
    }

    /**
     * Each colony's mood since its first dawn with someone of its town on.
     *
     * @param kept  whether what the colonies of an old world made was written down in {@code old}, or there were none
     * @param swaps how many more Works each old colony may turn into Houses for nothing
     */
    record Book(Map<UUID, Double> moods, Map<UUID, Old> old, boolean kept, Map<UUID, Integer> swaps) {
        static final Book EMPTY = new Book(Map.of(), Map.of(), false, Map.of());
    }

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_colony_moods";
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.DOUBLE), "Moods", Map.of()).forGetter(Book::moods),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Old.CODEC), "Old", Map.of()).forGetter(Book::old),
                WorldCodecs.field(Codec.BOOL, "Kept", false).forGetter(Book::kept),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.INT), "Swaps", Map.of()).forGetter(Book::swaps)
        ).apply(i, Book::new));
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.COLONY_MOODS, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }
    }
}

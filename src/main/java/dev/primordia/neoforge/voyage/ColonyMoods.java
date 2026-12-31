package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.voyage.ColonyMood;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.StagePower;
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
        boolean feast = Deeds.townHolds(server, o.town(), StagePower.PLEASING_PERFORMANCE);
        return ColonyMood.rows(o, Climates.stage(server, o.planet()), ColonyGovernors.mood(server, o), feast ? StagePower.PERFORMANCE_CHEER : 0);
    }

    /** A dawn: the mood moves if someone of the town is on, and the town hears of a colony that turns unhappy. */
    static void dawn(MinecraftServer server, Outpost o) {
        var town = Outposts.town(server, o);
        if (!Moods.enabled() || town.isEmpty()) return;
        var members = RivalCities.members(server, town.get());
        if (!Climates.anyOnline(server, members)) return;
        double was = of(server, o), now = ColonyMood.dawn(was, rows(server, o));
        put(server, o, now);
        if (ColonyMood.unhappy(now) && !ColonyMood.unhappy(was)) Notify.chatAll(server, members, Notify.Tone.NOTE, "voyage.outpost.unhappy", ColonyGovernors.name(o));
    }

    /** The colony is gone, and its mood with it. */
    static void forget(MinecraftServer server, Outpost o) {
        UUID place = ColonyGovernors.place(o);
        Data.KIND.get(server).update(b -> {
            if (!b.moods.containsKey(place)) return b;
            Map<UUID, Double> m = new LinkedHashMap<>(b.moods);
            m.remove(place);
            return new Book(m);
        });
    }

    private static void put(MinecraftServer server, Outpost o, double mood) {
        UUID place = ColonyGovernors.place(o);
        Data.KIND.get(server).update(b -> {
            if (Double.valueOf(mood).equals(b.moods.get(place))) return b;
            Map<UUID, Double> m = new LinkedHashMap<>(b.moods);
            m.put(place, mood);
            return new Book(m);
        });
    }

    /** What the colony's screen shows of it. */
    static void screen(MinecraftServer server, Outpost o, CompoundTag t) {
        List<TownMood.Row> rows = rows(server, o);
        t.putDouble("Mood", of(server, o));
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

    /** Each colony's mood since its first dawn with someone of its town on. */
    record Book(Map<UUID, Double> moods) {
        static final Book EMPTY = new Book(Map.of());
    }

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_colony_moods";
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Codec.DOUBLE), "Moods", Map.of()).forGetter(Book::moods)
        ).apply(i, Book::new));
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.COLONY_MOODS, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }
    }
}

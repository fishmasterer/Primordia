package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.FreeCityRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import java.util.Collections;
import java.util.LinkedHashSet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The contested middle (research 13.5; rival multiplayer design, step 5): neutral free cities between two towns'
 * Halls. A free city sits on both towns' Atlases, so every route works there as at any rival city, but it never
 * joins anyone. Each day the town with the most loyalty holds it ({@link FreeCityRules#holder}) and takes double
 * tribute. It counts for neither the Spire nor the won-city cap, and can't be besieged or absorbed.
 */
public final class FreeCities {
    private FreeCities() {}

    /** Whether a city is a free city. */
    public static boolean is(MinecraftServer server, UUID city) {
        return Data.get(server).cities().containsKey(city);
    }

    /** The town holding a free city now, if any. */
    public static Optional<UUID> holder(MinecraftServer server, UUID city) {
        return Optional.ofNullable(Data.get(server).holders().get(city));
    }

    /** All free cities. */
    public static Set<UUID> all(MinecraftServer server) {
        return Set.copyOf(Data.get(server).cities().keySet());
    }

    /** Raises the free cities for each pair of towns whose Halls are close enough and have none yet. */
    public static void ensure(MinecraftServer server) {
        List<Town> towns = new ArrayList<>(TownSavedData.get(server).all());
        Data d = Data.get(server);
        for (int i = 0; i < towns.size(); i++)
            for (int j = i + 1; j < towns.size(); j++) {
                Town a = towns.get(i), b = towns.get(j);
                if (!a.hall().dim().equals(b.hall().dim())) continue;
                if (!FreeCityRules.contested(Math.hypot(a.hall().x() - b.hall().x(), a.hall().z() - b.hall().z()))) continue;
                String key = FreeCityRules.pairKey(a.id(), b.id());
                if (d.pairs().contains(key)) continue;
                raise(server, a, b, key);
            }
    }

    /** One pair's free cities: the first candidate sites that fit, up to {@link FreeCityRules#PER_PAIR}. Tried once. */
    static List<UUID> raise(MinecraftServer server, Town a, Town b, String key) {
        Data d = Data.get(server);
        d.tried(key, true);
        Optional<ServerLevel> lvl = RivalCities.level(server, a.hall().dim());
        if (lvl.isEmpty()) return List.of();
        RivalCityData data = RivalCityData.get(server);
        long today = WorldClock.day(server);
        List<UUID> made = new ArrayList<>();
        List<int[]> sites = FreeCityRules.candidates(a.hall().x(), a.hall().z(), b.hall().x(), b.hall().z());
        for (int k = 0; k < sites.size() && made.size() < FreeCityRules.PER_PAIR; k++) {
            int[] xz = sites.get(k);
            if (!RivalCities.fits(server, lvl.get(), a.hall().dim(), xz[0], xz[1])) continue;
            long seed = lvl.get().getSeed() ^ key.hashCode() * 0x9E3779B97F4A7C15L + k * 1_000_003L + 0x5EEDL;
            RivalCity c = RivalCities.create(lvl.get(), seed, xz, FreeCityRules.LEVEL, today);
            data.put(c);
            data.addToAtlas(a.id(), c.id());
            data.addToAtlas(b.id(), c.id());
            d.addCity(c.id(), key);
            made.add(c.id());
        }
        if (!made.isEmpty()) {
            String names = String.join(", ", made.stream().map(id -> data.get(id).map(RivalCity::name).orElse("?")).toList());
            List<UUID> both = new ArrayList<>(RivalCities.members(server, a));
            both.addAll(RivalCities.members(server, b));
            Notify.chatAll(server, both, Notify.Tone.NEWS, "civ.free_cities.raised", names, a.name(), b.name(), FreeCityRules.HOLD_MIN);
        }
        return made;
    }

    /** The day: each free city goes to the town with the most loyalty, which takes its tribute. */
    public static void newDay(MinecraftServer server) {
        Data d = Data.get(server);
        RivalCityData data = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        for (UUID id : new ArrayList<>(d.cities().keySet())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty()) continue;
            Map<UUID, Integer> loyalty = new HashMap<>();
            for (CityStanding s : data.standingsOf(id))
                if (towns.get(s.town()).isPresent()) loyalty.put(s.town(), s.loyalty());
            Optional<UUID> was = Optional.ofNullable(d.holders().get(id)).filter(t -> towns.get(t).isPresent());
            Optional<UUID> now = FreeCityRules.holder(loyalty, was);
            if (!now.equals(was)) {
                d.setHolder(id, now.orElse(null));
                tellChange(server, c.get(), was, now);
            }
            now.flatMap(towns::get).ifPresent(t -> {
                var ledger = towns.ledger(t.id());
                for (Map.Entry<Resource, Long> e : FreeCityRules.tribute(c.get().level(), 0).entrySet())
                    ledger = ledger.receive(e.getKey(), e.getValue());
                towns.putLedger(t.id(), ledger);
            });
        }
    }

    static void tellChange(MinecraftServer server, RivalCity c, Optional<UUID> was, Optional<UUID> now) {
        TownSavedData towns = TownSavedData.get(server);
        Optional<Town> lost = was.flatMap(towns::get), won = now.flatMap(towns::get);
        won.ifPresent(t -> Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.free_cities.now_hold", c.name()));
        lost.ifPresent(t -> {
            if (won.isPresent())
                Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.DANGER, "civ.free_cities.lost_hold", won.get().name(), c.name());
            else
                Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.DANGER, "civ.free_cities.let_go", c.name(), FreeCityRules.HOLD_MIN);
        });
    }

    /** The line the Atlas card opens with for a free city. */
    public static String cardLine(MinecraftServer server, UUID city) {
        String who = holder(server, city).flatMap(TownSavedData.get(server)::get).map(Town::name).orElse("nobody");
        return "Free city, held by " + who + ". The town with the most loyalty here (at least " + FreeCityRules.HOLD_MIN
                + ") holds it and takes double tribute. It never joins anyone and doesn't count for the Spire.";
    }

    /** For tests: raises a pair's free cities now, even if the pair was tried before. */
    public static List<UUID> forTestsRaise(MinecraftServer server, Town a, Town b) {
        String key = FreeCityRules.pairKey(a.id(), b.id());
        Data.get(server).tried(key, false);
        return raise(server, a, b, key);
    }

    /** For tests: forgets a pair's free cities and the pair, so other tests see an untouched world. */
    public static void forTestsForget(MinecraftServer server, Town a, Town b) {
        Data d = Data.get(server);
        String key = FreeCityRules.pairKey(a.id(), b.id());
        for (UUID id : new ArrayList<>(d.cities().keySet()))
            if (key.equals(d.cities().get(id))) {
                d.forgetCity(id);
                RivalCityData.get(server).forgetCity(id);
            }
        d.tried(key, false);
    }

    /** Free cities (to the pair key that raised them), the pairs whose cities were tried, and each free city's holder. */
    public static final class Data extends WorldStore<Data.Book> {
        public static final String NAME = "primordia_free_cities";

        public record Book(Map<UUID, String> cities, Set<String> pairs, Map<UUID, UUID> holders) {
            static final Book EMPTY = new Book(Map.of(), Set.of(), Map.of());
        }

        private record Entry(UUID city, String pair, Optional<UUID> holder) {}

        private static final Codec<Entry> ENTRY = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("City").forGetter(Entry::city),
                WorldCodecs.field(Codec.STRING, "Pair", "").forGetter(Entry::pair),
                WorldCodecs.optional(WorldCodecs.UUID, "Holder").forGetter(Entry::holder)
        ).apply(i, Entry::new));

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(ENTRY), "Cities", List.of()).forGetter(b -> b.cities().entrySet().stream()
                        .map(e -> new Entry(e.getKey(), e.getValue(), Optional.ofNullable(b.holders().get(e.getKey())))).toList()),
                WorldCodecs.field(WorldCodecs.list(Codec.STRING), "Pairs", List.of()).forGetter(b -> List.copyOf(b.pairs()))
        ).apply(i, (entries, pairs) -> {
            Map<UUID, String> cities = new LinkedHashMap<>();
            Map<UUID, UUID> holders = new LinkedHashMap<>();
            for (Entry e : entries) {
                cities.put(e.city(), e.pair());
                e.holder().ifPresent(h -> holders.put(e.city(), h));
            }
            return new Book(Collections.unmodifiableMap(cities), Collections.unmodifiableSet(new LinkedHashSet<>(pairs)), Collections.unmodifiableMap(holders));
        }));

        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.FREE_CITIES, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        Map<UUID, String> cities() { return get().cities(); }

        Set<String> pairs() { return get().pairs(); }

        Map<UUID, UUID> holders() { return get().holders(); }

        void setHolder(UUID city, UUID town) {
            update(b -> java.util.Objects.equals(b.holders().get(city), town) ? b
                    : new Book(b.cities(), b.pairs(), town == null ? WorldCodecs.without(b.holders(), city) : WorldCodecs.with(b.holders(), city, town)));
        }

        void tried(String pair, boolean tried) {
            update(b -> {
                if (b.pairs().contains(pair) == tried) return b;
                Set<String> pairs = new LinkedHashSet<>(b.pairs());
                if (tried) pairs.add(pair);
                else pairs.remove(pair);
                return new Book(b.cities(), Collections.unmodifiableSet(pairs), b.holders());
            });
        }

        void addCity(UUID city, String pair) {
            update(b -> new Book(WorldCodecs.with(b.cities(), city, pair), b.pairs(), b.holders()));
        }

        void forgetCity(UUID city) {
            update(b -> new Book(WorldCodecs.without(b.cities(), city), b.pairs(), WorldCodecs.without(b.holders(), city)));
        }
    }
}

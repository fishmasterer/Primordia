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
import net.minecraft.world.level.saveddata.SavedData;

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
 * joins anyone. Each day the town with the fullest bar holds it ({@link FreeCityRules#holder}) and takes double
 * tribute. It counts for neither the Spire nor the won-city cap, and can't be besieged or absorbed.
 */
public final class FreeCities {
    private FreeCities() {}

    /** Whether a city is a free city. */
    public static boolean is(MinecraftServer server, UUID city) {
        return Data.get(server).cities.containsKey(city);
    }

    /** The free city raised under this key, if there is one. */
    static Optional<UUID> keyed(MinecraftServer server, String key) {
        for (Map.Entry<UUID, String> e : Data.get(server).cities.entrySet()) if (e.getValue().equals(key)) return Optional.of(e.getKey());
        return Optional.empty();
    }

    static void add(MinecraftServer server, UUID city, String key) {
        Data.get(server).cities.put(city, key);
        Data.get(server).setDirty();
    }

    static void forget(MinecraftServer server, UUID city) {
        Data d = Data.get(server);
        if (d.cities.remove(city) != null) d.setDirty();
        d.holders.remove(city);
        Doors.forget(server, city);
    }

    /** The town holding a free city now, if any. */
    public static Optional<UUID> holder(MinecraftServer server, UUID city) {
        return Optional.ofNullable(Data.get(server).holders.get(city));
    }

    /** All free cities. */
    public static Set<UUID> all(MinecraftServer server) {
        return Set.copyOf(Data.get(server).cities.keySet());
    }

    /** Raises the free cities for each pair of towns whose Halls are close enough and have none yet. */
    public static void ensure(MinecraftServer server) {
        List<Town> towns = new ArrayList<>(TownSavedData.get(server).all());
        Data d = Data.get(server);
        for (int i = 0; i < towns.size(); i++)
            for (int j = i + 1; j < towns.size(); j++) {
                Town a = towns.get(i), b = towns.get(j);
                if (!a.hall().dim().equals(b.hall().dim())) continue;
                if (!FreeCityRules.contested(RivalCityData.get(server).rings().usual(Math.hypot(a.hall().x() - b.hall().x(), a.hall().z() - b.hall().z())))) continue;
                String key = FreeCityRules.pairKey(a.id(), b.id());
                if (d.pairs.contains(key)) continue;
                raise(server, a, b, key);
            }
    }

    /** One pair's free cities: the first candidate sites that fit, up to {@link FreeCityRules#PER_PAIR}. Tried once. */
    static List<UUID> raise(MinecraftServer server, Town a, Town b, String key) {
        Data d = Data.get(server);
        d.pairs.add(key);
        d.setDirty();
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
            d.cities.put(c.id(), key);
            d.setDirty();
            made.add(c.id());
        }
        if (!made.isEmpty()) {
            String names = String.join(", ", made.stream().map(id -> data.get(id).map(RivalCity::name).orElse("?")).toList());
            List<UUID> both = new ArrayList<>(RivalCities.members(server, a));
            both.addAll(RivalCities.members(server, b));
            Notify.eventAll(server, both, "town", "civ.free_cities.raised", names, a.name(), b.name(), FreeCityRules.HOLD_MIN);
        }
        return made;
    }

    /** The day: each free city goes to the town with the fullest bar there, which takes its tribute. */
    public static void newDay(MinecraftServer server) {
        Data d = Data.get(server);
        RivalCityData data = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        for (UUID id : new ArrayList<>(d.cities.keySet())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty()) continue;
            Map<UUID, Integer> loyalty = new HashMap<>();
            for (CityStanding s : data.standingsOf(id))
                if (towns.get(s.town()).isPresent()) loyalty.put(s.town(), s.footing());
            Optional<UUID> was = Optional.ofNullable(d.holders.get(id)).filter(t -> towns.get(t).isPresent());
            Optional<UUID> now = FreeCityRules.holder(loyalty, was);
            if (!now.equals(was)) {
                d.setHolder(id, now.orElse(null));
                tellChange(server, c.get(), was, now);
            }
            now.flatMap(towns::get).ifPresent(t -> {
                for (Map.Entry<Resource, Long> e : FreeCityRules.tribute(c.get().level(), 0).entrySet())
                    dev.primordia.neoforge.civ.TownStores.add(server, t.id(), e.getKey(), e.getValue(), dev.primordia.core.money.MoneyRules.HELD_CITIES);
            });
        }
    }

    static void tellChange(MinecraftServer server, RivalCity c, Optional<UUID> was, Optional<UUID> now) {
        TownSavedData towns = TownSavedData.get(server);
        Optional<Town> lost = was.flatMap(towns::get), won = now.flatMap(towns::get);
        won.ifPresent(t -> Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.free_cities.now_hold", c.name()));
        lost.ifPresent(t -> {
            if (won.isPresent())
                Notify.alertAll(server, RivalCities.members(server, t), "civ.free_cities.lost_hold", won.get().name(), c.name());
            else
                Notify.alertAll(server, RivalCities.members(server, t), "civ.free_cities.let_go", c.name(), FreeCityRules.HOLD_MIN);
        });
    }

    /** The line the Atlas card opens with for a free city. */
    public static String cardLine(MinecraftServer server, UUID city) {
        String who = holder(server, city).flatMap(TownSavedData.get(server)::get).map(Town::name).orElse("nobody");
        return "Free city, held by " + who + ". The town with the fullest bar here (at least " + FreeCityRules.HOLD_MIN
                + ") holds it and takes double tribute. It never joins anyone and doesn't count for the Spire."
                + RivalCityData.get(server).get(city).filter(LowCities::is).map(c -> " " + LowCities.where(c)).orElse("");
    }

    /** For tests: a town holds a free city from now. */
    public static void forTestsHolder(MinecraftServer server, UUID city, UUID town) {
        Data.get(server).setHolder(city, town);
    }

    /** For tests: raises a pair's free cities now, even if the pair was tried before. */
    public static List<UUID> forTestsRaise(MinecraftServer server, Town a, Town b) {
        String key = FreeCityRules.pairKey(a.id(), b.id());
        Data.get(server).pairs.remove(key);
        return raise(server, a, b, key);
    }

    /** For tests: forgets a pair's free cities and the pair, so other tests see an untouched world. */
    public static void forTestsForget(MinecraftServer server, Town a, Town b) {
        Data d = Data.get(server);
        String key = FreeCityRules.pairKey(a.id(), b.id());
        for (UUID id : new ArrayList<>(d.cities.keySet()))
            if (key.equals(d.cities.get(id))) {
                d.cities.remove(id);
                d.holders.remove(id);
                RivalCityData.get(server).forgetCity(id);
            }
        d.pairs.remove(key);
        d.setDirty();
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_free_cities";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        /** Free city to the pair key that raised it. */
        final Map<UUID, String> cities = new LinkedHashMap<>();
        /** Pairs whose cities were tried. */
        final Set<String> pairs = new HashSet<>();
        /** Free city to its holder town. */
        final Map<UUID, UUID> holders = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        void setHolder(UUID city, UUID town) {
            if (town == null) holders.remove(city);
            else holders.put(city, town);
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag list = new ListTag();
            for (Map.Entry<UUID, String> e : cities.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("City", e.getKey());
                c.putString("Pair", e.getValue());
                UUID h = holders.get(e.getKey());
                if (h != null) c.putUUID("Holder", h);
                list.add(c);
            }
            tag.put("Cities", list);
            ListTag pairList = new ListTag();
            for (String p : pairs) pairList.add(StringTag.valueOf(p));
            tag.put("Pairs", pairList);
            return Versioned.stamp(tag, SaveFormats.FREE_CITIES);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.FREE_CITIES);
            Data d = new Data();
            for (Tag x : tag.getList("Cities", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) x;
                if (!c.hasUUID("City")) continue;
                d.cities.put(c.getUUID("City"), c.getString("Pair"));
                if (c.hasUUID("Holder")) d.holders.put(c.getUUID("City"), c.getUUID("Holder"));
            }
            for (Tag x : tag.getList("Pairs", Tag.TAG_STRING)) d.pairs.add(x.getAsString());
            return d;
        }
    }
}

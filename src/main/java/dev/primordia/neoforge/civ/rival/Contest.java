package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.ContestRules;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The peaceful contest of won cities (rival multiplayer design, step 6). Another town can court a city a town holds;
 * each of its bars stops at {@link ContestRules#CHALLENGE_CAP}, and if the fullest stays ahead of the holder's loyalty for
 * {@link ContestRules#OVERTAKE_DAYS} of the holder's online days, the city passes to it. Home cities are safe
 * ({@link ContestRules#safe}). At war the existing join rules apply instead.
 */
public final class Contest {
    private Contest() {}

    /** Whether another town holds this (non-free) city: {@code town}'s bars are capped. */
    public static boolean courtingHeld(MinecraftServer server, UUID city, UUID town) {
        return !FreeCities.is(server, city) && RivalCities.heldByAnother(server, city, town);
    }

    /** A town won a city: the first {@link ContestRules#FIRST_WINS_SAFE} are safe for good. */
    static void recordWin(MinecraftServer server, UUID town, UUID city) {
        if (castle(server, city)) return; // nobody courts a castle, so it needs no place among the safe ones
        Data d = Data.get(server);
        List<UUID> wins = firstWins(server, town);
        if (wins.size() < ContestRules.FIRST_WINS_SAFE && !wins.contains(city)) {
            List<UUID> next = new ArrayList<>(wins);
            next.add(city);
            d.firstWins.put(town, next);
            d.setDirty();
        }
    }

    private static boolean castle(MinecraftServer server, UUID id) {
        return RivalCityData.get(server).get(id).filter(RivalCity::castle).isPresent();
    }

    /** A town's first wins. A town with none recorded (a world from before the contest) takes its oldest holdings. */
    static List<UUID> firstWins(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        List<UUID> have = d.firstWins.get(town);
        if (have != null) return have;
        RivalCityData data = RivalCityData.get(server);
        List<CityStanding> held = new ArrayList<>();
        for (UUID id : data.citiesOf(town))
            data.existing(id, town).filter(CityStanding::holds).filter(s -> !FreeCities.is(server, id) && !castle(server, id)).ifPresent(held::add);
        held.sort(Comparator.comparingLong((CityStanding s) -> s.held().orElseThrow().since()).thenComparing(CityStanding::city));
        List<UUID> seeded = new ArrayList<>();
        for (CityStanding s : held) if (seeded.size() < ContestRules.FIRST_WINS_SAFE) seeded.add(s.city());
        d.firstWins.put(town, seeded);
        d.setDirty();
        return seeded;
    }

    /** Whether the holder's city is safe from the contest. */
    public static boolean safe(MinecraftServer server, RivalCity c, Town holder, CityStanding.Held h) {
        double d = c.dim().equals(holder.hall().dim()) ? c.distanceTo(holder.hall().x(), holder.hall().z()) : Double.MAX_VALUE;
        return ContestRules.safe(d, h.kind() == HeldKind.CHARTERED || RivalCityData.get(server).isCharter(c.id()),
                firstWins(server, holder.id()).contains(c.id()));
    }

    /** The day: each contested city's challenger gains a day, falls back, or wins the city over. */
    public static void newDay(MinecraftServer server) {
        RivalCityData data = RivalCityData.get(server);
        TownSavedData towns = TownSavedData.get(server);
        Data d = Data.get(server);
        for (RivalCity c : data.all()) {
            if (FreeCities.is(server, c.id())) continue;
            CityStanding holding = null;
            Map<UUID, Integer> loyalty = new HashMap<>();
            for (CityStanding s : data.standingsOf(c.id())) {
                if (towns.get(s.town()).isEmpty()) continue;
                loyalty.put(s.town(), s.footing()); // the holder's loyalty against each other town's fullest bar
                if (s.holds() && holding == null) holding = s;
            }
            Optional<ContestRules.Lead> was = Optional.ofNullable(d.leads.get(c.id()));
            if (holding == null) { if (was.isPresent()) d.setLead(c.id(), null); continue; }
            Town holder = towns.get(holding.town()).orElseThrow();
            if (safe(server, c, holder, holding.held().orElseThrow())) { if (was.isPresent()) d.setLead(c.id(), null); continue; }
            // A challenger at war with the holder uses the war rules, not this.
            Optional<UUID> ahead = ContestRules.challenger(loyalty, holder.id())
                    .filter(t -> !dev.primordia.neoforge.faction.Relations.atWar(server,
                            dev.primordia.core.faction.Side.town(t), dev.primordia.core.faction.Side.town(holder.id())));
            ContestRules.Step step = ContestRules.day(was, ahead, towns.onlineDays(holder.id()));
            d.setLead(c.id(), step.lead().orElse(null));
            List<UUID> holders = RivalCities.members(server, holder);
            switch (step.outcome()) {
                case NEW -> {
                    Town by = towns.get(ahead.get()).orElseThrow();
                    Notify.alertAll(server, holders, "civ.contest.passed", by.name(), c.name(), step.daysLeft());
                    Notify.eventAll(server, RivalCities.members(server, by), "town", "civ.contest.ahead", c.name(), holder.name(), step.daysLeft());
                }
                case STILL -> towns.get(ahead.get()).ifPresent(by ->
                        Notify.alertAll(server, holders, "civ.contest.still_ahead", by.name(), c.name(), step.daysLeft()));
                case CLEARED -> Notify.newsAll(server, holders, Notify.Tone.NOTE, "civ.contest.fell_back", c.name());
                case PASSES -> {
                    UUID by = was.orElseThrow().challenger();
                    String byName = towns.get(by).map(Town::name).orElse("another town");
                    RivalCities.leave(server, c.id(), holder.id(), holding.loyalty(), "won over by " + byName, by, data.race(c.id()).bars(by).lead());
                    RivalCities.join(server, c.id(), by, HeldKind.JOINED, loyalty.getOrDefault(by, ContestRules.CHALLENGE_CAP));
                }
                default -> {}
            }
        }
    }

    /** For tests: the lead on a city now, if any. */
    public static Optional<ContestRules.Lead> lead(MinecraftServer server, UUID city) {
        return Optional.ofNullable(Data.get(server).leads.get(city));
    }

    /** For tests: forgets a town's recorded first wins. */
    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data.get(server).firstWins.remove(town);
        Data.get(server).leads.values().removeIf(l -> l.challenger().equals(town));
        Data.get(server).setDirty();
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_city_contests";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        final Map<UUID, ContestRules.Lead> leads = new HashMap<>();
        final Map<UUID, List<UUID>> firstWins = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        void setLead(UUID city, ContestRules.Lead lead) {
            if (java.util.Objects.equals(leads.get(city), lead)) return;
            if (lead == null) leads.remove(city);
            else leads.put(city, lead);
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            for (Map.Entry<UUID, ContestRules.Lead> e : leads.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("City", e.getKey());
                c.putUUID("By", e.getValue().challenger());
                c.putLong("Since", e.getValue().since());
                l.add(c);
            }
            tag.put("Leads", l);
            ListTag w = new ListTag();
            for (Map.Entry<UUID, List<UUID>> e : firstWins.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Town", e.getKey());
                ListTag cities = new ListTag();
                for (UUID id : e.getValue()) {
                    CompoundTag x = new CompoundTag();
                    x.putUUID("City", id);
                    cities.add(x);
                }
                c.put("Cities", cities);
                w.add(c);
            }
            tag.put("FirstWins", w);
            return Versioned.stamp(tag, SaveFormats.CITY_CONTESTS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.CITY_CONTESTS);
            Data d = new Data();
            for (Tag t : tag.getList("Leads", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                if (c.hasUUID("City") && c.hasUUID("By")) d.leads.put(c.getUUID("City"), new ContestRules.Lead(c.getUUID("By"), c.getLong("Since")));
            }
            for (Tag t : tag.getList("FirstWins", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                if (!c.hasUUID("Town")) continue;
                List<UUID> cities = new ArrayList<>();
                for (Tag x : c.getList("Cities", Tag.TAG_COMPOUND))
                    if (((CompoundTag) x).hasUUID("City")) cities.add(((CompoundTag) x).getUUID("City"));
                d.firstWins.put(c.getUUID("Town"), cities);
            }
            return d;
        }
    }
}

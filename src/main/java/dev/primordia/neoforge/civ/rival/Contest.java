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
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The peaceful contest of won cities (rival multiplayer design, step 6). Another town can court a city a town holds;
 * its loyalty stops at {@link ContestRules#CHALLENGE_CAP}, and if it stays ahead of the holder's loyalty for
 * {@link ContestRules#OVERTAKE_DAYS} of the holder's online days, the city passes to it. Home cities are safe
 * ({@link ContestRules#safe}). At war the existing join rules apply instead.
 */
public final class Contest {
    private Contest() {}

    /** Whether another town, not at war with {@code town}, holds this (non-free) city: {@code town}'s loyalty is capped. */
    public static boolean courtingHeld(MinecraftServer server, UUID city, UUID town) {
        return !FreeCities.is(server, city) && RivalCities.heldByAnotherNotAtWar(server, city, town);
    }

    /** A town won a city: the first {@link ContestRules#FIRST_WINS_SAFE} are safe for good. */
    static void recordWin(MinecraftServer server, UUID town, UUID city) {
        Data d = Data.get(server);
        List<UUID> wins = firstWins(server, town);
        if (wins.size() < ContestRules.FIRST_WINS_SAFE && !wins.contains(city)) {
            List<UUID> next = new ArrayList<>(wins);
            next.add(city);
            d.setFirstWins(town, next);
        }
    }

    /** A town's first wins. A town with none recorded (a world from before the contest) takes its oldest holdings. */
    static List<UUID> firstWins(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        List<UUID> have = d.firstWins().get(town);
        if (have != null) return have;
        RivalCityData data = RivalCityData.get(server);
        List<CityStanding> held = new ArrayList<>();
        for (UUID id : data.citiesOf(town))
            data.existing(id, town).filter(CityStanding::holds).filter(s -> !FreeCities.is(server, id)).ifPresent(held::add);
        held.sort(Comparator.comparingLong((CityStanding s) -> s.held().orElseThrow().since()).thenComparing(CityStanding::city));
        List<UUID> seeded = new ArrayList<>();
        for (CityStanding s : held) if (seeded.size() < ContestRules.FIRST_WINS_SAFE) seeded.add(s.city());
        d.setFirstWins(town, seeded);
        return d.firstWins().get(town);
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
                loyalty.put(s.town(), s.loyalty());
                if (s.holds() && holding == null) holding = s;
            }
            Optional<ContestRules.Lead> was = Optional.ofNullable(d.leads().get(c.id()));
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
                    Notify.chatAll(server, holders, Notify.Tone.DANGER, "civ.contest.passed", by.name(), c.name(), step.daysLeft());
                    Notify.chatAll(server, RivalCities.members(server, by), Notify.Tone.NEWS, "civ.contest.ahead", c.name(), holder.name(), step.daysLeft());
                }
                case STILL -> towns.get(ahead.get()).ifPresent(by ->
                        Notify.chatAll(server, holders, Notify.Tone.DANGER, "civ.contest.still_ahead", by.name(), c.name(), step.daysLeft()));
                case CLEARED -> Notify.chatAll(server, holders, Notify.Tone.NOTE, "civ.contest.fell_back", c.name());
                case PASSES -> {
                    UUID by = was.orElseThrow().challenger();
                    String byName = towns.get(by).map(Town::name).orElse("another town");
                    RivalCities.leave(server, c.id(), holder.id(), holding.loyalty(), "won over by " + byName);
                    RivalCities.join(server, c.id(), by, HeldKind.JOINED, loyalty.getOrDefault(by, ContestRules.CHALLENGE_CAP));
                }
                default -> {}
            }
        }
    }

    /** For tests: the lead on a city now, if any. */
    public static Optional<ContestRules.Lead> lead(MinecraftServer server, UUID city) {
        return Optional.ofNullable(Data.get(server).leads().get(city));
    }

    /** For tests: forgets a town's recorded first wins. */
    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data.get(server).forget(town);
    }

    /** Each city's lead (who is ahead of its holder, since when) and each town's first wins. */
    public static final class Data extends WorldStore<Data.Book> {
        public static final String NAME = "primordia_city_contests";

        public record Book(Map<UUID, ContestRules.Lead> leads, Map<UUID, List<UUID>> firstWins) {
            static final Book EMPTY = new Book(Map.of(), Map.of());
        }

        private static final Codec<UUID> CITY = RecordCodecBuilder.create(i -> i.group(WorldCodecs.UUID.fieldOf("City").forGetter(u -> u)).apply(i, u -> u));

        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.keyed(WorldCodecs.UUID.fieldOf("City"), RecordCodecBuilder.<ContestRules.Lead>mapCodec(l -> l.group(
                        WorldCodecs.UUID.fieldOf("By").forGetter(ContestRules.Lead::challenger),
                        WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(ContestRules.Lead::since)
                ).apply(l, ContestRules.Lead::new))), "Leads", Map.of()).forGetter(Book::leads),
                WorldCodecs.field(WorldCodecs.keyed(WorldCodecs.UUID.fieldOf("Town"),
                        WorldCodecs.field(WorldCodecs.list(CITY), "Cities", List.of())), "FirstWins", Map.of()).forGetter(Book::firstWins)
        ).apply(i, Book::new));

        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.CITY_CONTESTS, CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book book) {
            super(KIND, book);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }

        Map<UUID, ContestRules.Lead> leads() {
            return get().leads();
        }

        Map<UUID, List<UUID>> firstWins() {
            return get().firstWins();
        }

        void setLead(UUID city, ContestRules.Lead lead) {
            update(b -> java.util.Objects.equals(b.leads().get(city), lead) ? b
                    : new Book(lead == null ? WorldCodecs.without(b.leads(), city) : WorldCodecs.with(b.leads(), city, lead), b.firstWins()));
        }

        void setFirstWins(UUID town, List<UUID> cities) {
            update(b -> new Book(b.leads(), cities == null ? WorldCodecs.without(b.firstWins(), town) : WorldCodecs.with(b.firstWins(), town, List.copyOf(cities))));
        }

        void forget(UUID town) {
            update(b -> {
                Map<UUID, ContestRules.Lead> leads = new java.util.LinkedHashMap<>(b.leads());
                leads.values().removeIf(l -> l.challenger().equals(town));
                return leads.size() == b.leads().size() && !b.firstWins().containsKey(town) ? b
                        : new Book(java.util.Collections.unmodifiableMap(leads), WorldCodecs.without(b.firstWins(), town));
            });
        }
    }
}

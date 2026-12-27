package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.family.Family;
import dev.primordia.core.civ.family.Favour;
import dev.primordia.core.civ.family.Step;
import dev.primordia.core.civ.family.Street;
import dev.primordia.core.civ.family.Trade;
import dev.primordia.core.civ.family.Want;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The family of each of a town's Houses, saved by the House's plot, those on their way to the town, and
 * those each city offers it ({@link Family}, docs/town-families.md). Who its members are is on the members ({@link Homes}): everyone of the town's
 * own who lives in the House.
 */
public final class Households {
    private Households() {}

    /**
     * What one city offers this town.
     *
     * @param day      the town's day it was last looked at, or -1
     * @param families those it can spare now
     * @param sold     how many it sold the town that day
     * @param order    the most the town pays for one each day without being asked, or 0
     */
    public record Market(long day, List<Family> families, int sold, int order) {
        static final Market NONE = new Market(-1, List.of(), 0, 0);

        public Market {
            families = List.copyOf(families);
        }

        /** After one of them was sold. */
        Market without(Family f) {
            return new Market(day, families.stream().filter(x -> !x.equals(f)).toList(), sold + 1, order);
        }

        Market withOrder(int most) {
            return new Market(day, families, sold, most);
        }
    }

    /** A family that was paid for, and the game time it reaches the town. */
    public record Coming(Family family, long at) {}

    /** @param cities what each city offers, by its id */
    public record Of(Map<String, Family> homes, List<Coming> coming, Map<UUID, Market> cities) {
        static final Of NONE = new Of(Map.of(), List.of(), Map.of());

        public Of {
            homes = Map.copyOf(homes);
            coming = List.copyOf(coming);
            cities = Map.copyOf(cities);
        }

        public Of with(String plot, Family f) {
            return new Of(WorldCodecs.with(homes, plot, f), coming, cities);
        }

        Of without(String plot) {
            return homes.containsKey(plot) ? new Of(WorldCodecs.without(homes, plot), coming, cities) : this;
        }

        Of with(Coming c) {
            List<Coming> all = new ArrayList<>(coming);
            all.add(c);
            return new Of(homes, all, cities);
        }

        Of without(Coming c) {
            return new Of(homes, coming.stream().filter(x -> !x.equals(c)).toList(), cities);
        }

        Of with(UUID city, Market m) {
            return new Of(homes, coming, WorldCodecs.with(cities, city, m));
        }

        public Market market(UUID city) {
            return cities.getOrDefault(city, Market.NONE);
        }

        /** The names of families that don't live here yet. */
        Set<HouseNames.Name> away() {
            Set<HouseNames.Name> out = new HashSet<>();
            coming.forEach(c -> out.add(c.family().name()));
            cities.values().forEach(m -> m.families().forEach(f -> out.add(f.name())));
            return out;
        }

        /** The names already in use. */
        Set<HouseNames.Name> names() {
            Set<HouseNames.Name> out = away();
            homes.values().forEach(f -> out.add(f.name()));
            return out;
        }
    }

    record Kept(Map<UUID, Of> towns) {
        private static final Codec<Favour.Ask> ASK = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byId(Favour::byId, Favour::id, "favour").fieldOf("Kind").forGetter(Favour.Ask::kind),
                WorldCodecs.field(Codec.INT, "Days", 0).forGetter(Favour.Ask::days),
                WorldCodecs.field(Codec.INT, "Progress", 0).forGetter(Favour.Ask::progress),
                WorldCodecs.field(Codec.STRING, "Crew", "").forGetter(Favour.Ask::crew)
        ).apply(i, Favour.Ask::new));
        private static final Codec<Family> FAMILY = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byId(Trade::byJob, (Trade t) -> t.job, "trade").fieldOf("Trade").forGetter(Family::trade),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.byId(Want::byId, Want::id, "want")), "Wants", List.<Want>of()).forGetter(Family::wants),
                WorldCodecs.field(WorldCodecs.byName(Step.class), "Step", Step.NEW).forGetter(Family::step),
                WorldCodecs.field(Codec.INT, "Days", 0).forGetter(Family::days),
                Codec.STRING.fieldOf("Name").forGetter(f -> f.name().word()),
                WorldCodecs.field(Codec.INT, "Nth", 1).forGetter(f -> f.name().nth()),
                WorldCodecs.optional(WorldCodecs.UUID_TEXT, "City").forGetter(Family::city),
                WorldCodecs.flag("Young").forGetter(Family::young),
                WorldCodecs.flag("Owed").forGetter(Family::owed),
                WorldCodecs.optional(ASK, "Ask").forGetter(Family::ask),
                WorldCodecs.flag("Unwilling").forGetter(Family::unwilling)
        ).apply(i, (trade, wants, step, days, word, nth, city, young, owed, ask, unwilling) -> new Family(trade, wants, step, days, new HouseNames.Name(word, nth), city, young, owed, ask, unwilling)));
        private static final Codec<Coming> COMING = RecordCodecBuilder.create(i -> i.group(
                FAMILY.fieldOf("Family").forGetter(Coming::family),
                WorldCodecs.field(Codec.LONG, "At", 0L).forGetter(Coming::at)
        ).apply(i, Coming::new));
        private static final Codec<Market> MARKET = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(Codec.LONG, "Day", -1L).forGetter(Market::day),
                WorldCodecs.field(WorldCodecs.list(FAMILY), "Families", List.<Family>of()).forGetter(Market::families),
                WorldCodecs.field(Codec.INT, "Sold", 0).forGetter(Market::sold),
                WorldCodecs.field(Codec.INT, "Order", 0).forGetter(Market::order)
        ).apply(i, Market::new));
        private static final Codec<Of> TOWN = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, FAMILY), "Homes", Map.<String, Family>of()).forGetter(Of::homes),
                WorldCodecs.field(WorldCodecs.list(COMING), "Coming", List.<Coming>of()).forGetter(Of::coming),
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, MARKET), "Cities", Map.<UUID, Market>of()).forGetter(Of::cities)
        ).apply(i, Of::new));
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, TOWN), "Towns", Map.<UUID, Of>of()).forGetter(Kept::towns)
        ).apply(i, Kept::new));
    }

    public static final class Data extends WorldStore<Kept> {
        public static final String NAME = "primordia_town_families";
        public static final Kind<Kept, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_FAMILIES, Kept.CODEC, () -> new Kept(Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Kept k) {
            super(KIND, k);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- reading ----------------------------------------------------------------------------------------------------

    public static Of of(MinecraftServer server, UUID town) {
        return Data.get(server).get().towns().getOrDefault(town, Of.NONE);
    }

    public static void update(MinecraftServer server, UUID town, UnaryOperator<Of> change) {
        Of was = of(server, town), now = change.apply(was);
        if (!now.equals(was)) Data.get(server).update(k -> new Kept(WorldCodecs.with(k.towns(), town, now)));
    }

    public static void forget(MinecraftServer server, UUID town) {
        if (Data.get(server).get().towns().containsKey(town)) Data.get(server).update(k -> new Kept(WorldCodecs.without(k.towns(), town)));
    }

    /** The town's families by plot, in the order their Houses were placed. */
    static Map<String, Family> inOrder(MinecraftServer server, UUID town) {
        Map<String, Family> homes = of(server, town).homes(), out = new LinkedHashMap<>();
        if (!homes.isEmpty()) for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town)) {
            Family f = b.kind() == TownBuilding.HOUSE ? homes.get(b.plot().key()) : null;
            if (f != null) out.put(b.plot().key(), f);
        }
        return out;
    }

    /** The plots of the families that give a help now. */
    static List<String> helping(MinecraftServer server, UUID town, Trade.Help help) {
        Map<String, Family> all = inOrder(server, town);
        return Family.helping(all.entrySet()).stream().filter(p -> all.get(p).trade().help == help).toList();
    }

    /** Whether this member's family gives a help now. */
    public static boolean helps(MinecraftServer server, Tribe t, UUID member, Trade.Help help) {
        String home = t.find(member).filter(TribeMember::kin).map(TribeMember::home).orElse("");
        return !home.isEmpty() && helping(server, t.id(), help).contains(home);
    }

    /** How many members eat at home and take nothing from the store. */
    public static int fed(MinecraftServer server, Tribe t) {
        List<String> homes = helping(server, t.id(), Trade.Help.FEED);
        return homes.isEmpty() ? 0 : (int) t.members().stream().filter(m -> homes.contains(m.home())).count();
    }

    /** The job a member is gifted at because of its family, or "". */
    public static String gift(MinecraftServer server, Tribe t, UUID member) {
        Optional<TribeMember> m = t.find(member).filter(x -> x.kin() && !x.home().isEmpty());
        return m.map(x -> of(server, t.id()).homes().get(x.home())).filter(f -> f.step().atLeast(Step.SETTLED)).map(f -> f.trade().job).orElse("");
    }

    /** Whether this citizen's family was taken by force and hasn't settled yet. */
    public static boolean unwilling(MinecraftServer server, UUID town, TribeMember m) {
        if (!m.kin() || m.home().isEmpty()) return false;
        Family f = of(server, town).homes().get(m.home());
        return f != null && f.unwilling();
    }

    /** How many of a town's families are. */
    static int unwilling(MinecraftServer server, UUID town) {
        return (int) of(server, town).homes().values().stream().filter(Family::unwilling).count();
    }

    /** What a family with this trade has, or would have, round the House on {@code plot}. */
    static Street street(MinecraftServer server, Town t, CityPlan.Plot plot, Trade trade) {
        Map<String, Trade> trades = new HashMap<>();
        of(server, t.id()).homes().forEach((p, f) -> trades.put(p, f.trade()));
        boolean friend = TribeSavedData.get(server).get(t.id()).stream().flatMap(x -> x.members().stream()).anyMatch(m -> !m.kin() && m.home().equals(plot.key()));
        return Street.of(TownSavedData.get(server).buildings(t.id()), plot, friend, trades, trade);
    }

    // ---- keeping up with the Houses ------------------------------------------------------------------------------------

    /**
     * Puts the families right with who lives where: a House lived in by the town's own gets a family, one they all left has
     * none, and a family whose House was taken down moves into an empty one that holds it.
     */
    public static void settle(MinecraftServer server, Town t) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> tribe = data.get(t.id());
        if (tribe.isEmpty()) return;
        Set<String> standing = new HashSet<>(); // being rebuilt or raised, a House is still theirs
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(t.id())) if (b.kind() == TownBuilding.HOUSE) standing.add(b.plot().key());
        for (String plot : List.copyOf(of(server, t.id()).homes().keySet())) {
            List<TribeMember> living = tribe.get().members().stream().filter(m -> m.home().equals(plot)).toList();
            if (living.stream().noneMatch(TribeMember::kin)) update(server, t.id(), o -> o.without(plot));
            else if (!standing.contains(plot))
                Homes.of(server, t.id()).stream().filter(h -> h.living().isEmpty() && h.places() >= living.size()).findFirst().ifPresent(h -> moved(server, t.id(), plot, h.plot()));
        }
        List<Homes.House> houses = Homes.of(server, t.id());
        for (int i = 0; i < houses.size(); i++) {
            Homes.House h = houses.get(i);
            List<TribeMember> kin = h.living().stream().filter(TribeMember::kin).toList();
            if (kin.isEmpty() || of(server, t.id()).homes().containsKey(h.plot())) continue;
            // Lived in before families had a trade: they keep the name their House goes by, and the work most of them do.
            Random r = new Random(t.id().getLeastSignificantBits() ^ h.plot().hashCode() * 0x9E3779B97F4A7C15L);
            HouseNames.Name name = names(server, t.id(), houses).get(i);
            Family f = Family.tradeOf(kin.stream().map(TribeMember::role).toList()).map(trade -> Family.of(trade, r, name, Optional.empty()))
                    .orElseGet(() -> Family.roll(r, tribe.get().copy().diet(), name, Optional.empty()));
            update(server, t.id(), o -> o.with(h.plot(), f));
        }
    }

    /** What each of these Houses goes by. */
    static List<HouseNames.Name> names(MinecraftServer server, UUID town, List<Homes.House> houses) {
        Map<String, HouseNames.Name> kept = new HashMap<>();
        Of o = of(server, town);
        o.homes().forEach((plot, f) -> kept.put(plot, f.name()));
        o.away().forEach(n -> kept.put("away:" + n, n)); // theirs already, so no House takes it
        return HouseNames.of(houses.stream().map(Homes.House::plot).toList(), kept);
    }

    /** Everyone on a plot, and their family, now lives on another: their House was moved there, or they were. The two swap where both are lived in. */
    static void moved(MinecraftServer server, UUID town, String from, String to) {
        if (from.equals(to)) return;
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(town);
        if (t.isEmpty()) return;
        Tribe after = t.get();
        List<TribeMember> here = new ArrayList<>(), there = new ArrayList<>();
        for (TribeMember m : t.get().members()) {
            if (m.home().equals(from)) here.add(m);
            if (m.home().equals(to)) there.add(m);
        }
        for (TribeMember m : here) after = after.withHome(m.id(), to);
        for (TribeMember m : there) after = after.withHome(m.id(), from);
        if (after != t.get()) data.put(after);
        update(server, town, o -> {
            Family a = o.homes().get(from), b = o.homes().get(to);
            Of out = o.without(from).without(to);
            if (a != null) out = out.with(to, a);
            if (b != null) out = out.with(from, b);
            return out;
        });
    }

    /** Moves everyone of one House into another, whose people, if any, take theirs. False when either is too small for that. */
    public static boolean swap(MinecraftServer server, UUID town, String from, String to) {
        List<Homes.House> houses = Homes.of(server, town);
        Optional<Homes.House> a = houses.stream().filter(h -> h.plot().equals(from)).findFirst(), b = houses.stream().filter(h -> h.plot().equals(to)).findFirst();
        if (a.isEmpty() || b.isEmpty() || a.get().living().size() > b.get().places() || b.get().living().size() > a.get().places()) return false;
        moved(server, town, from, to);
        return true;
    }
}

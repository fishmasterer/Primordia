package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.roam.CaravanBody;
import dev.primordia.core.civ.roam.CaravanRules;
import dev.primordia.core.civ.roam.CaravanRules.Cargo;
import dev.primordia.core.civ.roam.CaravanRules.Norm;
import dev.primordia.core.civ.roam.CaravanRules.Shelf;
import dev.primordia.core.civ.roam.CaravanRules.Stop;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.BodyGoods;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What caravans do at the cities they come to (docs/roaming-parties.md, rules in {@link CaravanRules}): they sell, buy, and choose
 * where to go next. Where each is on the road is a {@link Roamer}'s matter; its goods and money are kept with the markets.
 */
public final class Caravans {
    private Caravans() {}

    /**
     * Whose caravan it is, if it is a player's ({@link PlayerCaravans}).
     *
     * @param ending its owner called it in: it goes to a city near by and is no more
     * @param own    how much of the player's own money is still in it, before the world's scale: what it brings beyond that is earned
     */
    public record Owner(UUID player, UUID hero, boolean large, boolean ending, double own) {}

    /** A caravan's goods, its money before the world's scale, the tick it was last at home, and its owner if that is a player. */
    public record Trade(Map<String, Integer> crates, double money, long home, Optional<Owner> owner) {
        public Trade {
            crates = Map.copyOf(crates);
        }

        Trade(Map<String, Integer> crates, double money, long home) {
            this(crates, money, home, Optional.empty());
        }

        /** The crates a caravan of its size usually carries, before whose bodies carry them. */
        int room() {
            return CaravanRules.room(owner.filter(Owner::large).isPresent());
        }

        Trade withMoney(double m) {
            return new Trade(crates, Math.max(0, m), home, owner);
        }

        static Trade fresh(long now) {
            return new Trade(Map.of(), CaravanRules.START, now);
        }

        Cargo cargo(CaravanBody by) {
            return new Cargo(crates, money, CaravanRules.START, by.room(room()));
        }

        Trade with(String item, int by, double money) {
            Map<String, Integer> next = new TreeMap<>(crates);
            next.merge(item, by, Integer::sum);
            next.values().removeIf(n -> n <= 0);
            return new Trade(next, Math.max(0, money), home, owner);
        }

        /** The good it has the most crates of. */
        public Optional<String> most() {
            return new TreeMap<>(crates).entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey);
        }
    }

    /** Whether a city's goods travel by caravans that choose their road. Those of the sea, the air and the deep still send a day's load ({@link Markets#send}). */
    static boolean serves(MinecraftServer server, RivalCity c) {
        return Roamers.enabled() && c.dwelling().buildable();
    }

    /** Whether a city may own a caravan. */
    public static boolean owns(MinecraftServer server, RivalCity c) {
        return serves(server, c) && RivalCityData.get(server).onMap(c) && !EarlyCities.asleep(server, c.id()) && RivalCities.level(server, c.dim()).isPresent();
    }

    public static Trade trade(MinecraftServer server, UUID caravan) {
        return Markets.Data.get(server).caravans().getOrDefault(caravan, Trade.fresh(WorldClock.now(server)));
    }

    // ---- whose body carries it -------------------------------------------------------------------------------------

    private record Known(long day, CaravanBody body) {}

    private static final ServerScoped<Map<UUID, Known>> BODIES = ServerScoped.of(HashMap::new); // memory-only: worked out again from the bodies that walk with each caravan, once a day

    /** The body of those who walk with a player's caravan: that of their town's workers. Empty for a city's, whose own people do. */
    public static Optional<Genome> workers(MinecraftServer server, UUID caravan) {
        return trade(server, caravan).owner().flatMap(o -> RivalCities.townOf(server, o.player())).flatMap(t -> BodyGoods.worker(server, t.id()));
    }

    /** What the bodies that walk with a caravan make of it ({@link CaravanBody}). A tribe's cart is as any other. */
    public static CaravanBody body(MinecraftServer server, Roamer r) {
        if (!r.caravan() || CityPeople.plain(r.city()) && trade(server, r.id()).owner().isEmpty()) return CaravanBody.USUAL;
        long today = WorldClock.day(server);
        Known k = BODIES.get().get(r.id());
        if (k == null || k.day() != today) BODIES.get().put(r.id(), k = new Known(today, workers(server, r.id())
                .or(() -> trade(server, r.id()).owner().isPresent() ? Optional.empty() : RivalCityData.get(server).get(r.city()).flatMap(c -> SpeciesRegistry.get(server).find(c.species())).map(s -> s.body()))
                .map(g -> CaravanBody.of(g, PartDataLoader.INSTANCE)).orElse(CaravanBody.USUAL)));
        return k.body();
    }

    /** The same as it was last worked out, for who has no server at hand. */
    public static CaravanBody bodyNow(UUID caravan) {
        Known k = BODIES.get().get(caravan);
        return k == null ? CaravanBody.USUAL : k.body();
    }

    static void keep(MinecraftServer server, UUID caravan, Trade t) {
        Markets.Data.get(server).caravans().put(caravan, t);
        Markets.Data.get(server).setDirty();
    }

    /** Forgets the goods of every caravan that isn't on the roads any more. */
    public static void only(MinecraftServer server, java.util.Collection<UUID> out) {
        BODIES.get().keySet().retainAll(out);
        if (Markets.Data.get(server).caravans().keySet().retainAll(out)) Markets.Data.get(server).setDirty();
    }

    /** At dawn each caravan's owner takes a share of what it made ({@link CaravanRules#pays}). A player's has its wages to pay too. */
    public static void dawn(MinecraftServer server, java.util.Collection<Roamer> out) {
        Map<UUID, Roamer> by = new HashMap<>();
        for (Roamer r : out) by.put(r.id(), r);
        Markets.Data.get(server).caravans().replaceAll((id, t) -> t.owner().isPresent() ? PlayerCaravans.dawn(server, by.get(id), t) : t.withMoney(t.money() - CaravanRules.pays(t.money())));
        Markets.Data.get(server).setDirty();
    }

    // ---- prices as a caravan sees them ------------------------------------------------------------------------------

    private record Norms(long day, Map<String, Norm> of) {}

    private static final ServerScoped<Map<String, Norms>> NORMS = ServerScoped.of(HashMap::new); // memory-only: each world's average prices, worked out again each day

    /** The goods of a city, each with its price, before the keeper's cut and the world's scale. */
    private static Map<String, Shelf> shelves(MinecraftServer server, RivalCity c) {
        CityMarket m = CityMarket.of(server, c, null);
        Map<String, Shelf> out = new TreeMap<>();
        for (String item : RivalCityRules.GOODS) {
            CityGoods.Good g = m.good(item);
            double usual = CityGoods.worth(item);
            out.put(item, new Shelf(g.ratioAt(0), usual, g.stock(), CityGoods.uses(c.citizens()) * CityPeople.needs(server, c).uses(item) * usual));
        }
        return out;
    }

    private static Map<String, Norm> norms(MinecraftServer server, String dim) {
        long today = WorldClock.day(server);
        Norms n = NORMS.get().get(dim);
        if (n == null || n.day() != today) {
            n = new Norms(today, CaravanRules.norms(RivalCityData.get(server).all().stream().filter(c -> c.dim().equals(dim) && owns(server, c)).map(c -> shelves(server, c)).toList()));
            NORMS.get().put(dim, n);
        }
        return n.of();
    }

    // ---- in a city --------------------------------------------------------------------------------------------------

    /** It has come to a city: it sells what is dear there, for up to half of what the keeper has. */
    public static void arrive(MinecraftServer server, Roamer r, RivalCity c) {
        Trade t = trade(server, r.id());
        if (c.id().equals(r.city())) t = new Trade(t.crates(), t.money(), WorldClock.now(server), t.owner());
        Map<String, Norm> norms = norms(server, c.dim());
        CityMarket m = CityMarket.of(server, c, null);
        double scale = (double) Markets.full(c) / CityGoods.purse(c.level()), spare = scale <= 0 ? 0 : Markets.purse(server, c) / scale * (1 - CaravanRules.LEAVES), paid = 0;
        Map<String, Shelf> here = shelves(server, c);
        for (String item : new TreeMap<>(t.crates()).keySet()) {
            Shelf s = here.get(item);
            Norm n = norms.get(item);
            if (s == null || n == null) continue;
            double takes = CaravanRules.sells(t.cargo(body(server, r)), item, s, n), got = 0;
            CityGoods.Good g = m.good(item);
            int sold = 0;
            for (int has = t.crates().get(item); sold < has; sold++) {
                double price = s.usual() * g.ratioAt(sold + 0.5) / (1 + g.markUp());
                if (got + price > takes || paid + got + price > spare) break;
                got += price;
            }
            if (sold == 0) continue;
            m.moved(item, sold);
            paid += got;
            t = t.with(item, -sold, t.money() + got);
        }
        if (paid > 0) Markets.pay(server, c, -(int) Math.round(paid * scale));
        keep(server, r.id(), t);
        TradeAgreements.visited(server, r, c);
    }

    /** Just before it leaves a city it buys what is cheap there, best first. */
    public static void buy(MinecraftServer server, Roamer r, RivalCity c) {
        Trade t = trade(server, r.id());
        Map<String, Norm> norms = norms(server, c.dim());
        CityMarket m = CityMarket.of(server, c, null);
        Map<String, Shelf> here = shelves(server, c);
        double scale = (double) Markets.full(c) / CityGoods.purse(c.level()), paid = 0;
        CaravanBody by = body(server, r);
        for (String item : CaravanRules.picks(t.cargo(by), here, norms)) {
            Shelf s = here.get(item);
            double most = CaravanRules.spends(t.cargo(by), item, s, norms.get(item)), cost = 0;
            CityGoods.Good g = m.good(item);
            int n = 0;
            for (int room = by.room(t.room()) - t.cargo(by).count(); n < room && g.whole() - n > 1; n++) { // never a city's last crate
                double price = s.usual() * g.ratioAt(-n - 0.5) * (1 + g.markUp());
                if (cost + price > most) break;
                cost += price;
            }
            if (n == 0) continue;
            m.moved(item, -n);
            paid += cost;
            t = t.with(item, n, t.money() - cost);
        }
        if (paid > 0) Markets.pay(server, c, (int) Math.round(paid * scale));
        keep(server, r.id(), t);
    }

    /** Whether a city lets a caravan in: not one under siege, or at odds with its owner's. */
    public static boolean open(MinecraftServer server, RivalCity owner, RivalCity c) {
        return owns(server, c) && c.dim().equals(owner.dim()) && !Sieges.shut(server, c.id()) && (c.id().equals(owner.id()) || !Dealings.atWar(server, owner, c) && !dev.primordia.neoforge.civ.war.RealmWars.atWar(server, owner.id(), c.id()) && !Demands.embargoed(server, owner, c));
    }

    /** The same for this caravan, which may be a player's. */
    public static boolean open(MinecraftServer server, Roamer r, RivalCity home, RivalCity c) {
        return trade(server, r.id()).owner().map(o -> PlayerCaravans.open(server, o, home, c)).orElseGet(() -> open(server, home, c));
    }

    /**
     * Where it goes from here, or empty if it stays. A city that sends nobody out keeps its own, and calls it home.
     *
     * @param here the city it is in, if it is in one
     * @param gap  the usual way between neighbouring cities
     */
    public static Optional<RivalCity> next(MinecraftServer server, Roamer r, RivalCity owner, @org.jetbrains.annotations.Nullable UUID here, double gap) {
        Trade t = trade(server, r.id());
        if (t.owner().isEmpty() && GrandActs.staysIn(server, owner.id())) return owner.id().equals(here) ? Optional.empty() : Optional.of(owner).filter(c -> open(server, owner, c));
        List<Stop> stops = new ArrayList<>();
        for (RivalCity c : RivalCityData.get(server).all()) {
            if (c.id().equals(here) || !open(server, r, owner, c)) continue;
            boolean pact = t.owner().isPresent() ? PlayerCaravans.pact(server, t.owner().get(), c) : TradeAgreements.partners(server, owner.id(), c.id());
            stops.add(new Stop(c.id(), days(r.from(c.x(), c.z()), gap), c.id().equals(owner.id()), 0, pact, shelves(server, c)));
        }
        return CaravanRules.next(t.cargo(body(server, r)), stops, norms(server, owner.dim()), (WorldClock.now(server) - t.home()) / 24000.0 * CaravanRules.AWAY).flatMap(s -> RivalCityData.get(server).get(s.id()));
    }

    /** A way as the scores count it: the usual gap between two cities takes {@link CaravanRules#GAP} days, however wide the world. */
    private static double days(double blocks, double gap) {
        return RoamRules.far(blocks, gap) / RoamRules.HALVES * CaravanRules.GAP;
    }

    // ---- lost on the road -------------------------------------------------------------------------------------------

    /** Robbers took a caravan. Returns its goods, and tells the towns that know the city that waited for it. */
    public static Trade carriedOff(MinecraftServer server, Roamer r) {
        Trade t = lose(server, r);
        if (t.owner().isPresent()) PlayerCaravans.lost(server, r, t.owner().get());
        else t.most().ifPresent(item -> tell(server, r, "civ.roam.carried_off", t, item));
        return t;
    }

    /** Somebody stopped a caravan's cart: its goods lie there. */
    public static void stopped(ServerLevel level, BlockPos at, Roamer r) {
        Trade t = lose(level.getServer(), r);
        t.crates().forEach((id, n) -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).ifPresent(item -> {
            for (int i = 0; i < n; i++) Block.popResource(level, at, new ItemStack(item, dev.primordia.core.civ.rival.TradeRoute.CRATE));
        }));
        if (t.owner().isPresent()) PlayerCaravans.lost(level.getServer(), r, t.owner().get());
        else t.most().ifPresent(item -> tell(level.getServer(), r, "civ.market.robbed", t, item));
    }

    static void forget(MinecraftServer server, UUID caravan) {
        Markets.Data.get(server).caravans().remove(caravan);
        Markets.Data.get(server).setDirty();
    }

    private static Trade lose(MinecraftServer server, Roamer r) {
        Trade t = trade(server, r.id());
        forget(server, r.id());
        return t;
    }

    private static void tell(MinecraftServer server, Roamer r, String key, Trade t, String item) {
        RivalCityData cities = RivalCityData.get(server);
        String from = cities.get(r.city()).map(RivalCity::name).orElse("?"), to = cities.get(r.purpose().target()).map(RivalCity::name).orElse("?");
        for (var town : RivalActs.townsKnowing(server, r.purpose().target()))
            RivalActs.tell(server, town, Notify.text(key, from, to, t.crates().get(item), RivalCityWorld.itemName(item)).withStyle(ChatFormatting.YELLOW));
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    public static void forTestsTrade(MinecraftServer server, UUID caravan, Map<String, Integer> crates, double money, long home) {
        keep(server, caravan, new Trade(crates, money, home));
    }

    /** Works the average prices out again at the next look. */
    public static void forTestsNorms() {
        NORMS.get().clear();
    }
}

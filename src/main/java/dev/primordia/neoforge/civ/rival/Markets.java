package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.civ.rival.WorkshopRules;
import dev.primordia.core.civ.road.RoadRules;
import dev.primordia.core.people.BodyNeeds;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What each rival city has of each good, its market keeper's purse, the caravans on the road between cities and the prices each
 * player has seen ({@link CityGoods}, {@code docs/city-prices.md}). World data {@code primordia_city_markets}, a file of its own:
 * nothing of it is in the city's record. A city from before it starts with the stock its old price stood for.
 */
public final class Markets {
    private Markets() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Days a town's purchases are remembered, so that what it sells straight back wins nothing, and days a price a player saw is. */
    static final int BOUGHT_DAYS = 6, SEEN_DAYS = 20;
    /** What robbing a caravan costs a player's town with the city that sent it, and with the one that waits for it. */
    static final int ROBBED_FROM = -10, ROBBED_TO = -5;

    static void register() {
        WorldClock.every(100, Markets::tick);
        WorldClock.every(100, Workshops::tick);
    }

    /** Crates of a good that a town bought in a city, and the day of the last. */
    private record Bought(int crates, long day) {}

    /** One city's shelves, as they were on {@code day}. */
    private static final class Shelves {
        final Map<String, Double> stock = new TreeMap<>();
        /** What the city is used to having of each good, where that isn't what it has. */
        final Map<String, Double> supply = new TreeMap<>();
        List<String> land = List.of();
        long day;
        int purse;
        /** By town and item: "town item". */
        final Map<String, Bought> bought = new HashMap<>();
        /** The rounds of its {@link WeaponOrders} that were filled. */
        final java.util.Set<Integer> filled = new java.util.TreeSet<>();
    }

    /** A caravan's goods, on the road for one day. */
    public record Load(UUID from, UUID to, String item, int crates, long day) {}

    /** What a city paid for each good when a player last looked. */
    public record Seen(long day, Map<String, Integer> pays) {}

    /** The goods a player bought and still has to sell, by item. What they learnt by it is on their sheet. */
    private static final class Trader {
        final Map<String, TradeRank.Lot> lots = new TreeMap<>();
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_city_markets";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        private final Map<UUID, Shelves> cities = new HashMap<>();
        private final List<Load> loads = new ArrayList<>();
        private final Map<UUID, Map<UUID, Seen>> seen = new HashMap<>();
        private final Map<UUID, Trader> traders = new HashMap<>();
        /** How good each player was at trading in a world from before that was on their sheet, until the sheets have it for sure. */
        private final Map<UUID, Double> trading = new HashMap<>();
        private final Map<UUID, Caravans.Trade> caravans = new HashMap<>();

        private final List<Workshops.Shop> workshops = new ArrayList<>();
        /** What each player town's workers have grown and found no room for, by town. */
        private final Map<UUID, Map<String, Integer>> grown = new HashMap<>();

        /** What a town's workers have grown that still waits for room in a chest. */
        public Map<String, Integer> grown(UUID town) {
            return grown.getOrDefault(town, Map.of());
        }

        public void putGrown(UUID town, Map<String, Integer> waits) {
            if (waits.isEmpty()) grown.remove(town);
            else grown.put(town, Map.copyOf(waits));
            setDirty();
        }

        /** Every workshop that players own. */
        List<Workshops.Shop> workshops() {
            return workshops;
        }

        /** What each caravan on the roads carries, by its party. */
        Map<UUID, Caravans.Trade> caravans() {
            return caravans;
        }

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            CompoundTag cs = new CompoundTag();
            cities.forEach((id, s) -> {
                CompoundTag c = new CompoundTag(), st = new CompoundTag(), bo = new CompoundTag();
                s.stock.forEach(st::putDouble);
                s.bought.forEach((k, b) -> bo.putLongArray(k, new long[]{b.crates(), b.day()}));
                c.put("Stock", st);
                CompoundTag su = new CompoundTag();
                s.supply.forEach(su::putDouble);
                if (!su.isEmpty()) c.put("Supply", su); // a city without it is used to what it has
                c.put("Bought", bo);
                ListTag land = new ListTag();
                for (String l : s.land) land.add(StringTag.valueOf(l));
                c.put("Land", land);
                c.putLong("Day", s.day);
                c.putInt("Purse", s.purse);
                if (!s.filled.isEmpty()) c.putIntArray("Orders", s.filled.stream().mapToInt(Integer::intValue).toArray());
                cs.put(id.toString(), c);
            });
            tag.put("Cities", cs);
            ListTag ls = new ListTag();
            for (Load l : loads) {
                CompoundTag c = new CompoundTag();
                c.putUUID("From", l.from());
                c.putUUID("To", l.to());
                c.putString("Item", l.item());
                c.putInt("Crates", l.crates());
                c.putLong("Day", l.day());
                ls.add(c);
            }
            tag.put("Loads", ls);
            CompoundTag se = new CompoundTag();
            seen.forEach((player, by) -> {
                CompoundTag c = new CompoundTag();
                by.forEach((city, s) -> {
                    CompoundTag x = new CompoundTag(), pays = new CompoundTag();
                    s.pays().forEach(pays::putInt);
                    x.putLong("Day", s.day());
                    x.put("Pays", pays);
                    c.put(city.toString(), x);
                });
                se.put(player.toString(), c);
            });
            tag.put("Seen", se);
            CompoundTag tr = new CompoundTag();
            traders.forEach((player, t) -> {
                CompoundTag c = new CompoundTag(), lots = new CompoundTag();
                t.lots.forEach((item, l) -> {
                    CompoundTag x = new CompoundTag();
                    x.putInt("Crates", l.crates());
                    x.putDouble("Paid", l.paid());
                    lots.put(item, x);
                });
                c.put("Lots", lots);
                tr.put(player.toString(), c);
            });
            if (!tr.isEmpty()) tag.put("Traders", tr); // since trade rank; a world without it has traders who haven't begun
            CompoundTag old = new CompoundTag();
            trading.forEach((player, v) -> old.putDouble(player.toString(), v));
            if (!old.isEmpty()) tag.put("Trading", old);
            CompoundTag ca = new CompoundTag();
            caravans.forEach((id, t) -> {
                CompoundTag c = new CompoundTag(), goods = new CompoundTag();
                t.crates().forEach(goods::putInt);
                c.put("Crates", goods);
                c.putDouble("Money", t.money());
                c.putLong("Home", t.home());
                t.owner().ifPresent(o -> { // a player's own; one without it is a city's
                    c.putUUID("Owner", o.player());
                    c.putUUID("Hero", o.hero());
                    c.putBoolean("Large", o.large());
                    c.putBoolean("Ending", o.ending());
                    c.putDouble("Own", o.own());
                });
                ca.put(id.toString(), c);
            });
            if (!ca.isEmpty()) tag.put("Caravans", ca); // without it a caravan has nothing yet but what it sets out with
            ListTag ws = new ListTag();
            for (Workshops.Shop w : workshops) {
                CompoundTag c = new CompoundTag();
                c.putUUID("Owner", w.owner());
                c.putUUID("City", w.city());
                c.putString("Kind", w.kind().name());
                c.putDouble("Capital", w.capital());
                c.putInt("Left", w.left());
                c.putInt("Made", w.made());
                c.putString("Stop", w.stop().name());
                ws.add(c);
            }
            if (!ws.isEmpty()) tag.put("Workshops", ws); // optional: a world without it has none
            CompoundTag gr = new CompoundTag();
            grown.forEach((town, by) -> {
                CompoundTag c = new CompoundTag();
                by.forEach(c::putInt);
                gr.put(town.toString(), c);
            });
            if (!gr.isEmpty()) tag.put("Grown", gr); // optional: without it nothing waits
            return Versioned.stamp(tag, SaveFormats.CITY_MARKETS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.CITY_MARKETS);
            Data d = new Data();
            CompoundTag cs = tag.getCompound("Cities"), se = tag.getCompound("Seen");
            for (String id : cs.getAllKeys()) each("city " + id, () -> d.cities.put(UUID.fromString(id), city(cs.getCompound(id))));
            for (Tag t : tag.getList("Loads", Tag.TAG_COMPOUND)) each("caravan", () -> d.loads.add(caravan((CompoundTag) t)));
            for (String player : se.getAllKeys()) each("player " + player, () -> {
                UUID who = UUID.fromString(player);
                CompoundTag c = se.getCompound(player);
                Map<UUID, Seen> by = new HashMap<>();
                for (String city : c.getAllKeys()) each("prices of " + city, () -> by.put(UUID.fromString(city), seen(c.getCompound(city))));
                d.seen.put(who, by);
            });
            CompoundTag tr = tag.getCompound("Traders");
            for (String player : tr.getAllKeys()) each("trader " + player, () -> {
                CompoundTag c = tr.getCompound(player), lots = c.getCompound("Lots");
                Trader t = new Trader();
                for (String item : lots.getAllKeys()) {
                    CompoundTag x = lots.getCompound(item);
                    ResourceLocation known = ResourceLocation.tryParse(item);
                    if (x.getInt("Crates") > 0 && known != null && BuiltInRegistries.ITEM.containsKey(known)) t.lots.put(item, new TradeRank.Lot(x.getInt("Crates"), x.getDouble("Paid")));
                }
                d.traders.put(UUID.fromString(player), t);
            });
            CompoundTag old = tag.getCompound("Trading");
            for (String player : old.getAllKeys()) each("trading of " + player, () -> d.trading.put(UUID.fromString(player), clean(old.getDouble(player))));
            CompoundTag ca = tag.getCompound("Caravans");
            for (String id : ca.getAllKeys()) each("goods of caravan " + id, () -> {
                CompoundTag c = ca.getCompound(id), goods = c.getCompound("Crates");
                Map<String, Integer> crates = new TreeMap<>();
                for (String item : goods.getAllKeys()) if (RivalCityRules.GOODS.contains(item) && goods.getInt(item) > 0) crates.put(item, goods.getInt(item));
                d.caravans.put(UUID.fromString(id), new Caravans.Trade(crates, clean(c.getDouble("Money")), c.getLong("Home"),
                        c.hasUUID("Owner") && c.hasUUID("Hero") ? Optional.of(new Caravans.Owner(c.getUUID("Owner"), c.getUUID("Hero"), c.getBoolean("Large"), c.getBoolean("Ending"), clean(c.getDouble("Own")))) : Optional.empty()));
            });
            for (Tag t : tag.getList("Workshops", Tag.TAG_COMPOUND)) each("workshop", () -> {
                CompoundTag c = (CompoundTag) t;
                WorkshopRules.Kind kind = WorkshopRules.Kind.byId(c.getString("Kind")).orElseThrow();
                d.workshops.add(new Workshops.Shop(c.getUUID("Owner"), c.getUUID("City"), kind, clean(c.getDouble("Capital")), c.getInt("Left"), c.getInt("Made"),
                        WorkshopRules.Stop.byId(c.getString("Stop"))));
            });
            CompoundTag gr = tag.getCompound("Grown");
            for (String town : gr.getAllKeys()) each("goods grown in town " + town, () -> {
                CompoundTag c = gr.getCompound(town);
                Map<String, Integer> by = new HashMap<>();
                for (String item : c.getAllKeys()) if (dev.primordia.core.people.BodyGood.GOODS.contains(item) && c.getInt(item) > 0) by.put(item, Math.min(dev.primordia.core.people.BodyGood.WAITS, c.getInt(item)));
                if (!by.isEmpty()) d.grown.put(UUID.fromString(town), Map.copyOf(by));
            });
            return d;
        }

        /** Reads one entry. A broken one is left out, so that it never costs the rest of the file. */
        private static void each(String what, Runnable read) {
            try {
                read.run();
            } catch (RuntimeException e) {
                LOG.warn("City markets: the {} can't be read and is left out", what, e);
            }
        }

        private static Shelves city(CompoundTag c) {
            CompoundTag st = c.getCompound("Stock"), bo = c.getCompound("Bought");
            Shelves s = new Shelves();
            for (String item : st.getAllKeys()) s.stock.put(item, clean(st.getDouble(item)));
            CompoundTag su = c.getCompound("Supply");
            for (String item : su.getAllKeys()) s.supply.put(item, clean(su.getDouble(item)));
            for (String k : bo.getAllKeys()) {
                long[] b = bo.getLongArray(k);
                if (b.length == 2) s.bought.put(k, new Bought((int) b[0], b[1]));
            }
            List<String> land = new ArrayList<>();
            for (Tag t : c.getList("Land", Tag.TAG_STRING)) land.add(t.getAsString());
            s.land = List.copyOf(land);
            s.day = c.getLong("Day");
            s.purse = Math.max(0, c.getInt("Purse"));
            for (int round : c.getIntArray("Orders")) s.filled.add(round);
            return s;
        }

        private static Load caravan(CompoundTag c) {
            Load l = new Load(c.getUUID("From"), c.getUUID("To"), c.getString("Item"), c.getInt("Crates"), c.getLong("Day"));
            if (!RivalCityRules.GOODS.contains(l.item()) || l.crates() < 1 || l.crates() > 64) throw new IllegalArgumentException("No such load: " + l);
            return l;
        }

        private static Seen seen(CompoundTag c) {
            CompoundTag pays = c.getCompound("Pays");
            Map<String, Integer> m = new HashMap<>();
            for (String item : pays.getAllKeys()) m.put(item, pays.getInt(item));
            return new Seen(c.getLong("Day"), Map.copyOf(m));
        }

        private static double clean(double n) {
            return Double.isFinite(n) ? Math.max(0, Math.min(1e6, n)) : 0;
        }

        /** A city is gone. */
        void forgetCity(UUID city) {
            cities.remove(city);
            loads.removeIf(l -> l.from().equals(city) || l.to().equals(city));
            seen.values().forEach(m -> m.remove(city));
            setDirty();
        }
    }

    // ---- stock ----------------------------------------------------------------------------------------------------------

    private static CityPrices.Kind kind(String item) {
        return CityMarket.kind(item);
    }

    /** A city's shelves, made up to today. */
    private static Shelves shelves(MinecraftServer server, RivalCity c) {
        Data d = Data.get(server);
        long today = WorldClock.day(server);
        Shelves had = d.cities.get(c.id()), s = had != null ? had : new Shelves();
        if (had == null) {
            s.land = RivalCities.landGoods(server, c);
            s.day = today;
            s.purse = full(c);
            BodyNeeds who = CityPeople.needs(server, c);
            Map<String, Double> stock = s.stock;
            for (String item : RivalCityRules.GOODS) stock.put(item, CityGoods.rest(c, item, s.land, who));
            // What was sold and bought there before cities had stock: the price it stood at, kept.
            RivalCityData.get(server).legacyShelves(c, today).forEach((item, over) -> {
                PriceBand was = CityPrices.band(c, item, kind(item), Set.of(), over);
                if (was != CityPrices.rest(c, item, kind(item), Set.of())) stock.put(item, CityGoods.stockAt(was, CityGoods.need(c.citizens(), item, who)));
            });
            d.cities.put(c.id(), s);
            d.setDirty();
        } else if (s.day != today) {
            long days = today - s.day;
            if (days > 0) {
                boolean shut = Sieges.shut(server, c.id());
                s.land = RivalCities.landGoods(server, c);
                List<String> land = s.land;
                BodyNeeds who = CityPeople.needs(server, c);
                for (String item : RivalCityRules.GOODS) s.stock.putIfAbsent(item, CityGoods.rest(c, item, land, who)); // a good that came into the markets since
                s.stock.replaceAll((item, n) -> {
                    CityGoods.Held then = CityGoods.after(n, s.supply.getOrDefault(item, n), CityGoods.need(c.citizens(), item, who), shut ? 0 : CityGoods.makes(c, item, land, who), days);
                    s.supply.put(item, then.supply());
                    return then.stock();
                });
                s.supply.entrySet().removeIf(e -> !s.stock.containsKey(e.getKey()));
                s.stock.entrySet().removeIf(e -> !RivalCityRules.GOODS.contains(e.getKey()) && Math.abs(e.getValue() - CityGoods.rest(c, e.getKey(), land, who)) < 0.05);
                s.bought.values().removeIf(b -> today - b.day() >= BOUGHT_DAYS);
                s.purse = CityGoods.refill(s.purse, full(c), days);
                s.filled.removeIf(round -> WeaponOrders.over(round, today));
            }
            s.day = today;
            d.setDirty();
        }
        return s;
    }

    /** Crates of a good a city has today. */
    public static double stock(MinecraftServer server, RivalCity c, String item) {
        Shelves s = shelves(server, c);
        Double n = s.stock.get(item);
        return n != null ? n : CityGoods.rest(c, item, s.land, CityPeople.needs(server, c));
    }

    /** Crates of a good a city is used to having, which its prices mostly go by. */
    public static double supply(MinecraftServer server, RivalCity c, String item) {
        double has = stock(server, c, item);
        return shelves(server, c).supply.getOrDefault(item, has);
    }

    /** Crates come to a city or, below 0, leave it. */
    public static void move(MinecraftServer server, RivalCity c, String item, double crates) {
        double was = stock(server, c, item);
        Shelves s = shelves(server, c);
        s.supply.putIfAbsent(item, was);
        s.stock.put(item, Math.max(0, was + crates));
        Data.get(server).setDirty();
    }

    /** Every city's day, whether or not anybody asks after it. */
    static void dawn(MinecraftServer server, List<Runnable> jobs) {
        jobs.add(() -> tick(server)); // yesterday's caravans are in before today's prices are made
        for (RivalCity c : RivalCityData.get(server).all()) jobs.add(() -> RivalCityData.get(server).get(c.id()).ifPresent(now -> shelves(server, now)));
        jobs.add(() -> Workshops.dawn(server));
    }

    /** What a city will have of a good tomorrow if nobody trades there. */
    static CityGoods.Held tomorrow(MinecraftServer server, RivalCity c, String item) {
        BodyNeeds who = CityPeople.needs(server, c);
        double makes = Sieges.shut(server, c.id()) ? 0 : CityGoods.makes(c, item, shelves(server, c).land, who);
        return CityGoods.after(stock(server, c, item), supply(server, c, item), CityGoods.need(c.citizens(), item, who), makes, 1);
    }

    // ---- food ----------------------------------------------------------------------------------------------------------

    private static final class Foods { // worked out once items are known
        static final List<String> ALL = RivalCityRules.GOODS.stream().filter(i -> kind(i) == CityPrices.Kind.FOOD).toList();
    }

    /** All it has of what its people eat. */
    private static double food(MinecraftServer server, RivalCity c) {
        BodyNeeds who = CityPeople.needs(server, c);
        double sum = 0;
        for (String item : Foods.ALL) if (who.wants(item)) sum += stock(server, c, item);
        return sum;
    }

    private static double enough(MinecraftServer server, RivalCity c) {
        return CityGoods.enoughFood(c, Foods.ALL, shelves(server, c).land, CityPeople.needs(server, c));
    }

    /** How much of the food its people buy a city's market has, 0 to 1. With less than 1 it takes in less than it eats ({@link dev.primordia.core.civ.rival.VillageRules#fed}). */
    public static double fed(MinecraftServer server, RivalCity c) {
        return c.castle() ? 1 : CityGoods.shelved(food(server, c), enough(server, c));
    }

    /** The food a city is shortest of, of what it is used to have, and the crates of food its market lacks. */
    record Short(String item, double crates) {}

    static Short shortOf(MinecraftServer server, RivalCity c) {
        BodyNeeds who = CityPeople.needs(server, c);
        String item = Foods.ALL.stream().filter(who::wants).max(java.util.Comparator.comparingDouble(f -> Math.min(CityGoods.need(c.citizens(), f, who), CityGoods.rest(c, f, shelves(server, c).land, who)) - stock(server, c, f))).orElse("");
        return new Short(item, Math.max(0, enough(server, c) - food(server, c)));
    }

    /** Whole crates of a food that a lord's party may buy there now: never so many that the city's own people go short, and none under siege. */
    public static int forArmies(MinecraftServer server, RivalCity c, String item) {
        if (kind(item) != CityPrices.Kind.FOOD || Sieges.shut(server, c.id())) return 0;
        double has = stock(server, c, item);
        if (!CityPeople.needs(server, c).wants(item)) return (int) Math.max(0, Math.floor(has + 1e-6)); // nobody there eats it
        return (int) Math.max(0, Math.floor(Math.min(has, food(server, c) - enough(server, c)) + 1e-6));
    }

    // ---- trade rank -----------------------------------------------------------------------------------------------------

    /** What a world from before the sheets kept of their skill, by player. */
    public static Map<UUID, Double> oldSkill(MinecraftServer server) {
        return Map.copyOf(Data.get(server).trading);
    }

    public static void forgetOldSkill(MinecraftServer server) {
        Data d = Data.get(server);
        if (d.trading.isEmpty()) return;
        d.trading.clear();
        d.setDirty();
    }

    public static int rank(MinecraftServer server, UUID player) {
        return TradeRank.of(Skills.value(server, player, Skill.TRADING));
    }

    /**
     * A player traded: crates of each good bought, above 0, or sold, and what each brought or cost in all. A deal at a loss takes nothing
     * away, so a rank is never lost.
     */
    static void traded(ServerPlayer p, Map<String, Integer> crates, Map<String, Long> money) {
        double scale = CivTuning.money(1_000) / 1_000.0, made = 0;
        Data d = Data.get(p.server);
        Trader t = d.traders.computeIfAbsent(p.getUUID(), k -> new Trader());
        for (Map.Entry<String, Integer> x : crates.entrySet()) {
            TradeRank.Lot had = t.lots.getOrDefault(x.getKey(), TradeRank.Lot.NONE);
            double sum = scale <= 0 ? 0 : money.getOrDefault(x.getKey(), 0L) / scale;
            if (x.getValue() > 0) had = had.with(x.getValue(), sum);
            else {
                TradeRank.Sale s = TradeRank.sell(had, -x.getValue(), sum);
                made += s.profit();
                had = s.left();
            }
            if (had.crates() == 0) t.lots.remove(x.getKey());
            else t.lots.put(x.getKey(), had);
        }
        d.setDirty();
        learned(p.server, p.getUUID(), made);
    }

    /**
     * A player bought lots of a spice at a Trade Post, above 0, or sold them there, below 0. Kept with the goods they bought in cities, by the spice's item.
     *
     * @return for a sale, what those lots had cost them: nothing for spice of a colony's own
     */
    public static long spice(ServerPlayer p, net.minecraft.world.item.Item spice, int lots, long credits) {
        String item = BuiltInRegistries.ITEM.getKey(spice).toString();
        Trader t = Data.get(p.server).traders.get(p.getUUID());
        TradeRank.Lot had = t == null ? TradeRank.Lot.NONE : t.lots.getOrDefault(item, TradeRank.Lot.NONE);
        double scale = CivTuning.money(1_000) / 1_000.0, cost = lots < 0 && had.crates() > 0 ? had.paid() * Math.min(had.crates(), -lots) / had.crates() : 0;
        traded(p, Map.of(item, lots), Map.of(item, credits));
        return (long) Math.ceil(cost * scale);
    }

    /** This much profit, of their own deals or of a workshop, taught a player who is here something. A loss takes nothing away. */
    static void learned(MinecraftServer server, UUID player, double profit) {
        PartySkills.teach(server, player, Skill.TRADING, TradeRank.TEACHES * Data.clean(profit));
    }

    /** Tells a player of a trade rank their Trading has come to. */
    public static void ranked(ServerPlayer p, double was, double now) {
        if (TradeRank.of(now) > TradeRank.of(was)) Notify.news(p, Notify.Tone.NEWS, "civ.market.rank." + TradeRank.of(now));
    }

    // ---- the keeper's purse ---------------------------------------------------------------------------------------------

    /** What a keeper has to spend each morning. */
    public static int full(RivalCity c) {
        return CivTuning.money(CityGoods.purse(c.level()));
    }

    public static int purse(MinecraftServer server, RivalCity c) {
        return shelves(server, c).purse;
    }

    public static void pay(MinecraftServer server, RivalCity c, int by) {
        Shelves s = shelves(server, c);
        s.purse = (int) Math.max(0, Math.min(Integer.MAX_VALUE, (long) s.purse + by));
        Data.get(server).setDirty();
    }

    // ---- weapons it has ordered -----------------------------------------------------------------------------------------

    /** The weapons a city asks for today, the oldest order first. They are open to every town, and the first to bring one fills it. */
    public static List<WeaponOrders.Order> orders(MinecraftServer server, RivalCity c) {
        return WeaponOrders.open(c.id(), c.level(), WorldClock.day(server), shelves(server, c).filled);
    }

    static void filled(MinecraftServer server, RivalCity c, java.util.Collection<Integer> rounds) {
        if (shelves(server, c).filled.addAll(rounds)) Data.get(server).setDirty();
    }

    // ---- what a town bought there ---------------------------------------------------------------------------------------

    static void bought(MinecraftServer server, RivalCity c, UUID town, String item, int crates) {
        Shelves s = shelves(server, c);
        Bought was = s.bought.get(town + " " + item);
        s.bought.put(town + " " + item, new Bought((was == null ? 0 : was.crates()) + crates, s.day));
        Data.get(server).setDirty();
    }

    /** Whether a crate a town brings is one it bought there in the last days. Each counts once. */
    static boolean broughtBack(MinecraftServer server, RivalCity c, UUID town, String item) {
        Shelves s = shelves(server, c);
        String key = town + " " + item;
        Bought was = s.bought.get(key);
        if (was == null) return false;
        if (was.crates() <= 1) s.bought.remove(key);
        else s.bought.put(key, new Bought(was.crates() - 1, was.day()));
        Data.get(server).setDirty();
        return true;
    }

    // ---- the prices a player has seen -----------------------------------------------------------------------------------

    /** A player reads a city's prices. */
    static void saw(ServerPlayer p, RivalCity c, Map<String, Integer> pays) {
        Data d = Data.get(p.server);
        long today = WorldClock.day(p.server);
        Map<UUID, Seen> by = d.seen.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        by.values().removeIf(s -> today - s.day() > SEEN_DAYS);
        by.put(c.id(), new Seen(today, Map.copyOf(pays)));
        d.setDirty();
    }

    /** A city to sell a good in, by what a player saw there. */
    public record Place(String city, int pays, int blocks, int daysAgo) {}

    /** Where a good sold best of all the places whose prices this player has seen, other than here. */
    public static Optional<Place> best(ServerPlayer p, RivalCity here, String item) {
        long today = WorldClock.day(p.server);
        Place best = null;
        for (Map.Entry<UUID, Seen> e : Data.get(p.server).seen.getOrDefault(p.getUUID(), Map.of()).entrySet()) {
            Integer pays = e.getValue().pays().get(item);
            Optional<RivalCity> c = RivalCityData.get(p.server).get(e.getKey());
            if (pays == null || c.isEmpty() || e.getKey().equals(here.id()) || today - e.getValue().day() > SEEN_DAYS || !c.get().dim().equals(here.dim())) continue;
            if (best == null || pays > best.pays())
                best = new Place(c.get().name(), pays, (int) RivalActs.distance(here, c.get()), (int) Math.max(0, today - e.getValue().day()));
        }
        return Optional.ofNullable(best);
    }

    /** What every city the town has met pays today, for a trader whose rank hears of it. */
    static Map<RivalCity, CityMarket> news(ServerPlayer p, RivalCity here, UUID town) {
        if (rank(p.server, p.getUUID()) < TradeRank.NEWS) return Map.of();
        RivalCityData data = RivalCityData.get(p.server);
        Map<RivalCity, CityMarket> out = new HashMap<>();
        for (UUID id : data.atlas(town)) {
            Optional<RivalCity> c = data.get(id).filter(o -> !o.id().equals(here.id()) && o.dim().equals(here.dim()));
            if (c.isPresent() && data.existing(id, town).filter(dev.primordia.core.civ.rival.CityStanding::met).isPresent()) out.put(c.get(), CityMarket.of(p, c.get(), town));
        }
        return out;
    }

    /** Where a good sells best today of those cities. */
    static Optional<Place> best(Map<RivalCity, CityMarket> news, RivalCity here, String item) {
        return news.entrySet().stream().map(e -> new Place(e.getKey().name(), e.getValue().pays(item), (int) RivalActs.distance(here, e.getKey()), 0))
                .max(java.util.Comparator.comparingInt(Place::pays));
    }

    // ---- caravans between cities ----------------------------------------------------------------------------------------

    /** The goods on the road from one city to another today, if a caravan carries any. */
    public static Optional<Load> load(MinecraftServer server, UUID from, UUID to) {
        return Data.get(server).loads.stream().filter(l -> l.from().equals(from) && l.to().equals(to)).findFirst();
    }

    /** A day's load sets out from a city that has no caravans of its own on the roads ({@link Caravans#serves}), with whatever makes the most where it goes. The crates leave its own stock now and reach the other's by dusk. */
    static Optional<Load> send(MinecraftServer server, RivalCity from, RivalCity to) {
        if (load(server, from.id(), to.id()).isPresent() || Sieges.shut(server, from.id()) || Sieges.shut(server, to.id())) return Optional.empty();
        CityMarket a = CityMarket.of(server, from, null), b = CityMarket.of(server, to, null);
        String best = null;
        int crates = 0;
        double most = 0;
        for (String item : RivalCityRules.GOODS) {
            CityGoods.Good x = a.good(item), y = b.good(item);
            double[] gain = {0};
            int n = CityGoods.load(CityGoods.worth(item), x, y, gain);
            if (n == 0 || gain[0] <= most) continue;
            most = gain[0];
            best = item;
            crates = n;
        }
        if (best == null) return Optional.empty();
        move(server, from, best, -crates);
        Load l = new Load(from.id(), to.id(), best, crates, WorldClock.day(server));
        Data.get(server).loads.add(l);
        Data.get(server).setDirty();
        return Optional.of(l);
    }

    /** Caravans arrive before dusk. One whose city has been shut in or is gone turns back. */
    static void tick(MinecraftServer server) {
        Data d = Data.get(server);
        if (d.loads.isEmpty()) return;
        long today = WorldClock.day(server);
        boolean in = Math.floorMod(WorldClock.dayTime(server), 24000L) >= RoadRules.ARRIVE;
        RivalCityData cities = RivalCityData.get(server);
        for (Iterator<Load> i = d.loads.iterator(); i.hasNext(); ) {
            Load l = i.next();
            if (l.day() == today && !in) continue;
            i.remove();
            d.setDirty();
            Optional<RivalCity> to = cities.get(l.to()).filter(c -> !Sieges.shut(server, c.id()));
            to.or(() -> cities.get(l.from())).ifPresent(c -> move(server, c, l.item(), l.crates()));
        }
    }

    /**
     * A caravan's trader was beaten on the road: its crates lie there, and the city that waited for them goes without. If a
     * town's member did it, both cities think less of the town.
     */
    public static void robbed(ServerLevel level, BlockPos at, UUID from, UUID to, @org.jetbrains.annotations.Nullable ServerPlayer by) {
        MinecraftServer server = level.getServer();
        Optional<Load> load = load(server, from, to);
        if (load.isEmpty()) return;
        Load l = load.get();
        Data.get(server).loads.remove(l);
        Data.get(server).setDirty();
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(l.item())).ifPresent(item -> {
            for (int i = 0; i < l.crates(); i++) Block.popResource(level, at, new ItemStack(item, dev.primordia.core.civ.rival.TradeRoute.CRATE));
        });
        RivalCityData cities = RivalCityData.get(server);
        String sent = cities.get(from).map(RivalCity::name).orElse("?"), waits = cities.get(to).map(RivalCity::name).orElse("?");
        for (var t : RivalActs.townsKnowing(server, to))
            RivalActs.tell(server, t, Notify.text("civ.market.robbed", sent, waits, l.crates(), RivalCityWorld.itemName(l.item())).withStyle(ChatFormatting.YELLOW));
        if (by == null) return;
        RivalCities.townOf(server, by.getUUID()).ifPresent(t -> {
            RivalCities.addRelation(server, from, t.id(), ROBBED_FROM, "a robbed caravan");
            if (!Opinions.same(server, from, to)) RivalCities.addRelation(server, to, t.id(), ROBBED_TO, "a robbed caravan");
            TownNames.did(server, t.id(), TownName.Deed.ROBBED);
            Notify.news(by, Notify.Tone.DANGER, "civ.market.you_robbed", sent, ROBBED_FROM, waits, ROBBED_TO);
        });
    }

    /**
     * Robbers carried a caravan's load off (docs/roaming-parties.md): nothing lies on the road, the city that waited goes without, and
     * the towns that know it hear of it. Returns what was taken, or nothing if it carried nothing today.
     */
    public static Optional<Load> carriedOff(MinecraftServer server, UUID from, UUID to) {
        Optional<Load> load = load(server, from, to);
        if (load.isEmpty()) return load;
        Load l = load.get();
        Data.get(server).loads.remove(l);
        Data.get(server).setDirty();
        RivalCityData cities = RivalCityData.get(server);
        String sent = cities.get(from).map(RivalCity::name).orElse("?"), waits = cities.get(to).map(RivalCity::name).orElse("?");
        for (var t : RivalActs.townsKnowing(server, to))
            RivalActs.tell(server, t, Notify.text("civ.roam.carried_off", sent, waits, l.crates(), RivalCityWorld.itemName(l.item())).withStyle(ChatFormatting.YELLOW));
        return load;
    }

    // ---- tests ----------------------------------------------------------------------------------------------------------

    public static void forTestsNewDay(MinecraftServer server) {
        List<Runnable> jobs = new java.util.ArrayList<>();
        dawn(server, jobs);
        jobs.forEach(Runnable::run);
    }

    public static Optional<Load> forTestsSend(MinecraftServer server, RivalCity from, RivalCity to) {
        return send(server, from, to);
    }

    /** Puts a good's stock where a test wants it. */
    public static void forTestsStock(MinecraftServer server, RivalCity c, String item, double crates) {
        move(server, c, item, crates - stock(server, c, item));
        shelves(server, c).supply.remove(item); // it has long had that
    }

    public static void forTestsProfit(MinecraftServer server, UUID player, double profit) {
        Skills.set(server, player, Skill.TRADING, TradeRank.skill(profit));
    }

    /** As if the player holds a lot of a good bought at this price each. */
    public static void forTestsLot(MinecraftServer server, UUID player, String item, int crates, double paid) {
        Data.get(server).traders.computeIfAbsent(player, k -> new Trader()).lots.put(item, new TradeRank.Lot(crates, paid));
    }

    public static void forTestsPurse(MinecraftServer server, RivalCity c, int left) {
        pay(server, c, left - purse(server, c));
    }

    /** As if a city's market was last looked at some days ago. */
    public static void forTestsAge(MinecraftServer server, RivalCity c, int days) {
        shelves(server, c).day -= days;
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** Fills every order a city has open. */
    public static void forTestsNoOrders(MinecraftServer server, RivalCity c) {
        filled(server, c, orders(server, c).stream().map(WeaponOrders.Order::round).toList());
    }

    public static void forTestsForget(MinecraftServer server, UUID city) {
        Data.get(server).forgetCity(city);
    }
}

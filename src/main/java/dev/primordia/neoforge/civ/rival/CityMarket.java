package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.BodyNeeds;
import dev.primordia.core.people.KeeperFear;
import dev.primordia.core.people.People;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownGoodsMap;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.skill.PartySkills;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * What a rival city pays for each good now, and what its keeper asks ({@link CityGoods}, {@code docs/city-prices.md}). What it
 * has of each is the city's own, the same for every town, and kept in {@link Markets}. One of these is a look at a city's
 * troubles at one moment; its stock is always the latest.
 */
public final class CityMarket {
    private final MinecraftServer server;
    private final RivalCity city;
    private final Set<CityPrices.Event> events;
    private final double markUp;

    private CityMarket(MinecraftServer server, RivalCity city, Set<CityPrices.Event> events, double markUp) {
        this.server = server;
        this.city = city;
        this.events = events;
        this.markUp = markUp;
    }

    /** A city's prices for a town, or for nobody's. A siege's prices are for those outside it, never for the town that laid it. */
    public static CityMarket of(MinecraftServer server, RivalCity c, @org.jetbrains.annotations.Nullable UUID town) {
        long today = WorldClock.day(server);
        Set<CityPrices.Event> events = EnumSet.noneOf(CityPrices.Event.class);
        if (Sieges.on(server, c.id()).filter(s -> !s.town.equals(town)).isPresent() || LordSieges.on(server, c.id()).isPresent()) events.add(CityPrices.Event.SIEGE);
        CityPrices.hunger((double) c.amount(Resource.FOOD) / Math.max(1, RivalCityRules.upkeep(c))).ifPresent(events::add);
        if (c.lastDefeatDay() >= 0 && today - c.lastDefeatDay() <= RivalCityRules.RECENT_DEFEAT) events.add(CityPrices.Event.RAIDED);
        if (Dealings.atWar(server, c)) events.add(CityPrices.Event.WAR);
        long feast = RivalActs.Data.get(server).festival(c.id());
        if (feast >= 0 && today - feast < CityPrices.FESTIVAL_DAYS) events.add(CityPrices.Event.FESTIVAL);
        return new CityMarket(server, c, events, MarketRules.markUp(IncomeTuning.now().markUp(),
                town == null ? Optional.empty() : RivalCityData.get(server).existing(c.id(), town).flatMap(CityStanding::held).map(CityStanding.Held::kind)));
    }

    /** The same for one of a town's players, whose Trading, or that of a hero with them, lowers the keeper's cut. */
    public static CityMarket of(net.minecraft.server.level.ServerPlayer p, RivalCity c, UUID town) {
        CityMarket m = of(p.server, c, town);
        CityMarket theirs = new CityMarket(p.server, c, m.events, dev.primordia.core.civ.rival.TradeRank.cut(m.markUp, PartySkills.best(p, Skill.TRADING)) * (1 - PartySkills.gift(p, Boon.BUY)));
        theirs = new CityMarket(p.server, c, m.events, theirs.markUp + fear(p, c, town));
        return theirs.with(Doors.due(p, c, town));
    }

    /** What its keeper adds to the cut for a player of a kind its people fear ({@link KeeperFear}): nothing in a city their town holds, or one that trusts it. */
    static double fear(net.minecraft.server.level.ServerPlayer p, RivalCity c, UUID town) {
        Optional<Genome> own = Forms.genome(p);
        Optional<Town> t = TownSavedData.get(p.server).get(town);
        if (own.isEmpty() || t.isEmpty() || FreeCities.holder(p.server, c.id()).filter(town::equals).isPresent()
                || RivalCityData.get(p.server).existing(c.id(), town).filter(CityStanding::holds).isPresent()) return 0;
        return KeeperFear.adds(CityPeople.needs(p.server, c).diet(), People.Body.of(own.get(), PartDataLoader.INSTANCE), RivalCities.relation(p.server, c, t.get()));
    }

    /** Why a good is dear or cheap there, where that lies in its people's bodies: the end of a {@code market.why.*} key, or "". */
    String why(String item) {
        return CityPeople.needs(server, city).why(item).orElse("");
    }

    /** What its keeper says to a good: none of them drown in what they have no use for. */
    public String says(String item) {
        return CityPeople.needs(server, city).wants(item) ? band(item).says : "We have little use for it.";
    }

    /** The same prices at the city's door, with the toll this town pays there ({@link Doors}). */
    CityMarket tolled(UUID town) {
        return with(Doors.toll(server, city, town));
    }

    /** The same prices with this toll. */
    CityMarket with(double toll) {
        return toll == 0 ? this : new CityMarket(server, city, events, markUp + toll);
    }

    /** The keeper's cut each way, with any toll. */
    double markUp() {
        return markUp;
    }

    public Set<CityPrices.Event> events() {
        return Set.copyOf(events);
    }

    public static CityPrices.Kind kind(String item) {
        ResourceLocation id = ResourceLocation.tryParse(item);
        return CityPrices.kind(item, id != null && TownGoodsMap.foodValue(new ItemStack(BuiltInRegistries.ITEM.get(id))) > 0);
    }

    /** A good at this market now, with all its price takes. */
    public CityGoods.Good good(String item) {
        return new CityGoods.Good(item, Markets.stock(server, city, item), Markets.supply(server, city, item), need(item),
                SellBack.difficulty(server).pays(TownIncome.crate(item)), markUp);
    }

    private double need(String item) {
        BodyNeeds who = CityPeople.needs(server, city);
        return CityGoods.need(city.citizens(), item, who) * CityGoods.urge(kind(item), events, item, who);
    }

    /** How dear a good is there now. */
    public PriceBand band(String item) {
        return good(item).band();
    }

    /** What the city pays for a crate of it now. */
    public int pays(String item) {
        return good(item).pays(0);
    }

    /** What its keeper asks a town for a crate of its speciality, or empty if it won't sell or has none. */
    public OptionalInt asks(Town t) {
        CityGoods.Good g = good(city.speciality());
        return g.whole() < 1 || !MarketRules.trades(RivalCities.relation(server, city, t)) ? OptionalInt.empty() : OptionalInt.of(g.asks(0));
    }

    /** Moves the city's stock of a good by some crates: up when it is sold some, down when some are bought. What its people eat also feeds it. */
    public void moved(String item, int crates) {
        Markets.move(server, city, item, crates);
        if (crates > 0 && kind(item) == CityPrices.Kind.FOOD && CityPeople.needs(server, city).wants(item)) RivalCities.payStock(server, city.id(), Resource.FOOD, (long) crates * CityPrices.CRATE_FOOD);
    }

    /** What it wants and what it pays for each now, for the keeper's screen and the Atlas: "Pays for a crate: Wheat 150, Sand 100". */
    public String board() {
        List<String> out = new ArrayList<>();
        for (String w : city.wants()) out.add(RivalCityWorld.itemName(w) + " " + pays(w));
        return out.isEmpty() ? "" : "It wants, and pays for a crate: " + String.join(", ", out) + ".";
    }

    /** Whether a town knows a city's prices without asking: as it knows its true numbers. */
    public static boolean known(MinecraftServer server, RivalCity c, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        return CitySheet.known(RivalCityData.get(server).standing(c.id(), t.id(), online), RivalCities.relation(server, c, t), online);
    }

    // ---- price news ---------------------------------------------------------------------------------------------------

    /** A place the news could be of: a met city, its market now and how far it is from the town's Hall. */
    private record Place(RivalCity city, CityMarket market, double far) {}

    /**
     * The best price news a chief has for a town: the most urgent thing that has made some met city pay well, the nearest first,
     * else a speciality one met city has cheap that another is short of, by the most to be made.
     */
    public static Optional<String> news(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<Place> places = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || !c.get().placed() || data.existing(id, t.id()).filter(CityStanding::met).isEmpty()
                    || Sieges.on(server, id).filter(s -> s.town.equals(t.id())).isPresent()) continue;
            places.add(new Place(c.get(), of(server, c.get(), t.id()), RivalActs.distance(c.get(), t)));
        }
        places.sort(Comparator.comparingDouble(Place::far));
        for (CityPrices.Event e : CityPrices.Event.values())
            for (Place p : places) if (p.market.events.contains(e)) return Optional.of(CityPrices.news(e, p.city.name()));
        String best = null;
        int most = 0;
        for (Place from : places) {
            OptionalInt asks = from.market.asks(t);
            if (asks.isEmpty()) continue;
            String good = from.city.speciality();
            for (Place to : places) {
                if (to == from || !to.market.band(good).wanted()) continue;
                int gain = to.market.pays(good) - asks.getAsInt();
                if (gain <= most) continue;
                most = gain;
                best = CityPrices.deal(from.city.name(), RivalCityWorld.itemName(good), to.city.name());
            }
        }
        return Optional.ofNullable(best);
    }
}

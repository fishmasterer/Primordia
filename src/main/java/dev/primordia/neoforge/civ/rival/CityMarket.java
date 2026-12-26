package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.IncomeTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.core.civ.rival.CityPrices;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.PriceBand;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownGoodsMap;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.WarPacts;
import dev.primordia.neoforge.clock.WorldClock;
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
 * What a rival city pays for each good now, and what its keeper asks ({@link CityPrices}, {@code docs/city-prices.md}). How far
 * each good has been pushed is the city's own, the same for every town, and kept in {@link RivalCityData}. One of these is a
 * look at a city at one moment: take a new one after a sale.
 */
public final class CityMarket {
    private final MinecraftServer server;
    private final RivalCity city;
    private final Set<CityPrices.Event> events;
    private final long today;

    private CityMarket(MinecraftServer server, RivalCity city, Set<CityPrices.Event> events, long today) {
        this.server = server;
        this.city = city;
        this.events = events;
        this.today = today;
    }

    /** A city's prices for a town. A siege's prices are for those outside it, never for the towns that fight it. */
    public static CityMarket of(MinecraftServer server, RivalCity c, UUID town) {
        long today = WorldClock.day(server);
        Set<CityPrices.Event> events = EnumSet.noneOf(CityPrices.Event.class);
        if (Sieges.on(server, c.id()).filter(s -> !s.fights(town)).isPresent()) events.add(CityPrices.Event.SIEGE);
        CityPrices.hunger((double) c.amount(Resource.FOOD) / Math.max(1, RivalCityRules.upkeep(c))).ifPresent(events::add);
        if (c.lastDefeatDay() >= 0 && today - c.lastDefeatDay() <= RivalCityRules.RECENT_DEFEAT) events.add(CityPrices.Event.RAIDED);
        if (Dealings.atWar(server, c)) events.add(CityPrices.Event.WAR);
        long feast = RivalActs.Data.get(server).festival(c.id());
        if (feast >= 0 && today - feast < CityPrices.FESTIVAL_DAYS) events.add(CityPrices.Event.FESTIVAL);
        return new CityMarket(server, c, events, today);
    }

    public Set<CityPrices.Event> events() {
        return Set.copyOf(events);
    }

    private static CityPrices.Kind kind(String item) {
        ResourceLocation id = ResourceLocation.tryParse(item);
        return CityPrices.kind(item, id != null && TownGoodsMap.foodValue(new ItemStack(BuiltInRegistries.ITEM.get(id))) > 0);
    }

    private int over(String item) {
        return RivalCityData.get(server).over(city, item, today);
    }

    private PriceBand band(String item, int over) {
        return CityPrices.band(city, item, kind(item), events, over);
    }

    /** How dear a good is there now. */
    public PriceBand band(String item) {
        return band(item, over(item));
    }

    private int pays(PriceBand band) {
        return SellBack.difficulty(server).pays(TownIncome.crate(band));
    }

    /** What the city pays the town's fund for a crate of it now. */
    public int pays(String item) {
        return pays(band(item));
    }

    /**
     * What its keeper asks a town for a lot of its speciality, or empty if it won't sell. It goes by what would be left once the
     * lot is gone, which is what the city would then pay for it: bought and sold back at once, a lot never makes money.
     */
    public OptionalInt asks(Town t) {
        CityStanding s = RivalCityData.get(server).standing(city.id(), t.id(), TownSavedData.get(server).onlineDays(t.id()));
        PriceBand left = band(city.speciality(), CityPrices.hold(over(city.speciality()) - 1, city.level()));
        boolean helped = WarPacts.helped(server, city.id(), t.id()); // it helped take the city, and buys there as its holder does
        return MarketRules.price(pays(left), IncomeTuning.now().markUp(), helped ? 0 : RivalCities.relation(server, city, t),
                helped ? Optional.of(HeldKind.OCCUPIED) : s.held().map(CityStanding.Held::kind));
    }

    /** Moves the city's stock of a good by some crates: up when it is sold some, down when a lot is bought. Something to eat also feeds it. */
    public void moved(String item, int crates) {
        RivalCityData.get(server).move(city, item, crates, today);
        if (crates > 0 && kind(item) == CityPrices.Kind.FOOD) RivalCities.payStock(server, city.id(), Resource.FOOD, (long) crates * CityPrices.CRATE_FOOD);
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
                    || Sieges.on(server, id).filter(s -> s.fights(t.id())).isPresent()) continue;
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

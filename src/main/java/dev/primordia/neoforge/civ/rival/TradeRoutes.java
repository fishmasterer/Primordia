package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeRace;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.work.Building;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;

/**
 * The Trade route, first part (civilization-win-routes.md 2.1, without contracts, robbery or the buyout). Open a
 * route at a city's market keeper; carry crates of what it wants, in person or by your Market's crews; ride a road or
 * a rail to it to raise the route's grade, which sets how many deliveries count a day.
 */
public final class TradeRoutes {
    private TradeRoutes() {}

    /** A ride in progress: samples taken since the rider left their town's land, and how many were on road or rail. */
    record Ride(int samples, int road, int rail) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Ride>> rides = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a ride in progress, a restart starts it again

    static void register() {
        WorldClock.everyPlayer(20, TradeRoutes::sample);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> rides.get().remove(e.getEntity().getUUID()));
    }

    static String R = TradeRoute.ROUTE;

    static int get(MinecraftServer server, UUID city, UUID town, String key) {
        return RivalCities.progress(server, city, town, R, key);
    }

    static void put(MinecraftServer server, UUID city, UUID town, String key, int value) {
        RivalCities.putProgress(server, city, town, R, key, value);
    }

    public static boolean isOpen(MinecraftServer server, UUID city, UUID town) {
        return get(server, city, town, TradeRoute.OPEN) > 0;
    }

    static long online(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    /** The grade deliveries count at today: a Mercantile town's new route runs at Road for its first 3 days (2.3). */
    public static TradeRoute.Grade grade(MinecraftServer server, UUID city, Town town) {
        TradeRoute.Grade g = TradeRoute.Grade.of(get(server, city, town.id(), TradeRoute.GRADE));
        // A road the Earthworks crew paved end to end is a Road without a grading ride (roads design, step 2).
        if (g.ordinal() < TradeRoute.Grade.ROAD.ordinal() && dev.primordia.neoforge.civ.road.Roads.paved(server, town.id(), city)) g = TradeRoute.Grade.ROAD;
        boolean fresh = online(server, town.id()) - get(server, city, town.id(), "opened") < 3;
        if (town.style() == TownStyle.MERCANTILE && fresh && g.ordinal() < TradeRoute.Grade.ROAD.ordinal()) return TradeRoute.Grade.ROAD;
        return g;
    }

    /** Deliveries already counted today. */
    public static int doneToday(MinecraftServer server, UUID city, UUID town) {
        return get(server, city, town, TradeRoute.DAY) == (int) online(server, town) ? get(server, city, town, TradeRoute.TODAY) : 0;
    }

    /**
     * Everything about the town's trade with one city, for the Atlas's Trade page: what chat said once, kept where it
     * can be read again (0.24.6 playtest: "things like these should have a dedicated menu").
     */
    public static List<String> book(MinecraftServer server, RivalCity c, Town town) {
        List<String> out = new ArrayList<>();
        if (!isOpen(server, c.id(), town.id())) {
            boolean free = town.style() == TownStyle.MERCANTILE;
            out.add("No route yet. Open one with its market keeper: " + (free ? "free for a Mercantile town" : Money.text(CivTuning.money(TradeRoute.OPEN_COST)).getString())
                    + ", " + dev.primordia.core.civ.rival.AtlasView.opensWhen(dev.primordia.core.civ.rival.TradeRoute.OPENS) + ".");
            if (CityMarket.known(server, c, town)) out.add("  Its market keeper: " + KeeperMarket.offer(server, c, town));
            return out;
        }
        if (Dealings.paused(server, c.id(), town.id())) out.add("Stopped: your leader or a steward can start it again with its governor.");
        TradeRoute.Grade g = grade(server, c.id(), town);
        out.add("Route: " + TradeRoute.describe(g, doneToday(server, c.id(), town.id()), Doors.more(server, c.id())) + ".");
        if (LowCities.is(c)) out.add("  " + Doors.line(server, c, town.id()).getString());
        HomeMarkets.book(server, c).ifPresent(x -> out.add("  " + x.getString()));
        if (g != TradeRoute.Grade.RAIL)
            out.add("  Raise it: ride to the city along a road (" + TradeRoute.Grade.ROAD.perDay + " a day) or a rail (" + TradeRoute.Grade.RAIL.perDay + " a day).");
        OptionalDouble gap = dev.primordia.neoforge.civ.travel.Waystations.gap(server, town, c);
        out.add(gap.isEmpty() ? "  Road: guarded by Waystations all the way."
                : "  Road: unguarded near " + dev.primordia.neoforge.civ.travel.Waystations.where(
                        dev.primordia.neoforge.civ.travel.Waystations.point(server, town, c, gap.getAsDouble())) + ". Robbers can strike there; a Waystation guards it.");
        out.add("Deliver: a crate of " + TradeRoute.CRATE + " of one item to its market keeper. The less it has of a good the more it pays, and the more Trade rises. Each crate you sell adds to its stock and lowers that price until it is used up.");
        if (CityMarket.known(server, c, town)) {
            String board = CityMarket.of(server, c, town.id()).board();
            if (!board.isEmpty()) out.add("  " + board);
        } else {
            List<String> wants = new ArrayList<>();
            for (String w : c.wants()) wants.add(RivalCityWorld.itemName(w));
            if (!wants.isEmpty()) out.add("  Wants " + String.join(", ", wants) + ". Go there, or become Friendly, to learn its prices.");
        }
        out.add("  Sells: " + RivalCityWorld.itemName(c.speciality()) + "." + (CityMarket.known(server, c, town) ? " " + KeeperMarket.offer(server, c, town) : ""));
        out.add("Deliveries made: " + get(server, c.id(), town.id(), TradeRoute.DELIVERIES) + ".");
        int kept = Integer.bitCount(get(server, c.id(), town.id(), dev.primordia.core.civ.rival.TradeContracts.DONE));
        out.add("Contracts kept: " + kept + "/3. A new one is offered with the Trade bar at " + dev.primordia.core.civ.rival.TradeContracts.AT[0] + ", "
                + dev.primordia.core.civ.rival.TradeContracts.AT[1] + " and " + dev.primordia.core.civ.rival.TradeContracts.AT[2] + ".");
        TradeDeals.status(server, c, town).ifPresentOrElse(st -> out.add("  " + st), () -> out.add("  No contract on offer right now."));
        return out;
    }

    // ---- opening ----------------------------------------------------------------------------------------------

    /** Opens a route for the player's town at this city, paid from its fund if they may spend it, else from their purse. Returns whether it opened. */
    public static boolean open(ServerPlayer p, UUID cityId) {
        var server = p.server;
        Optional<Town> t = RivalCities.townOf(server, p.getUUID());
        Optional<RivalCity> c = RivalCityData.get(server).get(cityId);
        if (t.isEmpty() || c.isEmpty()) return false;
        Town town = t.get();
        boolean free = town.style() == TownStyle.MERCANTILE;
        Optional<String> no = refusal(server, c.get(), town, Money.reach(p, town.id()));
        if (no.isEmpty() && !free && !Money.payForTown(p, town.id(), CivTuning.money(TradeRoute.OPEN_COST), MoneyRules.TRADE)) return false;
        if (no.isEmpty()) opened(server, c.get(), town);
        else {
            p.displayClientMessage(Component.literal(no.get()).withStyle(ChatFormatting.RED), true); // a refusal: the action bar
            return false;
        }
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, "civ.trade_routes.trade_route_open_bring", c.get().name(), (free ? ", free for a Mercantile town" : ""), TradeRoute.CRATE);
        return true;
    }

    /** Why a town can't open a route to a city now, if it can't. */
    public static Optional<String> refusal(MinecraftServer server, RivalCity c, Town town) {
        return refusal(server, c, town, Money.fund(server, town.id()));
    }

    private static Optional<String> refusal(MinecraftServer server, RivalCity c, Town town, long money) {
        int relation = RivalCities.relation(server, c, town);
        return TradeRoute.openRefusal(isOpen(server, c.id(), town.id()), relation,
                money, town.style() == TownStyle.MERCANTILE).map(no -> switch (no) {
                    case ALREADY_OPEN -> "Your route to " + c.name() + " is already open.";
                    case RELATION -> c.name() + " will open a route " + dev.primordia.core.civ.rival.AtlasView.opensWhen(dev.primordia.core.civ.rival.TradeRoute.OPENS) + ".";
                    case MONEY -> "Opening a route costs " + Money.text(CivTuning.money(TradeRoute.OPEN_COST)).getString() + " from your town's fund.";
                });
    }

    /** Opens the town's route to a city from its fund, whoever is there to do it. Returns why not, if it can't. */
    public static Optional<String> open(MinecraftServer server, RivalCity c, Town town) {
        Optional<String> no = refusal(server, c, town);
        if (no.isPresent()) return no;
        if (town.style() != TownStyle.MERCANTILE) Money.charge(server, town.id(), CivTuning.money(TradeRoute.OPEN_COST), MoneyRules.TRADE);
        opened(server, c, town);
        return Optional.empty();
    }

    private static void opened(MinecraftServer server, RivalCity c, Town town) {
        put(server, c.id(), town.id(), TradeRoute.OPEN, 1);
        put(server, c.id(), town.id(), "opened", (int) online(server, town.id()));
    }

    // ---- delivering -------------------------------------------------------------------------------------------

    /** What one delivery did, for messages and tests. */
    public record Delivered(TradeRoute.Worth worth, int loyaltyGained, int paid) {}

    /**
     * One crate of {@code item} reaches the city for the town, if the route is open and today's deliveries aren't
     * used up. Applies the loyalty (through the trait), +{@link RivalCityRules#DELIVERY} relation and the counters.
     */
    public static Optional<Delivered> deliver(MinecraftServer server, UUID cityId, Town town, String item) {
        return deliver(server, cityId, town, item, 0);
    }

    /** As {@link #deliver(MinecraftServer, UUID, Town, String)}, with {@code extra} more allowed today (a crewed vehicle's). To a city below it goes by its door. */
    public static Optional<Delivered> deliver(MinecraftServer server, UUID cityId, Town town, String item, int extra) {
        return deliver(server, cityId, town, item, extra, through(server, cityId, town.id()));
    }

    /** The toll on what a crew brings by itself: that of a low city's door. A land city's people see to what comes by the road. */
    private static double through(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).get(city).map(c -> Doors.toll(server, c, town)).orElse(0.0);
    }

    private static Optional<Delivered> deliver(MinecraftServer server, UUID cityId, Town town, String item, int extra, double toll) {
        return isOpen(server, cityId, town.id()) ? deliver(server, cityId, town, item, extra, toll, 1) : Optional.empty();
    }

    /** Without asking for an open route, which a hero needs only at a city the town doesn't hold. {@code size} is what it is worth beside a crate of a cart's. */
    private static Optional<Delivered> deliver(MinecraftServer server, UUID cityId, Town town, String item, int extra, double toll, double size) {
        Optional<RivalCity> c = RivalCityData.get(server).get(cityId);
        if (c.isEmpty() || dev.primordia.neoforge.civ.war.Sieges.shut(server, cityId)) return Optional.empty(); // besieged, nothing gets in
        int done = doneToday(server, cityId, town.id());
        if (TradeRoute.left(grade(server, cityId, town), done, Doors.more(server, cityId) + extra) <= 0) return Optional.empty();
        CityMarket market = CityMarket.of(server, c.get(), town.id()).with(toll);
        int paid = (int) Math.round(market.pays(item) * size);
        Delivered d = count(server, c.get(), town, item, market.band(item), paid, size);
        market.moved(item, 1);
        Money.earnFund(server, town.id(), paid, MoneyRules.CRATES);
        Doors.passed(server, c.get(), 1, toll > 0 ? dev.primordia.core.civ.rival.DoorRules.toll(paid) : 0);
        return Optional.of(d);
    }

    /**
     * One crate counts for a town's route: loyalty, relation, the day's deliveries and any deal. Who is paid for it is the caller's.
     * A crate the town bought there a few days ago wins no loyalty, as one of the city's speciality doesn't.
     */
    static Delivered count(MinecraftServer server, RivalCity c, Town town, String item, dev.primordia.core.civ.rival.PriceBand band, int paid) {
        return count(server, c, town, item, band, paid, 1);
    }

    private static Delivered count(MinecraftServer server, RivalCity c, Town town, String item, dev.primordia.core.civ.rival.PriceBand band, int paid, double size) {
        UUID cityId = c.id();
        int done = doneToday(server, cityId, town.id());
        TradeRoute.Worth w = TradeRoute.worth(item, band, Markets.broughtBack(server, c, town.id(), item) ? item : c.speciality());
        boolean holds = RivalCityData.get(server).existing(cityId, town.id()).filter(s -> s.holds()).isPresent();
        int worth = w.loyalty() == 0 ? 0 : TradeRace.hundredths(size * TradeRace.value(band), 1 + RivalMinds.held(server, town), RivalCities.relation(server, c, town));
        int gained = w.loyalty() == 0 ? 0 : holds ? RivalCities.addLoyalty(server, cityId, town.id(), (int) Math.round(w.loyalty() * size), w.source()) : RivalCities.add(server, c, town, worth, w.source());
        if (holds && worth > 0) Races.push(server, cityId, dev.primordia.core.civ.rival.Bar.TRADE, town.id(), worth); // a rival who leads there falls back by what it is worth
        RivalCities.warm(server, cityId, town.id(), RivalCityRules.DELIVERY, "a delivery");
        long online = online(server, town.id());
        TradeDeals.delivered(server, cityId, town.id(), paid);
        put(server, cityId, town.id(), TradeRoute.DAY, (int) online);
        put(server, cityId, town.id(), TradeRoute.TODAY, done + 1);
        put(server, cityId, town.id(), TradeRoute.DELIVERIES, get(server, cityId, town.id(), TradeRoute.DELIVERIES) + 1);
        put(server, cityId, town.id(), TradeRoute.LAST_DELIVERY, (int) online);
        Dealings.put(server, cityId, town.id(), dev.primordia.core.civ.rival.CityDealings.PAUSE_USED, 0);
        dev.primordia.neoforge.civ.travel.Waystations.cratePassed(server, town, c); // posts on the way grow (roads design, step 6)
        TradeDeals.delivered(server, cityId, town, item);
        return new Delivered(w, gained, paid);
    }

    /** What a hero would bring to a city from the town's Market: which good, how many of it, and by how many hundredths of a point it moves the Trade bar there. */
    public record Load(String item, int n, int moves) {}

    /** What a hero who carries so many {@code crates}, where a cart has 6, would bring to a city now; empty if the Market has no full load of anything. */
    public static Optional<Load> load(MinecraftServer server, RivalCity c, Town town, double crates) {
        int n = Math.max(1, (int) Math.round(TradeRoute.CRATE * crates / CART));
        return pick(server, marketStores(server, town), c.id(), town, n).map(item -> {
            TradeRoute.Worth w = TradeRoute.worth(item, CityMarket.of(server, c, town.id()).band(item), Markets.broughtBack(server, c, town.id(), item) ? item : c.speciality());
            int by = w.loyalty() == 0 ? 0 : TradeRace.hundredths(crates / CART * TradeRace.value(w.band()), 1 + RivalMinds.held(server, town), RivalCities.relation(server, c, town));
            return new Load(item, n, by);
        });
    }

    /** The crates of a cart that {@link TradeRace#value} is worth. */
    private static final double CART = 6;

    /**
     * A hero's delivery of a day, taken from the town's Market. It counts as one of the route's, and at a city the town holds, where whoever leads the
     * Trade bar is a rival, it pulls them back. Returns by how many hundredths of a point the bar moved; empty if nothing could be delivered.
     */
    public static Optional<Integer> hero(MinecraftServer server, RivalCity c, Town town, double crates) {
        Load l = load(server, c, town, crates).orElse(null);
        if (l == null) return Optional.empty();
        var bar = dev.primordia.core.civ.rival.Bar.TRADE;
        int was = Races.stands(server, c.id(), town.id(), bar);
        if (deliver(server, c.id(), town, l.item, 0, through(server, c.id(), town.id()), crates / CART).isEmpty()) return Optional.empty();
        take(marketStores(server, town), l.item, l.n);
        return Optional.of(Races.stands(server, c.id(), town.id(), bar) - was);
    }

    /** What a hero would have delivered is gone. */
    public static void lose(MinecraftServer server, RivalCity c, Town town, double crates) {
        load(server, c, town, crates).ifPresent(l -> take(marketStores(server, town), l.item, l.n));
    }

    /** Crates that still count for a town's route today, with what its door lets through. */
    public static int left(MinecraftServer server, RivalCity c, Town t) {
        return TradeRoute.left(grade(server, c.id(), t), doneToday(server, c.id(), t.id()), Doors.more(server, c.id()));
    }

    /** A town's route and what it still carries today, in a line. */
    public static String describe(MinecraftServer server, RivalCity c, Town t) {
        return TradeRoute.describe(grade(server, c.id(), t), doneToday(server, c.id(), t.id()), Doors.more(server, c.id()));
    }

    /** Test hook: a crate from the player's hand, wherever they stand. */
    public static void forTestsHand(ServerPlayer p, RivalCity c) { handOver(p, c, p.getMainHandItem()); }

    /** The player hands the keeper a crate from their hand. */
    static void handOver(ServerPlayer p, RivalCity c, ItemStack held) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) return;
        if (Dealings.paused(p.server, c.id(), t.get().id())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.is_stopped", c.name());
            return;
        }
        String item = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
        if (held.getCount() < TradeRoute.CRATE) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.trade_routes.delivery_crate_one_item", TradeRoute.CRATE);
            return;
        }
        if (left(p.server, c, t.get()) <= 0) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.trade_routes.has_carried_all_can", grade(p.server, c.id(), t.get()).displayName.toLowerCase(), c.name());
            return;
        }
        Optional<Delivered> d = deliver(p.server, c.id(), t.get(), item, 0, Doors.due(p, c, t.get().id()));
        if (d.isEmpty()) return;
        held.shrink(TradeRoute.CRATE);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRADE_DEAL.get(), SoundSource.NEUTRAL, 1, 1);
        dev.primordia.neoforge.civ.Cheer.thanks(p.serverLevel(), p.blockPosition(), 2);
        tell(p, c, t.get(), d.get());
    }

    static void tell(ServerPlayer p, RivalCity c, Town t, Delivered d) {
        var s = RivalCityData.get(p.server).standing(c.id(), t.id(), online(p.server, t.id()));
        Notify.news(p, Notify.Tone.HINT, "civ.trade_routes.took_crate_loyalty_now", c.name(), "\"" + d.worth().band().says + "\"", s.holds() ? "loyalty" : "Trade", d.loyaltyGained(),
                s.holds() ? s.loyalty() : s.bar(dev.primordia.core.civ.rival.Bar.TRADE), describe(p.server, c, t), Money.text(d.paid()));
    }

    // ---- crews ------------------------------------------------------------------------------------------------

    /**
     * At dawn your Market's crews take crates from chests and barrels on its plot, up to each route's deliveries for
     * the day: what the city pays most for first. Returns deliveries made.
     */
    public static int crews(MinecraftServer server, Town town) {
        TradeDeals.dayPass(server, town);
        RivalCityData data = RivalCityData.get(server);
        List<Container> stores = marketStores(server, town);
        Robbery.dawn(server, town, stores); // a hostile rival may stop one caravan (trade-risk-design.md)
        if (stores.isEmpty()) return 0; // no finished Market with a chest: no crews
        int made = 0;
        for (UUID cityId : data.atlas(town.id())) {
            if (!isOpen(server, cityId, town.id()) || Dealings.paused(server, cityId, town.id()) || Robbery.holds(server, town.id(), cityId)) continue;
            Optional<RivalCity> c = data.get(cityId);
            if (c.isEmpty()) continue;
            // A cargo vehicle that knows this road, parked at the Market: its hold goes first and it carries more (caravan-design.md).
            Optional<dev.primordia.neoforge.civ.vehicle.VehicleEntity> v = dev.primordia.neoforge.civ.vehicle.Caravans.parked(server, town, cityId);
            int extra = v.map(dev.primordia.neoforge.civ.vehicle.Caravans::extra).orElse(0);
            List<Container> from = stores;
            if (v.isPresent()) {
                from = new ArrayList<>();
                from.add(v.get().hold());
                from.addAll(stores);
            }
            while (TradeRoute.left(grade(server, cityId, town), doneToday(server, cityId, town.id()), Doors.more(server, cityId) + extra) > 0) {
                Optional<String> item = pick(server, from, cityId, town);
                if (item.isEmpty() || deliver(server, cityId, town, item.get(), extra).isEmpty()) break;
                take(from, item.get(), TradeRoute.CRATE);
                made++;
            }
            TradeDeals.tradingPost(server, c.get(), town, stores);
        }
        made += dev.primordia.neoforge.civ.TownTrade.crews(server, town, stores); // routes to other teams' towns
        return made;
    }

    /** Chests and barrels standing on the town's finished Market plots, or across a Market that fills a ward. */
    public static List<Container> marketStores(MinecraftServer server, Town town) {
        List<Container> out = new ArrayList<>();
        Optional<ServerLevel> lvl = RivalCities.level(server, town.hall().dim());
        if (lvl.isEmpty()) return out;
        BlockPos hall = new BlockPos(town.hall().x(), town.hall().y(), town.hall().z());
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town.id())) {
            if (b.kind() != TownBuilding.MARKET || !b.done()) continue;
            BlockPos o = TownBuildings.origin(hall, b, hall.getY());
            int reach = b.ward() ? dev.primordia.core.civ.CityGrid.WARD / 2 : dev.primordia.core.civ.CityPlan.PLOT / 2;
            for (Container ct : Building.containers(lvl.get(), o, 10)) {
                BlockPos at = ((net.minecraft.world.level.block.entity.BlockEntity) ct).getBlockPos();
                if (Math.abs(at.getX() - o.getX()) <= reach && Math.abs(at.getZ() - o.getZ()) <= reach && Math.abs(at.getY() - o.getY()) <= 6) out.add(ct);
            }
        }
        return out;
    }

    /** The full crate in these stores that the city pays a town most for now: of two alike, what it wants, then the first by name. */
    public static Optional<String> pick(MinecraftServer server, List<Container> stores, UUID city, Town town) {
        return pick(server, stores, city, town, TradeRoute.CRATE);
    }

    private static Optional<String> pick(MinecraftServer server, List<Container> stores, UUID city, Town town, int n) {
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (c.isEmpty()) return Optional.empty();
        CityMarket market = CityMarket.of(server, c.get(), town.id());
        java.util.Comparator<String> best = java.util.Comparator.comparing(market::band);
        return crates(stores, n).stream().max(best.thenComparing(i -> c.get().wants().contains(i)).thenComparing(java.util.Comparator.reverseOrder()));
    }

    /** Every item these stores hold {@code n} of, which is a full crate for a cart. */
    private static List<String> crates(List<Container> stores, int n) {
        Map<String, Integer> have = new HashMap<>();
        for (Container ct : stores)
            for (int i = 0; i < ct.getContainerSize(); i++) {
                ItemStack s = ct.getItem(i);
                if (!s.isEmpty() && s.getMaxStackSize() >= TradeRoute.CRATE)
                    have.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
            }
        return have.entrySet().stream().filter(e -> e.getValue() >= n).map(Map.Entry::getKey).toList();
    }

    public static void take(List<Container> stores, String item, int n) {
        for (Container ct : stores)
            for (int i = 0; i < ct.getContainerSize() && n > 0; i++) {
                ItemStack s = ct.getItem(i);
                if (s.isEmpty() || !BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(item)) continue;
                int k = Math.min(n, s.getCount());
                s.shrink(k);
                n -= k;
                ct.setChanged();
            }
    }

    // ---- grading by riding --------------------------------------------------------------------------------------

    /** Road blocks: paths, gravel and stonework, as the design says; slabs of them count. */
    static final Set<Block> ROAD = Set.of(Blocks.DIRT_PATH, Blocks.GRAVEL, Blocks.COBBLESTONE, Blocks.STONE, Blocks.SMOOTH_STONE,
            Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.POLISHED_ANDESITE,
            Blocks.POLISHED_DIORITE, Blocks.POLISHED_GRANITE, Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES,
            Blocks.POLISHED_DEEPSLATE, Blocks.BRICKS, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.MUD_BRICKS,
            Blocks.TUFF_BRICKS, Blocks.POLISHED_TUFF, Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE);

    /** Whether a block counts as road for grading, and for a road crew skipping a stretch paved by hand. */
    public static boolean isRoadBlock(BlockState s) {
        return road(s);
    }

    static boolean road(BlockState s) {
        return ROAD.contains(s.getBlock()) || s.is(BlockTags.SLABS) || s.is(BlockTags.STAIRS);
    }

    /**
     * Once a second for a town member: on the town's own land a ride starts; outside it the ground under them is
     * sampled; arriving on a city's land with an open route, the ride grades the route (it only ever goes up).
     */
    static void sample(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || p.isSpectator()) { rides.get().remove(p.getUUID()); return; }
        Optional<Claimant> owner = Claims.ownerAt(p.server, p.level().dimension(), p.blockPosition());
        if (owner.isPresent() && owner.get().equals(new Claimant(Claimant.SETTLEMENT, t.get().id()))) {
            rides.get().put(p.getUUID(), new Ride(0, 0, 0));
            dev.primordia.neoforge.civ.road.Roads.rideHome(p);
            return;
        }
        Ride r = rides.get().get(p.getUUID());
        if (r == null) return;
        if (owner.isEmpty() || !owner.get().kind().equals(Claimant.CITY)) dev.primordia.neoforge.civ.road.Roads.rideStep(p);
        if (owner.isPresent() && owner.get().kind().equals(Claimant.CITY)) {
            rides.get().remove(p.getUUID());
            arrive(p, t.get(), owner.get().id(), r);
            return;
        }
        Entity body = p.getRootVehicle();
        boolean rail = body instanceof AbstractMinecart;
        boolean onRoad = false;
        BlockPos at = body.blockPosition();
        for (int dy = 0; dy <= 2 && !rail && !onRoad; dy++) {
            BlockState s = p.level().getBlockState(at.below(dy));
            if (s.is(BlockTags.RAILS)) rail = true;
            else if (!s.isAir()) onRoad = road(s);
            if (!s.isAir()) break;
        }
        rides.get().put(p.getUUID(), new Ride(r.samples() + 1, r.road() + (onRoad ? 1 : 0), r.rail() + (rail ? 1 : 0)));
    }

    static void arrive(ServerPlayer p, Town town, UUID cityId, Ride r) {
        if (!isOpen(p.server, cityId, town.id())) return;
        String name = RivalCityData.get(p.server).get(cityId).map(RivalCity::name).orElse("the city");
        dev.primordia.neoforge.civ.vehicle.Caravans.arrived(p, town, cityId, name);
        dev.primordia.neoforge.civ.road.Roads.arrived(p, town, cityId, name);
        Optional<TradeRoute.Grade> g = TradeRoute.graded(r.samples(), r.road(), r.rail());
        if (g.isEmpty()) return;
        int now = get(p.server, cityId, town.id(), TradeRoute.GRADE);
        if (g.get().ordinal() > now) {
            put(p.server, cityId, town.id(), TradeRoute.GRADE, g.get().ordinal());
            TradeDeals.graded(p.server, cityId, town, g.get().ordinal());
            Notify.toast(p, "civ.toast.route_grew", Notify.text("civ.trade_routes.route_now_deliveries_day", name, g.get().displayName.toLowerCase(), g.get().perDay));
        } else if (g.get().ordinal() < TradeRoute.Grade.RAIL.ordinal() && now <= g.get().ordinal()) {
            int pct = (int) Math.round(100.0 * (g.get() == TradeRoute.Grade.ROAD ? r.rail() : r.road() + r.rail()) / r.samples());
            Notify.bar(p, Notify.Tone.NOTE, "civ.trade_routes.that_ride_was_on", name, pct, (g.get() == TradeRoute.Grade.ROAD ? "rails" : "road"), Math.round(TradeRoute.ON_GRADE * 100));
        }
    }

    /** For tests: a finished ride's grading, as if the player had just arrived. */
    public static void arriveForTest(ServerPlayer p, Town town, UUID city, int samples, int road, int rail) {
        arrive(p, town, city, new Ride(samples, road, rail));
    }
}

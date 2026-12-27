package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityBargain;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityDemands;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.BargainOfferPayload;
import dev.primordia.neoforge.network.BargainPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The bargaining table with a rival city's chief ({@code docs/city-dealings.md}, "The bargaining table"; rules: {@link CityBargain}): credits and
 * goods either way, a war or an end to trade asked for, and tribute answered. The town's fund pays, goods come from the player's bag and
 * their town's vehicles near by, and the keeper's purse pays for the city.
 */
public final class Bargains {
    private Bargains() {}

    private static final String WAR = "war:", EMBARGO = "embargo:";

    /** Whether this player can sit down with the chief now: there is tribute to answer, a gift to give or a deal to make. */
    static boolean open(ServerPlayer p, RivalCity c, Town t) {
        return Dealings.open(p.server, c, t) && Dealings.may(p, t)
                && (Dealings.demanded(p.server, c.id(), t.id()) > 0 || gift(p.server, c, t) || asks(p.server, c, t));
    }

    private static boolean gift(MinecraftServer server, RivalCity c, Town t) {
        return Dealings.takesGifts(server, c, t) && !Dealings.hadGift(server, c, t);
    }

    /** Whether the city would hear what the town wants: not while it demands tribute, dislikes the town that much, or bargained lately. */
    private static boolean asks(MinecraftServer server, RivalCity c, Town t) {
        return Dealings.demanded(server, c.id(), t.id()) <= 0 && RivalCities.relation(server, c, t) > RivalCityRules.HOSTILE && !Dealings.paused(server, c.id(), t.id())
                && CityBargain.rested(Dealings.get(server, c.id(), t.id(), CityBargain.DAY), Dealings.online(server, t.id()));
    }

    /** What the city could promise, and for how much. */
    private static List<BargainPayload.Promise> promises(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        List<BargainPayload.Promise> out = new ArrayList<>();
        if (Dealings.pact(server, c.id(), t.id()).isEmpty() && Dealings.pactRefusal(p, c, t).isEmpty())
            for (RivalCity o : Dealings.pactTargets(server, c, t)) {
                int price = CityBargain.war(Dealings.pactChance(server, c, t, o));
                out.add(new BargainPayload.Promise(WAR + o.id(), true, o.name(), price < 0 ? -SellBack.difficulty(server).pays(-price) : price));
            }
        int price = CityBargain.embargo(RivalCities.trueRelation(server, c, t));
        for (RivalCity o : Demands.partners(server, c, t)) out.add(new BargainPayload.Promise(EMBARGO + o.id(), false, o.name(), price));
        return out;
    }

    static BargainPayload look(ServerPlayer p, RivalCity c, Town t, int chief) {
        MinecraftServer server = p.server;
        CityMarket m = CityMarket.of(server, c, t.id());
        List<MarketDesk.Slot> slots = MarketDesk.slots(p, t);
        List<BargainPayload.Row> rows = new ArrayList<>();
        double markUp = 0;
        for (String id : RivalCityRules.GOODS) {
            CityGoods.Good g = m.good(id);
            markUp = g.markUp();
            rows.add(new BargainPayload.Row(id, g.stock(), g.supply(), g.need(), g.usual(), MarketDesk.count(slots, MarketDesk.item(id)) / TradeRoute.CRATE));
        }
        boolean asks = asks(server, c, t);
        return new BargainPayload(chief, Civilizations.chief(server, c), c.name(), t.name(), RivalCities.relation(server, c, t), Money.reach(p, t.id()),
                CityBargain.most(Markets.purse(server, c), 0), Dealings.demanded(server, c.id(), t.id()), asks, gift(server, c, t), Dealings.treaty(server, c.id(), t.id()),
                markUp, rows, asks ? promises(p, c, t) : List.of());
    }

    /** Sits a player down with the chief. */
    static void show(ServerPlayer p, RivalCity c, Town t, Entity chief) {
        Net.send(p, look(p, c, t, chief.getId()));
    }

    /** What a player offers across the table. */
    public static void offer(ServerPlayer p, BargainOfferPayload msg) {
        Entity e = p.serverLevel().getEntity(msg.entity());
        if (e == null || e.distanceTo(p) > CityTalk.REACH || !RivalCityWorld.CHIEF.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) return;
        Optional<RivalCity> c = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (c.isEmpty() || t.isEmpty() || RivalCityWorld.shut(p, c.get().id()) || !open(p, c.get(), t.get())) return;
        Optional<ChiefTalk.Reply> said = deal(p, c.get(), t.get(), msg);
        if (said.isPresent()) CityTalk.answered(p, c.get(), t.get(), e, said.get(), with(p.server, msg));
        else show(p, c.get(), t.get(), e);
    }

    /** The city the first promise is about, for the chief's words. */
    private static String with(MinecraftServer server, BargainOfferPayload msg) {
        return msg.promises().stream().findFirst().map(Bargains::id).flatMap(id -> RivalCityData.get(server).get(id)).map(RivalCity::name).orElse("");
    }

    private static UUID id(String promise) {
        return UUID.fromString(promise.substring(promise.indexOf(':') + 1));
    }

    /** Everything is worked out again here, and either all of it happens or none. Returns the chief's answer once the deal is made. */
    static Optional<ChiefTalk.Reply> deal(ServerPlayer p, RivalCity c, Town t, BargainOfferPayload msg) {
        MinecraftServer server = p.server;
        int demands = Dealings.demanded(server, c.id(), t.id());
        CityMarket m = CityMarket.of(server, c, t.id());
        List<MarketDesk.Slot> slots = MarketDesk.slots(p, t);
        long goods = 0, wants = 0;
        for (Map.Entry<String, Integer> x : msg.crates().entrySet()) {
            int n = x.getValue();
            if (n == 0 || !RivalCityRules.GOODS.contains(x.getKey())) return refuse(p, "moved");
            CityGoods.Good g = m.good(x.getKey());
            if (n > 0 ? n > g.whole() : -(long) n * TradeRoute.CRATE > MarketDesk.count(slots, MarketDesk.item(x.getKey()))) return refuse(p, "moved");
            if (n > 0) wants += g.asksFor(n);
            else goods += g.paysFor(-n);
        }
        if (goods != msg.goods() || wants != msg.wants() || msg.pays() < 0 || msg.asks() < 0 || msg.pays() > 0 && msg.asks() > 0) return refuse(p, "moved");

        List<BargainPayload.Promise> can = msg.promises().isEmpty() ? List.of() : promises(p, c, t), made = new ArrayList<>();
        for (String id : msg.promises()) {
            Optional<BargainPayload.Promise> x = can.stream().filter(o -> o.id().equals(id)).findFirst();
            if (x.isEmpty() || made.stream().anyMatch(o -> o.war() == x.get().war())) return refuse(p, "moved"); // one war and one end to trade at a time
            made.add(x.get());
        }
        int promised = made.stream().mapToInt(BargainPayload.Promise::price).sum();
        CityBargain.Deal d = new CityBargain.Deal(msg.pays(), goods, msg.asks(), wants, promised, demands);
        boolean asked = msg.asks() > 0 || wants > 0 || !made.isEmpty(), gift = !asked && demands <= 0;
        if (msg.pays() == 0 && goods == 0 && !asked) return Optional.empty();
        if (asked && !asks(server, c, t)) return demands > 0 ? refuse(p, "moved") : refuse(p, "rested", c.name());
        if (gift && !gift(server, c, t)) return refuse(p, "moved");
        if (!CityBargain.accepts(d) || msg.asks() > CityBargain.most(Markets.purse(server, c), promised)) return refuse(p, "moved");

        // Tried on copies first: what is given makes room for what is got.
        List<ItemStack> after = new ArrayList<>();
        for (MarketDesk.Slot s : slots) after.add(s.get().copy());
        for (var x : msg.crates().entrySet()) if (x.getValue() < 0) MarketDesk.take(after, MarketDesk.item(x.getKey()), -x.getValue() * TradeRoute.CRATE);
        for (var x : msg.crates().entrySet()) if (x.getValue() > 0 && !MarketDesk.put(after, MarketDesk.item(x.getKey()), x.getValue() * TradeRoute.CRATE)) return refuse(p, "no_room");
        if (msg.pays() > 0 && !Money.payForTown(p, t.id(), msg.pays(), demands > 0 ? MoneyRules.TRIBUTE : gift ? MoneyRules.CITY_GIFT : MoneyRules.PACT)) return refuse(p, "no_money", Money.text(msg.pays()));

        for (int i = 0; i < slots.size(); i++) if (!ItemStack.matches(slots.get(i).get(), after.get(i))) slots.get(i).set(after.get(i));
        for (var x : msg.crates().entrySet()) {
            m.moved(x.getKey(), -x.getValue());
            if (x.getValue() > 0) Markets.bought(server, c, t.id(), x.getKey(), x.getValue());
        }
        Money.earnFund(server, t.id(), msg.asks(), MoneyRules.PACT);
        Markets.pay(server, c, -Math.min(msg.asks(), CityBargain.most(Markets.purse(server, c), 0)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.8f, 1);
        int gave = (int) Math.min(Integer.MAX_VALUE, msg.pays() + goods);
        if (demands > 0) {
            Dealings.tributePaid(p, c, t, gave);
            return Optional.of(ChiefTalk.Reply.PAID);
        }
        int day = (int) Dealings.online(server, t.id()) + 1;
        if (gift) {
            int by = CityDealings.giftRelation(CityBargain.sum(d), Dealings.treaty(server, c.id(), t.id()));
            Dealings.put(server, c.id(), t.id(), CityDealings.GIFT_DAY, day);
            RivalCities.addRelation(server, c.id(), t.id(), by, "a gift");
            Dealings.news(p, t, Notify.Tone.NEWS, "civ.bargain.gift", c.name(), Money.text(gave), by);
            return Optional.of(ChiefTalk.Reply.GIFT);
        }
        Dealings.put(server, c.id(), t.id(), CityBargain.DAY, day);
        int by = CityBargain.thanks(d);
        if (by > 0) RivalCities.addRelation(server, c.id(), t.id(), by, "a good bargain");
        ChiefTalk.Reply said = ChiefTalk.Reply.KIND;
        List<String> got = new ArrayList<>();
        if (msg.asks() + wants > 0) got.add(Money.text((int) Math.min(Integer.MAX_VALUE, msg.asks() + wants)).getString());
        for (BargainPayload.Promise x : made) {
            RivalCity o = RivalCityData.get(server).get(id(x.id())).orElseThrow();
            if (x.war()) said = Dealings.joinPact(p, c, t, o, 0);
            else {
                Demands.stopTrading(server, c, t, o.id());
                if (said != ChiefTalk.Reply.PACT) said = ChiefTalk.Reply.EMBARGO;
            }
            got.add(Notify.text(x.war() ? "civ.bargain.war" : "civ.bargain.embargo", o.name()).getString());
        }
        Dealings.news(p, t, Notify.Tone.NEWS, "civ.bargain.made", c.name(), Money.text(gave), String.join(", ", got));
        return Optional.of(said);
    }

    private static Optional<ChiefTalk.Reply> refuse(ServerPlayer p, String why, Object... args) {
        return Dealings.refuse(p, "civ.bargain." + why, args);
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    /** Sits a player down with a chief, wherever they stand. Returns whether that was one, of a city that deals. */
    public static boolean forTestsOpen(ServerPlayer p, Entity e) {
        if (!RivalCityWorld.CHIEF.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) return false;
        Optional<RivalCity> c = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (c.isEmpty() || t.isEmpty() || !open(p, c.get(), t.get())) return false;
        p.teleportTo(e.getX() + 2, e.getY(), e.getZ());
        show(p, c.get(), t.get(), e);
        return true;
    }

    /** A city trades with another that it would rather not trade with. */
    public static void forTestsTrade(MinecraftServer server, RivalCity c, RivalCity with) {
        RivalActs.Data acts = RivalActs.Data.get(server);
        acts.forTestsPartner(with.id(), c.id());
        acts.putNemesis(c.id(), with.id(), CityDemands.enemyDays(), acts.round(c.id()) + 1);
    }

    /** Whether a war and an end to trade can both be asked for. */
    public static boolean forTestsPromises(ServerPlayer p, RivalCity c, Town t) {
        List<BargainPayload.Promise> all = look(p, c, t, 0).promises();
        return all.stream().anyMatch(BargainPayload.Promise::war) && all.stream().anyMatch(x -> !x.war());
    }

    /** The nearest chief's city demands tribute. */
    public static void forTestsDemand(ServerPlayer p) {
        RivalCities.townOf(p.server, p.getUUID()).ifPresent(t -> p.serverLevel().getEntitiesOfClass(Entity.class, p.getBoundingBox().inflate(8), e -> RivalCityWorld.CHIEF.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE)))
                .stream().findFirst().flatMap(RivalCityWorld::cityOf).ifPresent(id -> {
                    Dealings.put(p.server, id, t.id(), CityDealings.DEMAND, 1800);
                    Dealings.put(p.server, id, t.id(), CityDealings.DEMAND_LEFT, 3);
                }));
    }

    /** What this player's table would show. */
    public static BargainPayload forTestsLook(ServerPlayer p, RivalCity c, Town t) {
        return look(p, c, t, 0);
    }

    /** The offer a player's screen would send, with the goods priced as the market stands, and whether it was closed. */
    public static boolean forTestsDeal(ServerPlayer p, RivalCity c, Town t, int pays, int asks, Map<String, Integer> crates, List<String> promises) {
        CityMarket m = CityMarket.of(p.server, c, t.id());
        int goods = 0, wants = 0;
        for (var x : crates.entrySet()) {
            if (x.getValue() > 0) wants += m.good(x.getKey()).asksFor(x.getValue());
            else goods += m.good(x.getKey()).paysFor(-x.getValue());
        }
        return deal(p, c, t, new BargainOfferPayload(0, pays, asks, crates, promises, goods, wants)).isPresent();
    }
}

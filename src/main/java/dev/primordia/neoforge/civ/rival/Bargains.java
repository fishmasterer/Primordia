package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityBargain;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityDemands;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.CityWorth;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.people.GiftFood;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.core.civ.TownIncome;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.BargainNoPayload;
import dev.primordia.neoforge.network.BargainOfferPayload;
import dev.primordia.neoforge.network.BargainPayload;
import dev.primordia.neoforge.network.BargainPayload.Kind;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.tribe.Villages;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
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

    private static final String WAR = "war:", EMBARGO = "embargo:", CITY = "city:", OURS = "ours:";

    /** Whether this player can sit down with the chief now: there is tribute to answer, a gift to give or a deal to make. */
    public static boolean open(ServerPlayer p, RivalCity c, Town t) {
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
                out.add(new BargainPayload.Promise(WAR + o.id(), Kind.WAR, o.name(), price < 0 ? -SellBack.difficulty(server).pays(-price) : price));
            }
        int price = CityBargain.embargo(RivalCities.trueRelation(server, c, t));
        for (RivalCity o : Demands.partners(server, c, t)) out.add(new BargainPayload.Promise(EMBARGO + o.id(), Kind.END, o.name(), price));
        out.addAll(cities(p, c, t));
        return out;
    }

    /** The cities that could change hands: the ruler's own, and for the town's leader those it holds. It takes the last trade rank. */
    private static List<BargainPayload.Promise> cities(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        List<BargainPayload.Promise> out = new ArrayList<>();
        if (Markets.rank(server, p.getUUID()) < CityWorth.RANK || !Civilizations.isSeat(server, c.id()) || !RivalActs.free(server, c.id()) || !TradeAgreements.peace(server, c, t)) return out;
        RivalCityData data = RivalCityData.get(server);
        Realm realm = realm(server, c);
        List<RivalCity> theirs = new ArrayList<>(realm.cities);
        for (RivalCity o : realm.cities) theirs.addAll(Castles.of(server, o.id()));
        for (RivalCity o : theirs) if (o.placed() && !RivalCities.closed(server, o.id(), t.id()) && Sieges.on(server, o.id()).isEmpty()) out.add(new BargainPayload.Promise(CITY + o.id(), Kind.CITY, o.name(), realm.worth(server, o)));
        if (Roles.may(server, t, p.getUUID(), TownRoles.Act.LEAD))
            for (UUID id : data.citiesOf(t.id()))
                data.get(id).filter(o -> o.placed() && o.dim().equals(c.dim()) && !data.isCharter(id) && !FreeCities.is(server, id) && RivalCities.holder(server, id).filter(t.id()::equals).isPresent())
                        .filter(o -> Sieges.on(server, id).isEmpty() && LordSieges.on(server, id).isEmpty())
                        .ifPresent(o -> out.add(new BargainPayload.Promise(OURS + id, Kind.OURS, o.name(), realm.worth(server, o))));
        return out;
    }

    /** A ruler's cities, the one in their middle, how far that is from anybody else's, and how far cities of this world are apart. */
    private record Realm(RivalCity seat, List<RivalCity> cities, RivalCity middle, double border, double gap) {
        /** What the ruler counts a city as, with those that answer to it. */
        int worth(MinecraftServer server, RivalCity c) {
            boolean own = cities.stream().anyMatch(o -> o.id().equals(Civilizations.lordly(server, c.id())));
            double base = 0;
            List<RivalCity> all = new ArrayList<>(List.of(c));
            for (UUID id : RivalActs.Data.get(server).absorbedInto(c.id())) RivalCityData.get(server).get(id).ifPresent(all::add);
            for (RivalCity o : all) base += Castles.worth(server, o);
            return CityWorth.worth(base, c.castle(), own, c.species().equals(seat.species()), CityWorth.place(own, RivalActs.distance(c, middle), border, gap));
        }
    }

    private static Realm realm(MinecraftServer server, RivalCity seat) {
        List<RivalCity> all = RivalCityData.get(server).all().stream().filter(o -> o.placed() && o.dim().equals(seat.dim())).toList();
        List<RivalCity> own = all.stream().filter(o -> (o.id().equals(seat.id()) || Civilizations.together(server, o.id(), seat.id())) && RivalCities.holder(server, o.id()).isEmpty()).toList();
        RivalCity middle = own.stream().min(Comparator.comparingDouble(o -> own.stream().mapToDouble(x -> RivalActs.distance(o, x)).sum())).orElse(seat);
        double border = Math.min(all.stream().filter(o -> !own.contains(o)).mapToDouble(o -> RivalActs.distance(o, middle)).min().orElse(Double.MAX_VALUE),
                TownSavedData.get(server).all().stream().filter(o -> o.hall().dim().equals(seat.dim())).mapToDouble(o -> middle.distanceTo(o.hall().x(), o.hall().z())).min().orElse(Double.MAX_VALUE));
        double gap = all.stream().mapToDouble(o -> all.stream().filter(x -> x != o).mapToDouble(x -> RivalActs.distance(o, x)).min().orElse(0)).filter(x -> x > 0).average().orElse(1);
        return new Realm(seat, own, middle, border, gap);
    }

    /** What a good counts for as a gift, as far as the town knows: a favourite it has not heard of is a surprise. */
    private static double shown(MinecraftServer server, RivalCity c, String item, String favourite) {
        double counts = CityPeople.gift(server, c, item);
        return counts > 1 && !item.equals(favourite) ? 1 : counts;
    }

    /** What a crate of a food that no market deals in is worth as a gift. */
    private static int crate(MinecraftServer server, String item) {
        return SellBack.difficulty(server).pays(TownIncome.crate(item));
    }

    static BargainPayload look(ServerPlayer p, RivalCity c, Town t, int chief) {
        MinecraftServer server = p.server;
        CityMarket m = CityMarket.of(server, c, t.id());
        List<MarketDesk.Slot> slots = MarketDesk.slots(p, t);
        List<BargainPayload.Row> rows = new ArrayList<>();
        double markUp = 0;
        String favourite = CityPeople.favourite(server, c, t).orElse("");
        for (String id : RivalCityRules.GOODS) {
            CityGoods.Good g = m.good(id);
            markUp = g.markUp();
            rows.add(new BargainPayload.Row(id, g.stock(), g.supply(), g.need(), g.usual(), MarketDesk.count(slots, MarketDesk.item(id)) / TradeRoute.CRATE, shown(server, c, id, favourite), false));
        }
        // Foods no market deals in can be given, and the favourite is named even to who has none of it.
        if (gift(server, c, t)) for (String id : GiftFood.beside(RivalCityRules.GOODS)) {
            int mine = MarketDesk.count(slots, MarketDesk.item(id)) / TradeRoute.CRATE;
            if (mine > 0 || id.equals(favourite)) rows.add(new BargainPayload.Row(id, 0, 0, 0, crate(server, id), mine, shown(server, c, id, favourite), true));
        }
        boolean asks = asks(server, c, t);
        return new BargainPayload(chief, Civilizations.chief(server, c), c.name(), t.name(), RivalCities.relation(server, c, t), Money.reach(p, t.id()),
                CityBargain.most(Markets.purse(server, c), 0), Dealings.demanded(server, c.id(), t.id()), asks, gift(server, c, t), Dealings.treaty(server, c.id(), t.id()),
                markUp, rows, asks ? promises(p, c, t) : List.of());
    }

    /** Sits a player down with the chief. */
    public static void show(ServerPlayer p, RivalCity c, Town t, Entity chief) {
        if (RivalCityWorld.CHIEF.equals(chief.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) Listeners.listen(p, chief);
        Net.send(p, look(p, c, t, chief.getId()));
    }

    /** What a player offers across the table. */
    public static void offer(ServerPlayer p, BargainOfferPayload msg) {
        Entity e = p.serverLevel().getEntity(msg.entity());
        Optional<RivalCity> hall = e == null ? Optional.empty() : HallLords.speaks(p, e);
        // A city's lord met on the road or in a Hall sits down as its chief does at the bell (LordMeetings).
        Optional<RivalCity> lord = e == null ? Optional.empty() : dev.primordia.neoforge.civ.field.LordMeetings.speaks(p, e).or(() -> hall);
        if (e == null || lord.isEmpty() && (e.distanceTo(p) > CityTalk.REACH || !RivalCityWorld.CHIEF.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE)))) {
            refuse(p, "far");
            return;
        }
        Optional<RivalCity> c = lord.or(() -> RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id)));
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        Optional<Component> no = c.isEmpty() || t.isEmpty() ? Optional.of(why("far")) : closed(p, c.get(), t.get(), lord.isPresent());
        if (no.isPresent()) {
            tell(p, no.get());
            return;
        }
        Optional<ChiefTalk.Reply> said = deal(p, c.get(), t.get(), msg);
        if (said.isPresent() && hall.isPresent()) HallLords.answered(p, e, ChiefTalk.reply(said.get(), c.get().trait(), c.get().name(), t.get().name(), with(p.server, msg)));
        else if (said.isPresent() && lord.isPresent()) dev.primordia.neoforge.civ.field.LordMeetings.answered(p, e, ChiefTalk.reply(said.get(), c.get().trait(), c.get().name(), t.get().name(), with(p.server, msg)));
        else if (said.isPresent()) CityTalk.answered(p, c.get(), t.get(), e, said.get(), with(p.server, msg));
        else show(p, c.get(), t.get(), e);
    }

    /** Why this player can't sit down with the chief any more, or empty if they can ({@link #open}). */
    private static Optional<Component> closed(ServerPlayer p, RivalCity c, Town t, boolean onTheRoad) {
        if (!onTheRoad && Sieges.shut(p.server, c.id())) return Optional.of(Notify.text(Notify.Tone.NOTE, "civ.rival_city_world.market_shut", c.name()));
        if (open(p, c, t)) return Optional.empty();
        return Optional.of(!Dealings.may(p, t) ? Notify.text(Notify.Tone.NOTE, "civ.dealings.rank", t.name()) : Dealings.open(p.server, c, t) ? why("rested", c.name()) : why("closed", c.name()));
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
        double liked = 0; // what the goods are worth as a gift to these people
        boolean only = false; // whether something lies there that can only be given
        for (Map.Entry<String, Integer> x : msg.crates().entrySet()) {
            int n = x.getValue();
            if (n < 0 && GiftFood.beside(RivalCityRules.GOODS).contains(x.getKey())) {
                if (-(long) n * TradeRoute.CRATE > MarketDesk.count(slots, MarketDesk.item(x.getKey()))) return refuse(p, "moved");
                long worth = -(long) n * crate(server, x.getKey());
                goods += worth;
                liked += worth * CityPeople.gift(server, c, x.getKey());
                only = true;
                continue;
            }
            if (n == 0 || !RivalCityRules.GOODS.contains(x.getKey())) return refuse(p, "moved");
            CityGoods.Good g = m.good(x.getKey());
            if (n > 0 ? n > g.whole() : -(long) n * TradeRoute.CRATE > MarketDesk.count(slots, MarketDesk.item(x.getKey()))) return refuse(p, "moved");
            if (n > 0) wants += g.asksFor(n);
            else {
                goods += g.paysFor(-n);
                liked += g.paysFor(-n) * CityPeople.gift(server, c, x.getKey());
            }
        }
        if (goods != msg.goods() || wants != msg.wants()) return refuse(p, "price");
        if (msg.pays() < 0 || msg.asks() < 0 || msg.pays() > 0 && msg.asks() > 0) return refuse(p, "moved");

        List<BargainPayload.Promise> can = msg.promises().isEmpty() ? List.of() : promises(p, c, t), made = new ArrayList<>();
        for (String id : msg.promises()) {
            Optional<BargainPayload.Promise> x = can.stream().filter(o -> o.id().equals(id)).findFirst();
            if (x.isEmpty()) return refuse(p, "gone");
            if (made.stream().anyMatch(o -> o.id().equals(id) || !together(o.kind(), x.get().kind()))) return refuse(p, "moved");
            made.add(x.get());
        }
        int promised = made.stream().filter(x -> x.kind() != Kind.OURS).mapToInt(BargainPayload.Promise::price).sum(), given = made.stream().filter(x -> x.kind() == Kind.OURS).mapToInt(BargainPayload.Promise::price).sum();
        boolean buys = made.stream().anyMatch(x -> x.kind() == Kind.CITY);
        CityBargain.Deal d = new CityBargain.Deal(msg.pays(), goods, msg.asks(), wants, promised, demands, given);
        boolean asked = msg.asks() > 0 || wants > 0 || made.stream().anyMatch(x -> x.kind() != Kind.OURS), gift = !asked && demands <= 0;
        if (msg.pays() == 0 && goods == 0 && !asked) return Optional.empty();
        if (given > 0 && !asked) return refuse(p, "moved"); // a city is never given away by a slip
        if (only && !gift) return refuse(p, "only_gift", c.name());
        if (asked && !asks(server, c, t)) return demands > 0 ? refuse(p, "tribute", c.name()) : refuse(p, "rested", c.name());
        if (gift && !gift(server, c, t)) return refuse(p, "gifted", c.name());
        if (!CityBargain.accepts(d)) return refuse(p, "price");
        int most = CityBargain.most(Markets.purse(server, c), promised);
        if (msg.asks() > most) return refuse(p, "purse", c.name(), Money.text(most));

        // Tried on copies first: what is given makes room for what is got.
        List<ItemStack> after = new ArrayList<>();
        for (MarketDesk.Slot s : slots) after.add(s.get().copy());
        for (var x : msg.crates().entrySet()) if (x.getValue() < 0) MarketDesk.take(after, MarketDesk.item(x.getKey()), -x.getValue() * TradeRoute.CRATE);
        for (var x : msg.crates().entrySet()) if (x.getValue() > 0 && !MarketDesk.put(after, MarketDesk.item(x.getKey()), x.getValue() * TradeRoute.CRATE)) return refuse(p, "no_room");
        if (msg.pays() > 0 && !Money.payForTown(p, t.id(), msg.pays(), demands > 0 ? MoneyRules.TRIBUTE : gift ? MoneyRules.CITY_GIFT : buys ? MoneyRules.CITY : MoneyRules.PACT)) return refuse(p, "no_money", Money.text(msg.pays()));

        for (int i = 0; i < slots.size(); i++) if (!ItemStack.matches(slots.get(i).get(), after.get(i))) slots.get(i).set(after.get(i));
        for (var x : msg.crates().entrySet()) {
            if (RivalCityRules.GOODS.contains(x.getKey())) m.moved(x.getKey(), -x.getValue());
            if (x.getValue() > 0) Markets.bought(server, c, t.id(), x.getKey(), x.getValue());
        }
        Money.earnFund(server, t.id(), msg.asks(), given > 0 ? MoneyRules.CITY : MoneyRules.PACT);
        Markets.pay(server, c, -Math.min(msg.asks(), CityBargain.most(Markets.purse(server, c), 0)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.8f, 1);
        int gave = (int) Math.min(Integer.MAX_VALUE, msg.pays() + goods);
        if (demands > 0) {
            Dealings.tributePaid(p, c, t, gave);
            return Optional.of(ChiefTalk.Reply.PAID);
        }
        int day = (int) Dealings.online(server, t.id()) + 1;
        if (gift) {
            int by = CityDealings.giftRelation(CityBargain.sum(new CityBargain.Deal(msg.pays(), liked, 0, 0, 0, 0)), Dealings.treaty(server, c.id(), t.id()));
            Dealings.put(server, c.id(), t.id(), CityDealings.GIFT_DAY, day);
            by = RivalCities.warm(server, c.id(), t.id(), by, "a gift");
            TownNames.did(server, t.id(), TownName.Deed.GAVE);
            Dealings.news(p, t, Notify.Tone.NEWS, "civ.bargain.gift", c.name(), Money.text(gave), by);
            return Optional.of(ChiefTalk.Reply.GIFT);
        }
        Dealings.put(server, c.id(), t.id(), CityBargain.DAY, day);
        int by = CityBargain.thanks(d);
        if (by > 0) by = RivalCities.warm(server, c.id(), t.id(), by, "a good bargain");
        ChiefTalk.Reply said = ChiefTalk.Reply.KIND;
        List<String> got = new ArrayList<>();
        if (msg.asks() + wants > 0) got.add(Money.text((int) Math.min(Integer.MAX_VALUE, msg.asks() + wants)).getString());
        List<String> lost = new ArrayList<>();
        for (BargainPayload.Promise x : made) if (x.kind() == Kind.OURS) {
            RivalCity o = RivalCityData.get(server).get(id(x.id())).orElseThrow();
            RivalCities.leave(server, o.id(), t.id(), 0, "it was sold to " + Civilizations.label(server, c), Races.nation(server, c.id()), dev.primordia.core.civ.rival.Bar.TRADE);
            if (o.castle()) Castles.award(server, o, c.id(), Optional.empty());
            else RivalActs.takenByLords(server, c, o);
            lost.add(o.name());
        }
        for (BargainPayload.Promise x : made) {
            if (x.kind() == Kind.OURS) continue;
            RivalCity o = RivalCityData.get(server).get(id(x.id())).orElseThrow();
            if (x.kind() == Kind.CITY) {
                RivalCities.join(server, o.id(), t.id(), HeldKind.PARTNER, RivalCityRules.JOIN);
                p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1, 1);
                got.add(o.name());
                said = ChiefTalk.Reply.SOLD;
                continue;
            }
            if (x.kind() == Kind.WAR) said = Dealings.joinPact(p, c, t, o, 0);
            else {
                Demands.stopTrading(server, c, t, o.id());
                if (said != ChiefTalk.Reply.PACT) said = ChiefTalk.Reply.EMBARGO;
            }
            got.add(Notify.text(x.kind() == Kind.WAR ? "civ.bargain.war" : "civ.bargain.embargo", o.name()).getString());
        }
        Dealings.news(p, t, Notify.Tone.NEWS, "civ.bargain.made", c.name(), lost.isEmpty() ? Money.text(gave) : String.join(", ", lost) + (gave > 0 ? ", " + Money.text(gave).getString() : ""), String.join(", ", got));
        return Optional.of(said);
    }

    /** Whether two promises go on one table: one war and one end to trade at a time, and neither beside cities, as the ruler may have none left to keep it with. */
    private static boolean together(Kind a, Kind b) {
        boolean city = a == Kind.CITY || a == Kind.OURS;
        return city == (b == Kind.CITY || b == Kind.OURS) && (city || a != b);
    }

    private static Optional<ChiefTalk.Reply> refuse(ServerPlayer p, String why, Object... args) {
        tell(p, why(why, args));
        return Optional.empty();
    }

    private static Component why(String why, Object... args) {
        return Notify.text(Notify.Tone.NOTE, "civ.bargain." + why, args);
    }

    /** Says on the table why nothing came of it: the action bar is behind the screen. */
    private static void tell(ServerPlayer p, Component why) {
        if (!Net.send(p, new BargainNoPayload(why))) Notify.bar(p, why);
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
        return all.stream().anyMatch(x -> x.kind() == Kind.WAR) && all.stream().anyMatch(x -> x.kind() == Kind.END);
    }

    /** What {@link #forTestsPromises} hangs on, for the log when a setup finds no capital that offers both. */
    public static String forTestsWhy(ServerPlayer p, RivalCity c, RivalCity with, Town t) {
        MinecraftServer server = p.server;
        RivalActs.Data acts = RivalActs.Data.get(server);
        return c.name() + " and " + with.name() + ": offers " + look(p, c, t, 0).promises().stream().map(x -> x.kind() + " " + x.with()).toList()
                + ", hears wishes " + asks(server, c, t) + ", likes the town " + RivalCities.relation(server, c, t) + " (" + RivalCities.trueRelation(server, c, t) + " at heart), in the open " + Dealings.open(server, c, t) + ", its own " + RivalActs.free(server, c.id())
                + ", besieged " + Sieges.on(server, c.id()).isPresent() + "; war: pact " + Dealings.pact(server, c.id(), t.id()).isPresent() + ", refusal " + Dealings.pactRefusal(p, c, t).map(Component::getString).orElse("none")
                + ", in reach " + Dealings.targets(server, c, t, false).size() + "; end: fair game " + Dealings.fairGame(server, c) + " and " + Dealings.fairGame(server, with) + ", known " + RivalCityData.get(server).atlas(t.id()).contains(with.id())
                + ", trades " + acts.trades(c.id(), with.id()) + ", kept away " + Demands.embargoed(server, c, with) + ", opinion of it " + RivalMinds.opinion(server, c, with) + ", it likes the town " + RivalCities.relation(server, with, t);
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

    /** Presses Offer with nothing but credits and promises on the table. */
    public static void forTestsOffer(ServerPlayer p, Entity chief, int pays, List<String> promises) {
        offer(p, new BargainOfferPayload(chief.getId(), pays, 0, Map.of(), promises, 0, 0));
    }

    /** The offer a player's screen would send, with the goods priced as the market stands, and whether it was closed. */
    public static boolean forTestsDeal(ServerPlayer p, RivalCity c, Town t, int pays, int asks, Map<String, Integer> crates, List<String> promises) {
        CityMarket m = CityMarket.of(p.server, c, t.id());
        int goods = 0, wants = 0;
        for (var x : crates.entrySet()) {
            if (x.getValue() > 0) wants += m.good(x.getKey()).asksFor(x.getValue());
            else goods += RivalCityRules.GOODS.contains(x.getKey()) ? m.good(x.getKey()).paysFor(-x.getValue()) : -x.getValue() * crate(p.server, x.getKey());
        }
        return deal(p, c, t, new BargainOfferPayload(0, pays, asks, crates, promises, goods, wants)).isPresent();
    }
}

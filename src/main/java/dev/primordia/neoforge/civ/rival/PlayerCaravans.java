package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.CaravanBody;
import dev.primordia.core.civ.roam.CaravanRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.neoforge.civ.BodyGoods;
import dev.primordia.neoforge.civ.hero.CaravanLeaders;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Caravans that players own (docs/roaming-parties.md, "A player's caravan"): bought at a market keeper's, led by one of the player's
 * heroes. They trade and choose their road as a city's does ({@link Caravans}); here is what their owner pays, gets and is told.
 */
public final class PlayerCaravans {
    private PlayerCaravans() {}

    private static final String BUY = CityTalk.CARAVAN + ":buy:", LARGE = "large:", SMALL = "small:";

    private static int money(double sum) {
        return CivTuning.money(sum);
    }

    private static Optional<Town> town(MinecraftServer server, Caravans.Owner o) {
        return RivalCities.townOf(server, o.player());
    }

    // ---- on the road ------------------------------------------------------------------------------------------------

    /** Whether somebody of its owner's town is on. While nobody is, it stands still and nobody touches it. */
    public static boolean on(MinecraftServer server, Caravans.Owner o) {
        return server.getPlayerList().getPlayer(o.player()) != null || town(server, o).filter(t -> RivalMinds.on(server, t)).isPresent();
    }

    /** Whether a city lets it in: one that isn't besieged, and trades with its owner's town. */
    static boolean open(MinecraftServer server, Caravans.Owner o, RivalCity home, RivalCity c) {
        return Caravans.owns(server, c) && c.dim().equals(home.dim()) && !Sieges.shut(server, c.id())
                && town(server, o).filter(t -> !MarketRules.trades(RivalCities.relation(server, c, t)) || Dealings.paused(server, c.id(), t.id()) || Workshops.hostile(server, c, t)).isEmpty();
    }

    /** Whether its owner's town has a trade agreement with that city's land, which draws it there. */
    static boolean pact(MinecraftServer server, Caravans.Owner o, RivalCity c) {
        return town(server, o).filter(t -> TradeAgreements.between(server, t.id(), TradeAgreements.land(server, c.id())).isPresent()).isPresent();
    }

    /** What its guards are paid a day. Its money is a fifth of Bannerlord's, and so are their wages; an army here costs some times theirs. */
    static double wages(Roamer r) {
        return r.roster().stacks().stream().mapToDouble(SquadRules::wage).sum() / SquadTuning.now().armyCost() / 5;
    }

    /** Its morning: it pays its guards and its owner, who adds to a purse that is nearly empty if they are on themselves. Nothing while nobody of the town is on. */
    static Caravans.Trade dawn(MinecraftServer server, @org.jetbrains.annotations.Nullable Roamer r, Caravans.Trade t) {
        Caravans.Owner o = t.owner().orElseThrow();
        if (r == null || !on(server, o)) return t;
        CaravanRules.Morning m = CaravanRules.morning(t.money(), wages(r), server.getPlayerList().getPlayer(o.player()) != null);
        double earned = CaravanRules.earned(t.money(), o.own(), m.pays());
        Money.earn(server, o.player(), money(m.pays() * (1 + PartySkills.gift(server, o.player(), Boon.CARAVAN))), MoneyRules.CARAVAN);
        if (earned > 0) { // their own money coming back teaches nobody anything
            Markets.learned(server, o.player(), earned);
            CaravanLeaders.paid(server, o.hero(), earned);
        }
        double scale = money(1_000) / 1_000.0;
        int adds = scale <= 0 ? 0 : (int) Math.min(money(m.asks()), Money.balance(server, o.player()));
        double added = adds > 0 && Money.pay(server, o.player(), adds, MoneyRules.CARAVAN) ? adds / scale : 0;
        double own = Math.max(0, o.own() - (m.pays() - earned)) + added;
        return new Caravans.Trade(t.crates(), m.money() + added, t.home(), Optional.of(new Caravans.Owner(o.player(), o.hero(), o.large(), o.ending(), own)));
    }

    public static boolean out(MinecraftServer server, UUID caravan) {
        return Roamers.get(server, caravan).isPresent();
    }

    // ---- its end ----------------------------------------------------------------------------------------------------

    public static boolean ending(MinecraftServer server, UUID caravan) {
        return Caravans.trade(server, caravan).owner().filter(Caravans.Owner::ending).isPresent();
    }

    /** Its owner calls it in. */
    public static void callIn(MinecraftServer server, UUID caravan) {
        Caravans.Trade t = Caravans.trade(server, caravan);
        t.owner().filter(o -> !o.ending() && out(server, caravan)).ifPresent(o ->
                Caravans.keep(server, caravan, new Caravans.Trade(t.crates(), t.money(), t.home(), Optional.of(new Caravans.Owner(o.player(), o.hero(), o.large(), true, o.own())))));
    }

    /** The city it goes to when it is called in: a near one, and most of all one its owner's town holds. */
    public static Optional<RivalCity> refuge(MinecraftServer server, Roamer r, Caravans.Owner o) {
        return RivalCityData.get(server).get(r.city()).flatMap(home -> RivalCityData.get(server).all().stream().filter(c -> open(server, o, home, c))
                .min(Comparator.comparingDouble(c -> r.from(c.x(), c.z()) * (RivalCities.holder(server, c.id()).equals(town(server, o).map(Town::id)) ? 0.1 : 1))));
    }

    /** It is no more: what it has is sold where it came in, and all of it is its owner's. Bannerlord gives nothing back; that is ours. */
    public static void ended(MinecraftServer server, Roamer r, Caravans.Owner o, @org.jetbrains.annotations.Nullable RivalCity at) {
        Caravans.Trade t = Caravans.trade(server, r.id());
        double sum = money(t.money());
        CityMarket m = at == null ? null : CityMarket.of(server, at, null);
        for (Map.Entry<String, Integer> e : t.crates().entrySet()) {
            sum += m == null ? money(CityGoods.worth(e.getKey()) * e.getValue()) : m.good(e.getKey()).paysFor(e.getValue());
            if (m != null) m.moved(e.getKey(), e.getValue());
        }
        Caravans.forget(server, r.id());
        int gets = (int) Math.min(Integer.MAX_VALUE, Math.round(sum));
        Money.earn(server, o.player(), gets, MoneyRules.CARAVAN);
        ServerPlayer p = server.getPlayerList().getPlayer(o.player());
        if (p != null) Notify.news(p, Notify.Tone.NEWS, "civ.caravan.ended", at == null ? "?" : at.name(), Money.text(gets));
        CaravanLeaders.back(server, o.hero(), r.dim(), r.x(), r.z());
    }

    /** Robbers or somebody else took it, with all it had. */
    static void lost(MinecraftServer server, Roamer r, Caravans.Owner o) {
        ServerPlayer p = server.getPlayerList().getPlayer(o.player());
        if (p != null) Notify.alert(p, "civ.caravan.lost", hero(server, o), city(server, r.purpose().target()), (int) r.x(), (int) r.z());
        CaravanLeaders.lost(server, o.hero());
    }

    private static String hero(MinecraftServer server, Caravans.Owner o) {
        return Heroes.get(server, o.hero()).map(Hero::name).orElse("?");
    }

    private static String city(MinecraftServer server, UUID id) {
        return RivalCityData.get(server).get(id).map(RivalCity::name).orElse("?");
    }

    /** Where it is and what it has, for its owner. */
    public static Component report(MinecraftServer server, UUID caravan) {
        Roamer r = Roamers.get(server, caravan).orElse(null);
        if (r == null) return Component.empty();
        Caravans.Trade t = Caravans.trade(server, caravan);
        return Notify.text(t.owner().filter(Caravans.Owner::ending).isPresent() ? "civ.caravan.report.ending" : r.inside() != 0 ? "civ.caravan.report.in" : "civ.caravan.report.road",
                city(server, r.purpose().target()), Money.text(money(t.money())), t.crates().values().stream().mapToInt(Integer::intValue).sum(), r.roster().size());
    }

    // ---- buying one -------------------------------------------------------------------------------------------------

    static Optional<String> refusal(ServerPlayer p, RivalCity c, Town t) {
        Optional<String> shut = MarketDesk.closed(p, c, t);
        if (shut.isPresent()) return shut;
        if (!Caravans.owns(p.server, c) || Workshops.hostile(p.server, c, t)) return Optional.of("No caravan can set out from here.");
        return CaravanLeaders.free(p).isEmpty() ? Optional.of("One of your heroes has to lead it. Come back with one beside you who is free.") : Optional.empty();
    }

    /** The button on the keeper's first page. None in a city that sends no caravans at all. */
    static Optional<CityTalkPayload.Action> way(ServerPlayer p, RivalCity c, Town t) {
        if (!Caravans.serves(p.server, c)) return Optional.empty();
        Optional<String> no = refusal(p, c, t);
        return Optional.of(new CityTalkPayload.Action(CityTalk.CARAVAN, "Send out a caravan", no.orElse("It trades from city to city and pays you each day."), no.isEmpty()));
    }

    /** A button about caravans. False if there is nothing more to show, so the keeper's first page comes back. */
    static boolean act(ServerPlayer p, RivalCity c, Town t, Entity keeper, String action) {
        if (refusal(p, c, t).isPresent()) return false;
        if (action.startsWith(BUY)) {
            String[] s = action.substring(BUY.length()).split(":", 2);
            try {
                if (s.length == 2) buy(p, c, t, UUID.fromString(s[1]), s[0].equals("large"));
            } catch (IllegalArgumentException e) {
                // no hero's id
            }
            return false;
        }
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        CaravanBody by = BodyGoods.worker(p.server, t.id()).map(g -> CaravanBody.of(g, PartDataLoader.INSTANCE)).orElse(CaravanBody.USUAL);
        for (Hero h : CaravanLeaders.free(p).stream().limit(3).toList()) for (boolean large : new boolean[]{false, true}) {
            int price = money(CaravanRules.price(large));
            boolean can = Money.balance(p) >= price;
            acts.add(new CityTalkPayload.Action(BUY + (large ? LARGE : SMALL) + h.id(), h.name() + ", " + (large ? "large" : "small") + ": " + Money.number(price),
                    CaravanRules.guards(c.level(), large) + " guards, and room for " + by.room(CaravanRules.room(large)) + " crates." + (can ? "" : " You can't pay for it."), can));
        }
        acts.add(new CityTalkPayload.Action(CityTalk.BACK, "Not now", "Back to the market.", true));
        List<Component> notes = List.of(
                Notify.text("civ.caravan.body." + by.word()),
                Component.literal("What you pay is what it trades with. Each dawn it pays its guards, and you a tenth of what it has over " + Money.number(money(CaravanRules.START)) + " [money]."),
                Component.literal("If it has less than " + Money.number(money(CaravanRules.FLOOR)) + " left while you are on, your purse fills it up to that. Robbers can take all of it."),
                Component.literal("Whoever leads it is away until you call it in, on their page under Heroes. Then you get back all that it has."));
        CityTalk.page(p, c, keeper, "A caravan of your own? Who leads it, and how big?", notes, acts);
        return true;
    }

    public static Optional<UUID> buy(ServerPlayer p, RivalCity c, Town t, UUID hero, boolean large) {
        int price = money(CaravanRules.price(large));
        if (refusal(p, c, t).isPresent() || Money.balance(p) < price || !CaravanLeaders.go(p, hero)) return Optional.empty();
        Money.pay(p, price, MoneyRules.CARAVAN);
        UUID id = Roamers.sendOut(p.server, c, CaravanRules.guards(c.level(), large));
        Caravans.keep(p.server, id, new Caravans.Trade(Map.of(), CaravanRules.price(large), WorldClock.now(p.server), Optional.of(new Caravans.Owner(p.getUUID(), hero, large, false, CaravanRules.price(large)))));
        CaravanLeaders.leads(p.server, hero, id);
        Notify.news(p, Notify.Tone.NEWS, "civ.caravan.bought", hero(p.server, Caravans.trade(p.server, id).owner().orElseThrow()), c.name());
        return Optional.of(id);
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    public static double forTestsWages(Roamer r) {
        return wages(r);
    }

    /** Presses a button of the keeper's about caravans. */
    public static boolean forTestsPress(ServerPlayer p, RivalCity c, Town t, Entity keeper, String action) {
        return act(p, c, t, keeper, action);
    }
}

package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityDemands;
import dev.primordia.core.civ.rival.CityOffers;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Stockpile;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a town does to rival cities that they already do to it (rules in {@link CityDemands}): it demands tribute of a weaker side, asks
 * a city to stop trading with its enemy, and names an enemy. Only ever aimed at cities no town holds. Each is offered by the chief
 * ({@link CityTalk}) only while it can be done.
 */
public final class Demands {
    private Demands() {}

    private static long online(MinecraftServer server, Town t) {
        return Dealings.online(server, t.id());
    }

    private static boolean holds(MinecraftServer server, UUID city, UUID town, String key) {
        return Dealings.enabled() && RivalCityData.get(server).existing(city, town)
                .filter(s -> CityDemands.holds(s.progress(CityDealings.ROUTE, key), Dealings.online(server, town))).isPresent();
    }

    /** Whether the chief is one these can be put to: it speaks for its side, no town holds it, and it isn't besieged. */
    private static boolean ruler(MinecraftServer server, RivalCity c, Town t) {
        return Dealings.open(server, c, t) && c.placed() && Civilizations.isSeat(server, c.id()) && RivalActs.free(server, c.id()) && Dealings.fairGame(server, c)
                && Dealings.standing(server, c.id(), t.id()).met() && Sieges.on(server, c.id()).isEmpty();
    }

    // ---- tribute ------------------------------------------------------------------------------------------------

    /** The town's strength with that of the cities it holds. */
    private static int ours(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        int n = RivalActs.townStrength(server, t);
        for (UUID id : data.atlas(t.id()))
            if (data.existing(id, t.id()).map(CityStanding::holds).orElse(false)) n += data.get(id).map(RivalCity::strength).orElse(0);
        return n;
    }

    /** The strength of every city that answers to the same ruler. */
    private static int theirs(MinecraftServer server, RivalCity c) {
        return Civilizations.of(server, c.id()).map(Civilization::cities).orElse(List.of(c.id())).stream()
                .mapToInt(id -> RivalCityData.get(server).get(id).map(RivalCity::strength).orElse(0)).sum();
    }

    private static long stock(RivalCity c) {
        long n = 0;
        for (Resource r : Resource.values()) n += c.amount(r);
        return n;
    }

    /** How likely the city is to pay the town tribute. */
    static double chance(MinecraftServer server, RivalCity c, Town t) {
        return CityDemands.pays(c.trait(), theirs(server, c), ours(server, t));
    }

    /** What the city takes out of its stock to pay, before the server's difficulty. */
    private static int asks(RivalCity c) {
        return CityDemands.tribute(c.level(), stock(c));
    }

    /** What the town's fund gets. */
    public static int tribute(MinecraftServer server, RivalCity c) {
        return SellBack.difficulty(server).pays(asks(c));
    }

    /** Whether the town left the side this city is on be, for the tribute it paid: it may neither besiege it nor set anyone on it. */
    public static boolean leftBe(MinecraftServer server, UUID city, UUID town) {
        return holds(server, Civilizations.seat(server, city), town, CityDemands.LEFT_BE);
    }

    /** Whether a ruler takes no gifts from the town yet, because it paid it tribute: a gift can't buy back what that cost. */
    static boolean noGifts(MinecraftServer server, RivalCity c, Town t) {
        return Civilizations.isSeat(server, c.id()) && leftBe(server, c.id(), t.id());
    }

    /** Whether any city stands with the town against this one's side. */
    private static boolean fought(MinecraftServer server, RivalCity c, Town t) {
        UUID seat = Civilizations.seat(server, c.id());
        for (UUID id : RivalCityData.get(server).atlas(t.id()))
            if (Dealings.pact(server, id, t.id()).filter(o -> Civilizations.seat(server, o.id()).equals(seat)).isPresent()) return true;
        return false;
    }

    /** Whether the town can demand tribute of this city now. */
    public static boolean canDemand(MinecraftServer server, RivalCity c, Town t) {
        if (!ruler(server, c, t) || Dealings.treaty(server, c.id(), t.id()) || leftBe(server, c.id(), t.id()) || fought(server, c, t)
                || Dealings.demand(server, t.id()).isPresent() || chance(server, c, t) <= 0 || asks(c) <= 0) return false;
        long day = online(server, t);
        for (UUID id : RivalCityData.get(server).atlas(t.id())) if (CityDealings.done(Dealings.get(server, id, t.id(), CityDemands.ASKED), day)) return false;
        return CityDemands.rested(Dealings.get(server, c.id(), t.id(), CityDemands.ASKED), day);
    }

    /** The leader, a steward or the Envoy demands tribute of the city. */
    public static Optional<ChiefTalk.Reply> demand(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!canDemand(server, c, t)) return Optional.empty();
        if (!Dealings.may(p, t)) return Dealings.notAllowed(p, t);
        long day = online(server, t), had = stock(c);
        double chance = chance(server, c, t);
        int asks = asks(c), sum = tribute(server, c);
        Dealings.put(server, c.id(), t.id(), CityDemands.ASKED, (int) day + 1);
        RivalCities.addRelation(server, c.id(), t.id(), CityDemands.thinks(), "you demanded tribute");
        if (!CityDemands.answers(t.id(), c.id(), day, chance)) {
            Dealings.put(server, c.id(), t.id(), CityDemands.GRUDGE, 1);
            Dealings.news(p, t, Notify.Tone.DANGER, "civ.dealings.tribute_no", Civilizations.label(server, c), -CityDemands.thinks());
            return Optional.of(ChiefTalk.Reply.WONT_PAY);
        }
        // Every good gives its share; what rounding leaves over comes from whatever is left.
        long goods = CityDemands.goods(asks, had), left = goods;
        for (Resource r : Resource.values()) left -= RivalCities.takeStock(server, c.id(), r, goods * c.amount(r) / Math.max(1, had));
        for (Resource r : Resource.values()) if (left > 0) left -= RivalCities.takeStock(server, c.id(), r, left);
        Money.earnFund(server, t.id(), sum, MoneyRules.TRIBUTE);
        Dealings.put(server, c.id(), t.id(), CityDemands.LEFT_BE, CityDemands.until(day, CityDemands.sparedDays()));
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id()))
            if (!id.equals(c.id()) && Dealings.linked(server, c.id(), id) && data.existing(id, t.id()).filter(s -> s.met() && !s.holds()).isPresent())
                RivalCities.addRelation(server, id, t.id(), CityDemands.friends(), "you took tribute from its friend");
        Dealings.news(p, t, Notify.Tone.NEWS, "civ.dealings.tribute_yes", Civilizations.label(server, c), Money.text(sum), -CityDemands.thinks(), CityDemands.sparedDays());
        return Optional.of(ChiefTalk.Reply.PAYS);
    }

    /** Whether a city was refused tribute lately, and still has to choose its nemesis: the town is twice as likely to be the one. */
    static boolean grudge(MinecraftServer server, UUID town, UUID city) {
        return Dealings.enabled() && RivalCityData.get(server).existing(city, town).map(s -> s.progress(CityDealings.ROUTE, CityDemands.GRUDGE) > 0).orElse(false);
    }

    /** The city has chosen its nemesis: old grudges have had their chance. */
    static void chose(MinecraftServer server, UUID city) {
        for (CityStanding s : List.copyOf(RivalCityData.get(server).standingsOf(city)))
            if (s.progress(CityDealings.ROUTE, CityDemands.GRUDGE) > 0) Dealings.put(server, city, s.town(), CityDemands.GRUDGE, 0);
    }

    // ---- an embargo ---------------------------------------------------------------------------------------------

    /** Whether a city is the town's enemy: named so, set against the town, disliking it, or fought by a pact of the town's. */
    private static boolean enemy(MinecraftServer server, RivalCity o, Town t) {
        return named(server, t, o.id()) || RivalMinds.enabled() && RivalMinds.nemesis(server, o.id()).filter(t.id()::equals).isPresent()
                || CityOffers.dislikes(RivalCities.relation(server, o, t)) || fought(server, o, t);
    }

    /** The town's enemies that this city trades with now, and would stop trading with if asked. */
    static List<RivalCity> partners(MinecraftServer server, RivalCity c, Town t) {
        List<RivalCity> out = new ArrayList<>();
        if (!Dealings.open(server, c, t) || !c.placed() || c.trait() == RivalTrait.HERMIT || !Dealings.fairGame(server, c) || !RivalActs.free(server, c.id())
                || !Dealings.standing(server, c.id(), t.id()).met() || Sieges.on(server, c.id()).isPresent() || CityOffers.dislikes(RivalCities.relation(server, c, t))) return out;
        RivalActs.Data acts = RivalActs.Data.get(server);
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id()))
            if (acts.trades(c.id(), id) && !Civilizations.together(server, c.id(), id))
                data.get(id).filter(o -> Dealings.fairGame(server, o) && !embargoed(server, c, o) && RivalMinds.dislikes(server, c, o) && enemy(server, o, t)).ifPresent(out::add);
        return out;
    }

    /** What the city asks to stop trading with the town's enemy: nothing one time in two. Once named it holds for some days. */
    static int price(MinecraftServer server, RivalCity c, Town t) {
        long day = CityDemands.quoteDay(Dealings.get(server, c.id(), t.id(), CityDemands.QUOTED), online(server, t));
        if (Dealings.get(server, c.id(), t.id(), CityDemands.QUOTED) != day + 1) Dealings.put(server, c.id(), t.id(), CityDemands.QUOTED, (int) day + 1);
        return CityDemands.embargo(t.id(), c.id(), day);
    }

    /** The leader, a steward or the Envoy asks the city to stop its trade with an enemy of the town's. */
    public static Optional<ChiefTalk.Reply> embargo(ServerPlayer p, RivalCity c, Town t, UUID target) {
        MinecraftServer server = p.server;
        Optional<RivalCity> on = partners(server, c, t).stream().filter(o -> o.id().equals(target)).findFirst();
        if (on.isEmpty()) return Optional.empty();
        if (!Dealings.may(p, t)) return Dealings.notAllowed(p, t);
        int price = price(server, c, t);
        if (price > 0 && !Money.payForTown(p, t.id(), price, MoneyRules.PACT)) return Dealings.refuse(p, "civ.dealings.no_money", Money.text(price));
        stopTrading(server, c, t, target);
        String about = Civilizations.label(server, on.get());
        if (price > 0) Dealings.news(p, t, Notify.Tone.NEWS, "civ.dealings.embargo_paid", c.name(), Money.text(price), about, CityDemands.embargoDays());
        else Dealings.news(p, t, Notify.Tone.NEWS, "civ.dealings.embargo", c.name(), about, CityDemands.embargoDays());
        return Optional.of(ChiefTalk.Reply.EMBARGO);
    }

    /** The city keeps its trade away from the other for the town, for some days. */
    static void stopTrading(MinecraftServer server, RivalCity c, Town t, UUID target) {
        RivalCities.putProgress(server, c.id(), t.id(), CityDemands.EMBARGO, Civilizations.seat(server, target).toString(), CityDemands.until(online(server, t), CityDemands.embargoDays()));
        RivalActs.Data.get(server).part(c.id(), target);
    }

    /** Whether a town has had one of these two stop trading with the other's side. */
    static boolean embargoed(MinecraftServer server, RivalCity a, RivalCity b) {
        return Dealings.enabled() && (stopped(server, a, b) || stopped(server, b, a));
    }

    private static boolean stopped(MinecraftServer server, RivalCity a, RivalCity b) {
        UUID side = Civilizations.seat(server, b.id());
        for (CityStanding s : RivalCityData.get(server).standingsOf(a.id()))
            for (Map.Entry<String, Integer> e : s.progress().getOrDefault(CityDemands.EMBARGO, Map.of()).entrySet())
                if (CityDemands.holds(e.getValue(), Dealings.online(server, s.town())) && Civilizations.standIn(server, UUID.fromString(e.getKey())).filter(side::equals).isPresent()) return true;
        return false;
    }

    // ---- an enemy of the town's own -----------------------------------------------------------------------------

    /** The city that speaks for the side the town has named its enemy, if there is one. */
    public static Optional<RivalCity> named(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id())) if (holds(server, id, t.id(), CityDemands.ENEMY)) return data.get(id).filter(c -> Dealings.fairGame(server, c));
        return Optional.empty();
    }

    /** Whether the town has named the side this city is on its enemy. */
    static boolean named(MinecraftServer server, Town t, UUID city) {
        return holds(server, Civilizations.seat(server, city), t.id(), CityDemands.ENEMY);
    }

    /** What the town's named enemy does to a city's relation with it. */
    static List<RivalCityRules.Modifier> modifiers(MinecraftServer server, RivalCity c, Town t) {
        if (!Dealings.enabled() || RivalCityData.get(server).existing(c.id(), t.id()).map(CityStanding::holds).orElse(false)) return List.of();
        if (named(server, t, c.id())) return List.of(CityDemands.named());
        return named(server, t).filter(o -> Offers.enemies(server, c, o)).map(o -> List.of(CityDemands.against(Civilizations.label(server, o)))).orElse(List.of());
    }

    /** Whether the town can name the side this city speaks for its enemy now. */
    public static boolean canName(MinecraftServer server, RivalCity c, Town t) {
        return ruler(server, c, t) && !Dealings.treaty(server, c.id(), t.id()) && !leftBe(server, c.id(), t.id()) && named(server, t).isEmpty();
    }

    static boolean mayName(ServerPlayer p, Town t) {
        return Roles.may(p.server, t, p.getUUID(), TownRoles.Act.LEAD);
    }

    /** The leader names the side this city speaks for the town's enemy, for some days. It can't be taken back. */
    public static Optional<ChiefTalk.Reply> name(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!canName(server, c, t)) return Optional.empty();
        if (!mayName(p, t)) return Dealings.refuse(p, "civ.dealings.leader_only", t.name());
        Dealings.put(server, c.id(), t.id(), CityDemands.ENEMY, CityDemands.until(online(server, t), CityDemands.enemyDays()));
        Dealings.news(p, t, Notify.Tone.DANGER, "civ.dealings.named", Civilizations.label(server, c), CityDemands.enemyDays(), -CityDemands.named().amount(), CityDemands.against("").amount());
        return Optional.of(ChiefTalk.Reply.NAMED);
    }

    /** Whether a city would hear of a pact because it is against the enemy both have. */
    static boolean shares(MinecraftServer server, RivalCity c, RivalCity o, Town t) {
        return named(server, t, o.id()) && Offers.enemies(server, c, o);
    }

    // ---- what the Atlas and the chief say of it -----------------------------------------------------------------

    static List<String> lines(MinecraftServer server, RivalCity c, Town t) {
        List<String> out = new ArrayList<>();
        if (named(server, t, c.id())) out.add(t.name() + " has named it an enemy. Days left: " + left(server, Civilizations.seat(server, c.id()), t, CityDemands.ENEMY) + ".");
        if (leftBe(server, c.id(), t.id())) out.add("It paid you tribute, so you leave it be. Days left: " + left(server, Civilizations.seat(server, c.id()), t, CityDemands.LEFT_BE) + ".");
        Dealings.standing(server, c.id(), t.id()).progress().getOrDefault(CityDemands.EMBARGO, Map.of()).forEach((id, until) -> {
            if (CityDemands.holds(until, online(server, t))) RivalCityData.get(server).get(UUID.fromString(id))
                    .ifPresent(o -> out.add("For you it doesn't trade with " + Civilizations.label(server, o) + ". Days left: " + (until - online(server, t)) + "."));
        });
        return out;
    }

    private static long left(MinecraftServer server, UUID seat, Town t, String key) {
        return Dealings.get(server, seat, t.id(), key) - online(server, t);
    }

    // ---- for playtests ------------------------------------------------------------------------------------------

    /** What {@link #arrange} can set up. */
    public static final List<String> SITUATIONS = List.of("tribute", "embargo", "enemy");

    /** Sets up the town's nearest cities so that one of these can be done at once. Returns where to go, or empty if there aren't the cities for it. */
    public static Optional<String> arrange(MinecraftServer server, Town t, String what) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> near = new ArrayList<>();
        for (UUID id : RivalCities.ensureRing(server, t))
            data.get(id).filter(c -> c.placed() && c.trait() != RivalTrait.HERMIT && Civilizations.isSeat(server, id) && Dealings.open(server, c, t) && Dealings.fairGame(server, c)
                    && RivalActs.free(server, id) && Sieges.on(server, id).isEmpty()).ifPresent(near::add);
        near.sort(java.util.Comparator.comparingDouble(c -> RivalActs.distance(c, t)));
        int need = what.equals("tribute") ? 1 : 2;
        if (near.size() < need) return Optional.empty();
        RivalCity a = near.get(0);
        for (RivalCity c : near.subList(0, need)) {
            CityStanding s = Dealings.standing(server, c.id(), t.id()).metNow().withTreaty(false);
            for (String key : List.of(CityDemands.ASKED, CityDemands.LEFT_BE, CityDemands.ENEMY)) s = s.withProgress(CityDealings.ROUTE, key, 0);
            for (String key : s.progress().getOrDefault(CityDemands.EMBARGO, Map.of()).keySet()) s = s.withProgress(CityDemands.EMBARGO, key, 0);
            data.put(s);
        }
        if (what.equals("tribute")) {
            for (UUID id : Civilizations.of(server, a.id()).map(Civilization::cities).orElse(List.of(a.id())))
                data.get(id).ifPresent(c -> data.put(c.grown(c.level(), 0, List.of(), Stockpile.of(Map.of(Resource.FOOD, 500L), Stockpile.DEFAULT_CAP))));
            for (UUID id : data.atlas(t.id())) if (Dealings.get(server, id, t.id(), CityDemands.ASKED) > 0) Dealings.put(server, id, t.id(), CityDemands.ASKED, 0);
            if (!canDemand(server, data.get(a.id()).orElse(a), t)) return Optional.empty();
        } else {
            RivalCity b = near.get(1);
            set(server, a, t, 30);
            set(server, b, t, -40);
            if (what.equals("embargo")) RivalActs.Data.get(server).forTestsPartner(b.id(), a.id());
            else {
                for (UUID id : data.atlas(t.id())) if (Dealings.get(server, id, t.id(), CityDemands.ENEMY) > 0) Dealings.put(server, id, t.id(), CityDemands.ENEMY, 0);
                RivalActs.Data acts = RivalActs.Data.get(server);
                acts.putNemesis(a.id(), b.id(), CityDemands.enemyDays(), acts.round(a.id()) + 1);
                a = b; // the one to name; the other is its enemy
            }
        }
        return Optional.of(a.name() + " at " + a.x() + " " + a.z());
    }

    private static void set(MinecraftServer server, RivalCity c, Town t, int relation) {
        RivalCities.addRelation(server, c.id(), t.id(), relation - RivalCities.relation(server, c, t), "a test");
    }
}

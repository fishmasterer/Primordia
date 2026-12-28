package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.WorkshopRules;
import dev.primordia.core.civ.rival.WorkshopRules.Kind;
import dev.primordia.core.civ.rival.WorkshopRules.Stop;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;
import java.util.Optional;
import java.util.UUID;

/**
 * Workshops that players own in rival cities (docs/city-prices.md, "Workshops"; rules in {@link WorkshopRules}): their day at the
 * city's market, what becomes of them in a war, and the market keeper's page about them. They are kept with the markets.
 */
public final class Workshops {
    private Workshops() {}

    private static final String BUY = CityTalk.WORKSHOP + ":buy:", MAKE = CityTalk.WORKSHOP + ":make:", CHANGE = CityTalk.WORKSHOP + ":change", SELL = CityTalk.WORKSHOP + ":sell",
            SOLD = CityTalk.WORKSHOP + ":sold";

    /**
     * One workshop.
     *
     * @param capital what it has, before the world's scale
     * @param left    tries kept from its last day
     * @param made    what it made on its last day, costs taken off, before the scale
     * @param stop    why it stood still then
     */
    public record Shop(UUID owner, UUID city, Kind kind, double capital, int left, int made, Stop stop) {
        static Shop fresh(UUID owner, UUID city, Kind kind) {
            return new Shop(owner, city, kind, WorkshopRules.CAPITAL, 0, 0, Stop.NEW);
        }

        Shop as(Kind now) {
            return new Shop(owner, city, now, capital, 0, 0, Stop.NEW);
        }
    }

    private static List<Shop> all(MinecraftServer server) {
        return Markets.Data.get(server).workshops();
    }

    public static Optional<Shop> of(MinecraftServer server, UUID owner, UUID city) {
        return all(server).stream().filter(s -> s.owner().equals(owner) && s.city().equals(city)).findFirst();
    }

    public static int owned(MinecraftServer server, UUID owner) {
        return (int) all(server).stream().filter(s -> s.owner().equals(owner)).count();
    }

    /** The world's money for a sum before its scale. */
    private static int money(double sum) {
        return CivTuning.money(sum);
    }

    // ---- each day ---------------------------------------------------------------------------------------------------

    /** Every workshop's day, once the cities have had theirs. */
    static void dawn(MinecraftServer server) {
        Markets.Data d = Markets.Data.get(server);
        for (ListIterator<Shop> i = d.workshops().listIterator(); i.hasNext(); ) {
            Shop s = i.next();
            Optional<RivalCity> c = RivalCityData.get(server).get(s.city());
            Optional<Shop> after = c.isEmpty() ? broke(server, s, "?", 1) : day(server, s, c.get());
            if (after.isPresent()) i.set(after.get());
            else i.remove();
            d.setDirty();
        }
    }

    /** One workshop's day: it pays its costs, works, and pays its owner. Empty if it ran out of money. */
    private static Optional<Shop> day(MinecraftServer server, Shop s, RivalCity c) {
        double capital = s.capital() - WorkshopRules.COSTS;
        // One that has half of its money left lets its owner pay for the day, if they can.
        if (s.capital() < WorkshopRules.CAPITAL / 2.0 && Money.pay(server, s.owner(), money(WorkshopRules.COSTS), MoneyRules.WORKSHOP)) capital = s.capital();
        if (capital < 0) return broke(server, s, c.name(), c.level());
        Stop shut = hostile(server, s, c) ? Stop.WAR : restless(server, c) ? Stop.UNREST : Stop.NONE;
        if (shut != Stop.NONE) return Optional.of(new Shop(s.owner(), s.city(), s.kind(), capital, s.left(), -WorkshopRules.COSTS, shut));

        CityMarket m = CityMarket.of(server, c, null);
        double scale = scale(c);
        WorkshopRules.Day day = WorkshopRules.day(m.good(s.kind().from), m.good(s.kind().to), CityGoods.worth(s.kind().from), CityGoods.worth(s.kind().to), s.left(), capital, purse(server, c, scale));
        if (day.tries() > 0) {
            Markets.move(server, c, s.kind().from, -day.tries() * WorkshopRules.TAKES);
            Markets.move(server, c, s.kind().to, day.tries() * WorkshopRules.MAKES);
            Markets.pay(server, c, -(int) Math.round(day.made() * scale));
            Markets.learned(server, s.owner(), day.tries() * WorkshopRules.MAKES * CityGoods.worth(s.kind().to) * WorkshopRules.TEACHES);
        }
        capital += day.made();
        double pays = WorkshopRules.pays(capital);
        Money.earn(server, s.owner(), money(pays * (1 + PartySkills.gift(server, s.owner(), Boon.WORKS))), MoneyRules.WORKSHOP);
        return Optional.of(new Shop(s.owner(), s.city(), s.kind(), capital - pays, day.left(), (int) Math.round(day.made()) - WorkshopRules.COSTS, day.stop()));
    }

    /** Whether a held city is about to rise against its town: nobody works then. */
    private static boolean restless(MinecraftServer server, RivalCity c) {
        return RivalCities.holder(server, c.id()).flatMap(h -> RivalCityData.get(server).existing(c.id(), h)).filter(dev.primordia.core.civ.rival.RivalCityRules::ready).isPresent();
    }

    private static double scale(RivalCity c) {
        return Markets.full(c) / CityGoods.purse(c.level());
    }

    private static double purse(MinecraftServer server, RivalCity c, double scale) {
        return scale <= 0 ? 0 : Markets.purse(server, c) / scale;
    }

    private static Optional<Shop> broke(MinecraftServer server, Shop s, String city, int level) {
        int gets = money(WorkshopRules.sells(s.kind(), level, s.capital()));
        Money.earn(server, s.owner(), gets, MoneyRules.WORKSHOP);
        tell(server, s.owner(), Notify.Tone.DANGER, "civ.workshop.broke", city, Money.text(gets));
        return Optional.empty();
    }

    private static void tell(MinecraftServer server, UUID player, Notify.Tone tone, String key, Object... args) {
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) Notify.news(p, tone, key, args);
    }

    // ---- war --------------------------------------------------------------------------------------------------------

    /** Whether a workshop's city is at war with its owner's town: the town besieges it, or it is held by a town at war with theirs. */
    private static boolean hostile(MinecraftServer server, Shop s, RivalCity c) {
        Optional<Town> t = RivalCities.townOf(server, s.owner());
        return t.isPresent() && hostile(server, c, t.get());
    }

    static boolean hostile(MinecraftServer server, RivalCity c, Town t) {
        return Sieges.on(server, c.id()).filter(x -> x.town.equals(t.id())).isPresent()
                || RivalCities.holder(server, c.id()).filter(h -> !h.equals(t.id()) && TownWars.between(server, t.id(), h).isPresent()).isPresent();
    }

    /**
     * War takes a workshop at once, with all it has. Bannerlord does the same. While nobody of its owner's town is on it only stands
     * still, so that a war declared overnight takes nothing before anybody could sell it.
     */
    static void tick(MinecraftServer server) {
        Markets.Data d = Markets.Data.get(server);
        d.workshops().removeIf(s -> {
            Optional<RivalCity> c = RivalCityData.get(server).get(s.city());
            Optional<Town> t = c.isEmpty() ? Optional.empty() : RivalCities.townOf(server, s.owner());
            if (t.isEmpty() || !hostile(server, c.get(), t.get())) return false;
            if (RivalCities.members(server, t.get()).stream().allMatch(m -> server.getPlayerList().getPlayer(m) == null)) return false;
            tell(server, s.owner(), Notify.Tone.DANGER, "civ.workshop.seized", c.get().name());
            d.setDirty();
            return true;
        });
    }

    // ---- buying and selling -----------------------------------------------------------------------------------------

    /** Why a player can't have a workshop here, or empty. */
    static Optional<String> refusal(ServerPlayer p, RivalCity c, Town t) {
        Optional<String> shut = MarketDesk.closed(p, c, t);
        if (shut.isPresent()) return shut;
        if (hostile(p.server, c, t)) return Optional.of(c.name() + " is at war with " + t.name() + ".");
        int most = WorkshopRules.most(Markets.rank(p.server, p.getUUID())) + (int) PartySkills.gift(p, Boon.WORKSHOPS);
        if (owned(p.server, p.getUUID()) >= most) return Optional.of("You own " + most + (most == 1 ? " workshop" : " workshops") + ", the most you may.");
        if (all(p.server).stream().filter(s -> s.city().equals(c.id())).count() >= WorkshopRules.IN_CITY) return Optional.of("Every workshop here is taken.");
        return Optional.empty();
    }

    public static boolean buy(ServerPlayer p, RivalCity c, Town t, Kind kind) {
        if (of(p.server, p.getUUID(), c.id()).isPresent() || refusal(p, c, t).isPresent() || !Money.pay(p, money(WorkshopRules.price(kind, c.level())), MoneyRules.WORKSHOP)) return false;
        all(p.server).add(Shop.fresh(p.getUUID(), c.id(), kind));
        Markets.Data.get(p.server).setDirty();
        Notify.news(p, Notify.Tone.NEWS, "civ.workshop.bought", name(kind), c.name());
        return true;
    }

    public static boolean change(ServerPlayer p, RivalCity c, Kind kind) {
        Optional<Shop> s = of(p.server, p.getUUID(), c.id()).filter(x -> x.kind() != kind);
        if (s.isEmpty() || !Money.pay(p, money(kind.tools), MoneyRules.WORKSHOP)) return false;
        all(p.server).replaceAll(x -> x == s.get() ? x.as(kind) : x);
        Markets.Data.get(p.server).setDirty();
        Notify.news(p, Notify.Tone.NEWS, "civ.workshop.changed", name(kind), c.name());
        return true;
    }

    public static boolean sell(ServerPlayer p, RivalCity c) {
        Optional<Shop> s = of(p.server, p.getUUID(), c.id());
        if (s.isEmpty() || !all(p.server).remove(s.get())) return false;
        int gets = money(WorkshopRules.sells(s.get().kind(), c.level(), s.get().capital()));
        Money.earn(p, gets, MoneyRules.WORKSHOP);
        Markets.Data.get(p.server).setDirty();
        Notify.news(p, Notify.Tone.NEWS, "civ.workshop.sold", c.name(), Money.text(gets));
        return true;
    }

    // ---- the keeper's page ------------------------------------------------------------------------------------------

    static String name(Kind kind) {
        return switch (kind) {
            case GLASS -> "glassworks";
            case WOOL -> "weaving mill";
            case LEATHER -> "tannery";
            case REDSTONE -> "redstone mill";
            case COPPER -> "coppersmith";
            case HONEY -> "honey house";
            case IRON -> "ironworks";
        };
    }

    private static String title(Kind kind) {
        String n = name(kind);
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    private static String makes(Kind kind) {
        return "makes " + RivalCityWorld.itemName(kind.to).toLowerCase(java.util.Locale.ROOT) + " from " + RivalCityWorld.itemName(kind.from).toLowerCase(java.util.Locale.ROOT);
    }

    /** What a kind would make here in a day at today's prices. */
    private static int hopes(MinecraftServer server, RivalCity c, Kind kind) {
        CityMarket m = CityMarket.of(server, c, null);
        return money(WorkshopRules.hopes(m.good(kind.from), m.good(kind.to), CityGoods.worth(kind.from), CityGoods.worth(kind.to), purse(server, c, scale(c))));
    }

    /** The button on the keeper's first page. */
    static Optional<CityTalkPayload.Action> way(ServerPlayer p, RivalCity c, Town t) {
        Optional<Shop> s = of(p.server, p.getUUID(), c.id());
        if (s.isPresent()) return Optional.of(new CityTalkPayload.Action(CityTalk.WORKSHOP, "Your " + name(s.get().kind()), "How it is doing, and what it could make instead.", true));
        Optional<String> no = refusal(p, c, t);
        return Optional.of(new CityTalkPayload.Action(CityTalk.WORKSHOP, "Buy a workshop", no.orElse("It uses and makes goods here every day, and pays you a share."), no.isEmpty()));
    }

    /** A button about workshops. False if there is nothing more to show, so the keeper's first page comes back. */
    static boolean act(ServerPlayer p, RivalCity c, Town t, Entity keeper, String action) {
        if (action.startsWith(BUY)) Kind.byId(action.substring(BUY.length())).ifPresent(k -> buy(p, c, t, k));
        else if (action.startsWith(MAKE)) Kind.byId(action.substring(MAKE.length())).ifPresent(k -> change(p, c, k));
        else if (action.equals(SOLD)) {
            sell(p, c);
            return false;
        }
        Optional<Shop> s = of(p.server, p.getUUID(), c.id());
        if (s.isEmpty()) {
            if (refusal(p, c, t).isPresent()) return false;
            kinds(p, c, keeper, null);
        } else if (action.equals(CHANGE)) kinds(p, c, keeper, s.get());
        else own(p, c, keeper, s.get(), action.equals(SELL));
        return true;
    }

    /** The kinds to choose from: for a new one, or for one the player has. */
    private static void kinds(ServerPlayer p, RivalCity c, Entity keeper, @org.jetbrains.annotations.Nullable Shop has) {
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        List<Component> notes = new ArrayList<>();
        for (Kind k : Kind.values()) {
            if (has != null && has.kind() == k) continue;
            int price = money(has == null ? WorkshopRules.price(k, c.level()) : k.tools), hopes = hopes(p.server, c, k);
            acts.add(new CityTalkPayload.Action((has == null ? BUY : MAKE) + k.name(), title(k) + ": " + Money.number(price),
                    "It " + makes(k) + ". " + (hopes > 0 ? "At today's prices it would make about " + Money.number(hopes) + " [money] a day." : "At today's prices it would make nothing.")
                            + (Money.balance(p) < price ? " You can't pay for it." : ""), Money.balance(p) >= price));
        }
        acts.add(new CityTalkPayload.Action(has == null ? CityTalk.BACK : CityTalk.WORKSHOP, "Not now", has == null ? "Back to the market." : "Keep it as it is.", true));
        notes.add(Component.literal("It buys and sells at this market's prices, and its own goods make theirs cheaper. Point at one for what it would make today."));
        notes.add(Component.literal("Your own purse pays. War between " + c.name() + " and your town would cost you all of it."));
        CityTalk.page(p, c, keeper, has == null ? "We have a workshop free. What should it make?" : "New tools, then. What should it make?", notes, acts);
    }

    private static void own(ServerPlayer p, RivalCity c, Entity keeper, Shop s, boolean selling) {
        int gets = money(WorkshopRules.sells(s.kind(), c.level(), s.capital()));
        List<Component> notes = new ArrayList<>();
        String sum = Money.number(Math.abs(money(s.made())));
        notes.add(Component.literal("Your " + name(s.kind()) + " " + makes(s.kind()) + "."));
        if (s.stop() != Stop.NEW) notes.add(Component.literal(s.made() >= 0 ? "Yesterday it made " + sum + " [money]." : "Yesterday it lost " + sum + " [money]."));
        String why = switch (s.stop()) {
            case NONE -> "";
            case NEW -> "It starts work at dawn.";
            case NOTHING_TO_USE -> "It ran out of " + RivalCityWorld.itemName(s.kind().from).toLowerCase(java.util.Locale.ROOT) + ": the market had none left.";
            case TOO_CHEAP -> "It stopped early: " + RivalCityWorld.itemName(s.kind().to).toLowerCase(java.util.Locale.ROOT) + " is too cheap here to be worth making.";
            case EMPTY_PURSE -> "It stopped early: the keeper had no money left to buy with.";
            case NO_MONEY -> "It stopped early: it can't pay for what it needs.";
            case WAR -> "It stands still while " + c.name() + " is at war with your town.";
            case UNREST -> "It stands still: " + c.name() + " is about to rise against those who hold it.";
        };
        if (!why.isEmpty()) notes.add(Component.literal(why));
        notes.add(Component.literal("It holds " + Money.number(money(s.capital())) + " [money]. Each dawn you get a fifth of what it has over " + Money.number(money(WorkshopRules.CAPITAL)) + "."));
        List<CityTalkPayload.Action> acts = selling
                ? List.of(new CityTalkPayload.Action(CityTalk.WORKSHOP, "Keep it", "Back to your workshop.", true),
                        new CityTalkPayload.Action(SOLD, "Sell it for " + Money.number(gets), "It is gone, with what it holds.", true))
                : List.of(new CityTalkPayload.Action(CHANGE, "Make something else", "New tools cost money. What it holds stays.", true),
                        new CityTalkPayload.Action(SELL, "Sell it", "You would get " + Money.number(gets) + " [money], less than a new one costs.", true),
                        new CityTalkPayload.Action(CityTalk.BACK, "Back", "Back to the market.", true));
        CityTalk.page(p, c, keeper, selling ? "Sell your " + name(s.kind()) + "? I can give you " + Money.number(gets) + " [money], with what it holds."
                : s.stop() == Stop.WAR ? "I can't let your people work, not with things as they are." : s.made() > 0 ? "Your people keep busy. A good day yesterday." : "Your workshop? Quiet, I'd say.", notes, acts);
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    public static void forTestsDawn(MinecraftServer server) {
        dawn(server);
    }

    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    public static void forTestsPut(MinecraftServer server, Shop s) {
        all(server).removeIf(x -> x.owner().equals(s.owner()) && x.city().equals(s.city()));
        all(server).add(s);
    }

    /** Takes every workshop a player has, for nothing. */
    public static void forTestsNone(ServerPlayer p) {
        if (all(p.server).removeIf(x -> x.owner().equals(p.getUUID()))) Markets.Data.get(p.server).setDirty();
    }

    /** Presses a button on the keeper's page about workshops. */
    public static boolean forTestsPress(ServerPlayer p, RivalCity c, Town t, Entity keeper, String action) {
        return act(p, c, t, keeper, action);
    }
}

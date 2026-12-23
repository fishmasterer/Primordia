package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CityPrice;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TradeContracts;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.money.Money;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Talking to a rival city's chief or market keeper on a screen of its own, with the speaker drawn (playtest 19 Dec:
 * the chief's card was hard to read, the keeper only spoke in a chat line, and routes opened in two places). The
 * keeper's screen is where a trade route opens, a deal is signed, a lot is bought and a crate handed over.
 */
public final class CityTalk {
    private CityTalk() {}

    public static final String ROUTE = "route", SIGN = "sign", BUY = "buy", PRICE = "price", OFFER = "offer:", BACK = "back", DELIVER = "deliver", CHANGE = "change";
    /** Further than this from the speaker and a button press is ignored. */
    static final double REACH = 8;

    // ---- the chief --------------------------------------------------------------------------------------------------

    static void chief(ServerPlayer p, RivalCity c, Entity speaker, List<String> lines) {
        List<Component> notes = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) notes.add(Component.literal(lines.get(i)));
        send(p, new CityTalkPayload(speaker.getId(), c.id().toString(), Component.literal("Chief of " + c.name()),
                Component.literal(lines.isEmpty() ? "" : lines.get(0)), notes, List.of()));
    }

    // ---- the market keeper ------------------------------------------------------------------------------------------

    /** The keeper's screen for this player: what the city trades, how your route stands, and what can be done. */
    static void keeper(ServerPlayer p, RivalCity c, Entity speaker) {
        keeper(p, c, speaker, null);
    }

    /** The same, opening with {@code first} if there is one. */
    private static void keeper(ServerPlayer p, RivalCity c, Entity speaker, Component first) {
        var server = p.server;
        Optional<Town> town = RivalCities.townOf(server, p.getUUID());
        List<String> wants = new ArrayList<>();
        for (String w : c.wants()) wants.add(RivalCityWorld.itemName(w));
        String sells = RivalCityWorld.itemName(c.speciality());
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        notes.add(Component.literal((wants.isEmpty() ? "" : "Wants " + String.join(", ", wants) + ". ") + "Sells " + sells + "."));
        Component said;
        if (town.isEmpty()) {
            said = Component.literal("Welcome to " + c.name() + "'s market. I deal with towns: found one and come back, and we can talk routes.");
        } else {
            Town t = town.get();
            boolean open = TradeRoutes.isOpen(server, c.id(), t.id());
            int relation = RivalCities.relation(server, c, t);
            if (open) {
                said = Component.literal(pick(p, "Back again from " + t.name() + "? Bring me a crate and I'll make it worth the walk.",
                        "The road from " + t.name() + " is well worn by now. What have you brought?"));
                notes.add(Component.literal("Your route: " + TradeRoute.describe(TradeRoutes.grade(server, c.id(), t), TradeRoutes.doneToday(server, c.id(), t.id())) + "."));
                notes.add(Component.literal("Deliver a crate of " + TradeRoute.CRATE + " of one item; wanted goods count double."));
                TradeDeals.status(server, c, t).ifPresent(st -> notes.add(Component.literal(st)));
                acts.add(deliver(p, c, t));
                Optional<TradeContracts.Contract> cur = TradeDeals.current(server, c.id(), t.id());
                if (cur.isPresent() && cur.get().kind() == TradeContracts.Kind.SHORTAGE)
                    acts.add(new CityTalkPayload.Action(SIGN, "Pay the shortage", "Pays it from your town's stockpile.", true));
            } else {
                said = Component.literal(relation < c.trait().routeOpensAt()
                        ? pick(p, t.name() + "? I've heard the talk about you. No route until " + c.name() + " thinks better of you.",
                                "Trade with " + t.name() + "? Not while my people speak ill of you.")
                        : pick(p, "A trader from " + t.name() + "! Open a route and my stalls are yours.",
                                c.name() + " is always glad of new customers. Shall we shake on a route?"));
                boolean free = t.style() == TownStyle.MERCANTILE;
                Optional<TradeRoute.Refusal> no = TradeRoute.openRefusal(false, relation, c.trait(),
                        TownSavedData.get(server).ledger(t.id()).amount(Resource.WEALTH), free);
                String hint = no.map(r -> r == TradeRoute.Refusal.RELATION
                                ? c.name() + " won't trade yet: relation " + relation + ", it needs at least " + c.trait().routeOpensAt() + "."
                                : "Opening a route costs " + TradeRoute.OPEN_COST + " wealth from your town's stockpile.")
                        .orElse("Crates of " + TradeRoute.CRATE + " you bring me raise the relation and pay your town.");
                acts.add(new CityTalkPayload.Action(ROUTE, free ? "Open trade route (free)" : "Open trade route (" + TradeRoute.OPEN_COST + " wealth)", hint, no.isEmpty()));
                notes.add(Component.literal("Relation " + relation + ". A route opens at " + c.trait().routeOpensAt() + " or more."));
            }
            if (TradeDeals.forSale(server, c, t)) {
                int least = CityPrice.offers(c.level(), c.trait()).get(0);
                Optional<CityPrice.Refusal> no = TradeDeals.offerRefusal(p, c, t, least);
                acts.add(new CityTalkPayload.Action(PRICE, "Offer to buy " + c.name(), no.map(r -> TradeDeals.words(r, c, t, least).getString())
                        .orElse("Name a price. It joins your town as a Partner if it takes it."), no.isEmpty()));
            }
            if (first != null) said = first;
            acts.add(buy(p, c, t));
            if (p.getInventory().countItem(Items.EMERALD) > 0 && KeeperMarket.price(server, c, t).isPresent()) acts.add(change(p));
        }
        send(p, new CityTalkPayload(speaker.getId(), c.id().toString(), Component.literal(c.name() + " market keeper"), said, notes, acts));
    }

    /** The keeper's screen while it hears an offer for the city: the prices the town may name, and a way back. */
    private static void price(ServerPlayer p, RivalCity c, Town t, Entity speaker) {
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        List<Integer> offers = CityPrice.offers(c.level(), c.trait());
        notes.add(Component.literal("One offer a day. Your town's fund pays, or your own purse if the fund can't. If " + c.name()
                + " says no you keep your money, but a very low offer sours it on you, and a very high one pleases it."));
        TradeDeals.status(p.server, c, t).ifPresent(st -> notes.add(Component.literal(st)));
        int usual = (int) Math.round(CityPrice.usual(c.level(), c.trait()));
        for (int i = 0; i < offers.size(); i++) {
            int n = offers.get(i);
            String hint = TradeDeals.offerRefusal(p, c, t, n).map(r -> TradeDeals.words(r, c, t, n).getString())
                    .orElse(n < usual ? "Less than a city like this usually goes for." : n == usual ? "What a city like this usually goes for."
                            : "More than a city like this usually goes for.");
            acts.add(new CityTalkPayload.Action(OFFER + i, "Offer " + Money.number(n) + " [money]", hint, TradeDeals.offerRefusal(p, c, t, n).isEmpty()));
        }
        acts.add(new CityTalkPayload.Action(BACK, "Not now", "Back to the market.", true));
        send(p, new CityTalkPayload(speaker.getId(), c.id().toString(), Component.literal(c.name() + " market keeper"),
                Component.literal("So " + t.name() + " would buy all of " + c.name() + ". What will you give for it?"), notes, acts));
    }

    /** What the keeper says to an offer. */
    private static Component answer(CityPrice.Answer a, RivalCity c, Town t) {
        return Component.literal(switch (a) {
            case SOLD -> "Done. " + c.name() + " is " + t.name() + "'s partner from today.";
            case GENEROUS -> "That is more than we hoped for! " + c.name() + " will remember " + t.name() + "'s open hand.";
            case LOW -> "No, that's too little. Come back tomorrow with a better price.";
            case INSULT -> "Is that what you think " + c.name() + " is worth? My people will hear of this.";
        });
    }

    /** The keeper's screen of the nearest rival city to the player's town, with {@code speaker} standing in for the keeper. */
    public static boolean forTestsKeeper(ServerPlayer p, Entity speaker) {
        Optional<RivalCity> city = RivalCities.townOf(p.server, p.getUUID()).stream().flatMap(t -> RivalCities.ensureRing(p.server, t).stream())
                .flatMap(id -> RivalCityData.get(p.server).get(id).stream()).findFirst();
        city.ifPresent(c -> keeper(p, c, speaker));
        return city.isPresent();
    }

    private static CityTalkPayload.Action buy(ServerPlayer p, RivalCity c, Town t) {
        OptionalInt price = KeeperMarket.price(p.server, c, t);
        String lot = dev.primordia.core.civ.rival.MarketRules.lotSize(c.speciality()) + " " + RivalCityWorld.itemName(c.speciality());
        if (price.isEmpty()) return new CityTalkPayload.Action(BUY, "Buy " + lot, "It won't sell to " + t.name() + ".", false);
        int left = KeeperMarket.left(p.server, c, t);
        String label = "Buy " + lot + " (" + Money.number(price.getAsInt()) + " [money])";
        if (left == 0) return new CityTalkPayload.Action(BUY, label, "Sold out for you today.", false);
        boolean can = Money.balance(p) >= price.getAsInt();
        return new CityTalkPayload.Action(BUY, label, can ? left + " left today." : "You have " + Money.number(Money.balance(p)) + " [money].", can);
    }

    /** Every emerald the player carries that can still be changed today. */
    private static CityTalkPayload.Action change(ServerPlayer p) {
        int n = Math.min(p.getInventory().countItem(Items.EMERALD), Money.changeable(p));
        return n == 0 ? new CityTalkPayload.Action(CHANGE, "Change emeralds", "You can change no more emeralds today.", false)
                : new CityTalkPayload.Action(CHANGE, "Change " + n + " emeralds", "Into " + Money.number(n * MoneyRules.EMERALD) + " [money]. They never change back.", true);
    }

    private static CityTalkPayload.Action deliver(ServerPlayer p, RivalCity c, Town t) {
        ItemStack crate = crate(p, c);
        if (crate == null) return new CityTalkPayload.Action(DELIVER, "Hand over a crate", "Carry " + TradeRoute.CRATE + " of one item in a stack.", false);
        if (TradeRoute.left(TradeRoutes.grade(p.server, c.id(), t), TradeRoutes.doneToday(p.server, c.id(), t.id())) <= 0)
            return new CityTalkPayload.Action(DELIVER, "Hand over a crate", "Your route has carried all it can today.", false);
        return new CityTalkPayload.Action(DELIVER, "Hand over " + TradeRoute.CRATE + " " + crate.getHoverName().getString(),
                c.wants().contains(BuiltInRegistries.ITEM.getKey(crate.getItem()).toString()) ? "It wants this: counts double." : "Not one of its wants.", true);
    }

    /** The stack a crate comes from: the one in hand if it is big enough, else the first stack of a wanted good. */
    static ItemStack crate(ServerPlayer p, RivalCity c) {
        ItemStack hand = p.getMainHandItem();
        if (!hand.isEmpty() && hand.getCount() >= TradeRoute.CRATE && !hand.is(Items.EMERALD)) return hand;
        for (ItemStack s : p.getInventory().items)
            if (s.getCount() >= TradeRoute.CRATE && c.wants().contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString())) return s;
        return null;
    }

    // ---- buttons ----------------------------------------------------------------------------------------------------

    /** A button pressed on a talk screen: checked again here, then the screen is sent back refreshed. */
    public static void act(ServerPlayer p, int entityId, String action) {
        Entity e = p.serverLevel().getEntity(entityId);
        if (e == null || e.distanceTo(p) > REACH) return;
        if (dev.primordia.neoforge.voyage.people.CityVisits.act(p, e, action)) return;
        Optional<RivalCity> found = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        if (found.isEmpty() || !RivalCityWorld.KEEPER.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) return;
        RivalCity c = found.get();
        if (RivalCityWorld.shut(p, c.id())) return; // a siege declared while the screen was open
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty()) return;
        boolean open = TradeRoutes.isOpen(p.server, c.id(), town.get().id());
        switch (action) {
            case ROUTE -> { if (!open) TradeRoutes.open(p, c.id()); }
            case SIGN -> { if (open) TradeDeals.payShortage(p, c, town.get()); }
            case PRICE -> { if (TradeDeals.forSale(p.server, c, town.get())) { price(p, c, town.get(), e); return; } }
            case BACK -> {}
            case BUY -> KeeperMarket.buy(p, c, town.get());
            case CHANGE -> { if (KeeperMarket.price(p.server, c, town.get()).isPresent()) Money.change(p, Integer.MAX_VALUE, false); }
            case DELIVER -> {
                ItemStack crate = open ? crate(p, c) : null;
                if (crate != null) TradeRoutes.handOver(p, c, crate);
            }
            default -> {
                if (!action.startsWith(OFFER) || action.length() != OFFER.length() + 1) return;
                Optional<CityPrice.Answer> a = TradeDeals.offer(p, c, town.get(), action.charAt(OFFER.length()) - '0');
                if (a.isPresent()) { keeper(p, c, e, answer(a.get(), c, town.get())); return; }
            }
        }
        keeper(p, c, e);
    }

    private static String pick(ServerPlayer p, String a, String b) {
        return (p.getUUID().hashCode() & 1) == 0 ? a : b; // steady from press to press
    }

    private static void send(ServerPlayer p, CityTalkPayload talk) {
        if (Net.send(p, talk)) return;
        p.sendSystemMessage(talk.title().copy().withStyle(ChatFormatting.GOLD));
        p.sendSystemMessage(talk.said());
        talk.notes().forEach(p::sendSystemMessage);
    }
}

package dev.primordia.neoforge.civ.rival;

import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.DawnRaids;
import dev.primordia.core.civ.war.DawnRaidRules;
import dev.primordia.core.civ.rival.CitySheet;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownStyle;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityDemands;
import dev.primordia.core.civ.rival.CityPrice;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.TradeContracts;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Ransoms;
import dev.primordia.neoforge.civ.war.Recruits;
import dev.primordia.neoforge.money.Money;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.network.CityOfferPayload;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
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
import java.util.UUID;

/**
 * Talking to a rival city's chief or market keeper on a screen of its own, with the speaker drawn (playtest 19 Dec:
 * the chief's card was hard to read, the keeper only spoke in a chat line, and routes opened in two places). The
 * keeper's screen is where a trade route opens, a deal is signed, a lot is bought and a crate handed over.
 */
public final class CityTalk {
    private CityTalk() {}

    public static final String ROUTE = "route", SIGN = "sign", MARKET = "market", PRICE = "price", WORKSHOP = "workshop", CARAVAN = "caravan", OFFER = "offer:", BACK = "back",
            GIFT = "gift", KIND = "kind", HARD = "hard", BARGAIN = "bargain", BREAK = "break", BROKEN = "broken", HIRE = "hire", STOP = "stop", TRADES = "trades", AGREE = "agree", RESUME = "resume", RESUMED = "resumed",
            DEMANDS = "demands", TRIBUTE = "tribute", ENEMY = "enemy", ENEMY_YES = "enemy:yes",
            PAY = "pay", REFUSE = "refuse", DELIVER = "deliver", CHANGE = "change",
            ASK = "ask", ASK_YES = "ask:yes", ASK_NO = "ask:no", ASK_GIVE = "ask:give",
            YES = "yes", NO = "no", MORE = "more",
            FAVOUR = "favour", NEWS = "news", FOCUS = "focus",
            RECRUITS = "recruits", PEOPLE = "people", CAPTIVES = "captives", RAID = "raid_dawn", CALL_OFF = "raid_dawn:off",
            FREE = "captives:free";
    /** Further than this from the speaker and a button press is ignored. */
    public static final double REACH = 8;

    // ---- the chief --------------------------------------------------------------------------------------------------

    static void chief(ServerPlayer p, RivalCity c, Entity speaker, Optional<Town> town, List<String> lines, Optional<Component> greeted) {
        dev.primordia.neoforge.civ.CivLessons.heard(p, c.id());
        List<Component> notes = new ArrayList<>();
        boolean deals = town.isPresent() && Dealings.open(p.server, c, town.get());
        if (deals) for (String l : Dealings.lines(p.server, c, town.get())) notes.add(Component.literal(l));
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        town.ifPresent(t -> {
            acts.addAll(asks(p, c, t));
            acts.add(recruits(p, c));
            CityAsks.doing(p.server, c, t).ifPresent(m -> notes.add(CityAsks.line(p.server, t, m)));
        });
        for (int i = 1; i < lines.size(); i++) notes.add(Component.literal(lines.get(i)));
        town.ifPresent(t -> {
            governor(p, c, t).ifPresent(notes::add);
            acts.addAll(own(p, c, t));
        });
        if (deals) acts.addAll(dealings(p, c, town.get(), speaker));
        town.flatMap(t -> TownNames.lord(p.server, c, t)).ifPresent(n -> notes.add(0, n));
        greeted.ifPresent(n -> notes.add(0, n));
        chief(p, c, speaker, lines.isEmpty() ? "" : lines.get(0), notes, acts);
    }

    // ---- the chief's own: a favour, news, and a held city's governor ({@link Favours}) -------------------------------

    /** What any chief does for a town, held or not: its favour, its news, and in a held city the governor's focus. */
    private static List<CityTalkPayload.Action> own(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (!Favours.open(server, c)) return acts;
        boolean held = Favours.held(server, c, t);
        Optional<dev.primordia.core.civ.rival.ChiefFavours.Refusal> no = Favours.refusal(server, c, t);
        acts.add(new CityTalkPayload.Action(FAVOUR, dev.primordia.core.civ.rival.ChiefFavours.kind(c.trait()).label,
                no.map(r -> Favours.words(r, server, c, t)).orElseGet(() -> Favours.effect(server, c, t)), no.isEmpty()));
        boolean hostile = !held && Favours.mood(server, c, t) == ChiefTalk.Mood.HOSTILE;
        acts.add(new CityTalkPayload.Action(NEWS, "News", hostile ? c.name() + " tells a town it is hostile to nothing."
                : "Who has your town in its sights, raids on their way, the weakest city near you, and where a crate sells well.", !hostile));
        governed(server, c, t).ifPresent(s -> {
            var next = Governors.focus(s).next();
            acts.add(new CityTalkPayload.Action(FOCUS, "Governor: " + next.displayName, "Now " + Governors.focus(s).displayName + ". " + next.displayName + ": " + next.does + ".", true));
        });
        return acts;
    }

    /** The town's standing with a city it holds whose governor is in place. */
    private static Optional<dev.primordia.core.civ.rival.CityStanding> governed(net.minecraft.server.MinecraftServer server, RivalCity c, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        return RivalCityData.get(server).existing(c.id(), t.id()).filter(s -> s.holds() && Governors.governed(s, online));
    }

    /** The governor's line, on a held city's chief's screen. */
    private static Optional<Component> governor(ServerPlayer p, RivalCity c, Town t) {
        long online = TownSavedData.get(p.server).onlineDays(t.id());
        return RivalCityData.get(p.server).existing(c.id(), t.id()).filter(dev.primordia.core.civ.rival.CityStanding::holds)
                .map(s -> Component.literal(Governors.line(s, online) + "."));
    }

    /** A button for the chief's own. Returns whether it was one. */
    private static boolean ownAct(ServerPlayer p, RivalCity c, Town t, Entity e, String action) {
        var server = p.server;
        if (!action.equals(FAVOUR) && !action.equals(NEWS) && !action.equals(FOCUS) || !Favours.open(server, c)) return false;
        switch (action) {
            case FAVOUR -> {
                boolean resting = Favours.refusal(server, c, t).filter(r -> r == dev.primordia.core.civ.rival.ChiefFavours.Refusal.RESTING).isPresent();
                if (Favours.ask(p, c, t)) fresh(p, c, t, e, dev.primordia.core.civ.rival.ChiefFavours.granted(c.trait(), c.name(), t.name()));
                else if (resting) fresh(p, c, t, e, dev.primordia.core.civ.rival.ChiefFavours.resting(c.trait(), c.name(), t.name()));
                else RivalCityWorld.chiefUsed(p, c.id(), e);
            }
            case NEWS -> {
                if (!Favours.held(server, c, t) && Favours.mood(server, c, t) == ChiefTalk.Mood.HOSTILE) {
                    RivalCityWorld.chiefUsed(p, c.id(), e);
                    return true;
                }
                List<String> news = Favours.news(server, c, t);
                List<Component> notes = new ArrayList<>();
                for (int i = 1; i < news.size(); i++) notes.add(Component.literal(news.get(i)));
                dev.primordia.neoforge.contest.ColosseumFights.news(p).ifPresent(notes::add);
                chief(p, c, e, news.get(0), notes, List.of(new CityTalkPayload.Action(BACK, "Thank you", "Back to what you were saying.", true)));
            }
            case FOCUS -> {
                if (Governors.cycleFocus(server, c.id(), t)) {
                    var f = governed(server, c, t).map(Governors::focus).orElse(dev.primordia.core.civ.rival.GovernorRules.Focus.GROW);
                    fresh(p, c, t, e, "As you say. " + c.name() + " will " + f.displayName.toLowerCase() + " for " + t.name() + " now.");
                } else RivalCityWorld.chiefUsed(p, c.id(), e);
            }
            default -> { return false; }
        }
        return true;
    }

    /** The chief's screen again after something it did, opening with {@code said}. */
    private static void fresh(ServerPlayer p, RivalCity c, Town t, Entity speaker, String said) {
        List<Component> notes = new ArrayList<>();
        boolean deals = Dealings.open(p.server, c, t);
        governor(p, c, t).ifPresent(notes::add);
        if (deals) for (String l : Dealings.lines(p.server, c, t)) notes.add(Component.literal(l));
        List<CityTalkPayload.Action> acts = new ArrayList<>(asks(p, c, t));
        acts.add(recruits(p, c));
        acts.addAll(own(p, c, t));
        if (deals) acts.addAll(dealings(p, c, t, speaker));
        chief(p, c, speaker, said, notes, acts);
    }

    private static void chief(ServerPlayer p, RivalCity c, Entity speaker, String said, List<Component> notes, List<CityTalkPayload.Action> acts) {
        if (speaker == null) { // by letter: only what a messenger can carry
            notes = new ArrayList<>(notes);
            notes.add(Notify.text("civ.letters.visit"));
            send(p, new CityTalkPayload(LETTER, c.id().toString(), Notify.text("civ.letters.title", c.name()), Component.literal(said), notes,
                    acts.stream().filter(a -> byLetter(a.id())).toList(), relation(p, c), feeling(p, c), Optional.empty(), gifts(p, c, acts)));
            return;
        }
        Listeners.listen(p, speaker);
        send(p, new CityTalkPayload(speaker.getId(), c.id().toString(), Component.literal(Civilizations.chief(p.server, c)), Component.literal(said), notes, acts, relation(p, c), feeling(p, c), Optional.of(seat(p.server, c)), gifts(p, c, acts),
                dev.primordia.core.civ.rival.CityFront.of(c.trait(), RivalMinds.leaning(p.server, c)).ordinal()));
    }

    /** Who speaks for the city by its bell, and what the city is. */
    private static CityTalkPayload.Seat seat(net.minecraft.server.MinecraftServer server, RivalCity c) {
        int cities = Civilizations.of(server, c.id()).map(n -> (int) n.cities().stream().filter(id -> RivalCities.holder(server, id).isEmpty()).count()).orElse(1);
        String about = c.size().displayName + ", level " + c.level() + ".";
        return new CityTalkPayload.Seat(leads(server, c), Civilizations.rulerIn(server, c) ? "Ruler" : "Governor", c.name(), cities > 1 ? about + " Its nation holds " + cities + " cities." : about);
    }

    /** The name of whoever leads the city, if it is they who stand by its bell. */
    static Component speaks(net.minecraft.server.MinecraftServer server, RivalCity c) {
        return Component.literal(leads(server, c));
    }

    private static String leads(net.minecraft.server.MinecraftServer server, RivalCity c) {
        String name = Civilizations.rulerIn(server, c) || !Civilizations.isSeat(server, c.id()) ? dev.primordia.neoforge.civ.war.Leaders.name(server, c.id()) : "";
        return name.isEmpty() ? Civilizations.chief(server, c) : name;
    }

    /** The gifts it can be given now, from the giver's own purse, for the page that has the word for it. */
    private static List<CityTalkPayload.Tile> gifts(ServerPlayer p, RivalCity c, List<CityTalkPayload.Action> acts) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty() || acts.stream().noneMatch(a -> a.id().equals(GIFT) && a.enabled())) return List.of();
        boolean treaty = Dealings.treaty(p.server, c.id(), t.get().id());
        int now = relation(p, c), have = Money.balance(p);
        List<CityTalkPayload.Tile> out = new ArrayList<>();
        List<Integer> gifts = CityDealings.gifts();
        for (int i = 0; i < gifts.size(); i++) {
            int by = CityDealings.giftRelation(i, treaty);
            boolean can = have >= gifts.get(i);
            out.add(new CityTalkPayload.Tile(GIFT, GIFT + ":" + i, Money.number(gifts.get(i)), "+" + by, can ? "Standing goes from " + now + " to " + Math.min(100, now + by) + "." : "You have " + sum(have) + ".",
                    "Give " + Money.number(gifts.get(i)), can));
        }
        return out;
    }

    /** What they would rather be given than money, as far as the town knows, after a space. */
    private static String loves(ServerPlayer p, RivalCity c, Town t) {
        return CityPeople.favourite(p.server, c, t).map(f -> " " + Notify.text("civ.dealings.loves", RivalCityWorld.itemName(f)).getString()).orElse("");
    }

    /** How the city feels about the player's town, for the face under the speaker. */
    private static int relation(ServerPlayer p, RivalCity c) {
        return RivalCities.townOf(p.server, p.getUUID()).map(t -> RivalCities.relation(p.server, c, t)).orElse(0);
    }

    private static List<String> feeling(ServerPlayer p, RivalCity c) {
        return RivalCities.townOf(p.server, p.getUUID()).map(t -> RivalCities.feeling(p.server, c, t)).orElse(List.of());
    }

    private static CityTalkPayload.Action action(String id, String label, String hint, Optional<Component> no) {
        return new CityTalkPayload.Action(id, label, no.map(Component::getString).orElse(hint), no.isEmpty());
    }

    /** What the town may do with this chief now ({@link Dealings}). A demand for tribute comes first; a hostile city hears of no pact or raid. */
    private static List<CityTalkPayload.Action> dealings(ServerPlayer p, RivalCity c, Town t, Entity speaker) {
        var server = p.server;
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        Optional<Component> rank = Dealings.may(p, t) ? Optional.empty() : Optional.of(Notify.text("civ.dealings.rank", t.name()));
        int sum = Dealings.demanded(server, c.id(), t.id());
        if (sum > 0) {
            acts.add(action(PAY, "Pay " + sum(sum), c.name() + " leaves " + t.name() + " be for " + Dealings.spareDays() + " days.", rank));
            acts.add(action(REFUSE, "Refuse to pay", "Standing " + CityDealings.refusal() + ".", rank));
        }
        if (speaker != null) acts.add(action(BARGAIN, "Bargain", sum > 0 ? "Pay what it wants in goods as well as credits." : "Lay credits and goods on the table, and ask for a war, an end to trade or goods of its own.",
                rank.isPresent() ? rank : Bargains.open(p, c, t) ? Optional.empty() : Optional.of(Notify.text("civ.bargain.rested", c.name()))));
        acts.add(action(GIFT, "Gift", "One a day from " + t.name() + ", from your own purse. It has " + sum(Money.balance(p)) + "." + loves(p, c, t),
                Demands.noGifts(server, c, t) ? Optional.of(Notify.text("civ.dealings.no_gifts", c.name())) : Dealings.gaveToday(server, c.id(), t.id()) ? Optional.of(Notify.text("civ.dealings.gave_today", c.name())) : Optional.empty()));
        Optional<Component> word = rank.isPresent() ? rank
                : Dealings.spokeToday(server, c.id(), t.id()) ? Optional.of(Notify.text("civ.dealings.spoke_today", c.name())) : Optional.empty();
        acts.add(action(KIND, "Kind word", "Standing +" + CityDealings.word(true) + ". One word a day, kind or hard.", word));
        Optional<Offers.Offer> offer = Offers.open(server, t).filter(o -> o.by().id().equals(c.id()));
        // What a town can only do now and then shares a page with the hard word, so that the screen never holds more than it has room for.
        boolean more = speaker != null && sum <= 0 && offer.isEmpty() && !demands(p, c, t).isEmpty();
        acts.add(more ? action(DEMANDS, "Be hard on it", "A hard word, and what your town's weight allows.", Optional.empty()) : hardWord(word));
        offer.ifPresent(o -> acts.addAll(0, offered(server, o, t, rank)));
        int kept = dev.primordia.neoforge.civ.war.CityCaptives.held(server, c.id(), t.id());
        if (kept > 0) acts.add(0, action(FREE, "Buy your people back (" + sum(dev.primordia.neoforge.civ.war.CityCaptives.price(server, c.id(), t.id())) + ")",
                kept + " of your troops are held here. They come home to your town's garrison.", dev.primordia.neoforge.civ.war.CityCaptives.refusal(p, c, t)));
        // In a war the peace comes first: theirs to answer, or the leader's to ask for.
        acts.addAll(0, WarTalk.peace(p, c, t));
        if (sum <= 0 && offer.isEmpty()) {
            int relation = RivalCities.relation(server, c, t);
            Optional<RivalCity> on = Dealings.pact(server, c.id(), t.id());
            if (on.isPresent()) acts.add(action(BREAK, "Break the pact", "It stands with you against " + Civilizations.label(server, on.get()) + ". Breaking the pact costs " + sum(CityDealings.breakCost()) + ".",
                    (Dealings.mayBreakWord(p, t) ? Optional.<Component>empty() : Optional.of(Dealings.wordRank(t)))
                            .or(() -> Civilizations.isSeat(server, c.id()) ? Optional.empty() : Optional.of(Dealings.askRuler(server, c, t)))));
            acts.add(action(HIRE, "Pay for a raid", "It raids a weaker city at dawn for " + sum(CityDealings.tribute(c.level())) + ".", Dealings.hireRefusal(p, c, t)));
        }
        if (speaker != null && sum <= 0) buys(p, c, t).ifPresent(acts::add);
        // Both kinds of trade share a page, for the same reason.
        if (speaker != null && sum <= 0 && offer.isEmpty() && TradeAgreements.enabled()) acts.add(action(TRADES, "Trade", TradeAgreements.line(server, c, t).isPresent() ? "Your trade agreement, and your own caravans." : "An agreement between your lands, and your own caravans.", Optional.empty()));
        else route(p, c, t, rank).ifPresent(acts::add);
        return acts;
    }

    /** Stopping the trade over the town's route, or starting it again. */
    private static Optional<CityTalkPayload.Action> route(ServerPlayer p, RivalCity c, Town t, Optional<Component> rank) {
        var server = p.server;
        if (!TradeRoutes.isOpen(server, c.id(), t.id())) return Optional.empty();
        return Optional.of(Dealings.paused(server, c.id(), t.id()) ? action(RESUME, "Start trade again", Offers.promised(server, c, t).map(x -> "You promised " + x + " not to. Standing with it " + dev.primordia.core.civ.rival.CityOffers.broken() + ".")
                            .orElse("Your caravans go back to " + c.name() + "."),
                            rank.isEmpty() && Offers.promised(server, c, t).isPresent() && !Dealings.mayBreakWord(p, t) ? Optional.of(Dealings.wordRank(t)) : rank)
                    : action(STOP, "Stop trade", "Your caravans stay home. Your Trade bar holds for " + CityDealings.pauseDays() + " days, then falls.", rank));
    }

    /** Trade between the two lands: an agreement, and the town's own route. */
    private static void trades(ServerPlayer p, RivalCity c, Town t, Entity e) {
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        Optional<String> stands = TradeAgreements.line(p.server, c, t);
        if (stands.isEmpty()) acts.add(action(AGREE, "Offer a trade agreement", "Only a war ends it sooner.", TradeAgreements.refusal(p, c, t)));
        route(p, c, t, Dealings.may(p, t) ? Optional.empty() : Optional.of(Notify.text("civ.dealings.rank", t.name()))).ifPresent(acts::add);
        page(p, c, e, "Trade, is it? What do you have in mind?", stands.map(l -> l + " ").orElse("") + TradeAgreements.gain(), acts);
    }

    private static CityTalkPayload.Action hardWord(Optional<Component> no) {
        return action(HARD, "Hard word", "Standing " + CityDealings.word(false) + ". One word a day, kind or hard.", no);
    }

    /** What this member can have the town do to the city now, by its weight ({@link Demands}). Each is there only while it can be done. */
    private static List<CityTalkPayload.Action> demands(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (Dealings.may(p, t) && Demands.canDemand(server, c, t))
            acts.add(action(TRIBUTE, "Demand tribute", sum(Demands.tribute(server, c)) + " from its stock. " + CityDemands.word(Demands.chance(server, c, t)) + " Standing " + CityDemands.thinks()
                    + " either way. If it pays, you leave it be for " + CityDemands.sparedDays() + " days. If not, it may set itself against you.", Optional.empty()));
        if (Demands.mayName(p, t) && Demands.canName(server, c, t))
            acts.add(action(ENEMY, "Name it your enemy", "For " + CityDemands.enemyDays() + " days. Its enemies like that.", Optional.empty()));
        WarTalk.oath(p, c, t).ifPresent(acts::add);
        WarTalk.war(p, c, t).ifPresent(acts::add);
        return acts;
    }

    /** The three answers to what it came to the town with ({@link Offers}). */
    private static List<CityTalkPayload.Action> offered(net.minecraft.server.MinecraftServer server, Offers.Offer o, Town t, Optional<Component> rank) {
        if (o.kind() == dev.primordia.core.civ.rival.CityOffers.Kind.TRADE) return List.of(action(YES, "Accept", Offers.gain(server, o), rank), action(NO, "Refuse", "It costs you nothing.", rank));
        return List.of(action(YES, "Accept", Offers.gain(server, o), rank), action(MORE, "Bargain", Offers.bargain(server, o, t), rank),
                action(NO, "Refuse", "Standing " + CityDealings.refusal() + ".", rank));
    }

    /** The chief's own ask ({@link CityAsks}): to hear it, or to hand over what it asked for. */
    private static List<CityTalkPayload.Action> asks(ServerPlayer p, RivalCity c, Town t) {
        Optional<dev.primordia.core.civ.rival.CityMissions.Mission> on = CityAsks.doing(p.server, c, t);
        if (on.isPresent()) {
            int wants = CityAsks.wants(on.get());
            if (wants == 0) return List.of();
            int have = CityAsks.carried(p, on.get());
            String item = RivalCityWorld.itemName(dev.primordia.core.civ.rival.CityNeeds.item(on.get().target()));
            return List.of(new CityTalkPayload.Action(ASK_GIVE, "Hand over " + wants + " " + item, have >= wants ? "This is what it asked for." : "You carry " + have + ".", have >= wants));
        }
        return CityAsks.offer(p.server, c, t).isEmpty() ? List.of() : List.of(new CityTalkPayload.Action(ASK, "Hear its ask", c.name() + " wants something of " + t.name() + ".", true));
    }

    /** A button about the chief's ask. Returns whether it was one. */
    private static boolean askAct(ServerPlayer p, RivalCity c, Town t, Entity e, String action) {
        switch (action) {
            case ASK -> {
                Optional<dev.primordia.core.civ.rival.CityMissions.Ask> a = CityAsks.offer(p.server, c, t);
                if (a.isEmpty()) break;
                Optional<Component> rank = Dealings.may(p, t) ? Optional.empty() : Optional.of(Notify.text("civ.dealings.rank", t.name()));
                List<Component> notes = new ArrayList<>(GapAsks.notes(p, c, t, a.get()));
                notes.add(0, CityAsks.terms(p.server, c, t, a.get()));
                choices(p, c, e, CityAsks.asks(p.server, c, t, a.get()).getString(), notes, List.of(
                        new CityTalkPayload.Action(ASK_YES, "Take it on", "For all of " + t.name() + ". Any member can do it.", true),
                        action(ASK_NO, "Turn it down", "It asks again another day.", rank)));
                return true;
            }
            case ASK_YES -> CityAsks.accept(p, c, t, e.blockPosition());
            case ASK_NO -> CityAsks.refuse(p, c, t);
            case ASK_GIVE -> CityAsks.handOver(p, c, t);
            default -> { return false; }
        }
        RivalCityWorld.chiefUsed(p, c.id(), e);
        return true;
    }

    /** What a side that offers peace while it is behind would pay for it. */
    private static String sum(int n) {
        return Money.number(n) + " [money]";
    }

    private static String routeCost() {
        return Money.number(dev.primordia.core.civ.CivTuning.money(TradeRoute.OPEN_COST)) + " [money]";
    }

    /** The chief's screen after a dealing: its answer, where the town stands now, and what else can be done. */
    private static void replied(ServerPlayer p, RivalCity c, Town t, Entity speaker, String said) {
        List<Component> notes = new ArrayList<>();
        for (String l : Dealings.lines(p.server, c, t)) notes.add(Component.literal(l));
        List<CityTalkPayload.Action> acts = new ArrayList<>(asks(p, c, t));
        if (speaker != null) acts.addAll(own(p, c, t));
        acts.addAll(dealings(p, c, t, speaker));
        chief(p, c, speaker, said, notes, acts);
    }

    /** The chief's page again once a bargain is struck ({@link Bargains}), opening with its answer. */
    static void answered(ServerPlayer p, RivalCity c, Town t, Entity speaker, ChiefTalk.Reply r, String other) {
        replied(p, c, t, speaker, ChiefTalk.reply(r, c.trait(), c.name(), t.name(), other));
    }

    /** A page of choices under one dealing, with a way back. */
    private static void page(ServerPlayer p, RivalCity c, Entity speaker, String said, String note, List<CityTalkPayload.Action> choices) {
        choices(p, c, speaker, said, List.of(Component.literal(note)), choices);
    }

    private static void choices(ServerPlayer p, RivalCity c, Entity speaker, String said, List<Component> notes, List<CityTalkPayload.Action> choices) {
        List<CityTalkPayload.Action> acts = new ArrayList<>(choices);
        acts.add(new CityTalkPayload.Action(BACK, "Not now", "Back to what you were saying.", true));
        chief(p, c, speaker, said, notes, acts);
    }

    /** The way to the troops it offers, which every city and village has. */
    private static CityTalkPayload.Action recruits(ServerPlayer p, RivalCity c) {
        // Whoever has captives along gets a page with both, so that the first never holds more than it has room for.
        if (Ransoms.has(p)) return new CityTalkPayload.Action(PEOPLE, Notify.text("civ.ransom.people").getString(), Notify.text("civ.ransom.people.does", c.name()).getString(), true);
        return hires(c);
    }

    private static CityTalkPayload.Action hires(RivalCity c) {
        return new CityTalkPayload.Action(RECRUITS, Notify.text("civ.recruits.ask").getString(), Notify.text("civ.recruits.ask.city", c.name()).getString(), true);
    }

    // ---- by letter ----------------------------------------------------------------------------------------------------

    /** The speaker's id on a screen with nobody there, and what the Atlas asks for one with, before the city's place. */
    public static final int LETTER = -1;
    public static final String TO = "to:";
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<UUID, UUID>> WRITING =
            dev.primordia.neoforge.util.ServerScoped.perPlayer(java.util.HashMap::new); // memory-only: the city each player has a letter open to

    /** Gifts, words and the answer to a demand go by letter. A pact, a raid, trade and the price of the city take a visit. */
    static boolean byLetter(String action) {
        return action.equals(BACK) || action.equals(YES) || action.equals(NO) || action.equals(MORE) || action.equals(PAY) || action.equals(REFUSE) || action.equals(KIND) || action.equals(HARD) || action.equals(GIFT) || action.startsWith(GIFT + ":");
    }

    /** What the Atlas sends to write to a city it shows. */
    public static String to(int x, int z) {
        return TO + x + "," + z;
    }

    /** What the Atlas sends to plan a raid on a city it shows. */
    public static String raid(int x, int z) {
        return RAID + ":" + x + "," + z;
    }

    /** How a raid on the city would go and what it costs, with the order itself. */
    private static void raidPage(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        List<Component> notes = new ArrayList<>();
        int relation = RivalCities.relation(server, c, t);
        long online = TownSavedData.get(server).onlineDays(t.id());
        notes.add(Notify.text("civ.dawn_raid.troops", Garrisons.guards(server, t.id()), worth(Garrisons.strength(server, t.id()))));
        CitySheet sheet = CitySheet.of(c, dev.primordia.neoforge.clock.WorldClock.day(server), Safety.of(server, c));
        if (CitySheet.known(RivalCityData.get(server).standing(c.id(), t.id(), online), relation, online))
            notes.add(Notify.text("civ.dawn_raid.guards", sheet.garrison(), worth(DawnRaids.guards(server, c)))
                    .append(" ").append(Notify.text("civ.dawn_raid.odds." + DawnRaids.odds(server, c, t).name().toLowerCase(java.util.Locale.ROOT))));
        else notes.add(Notify.text("civ.dawn_raid.unknown", sheet.strength()));
        notes.add(Notify.text("civ.dawn_raid.gain"));
        String friends = String.join(", ", DawnRaids.friends(server, c, t).stream().map(RivalCity::name).toList());
        notes.add(friends.isEmpty() ? Notify.text("civ.dawn_raid.cost", DawnRaidRules.CITY, c.name())
                : Notify.text("civ.dawn_raid.cost_friends", DawnRaidRules.CITY, c.name(), DawnRaidRules.FRIENDS, friends));
        if (Dealings.treaty(server, c.id(), t.id())) notes.add(Notify.text("civ.dawn_raid.treaty", c.name(), -RivalCityRules.BROKE_TREATY));
        Optional<RivalCity> on = DawnRaids.ordered(server, t.id());
        Optional<Component> no = !dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.WAR_BANNER) ? Optional.of(Notify.text("civ.dealings.rank", t.name()))
                : on.filter(o -> !o.id().equals(c.id())).<Component>map(o -> Notify.text("civ.dawn_raid.elsewhere", o.name())).or(() -> DawnRaids.refusal(server, c, t));
        no.ifPresent(notes::add);
        boolean set = on.filter(o -> o.id().equals(c.id())).isPresent();
        send(p, new CityTalkPayload(LETTER, c.id().toString(), Notify.text("civ.dawn_raid.title", c.name()), Notify.text(set ? "civ.dawn_raid.set" : "civ.dawn_raid.ask", t.name(), c.name()), notes,
                List.of(set ? new CityTalkPayload.Action(CALL_OFF, "Call it off", "Your troops stay at home.", true) : action(RAID, "Set out at dawn", "You can call it off until then.", no)), relation, feeling(p, c)));
    }

    /** What a force is worth, as a player reads it. */
    private static String worth(double strength) {
        double tenths = Math.round(strength * 10) / 10.0;
        return tenths == Math.rint(tenths) ? String.valueOf((int) tenths) : String.valueOf(tenths);
    }

    /** The letter's first page. */
    private static void letter(ServerPlayer p, RivalCity c, Town t) {
        replied(p, c, t, null, Notify.text("civ.letters.open", c.name(), t.name()).getString());
    }

    private static void letterAct(ServerPlayer p, String action) {
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty()) return;
        Town t = town.get();
        RivalCityData data = RivalCityData.get(p.server);
        if (action.startsWith(TO) || action.startsWith(RAID + ":"))
            data.atlas(t.id()).stream().filter(id -> data.get(id).filter(c -> to(c.x(), c.z()).equals(action) || raid(c.x(), c.z()).equals(action)).isPresent()).findFirst().ifPresent(id -> WRITING.get().put(p.getUUID(), id));
        UUID city = WRITING.get().get(p.getUUID());
        RivalCity c = city == null ? null : data.get(city).orElse(null);
        // You write to a city your town has met. It answers unless it is besieged or keeps to its own ways.
        if (c == null || data.existing(city, t.id()).filter(dev.primordia.core.civ.rival.CityStanding::met).isEmpty() || RivalCityWorld.shut(p, city)) return;
        if (action.startsWith(RAID)) {
            if (action.equals(RAID)) DawnRaids.order(p, c, t, true); // asked twice if it starts a war
            else if (action.equals(CALL_OFF)) DawnRaids.callOff(p, c, t);
            raidPage(p, c, t);
            return;
        }
        if (!Dealings.open(p.server, c, t)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.letters.none", c.name());
            return;
        }
        if (action.startsWith(TO)) letter(p, c, t);
        else if (byLetter(action)) chiefAct(p, c, t, null, action);
    }

    /** The cities a raid may be against, the nearest few: as many as the screen has room for beside the way back. */
    private static List<CityTalkPayload.Action> targets(ServerPlayer p, RivalCity c, Town t, String act) {
        List<CityTalkPayload.Action> out = new ArrayList<>();
        for (RivalCity o : Dealings.targets(p.server, c, t, true)) {
            if (out.size() == CityTalkPayload.MAX_ACTIONS - 1) break;
            out.add(new CityTalkPayload.Action(act + ":" + shortId(o), o.name(), o.trait().displayName + ", level " + o.level() + ". It will take this as your declaration of war.", true));
        }
        return out;
    }

    /** Enough of a city's id to tell it from the others in the payload's short action id. */
    private static String shortId(RivalCity c) {
        return c.id().toString().substring(0, 23);
    }

    private static Optional<UUID> target(ServerPlayer p, RivalCity c, Town t, String action, String act) {
        if (!action.startsWith(act + ":")) return Optional.empty();
        String id = action.substring(act.length() + 1);
        return Dealings.targets(p.server, c, t, true).stream().filter(o -> shortId(o).equals(id)).map(RivalCity::id).findFirst();
    }

    /** A button on the chief's screen. */
    private static void chiefAct(ServerPlayer p, RivalCity c, Town t, Entity e, String action) {
        if (e != null && Greetings.is(action)) {
            RivalCityWorld.chiefUsed(p, c.id(), e, Greetings.answer(p, c, Greetings.CITY, e, action));
            return;
        }
        if (e != null && askAct(p, c, t, e, action)) return;
        if (action.equals(PEOPLE)) {
            if (e != null) page(p, c, e, Notify.text("civ.ransom.said").getString(), Notify.text("civ.ransom.note", c.name()).getString(), List.of(hires(c),
                    new CityTalkPayload.Action(CAPTIVES, Notify.text("civ.ransom.ask").getString(), Notify.text("civ.ransom.ask.does").getString(), Ransoms.has(p))));
            return;
        }
        if (action.equals(CAPTIVES)) {
            if (e != null) Ransoms.open(p, c, e);
            return;
        }
        if (action.equals(RECRUITS)) {
            if (e != null) Recruits.openCity(p, c, e);
            return;
        }
        if (e != null && (ownAct(p, c, t, e, action) || buying(p, c, t, e, action))) return;
        if (!Dealings.open(p.server, c, t)) {
            if (action.equals(BACK)) RivalCityWorld.chiefUsed(p, c.id(), e);
            return;
        }
        if (e != null && WarTalk.is(action)) {
            Optional<WarTalk.Answer> a = WarTalk.act(p, c, t, action);
            if (a.isEmpty()) RivalCityWorld.chiefUsed(p, c.id(), e); // refused: the chief's first page again
            else if (a.get().more().isEmpty()) replied(p, c, t, e, a.get().said());
            else page(p, c, e, a.get().said(), a.get().note(), a.get().more());
            return;
        }
        Optional<ChiefTalk.Reply> r = Optional.empty();
        String other = "";
        switch (action) {
            case GIFT -> {
                List<CityTalkPayload.Action> sizes = new ArrayList<>();
                List<Integer> gifts = CityDealings.gifts();
                boolean treaty = Dealings.treaty(p.server, c.id(), t.id());
                for (int i = 0; i < gifts.size(); i++) {
                    boolean can = Money.balance(p) >= gifts.get(i);
                    sizes.add(new CityTalkPayload.Action(GIFT + ":" + i, sum(gifts.get(i)), can ? "Standing +" + CityDealings.giftRelation(i, treaty) + "."
                            : "You have " + sum(Money.balance(p)) + ".", can));
                }
                page(p, c, e, "A gift, from " + t.name() + "?", "It comes from your own purse. " + (treaty ? "A city under treaty with you expects gifts, so it counts for less." : "It counts for all of " + t.name() + ".") + loves(p, c, t), sizes);
                return;
            }
            case KIND -> r = Dealings.word(p, c, t, true);
            case HARD -> r = Dealings.word(p, c, t, false);
            case BARGAIN -> {
                if (e != null && Bargains.open(p, c, t)) {
                    Bargains.show(p, c, t, e);
                    return;
                }
            }
            case BREAK -> {
                if (Dealings.pact(p.server, c.id(), t.id()).isPresent() && Civilizations.isSeat(p.server, c.id())) {
                    page(p, c, e, "You gave your word. Do you mean to take it back?", "Breaking the pact costs " + sum(CityDealings.breakCost()) + ", and " + c.name() + " thinks "
                            + -RivalCityRules.BROKE_TREATY + " less of " + t.name() + ".", List.of(new CityTalkPayload.Action(BROKEN, "Break the pact", "There is no taking this back.", true)));
                    return;
                }
            }
            case BROKEN -> r = Dealings.breakPact(p, c, t);
            case HIRE -> {
                if (Dealings.hireRefusal(p, c, t).isEmpty()) {
                    page(p, c, e, "That has its price. Who is it?", "It costs " + sum(CityDealings.tribute(c.level()))
                            + ", from your town's fund, or your own purse if the fund can't. They go at dawn and carry off a fifth of its stores.", targets(p, c, t, HIRE));
                    return;
                }
            }
            case DEMANDS -> {
                List<CityTalkPayload.Action> can = new ArrayList<>(demands(p, c, t));
                if (!can.isEmpty()) {
                    can.add(0, hardWord(!Dealings.may(p, t) ? Optional.of(Notify.text("civ.dealings.rank", t.name()))
                            : Dealings.spokeToday(p.server, c.id(), t.id()) ? Optional.of(Notify.text("civ.dealings.spoke_today", c.name())) : Optional.empty()));
                    page(p, c, e, "Say what you came to say, " + t.name() + ".", "None of this makes you friends here.", can);
                    return;
                }
            }
            case TRIBUTE -> r = Demands.demand(p, c, t);
            case ENEMY -> {
                if (Demands.mayName(p, t) && Demands.canName(p.server, c, t)) {
                    page(p, c, e, "You have something to say to me, " + t.name() + "?", Civilizations.label(p.server, c) + " thinks " + -CityDemands.named().amount() + " less of " + t.name() + " for " + CityDemands.enemyDays()
                            + " days, and may set itself against you in turn. Its enemies think " + CityDemands.against("").amount() + " more of you, and are readier to stand with you against it.",
                            List.of(new CityTalkPayload.Action(ENEMY_YES, "Name it your enemy", "You can't take it back, or name another, for " + CityDemands.enemyDays() + " days.", true)));
                    return;
                }
            }
            case ENEMY_YES -> r = Demands.name(p, c, t);
            case FREE -> {
                int n = dev.primordia.neoforge.civ.war.CityCaptives.ransom(p, c, t);
                if (n > 0 && e != null) {
                    replied(p, c, t, e, "A fair price. Open the gate: " + n + " of " + t.name() + " are going home.");
                    return;
                }
            }
            case STOP -> r = Dealings.trade(p, c, t, true);
            case TRADES -> {
                if (e != null) {
                    trades(p, c, t, e);
                    return;
                }
            }
            case AGREE -> {
                if (e != null) r = TradeAgreements.make(p, c, t, true);
            }
            case RESUME -> {
                Optional<String> promised = Offers.promised(p.server, c, t);
                if (promised.isPresent() && Dealings.mayBreakWord(p, t) && Dealings.paused(p.server, c.id(), t.id())) {
                    page(p, c, e, "You promised " + promised.get() + " to stay away. Shall we trade all the same?", promised.get() + " thinks "
                            + -dev.primordia.core.civ.rival.CityOffers.broken() + " less of " + t.name() + ".", List.of(new CityTalkPayload.Action(RESUMED, "Break the promise", "There is no taking this back.", true)));
                    return;
                }
                r = Dealings.trade(p, c, t, false);
            }
            case RESUMED -> r = Dealings.trade(p, c, t, false);
            case PAY -> r = Dealings.payTribute(p, c, t);
            case REFUSE -> r = Dealings.refuseTribute(p, c, t);
            case YES, NO, MORE -> {
                Optional<Offers.Offer> o = Offers.open(p.server, t).filter(x -> x.by().id().equals(c.id()));
                if (o.isPresent()) {
                    other = o.get().about().name();
                    r = Offers.answer(p, o.get(), t, action.equals(YES) ? Offers.Answer.ACCEPT : action.equals(NO) ? Offers.Answer.REFUSE : Offers.Answer.BARGAIN);
                }
            }
            default -> {
                Optional<UUID> raid = target(p, c, t, action, HIRE);
                other = raid.flatMap(id -> RivalCityData.get(p.server).get(id)).map(RivalCity::name).orElse("");
                if (raid.isPresent()) r = Dealings.hire(p, c, t, raid.get());
                else if (action.startsWith(GIFT + ":") && action.length() == GIFT.length() + 2) r = Dealings.gift(p, c, t, action.charAt(GIFT.length() + 1) - '0');
            }
        }
        if (r.isEmpty() && e == null) letter(p, c, t);
        else if (r.isEmpty()) RivalCityWorld.chiefUsed(p, c.id(), e); // refused, or back: the chief's first page again
        else replied(p, c, t, e, ChiefTalk.reply(r.get(), c.trait(), c.name(), t.name(), other));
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
        if (town.isEmpty()) notes.add(Component.literal((wants.isEmpty() ? "" : "Wants " + String.join(", ", wants) + ". ") + "Sells " + sells + "."));
        else {
            String board = CityMarket.of(server, c, town.get().id()).board();
            if (!board.isEmpty()) notes.add(Component.literal(board));
            if (Doors.at(p, c)) notes.add(Doors.line(server, c, town.get().id()));
            HomeMarkets.line(p, c, town.get().id()).ifPresent(notes::add);
            acts.add(market(p, c, town.get()));
            MarketDesk.saw(p, c, town.get());
        }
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
                notes.add(Component.literal("Your route: " + TradeRoutes.describe(server, c, t) + "."));
                notes.add(Component.literal("A crate is " + TradeRoute.CRATE + " of one item. The less we have of it the more it pays, and each one we get lowers its price until we use it up."));
                TradeDeals.status(server, c, t).ifPresent(st -> notes.add(Component.literal(st)));
                acts.add(deliver(p, c, t));
                Optional<TradeContracts.Contract> cur = TradeDeals.current(server, c.id(), t.id());
                if (cur.isPresent() && cur.get().kind() == TradeContracts.Kind.SHORTAGE)
                    acts.add(new CityTalkPayload.Action(SIGN, "Pay the shortage", "Pays it from your town's stockpile.", true));
            } else {
                said = Component.literal(relation < dev.primordia.core.civ.rival.TradeRoute.OPENS
                        ? pick(p, t.name() + "? I've heard the talk about you. No route until " + c.name() + " thinks better of you.",
                                "Trade with " + t.name() + "? Not while my people speak ill of you.")
                        : pick(p, "A trader from " + t.name() + "! Open a route and my stalls are yours.",
                                c.name() + " is always glad of new customers. Shall we shake on a route?"));
                boolean free = t.style() == TownStyle.MERCANTILE;
                Optional<TradeRoute.Refusal> no = TradeRoute.openRefusal(false, relation,
                        Money.reach(p, t.id()), free);
                String hint = no.map(r -> r == TradeRoute.Refusal.RELATION
                                ? c.name() + " will open a route " + AtlasView.opensWhen(dev.primordia.core.civ.rival.TradeRoute.OPENS) + "."
                                : "Opening a route costs " + routeCost() + " from your town's fund.")
                        .orElse("Crates of " + TradeRoute.CRATE + " you bring me raise your standing and pay your town.");
                acts.add(new CityTalkPayload.Action(ROUTE, free ? "Open trade route (free)" : "Open trade route (" + routeCost() + ")", hint, no.isEmpty()));
                if (relation < dev.primordia.core.civ.rival.TradeRoute.OPENS) notes.add(Component.literal("A route opens " + AtlasView.opensWhen(dev.primordia.core.civ.rival.TradeRoute.OPENS) + "."));
            }
            buys(p, c, t).ifPresent(acts::add);
            Workshops.way(p, c, t).ifPresent(acts::add);
            PlayerCaravans.way(p, c, t).ifPresent(acts::add);
            if (first != null) said = first;
            if (atStall(speaker)) CityVoices.page(p, c, t, dev.primordia.core.civ.rival.Voice.Role.KEEPER, notes, acts);
            CityVoices.letters(p, c, t, acts);
            if (p.getInventory().countItem(Items.EMERALD) > 0 && KeeperMarket.price(server, c, t).isPresent()) acts.add(change(p));
        }
        folk(p, c, speaker, keeperName(speaker, c), said, notes, acts, atStall(speaker) ? Optional.of(dev.primordia.core.civ.rival.Voice.Role.KEEPER) : Optional.empty());
    }

    /** Whether this is the city's own market keeper, and not one at its door. */
    private static boolean atStall(Entity speaker) {
        return RivalCityWorld.KEEPER.equals(speaker.getPersistentData().getString(RivalCityWorld.TAG_ROLE));
    }

    private static Component keeperName(Entity speaker, RivalCity c) {
        return Doors.KEEPER.equals(speaker.getPersistentData().getString(RivalCityWorld.TAG_ROLE)) ? speaker.getDisplayName()
                : CityVoices.title(speaker.getServer(), c, dev.primordia.core.civ.rival.Voice.Role.KEEPER);
    }

    /** The table where the town offers for the city: the sums it may name, and what {@code speaker} says. */
    private static void table(ServerPlayer p, RivalCity c, Town t, Entity speaker, @javax.annotation.Nullable CityPrice.Answer answer) {
        Net.send(p, offers(p, c, t, speaker, answer));
    }

    /** What the table shows, once {@code answer} is given to an offer or before one is made. */
    public static CityOfferPayload offers(ServerPlayer p, RivalCity c, Town t, Entity speaker, @javax.annotation.Nullable CityPrice.Answer answer) {
        var server = p.server;
        List<Integer> offers = CityPrice.offers();
        boolean sold = answer != null && answer.sold;
        // Too little money is told at each sum. Anything else holds for them all.
        String no = sold ? "" : TradeDeals.offerRefusal(p, c, t, offers.getFirst()).filter(r -> r != CityPrice.Refusal.MONEY).map(r -> TradeDeals.words(r, c, t, 0).getString()).orElse("");
        String name = RivalCityWorld.CHIEF.equals(speaker.getPersistentData().getString(RivalCityWorld.TAG_ROLE)) ? leads(server, c) : keeperName(speaker, c).getString();
        String said = answer == null ? "So " + t.name() + " would buy all of " + c.name() + ". What will you give for it?" : answer(answer, c, t);
        return new CityOfferPayload(speaker.getId(), name, c.name(), Money.fund(server, t.id()), Money.balance(p), Money.reach(p, t.id()), offers, TradeDeals.refused(server, c.id(), t.id()),
                sold ? -1 : TradeDeals.hint(server, c, t), dev.primordia.core.civ.rival.MoveTuning.now().after(), said,
                answer == null ? CityOfferPayload.ASKS : !sold ? CityOfferPayload.REFUSED : answer == CityPrice.Answer.GENEROUS ? CityOfferPayload.GLAD : CityOfferPayload.SOLD, no);
    }

    /** For pictures: a full Trade bar, some money and the table, with a city's ruler or governor. Returns whether {@code e} is one. */
    public static boolean forTestsOffer(ServerPlayer p, Entity e) {
        if (!RivalCityWorld.CHIEF.equals(e.getPersistentData().getString(RivalCityWorld.TAG_ROLE))) return false;
        Optional<RivalCity> c = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (c.isEmpty() || t.isEmpty()) return false;
        p.teleportTo(e.getX() + 2, e.getY(), e.getZ());
        RivalCities.setBar(p.server, c.get().id(), t.get().id(), dev.primordia.core.civ.rival.Bar.TRADE, RivalCityRules.JOIN, "test");
        Money.earnFund(p.server, t.get().id(), Math.max(0, CityPrice.offers().get(2) + 1_900 - Money.fund(p.server, t.get().id())), "test");
        return buying(p, c.get(), t.get(), e, PRICE);
    }

    /** Sitting down to buy the city, or an offer for it. Returns whether it was one of those and came to anything. */
    private static boolean buying(ServerPlayer p, RivalCity c, Town t, Entity e, String action) {
        if (action.equals(PRICE) && TradeDeals.forSale(p.server, c, t)) {
            table(p, c, t, e, null);
            return true;
        }
        if (!action.startsWith(OFFER) || action.length() != OFFER.length() + 1) return false;
        Optional<CityPrice.Answer> a = TradeDeals.offer(p, c, t, action.charAt(OFFER.length()) - '0');
        a.ifPresent(x -> table(p, c, t, e, x));
        return a.isPresent();
    }

    /** The word that opens the table, once Trade there is full. */
    private static Optional<CityTalkPayload.Action> buys(ServerPlayer p, RivalCity c, Town t) {
        if (!TradeDeals.forSale(p.server, c, t)) return Optional.empty();
        int least = CityPrice.offers().getFirst();
        return Optional.of(action(PRICE, "Buy the city", "Offer for all of " + c.name() + ". It won't name its price.", TradeDeals.offerRefusal(p, c, t, least).map(r -> TradeDeals.words(r, c, t, least))));
    }

    /** What the city says to an offer. */
    private static String answer(CityPrice.Answer a, RivalCity c, Town t) {
        return switch (a) {
            case SOLD -> "Done. " + c.name() + " is " + t.name() + "'s partner from today.";
            case GENEROUS -> "That is more than we hoped for! " + c.name() + " will remember " + t.name() + "'s open hand.";
            case LOW -> "No, that's too little. Trade with us a while longer, then offer more.";
            case INSULT -> "Is that what you think " + c.name() + " is worth? My people will hear of this.";
        };
    }

    /** The keeper's screen of the nearest rival city to the player's town, with {@code speaker} standing in for the keeper. */
    public static boolean forTestsKeeper(ServerPlayer p, Entity speaker) {
        Optional<RivalCity> city = RivalCities.townOf(p.server, p.getUUID()).stream().flatMap(t -> RivalCities.ensureRing(p.server, t).stream())
                .flatMap(id -> RivalCityData.get(p.server).get(id).stream()).findFirst();
        city.ifPresent(c -> keeper(p, c, speaker));
        return city.isPresent();
    }

    /** The way to the Market screen, where everything the city has is bought and everything it takes is sold. */
    private static CityTalkPayload.Action market(ServerPlayer p, RivalCity c, Town t) {
        Optional<String> no = MarketDesk.closed(p, c, t);
        return new CityTalkPayload.Action(MARKET, "Open the market", no.orElse("Buy and sell by the crate, with your own purse. The keeper has "
                + Money.number(Markets.purse(p.server, c)) + " [money] left to spend today."), no.isEmpty());
    }

    /** Every emerald the player carries that can still be changed today. */
    private static CityTalkPayload.Action change(ServerPlayer p) {
        int n = Math.min(p.getInventory().countItem(Items.EMERALD), Money.changeable(p));
        return n == 0 ? new CityTalkPayload.Action(CHANGE, "Change emeralds", "You can change no more emeralds today.", false)
                : new CityTalkPayload.Action(CHANGE, "Change " + n + " emeralds", "Into " + Money.number(n * MoneyRules.EMERALD) + " [money]. They never change back.", true);
    }

    static CityTalkPayload.Action deliver(ServerPlayer p, RivalCity c, Town t) {
        ItemStack crate = crate(p, c);
        if (crate == null) return new CityTalkPayload.Action(DELIVER, "Hand over a crate", "Carry " + TradeRoute.CRATE + " of one item in a stack.", false);
        if (Dealings.paused(p.server, c.id(), t.id())) return new CityTalkPayload.Action(DELIVER, "Hand over a crate", Notify.text("civ.dealings.is_stopped", c.name()).getString(), false);
        if (TradeRoutes.left(p.server, c, t) <= 0)
            return new CityTalkPayload.Action(DELIVER, "Hand over a crate", "Your route has carried all it can today.", false);
        return new CityTalkPayload.Action(DELIVER, "Hand over " + TradeRoute.CRATE + " " + crate.getHoverName().getString(),
                worth(p, c, t, BuiltInRegistries.ITEM.getKey(crate.getItem()).toString()), true);
    }

    /** What the keeper says to a crate of a good, and what it pays. */
    private static String worth(ServerPlayer p, RivalCity c, Town t, String item) {
        CityMarket m = CityMarket.of(p.server, c, t.id());
        m = m.with(Doors.due(p, c, t.id()));
        return "\"" + m.says(item) + "\" Pays your town " + Money.number(m.pays(item)) + " [money]." + (item.equals(c.speciality()) ? " It wins you nothing here: the city makes its own." : "");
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
        if (entityId == LETTER) {
            letterAct(p, action);
            return;
        }
        if (dev.primordia.neoforge.civ.field.RideIn.act(p, action)) return;
        if (dev.primordia.neoforge.civ.field.Meetings.act(p, entityId, action)) return; // two armies talk from further off
        if (dev.primordia.neoforge.civ.field.HideoutRaid.act(p, entityId, action)) return;
        if (dev.primordia.neoforge.civ.field.LordMeetings.act(p, entityId, action)) return; // a lord on the road
        if (dev.primordia.neoforge.civ.war.MarchTalk.act(p, entityId, action)) return; // one's own troops
        if (dev.primordia.neoforge.voyage.Harbour.act(p, entityId, action)) return; // read from the board across a leader's hall
        Entity e = p.serverLevel().getEntity(entityId);
        if (e == null || e.distanceTo(p) > REACH) return;
        if (dev.primordia.neoforge.civ.vehicle.Errands.act(p, e, action)) return;
        if (dev.primordia.neoforge.tribe.RivalChiefScreen.act(p, e, action)) return;
        if (WellspringDeals.act(p, e, action)) return;
        if (dev.primordia.neoforge.voyage.Commissions.act(p, e, action)) return; // an empire's leader
        if (dev.primordia.neoforge.voyage.HqMarket.act(p, e, action) || dev.primordia.neoforge.voyage.OwnPlaces.act(p, e, action) || dev.primordia.neoforge.voyage.EnvoysRow.act(p, e, action) || dev.primordia.neoforge.voyage.WonYard.act(p, e, action) || dev.primordia.neoforge.voyage.YardTalk.act(p, e, action) || dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.act(p, e, action)) return; // its keepers
        if (TribeContracts.act(p, e, action)) return;
        if (dev.primordia.neoforge.voyage.people.CityVisits.act(p, e, action)) return;
        if (CityFolk.act(p, e, action) || HallLords.act(p, e, action) || HallCourt.act(p, e, action) || LordCells.act(p, e, action)) return;
        Optional<RivalCity> found = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(p.server).get(id));
        String role = e.getPersistentData().getString(RivalCityWorld.TAG_ROLE);
        boolean chief = RivalCityWorld.CHIEF.equals(role);
        if (found.isEmpty() || !chief && !RivalCityWorld.keeps(role)) return;
        RivalCity c = found.get();
        if (RivalCityWorld.shut(p, c.id())) return; // a siege declared while the screen was open
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (town.isEmpty()) return;
        if (chief) {
            chiefAct(p, c, town.get(), e, action);
            return;
        }
        if (action.startsWith("voice:")) {
            if (CityVoices.askHero(p, c, town.get(), atStall(e) ? Optional.of(dev.primordia.core.civ.rival.Voice.Role.KEEPER) : Optional.empty(), action)) return;
            keeper(p, c, e, CityVoices.act(p, c, town.get(), atStall(e) ? Optional.of(dev.primordia.core.civ.rival.Voice.Role.KEEPER) : Optional.empty(), action).orElse(null));
            return;
        }
        boolean open = TradeRoutes.isOpen(p.server, c.id(), town.get().id());
        switch (action) {
            case ROUTE -> { if (!open) TradeRoutes.open(p, c.id()); }
            case SIGN -> { if (open) TradeDeals.payShortage(p, c, town.get()); }
            case BACK -> {}
            case MARKET -> {
                if (MarketDesk.closed(p, c, town.get()).isEmpty()) {
                    MarketDesk.open(p, c, town.get(), e);
                    return;
                }
            }
            case CHANGE -> { if (KeeperMarket.price(p.server, c, town.get()).isPresent()) Money.change(p, Integer.MAX_VALUE, false); }
            case DELIVER -> {
                ItemStack crate = open ? crate(p, c) : null;
                if (crate != null) TradeRoutes.handOver(p, c, crate);
            }
            default -> {
                if (action.startsWith(WORKSHOP)) {
                    if (Workshops.act(p, c, town.get(), e, action)) return;
                    break;
                }
                if (action.startsWith(CARAVAN)) {
                    if (PlayerCaravans.act(p, c, town.get(), e, action)) return;
                    break;
                }
                if (buying(p, c, town.get(), e, action)) return;
                if (!action.equals(PRICE) && !action.startsWith(OFFER)) return;
            }
        }
        keeper(p, c, e);
    }

    private static String pick(ServerPlayer p, String a, String b) {
        return (p.getUUID().hashCode() & 1) == 0 ? a : b; // steady from press to press
    }

    /** A page of the keeper's own, such as the one about workshops. */
    static void page(ServerPlayer p, RivalCity c, Entity speaker, String said, List<Component> notes, List<CityTalkPayload.Action> acts) {
        send(p, new CityTalkPayload(speaker.getId(), c.id().toString(), keeperName(speaker, c), Component.literal(said), notes, acts, relation(p, c), feeling(p, c)));
    }

    /** One of the city's people ({@link CityFolk}). One who speaks for it ({@link CityVoices}) shows what they think themselves. */
    static void folk(ServerPlayer p, RivalCity c, Entity speaker, Component title, Component said, List<Component> notes, List<CityTalkPayload.Action> acts, Optional<dev.primordia.core.civ.rival.Voice.Role> voice) {
        Optional<Town> town = voice.isEmpty() ? Optional.empty() : RivalCities.townOf(p.server, p.getUUID());
        List<String> feeling = new ArrayList<>(feeling(p, c));
        int lean = town.map(t -> CityVoices.lean(p.server, c.id(), t.id(), voice.get())).orElse(0);
        int name = town.map(t -> TownNames.moves(p.server, c, t, voice.get())).orElse(0);
        if (name != 0) feeling.add(0, Notify.text("civ.name.feeling", (name > 0 ? "+" : "") + name).getString());
        if (lean != 0) feeling.add(0, Notify.text("civ.voices.lean", CityVoices.name(p.server, c, voice.get()), (lean > 0 ? "+" : "") + lean).getString());
        send(p, new CityTalkPayload(speaker.getId(), c.id().toString(), title, said, notes, acts, town.map(t -> CityVoices.opinion(p.server, c, t, voice.get())).orElse(relation(p, c)), feeling));
    }

    private static void send(ServerPlayer p, CityTalkPayload talk) {
        if (Net.send(p, talk)) return;
        p.sendSystemMessage(talk.title().copy().withStyle(ChatFormatting.GOLD));
        p.sendSystemMessage(talk.said());
        talk.notes().forEach(p::sendSystemMessage);
    }
}

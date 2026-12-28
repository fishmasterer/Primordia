package dev.primordia.neoforge.civ.rival;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityOffers;
import dev.primordia.core.civ.rival.CityOffers.Kind;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.OfferTuning;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rival cities that come to a town by themselves (rules in {@link CityOffers}): one offers a pact against a city both dislike, or demands
 * that the town stop trading with its enemy, and the leader or a steward accepts, refuses or bargains. Also the favour a town wins with a
 * city by fighting its enemy. What a town does unasked is {@link Dealings}'.
 */
public final class Offers {
    private Offers() {}

    /** What a city asks of a town about a third one, and the days left to answer. */
    public record Offer(Kind kind, RivalCity by, RivalCity about, int left) {}

    public enum Answer { ACCEPT, REFUSE, BARGAIN }

    static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("offer")
                        .then(Commands.literal("accept").executes(c -> command(c, Answer.ACCEPT)))
                        .then(Commands.literal("refuse").executes(c -> command(c, Answer.REFUSE)))
                        .then(Commands.literal("bargain").executes(c -> command(c, Answer.BARGAIN))))));
    }

    public static boolean enabled() {
        return Dealings.enabled() && PrimordiaConfig.get(PrimordiaConfig.CITY_OFFERS);
    }

    // ---- enemies ------------------------------------------------------------------------------------------------

    /** Whether two cities are set against each other: by a pact, or because one side is the other's nemesis. */
    static boolean enemies(MinecraftServer server, RivalCity a, RivalCity b) {
        if (a.id().equals(b.id()) || Civilizations.together(server, a.id(), b.id())) return false;
        return Dealings.atWar(server, a, b) || RivalMinds.enabled()
                && (RivalMinds.nemesis(server, a.id()).filter(Civilizations.seat(server, b.id())::equals).isPresent()
                || RivalMinds.nemesis(server, b.id()).filter(Civilizations.seat(server, a.id())::equals).isPresent());
    }

    private static boolean foughtLately(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).existing(city, town).map(s -> CityOffers.holds(s.progress(CityDealings.ROUTE, CityOffers.FOUGHT), Dealings.online(server, town))).orElse(false);
    }

    /**
     * The enemy of this city that the town has lately fought, if that pleases it: it doesn't dislike the town, by {@code relation}, which
     * is what it thinks without this, and the town hasn't fought it as well.
     */
    static Optional<RivalCity> sharedEnemy(MinecraftServer server, RivalCity c, Town t, int relation) {
        if (!Dealings.enabled() || CityOffers.dislikes(relation) || !Dealings.fairGame(server, c) || foughtLately(server, c.id(), t.id())) return Optional.empty();
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id())) {
            if (id.equals(c.id()) || !foughtLately(server, id, t.id())) continue;
            Optional<RivalCity> o = data.get(id).filter(x -> enemies(server, c, x));
            if (o.isPresent()) return o;
        }
        return Optional.empty();
    }

    /** The town fought a city: its enemies are pleased for a while, and the town is told which. */
    static void fought(MinecraftServer server, UUID city, Town t) {
        RivalCityData data = RivalCityData.get(server);
        Optional<RivalCity> on = data.get(city);
        if (!Dealings.enabled() || on.isEmpty()) return;
        List<UUID> had = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) if (pleased(server, id, t, on.get())) had.add(id);
        Dealings.put(server, city, t.id(), CityOffers.FOUGHT, CityOffers.foughtUntil(Dealings.online(server, t.id())));
        for (UUID id : data.atlas(t.id())) {
            if (had.contains(id) || !data.existing(id, t.id()).map(CityStanding::met).orElse(false) || !pleased(server, id, t, on.get())) continue;
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.dealings.shared_enemy",
                    on.get().name(), data.get(id).orElseThrow().name(), RivalCityRules.SHARED_ENEMY, OfferTuning.now().foughtDays());
        }
    }

    private static boolean pleased(MinecraftServer server, UUID id, Town t, RivalCity enemy) {
        return RivalCityData.get(server).get(id).map(c -> RivalCities.standing(server, c, t).contains(RivalCityRules.sharedEnemy(enemy.name()))).orElse(false);
    }

    // ---- what a city asks ---------------------------------------------------------------------------------------

    /** The offer the town hasn't answered, if there is one. */
    public static Optional<Offer> open(MinecraftServer server, Town t) {
        if (!Dealings.enabled()) return Optional.empty();
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id())) {
            Optional<CityStanding> s = data.existing(id, t.id());
            Optional<RivalCity> by = data.get(id);
            if (s.isEmpty() || by.isEmpty()) continue;
            for (Kind k : Kind.values())
                for (Map.Entry<String, Integer> e : s.get().progress().getOrDefault(k.route, Map.of()).entrySet()) {
                    if (e.getValue() <= 0) continue;
                    Optional<RivalCity> about = data.get(UUID.fromString(e.getKey()));
                    if (about.isPresent()) return Optional.of(new Offer(k, by.get(), about.get(), e.getValue()));
                }
        }
        return Optional.empty();
    }

    private static void put(MinecraftServer server, Offer o, Town t, int left) {
        RivalCities.putProgress(server, o.by().id(), t.id(), o.kind().route, o.about().id().toString(), left);
    }

    private static boolean trades(MinecraftServer server, RivalCity o, Town t) {
        return Dealings.fairGame(server, o) && TradeRoutes.isOpen(server, o.id(), t.id()) && !Dealings.paused(server, o.id(), t.id());
    }

    /** Whether the city is in a state to ask anything of the town. */
    private static boolean may(MinecraftServer server, RivalCity c, Town t) {
        return c.placed() && c.trait() != RivalTrait.HERMIT && Dealings.open(server, c, t) && RivalActs.free(server, c.id()) && Sieges.on(server, c.id()).isEmpty()
                && Dealings.standing(server, c.id(), t.id()).met();
    }

    /** Whether what it asks for can still be done, whatever it thinks by now. */
    private static boolean possible(MinecraftServer server, Offer o, Town t) {
        if (o.kind() == Kind.TRADE) return may(server, o.by(), t) && TradeAgreements.stands(server, o.by(), t);
        return may(server, o.by(), t) && (o.kind() == Kind.STOP ? trades(server, o.about(), t)
                : Dealings.pact(server, o.by().id(), t.id()).isEmpty() && targets(server, o.by(), t).stream().anyMatch(x -> same(server, x, o.about())));
    }

    /** What a city would ask of the town about another now. */
    private static Optional<Kind> asks(MinecraftServer server, RivalCity c, RivalCity o, Town t, List<RivalCity> targets) {
        return CityOffers.asks(RivalCities.relation(server, c, t), RivalCities.relation(server, o, t), enemies(server, c, o), 1 + RivalMinds.held(server, t),
                targets.stream().anyMatch(x -> same(server, x, o)), trades(server, o, t));
    }

    private static boolean same(MinecraftServer server, RivalCity a, RivalCity b) {
        return Civilizations.seat(server, a.id()).equals(Civilizations.seat(server, b.id()));
    }

    /** Whom it could ask the town to go to war with: nobody, unless it speaks for its side. */
    private static List<RivalCity> targets(MinecraftServer server, RivalCity c, Town t) {
        return !Civilizations.isSeat(server, c.id()) || Dealings.pact(server, c.id(), t.id()).isPresent() ? List.of() : Dealings.targets(server, c, t, false);
    }

    /** A dawn with someone on who may answer: an open offer loses a day. Returns whether the town has one, or had until now. */
    static boolean waiting(MinecraftServer server, Town t) {
        Optional<Offer> open = open(server, t);
        if (open.isEmpty()) return false;
        Offer o = open.get();
        var members = RivalCities.members(server, t);
        if (!enabled() || !possible(server, o, t) || o.kind() != Kind.TRADE && asks(server, o.by(), o.about(), t, targets(server, o.by(), t)).filter(k -> k == o.kind()).isEmpty()) {
            put(server, o, t, 0);
            Notify.newsAll(server, members, Notify.Tone.NEWS, o.kind() == Kind.TRADE ? "civ.trade_pact.offer_gone" : "civ.dealings.offer_dropped", o.by().name(), o.about().name());
        } else if (o.left() <= 1 && o.kind() == Kind.TRADE) {
            put(server, o, t, 0);
            Notify.newsAll(server, members, Notify.Tone.NEWS, "civ.trade_pact.offer_gone", o.by().name());
        } else if (o.left() <= 1) {
            refused(server, o, t);
            Notify.newsAll(server, members, Notify.Tone.DANGER, "civ.dealings.offer_lapsed", o.by().name(), o.about().name(), -CityDealings.refusal());
        } else {
            put(server, o, t, o.left() - 1);
            tell(server, new Offer(o.kind(), o.by(), o.about(), o.left() - 1), t);
        }
        return true;
    }

    /** A dawn on which nothing waits for the town's answer: a city that has something to ask may come with it. */
    static void ask(MinecraftServer server, Town t) {
        if (enabled()) ask(server, t, false);
    }

    private static void ask(MinecraftServer server, Town t, boolean surely) {
        RivalCityData data = RivalCityData.get(server);
        long online = Dealings.online(server, t.id());
        for (UUID id : data.atlas(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || !surely && !CityOffers.today(t.id(), id, online) || !may(server, c, t)
                    || CityOffers.holds(Dealings.get(server, id, t.id(), CityOffers.REST), online)) continue;
            List<RivalCity> targets = targets(server, c, t);
            for (UUID other : data.atlas(t.id())) {
                RivalCity o = data.get(other).orElse(null);
                Optional<Kind> kind = o == null ? Optional.empty() : asks(server, c, o, t, targets);
                if (kind.isEmpty()) continue;
                Offer offer = new Offer(kind.get(), c, o, CityOffers.days());
                put(server, offer, t, offer.left());
                Dealings.put(server, id, t.id(), CityOffers.REST, CityOffers.restUntil(online));
                tell(server, offer, t);
                return;
            }
        }
    }

    /** A ruler proposes a trade agreement, if nothing else waits for the town's answer. */
    static void trade(MinecraftServer server, RivalCity c, Town t) {
        if (!enabled() || open(server, t).isPresent() || Dealings.demand(server, t.id()).isPresent() || !may(server, c, t)) return;
        Offer o = new Offer(Kind.TRADE, c, c, CityOffers.days());
        put(server, o, t, o.left());
        tell(server, o, t);
    }

    /** Everyone on hears of it; those who may answer get the three buttons. */
    private static void tell(MinecraftServer server, Offer o, Town t) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p == null) continue;
            if (o.kind() == Kind.TRADE) {
                Notify.news(p, Notify.Tone.NEWS, "civ.trade_pact.offer", Civilizations.label(server, o.by()), t.name(), o.left());
                if (Dealings.may(p, t)) p.sendSystemMessage(Dealings.button("civ.dealings.offer_accept", "/town offer accept", Component.literal(gain(server, o)))
                        .append(" ").append(Dealings.button("civ.dealings.offer_refuse", "/town offer refuse", Notify.text("civ.trade_pact.refuse_hover"))));
                continue;
            }
            if (o.kind() == Kind.PACT) Notify.news(p, Notify.Tone.NEWS, "civ.dealings.offer_pact", o.by().name(), t.name(), o.about().name(), Money.text(Dealings.pactPays(server)), o.left());
            else Notify.news(p, Notify.Tone.DANGER, "civ.dealings.offer_stop", o.by().name(), t.name(), o.about().name(), o.left());
            if (Dealings.may(p, t)) p.sendSystemMessage(Dealings.button("civ.dealings.offer_accept", "/town offer accept", Component.literal(gain(server, o)))
                    .append(" ").append(Dealings.button("civ.dealings.offer_bargain", "/town offer bargain", Component.literal(bargain(server, o, t))))
                    .append(" ").append(Dealings.button("civ.dealings.offer_refuse", "/town offer refuse", Notify.text("civ.dealings.offer_refuse_hover", o.by().name(), -CityDealings.refusal()))));
        }
    }

    // ---- the answer ---------------------------------------------------------------------------------------------

    /** What accepting does, in a line. */
    static String gain(MinecraftServer server, Offer o) {
        if (o.kind() == Kind.TRADE) return TradeAgreements.gain();
        return o.kind() == Kind.PACT ? "It pays your town's fund " + Money.text(Dealings.pactPays(server)).getString() + " and goes to war with " + o.about().name() + ", which takes it as your declaration of war too."
                : "Your trade with " + o.about().name() + " stops, for " + CityOffers.stopDays() + " days at least. Standing +" + CityOffers.kept() + ".";
    }

    private static int more(MinecraftServer server, Offer o) {
        return dev.primordia.neoforge.civ.SellBack.difficulty(server).pays(CityOffers.more(o.kind()));
    }

    /** What bargaining may bring, in a line. */
    static String bargain(MinecraftServer server, Offer o, Town t) {
        String sum = Money.text(more(server, o)).getString();
        String chance = CityDealings.pactWord(CityOffers.bargain(o.kind(), RivalCities.trueRelation(server, o.by(), t)));
        return o.kind() == Kind.PACT ? "Ask for " + sum + ". " + chance + " If it doesn't, it takes back its offer."
                : "Ask for " + sum + " to do it, in place of its thanks. " + chance + " If it doesn't, that counts as a refusal.";
    }

    private static int command(CommandContext<CommandSourceStack> ctx, Answer a) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        Optional<Offer> o = t.flatMap(x -> open(p.server, x));
        if (o.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.offer_none");
            return 0;
        }
        return answer(p, o.get(), t.get(), a).isPresent() ? 1 : 0;
    }

    /** The leader or a steward answers. A bargain that fails ends the offer. */
    public static Optional<ChiefTalk.Reply> answer(ServerPlayer p, Offer o, Town t, Answer a) {
        var server = p.server;
        RivalCity c = o.by(), x = o.about();
        if (open(server, t).filter(o::equals).isEmpty()) return Optional.empty();
        if (!Dealings.may(p, t)) return Dealings.notAllowed(p, t);
        if (!enabled() || !possible(server, o, t)) {
            put(server, o, t, 0);
            return Dealings.refuse(p, "civ.dealings.offer_dropped", c.name(), x.name());
        }
        if (o.kind() == Kind.TRADE) {
            if (a == Answer.BARGAIN) return Optional.empty(); // there is nothing to haggle over
            put(server, o, t, 0);
            if (a == Answer.ACCEPT) return TradeAgreements.make(p, c, t, false);
            Dealings.news(p, t, Notify.Tone.NEWS, "civ.trade_pact.refused", c.name());
            return Optional.of(ChiefTalk.Reply.NO_TRADE);
        }
        if (a == Answer.REFUSE) {
            refused(server, o, t);
            Dealings.news(p, t, Notify.Tone.DANGER, "civ.dealings.offer_refused", c.name(), x.name(), -CityDealings.refusal());
            return Optional.of(o.kind() == Kind.PACT ? ChiefTalk.Reply.TURNED_DOWN : ChiefTalk.Reply.KEPT_ON);
        }
        boolean more = a == Answer.BARGAIN;
        if (more && !CityOffers.agrees(o.kind(), t.id(), c.id(), Dealings.online(server, t.id()), RivalCities.trueRelation(server, c, t))) {
            if (o.kind() == Kind.PACT) {
                put(server, o, t, 0);
                Dealings.news(p, t, Notify.Tone.NEWS, "civ.dealings.offer_no_more", c.name(), x.name());
                return Optional.of(ChiefTalk.Reply.NO_MORE);
            }
            refused(server, o, t);
            Dealings.news(p, t, Notify.Tone.DANGER, "civ.dealings.offer_stop_no_more", c.name(), x.name(), -CityDealings.refusal());
            return Optional.of(ChiefTalk.Reply.KEPT_ON);
        }
        put(server, o, t, 0);
        if (o.kind() == Kind.PACT) return Optional.of(Dealings.joinPact(p, c, t, x, more ? more(server, o) : Dealings.pactPays(server)));
        int online = (int) Dealings.online(server, t.id());
        Dealings.put(server, x.id(), t.id(), CityDealings.PAUSED, online + 1);
        RivalCities.putProgress(server, c.id(), t.id(), CityOffers.PROMISED, x.id().toString(), online + CityOffers.stopDays());
        if (more) {
            Money.earnFund(server, t.id(), more(server, o), MoneyRules.PACT);
            Dealings.news(p, t, Notify.Tone.NEWS, "civ.dealings.offer_stopped_paid", x.name(), c.name(), Money.text(more(server, o)), CityOffers.stopDays());
        } else {
            RivalCities.addRelation(server, c.id(), t.id(), CityOffers.kept(), "you stopped trading with its enemy");
            Dealings.news(p, t, Notify.Tone.NEWS, "civ.dealings.offer_stopped", x.name(), c.name(), CityOffers.kept(), CityOffers.stopDays());
        }
        return Optional.of(ChiefTalk.Reply.CUT_OFF);
    }

    private static void refused(MinecraftServer server, Offer o, Town t) {
        put(server, o, t, 0);
        RivalCities.addRelation(server, o.by().id(), t.id(), CityDealings.refusal(), "you refused what it asked");
    }

    // ---- a promise not to trade ---------------------------------------------------------------------------------

    private static List<RivalCity> promisedTo(MinecraftServer server, RivalCity x, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> out = new ArrayList<>();
        for (UUID id : data.atlas(t.id()))
            if (data.existing(id, t.id()).filter(s -> !s.holds() && CityOffers.holds(s.progress(CityOffers.PROMISED, x.id().toString()), Dealings.online(server, t.id()))).isPresent())
                data.get(id).filter(c -> Dealings.fairGame(server, c)).ifPresent(out::add);
        return out;
    }

    /** The cities the town has promised not to trade with this one yet. */
    static Optional<String> promised(MinecraftServer server, RivalCity x, Town t) {
        List<RivalCity> to = Dealings.enabled() ? promisedTo(server, x, t) : List.of();
        return to.isEmpty() ? Optional.empty() : Optional.of(String.join(" and ", to.stream().map(RivalCity::name).toList()));
    }

    /** The town trades with a city again: whoever it promised not to holds it against it. */
    static void resumed(MinecraftServer server, RivalCity x, Town t) {
        for (RivalCity c : promisedTo(server, x, t)) {
            RivalCities.putProgress(server, c.id(), t.id(), CityOffers.PROMISED, x.id().toString(), 0);
            RivalCities.addRelation(server, c.id(), t.id(), CityOffers.broken(), "a broken promise");
            TownNames.did(server, t.id(), TownName.Deed.BROKE_PROMISE);
            Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.DANGER, "civ.dealings.offer_broken", c.name(), x.name(), -CityOffers.broken());
        }
    }

    /** What the Atlas and the chief say of an offer that waits. */
    static Optional<String> line(MinecraftServer server, RivalCity c, Town t) {
        return open(server, t).filter(o -> o.by().id().equals(c.id())).map(o -> (o.kind() == Kind.TRADE ? "It offers you a trade agreement" : o.kind() == Kind.PACT ? "It asks you to stand with it against " + o.about().name()
                : "It demands that you stop trading with its enemy " + o.about().name()) + ". Days left to answer: " + o.left() + ".");
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** A dawn on which a city that has something to ask is sure to. */
    public static void forTestsAsk(MinecraftServer server, Town t) {
        ask(server, t, true);
    }
}

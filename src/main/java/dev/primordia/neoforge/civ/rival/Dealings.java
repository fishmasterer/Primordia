package dev.primordia.neoforge.civ.rival;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.civ.SpireRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.CityDealings;
import dev.primordia.core.civ.rival.CityDemands;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A town's dealings with a rival city's chief (exact Civilization handoff, step 3; rules in {@link CityDealings}): gifts,
 * words, a pact against a third city, a paid raid, tribute, and trade stopped by choice. Everything is kept in the
 * town's standing with the city, so it belongs to the town and not to the member who did it. The chief's screen is
 * {@link CityTalk}'s.
 */
public final class Dealings {
    private Dealings() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal("town")
                .then(Commands.literal("tribute")
                        .then(Commands.literal("pay").executes(c -> answer(c, true)))
                        .then(Commands.literal("refuse").executes(c -> answer(c, false))))));
        Offers.register();
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.RIVALS) && PrimordiaConfig.get(PrimordiaConfig.CITY_DEALINGS);
    }

    // ---- what is kept -------------------------------------------------------------------------------------------

    static int get(MinecraftServer server, UUID city, UUID town, String key) {
        return RivalCities.progress(server, city, town, CityDealings.ROUTE, key);
    }

    static void put(MinecraftServer server, UUID city, UUID town, String key, int value) {
        RivalCities.putProgress(server, city, town, CityDealings.ROUTE, key, value);
    }

    static long online(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    static CityStanding standing(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).standing(city, town, online(server, town));
    }

    static boolean may(ServerPlayer p, Town t) {
        return Roles.may(p.server, t, p.getUUID(), TownRoles.Act.DEAL);
    }

    /** Whether a treaty stands between a town and a city, which its ruler made for every city of its civilization. */
    public static boolean treaty(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).existing(Civilizations.seat(server, city), town).map(CityStanding::treaty).orElse(false);
    }

    /** Whether the player may break the town's word to a city: a deed every city judges the town by. */
    static boolean mayBreakWord(ServerPlayer p, Town t) {
        return Roles.may(p.server, t, p.getUUID(), TownRoles.Act.BREAK_WORD);
    }

    /** What anyone else is told who tries to. */
    static Component wordRank(Town t) {
        return Notify.text("civ.offices.word_rank", t.name());
    }

    /** Whether a city leaves a town be: a treaty stands between them, or the town paid it tribute lately. */
    public static boolean truce(MinecraftServer server, UUID city, UUID town) {
        return enabled() && (treaty(server, city, town) || CityDealings.spared(get(server, Civilizations.seat(server, city), town, CityDealings.SPARED), online(server, town)));
    }

    public static boolean paused(MinecraftServer server, UUID city, UUID town) {
        return enabled() && RivalCityData.get(server).existing(city, town).map(CityDealings::paused).orElse(false);
    }

    /** Whether the chief deals with this town at all: a free city keeps to its own ways, and a city the town holds takes no gifts from it. */
    static boolean open(MinecraftServer server, RivalCity c, Town t) {
        return enabled() && !FreeCities.is(server, c.id()) && !RivalCityData.get(server).isCharter(c.id()) && !standing(server, c.id(), t.id()).holds();
    }

    /** The news page of every member who is on: who did it, so that a deed that costs the town is never a secret. */
    static void news(ServerPlayer p, Town t, Notify.Tone tone, String key, Object... args) {
        Object[] all = new Object[args.length + 1];
        all[0] = p.getGameProfile().getName();
        System.arraycopy(args, 0, all, 1, args.length);
        Notify.newsAll(p.server, RivalCities.members(p.server, t), tone, key, all);
    }

    static Optional<ChiefTalk.Reply> refuse(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, key, args);
        return Optional.empty();
    }

    static Optional<ChiefTalk.Reply> notAllowed(ServerPlayer p, Town t) {
        return refuse(p, "civ.dealings.rank", t.name());
    }

    // ---- gifts and words ----------------------------------------------------------------------------------------

    static boolean gaveToday(MinecraftServer server, UUID city, UUID town) {
        return CityDealings.done(get(server, city, town, CityDealings.GIFT_DAY), online(server, town));
    }

    /** Any member gives the city a gift from their own purse, one a day for each town. */
    public static Optional<ChiefTalk.Reply> gift(ServerPlayer p, RivalCity c, Town t, int size) {
        var server = p.server;
        List<Integer> gifts = CityDealings.gifts();
        if (!payGift(p, c, t, size)) return Optional.empty();
        int by = giftGiven(server, c, t, size);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.8f, 1);
        news(p, t, Notify.Tone.NEWS, "civ.dealings.gift", c.name(), Money.text(gifts.get(size)), by);
        return Optional.of(ChiefTalk.Reply.GIFT);
    }

    /** Takes a gift from the giver's purse and counts it as the town's for today: given at once, or sent with a vehicle. */
    public static boolean payGift(ServerPlayer p, RivalCity c, Town t, int size) {
        List<Integer> gifts = CityDealings.gifts();
        if (size < 0 || size >= gifts.size() || !open(p.server, c, t)) return false;
        if (Demands.noGifts(p.server, c, t)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.no_gifts", c.name());
            return false;
        }
        if (gaveToday(p.server, c.id(), t.id())) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.gave_today", c.name());
            return false;
        }
        if (!Money.pay(p, gifts.get(size), MoneyRules.CITY_GIFT)) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.no_purse", Money.text(gifts.get(size)));
            return false;
        }
        put(p.server, c.id(), t.id(), CityDealings.GIFT_DAY, (int) online(p.server, t.id()) + 1);
        return true;
    }

    /** A gift already paid for reaches the city. Returns what it did to the relation. */
    public static int giftGiven(MinecraftServer server, RivalCity c, Town t, int size) {
        int by = CityDealings.giftRelation(size, treaty(server, c.id(), t.id()));
        RivalCities.addRelation(server, c.id(), t.id(), by, "a gift");
        return by;
    }

    /** Whether the chief takes gifts from this town, and whether it had one today. */
    public static boolean takesGifts(MinecraftServer server, RivalCity c, Town t) {
        return open(server, c, t) && !Demands.noGifts(server, c, t);
    }

    public static boolean hadGift(MinecraftServer server, RivalCity c, Town t) {
        return gaveToday(server, c.id(), t.id());
    }

    static boolean spokeToday(MinecraftServer server, UUID city, UUID town) {
        return CityDealings.done(get(server, city, town, CityDealings.WORD_DAY), online(server, town));
    }

    /** The leader or a steward says a kind word, or a hard one, once a day. */
    public static Optional<ChiefTalk.Reply> word(ServerPlayer p, RivalCity c, Town t, boolean kind) {
        var server = p.server;
        if (!open(server, c, t)) return Optional.empty();
        if (!may(p, t)) return notAllowed(p, t);
        if (spokeToday(server, c.id(), t.id())) return refuse(p, "civ.dealings.spoke_today", c.name());
        put(server, c.id(), t.id(), CityDealings.WORD_DAY, (int) online(server, t.id()) + 1);
        int by = CityDealings.word(kind);
        RivalCities.addRelation(server, c.id(), t.id(), by, kind ? "a kind word" : "a hard word");
        news(p, t, Notify.Tone.NEWS, kind ? "civ.dealings.kind_word" : "civ.dealings.hard_word", c.name(), Math.abs(by));
        return Optional.of(kind ? ChiefTalk.Reply.KIND : ChiefTalk.Reply.HARD);
    }

    // ---- other cities -------------------------------------------------------------------------------------------

    /** Whether two cities stand by each other: they have one ruler, or one trades with the other or answers to it. */
    static boolean linked(MinecraftServer server, UUID a, UUID b) {
        if (Civilizations.together(server, a, b)) return true;
        RivalActs.Data acts = RivalActs.Data.get(server);
        return acts.partner(a).filter(b::equals).isPresent() || acts.partner(b).filter(a::equals).isPresent()
                || acts.absorbedBy(a).filter(b::equals).isPresent() || acts.absorbedBy(b).filter(a::equals).isPresent();
    }

    /** Whether a rival city may be raided for a pact or for pay: never one that any town holds, nor a free city. */
    static boolean fairGame(MinecraftServer server, RivalCity o) {
        return o.placed() && RivalActs.holder(server, o.id()).isEmpty() && !FreeCities.is(server, o.id()) && !RivalCityData.get(server).isCharter(o.id());
    }

    /**
     * The cities this one could be set against, nearest to it first: on the town's Atlas, met, and in its reach. A raid is on one city.
     * A war is on a whole civilization, so there is one city for each: the capital, or the nearest where that isn't among them.
     */
    static List<RivalCity> targets(MinecraftServer server, RivalCity c, Town t, boolean raid) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> out = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> o = data.get(id);
            if (id.equals(c.id()) || o.isEmpty() || !o.get().dim().equals(c.dim()) || !data.existing(id, t.id()).map(CityStanding::met).orElse(false)) continue;
            if (!fairGame(server, o.get()) || linked(server, c.id(), id) || Demands.leftBe(server, id, t.id())) continue;
            if (!CityDealings.canRaid(raid ? c.strength() : Integer.MAX_VALUE, o.get().strength(), RivalActs.distance(c, o.get()))) continue;
            out.add(o.get());
        }
        out.sort(Comparator.comparingDouble(o -> RivalActs.distance(c, o)));
        if (raid) return out;
        Map<UUID, RivalCity> sides = new java.util.LinkedHashMap<>();
        for (RivalCity o : out) sides.merge(Civilizations.seat(server, o.id()), o, (a, b) -> Civilizations.isSeat(server, b.id()) ? b : a);
        return List.copyOf(sides.values());
    }

    /** The city counts the town as having declared war on it, as it does when a siege is declared. */
    private static void declared(MinecraftServer server, RivalCity on, Town t) {
        int meter = Relations.get(server, Side.town(t.id()), Side.city(on.id())).meter();
        if (meter > SiegeRules.DECLARE_CITY) RivalCities.addRelation(server, on.id(), t.id(), SiegeRules.DECLARE_CITY - meter, "you set a city against it");
        Offers.fought(server, on.id(), t);
    }

    // ---- a pact -------------------------------------------------------------------------------------------------

    /** The city the town and {@code city} stand together against: the capital of the other side, or a city alone, while no town holds it. */
    public static Optional<RivalCity> pact(MinecraftServer server, UUID city, UUID town) {
        if (!enabled()) return Optional.empty();
        return RivalCityData.get(server).existing(Civilizations.seat(server, city), town).filter(s -> !s.holds()).flatMap(s -> against(server, s));
    }

    private static Optional<RivalCity> against(MinecraftServer server, CityStanding s) {
        for (Map.Entry<String, Integer> e : s.progress().getOrDefault(CityDealings.PACT, Map.of()).entrySet())
            if (e.getValue() > 0) {
                Optional<RivalCity> o = Civilizations.standIn(server, UUID.fromString(e.getKey())).flatMap(RivalCityData.get(server)::get).filter(x -> fairGame(server, x));
                if (o.isPresent()) return o;
            }
        return Optional.empty();
    }

    /** Forgets whom a pact was against. */
    private static void endPact(MinecraftServer server, UUID city, UUID town) {
        for (String k : standing(server, city, town).progress().getOrDefault(CityDealings.PACT, Map.of()).keySet())
            RivalCities.putProgress(server, city, town, CityDealings.PACT, k, 0);
    }

    /** How likely a city is to go to war with another beside the town. It is more so against an enemy that both have. */
    static double pactChance(MinecraftServer server, RivalCity c, Town t, RivalCity on) {
        int relation = RivalCities.trueRelation(server, c, t);
        return Demands.shares(server, c, on, t) ? CityDemands.stands(relation) : CityDealings.pactChance(relation);
    }

    /** The cities it might agree to stand against. */
    static List<RivalCity> pactTargets(MinecraftServer server, RivalCity c, Town t) {
        return targets(server, c, t, false).stream().filter(o -> pactChance(server, c, t, o) > 0).toList();
    }

    /** Why no pact can be asked for now, as a message and its words, or empty. */
    static Optional<Component> pactRefusal(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        if (!may(p, t)) return Optional.of(Notify.text("civ.dealings.rank", t.name()));
        if (!RivalActs.free(server, c.id())) return Optional.of(Notify.text("civ.dealings.not_its_own", c.name()));
        if (!Civilizations.isSeat(server, c.id())) return Optional.of(askRuler(server, c, t));
        List<RivalCity> all = targets(server, c, t, false);
        if (CityDealings.pactChance(RivalCities.trueRelation(server, c, t)) <= 0 && all.stream().noneMatch(o -> pactChance(server, c, t, o) > 0)) return Optional.of(Notify.text("civ.dealings.not_liked", c.name()));
        if (CityDealings.done(get(server, c.id(), t.id(), CityDealings.PACT_DAY), online(server, t.id()))) return Optional.of(Notify.text("civ.dealings.asked_today", c.name()));
        if (all.isEmpty()) return Optional.of(Notify.text("civ.dealings.no_target", c.name()));
        return Optional.empty();
    }

    /** Who settles this for a city that isn't its civilization's capital: the ruler, and where, if the town has been there. */
    static Component askRuler(MinecraftServer server, RivalCity c, Town t) {
        Optional<RivalCity> seat = RivalCityData.get(server).get(Civilizations.seat(server, c.id())).filter(o -> Civilizations.knows(RivalCityData.get(server), o.id(), t));
        String name = Civilizations.label(server, c);
        return seat.isPresent() ? Notify.text("civ.dealings.ask_ruler", name, seat.get().name()) : Notify.text("civ.dealings.ask_ruler_unmet", name);
    }

    /** The leader or a steward asks the city to stand with the town against another. It pays the town's fund and goes to war. */
    public static Optional<ChiefTalk.Reply> askPact(ServerPlayer p, RivalCity c, Town t, UUID target) {
        var server = p.server;
        if (!open(server, c, t) || pact(server, c.id(), t.id()).isPresent()) return Optional.empty();
        Optional<Component> no = pactRefusal(p, c, t);
        if (no.isPresent()) { Notify.bar(p, no.get()); return Optional.empty(); }
        Optional<RivalCity> on = pactTargets(server, c, t).stream().filter(o -> o.id().equals(target)).findFirst();
        if (on.isEmpty()) return Optional.empty();
        long day = online(server, t.id());
        put(server, c.id(), t.id(), CityDealings.PACT_DAY, (int) day + 1);
        if (!CityDealings.agrees(t.id(), c.id(), day, pactChance(server, c, t, on.get()))) return Optional.of(ChiefTalk.Reply.NO_PACT);
        return Optional.of(joinPact(p, c, t, on.get(), pactPays(server)));
    }

    /** The city stands with the town against another from now on, and pays its fund so much, or nothing for a pact bargained for at the table. */
    static ChiefTalk.Reply joinPact(ServerPlayer p, RivalCity c, Town t, RivalCity on, int pays) {
        var server = p.server;
        long day = online(server, t.id());
        endPact(server, c.id(), t.id());
        RivalCities.putProgress(server, c.id(), t.id(), CityDealings.PACT, on.id().toString(), (int) day + 1);
        RivalCityData.get(server).put(standing(server, c.id(), t.id()).withTreaty(true).logged(day, 0, "a pact against " + on.name(), true));
        Money.earnFund(server, t.id(), pays, MoneyRules.PACT);
        declared(server, on, t);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 1, 1);
        if (pays > 0) news(p, t, Notify.Tone.NEWS, "civ.dealings.pact", Civilizations.label(server, c), Civilizations.label(server, on), Money.text(pays));
        else news(p, t, Notify.Tone.NEWS, "civ.dealings.pact_bargained", Civilizations.label(server, c), Civilizations.label(server, on));
        return ChiefTalk.Reply.PACT;
    }

    /** What a city pays a town for a pact on this server's difficulty. */
    public static int pactPays(net.minecraft.server.MinecraftServer server) {
        return dev.primordia.neoforge.civ.SellBack.difficulty(server).pays(CityDealings.pactPays());
    }

    /** The leader or the Envoy breaks the pact: the town pays, and the city remembers a broken deal. */
    public static Optional<ChiefTalk.Reply> breakPact(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        if (!open(server, c, t) || pact(server, c.id(), t.id()).isEmpty() || !Civilizations.isSeat(server, c.id())) return Optional.empty();
        if (!mayBreakWord(p, t)) return refuse(p, "civ.offices.word_rank", t.name());
        if (!Money.payForTown(p, t.id(), CityDealings.breakCost(), MoneyRules.PACT)) return refuse(p, "civ.dealings.no_money", Money.text(CityDealings.breakCost()));
        broke(server, c.id(), t.id());
        news(p, t, Notify.Tone.DANGER, "civ.dealings.broke_pact", c.name(), Money.text(CityDealings.breakCost()), -RivalCityRules.BROKE_TREATY);
        return Optional.of(ChiefTalk.Reply.BROKEN);
    }

    private static void broke(MinecraftServer server, UUID city, UUID town) {
        endPact(server, city, town);
        RivalCityData.get(server).put(standing(server, city, town).withTreaty(false));
        RivalCities.addRelation(server, city, town, RivalCityRules.BROKE_TREATY, "a broken deal");
    }

    /** The town attacked the city: a treaty with it is broken by that, and it is the ruler who made it that remembers. */
    static void attacked(MinecraftServer server, UUID city, UUID town) {
        TownSavedData.get(server).get(town).ifPresent(t -> Offers.fought(server, city, t));
        if (treaty(server, city, town)) broke(server, Civilizations.seat(server, city), town);
    }

    /** What is agreed with a ruler and holds for all its cities, besides the treaty: whom a pact is against, and tribute. */
    private static final List<String> RULERS = List.of(CityDealings.PACT_DAY, CityDealings.SPARED, CityDealings.REFUSED,
            CityDemands.ASKED, CityDemands.LEFT_BE, CityDemands.ENEMY, CityDemands.GRUDGE);

    /**
     * One ruler answers from now on for what towns agreed with these cities: each town keeps the best of it. A seat it moved from
     * keeps none, so that nothing old comes back if that city is ever free again.
     */
    static void inherit(MinecraftServer server, List<UUID> from, UUID to) {
        RivalCityData data = RivalCityData.get(server);
        for (Town t : TownSavedData.get(server).all()) {
            List<CityStanding> had = from.stream().map(id -> data.existing(id, t.id())).flatMap(Optional::stream).toList();
            if (had.isEmpty()) continue;
            CityStanding was = standing(server, to, t.id()), s = was;
            if (!s.holds()) s = s.withTreaty(s.treaty() || had.stream().anyMatch(CityStanding::treaty));
            for (String key : RULERS)
                for (CityStanding h : had) if (h.progress(CityDealings.ROUTE, key) > s.progress(CityDealings.ROUTE, key)) s = s.withProgress(CityDealings.ROUTE, key, h.progress(CityDealings.ROUTE, key));
            for (CityStanding h : had) {
                if (s.progress(CityDealings.ROUTE, CityDealings.DEMAND_LEFT) <= 0 && h.progress(CityDealings.ROUTE, CityDealings.DEMAND_LEFT) > 0)
                    s = s.withProgress(CityDealings.ROUTE, CityDealings.DEMAND, h.progress(CityDealings.ROUTE, CityDealings.DEMAND)).withProgress(CityDealings.ROUTE, CityDealings.DEMAND_LEFT, h.progress(CityDealings.ROUTE, CityDealings.DEMAND_LEFT));
                if (s.progress().getOrDefault(CityDealings.PACT, Map.of()).values().stream().noneMatch(v -> v > 0))
                    for (Map.Entry<String, Integer> e : h.progress().getOrDefault(CityDealings.PACT, Map.of()).entrySet())
                        if (e.getValue() > 0 && Civilizations.standIn(server, UUID.fromString(e.getKey())).filter(o -> !o.equals(to)).isPresent()) s = s.withProgress(CityDealings.PACT, e.getKey(), e.getValue());
            }
            if (!s.equals(was)) data.put(s);
            for (CityStanding h : had) {
                if (h.city().equals(to)) continue;
                lapse(data, h);
            }
        }
    }

    /** Nobody keeps what towns had agreed with this city any more: it answers to another ruler, or its civilization has fallen. */
    static void lapse(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        for (CityStanding s : List.copyOf(data.standingsOf(city))) lapse(data, s);
    }

    private static void lapse(RivalCityData data, CityStanding h) {
        CityStanding clear = h.withTreaty(false);
        for (String key : RULERS) if (clear.progress(CityDealings.ROUTE, key) != 0) clear = clear.withProgress(CityDealings.ROUTE, key, 0);
        for (String key : List.of(CityDealings.DEMAND, CityDealings.DEMAND_LEFT))
            if (clear.progress(CityDealings.ROUTE, key) != 0) clear = clear.withProgress(CityDealings.ROUTE, key, 0);
        for (String k : h.progress().getOrDefault(CityDealings.PACT, Map.of()).keySet()) clear = clear.withProgress(CityDealings.PACT, k, 0);
        if (!clear.equals(h)) data.put(clear);
    }

    // ---- a paid raid --------------------------------------------------------------------------------------------

    /** Whether the town has already paid the city for a raid at the next dawn. */
    static boolean hired(MinecraftServer server, UUID city, UUID town) {
        return standing(server, city, town).progress().getOrDefault(CityDealings.HIRED, Map.of()).values().stream().anyMatch(v -> v > 0);
    }

    static Optional<Component> hireRefusal(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        int price = CityDealings.tribute(c.level());
        if (!may(p, t)) return Optional.of(Notify.text("civ.dealings.rank", t.name()));
        if (!RivalActs.free(server, c.id())) return Optional.of(Notify.text("civ.dealings.not_its_own", c.name()));
        if (!CityDealings.canHire(RivalCities.relation(server, c, t))) return Optional.of(Notify.text("civ.dealings.not_liked", c.name()));
        if (hired(server, c.id(), t.id())) return Optional.of(Notify.text("civ.dealings.hired_already", c.name()));
        if (targets(server, c, t, true).isEmpty()) return Optional.of(Notify.text("civ.dealings.no_weaker", c.name()));
        if (Money.payer(p, t.id(), price).isEmpty()) return Optional.of(Notify.text("civ.dealings.no_money", Money.text(price)));
        return Optional.empty();
    }

    /** The leader or a steward pays the city to raid another at the next dawn. */
    public static Optional<ChiefTalk.Reply> hire(ServerPlayer p, RivalCity c, Town t, UUID target) {
        var server = p.server;
        if (!open(server, c, t)) return Optional.empty();
        Optional<Component> no = hireRefusal(p, c, t);
        if (no.isPresent()) { Notify.bar(p, no.get()); return Optional.empty(); }
        Optional<RivalCity> on = targets(server, c, t, true).stream().filter(o -> o.id().equals(target)).findFirst();
        int price = CityDealings.tribute(c.level());
        if (on.isEmpty() || !Money.payForTown(p, t.id(), price, MoneyRules.HIRED_RAID)) return Optional.empty();
        RivalCities.putProgress(server, c.id(), t.id(), CityDealings.HIRED, target.toString(), price);
        declared(server, on.get(), t);
        news(p, t, Notify.Tone.NEWS, "civ.dealings.hired", c.name(), Money.text(price), on.get().name());
        return Optional.of(ChiefTalk.Reply.HIRED);
    }

    /** At dawn, the raids that were paid for. One that can't be made now gives the money back to the town's fund. */
    static void hiredRaids(MinecraftServer server) {
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity c : data.all())
            for (CityStanding s : data.standingsOf(c.id()))
                s.progress().getOrDefault(CityDealings.HIRED, Map.of()).forEach((target, paid) -> {
                    if (paid <= 0) return;
                    RivalCities.putProgress(server, c.id(), s.town(), CityDealings.HIRED, target, 0);
                    Optional<Town> t = TownSavedData.get(server).get(s.town());
                    if (t.isEmpty()) return;
                    Optional<RivalCity> on = data.get(UUID.fromString(target));
                    if (enabled() && on.isPresent() && canGo(server, c, on.get()) && !Demands.leftBe(server, on.get().id(), s.town())) {
                        RivalActs.raidCity(server, data.get(c.id()).orElse(c), on.get());
                        return;
                    }
                    Money.earnFund(server, s.town(), paid, MoneyRules.HIRED_RAID);
                    Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NEWS, "civ.dealings.hire_off", c.name(), Money.text(paid));
                });
    }

    public static void forTestsHiredRaids(MinecraftServer server) {
        hiredRaids(server);
    }

    /** Whether a city can raid another today: neither is besieged or taken. */
    private static boolean canGo(MinecraftServer server, RivalCity c, RivalCity on) {
        return c.placed() && RivalActs.free(server, c.id()) && fairGame(server, on) && Sieges.on(server, c.id()).isEmpty() && Sieges.on(server, on.id()).isEmpty();
    }

    /** A city at war through a pact raids the city it is at war with, if that one is the weaker. Returns whether it did. */
    static boolean war(MinecraftServer server, RivalCity c, boolean byRoad) {
        if (!enabled()) return false;
        RivalCityData data = RivalCityData.get(server);
        for (RivalCity o : data.all()) {
            if (o.id().equals(c.id()) || !(sworn(server, c, o) || sworn(server, o, c))) continue;
            if (!canGo(server, c, o) || !CityDealings.canRaid(c.strength(), o.strength(), RivalActs.distance(c, o))) continue;
            RivalActs.raidCity(server, c, o, byRoad);
            return true;
        }
        return false;
    }

    /** Whether a pact has set two cities, or the civilizations they are in, against each other. */
    static boolean atWar(MinecraftServer server, RivalCity a, RivalCity b) {
        return enabled() && (sworn(server, a, b) || sworn(server, b, a));
    }

    /** Whether a pact has set a city against any other. */
    static boolean atWar(MinecraftServer server, RivalCity c) {
        if (!enabled()) return false;
        for (RivalCity o : RivalCityData.get(server).all()) if (!o.id().equals(c.id()) && atWar(server, c, o)) return true;
        return false;
    }

    /** Whether a town's pact sets {@code a} against {@code b}. */
    private static boolean sworn(MinecraftServer server, RivalCity a, RivalCity b) {
        UUID other = Civilizations.seat(server, b.id());
        for (CityStanding s : RivalCityData.get(server).standingsOf(Civilizations.seat(server, a.id())))
            for (Map.Entry<String, Integer> e : s.progress().getOrDefault(CityDealings.PACT, Map.of()).entrySet())
                if (e.getValue() > 0 && Civilizations.standIn(server, UUID.fromString(e.getKey())).filter(other::equals).isPresent()) return true;
        return false;
    }

    // ---- tribute demanded of the town ---------------------------------------------------------------------------

    /** The city whose demand the town hasn't answered, if there is one. A town hears one at a time. */
    public static Optional<RivalCity> demand(MinecraftServer server, UUID town) {
        if (!enabled()) return Optional.empty();
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(town)) if (get(server, id, town, CityDealings.DEMAND_LEFT) > 0) return data.get(id);
        return Optional.empty();
    }

    static int demanded(MinecraftServer server, UUID city, UUID town) {
        return get(server, city, town, CityDealings.DEMAND_LEFT) > 0 ? get(server, city, town, CityDealings.DEMAND) : 0;
    }

    private static boolean someoneMayAnswer(MinecraftServer server, Town t) {
        return RivalCities.members(server, t).stream().anyMatch(id -> server.getPlayerList().getPlayer(id) != null && Roles.may(server, t, id, TownRoles.Act.DEAL));
    }

    /** A town's dawn: an open demand loses a day, or a hostile city makes one. Only while someone who may answer is on. */
    static void dawn(MinecraftServer server, Town t) {
        if (enabled()) dawn(server, t, TownRaids.enabled(server));
    }

    /** @param threats whether cities may threaten at all: not on Peaceful, nor with raids off */
    public static void dawn(MinecraftServer server, Town t, boolean threats) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id()))
            if (get(server, id, t.id(), CityDealings.REFUSED) > 0 && data.get(id).map(c -> RivalCities.relation(server, c, t) > RivalCityRules.HOSTILE).orElse(true))
                put(server, id, t.id(), CityDealings.REFUSED, 0); // they made up: if it turns hostile again, it may ask again
        if (!someoneMayAnswer(server, t)) return;
        Optional<RivalCity> open = demand(server, t.id());
        if (open.isPresent()) {
            RivalCity c = open.get();
            int left = get(server, c.id(), t.id(), CityDealings.DEMAND_LEFT) - 1;
            if (!threats || !RivalActs.free(server, c.id()) || RivalCities.relation(server, c, t) > RivalCityRules.HOSTILE) {
                put(server, c.id(), t.id(), CityDealings.DEMAND_LEFT, 0);
                Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.dealings.demand_dropped", c.name());
            } else if (left <= 0) {
                refused(server, c, t);
                Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.DANGER, "civ.dealings.demand_lapsed", c.name(), -CityDealings.refusal());
            } else {
                put(server, c.id(), t.id(), CityDealings.DEMAND_LEFT, left);
                tellDemand(server, c, t, left);
            }
            return;
        }
        // One thing at a time: a town hears no demand while an offer waits, and no offer on the day of a demand.
        if (Offers.waiting(server, t)) return;
        if (!threats || !demandTribute(server, t)) Offers.ask(server, t);
    }

    /** The most hostile of the stronger cities demands tribute; for a civilization its capital does, once and at its own price. Returns whether one did. */
    private static boolean demandTribute(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        RivalCity by = null;
        int worst = 0, ours = RivalActs.townStrength(server, t);
        for (UUID id : data.atlas(t.id())) {
            Optional<RivalCity> c = data.get(id);
            if (c.isEmpty() || !c.get().placed() || !Civilizations.isSeat(server, id) || !fairGame(server, c.get()) || !RivalActs.free(server, id) || !standing(server, id, t.id()).met()
                    || Sieges.on(server, id).isPresent()) continue;
            int relation = RivalCities.relation(server, c.get(), t);
            if (relation >= worst || !CityDealings.demands(relation, c.get().strength(), ours, get(server, id, t.id(), CityDealings.REFUSED) > 0, truce(server, id, t.id()))) continue;
            by = c.get();
            worst = relation;
        }
        if (by == null) return false;
        put(server, by.id(), t.id(), CityDealings.DEMAND, CityDealings.tribute(by.level()));
        put(server, by.id(), t.id(), CityDealings.DEMAND_LEFT, CityDealings.demandDays());
        tellDemand(server, by, t, CityDealings.demandDays());
        return true;
    }

    /** Everyone on hears of the demand; those who may answer it get the two buttons. */
    private static void tellDemand(MinecraftServer server, RivalCity c, Town t, int left) {
        int sum = demanded(server, c.id(), t.id());
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p == null) continue;
            Notify.news(p, Notify.Tone.DANGER, "civ.dealings.demand", c.name(), Money.text(sum), t.name(), left);
            if (may(p, t)) p.sendSystemMessage(button("civ.dealings.pay", "/town tribute pay", Notify.text("civ.dealings.pay_hover", Money.text(sum), c.name(), spareDays()))
                    .append(" ").append(button("civ.dealings.refuse", "/town tribute refuse", Notify.text("civ.dealings.refuse_hover", c.name(), -CityDealings.refusal()))));
        }
    }

    static int spareDays() {
        return CityDealings.sparedUntil(0) - 1;
    }

    static MutableComponent button(String key, String command, Component hover) {
        return Notify.text(key).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
    }

    private static int answer(CommandContext<CommandSourceStack> ctx, boolean pay) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        Optional<RivalCity> c = t.flatMap(x -> demand(p.server, x.id()));
        if (c.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.dealings.no_demand"); return 0; }
        return (pay ? payTribute(p, c.get(), t.get()) : refuseTribute(p, c.get(), t.get())).isPresent() ? 1 : 0;
    }

    /** The leader or a steward pays what the city demands, and it leaves the town be for a few days. */
    public static Optional<ChiefTalk.Reply> payTribute(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        int sum = demanded(server, c.id(), t.id());
        if (!enabled() || sum <= 0) return Optional.empty();
        if (!may(p, t)) return notAllowed(p, t);
        if (!Money.payForTown(p, t.id(), sum, MoneyRules.TRIBUTE)) return refuse(p, "civ.dealings.no_money", Money.text(sum));
        tributePaid(p, c, t, sum);
        return Optional.of(ChiefTalk.Reply.PAID);
    }

    /** What the city demanded has reached it, worth so much. It leaves the town be for a few days. */
    static void tributePaid(ServerPlayer p, RivalCity c, Town t, int sum) {
        var server = p.server;
        put(server, c.id(), t.id(), CityDealings.DEMAND_LEFT, 0);
        put(server, c.id(), t.id(), CityDealings.SPARED, CityDealings.sparedUntil(online(server, t.id())));
        news(p, t, Notify.Tone.NEWS, "civ.dealings.paid", c.name(), Money.text(sum), spareDays());
    }

    public static Optional<ChiefTalk.Reply> refuseTribute(ServerPlayer p, RivalCity c, Town t) {
        var server = p.server;
        if (!enabled() || demanded(server, c.id(), t.id()) <= 0) return Optional.empty();
        if (!may(p, t)) return notAllowed(p, t);
        refused(server, c, t);
        news(p, t, Notify.Tone.DANGER, "civ.dealings.refused", c.name(), -CityDealings.refusal());
        return Optional.of(ChiefTalk.Reply.REFUSED);
    }

    private static void refused(MinecraftServer server, RivalCity c, Town t) {
        put(server, c.id(), t.id(), CityDealings.DEMAND_LEFT, 0);
        put(server, c.id(), t.id(), CityDealings.REFUSED, 1);
        RivalCities.addRelation(server, c.id(), t.id(), CityDealings.refusal(), "tribute refused");
    }

    // ---- trade stopped by choice --------------------------------------------------------------------------------

    /** The leader or a steward stops the town's trade with the city, or starts it again. */
    public static Optional<ChiefTalk.Reply> trade(ServerPlayer p, RivalCity c, Town t, boolean stop) {
        var server = p.server;
        if (!open(server, c, t) || !TradeRoutes.isOpen(server, c.id(), t.id()) || paused(server, c.id(), t.id()) == stop) return Optional.empty();
        if (!may(p, t)) return notAllowed(p, t);
        if (!stop && Offers.promised(server, c, t).isPresent() && !mayBreakWord(p, t)) return refuse(p, "civ.offices.word_rank", t.name());
        put(server, c.id(), t.id(), CityDealings.PAUSED, stop ? (int) online(server, t.id()) + 1 : 0);
        news(p, t, Notify.Tone.NEWS, stop ? "civ.dealings.stopped" : "civ.dealings.resumed", c.name());
        if (!stop) Offers.resumed(server, c, t);
        return Optional.of(stop ? ChiefTalk.Reply.STOPPED : ChiefTalk.Reply.RESUMED);
    }

    // ---- surrender ----------------------------------------------------------------------------------------------

    /** Whether another town stands by the city under a treaty: such a city doesn't surrender. */
    public static boolean hasAlly(MinecraftServer server, UUID city, UUID town) {
        if (!enabled()) return false;
        for (CityStanding s : RivalCityData.get(server).standingsOf(Civilizations.seat(server, city))) if (!s.town().equals(town) && s.treaty()) return true;
        return false;
    }

    /** A city has surrendered to the town: it is marked with the route the town has used most. */
    static void surrendered(MinecraftServer server, UUID city, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<HeldKind> held = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) data.existing(id, t.id()).flatMap(CityStanding::held).ifPresent(h -> held.add(h.kind()));
        Optional<Bar> by = CityDealings.mostUsed(held);
        put(server, city, t.id(), CityDealings.BANNER, by.map(b -> b.ordinal() + 1).orElse(0));
        data.put(standing(server, city, t.id()).logged(online(server, t.id()), 0, "it surrendered", false));
    }

    /** The mark on a held city's banner on the Spire. */
    public static SpireRules.Mark mark(CityStanding s) {
        return s.held().map(h -> SpireRules.mark(h.kind(), CityDealings.banner(s))).orElse(SpireRules.Mark.PLAIN);
    }

    // ---- what the Atlas and the chief say of it -----------------------------------------------------------------

    /** What stands between the town and the city, a line each. */
    static List<String> lines(MinecraftServer server, RivalCity c, Town t) {
        List<String> out = new ArrayList<>();
        if (!open(server, c, t)) return out;
        Civilizations.line(server, c, t).ifPresent(l -> out.add(l + "."));
        int sum = demanded(server, c.id(), t.id());
        if (sum > 0) out.add(c.name() + " demands " + Money.text(sum).getString() + " of " + t.name() + ". Days left to answer: " + get(server, c.id(), t.id(), CityDealings.DEMAND_LEFT) + ".");
        pact(server, c.id(), t.id()).ifPresentOrElse(o -> out.add("It stands with " + t.name() + " against " + Civilizations.label(server, o) + "."),
                () -> { if (treaty(server, c.id(), t.id())) out.add("A treaty stands between " + c.name() + " and " + t.name() + "."); });
        Offers.line(server, c, t).ifPresent(out::add);
        out.addAll(Demands.lines(server, c, t));
        if (hired(server, c.id(), t.id())) out.add("It raids for " + t.name() + " at dawn.");
        if (paused(server, c.id(), t.id())) out.add("You have stopped your trade with it.");
        if (CityDealings.spared(get(server, Civilizations.seat(server, c.id()), t.id(), CityDealings.SPARED), online(server, t.id()))) out.add("You paid it to leave " + t.name() + " be.");
        return out;
    }
}

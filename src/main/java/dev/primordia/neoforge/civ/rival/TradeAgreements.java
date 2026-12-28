package dev.primordia.neoforge.civ.rival;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.ChiefTalk;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TownName;
import dev.primordia.core.civ.rival.TradePacts;
import dev.primordia.core.civ.rival.TradePacts.Land;
import dev.primordia.core.civ.rival.TradePacts.Pact;
import dev.primordia.core.civ.rival.WorkshopRules;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.DoubleSupplier;

/**
 * Trade agreements between lands (docs/trade-agreements.md, rules in {@link TradePacts}), kept in {@code primordia_trade_agreements}. Rival
 * lands make them at dawn, a town by its rulers' governors or by an answer to an {@link Offers offer}. Partners' caravans come
 * more gladly and pay the owner of each city they visit.
 */
public final class TradeAgreements {
    private TradeAgreements() {}

    public static final class Data extends WorldStore<TradePacts.State> {
        public static final String NAME = "primordia_trade_agreements";
        private static final Codec<Pact> PACT = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("A").forGetter(Pact::a),
                WorldCodecs.UUID.fieldOf("B").forGetter(Pact::b),
                Codec.LONG.fieldOf("Until").forGetter(Pact::until)
        ).apply(i, Pact::new));
        private static final Codec<TradePacts.Grudge> GRUDGE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("By").forGetter(TradePacts.Grudge::by),
                WorldCodecs.UUID.fieldOf("On").forGetter(TradePacts.Grudge::on),
                Codec.LONG.fieldOf("Until").forGetter(TradePacts.Grudge::until)
        ).apply(i, TradePacts.Grudge::new));
        static final Codec<TradePacts.State> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(PACT, () -> SaveBackups.unreadable(NAME)), "Agreements", List.<Pact>of()).forGetter(TradePacts.State::pacts),
                WorldCodecs.field(WorldCodecs.list(GRUDGE, () -> SaveBackups.unreadable(NAME)), "Grudges", List.<TradePacts.Grudge>of()).forGetter(TradePacts.State::grudges)
        ).apply(i, TradePacts.State::new));
        public static final Kind<TradePacts.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.TRADE_AGREEMENTS, CODEC, () -> TradePacts.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(TradePacts.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static boolean enabled() {
        return Roamers.enabled() && Dealings.enabled();
    }

    public static TradePacts.State state(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** The land a city belongs to: the town that holds it, or its rival side. */
    public static UUID land(MinecraftServer server, UUID city) {
        return RivalCities.holder(server, city).orElseGet(() -> RealmWars.side(server, city));
    }

    public static Optional<Pact> between(MinecraftServer server, UUID land, UUID other) {
        return enabled() ? state(server).between(land, other).filter(p -> WorldClock.day(server) < p.until()) : Optional.empty();
    }

    /** Whether the lands of two cities have one. */
    static boolean partners(MinecraftServer server, UUID city, UUID other) {
        return between(server, land(server, city), land(server, other)).isPresent();
    }

    /** What the gain of a war on them counts for a rival side. */
    public static double warGain(MinecraftServer server, UUID side, UUID on) {
        return between(server, side, on).isPresent() ? TradePacts.WAR_GAIN : 1;
    }

    /** What a rival side holds against another that broke one, 0 or under. */
    public static int grudge(MinecraftServer server, UUID by, UUID on) {
        return state(server).grudge(by, on, WorldClock.day(server));
    }

    static String name(MinecraftServer server, UUID land) {
        return TownSavedData.get(server).get(land).map(Town::name).orElseGet(() -> RealmWars.name(server, land));
    }

    /** The lands a rival city's side, or a town, has one with, by name. */
    static List<String> names(MinecraftServer server, UUID land) {
        return with(server, land).stream().map(o -> name(server, o)).toList();
    }

    /** The lands a rival city's side, or a town, has one with. */
    static List<UUID> with(MinecraftServer server, UUID land) {
        return enabled() ? state(server).of(land).stream().filter(p -> WorldClock.day(server) < p.until()).map(p -> p.other(land)).toList() : List.of();
    }

    // ---- the lands --------------------------------------------------------------------------------------------------

    private record Place(UUID land, String dim, int x, int z, double wealth, double safety) {}

    /** The lands of a dawn, with where their cities and towns are. */
    private record Lands(List<Land> lands, Map<UUID, List<Place>> places, int reach) {
        Optional<Land> land(UUID id) {
            return lands.stream().filter(l -> l.id().equals(id)).findFirst();
        }

        /** Of all foreign places within reach of a land's own, the share that is another's: the neighbours a war is weighed with too. */
        double border(UUID us, UUID them) {
            int all = 0, theirs = 0;
            for (Map.Entry<UUID, List<Place>> e : places.entrySet()) {
                if (e.getKey().equals(us)) continue;
                for (Place o : e.getValue()) {
                    if (places.getOrDefault(us, List.of()).stream().noneMatch(c -> c.dim().equals(o.dim()) && Math.hypot(c.x() - o.x(), c.z() - o.z()) <= reach)) continue;
                    all++;
                    if (e.getKey().equals(them)) theirs++;
                }
            }
            return all == 0 ? 0 : theirs / (double) all;
        }
    }

    private static Place place(MinecraftServer server, UUID land, RivalCity c) {
        return new Place(land, c.dim(), c.x(), c.z(), WorkshopRules.prosperity(c.level()), dev.primordia.core.civ.rival.CitySafety.asTown(Safety.of(server, c)));
    }

    /** Every land: rival sides whose capital isn't a Hermit's, which keeps out of all dealings, and towns with the cities they hold. */
    private static Lands lands(MinecraftServer server) {
        Map<UUID, List<Place>> at = new LinkedHashMap<>();
        RivalCityData data = RivalCityData.get(server);
        RealmWars.sides(server).forEach((side, cities) -> cities.stream().filter(c -> !FreeCities.is(server, c.id()) && !data.isCharter(c.id()))
                .forEach(c -> at.computeIfAbsent(side, k -> new ArrayList<>()).add(place(server, side, c))));
        at.keySet().removeIf(side -> seat(server, side).map(c -> c.trait() == RivalTrait.HERMIT).orElse(true));
        Set<UUID> towns = new HashSet<>();
        for (Town t : TownSavedData.get(server).all()) {
            towns.add(t.id());
            List<Place> own = at.computeIfAbsent(t.id(), k -> new ArrayList<>());
            own.add(new Place(t.id(), t.hall().dim(), t.hall().x(), t.hall().z(), WorkshopRules.prosperity(t.level()), TownSheets.security(server, t)));
            for (UUID id : data.atlas(t.id()))
                data.get(id).filter(c -> c.placed() && !c.castle() && RivalCities.holder(server, id).filter(t.id()::equals).isPresent()).ifPresent(c -> own.add(place(server, t.id(), c)));
        }
        List<Land> out = new ArrayList<>();
        at.forEach((id, l) -> out.add(new Land(id, l.size(), l.stream().mapToDouble(Place::wealth).average().orElse(0), l.stream().mapToDouble(Place::safety).average().orElse(0), towns.contains(id))));
        return new Lands(out, at, RivalCityData.get(server).rings().wide(RoamRules.REACH));
    }

    /** The city that speaks for a rival side. */
    private static Optional<RivalCity> seat(MinecraftServer server, UUID side) {
        RivalCityData data = RivalCityData.get(server);
        return Civilizations.all(server).stream().filter(c -> c.id().equals(side)).findFirst().flatMap(c -> data.get(c.capital())).or(() -> data.get(side));
    }

    /** What a rival side thinks of another land, -100 to 100. */
    private static double relation(MinecraftServer server, UUID us, UUID them) {
        Optional<RivalCity> ours = seat(server, us);
        if (ours.isEmpty()) return 0;
        Optional<Town> town = TownSavedData.get(server).get(them);
        if (town.isPresent()) return RivalCities.trueRelation(server, ours.get(), town.get());
        return seat(server, them).map(c -> Math.max(-100, RivalMinds.opinion(server, ours.get(), c) + grudge(server, them, us))).orElse(0);
    }

    /** Whether two lands are at peace, and for a town whether it has met the other's ruler and somebody is on to answer. */
    private static boolean may(MinecraftServer server, UUID side, UUID with) {
        Optional<RivalCity> ruler = seat(server, side);
        if (ruler.isEmpty()) return false;
        Optional<Town> town = TownSavedData.get(server).get(with);
        if (town.isPresent()) return peace(server, ruler.get(), town.get()) && answers(server, town.get());
        return seat(server, with).filter(c -> !RealmWars.atWar(server, ruler.get().id(), c.id()) && !Dealings.atWar(server, ruler.get(), c)).isPresent();
    }

    /** Whether a ruler and a town deal and aren't at war. */
    static boolean peace(MinecraftServer server, RivalCity ruler, Town t) {
        return Dealings.open(server, ruler, t) && Dealings.standing(server, ruler.id(), t.id()).met() && !Dealings.paused(server, ruler.id(), t.id())
                && RivalCityData.get(server).all().stream().filter(c -> Civilizations.together(server, c.id(), ruler.id()))
                .noneMatch(c -> Sieges.on(server, c.id()).filter(s -> s.town.equals(t.id())).isPresent());
    }

    private static boolean answers(MinecraftServer server, Town t) {
        return RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer).anyMatch(p -> p != null && Dealings.may(p, t));
    }

    // ---- the dawn ---------------------------------------------------------------------------------------------------

    /** A dawn: what is over ends, and rival rulers may propose. Runs before the wars of the day. */
    static void newDay(MinecraftServer server) {
        if (enabled() && !SharedTestWorld.is(server)) dawn(server, lands(server), WorldClock.day(server), server.overworld().getRandom()::nextDouble);
    }

    private static void dawn(MinecraftServer server, Lands map, long day, DoubleSupplier luck) {
        TradePacts.State was = state(server);
        if (!SharedTestWorld.is(server)) was = was.only(new HashSet<>(map.lands().stream().map(Land::id).toList()));
        TradePacts.Dawn d = TradePacts.dawn(was, map.lands(), map::border, (a, b) -> relation(server, a, b), (a, b) -> may(server, a, b), day, luck);
        Data.get(server).update(s -> d.state().equals(s) ? s : d.state());
        for (TradePacts.Event e : d.events()) {
            if (e.kind() == TradePacts.Event.Kind.OFFERED) TownSavedData.get(server).get(e.with()).ifPresent(t -> seat(server, e.by()).ifPresent(c -> Offers.trade(server, c, t)));
            else told(server, e.by(), e.with(), e.kind() == TradePacts.Event.Kind.MADE ? "civ.trade_pact.made" : "civ.trade_pact.over", ChatFormatting.GRAY);
        }
    }

    /** Both lands hear of it, and the towns that know a city of either. */
    private static void told(MinecraftServer server, UUID a, UUID b, String key, ChatFormatting colour) {
        Map<UUID, Town> heard = new HashMap<>();
        for (UUID land : List.of(a, b)) {
            TownSavedData.get(server).get(land).ifPresent(t -> heard.put(t.id(), t));
            for (RivalCity c : RealmWars.sides(server).getOrDefault(land, List.of())) for (Town t : RivalActs.townsKnowing(server, c.id())) heard.put(t.id(), t);
        }
        Component line = Notify.text(key, name(server, a), name(server, b)).withStyle(colour);
        for (Town t : heard.values()) RivalActs.tell(server, t, line);
    }

    // ---- war --------------------------------------------------------------------------------------------------------

    /** One rival side went to war with another: what they agreed is over. */
    public static void war(MinecraftServer server, UUID by, UUID on) {
        if (state(server).between(by, on).isEmpty()) return;
        Data.get(server).update(s -> s.war(by, on, WorldClock.day(server), true));
        told(server, by, on, "civ.trade_pact.broken", ChatFormatting.RED);
    }

    /** A town attacked a city, or set somebody against it: its ruler holds it against the town that they had agreed otherwise. */
    static void attacked(MinecraftServer server, UUID city, UUID town) {
        UUID side = land(server, city);
        if (state(server).between(town, side).isEmpty()) return;
        Data.get(server).update(s -> s.war(town, side, WorldClock.day(server), false));
        seat(server, side).ifPresent(c -> RivalCities.addRelation(server, c.id(), town, TradePacts.BROKEN, "a broken trade agreement"));
        TownNames.did(server, town, TownName.Deed.BROKE_AGREEMENT);
        told(server, town, side, "civ.trade_pact.broken", ChatFormatting.RED);
    }

    // ---- caravans ---------------------------------------------------------------------------------------------------

    /** A caravan has come to a city. If its land is a partner's, the owner of the city gets their due. Nothing for a town with nobody on. */
    static void visited(MinecraftServer server, Roamer r, RivalCity c) {
        UUID from = Caravans.trade(server, r.id()).owner().flatMap(o -> RivalCities.townOf(server, o.player()).map(Town::id)).orElseGet(() -> land(server, r.city())), to = land(server, c.id());
        if (between(server, from, to).isEmpty()) return;
        int due = CivTuning.money(TradePacts.VISIT);
        Optional<Town> town = TownSavedData.get(server).get(to);
        if (town.isEmpty()) Markets.pay(server, c, due);
        else if (RivalMinds.on(server, town.get())) Money.earnFund(server, to, due, MoneyRules.AGREEMENT);
    }

    // ---- a town's ---------------------------------------------------------------------------------------------------

    /** Why a ruler makes none with this town now, or empty. */
    static Optional<Component> refusal(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (!Dealings.may(p, t)) return Optional.of(Notify.text("civ.dealings.rank", t.name()));
        if (!RivalActs.free(server, c.id())) return Optional.of(Notify.text("civ.dealings.not_its_own", c.name()));
        if (!Civilizations.isSeat(server, c.id())) return Optional.of(Dealings.askRuler(server, c, t));
        return no(server, c, t);
    }

    private static Optional<Component> no(MinecraftServer server, RivalCity c, Town t) {
        UUID side = RealmWars.side(server, c.id());
        String who = Civilizations.label(server, c);
        if (c.trait() == RivalTrait.HERMIT) return Optional.of(Notify.text("civ.trade_pact.no.hermit", who));
        if (!peace(server, c, t)) return Optional.of(Notify.text("civ.trade_pact.no.war", who));
        TradePacts.State s = state(server);
        if (s.of(t.id()).size() >= TradePacts.MOST) return Optional.of(Notify.text("civ.trade_pact.no.most", t.name(), TradePacts.MOST));
        if (s.of(side).size() >= TradePacts.MOST) return Optional.of(Notify.text("civ.trade_pact.no.most", who, TradePacts.MOST));
        Lands map = lands(server);
        Optional<Land> us = map.land(side), them = map.land(t.id());
        double border = map.border(side, t.id());
        if (us.isEmpty() || them.isEmpty() || !TradePacts.allowed(s, us.get(), them.get(), border)) return Optional.of(Notify.text("civ.trade_pact.no.far", who, t.name()));
        double score = TradePacts.score(us.get(), them.get(), border, relation(server, side, t.id()));
        if (TradePacts.agrees(score)) return Optional.empty();
        // What it lacks most, so that a player knows what to do about it.
        String why = 45 - 45 * Math.abs(us.get().wealth() - them.get().wealth()) / 2_500 < 25 ? us.get().wealth() > them.get().wealth() ? "poor" : "rich" : "cold";
        return Optional.of(Notify.text("civ.trade_pact.no." + why, who, t.name(), (int) Math.floor(score), (int) TradePacts.ENOUGH));
    }

    /** Whether a ruler would still have one with the town, for an offer that waits. */
    static boolean stands(MinecraftServer server, RivalCity c, Town t) {
        return enabled() && RivalActs.free(server, c.id()) && Civilizations.isSeat(server, c.id()) && between(server, RealmWars.side(server, c.id()), t.id()).isEmpty() && no(server, c, t).isEmpty();
    }

    /** The town and a ruler agree. {@code asked}: the town proposed it. */
    static Optional<ChiefTalk.Reply> make(ServerPlayer p, RivalCity c, Town t, boolean asked) {
        MinecraftServer server = p.server;
        if (!enabled() || between(server, RealmWars.side(server, c.id()), t.id()).isPresent()) return Optional.empty();
        Optional<Component> no = refusal(p, c, t);
        if (no.isPresent()) {
            Notify.bar(p, no.get());
            return Optional.empty();
        }
        Data.get(server).update(s -> s.with(t.id(), RealmWars.side(server, c.id()), WorldClock.day(server)));
        Dealings.news(p, t, Notify.Tone.NEWS, asked ? "civ.trade_pact.asked" : "civ.trade_pact.accepted", Civilizations.label(server, c), TradePacts.LASTS);
        return Optional.of(ChiefTalk.Reply.TRADES);
    }

    /** What one does, in a line. */
    static String gain() {
        return "For " + TradePacts.LASTS + " days caravans go twice as gladly to each other's cities, and whoever owns the city gets " + Money.text(CivTuning.money(TradePacts.VISIT)).getString() + " for each visit.";
    }

    /** What a governor and the Atlas say of it. */
    static Optional<String> line(MinecraftServer server, RivalCity c, Town t) {
        return between(server, land(server, c.id()), t.id()).map(p -> "A trade agreement stands between " + Civilizations.label(server, c) + " and " + t.name() + ". Days left: " + (p.until() - WorldClock.day(server)) + ".");
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** A dawn for the lands of these cities and this town only, with the luck a test gives. */
    public static void forTestsDawn(MinecraftServer server, Set<UUID> cities, UUID town, DoubleSupplier luck) {
        Lands all = lands(server);
        Set<UUID> in = new HashSet<>();
        cities.forEach(c -> in.add(land(server, c)));
        if (town != null) in.add(town);
        Map<UUID, List<Place>> places = new LinkedHashMap<>(all.places());
        places.keySet().retainAll(in);
        dawn(server, new Lands(all.lands().stream().filter(l -> in.contains(l.id())).toList(), places, all.reach()), Math.max(TradePacts.QUIET, WorldClock.day(server)), luck);
    }

    /** Two lands agree now. */
    public static void forTestsMake(MinecraftServer server, UUID a, UUID b) {
        Data.get(server).update(s -> s.with(a, b, WorldClock.day(server)));
    }

    public static boolean forTestsBetween(MinecraftServer server, UUID a, UUID b) {
        return between(server, a, b).isPresent();
    }

    public static Optional<String> forTestsRefusal(ServerPlayer p, RivalCity c, Town t) {
        return refusal(p, c, t).map(Component::getString);
    }

    public static Optional<ChiefTalk.Reply> forTestsAsk(ServerPlayer p, RivalCity c, Town t) {
        return make(p, c, t, true);
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> lands) {
        Data.get(server).update(s -> new TradePacts.State(s.pacts().stream().filter(p -> !lands.contains(p.a()) && !lands.contains(p.b())).toList(),
                s.grudges().stream().filter(g -> !lands.contains(g.by()) && !lands.contains(g.on())).toList()));
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        TradePacts.State s = state(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}

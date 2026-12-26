package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.PactRules;
import dev.primordia.core.civ.war.PlayerSiegeRules;
import dev.primordia.core.faction.Stance;
import dev.primordia.neoforge.civ.Diplomacy;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Contest;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notices;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Allied towns at war together (rules in {@link PactRules}): war pacts, calls to arms, the split of a joint siege's
 * spoils, gifts of cities, and the day's notice for leaving an alliance. All of it is on the Town Hall's Towns screen.
 *
 * <p>A pact is for one city: rival cities stand alone for now, and a pact against a whole civilization is one of these
 * for each of its cities. It only ever covers a city no town holds. Once the city is won the pact stands as the share of
 * its tribute, for as long as the two towns stay allied and the named holder keeps the city.
 */
public final class WarPacts {
    private WarPacts() {}

    static void register() {
        WorldClock.every(100, WarPacts::notices);
    }

    // ---- saved ---------------------------------------------------------------------------------------------------

    /** Two towns' terms for a city: who offered, who holds it, and the other one's percent of the spoils. */
    public record Pact(UUID by, UUID to, UUID city, UUID holder, int share, boolean won) {
        static final Codec<Pact> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID_TEXT.fieldOf("By").forGetter(Pact::by),
                WorldCodecs.UUID_TEXT.fieldOf("To").forGetter(Pact::to),
                WorldCodecs.UUID_TEXT.fieldOf("City").forGetter(Pact::city),
                WorldCodecs.UUID_TEXT.fieldOf("Holder").forGetter(Pact::holder),
                WorldCodecs.field(Codec.INT, "Share", 0).forGetter(Pact::share),
                WorldCodecs.flag("Won").forGetter(Pact::won)
        ).apply(i, Pact::new));

        public boolean of(UUID town) {
            return by.equals(town) || to.equals(town);
        }

        public UUID other(UUID town) {
            return by.equals(town) ? to : by;
        }

        public UUID helper() {
            return other(holder);
        }
    }

    /** A city one town would give another. */
    public record Gift(UUID by, UUID to, UUID city) {
        static final Codec<Gift> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID_TEXT.fieldOf("By").forGetter(Gift::by),
                WorldCodecs.UUID_TEXT.fieldOf("To").forGetter(Gift::to),
                WorldCodecs.UUID_TEXT.fieldOf("City").forGetter(Gift::city)
        ).apply(i, Gift::new));
    }

    /** One town is leaving its alliance with another: over at game time {@code until}. */
    public record Notice(UUID by, UUID to, long until) {
        static final Codec<Notice> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID_TEXT.fieldOf("By").forGetter(Notice::by),
                WorldCodecs.UUID_TEXT.fieldOf("To").forGetter(Notice::to),
                WorldCodecs.field(Codec.LONG, "Until", 0L).forGetter(Notice::until)
        ).apply(i, Notice::new));

        boolean between(UUID a, UUID b) {
            return by.equals(a) && to.equals(b) || by.equals(b) && to.equals(a);
        }
    }

    public record Book(List<Pact> signed, List<Pact> offers, List<Gift> gifts, List<Notice> notices) {
        static final Book EMPTY = new Book(List.of(), List.of(), List.of(), List.of());
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(Pact.CODEC), "Signed", List.<Pact>of()).forGetter(Book::signed),
                WorldCodecs.field(WorldCodecs.list(Pact.CODEC), "Offers", List.<Pact>of()).forGetter(Book::offers),
                WorldCodecs.field(WorldCodecs.list(Gift.CODEC), "Gifts", List.<Gift>of()).forGetter(Book::gifts),
                WorldCodecs.field(WorldCodecs.list(Notice.CODEC), "Notices", List.<Notice>of()).forGetter(Book::notices)
        ).apply(i, Book::new));

        Book withSigned(List<Pact> l) { return new Book(l, offers, gifts, notices); }

        Book withOffers(List<Pact> l) { return new Book(signed, l, gifts, notices); }

        Book withGifts(List<Gift> l) { return new Book(signed, offers, l, notices); }

        Book withNotices(List<Notice> l) { return new Book(signed, offers, gifts, l); }
    }

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_war_pacts";
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.WAR_PACTS, Book.CODEC, () -> Book.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    private static Book book(MinecraftServer server) {
        return Data.get(server).get();
    }

    private static <A> List<A> without(List<A> l, Predicate<A> gone) {
        return l.stream().filter(gone.negate()).toList();
    }

    // ---- asking ----------------------------------------------------------------------------------------------------

    static boolean allied(MinecraftServer server, UUID a, UUID b) {
        return !a.equals(b) && Diplomacy.relation(server, a, b).stance() == Stance.ALLIED;
    }

    private static boolean met(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).existing(city, town).map(CityStanding::met).orElse(false);
    }

    private static Optional<Town> town(MinecraftServer server, UUID id) {
        return TownSavedData.get(server).get(id);
    }

    private static String name(MinecraftServer server, UUID town) {
        return town(server, town).map(Town::name).orElse("another town");
    }

    private static List<UUID> members(MinecraftServer server, UUID town) {
        return town(server, town).map(t -> RivalCities.members(server, t)).orElse(List.of());
    }

    /** The pact a town has for a city: none once the two are no longer allied. */
    public static Optional<Pact> pact(MinecraftServer server, UUID city, UUID town) {
        return book(server).signed().stream().filter(p -> p.city().equals(city) && p.of(town) && allied(server, p.by(), p.to())).findFirst();
    }

    /** The offers waiting for a town's answer over a city. */
    public static List<Pact> offered(MinecraftServer server, UUID city, UUID to) {
        return book(server).offers().stream().filter(p -> p.city().equals(city) && p.to().equals(to) && allied(server, p.by(), to)).toList();
    }

    /** Whether a town's own offer over a city waits for an answer. */
    public static Optional<Pact> waiting(MinecraftServer server, UUID city, UUID by) {
        return book(server).offers().stream().filter(p -> p.city().equals(city) && p.by().equals(by) && allied(server, by, p.to())).findFirst();
    }

    /** Whether {@code town} helped take a city that an ally of its holds now: it buys there as the holder does. */
    public static boolean helped(MinecraftServer server, UUID city, UUID town) {
        return RivalCities.progress(server, city, town, ROUTE, HELPED) > 0
                && RivalCities.holder(server, city).filter(h -> allied(server, h, town)).isPresent();
    }

    static final String ROUTE = "force", HELPED = "helped", MINDED = "ally_minded", GIVEN = "given";

    /** The terms in words, as {@code town} reads them. */
    public static String terms(MinecraftServer server, Pact p, UUID town) {
        String half = p.share() == 50 ? "half" : p.share() == 25 ? "a quarter" : p.share() + " percent";
        return p.holder().equals(town) ? "you hold it, and " + name(server, p.helper()) + " takes " + half + " of the spoils"
                : name(server, p.holder()) + " holds it, and you take " + half + " of the spoils";
    }

    // ---- pacts -------------------------------------------------------------------------------------------------------

    public static Optional<String> pactRefusal(MinecraftServer server, UUID city, UUID a, UUID b) {
        return PactRules.pactRefusal(allied(server, a, b), met(server, city, a) && met(server, city, b),
                RivalCities.holder(server, city).isPresent() || FreeCities.is(server, city), Sieges.on(server, city).isPresent(),
                Dealings.treaty(server, city, a) || Dealings.treaty(server, city, b),
                pact(server, city, a).isPresent() || pact(server, city, b).isPresent());
    }

    private static Optional<Town> acting(ServerPlayer p, TownRoles.Act act) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.found_first"); return t; }
        return Roles.check(p, t.get(), act) ? t : Optional.empty();
    }

    private static boolean refused(ServerPlayer p, Optional<String> no) {
        no.ifPresent(s -> Notify.bar(p, Notify.Tone.NOTE, "civ.diplomacy.refused", s));
        return no.isPresent();
    }

    /** Offers an ally terms for a city: who holds it once it falls, and the other one's percent. A new offer replaces the last. */
    public static boolean offer(ServerPlayer p, UUID city, UUID ally, boolean weHold, int share) {
        MinecraftServer server = p.server;
        Optional<Town> t = acting(p, TownRoles.Act.PACT);
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (t.isEmpty() || c.isEmpty() || town(server, ally).isEmpty() || !PactRules.SHARES.contains(share)) return false;
        UUID me = t.get().id();
        if (refused(p, pactRefusal(server, city, me, ally))) return false;
        Pact terms = new Pact(me, ally, city, weHold ? me : ally, share, false);
        Data.get(server).update(b -> b.withOffers(WorldCodecs.plus(without(b.offers(), o -> o.city().equals(city) && o.by().equals(me)), terms)));
        Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NOTE, "civ.war_pact.offer_sent", name(server, ally), c.get().name(), terms(server, terms, me));
        Notify.eventAll(server, members(server, ally), "town", "civ.war_pact.offered", t.get().name(), c.get().name(), terms(server, terms, ally));
        return true;
    }

    public static boolean accept(ServerPlayer p, UUID city, UUID by) {
        MinecraftServer server = p.server;
        Optional<Town> t = acting(p, TownRoles.Act.PACT);
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (t.isEmpty() || c.isEmpty()) return false;
        UUID me = t.get().id();
        Optional<Pact> o = offered(server, city, me).stream().filter(x -> x.by().equals(by)).findFirst();
        if (o.isEmpty() || refused(p, pactRefusal(server, city, me, by))) return false;
        Data.get(server).update(b -> b.withOffers(without(b.offers(), x -> x.city().equals(city) && (x.of(me) || x.of(by))))
                .withSigned(WorldCodecs.plus(without(b.signed(), x -> x.city().equals(city) && (x.of(me) || x.of(by))), o.get())));
        for (UUID side : List.of(by, me))
            Notify.eventAll(server, members(server, side), "town", "civ.war_pact.signed", t.get().name(), name(server, by), c.get().name(), terms(server, o.get(), side));
        return true;
    }

    /** Turns an offer down, takes one's own back, or ends a pact whose city hasn't been fought for yet. */
    public static boolean drop(ServerPlayer p, UUID city, UUID other) {
        MinecraftServer server = p.server;
        Optional<Town> t = acting(p, TownRoles.Act.PACT);
        if (t.isEmpty()) return false;
        UUID me = t.get().id();
        Predicate<Pact> ours = x -> x.city().equals(city) && x.of(me) && x.of(other) && !x.won();
        if (book(server).offers().stream().noneMatch(ours) && book(server).signed().stream().noneMatch(ours)) return false;
        if (Sieges.on(server, city).filter(s -> s.fights(me)).isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "civ.war_pact.not_now"); return false; }
        Data.get(server).update(b -> b.withOffers(without(b.offers(), ours)).withSigned(without(b.signed(), ours)));
        String c = RivalCityData.get(server).get(city).map(RivalCity::name).orElse("that city");
        for (UUID side : List.of(me, other)) Notify.eventAll(server, members(server, side), "town", "civ.war_pact.dropped", t.get().name(), c);
        return true;
    }

    // ---- a siege with allies -------------------------------------------------------------------------------------------

    /** The pact this siege is fought under: signed, and both towns are in it. */
    private static Optional<Pact> under(MinecraftServer server, Sieges.Siege s) {
        return pact(server, s.city, s.town).filter(p -> !p.won() && s.fights(p.other(s.town)));
    }

    /** The town a pact names as the city's holder, if the siege is fought under one. */
    static Optional<UUID> holder(MinecraftServer server, Sieges.Siege s) {
        return under(server, s).map(Pact::holder);
    }

    /** Whose loot is whose: the pact's share, or the fighters each town brought. */
    static Map<UUID, Integer> weights(MinecraftServer server, Sieges.Siege s) {
        Optional<Pact> p = under(server, s);
        if (p.isPresent()) return PactRules.weights(p.get().holder(), p.get().helper(), p.get().share());
        Map<UUID, Integer> out = new LinkedHashMap<>();
        for (UUID side : s.sides()) out.put(side, side.equals(s.town) ? s.brought : s.allies.get(side).brought);
        return out;
    }

    /**
     * A banner went up against a city no town holds: an ally with a pact for it is in at once, and the city thinks less
     * of the others it knows, for being its enemy's allies.
     */
    static void declared(MinecraftServer server, Sieges.Siege s, RivalCity c, Town t) {
        for (Town a : Diplomacy.allies(server, t.id())) {
            Sieges.Ally ally = new Sieges.Ally();
            Optional<Pact> p = pact(server, c.id(), t.id()).filter(x -> x.of(a.id()));
            if (p.isPresent() && Dealings.treaty(server, c.id(), a.id())) { // it made its peace with the city since: it isn't dragged into breaking its word
                Pact off = p.get();
                Data.get(server).update(b -> b.withSigned(without(b.signed(), off::equals)));
                for (Town x : List.of(t, a)) Notify.eventAll(server, RivalCities.members(server, x), "town", "civ.war_pact.treaty", a.name(), c.name());
                p = Optional.empty();
            }
            if (p.isPresent()) {
                ally.answer = Sieges.Answer.IN;
                Sieges.besieges(server, c, a.id());
                List<UUID> members = members(server, a.id());
                Notify.eventAll(server, members, "town", "civ.war_pact.joined", t.name(), c.name(), terms(server, p.get(), a.id()));
                Notices.later(server, members.stream().filter(m -> server.getPlayerList().getPlayer(m) == null).toList(), Notify.text("civ.war_pact.joined", t.name(), c.name(), terms(server, p.get(), a.id())));
            } else if (met(server, c.id(), a.id())) {
                int online = (int) TownSavedData.get(server).onlineDays(a.id()), last = RivalCities.progress(server, c.id(), a.id(), ROUTE, MINDED);
                if (last == 0 || online + 1 - last >= PactRules.ALLY_MINDED_DAYS) {
                    RivalCities.putProgress(server, c.id(), a.id(), ROUTE, MINDED, online + 1);
                    RivalCities.addRelation(server, c.id(), a.id(), PactRules.ENEMYS_ALLY, "your ally " + t.name() + " besieges it");
                    ally.minded = true;
                    Notify.eventAll(server, members(server, a.id()), "town", "civ.war_pact.minded", t.name(), c.name());
                }
            }
            if (ally.minded || ally.answer != Sieges.Answer.NONE) s.allies.put(a.id(), ally);
        }
        Sieges.Data.get(server).put(s);
    }

    /** Allies whose alliance is over go home. */
    static void parted(MinecraftServer server, Sieges.Siege s) {
        for (UUID a : List.copyOf(s.allies.keySet())) {
            if (allied(server, s.town, a)) continue;
            if (s.allies.remove(a).answer == Sieges.Answer.IN)
                for (UUID side : List.of(s.town, a)) Notify.eventAll(server, members(server, side), "town", "civ.war_pact.parted", name(server, a), name(server, s.town));
            Sieges.Data.get(server).put(s);
        }
    }

    /** The sieges a town could call this ally to now: its own, against a city no town holds, not begun, with no pact for it. */
    public static List<RivalCity> callable(MinecraftServer server, UUID town, UUID ally) {
        List<RivalCity> out = new ArrayList<>();
        for (Sieges.Siege s : Sieges.Data.get(server).all()) {
            if (!s.town.equals(town) || pact(server, s.city, town).isPresent()
                    || PactRules.callRefusal(allied(server, town, ally), s.war || RivalCities.holder(server, s.city).isPresent(), s.fighting()).isPresent()) continue;
            Sieges.Ally a = s.allies.get(ally);
            if (a == null || a.answer == Sieges.Answer.NONE) RivalCityData.get(server).get(s.city).ifPresent(out::add);
        }
        return out;
    }

    /** The sieges of {@code by} that a town has been called to and not answered. */
    public static List<RivalCity> calledTo(MinecraftServer server, UUID town, UUID by) {
        List<RivalCity> out = new ArrayList<>();
        for (Sieges.Siege s : Sieges.Data.get(server).all())
            if (s.town.equals(by) && s.allies.containsKey(town) && s.allies.get(town).answer == Sieges.Answer.CALLED && allied(server, town, by))
                RivalCityData.get(server).get(s.city).ifPresent(out::add);
        return out;
    }

    /** The sieges of {@code by} that a town may say it stays out of, for as long as they stand: those it was called to, and those a city holds against it uncalled. */
    public static List<RivalCity> outOf(MinecraftServer server, UUID town, UUID by) {
        List<RivalCity> out = calledTo(server, town, by);
        for (Sieges.Siege s : Sieges.Data.get(server).all())
            if (s.town.equals(by) && s.allies.containsKey(town) && s.allies.get(town).answer == Sieges.Answer.NONE && s.allies.get(town).minded && allied(server, town, by))
                RivalCityData.get(server).get(s.city).ifPresent(out::add);
        return out;
    }

    /** Calls an ally to every siege of the town's it could still join. */
    public static boolean call(ServerPlayer p, UUID ally) {
        MinecraftServer server = p.server;
        Optional<Town> t = acting(p, TownRoles.Act.WAR_BANNER);
        if (t.isEmpty()) return false;
        List<RivalCity> to = callable(server, t.get().id(), ally);
        for (RivalCity c : to) {
            Sieges.Siege s = Sieges.on(server, c.id()).orElseThrow();
            s.allies.computeIfAbsent(ally, k -> new Sieges.Ally()).answer = Sieges.Answer.CALLED;
            Sieges.Data.get(server).put(s);
            Notify.eventAll(server, members(server, ally), "town", "civ.war_pact.called", t.get().name(), c.name());
            Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NOTE, "civ.war_pact.call_sent", name(server, ally), c.name());
        }
        return !to.isEmpty();
    }

    /** Answers an ally's call, or stays out without one. Joining puts the town at war with the city too; staying out costs nothing, and the city takes back what it held against it. */
    public static boolean answer(ServerPlayer p, UUID by, UUID city, boolean yes) {
        MinecraftServer server = p.server;
        Optional<Town> t = acting(p, TownRoles.Act.WAR_BANNER);
        if (t.isEmpty()) return false;
        UUID me = t.get().id();
        Optional<RivalCity> c = (yes ? calledTo(server, me, by) : outOf(server, me, by)).stream().filter(x -> x.id().equals(city)).findFirst();
        if (c.isEmpty()) return false;
        Sieges.Siege s = Sieges.on(server, city).orElseThrow();
        Sieges.Ally a = s.allies.get(me);
        if (yes) {
            if (refused(p, PactRules.callRefusal(true, RivalCities.holder(server, city).isPresent(), s.fighting()))) return false;
            if (Dealings.treaty(server, city, me)) { // joining breaks the town's word, as planting a banner would
                if (!Roles.check(p, t.get(), TownRoles.Act.BESIEGE_FRIEND)) return false;
                if (!Roles.sure(p, "siege:" + city, Notify.text("civ.offices.sure_siege", c.get().name(), t.get().name()))) return false;
            }
            a.answer = Sieges.Answer.IN;
            Sieges.besieges(server, c.get(), me);
        } else {
            a.answer = Sieges.Answer.OUT;
            if (a.minded) RivalCities.addRelation(server, city, me, -PactRules.ENEMYS_ALLY, "you stayed out of " + name(server, by) + "'s siege");
            a.minded = false;
        }
        Sieges.Data.get(server).put(s);
        for (UUID side : List.of(by, me))
            Notify.eventAll(server, members(server, side), "town", yes ? "civ.war_pact.answered_yes" : "civ.war_pact.answered_no", t.get().name(), c.get().name());
        return true;
    }

    /** A siege is won: the helpers are remembered in the city, and a pact turns into its share of the tribute. */
    static void won(MinecraftServer server, Sieges.Siege s, RivalCity c, Town holder, Map<UUID, Integer> weights, boolean joined) {
        Optional<Pact> p = under(server, s);
        Data.get(server).update(b -> b.withSigned(without(b.signed(), x -> x.city().equals(c.id()))).withOffers(without(b.offers(), x -> x.city().equals(c.id()))));
        if (!joined) return;
        if (p.isPresent()) {
            Pact w = p.get();
            Data.get(server).update(b -> b.withSigned(WorldCodecs.plus(b.signed(), new Pact(w.by(), w.to(), w.city(), w.holder(), w.share(), true))));
        }
        for (UUID side : s.sides()) {
            if (side.equals(holder.id())) continue;
            RivalCities.putProgress(server, c.id(), side, ROUTE, HELPED, 1);
            int all = Math.max(1, weights.values().stream().mapToInt(Integer::intValue).sum());
            Notify.newsAll(server, members(server, side), Notify.Tone.NEWS, "civ.war_pact.spoils", c.name(), holder.name(), 100 * weights.getOrDefault(side, 0) / all);
        }
    }

    /** Who shares a held city's tribute, by weight, the holder first: only the holder without a pact that won it. */
    public static Map<UUID, Integer> tribute(MinecraftServer server, UUID city, UUID holder) {
        return pact(server, city, holder).filter(p -> p.won() && p.holder().equals(holder))
                .map(p -> PactRules.weights(holder, p.helper(), p.share())).orElse(Map.of(holder, 1));
    }

    // ---- gifts of cities -------------------------------------------------------------------------------------------------

    public static Optional<String> giftRefusal(MinecraftServer server, UUID city, UUID from, UUID to) {
        Optional<CityStanding> s = RivalCityData.get(server).existing(city, from).filter(CityStanding::holds);
        if (s.isEmpty()) return Optional.of("Your town doesn't hold that city.");
        CityStanding.Held h = s.get().held().orElseThrow();
        int given = s.get().progress(ROUTE, GIVEN) - 1; // the online day it was given, kept one up so that 0 is never
        long days = given >= 0 && given == h.since() ? TownSavedData.get(server).onlineDays(from) - given : -1;
        boolean fought = Sieges.on(server, city).isPresent() || TownWars.wars(server).stream().anyMatch(w -> city.equals(w.city()));
        boolean shared = pact(server, city, from).filter(p -> p.won() && !p.of(to)).isPresent();
        return PactRules.giftRefusal(allied(server, from, to), h.kind() == HeldKind.CHARTERED || RivalCityData.get(server).isCharter(city),
                s.get().loyalty(), fought, Contest.lead(server, city).isPresent(), shared, days);
    }

    /** Cities {@code by} would give {@code to}. */
    public static List<RivalCity> gifts(MinecraftServer server, UUID by, UUID to) {
        List<RivalCity> out = new ArrayList<>();
        for (Gift g : book(server).gifts())
            if (g.by().equals(by) && g.to().equals(to) && giftRefusal(server, g.city(), by, to).isEmpty()) RivalCityData.get(server).get(g.city()).ifPresent(out::add);
        return out;
    }

    /** Offers an ally a city. Asked twice: once they take it, it is theirs. */
    public static boolean give(ServerPlayer p, UUID city, UUID ally) {
        MinecraftServer server = p.server;
        Optional<Town> t = acting(p, TownRoles.Act.LEAD);
        Optional<RivalCity> c = RivalCityData.get(server).get(city);
        if (t.isEmpty() || c.isEmpty()) return false;
        UUID me = t.get().id();
        if (refused(p, giftRefusal(server, city, me, ally))) return false;
        if (!Roles.sure(p, "give:" + city + ally, Notify.text("civ.war_pact.sure_gift", c.get().name(), name(server, ally)))) return false;
        Data.get(server).update(b -> b.withGifts(WorldCodecs.plus(without(b.gifts(), g -> g.city().equals(city)), new Gift(me, ally, city))));
        Notify.newsAll(server, RivalCities.members(server, t.get()), Notify.Tone.NOTE, "civ.war_pact.gift_sent", c.get().name(), name(server, ally));
        Notify.eventAll(server, members(server, ally), "town", "civ.war_pact.gift_offered", t.get().name(), c.get().name());
        return true;
    }

    /** Takes a city an ally offers: it arrives Occupied, at {@link PactRules#GIFT_LOYALTY} loyalty. */
    public static boolean take(ServerPlayer p, UUID by, UUID city) {
        MinecraftServer server = p.server;
        Optional<Town> t = acting(p, TownRoles.Act.LEAD);
        if (t.isEmpty()) return false;
        UUID me = t.get().id();
        if (book(server).gifts().stream().noneMatch(g -> g.city().equals(city) && g.by().equals(by) && g.to().equals(me))) return false;
        if (refused(p, giftRefusal(server, city, by, me))) return false;
        RivalCities.handOver(server, city, by, me, PlayerSiegeRules.CITY_LOST, PactRules.GIFT_LOYALTY);
        RivalCities.putProgress(server, city, me, ROUTE, GIVEN, (int) TownSavedData.get(server).onlineDays(me) + 1);
        Data.get(server).update(b -> b.withGifts(without(b.gifts(), g -> g.city().equals(city))).withSigned(without(b.signed(), x -> x.city().equals(city))));
        String c = RivalCityData.get(server).get(city).map(RivalCity::name).orElse("The city");
        for (UUID side : List.of(by, me)) Notify.eventAll(server, members(server, side), "town", "civ.war_pact.gift_taken", c, t.get().name(), name(server, by));
        return true;
    }

    // ---- leaving an alliance -------------------------------------------------------------------------------------------

    /** The notice given to end two towns' alliance, if one was. */
    public static Optional<Notice> notice(MinecraftServer server, UUID a, UUID b) {
        return book(server).notices().stream().filter(n -> n.between(a, b)).findFirst();
    }

    /** A town leaves an alliance: it ends a day from now. */
    public static void giveNotice(MinecraftServer server, UUID by, UUID to) {
        Notice n = new Notice(by, to, WorldClock.now(server) + PactRules.NOTICE_TICKS);
        Data.get(server).update(b -> b.withNotices(WorldCodecs.plus(without(b.notices(), x -> x.between(by, to)), n)));
    }

    public static void forgetNotice(MinecraftServer server, UUID a, UUID b) {
        Data.get(server).update(x -> x.notices().stream().noneMatch(n -> n.between(a, b)) ? x : x.withNotices(without(x.notices(), n -> n.between(a, b))));
    }

    /** Ends the alliances whose day is up, and drops what no longer applies: pacts and gifts between towns that parted. */
    static void notices(MinecraftServer server) {
        long now = WorldClock.now(server);
        for (Notice n : book(server).notices()) {
            if (!allied(server, n.by(), n.to())) forgetNotice(server, n.by(), n.to());
            else if (now >= n.until() && Diplomacy.part(server, n.by(), n.to())) forgetNotice(server, n.by(), n.to());
        }
        Predicate<Pact> stale = p -> !allied(server, p.by(), p.to())
                || (p.won() ? RivalCities.holder(server, p.city()).filter(p.holder()::equals).isEmpty() : RivalCities.holder(server, p.city()).isPresent());
        Predicate<Gift> gone = g -> giftRefusal(server, g.city(), g.by(), g.to()).isPresent();
        Book b = book(server);
        if (b.signed().stream().anyMatch(stale) || b.offers().stream().anyMatch(stale) || b.gifts().stream().anyMatch(gone))
            Data.get(server).update(x -> x.withSigned(without(x.signed(), stale)).withOffers(without(x.offers(), stale)).withGifts(without(x.gifts(), gone)));
    }

    // ---- for tests -------------------------------------------------------------------------------------------------------

    /** For tests: a banner of {@code town}'s went up against a city. */
    public static void forTestsDeclared(MinecraftServer server, UUID city, UUID town) {
        declared(server, Sieges.on(server, city).orElseThrow(), RivalCityData.get(server).get(city).orElseThrow(), TownSavedData.get(server).get(town).orElseThrow());
    }

    /** For tests: the day's notice is up. */
    public static void forTestsNoticeUp(MinecraftServer server) {
        Data.get(server).update(b -> b.withNotices(b.notices().stream().map(n -> new Notice(n.by(), n.to(), 0)).toList()));
        notices(server);
    }

    /** For tests: forgets a town's pacts, offers, gifts and notices. */
    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data.get(server).update(b -> new Book(without(b.signed(), x -> x.of(town)), without(b.offers(), x -> x.of(town)),
                without(b.gifts(), g -> g.by().equals(town) || g.to().equals(town)), without(b.notices(), n -> n.by().equals(town) || n.to().equals(town))));
    }
}

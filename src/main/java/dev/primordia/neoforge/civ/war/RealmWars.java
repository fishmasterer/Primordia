package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.Pacts;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.TownWarRules;
import dev.primordia.core.civ.rival.WarRules;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.people.Chain;
import dev.primordia.core.people.WarWays;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.CityChain;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Conquest;
import dev.primordia.neoforge.civ.rival.EarlyCities;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalMinds;
import dev.primordia.neoforge.civ.rival.TradeAgreements;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * War and peace between rival civilizations (docs/wars.md): who is at war with whom, kept in {@code primordia_realm_wars}, and the
 * dawn at which each ruler weighs one neighbour for war and one enemy for peace ({@link Wars}, {@link WarRules}). A side is a
 * civilization by its id, or a city that stands alone by its own. What lords then do about a war is theirs to decide ({@link Roamers}).
 */
public final class RealmWars {
    private RealmWars() {}

    public static final class Data extends WorldStore<Wars.State> {
        public static final String NAME = "primordia_realm_wars";
        private static final Codec<Wars.War> WAR = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("A").forGetter(Wars.War::a),
                WorldCodecs.UUID.fieldOf("B").forGetter(Wars.War::b),
                Codec.LONG.fieldOf("Began").forGetter(Wars.War::began),
                WorldCodecs.field(Codec.INT, "Troops", 0).forGetter(Wars.War::troops),
                WorldCodecs.field(Codec.INT, "LostA", 0).forGetter(Wars.War::lostA),
                WorldCodecs.field(Codec.INT, "LostB", 0).forGetter(Wars.War::lostB),
                WorldCodecs.field(Codec.INT, "TookA", 0).forGetter(Wars.War::tookA),
                WorldCodecs.field(Codec.INT, "TookB", 0).forGetter(Wars.War::tookB),
                WorldCodecs.field(Codec.INT, "RaidsA", 0).forGetter(Wars.War::raidsA),
                WorldCodecs.field(Codec.INT, "RaidsB", 0).forGetter(Wars.War::raidsB)
        ).apply(i, Wars.War::new));
        private static final Codec<Wars.Truce> TRUCE = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("A").forGetter(Wars.Truce::a),
                WorldCodecs.UUID.fieldOf("B").forGetter(Wars.Truce::b),
                Codec.LONG.fieldOf("Until").forGetter(Wars.Truce::until)
        ).apply(i, Wars.Truce::new));
        static final Codec<Wars.State> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(WAR, () -> SaveBackups.unreadable(NAME)), "Wars", List.<Wars.War>of()).forGetter(Wars.State::wars),
                WorldCodecs.field(WorldCodecs.list(TRUCE, () -> SaveBackups.unreadable(NAME)), "Truces", List.<Wars.Truce>of()).forGetter(Wars.State::truces)
        ).apply(i, Wars.State::new));
        public static final Kind<Wars.State, Data> KIND = WorldStore.kind(NAME, SaveFormats.REALM_WARS, CODEC, () -> Wars.State.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Wars.State s) {
            super(KIND, s);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.REALM_WARS) && Roamers.enabled();
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    /** The side a city fights on: its civilization, or itself if it stands alone. */
    public static UUID side(MinecraftServer server, UUID city) {
        if (TownSides.enabled()) {
            // A town of players, or a city one holds: its players' side.
            if (TownSides.is(server, city)) return TownSides.id(server, city);
            Optional<dev.primordia.core.civ.Town> holder = RivalActs.holder(server, city);
            if (holder.isPresent()) return TownSides.id(server, holder.get().id());
        }
        return Civilizations.of(server, city).map(Civilization::id).orElseGet(() -> Civilizations.lordly(server, city));
    }

    public static Wars.State state(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** Whether the sides of two cities, or towns, are at war, and that war goes on now. */
    public static boolean atWar(MinecraftServer server, UUID city, UUID other) {
        UUID a = side(server, city), b = side(server, other);
        return !a.equals(b) && state(server).war(a, b).filter(w -> goes(server, w)).isPresent();
    }

    /** Whether a city's side is at war with anyone. */
    public static boolean atWar(MinecraftServer server, UUID city) {
        return state(server).of(side(server, city)).stream().anyMatch(w -> goes(server, w));
    }

    /** A war goes on once its day has come, and while it doesn't stand still for players who are away ({@link TownSides#still}). */
    public static boolean goes(MinecraftServer server, Wars.War w) {
        return WorldClock.day(server) >= w.began() && !TownSides.still(server, w);
    }

    /** A side's name: its civilization's, or its one city's. */
    public static String name(MinecraftServer server, UUID side) {
        return Civilizations.all(server).stream().filter(c -> c.id().equals(side)).map(Civilization::name).findFirst()
                .or(() -> TownSides.of(server, side).map(TownSides.Side::name))
                .or(() -> RivalCityData.get(server).get(side).map(RivalCity::name)).orElse("?");
    }

    /** The sides a city's side is at war with, by name, for the war map. */
    public static List<String> enemies(MinecraftServer server, UUID city) {
        UUID us = side(server, city);
        return state(server).of(us).stream().map(w -> name(server, w.other(us))).toList();
    }

    // ---- the sides --------------------------------------------------------------------------------------------------

    /** Whether a city counts for its side: it stands in the world, acts for itself and is awake. */
    private static boolean counts(MinecraftServer server, RivalCity c) {
        return RivalCityData.get(server).onMap(c) && RivalActs.free(server, c.id()) && !EarlyCities.asleep(server, c.id());
    }

    /** Every side's cities that count, by side. */
    public static Map<UUID, List<RivalCity>> sides(MinecraftServer server) {
        Map<UUID, List<RivalCity>> out = new LinkedHashMap<>();
        RivalCityData.get(server).all().stream().filter(c -> counts(server, c)).sorted(Comparator.comparing(RivalCity::id))
                .forEach(c -> out.computeIfAbsent(side(server, c.id()), k -> new ArrayList<>()).add(c));
        return out;
    }

    /** A side as its dawn sees it: its land, and its troops at home with a full party for each lord it may have. */
    private static Wars.Realm realm(MinecraftServer server, UUID side, List<RivalCity> cities) {
        long day = WorldClock.day(server);
        double land = 0, strength = 0, walls = 0;
        int troops = 0;
        RivalCity capital = cities.get(0);
        for (RivalCity c : cities) {
            land += WarRules.city(c.level());
            List<Squad> home = c.roster() == null ? List.of() : c.roster().garrison();
            strength += SquadRules.strength(home, day);
            walls += SquadRules.strength(home, day);
            troops += SquadRules.fit(home, day);
            boolean ruler = Civilizations.isSeat(server, c.id()) && cities.size() > 1;
            if (ruler) capital = c;
            // A lord who was just beaten is counted as if they could be back.
            int full = RoamRules.troops(c.level(), ruler);
            Optional<dev.primordia.core.civ.roam.Roamer> out = Roamers.all(server).stream().filter(r -> r.lord() && r.city().equals(c.id())).findFirst();
            strength += Math.max(out.map(r -> Roamers.strength(server, r)).orElse(0.0), full * Squad.Rank.LEVY.strength());
            troops += Math.max(out.map(r -> r.roster().size()).orElse(0), full);
            for (RivalCity f : dev.primordia.neoforge.civ.rival.Castles.of(server, c.id())) { // half a city each, and its garrison
                if (!counts(server, f)) continue;
                land += WarRules.city(f.level()) / 2;
                strength += SquadRules.strength(f.roster().garrison(), day);
                walls += SquadRules.strength(f.roster().garrison(), day);
                troops += SquadRules.fit(f.roster().garrison(), day);
            }
        }
        return new Wars.Realm(side, land, strength, walls, troops, cities.size(), capital.trait() == RivalTrait.MARTIAL ? 1 : 0, capital.trait() == RivalTrait.BUILDER ? 1 : 0);
    }

    /** Every side there is at a dawn: the cities' own, and the players' with the cities they hold. */
    private record View(Map<UUID, List<RivalCity>> sides, Map<UUID, TownSides.Side> towns, double reach) {
        static View of(MinecraftServer server, Map<UUID, List<RivalCity>> cities, List<TownSides.Side> towns) {
            Map<UUID, List<RivalCity>> sides = new LinkedHashMap<>(cities);
            Map<UUID, TownSides.Side> players = new LinkedHashMap<>();
            if (TownSides.enabled()) for (TownSides.Side s : towns) {
                sides.put(s.id(), s.held());
                players.put(s.id(), s);
            }
            return new View(sides, players, RivalCityData.get(server).rings().wide(RoamRules.REACH));
        }

        List<Wars.Realm> realms(MinecraftServer server) {
            return sides.entrySet().stream().map(e -> towns.containsKey(e.getKey()) ? TownSides.realm(server, towns.get(e.getKey())) : realm(server, e.getKey(), e.getValue())).toList();
        }

        /** Where a side stands: its cities, and the halls of its towns. */
        private List<double[]> spots(UUID side, String dim) {
            List<double[]> out = new ArrayList<>();
            for (RivalCity c : sides.getOrDefault(side, List.of())) if (c.dim().equals(dim)) out.add(new double[]{c.x(), c.z()});
            if (towns.containsKey(side)) for (var t : towns.get(side).towns()) if (t.hall().dim().equals(dim)) out.add(new double[]{t.hall().x(), t.hall().z()});
            return out;
        }

        private java.util.Set<String> dims(UUID side) {
            java.util.Set<String> out = new java.util.HashSet<>();
            sides.getOrDefault(side, List.of()).forEach(c -> out.add(c.dim()));
            if (towns.containsKey(side)) towns.get(side).towns().forEach(t -> out.add(t.hall().dim()));
            return out;
        }

        /** Of all foreign cities and towns within reach of a side's own, the share that is another's. With none, the two share no border. */
        double border(MinecraftServer server, UUID us, UUID them) {
            if (Conquest.apart(server, us, them)) return 0; // the empires of the conquest and the stage of another town leave each other alone
            int all = 0, theirs = 0;
            if (Conquest.tooMuch(server, us)) return 0; // as if it had no neighbours to want anything of
            for (String dim : dims(us)) {
                List<double[]> ours = spots(us, dim);
                for (UUID o : sides.keySet()) {
                    if (o.equals(us) || Conquest.apart(server, us, o)) continue;
                    for (double[] at : spots(o, dim)) {
                        if (ours.stream().noneMatch(c -> Math.hypot(c[0] - at[0], c[1] - at[1]) <= reach)) continue;
                        all++;
                        if (o.equals(them)) theirs++;
                    }
                }
            }
            return all == 0 ? 0 : theirs / (double) all;
        }

        Optional<RivalCity> seat(MinecraftServer server, UUID side) {
            List<RivalCity> l = towns.containsKey(side) ? List.of() : sides.getOrDefault(side, List.of());
            return l.stream().filter(c -> Civilizations.isSeat(server, c.id())).findFirst().or(() -> l.stream().findFirst());
        }

        /** How far under 0 a side's ruler thinks of another side. Players weigh nothing by a sum. */
        double dislike(MinecraftServer server, UUID us, UUID them) {
            RivalCity ours = seat(server, us).orElse(null);
            if (ours == null) return 0;
            if (towns.containsKey(them)) return TownSides.dislike(server, ours, towns.get(them));
            RivalCity theirs = seat(server, them).orElse(null);
            return theirs == null ? 0 : Math.min(100, Math.max(0, -opinion(server, ours, theirs, us, them)));
        }

        /** What a rival ruler thinks of another rival side: its size, a broken agreement, and what their peoples are to each other. */
        private static double opinion(MinecraftServer server, RivalCity ours, RivalCity theirs, UUID us, UUID them) {
            return RivalMinds.opinion(server, ours, theirs) + TradeAgreements.grudge(server, them, us) + Chain.feels(CityChain.link(server, ours, theirs));
        }

        /** What the people of the second side is to the first's. Of a side of several towns, the one that frightens it the most. */
        Chain.Link link(MinecraftServer server, UUID us, UUID them) {
            RivalCity ours = seat(server, us).orElse(null);
            if (ours == null) return Chain.Link.NONE;
            if (!towns.containsKey(them)) return seat(server, them).map(t -> CityChain.link(server, ours, t)).orElse(Chain.Link.NONE);
            List<Chain.Link> all = towns.get(them).towns().stream().map(t -> CityChain.link(server, ours, t)).toList();
            return all.contains(Chain.Link.HUNTED) ? Chain.Link.HUNTED : all.isEmpty() ? Chain.Link.NONE : all.getFirst();
        }

        /** How each side's people goes about war and peace. */
        Wars.Peoples peoples(MinecraftServer server) {
            return new Wars.Peoples() {
                @Override public WayOfLife way(UUID side) { return seat(server, side).map(c -> CityChain.way(server, c)).orElse(WayOfLife.WING); }
                @Override public Chain.Link link(UUID us, UUID them) { return View.this.link(server, us, them); }
                @Override public boolean struck(UUID us, UUID by) {
                    if (!towns.containsKey(by)) return RealmWars.struck(server, us, by);
                    return sides.getOrDefault(us, List.of()).stream().anyMatch(c -> towns.get(by).towns().stream().anyMatch(t -> RivalCities.struck(server, c.id(), t.id(), WarWays.remembers())));
                }
            };
        }

        /** What sides that look for an ally go by, with the wars there are. */
        Pacts.World pacts(MinecraftServer server, Wars.State wars) {
            return new Pacts.World() {
                @Override public double border(UUID us, UUID them) { return View.this.border(server, us, them); }
                @Override public double opinion(UUID us, UUID them) {
                    RivalCity ours = seat(server, us).orElse(null), theirs = seat(server, them).orElse(null);
                    return ours == null || theirs == null ? -dislike(server, us, them) : Math.max(-100, Math.min(100, View.opinion(server, ours, theirs, us, them)));
                }
                @Override public double fear(UUID us, UUID them) { return Chain.fear(link(server, us, them)); }
                @Override public boolean war(UUID a, UUID b) { return wars.war(a, b).isPresent(); }
                @Override public boolean trade(UUID a, UUID b) { return TradeAgreements.between(server, a, b).isPresent(); }
            };
        }

        Wars.Towns players(MinecraftServer server) {
            return new Wars.Towns() {
                @Override public boolean is(UUID side) { return towns.containsKey(side); }
                @Override public boolean open(UUID by, UUID town) { return !Oaths.sworn(server, town) && seat(server, by).filter(s -> TownSides.open(server, s, towns.get(town))).isPresent(); }
                @Override public boolean still(Wars.War w) { return TownSides.still(server, w); }
            };
        }
    }

    private static View view(MinecraftServer server) {
        return View.of(server, sides(server), TownSides.all(server));
    }

    // ---- the dawn ---------------------------------------------------------------------------------------------------

    /** A dawn: every side weighs one neighbour and one enemy. Wars of sides that are no more are over. */
    public static void newDay(MinecraftServer server) {
        if (!enabled() || SharedTestWorld.is(server)) return; // on the test server only a test's own sides have a dawn
        dawn(server, view(server), server.overworld().getRandom()::nextDouble);
    }

    private static void dawn(MinecraftServer server, View v, java.util.function.DoubleSupplier luck) {
        long day = WorldClock.day(server);
        Map<UUID, List<RivalCity>> sides = v.sides();
        RealmPacts.settle(server, sides.keySet());
        List<Wars.Realm> realms = v.realms(server);
        Wars.State was = state(server), kept = was;
        for (Wars.War w : was.wars()) for (UUID s : List.of(w.a(), w.b())) if (!sides.containsKey(s) && !SharedTestWorld.is(server)) kept = kept.without(s, day);
        // A day a war stood still for players who were away is no day of it.
        for (Wars.War w : kept.wars()) if (day > w.began() && TownSides.still(server, w)) kept = kept.with(w.later());
        // The conquest and everything else are two worlds to it: neither counts the other's cities, nor wars on it.
        // A side of players may be feared like any other, unless it serves a ruler: he is the one to fear then.
        List<Pacts.Side> feared = realms.stream().filter(r -> v.towns().containsKey(r.id()) ? !Oaths.sworn(server, r.id()) : r.cities() > 0)
                .map(r -> new Pacts.Side(r.id(), r.strength(), !v.towns().containsKey(r.id()))).toList();
        Wars.State before = kept;
        RealmPacts.dawn(server, sides, feared, v.pacts(server, before), day, luck);
        Wars.Dawn d = new Wars.Dawn(kept, List.of());
        for (boolean conquest : new boolean[]{false, true}) {
            List<Wars.Realm> of = realms.stream().filter(r -> Conquest.in(server, r.id()) == conquest).toList();
            if (of.isEmpty()) continue;
            Wars.Dawn next = Wars.dawn(d.state(), of, (x, y) -> v.border(server, x, y), (a, b) -> v.dislike(server, a, b), (a, b) -> TradeAgreements.warGain(server, a, b) * Pacts.gain(RealmPacts.state(server), a, b, (x, y) -> before.war(x, y).isPresent()), v.players(server), v.peoples(server), day, luck);
            List<Wars.Event> events = new ArrayList<>(d.events());
            events.addAll(next.events());
            d = new Wars.Dawn(next.state(), events);
        }
        Wars.State now = d.state();
        Data.get(server).update(s -> now.equals(s) ? s : now);
        for (Wars.Event e : d.events()) {
            // A town in service answers for no peace of its own: its ruler's peace is its peace.
            if (e.kind() == Wars.Event.Kind.OFFER && Oaths.sworn(server, e.with())) continue;
            if (v.towns().containsKey(e.with())) {
                Wars.Realm by = realms.stream().filter(r -> r.id().equals(e.by())).findFirst().orElseThrow(), with = realms.stream().filter(r -> r.id().equals(e.with())).findFirst().orElseThrow();
                TownSides.event(server, e, TownWarRules.reason(by.strength(), with.strength(), v.border(server, e.by(), e.with())));
            }
            if (e.kind() == Wars.Event.Kind.OFFER) continue;
            told(server, sides, e);
            // Peace between two rival sides: the one behind pays the one ahead for a while.
            if (e.kind() == Wars.Event.Kind.PEACE && !v.towns().containsKey(e.by()) && !v.towns().containsKey(e.with()))
                kept.war(e.by(), e.with()).flatMap(w -> tallies(realms, w, e.by(), e.with())).ifPresent(t -> {
                    boolean first = t[0] < t[1];
                    UUID from = first ? e.by() : e.with(), to = first ? e.with() : e.by();
                    WarPayments.begin(server, from, to, dev.primordia.core.civ.rival.WarPayRules.daily(WarPayments.income(server, from), dev.primordia.core.civ.rival.WarPayRules.share(Math.min(t[0], t[1]), Math.max(t[0], t[1]))));
                });
            if (e.kind() == Wars.Event.Kind.WAR) WarPayments.war(server, e.by(), e.with());
            if (e.kind() == Wars.Event.Kind.WAR) TradeAgreements.war(server, e.by(), e.with());
            if (e.kind() == Wars.Event.Kind.WAR) RealmPacts.attacked(server, e.by(), e.with(), v.sides(), realms, a -> true, day);
            else RealmPacts.peace(server, e.by(), e.with());
        }
        Oaths.newDay(server);
        TownSides.newDay(server);
        CityCaptives.settle(server, true);
        HeldTowns.settle(server, true);
        WarPayments.dawn(server);
    }

    /** The towns that know a city of either side hear of it. Players who are one of the two are told in words of their own. */
    private static void told(MinecraftServer server, Map<UUID, List<RivalCity>> sides, Wars.Event e) {
        told(server, sides, e, null);
    }

    private static void told(MinecraftServer server, Map<UUID, List<RivalCity>> sides, Wars.Event e, @org.jetbrains.annotations.Nullable net.minecraft.network.chat.MutableComponent why) {
        if (why != null) for (UUID side : List.of(e.by(), e.with())) TownSides.of(server, side).ifPresent(s -> s.towns().forEach(t -> RivalActs.tell(server, t, why.copy().withStyle(ChatFormatting.RED))));
        Set<UUID> heard = new java.util.HashSet<>();
        if (e.kind() == Wars.Event.Kind.WAR) for (UUID side : List.of(e.by(), e.with())) TownSides.of(server, side).ifPresent(s -> s.towns().forEach(t -> heard.add(t.id())));
        for (UUID side : List.of(e.by(), e.with()))
            for (RivalCity c : sides.getOrDefault(side, List.of()))
                for (var t : RivalActs.townsKnowing(server, c.id()))
                    if (heard.add(t.id())) RivalActs.tell(server, t, (why != null ? why.copy() : Notify.text(e.kind() == Wars.Event.Kind.WAR ? "civ.war.declared" : "civ.war.peace", name(server, e.by()), name(server, e.with())))
                            .withStyle(e.kind() == Wars.Event.Kind.WAR ? ChatFormatting.RED : ChatFormatting.GREEN));
        if (e.kind() == Wars.Event.Kind.PEACE) for (UUID side : List.of(e.by(), e.with())) TownSides.of(server, side).ifPresent(s -> s.towns().forEach(t -> {
            if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text("civ.war.peace", name(server, e.by()), name(server, e.with())).withStyle(ChatFormatting.GREEN));
        }));
    }

    // ---- what players do --------------------------------------------------------------------------------------------

    /** A war between two sides begins on a day, the first having declared it. False if they are at war already or either is no side. */
    static boolean begin(MinecraftServer server, UUID a, UUID b, long day) {
        return begin(server, a, b, day, null);
    }

    /** The same, told in other words than that one declares war on the other. */
    static boolean begin(MinecraftServer server, UUID a, UUID b, long day, @org.jetbrains.annotations.Nullable net.minecraft.network.chat.MutableComponent why) {
        View v = view(server);
        if (a.equals(b) || !v.sides().containsKey(a) || !v.sides().containsKey(b) || state(server).war(a, b).isPresent()) return false;
        List<Wars.Realm> realms = v.realms(server);
        int troops = realms.stream().filter(r -> r.id().equals(a) || r.id().equals(b)).mapToInt(Wars.Realm::troops).sum();
        Data.get(server).update(s -> s.with(new Wars.War(a, b, day, troops, 0, 0, 0, 0, 0, 0)));
        told(server, v.sides(), new Wars.Event(Wars.Event.Kind.WAR, a, b), why);
        TradeAgreements.war(server, a, b);
        WarPayments.war(server, a, b);
        Oaths.follow(server);
        return true;
    }

    /** A city has thrown out its ruler: its side is at war with that one's from now, truce or not. */
    public static void revolt(MinecraftServer server, UUID city, UUID ruler, long day) {
        UUID a = side(server, city), b = side(server, ruler);
        if (!enabled()) return;
        endTruce(server, a, b);
        begin(server, a, b, day);
    }

    /** Peace between two sides from now, with the truce that follows, and everybody who knows them hears of it. */
    static void peace(MinecraftServer server, UUID a, UUID b) {
        boolean was = state(server).war(a, b).isPresent();
        Data.get(server).update(s -> s.peace(a, b, WorldClock.day(server)));
        if (was) told(server, view(server).sides(), new Wars.Event(Wars.Event.Kind.PEACE, a, b));
        RealmPacts.peace(server, a, b);
        CityCaptives.settle(server, false); // a peace sends home whoever was held
        HeldTowns.settle(server, false); // and gives back a town that was
        Oaths.follow(server);
    }

    /** A town's side has declared war on a rival one, whose ally may come: a dawn later, and only if it may fight those players at all. */
    static void attackedBy(MinecraftServer server, UUID town, UUID on) {
        View v = view(server);
        Wars.Towns players = v.players(server);
        RealmPacts.attacked(server, town, on, v.sides(), v.realms(server), a -> players.open(a, town) && v.seat(server, a).filter(s -> !TownSides.friends(server, s, v.towns().get(town))).isPresent(), WorldClock.day(server) + TownWarRules.WARNING);
    }

    /** Whether a side grants the peace players ask it for. */
    static boolean grants(MinecraftServer server, UUID town, UUID other) {
        View v = view(server);
        List<Wars.Realm> realms = v.realms(server);
        Wars.War w = state(server).war(town, other).orElse(null);
        Wars.Realm us = realms.stream().filter(r -> r.id().equals(town)).findFirst().orElse(null), them = realms.stream().filter(r -> r.id().equals(other)).findFirst().orElse(null);
        if (w == null || us == null) return false;
        if (them == null) return true;
        return Wars.grants(Wars.moving(state(server), v.players(server)), realms, w, us, them, (x, y) -> v.border(server, x, y), (a, b) -> v.dislike(server, a, b), v.peoples(server), WorldClock.day(server));
    }

    /** How a war stands: the first side's score in it and the second's ({@link WarRules#tally}). Empty if they aren't at war. */
    static Optional<double[]> tallies(MinecraftServer server, UUID a, UUID b) {
        Wars.War w = state(server).war(a, b).orElse(null);
        return w == null ? Optional.empty() : tallies(view(server).realms(server), w, a, b);
    }

    private static Optional<double[]> tallies(List<Wars.Realm> realms, Wars.War w, UUID a, UUID b) {
        Wars.Realm us = realms.stream().filter(r -> r.id().equals(a)).findFirst().orElse(null), them = realms.stream().filter(r -> r.id().equals(b)).findFirst().orElse(null);
        if (us == null || them == null) return Optional.empty();
        return Optional.of(new double[] {w.tally(a, them.troops(), them.cities()), w.tally(b, us.troops(), us.cities())});
    }

    /** A truce between two until a day, with no war before it. */
    static void truce(MinecraftServer server, UUID a, UUID b, long until) {
        Data.get(server).update(s -> {
            List<Wars.Truce> rest = new ArrayList<>(s.truces());
            rest.removeIf(t -> t.between(a, b));
            rest.add(new Wars.Truce(a, b, until));
            return new Wars.State(s.wars(), rest);
        });
    }

    /** The truce between two is over before its time. No war by itself. */
    static void endTruce(MinecraftServer server, UUID a, UUID b) {
        Data.get(server).update(s -> new Wars.State(s.wars(), s.truces().stream().filter(t -> !t.between(a, b)).toList()));
    }

    // ---- what happens in a war --------------------------------------------------------------------------------------

    /** So many of a city's side fell to the side of another, a city of it was taken by that side, or raided by it. Nothing, if they aren't at war. */
    public static void count(MinecraftServer server, UUID loser, UUID winner, int fell, int taken, int raids) {
        UUID a = side(server, loser), b = side(server, winner);
        if (taken + raids > 0) strikes(server, a, b);
        Data.get(server).update(s -> s.war(a, b).map(w -> s.with(w.with(a, fell, 0, 0).with(b, 0, taken, raids))).orElse(s));
        Oaths.fell(server, a, b, fell);
    }

    private record Blow(UUID on, UUID by) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<Blow, Long>> STRUCK = dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: the day one rival side last raided or besieged another; after a restart a herd has forgotten, and begins one war fewer

    /** One side raids or besieges a place of another's today. */
    static void strikes(MinecraftServer server, UUID on, UUID by) {
        if (!on.equals(by)) STRUCK.get().put(new Blow(on, by), WorldClock.day(server));
    }

    /** Whether the second did that to the first lately. */
    static boolean struck(MinecraftServer server, UUID on, UUID by) {
        Long day = STRUCK.get().get(new Blow(on, by));
        return day != null && WorldClock.day(server) <= day + WarWays.remembers();
    }

    /** The dawns left before a city's side hears anything of peace from this one, by its people's way ({@link WarWays#hearsOfPeace}). */
    static long sits(MinecraftServer server, RivalCity c, UUID other) {
        Wars.War w = state(server).war(side(server, c.id()), other).orElse(null);
        if (w == null) return 0;
        long days = WorldClock.day(server) - w.began(), left = 0;
        while (left < 1000 && !WarWays.hearsOfPeace(CityChain.way(server, c), days + left)) left++;
        return left;
    }

    /** A side goes by another id from now on: a city that stood alone has founded a civilization. Its wars and truces are the same. */
    static void renamed(MinecraftServer server, UUID was, UUID now) {
        if (was.equals(now)) return;
        Oaths.renamed(server, was, now);
        java.util.function.UnaryOperator<UUID> id = x -> x.equals(was) ? now : x;
        for (var b : List.copyOf(STRUCK.get().entrySet())) if (STRUCK.get().remove(b.getKey(), b.getValue())) STRUCK.get().put(new Blow(id.apply(b.getKey().on()), id.apply(b.getKey().by())), b.getValue());
        Data.get(server).update(s -> new Wars.State(s.wars().stream().map(w -> new Wars.War(id.apply(w.a()), id.apply(w.b()), w.began(), w.troops(), w.lostA(), w.lostB(), w.tookA(), w.tookB(), w.raidsA(), w.raidsB())).toList(),
                s.truces().stream().map(t -> new Wars.Truce(id.apply(t.a()), id.apply(t.b()), t.until())).toList()));
        RealmPacts.update(server, s -> s.renamed(id));
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** The sides of two cities are at war from now, the first having begun it. */
    public static void forTestsWar(MinecraftServer server, UUID city, UUID other) {
        begin(server, side(server, city), side(server, other), WorldClock.day(server));
    }

    /** The ally of a city's side is called against the side of another, which has attacked it. */
    public static void forTestsCalled(MinecraftServer server, UUID by, UUID on) {
        View v = view(server);
        RealmPacts.attacked(server, side(server, by), side(server, on), v.sides(), v.realms(server), a -> true, WorldClock.day(server));
    }

    public static void forTestsPeace(MinecraftServer server, UUID city, UUID other) {
        peace(server, side(server, city), side(server, other));
    }

    /** The Test menu: every war and truce is over, and nobody is told. */
    public static void forTestsPeaceAll(MinecraftServer server) {
        Data.get(server).update(s -> s.wars().isEmpty() && s.truces().isEmpty() ? s : Wars.State.NONE);
        RealmPacts.forTestsNone(server);
    }

    /** The Test menu: the city nearest a player that counts for a side, and the nearest of another side, at war with it or not yet. */
    public static Optional<RivalCity[]> forTestsNear(net.minecraft.server.level.ServerPlayer p, boolean atWar) {
        MinecraftServer server = p.server;
        String dim = p.level().dimension().location().toString();
        List<RivalCity> all = sides(server).values().stream().flatMap(List::stream).filter(c -> c.dim().equals(dim)).sorted(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).toList();
        if (all.isEmpty()) return Optional.empty();
        RivalCity c = all.get(0);
        return all.stream().filter(o -> !side(server, o.id()).equals(side(server, c.id())) && atWar(server, c.id(), o.id()) == atWar).findFirst().map(o -> new RivalCity[]{c, o});
    }

    /** A dawn for the sides of these cities only, with the luck a test gives. */
    public static void forTestsDawn(MinecraftServer server, Set<UUID> cities, java.util.function.DoubleSupplier luck) {
        Map<UUID, List<RivalCity>> sides = sides(server);
        sides.values().forEach(l -> l.removeIf(c -> !cities.contains(c.id())));
        sides.values().removeIf(List::isEmpty);
        dawn(server, View.of(server, sides, List.of()), luck);
    }

    /** The same, with the side of a town of players among them. */
    public static void forTestsDawn(MinecraftServer server, Set<UUID> cities, UUID town, java.util.function.DoubleSupplier luck) {
        Map<UUID, List<RivalCity>> sides = sides(server);
        sides.values().forEach(l -> l.removeIf(c -> !cities.contains(c.id())));
        sides.values().removeIf(List::isEmpty);
        dawn(server, View.of(server, sides, TownSides.all(server).stream().filter(s -> s.id().equals(TownSides.id(server, town))).toList()), luck);
    }

    /** What a war with the other's side is worth to a city's, and what that needs to be: for the Test menu. */
    public static Optional<double[]> forTestsWeigh(MinecraftServer server, UUID city, UUID other) {
        View v = view(server);
        UUID a = side(server, city), b = side(server, other);
        if (a.equals(b) || !v.sides().containsKey(a) || !v.sides().containsKey(b)) return Optional.empty();
        List<Wars.Realm> realms = v.realms(server);
        Wars.Realm us = realms.stream().filter(r -> r.id().equals(a)).findFirst().orElseThrow(), them = realms.stream().filter(r -> r.id().equals(b)).findFirst().orElseThrow();
        double score = WarRules.war(new WarRules.Side(us.land(), us.strength()), new WarRules.Side(them.land(), them.strength()), Wars.others(state(server), realms, a, null),
                v.border(server, a, b), v.dislike(server, a, b), us.valour(), us.caution(), TradeAgreements.warGain(server, a, b));
        return Optional.of(new double[]{score, WarRules.ENOUGH * them.land(), us.land(), us.strength(), them.land(), them.strength(), v.border(server, a, b)});
    }

    public static boolean forTestsGrants(MinecraftServer server, UUID town, UUID other) {
        return grants(server, town, other);
    }

    /** Ends the wars between the conquest and the rest, and those of sides of players that are no more: after a town joined it or left. */
    public static void sorted(MinecraftServer server) {
        Data.get(server).update(s -> {
            List<Wars.War> kept = s.wars().stream().filter(w -> !Conquest.apart(server, w.a(), w.b()) && names(server, w.a()) && names(server, w.b())).toList();
            return kept.size() == s.wars().size() ? s : new Wars.State(kept, s.truces());
        });
    }

    /** Whether a side of players still goes by this name; any other does. */
    private static boolean names(MinecraftServer server, UUID side) {
        return !TownSides.is(server, side) || TownSides.id(server, side).equals(side);
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> cities) {
        LordSieges.forTestsAgain(cities);
        Set<UUID> gone = new java.util.HashSet<>(cities);
        cities.forEach(c -> gone.add(side(server, c)));
        RealmPacts.update(server, s -> new Pacts.State(s.alliances().stream().filter(p -> !gone.contains(p.a()) && !gone.contains(p.b())).toList(), s.calls().stream().filter(c -> !gone.contains(c.by()) && !gone.contains(c.on())).toList()));
        Data.get(server).update(s -> new Wars.State(s.wars().stream().filter(w -> !gone.contains(w.a()) && !gone.contains(w.b())).toList(), s.truces().stream().filter(t -> !gone.contains(t.a()) && !gone.contains(t.b())).toList()));
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Wars.State s = state(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}

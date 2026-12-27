package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.rival.Civilization;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.WarRules;
import dev.primordia.core.civ.rival.Wars;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.Civilizations;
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
        return Civilizations.of(server, city).map(Civilization::id).orElseGet(() -> Civilizations.lordly(server, city));
    }

    public static Wars.State state(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** Whether the sides of two cities are at war. */
    public static boolean atWar(MinecraftServer server, UUID city, UUID other) {
        UUID a = side(server, city), b = side(server, other);
        return !a.equals(b) && state(server).war(a, b).isPresent();
    }

    /** Whether a city's side is at war with anyone. */
    public static boolean atWar(MinecraftServer server, UUID city) {
        return !state(server).of(side(server, city)).isEmpty();
    }

    /** A side's name: its civilization's, or its one city's. */
    public static String name(MinecraftServer server, UUID side) {
        return Civilizations.all(server).stream().filter(c -> c.id().equals(side)).map(Civilization::name).findFirst()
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
        return c.placed() && RivalActs.free(server, c.id()) && !EarlyCities.asleep(server, c.id());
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

    /** Of all foreign cities within reach of a side's own, the share that is another's. With none, the two share no border. */
    private static double border(Map<UUID, List<RivalCity>> sides, UUID us, UUID them) {
        int all = 0, theirs = 0;
        for (Map.Entry<UUID, List<RivalCity>> e : sides.entrySet()) {
            if (e.getKey().equals(us)) continue;
            for (RivalCity o : e.getValue()) {
                if (sides.get(us).stream().noneMatch(c -> c.dim().equals(o.dim()) && c.distanceTo(o.x(), o.z()) <= RoamRules.REACH)) continue;
                all++;
                if (e.getKey().equals(them)) theirs++;
            }
        }
        return all == 0 ? 0 : theirs / (double) all;
    }

    /** How far under 0 a side's ruler thinks of another side. */
    private static double dislike(MinecraftServer server, Map<UUID, List<RivalCity>> sides, UUID us, UUID them) {
        RivalCity ours = sides.get(us).stream().filter(c -> Civilizations.isSeat(server, c.id())).findFirst().orElse(sides.get(us).get(0));
        RivalCity theirs = sides.get(them).stream().filter(c -> Civilizations.isSeat(server, c.id())).findFirst().orElse(sides.get(them).get(0));
        return Math.min(100, Math.max(0, -RivalMinds.opinion(server, ours, theirs) - TradeAgreements.grudge(server, them, us)));
    }

    // ---- the dawn ---------------------------------------------------------------------------------------------------

    /** A dawn: every side weighs one neighbour and one enemy. Wars of sides that are no more are over. */
    public static void newDay(MinecraftServer server) {
        if (!enabled() || SharedTestWorld.is(server)) return; // on the test server only a test's own sides have a dawn
        dawn(server, sides(server), server.overworld().getRandom()::nextDouble);
    }

    private static void dawn(MinecraftServer server, Map<UUID, List<RivalCity>> sides, java.util.function.DoubleSupplier luck) {
        long day = WorldClock.day(server);
        List<Wars.Realm> realms = sides.entrySet().stream().map(e -> realm(server, e.getKey(), e.getValue())).toList();
        Wars.State was = state(server), kept = was;
        for (Wars.War w : was.wars()) for (UUID s : List.of(w.a(), w.b())) if (!sides.containsKey(s) && !SharedTestWorld.is(server)) kept = kept.without(s, day);
        Wars.Dawn d = Wars.dawn(kept, realms, (a, b) -> border(sides, a, b), (a, b) -> dislike(server, sides, a, b), (a, b) -> TradeAgreements.warGain(server, a, b), day, luck);
        Data.get(server).update(s -> d.state().equals(s) ? s : d.state());
        for (Wars.Event e : d.events()) {
            told(server, sides, e);
            if (e.kind() == Wars.Event.Kind.WAR) TradeAgreements.war(server, e.by(), e.with());
        }
    }

    /** The towns that know a city of either side hear of it. */
    private static void told(MinecraftServer server, Map<UUID, List<RivalCity>> sides, Wars.Event e) {
        Set<UUID> heard = new java.util.HashSet<>();
        for (UUID side : List.of(e.by(), e.with()))
            for (RivalCity c : sides.getOrDefault(side, List.of()))
                for (var t : RivalActs.townsKnowing(server, c.id()))
                    if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text(e.kind() == Wars.Event.Kind.WAR ? "civ.war.declared" : "civ.war.peace", name(server, e.by()), name(server, e.with()))
                            .withStyle(e.kind() == Wars.Event.Kind.WAR ? ChatFormatting.RED : ChatFormatting.GREEN));
    }

    // ---- what happens in a war --------------------------------------------------------------------------------------

    /** So many of a city's side fell to the side of another, a city of it was taken by that side, or raided by it. Nothing, if they aren't at war. */
    public static void count(MinecraftServer server, UUID loser, UUID winner, int fell, int taken, int raids) {
        UUID a = side(server, loser), b = side(server, winner);
        Data.get(server).update(s -> s.war(a, b).map(w -> s.with(w.with(a, fell, 0, 0).with(b, 0, taken, raids))).orElse(s));
    }

    /** A side goes by another id from now on: a city that stood alone has founded a civilization. Its wars and truces are the same. */
    static void renamed(MinecraftServer server, UUID was, UUID now) {
        if (was.equals(now)) return;
        java.util.function.UnaryOperator<UUID> id = x -> x.equals(was) ? now : x;
        Data.get(server).update(s -> new Wars.State(s.wars().stream().map(w -> new Wars.War(id.apply(w.a()), id.apply(w.b()), w.began(), w.troops(), w.lostA(), w.lostB(), w.tookA(), w.tookB(), w.raidsA(), w.raidsB())).toList(),
                s.truces().stream().map(t -> new Wars.Truce(id.apply(t.a()), id.apply(t.b()), t.until())).toList()));
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** The sides of two cities are at war from now, the first having begun it. */
    public static void forTestsWar(MinecraftServer server, UUID city, UUID other) {
        Map<UUID, List<RivalCity>> sides = sides(server);
        UUID a = side(server, city), b = side(server, other);
        if (a.equals(b) || !sides.containsKey(a) || !sides.containsKey(b)) return;
        int troops = realm(server, a, sides.get(a)).troops() + realm(server, b, sides.get(b)).troops();
        Data.get(server).update(s -> s.with(new Wars.War(a, b, WorldClock.day(server), troops, 0, 0, 0, 0, 0, 0)));
        told(server, sides, new Wars.Event(Wars.Event.Kind.WAR, a, b));
        TradeAgreements.war(server, a, b);
    }

    public static void forTestsPeace(MinecraftServer server, UUID city, UUID other) {
        UUID a = side(server, city), b = side(server, other);
        boolean was = state(server).war(a, b).isPresent();
        Data.get(server).update(s -> s.peace(a, b, WorldClock.day(server)));
        if (was) told(server, sides(server), new Wars.Event(Wars.Event.Kind.PEACE, a, b));
    }

    /** The Test menu: every war and truce is over, and nobody is told. */
    public static void forTestsPeaceAll(MinecraftServer server) {
        Data.get(server).update(s -> s.wars().isEmpty() && s.truces().isEmpty() ? s : Wars.State.NONE);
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
        dawn(server, sides, luck);
    }

    /** What a war with the other's side is worth to a city's, and what that needs to be: for the Test menu. */
    public static Optional<double[]> forTestsWeigh(MinecraftServer server, UUID city, UUID other) {
        Map<UUID, List<RivalCity>> sides = sides(server);
        UUID a = side(server, city), b = side(server, other);
        if (a.equals(b) || !sides.containsKey(a) || !sides.containsKey(b)) return Optional.empty();
        List<Wars.Realm> realms = sides.entrySet().stream().map(e -> realm(server, e.getKey(), e.getValue())).toList();
        Wars.Realm us = realms.stream().filter(r -> r.id().equals(a)).findFirst().orElseThrow(), them = realms.stream().filter(r -> r.id().equals(b)).findFirst().orElseThrow();
        double score = WarRules.war(new WarRules.Side(us.land(), us.strength()), new WarRules.Side(them.land(), them.strength()), Wars.others(state(server), realms, a, null),
                border(sides, a, b), dislike(server, sides, a, b), us.valour(), us.caution(), TradeAgreements.warGain(server, a, b));
        return Optional.of(new double[]{score, WarRules.ENOUGH * them.land(), us.land(), us.strength(), them.land(), them.strength(), border(sides, a, b)});
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> cities) {
        Set<UUID> gone = new java.util.HashSet<>(cities);
        cities.forEach(c -> gone.add(side(server, c)));
        Data.get(server).update(s -> new Wars.State(s.wars().stream().filter(w -> !gone.contains(w.a()) && !gone.contains(w.b())).toList(), s.truces().stream().filter(t -> !gone.contains(t.a()) && !gone.contains(t.b())).toList()));
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        Wars.State s = state(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, s).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(s::equals).isPresent();
    }
}

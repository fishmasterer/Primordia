package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.clan.ClanRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.RoamRules.Want;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.roam.Roamer.Purpose;
import dev.primordia.core.civ.war.ArmyRules;
import dev.primordia.core.civ.war.LordArmy;
import dev.primordia.core.civ.war.LordSiegeRules;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Armies of rival lords (docs/lord-armies.md), kept in {@code primordia_lord_armies}: a lord at war who could take a city with
 * others' help calls them, waits for them at a city of their own, and marches with them as one ({@link ArmyRules}). Those who have
 * joined have no will of their own: they stand where the leader stands and are about what the leader is about, so a siege, a fight
 * or a flight counts them as it counts any lords side by side.
 */
public final class LordArmies {
    private LordArmies() {}

    public static final class Data extends WorldStore<List<LordArmy>> {
        public static final String NAME = "primordia_lord_armies";
        private static final Codec<LordArmy> ARMY = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Leader").forGetter(LordArmy::leader),
                WorldCodecs.field(WorldCodecs.UUID.listOf(), "Called", List.<UUID>of()).forGetter(LordArmy::called),
                WorldCodecs.field(WorldCodecs.UUID.listOf(), "Joined", List.<UUID>of()).forGetter(LordArmy::joined),
                WorldCodecs.UUID.fieldOf("Target").forGetter(LordArmy::target),
                WorldCodecs.UUID.fieldOf("Place").forGetter(LordArmy::place),
                WorldCodecs.field(Codec.LONG, "Since", 0L).forGetter(LordArmy::since),
                WorldCodecs.field(Codec.LONG, "Clock", 0L).forGetter(LordArmy::clock),
                WorldCodecs.field(Codec.BOOL, "Marching", false).forGetter(LordArmy::marching),
                WorldCodecs.field(Codec.DOUBLE, "Cohesion", ArmyRules.COHESION).forGetter(LordArmy::cohesion),
                WorldCodecs.field(Codec.LONG, "Day", 0L).forGetter(LordArmy::day)
        ).apply(i, LordArmy::new));
        static final Codec<List<LordArmy>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(ARMY, () -> SaveBackups.unreadable(NAME)), "Armies", List.<LordArmy>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<LordArmy>, Data> KIND = WorldStore.kind(NAME, SaveFormats.LORD_ARMIES, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<LordArmy> l) {
            super(KIND, l);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    private static final ServerScoped<Map<UUID, Long>> RESTS = ServerScoped.of(HashMap::new); // memory-only: the day a lord's army ended; a restart only lets them gather again sooner
    private static final ServerScoped<Map<UUID, Long>> WEIGHED = ServerScoped.of(HashMap::new); // memory-only: the tick a lord last weighed gathering; weighed again after a restart

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static List<LordArmy> all(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** The army a city's lord leads or was called to. */
    public static Optional<LordArmy> of(MinecraftServer server, UUID city) {
        for (LordArmy a : all(server)) if (a.has(city)) return Optional.of(a);
        return Optional.empty();
    }

    /** How many others are with a lord in an army on the march: 0 for one in none, or who still waits for theirs. */
    static int joined(MinecraftServer server, UUID city) {
        for (LordArmy a : all(server)) if (a.marching() && (a.leader().equals(city) || a.isJoined(city))) return a.joined().size();
        return 0;
    }

    private static Optional<Roamer> lord(Roamers.Work w, UUID city) {
        return w.out.values().stream().filter(r -> r.lord() && r.city().equals(city) && !Roamers.leaderless(w.server, r)).findFirst();
    }

    /** How many troops a lord sets out with. */
    private static int full(MinecraftServer server, RivalCity home) {
        return Roamers.full(server, home);
    }

    // ---- what a lord in an army does --------------------------------------------------------------------------------

    /**
     * A lord who has joined an army, as this step leaves them: beside the leader, about what the leader is about, and eating from
     * the leader's stores. Null for anyone else, who decides for themselves.
     */
    @javax.annotation.Nullable
    static Roamer led(Roamers.Work w, Roamer r) {
        LordArmy a = of(w.server, r.city()).filter(x -> x.isJoined(r.city())).orElse(null);
        Roamer leader = a == null ? null : lord(w, a.leader()).orElse(null);
        if (leader == null) return null;
        int n = a.joined().indexOf(r.city()) + 1;
        double back = 5 * n, dx = leader.purpose().x() - leader.x(), dz = leader.purpose().z() - leader.z(), far = Math.max(0.01, Math.hypot(dx, dz));
        return r.at(leader.x() - dx / far * back, leader.z() - dz / far * back).with(leader.purpose()).withFood(Math.max(r.food(), leader.food()));
    }

    /**
     * What a lord in an army may want. Whoever gathers one waits at its place and changes their mind for nothing. Marching, they
     * weigh only sieges, defences and food, less the lower the cohesion. One called and not yet there follows before all else.
     */
    static List<Want> narrow(Roamers.Work w, Roamer r, List<Want> wants) {
        LordArmy a = of(w.server, r.city()).orElse(null);
        if (a == null) return wants;
        if (a.leader().equals(r.city())) {
            if (!a.marching()) {
                RivalCity place = w.city(a.place()).orElse(null);
                if (place == null) return wants;
                double[] g = Roamers.gate(place, r.x(), r.z());
                return List.of(new Want(Goal.MUSTER, place.id(), g[0], g[1], 100));
            }
            double will = ArmyRules.will(a.cohesion());
            List<Want> out = new ArrayList<>();
            for (Want x : wants) {
                // An army defends a city, never anything smaller.
                if (x.goal() == Goal.BESIEGE || x.goal() == Goal.DEFEND && w.city(x.target()).isPresent()) out.add(new Want(x.goal(), x.target(), x.x(), x.z(), x.worth() * will));
                else if (x.goal() == Goal.SUPPLY) out.add(x);
            }
            return out;
        }
        Roamer leader = lord(w, a.leader()).orElse(null);
        RivalCity home = w.city(r.city()).orElse(null);
        if (leader == null || home == null || a.isJoined(r.city())) return wants;
        List<Want> out = new ArrayList<>(wants);
        boolean fit = ArmyRules.fit(r.roster().size(), full(w.server, home), r.food(), ArmyRules.FED);
        out.add(new Want(Goal.FOLLOW, leader.id(), leader.x(), leader.z(), fit ? ArmyRules.FOLLOWS : ArmyRules.SHORT));
        return out;
    }

    /**
     * For the leader of a marching army, the strength of those called who are still on the way: a siege is weighed with everybody,
     * not only with those beside them. Less what a friend that near already counts for ({@link RoamRules#beside}). 0 for anyone else.
     */
    static double coming(Roamers.Work w, Roamer r) {
        LordArmy a = of(w.server, r.city()).filter(x -> x.leader().equals(r.city()) && x.marching()).orElse(null);
        if (a == null) return 0;
        double sum = 0;
        for (UUID city : a.called()) {
            Roamer o = a.isJoined(city) ? null : lord(w, city).orElse(null);
            if (o != null && !o.inside(w.now) && o.dim().equals(r.dim())) sum += Roamers.strength(w.server, o) * (1 - RoamRules.beside(o.from(r.x(), r.z())));
        }
        return sum;
    }

    // ---- each step --------------------------------------------------------------------------------------------------

    /** The most lords that weigh gathering an army in one step: each looks at every enemy city. */
    private static final int WEIGH = 1;

    /** Every army goes on, and a few lords weigh gathering a new one. */
    static void step(Roamers.Work w, boolean look) {
        MinecraftServer server = w.server;
        List<LordArmy> armies = new ArrayList<>();
        for (LordArmy was : all(server)) {
            LordArmy next = step(w, was, look);
            if (next != null) armies.add(next);
            else ended(w, was);
        }
        int weighed = 0;
        if (RealmWars.enabled() && !SharedTestWorld.is(server)) // on the test server only a test gathers one
            for (Roamer r : List.copyOf(w.out.values())) {
                if (!r.lord() || Roamers.leaderless(server, r) || w.now - WEIGHED.get().getOrDefault(r.city(), -ArmyRules.WEIGHS) < ArmyRules.WEIGHS) continue;
                if (weighed++ >= WEIGH) break;
                WEIGHED.get().put(r.city(), w.now);
                weigh(w, r, armies, server.overworld().getRandom().nextDouble()).ifPresent(armies::add);
            }
        Data.get(server).update(l -> l.equals(armies) ? l : List.copyOf(armies));
    }

    /** One army; null once it is over. */
    @javax.annotation.Nullable
    private static LordArmy step(Roamers.Work w, LordArmy was, boolean look) {
        MinecraftServer server = w.server;
        Roamer leader = lord(w, was.leader()).orElse(null);
        RivalCity home = w.city(was.leader()).orElse(null);
        if (leader == null || home == null || Leaders.hiding(server, was.leader())) return null; // beaten, home, or gone
        LordArmy a = was;
        for (UUID city : was.called()) {
            Roamer r = lord(w, city).orElse(null);
            if (r == null || !Civilizations.together(server, was.leader(), city)) a = a.without(city);
            else if (!a.isJoined(city) && !r.inside(w.now) && !leader.inside(w.now) && r.dim().equals(leader.dim()) && r.from(leader.x(), leader.z()) <= 2 * RoamRules.CATCH) a = a.join(city);
        }
        if (a.called().isEmpty()) return null;
        if (!RealmWars.atWar(server, was.leader())) return null; // peace
        List<Roamer> with = new ArrayList<>(List.of(leader));
        for (UUID city : a.joined()) lord(w, city).ifPresent(with::add);
        // Each day takes something off its cohesion; more than half of it starving ends it.
        if (a.day() != w.day) {
            int starving = (int) with.stream().skip(1).filter(r -> r.food() <= 0).count(), handfuls = (int) with.stream().skip(1).filter(r -> r.roster().size() <= ArmyRules.HANDFUL).count();
            a = a.cohesion(a.cohesion() - ArmyRules.fall(a.joined().size(), starving, handfuls), w.day);
        }
        // Once it has fallen to half, sway holds it together.
        if (look && a.cohesion() < ClanRules.HALF && w.now / ArmyRules.HOUR != (w.now - RoamRules.LOOK) / ArmyRules.HOUR) {
            double cost = ClanRules.holds(with.stream().skip(1).mapToDouble(r -> calls(w, leader, r)).sum(), a.cohesion());
            if (server.overworld().getRandom().nextDouble() < ClanRules.pays(Clans.standing(server, a.leader()).sway(), cost, leader.purpose().goal() == Goal.BESIEGE)) {
                Clans.gains(server, Map.of(a.leader(), new dev.primordia.core.civ.clan.Standing(0, -cost)));
                dev.primordia.neoforge.civ.rival.RealmBench.note("an army is held together, for sway", cost);
                a = a.cohesion(ArmyRules.COHESION, w.day);
            }
        }
        if (ArmyRules.starves((int) with.stream().filter(r -> r.food() <= 0).count(), with.size())) return null;
        boolean besieging = leader.purpose().goal() == Goal.BESIEGE && w.city(leader.purpose().target()).filter(c -> LordSieges.before(server, leader, c)).isPresent();
        if (ArmyRules.breaks(a.cohesion(), besieging)) return null;
        if (!a.marching()) {
            RivalCity place = w.city(a.place()).orElse(home);
            if (a.clock() == 0 && leader.from(place.x(), place.z()) <= Math.max(Roamers.out(place) + 2 * RoamRules.THERE, ArmyRules.NEAR * w.gap)) a = a.clock(w.now);
            // Ours: waiting at a city of their own, they are fed from it. Theirs carry weeks of food, ours three days.
            if (a.clock() != 0 && leader.food() < RoamRules.FOOD) w.out.put(leader.id(), leader.withFood(RoamRules.FOOD));
            if (a.clock() != 0 && look) {
                double all = Roamers.strength(server, leader), joined = all;
                for (UUID city : a.called()) {
                    double s = lord(w, city).map(r -> Roamers.strength(server, r)).orElse(0.0);
                    all += s;
                    if (a.isJoined(city)) joined += s;
                }
                if (ArmyRules.setsOut(joined, all, w.now - a.clock())) {
                    a = a.march();
                    tell(server, List.of(a.leader(), a.target()), "civ.lord_army.marches", ChatFormatting.RED, Roamers.who(server, leader), w.city(a.target()).map(RivalCity::name).orElse("?"));
                }
            }
            return a;
        }
        if (dev.primordia.neoforge.civ.rival.RealmBench.asked() && !a.joined().isEmpty()) dev.primordia.neoforge.civ.rival.RealmBench.note("an army on the march, " + (besieging ? "at its siege" : leader.inside(w.now) ? "in a city" : leader.purpose().goal().name().toLowerCase(java.util.Locale.ROOT)), 1);
        // Marching, it needs something worth its while: with nothing, it breaks up.
        if (look && !leader.inside(w.now)) {
            double best = narrow(w, leader, Roamers.wants(w, leader, home)).stream().filter(x -> x.goal() != Goal.SUPPLY).mapToDouble(x -> x.worth() * (leader.purpose().same(x.goal(), x.target()) ? RoamRules.KEEPS : 1)).max().orElse(0);
            if (best < ArmyRules.FLOOR) return null;
        }
        return a;
    }

    /** An army is over: the towns that know its side hear, its lords think for themselves again, and its leader gathers no other for a while. */
    private static void ended(Roamers.Work w, LordArmy a) {
        RESTS.get().put(a.leader(), w.day);
        tell(w.server, List.of(a.leader()), "civ.lord_army.ended", ChatFormatting.GRAY, Leaders.name(w.server, a.leader()), w.city(a.leader()).map(c -> Clans.of(w.server, c)).orElse("?"));
    }

    /**
     * A lord weighs gathering an army: the best city to besiege with everyone they could call, against going for it alone.
     *
     * @param roll 0 to 1, by chance
     */
    private static Optional<LordArmy> weigh(Roamers.Work w, Roamer r, List<LordArmy> armies, double roll) {
        MinecraftServer server = w.server;
        RivalCity home = w.city(r.city()).orElse(null);
        if (home == null || r.inside(w.now) || !RealmWars.atWar(server, home.id()) || armies.stream().anyMatch(a -> a.has(r.city())) || Leaders.hiding(server, r.city())
                || w.day - RESTS.get().getOrDefault(r.city(), -100L) < ArmyRules.RESTS || r.purpose().goal() == Goal.BESIEGE || r.purpose().goal() == Goal.FLEE
                || !ArmyRules.fit(r.roster().size(), full(server, home), r.food(), ArmyRules.FED)) return Optional.empty();
        List<Roamer> could = callable(w, r, home, armies);
        if (could.isEmpty()) return Optional.empty();
        double sway = Clans.standing(server, r.city()).sway();
        dev.primordia.neoforge.civ.rival.RealmBench.note(heard(server, r.city()) ? "a lord could gather an army" : "a lord has too little sway for an army", sway);
        if (!heard(server, r.city())) return Optional.empty();
        double own = Roamers.strength(server, r), all = own;
        for (Roamer o : could) all += Roamers.strength(server, o);
        RivalCity best = null;
        double worth = 0, alone = 0;
        List<UUID> lands = Roamers.lands(server, home.id());
        for (RivalCity c : RivalCityData.get(server).places()) {
            if (!c.dim().equals(r.dim()) || !Roamers.stands(server, c) || !RivalActs.free(server, c.id()) || !RealmWars.atWar(server, home.id(), c.id()) || c.distanceTo(home.x(), home.z()) > RivalCityData.get(server).rings().wide(RoamRules.REACH)
                    || !LordSieges.may(server, home, c)) continue;
            double against = LordSieges.against(w, c), near = RoamRules.near(RoamRules.far(r.from(c.x(), c.z()), w.gap)), filled = (double) r.roster().size() / Math.max(1, full(server, home));
            double taste = w.targets.siege(home, c, lands);
            double with = taste * LordSiegeRules.worth(all, against, c.level(), near, false, false, filled, 1);
            if (with > worth) {
                worth = with;
                best = c;
                alone = taste * LordSiegeRules.worth(own, against, c.level(), near, false, false, filled, (double) r.food() / RoamRules.FED);
            }
        }
        if (best == null || !ArmyRules.gathers(worth, alone, roll)) return Optional.empty();
        return Optional.of(gather(w, r, home, best, could));
    }

    /** Whether a lord has sway enough to call others. */
    public static boolean heard(MinecraftServer server, UUID lord) {
        return Clans.standing(server, lord).sway() > ClanRules.NEEDS;
    }

    /** What calling a lord costs whoever calls. */
    private static double calls(Roamers.Work w, Roamer r, Roamer o) {
        int full = w.city(o.city()).map(c -> full(w.server, c)).orElse(1);
        return ClanRules.calls(Roamers.strength(w.server, o), (double) o.roster().size() / Math.max(1, full), o.from(r.x(), r.z()) / (ACROSS * w.gap), Clans.luck(o.city()));
    }

    /** The map is about so many gaps between cities from corner to corner. */
    private static final double ACROSS = 10;

    /** The lords of their side a lord could call, those worth most for their price first: in no army, not fighting or besieging, full and fed enough, and near enough. */
    private static List<Roamer> callable(Roamers.Work w, Roamer r, RivalCity home, List<LordArmy> armies) {
        MinecraftServer server = w.server;
        List<UUID> realm = Roamers.realm(server, home.id());
        List<Roamer> lords = w.out.values().stream().filter(o -> o.lord() && !Roamers.leaderless(server, o) && Roamers.ours(server, realm, o)).toList();
        int inArmies = (int) lords.stream().filter(o -> armies.stream().anyMatch(a -> a.has(o.city()))).count();
        // Ours: with three lords or more, one stays behind while an enemy lord is making for a city of theirs.
        boolean threatened = lords.size() >= 3 && w.out.values().stream().anyMatch(o -> o.lord() && (o.purpose().goal() == Goal.RAID || o.purpose().goal() == Goal.BESIEGE) && Roamers.lands(server, home.id()).contains(o.purpose().target()));
        int room = Math.min(ArmyRules.room(lords.size(), inArmies), lords.size() - (threatened ? 1 : 0)) - 1; // the leader is one of them
        return lords.stream().filter(o -> !o.id().equals(r.id()) && !o.inside(w.now) && o.dim().equals(r.dim()) && armies.stream().noneMatch(a -> a.has(o.city())) && !Leaders.hiding(server, o.city())
                        && o.purpose().goal() != Goal.BESIEGE && o.purpose().goal() != Goal.FLEE && o.from(r.x(), r.z()) <= ArmyRules.REACH * w.gap
                        && w.city(o.city()).filter(c -> ArmyRules.fit(o.roster().size(), full(server, c), o.food(), ArmyRules.FED)).isPresent())
                .sorted(Comparator.comparingDouble((Roamer o) -> Roamers.strength(server, o) * o.roster().fit(w.day) / Math.max(1, o.roster().size()) / (calls(w, r, o) + 0.1)).reversed()).limit(Math.max(0, room)).toList();
    }

    /** The army is called: it gathers at the city of their side nearest the target that is far enough from it, or at the leader's own. */
    private static LordArmy gather(Roamers.Work w, Roamer r, RivalCity home, RivalCity target, List<Roamer> called) {
        MinecraftServer server = w.server;
        double cost = called.stream().mapToDouble(o -> calls(w, r, o)).sum();
        Clans.gains(server, Map.of(r.city(), new dev.primordia.core.civ.clan.Standing(0, -cost)));
        dev.primordia.neoforge.civ.rival.RealmBench.note("an army is called, for sway", cost);
        RivalCity place = Roamers.realm(server, home.id()).stream().map(w::city).flatMap(Optional::stream)
                .filter(c -> Roamers.stands(server, c) && c.dim().equals(target.dim()) && LordSieges.on(server, c.id()).isEmpty() && c.distanceTo(target.x(), target.z()) >= ArmyRules.APART * w.gap)
                .min(Comparator.comparingDouble(c -> c.distanceTo(target.x(), target.z()))).orElse(home);
        tell(server, List.of(home.id(), target.id()), "civ.lord_army.gathers", ChatFormatting.RED, Roamers.who(server, r), place.name(), target.name());
        return new LordArmy(home.id(), called.stream().map(Roamer::city).toList(), List.of(), target.id(), place.id(), w.now, 0, false, ArmyRules.COHESION, w.day);
    }

    /** Whoever went by one id goes by another ({@link Clans}). */
    static void renamed(MinecraftServer server, UUID was, UUID now) {
        Data.get(server).update(l -> l.stream().noneMatch(a -> a.has(was)) ? l : l.stream().map(a -> a.renamed(was, now)).toList());
    }

    /** News for the towns that have met any of these cities, once each. */
    private static void tell(MinecraftServer server, java.util.Collection<UUID> cities, String key, ChatFormatting colour, Object... args) {
        Set<UUID> heard = new HashSet<>();
        for (UUID city : cities)
            for (var t : RivalActs.townsKnowing(server, city)) if (heard.add(t.id())) RivalActs.tell(server, t, Notify.text(key, args).withStyle(colour));
    }

    // ---- for tests and the Test menu --------------------------------------------------------------------------------

    /** A lord gathers an army against a city now, calling every lord of their side who is on the roads. Empty if they have nobody to call. */
    public static Optional<LordArmy> forTestsGather(MinecraftServer server, UUID leader, UUID target) {
        Roamers.Work w = new Roamers.Work(server);
        Roamer r = lord(w, leader).orElse(null);
        RivalCity home = w.city(leader).orElse(null), aim = w.city(target).orElse(null);
        if (r == null || home == null || aim == null) return Optional.empty();
        List<Roamer> called = w.out.values().stream().filter(o -> o.lord() && !o.id().equals(r.id()) && Roamers.ours(server, Roamers.realm(server, leader), o)).toList();
        if (called.isEmpty()) return Optional.empty();
        LordArmy a = gather(w, r, home, aim, called);
        Data.get(server).update(l -> {
            List<LordArmy> now = new ArrayList<>(l);
            now.removeIf(x -> x.has(leader));
            now.add(a);
            return List.copyOf(now);
        });
        return Optional.of(a);
    }

    /**
     * The Test menu: the lord of the city nearest a player gathers an army against the nearest city their side is at war with. Every
     * other lord of their side sets out from their own gate first, so that there is somebody to call.
     */
    public static Optional<String> forTestsNear(net.minecraft.server.level.ServerPlayer p) {
        MinecraftServer server = p.server;
        RivalCity[] two = RealmWars.forTestsNear(p, true).orElse(null);
        if (two == null) return Optional.empty();
        Roamers.Work w = new Roamers.Work(server);
        if (lord(w, two[0].id()).isEmpty()) Roamers.forTestsLord(server, two[0].id(), p.getX() + p.getLookAngle().x * 8, p.getZ() + p.getLookAngle().z * 8);
        for (UUID city : Roamers.realm(server, two[0].id())) {
            RivalCity c = w.city(city).filter(x -> Roamers.stands(server, x)).orElse(null);
            if (c != null && !city.equals(two[0].id()) && lord(w, city).isEmpty()) Roamers.forTestsLord(server, city, c.x() + Roamers.out(c) + 4, c.z());
        }
        return forTestsGather(server, two[0].id(), two[1].id()).map(a -> Leaders.name(server, a.leader()) + " of " + two[0].name() + " calls " + a.called().size() + " to an army at "
                + RivalCityData.get(server).get(a.place()).map(RivalCity::name).orElse("?") + ", against " + two[1].name());
    }

    /** The Test menu: everyone called to the army of the lord nearest a player stands with them now, and the wait is over. */
    public static Optional<String> forTestsJoin(net.minecraft.server.level.ServerPlayer p) {
        MinecraftServer server = p.server;
        Roamers.Work w = new Roamers.Work(server);
        LordArmy a = all(server).stream().min(Comparator.comparingDouble(x -> lord(w, x.leader()).map(r -> r.from(p.getX(), p.getZ())).orElse(Double.MAX_VALUE))).orElse(null);
        Roamer leader = a == null ? null : lord(w, a.leader()).orElse(null);
        if (leader == null) return Optional.empty();
        for (UUID city : a.called()) lord(w, city).ifPresent(r -> Roamers.forTestsPut(server, r.at(leader.x() + 6, leader.z())));
        LordArmy now = a;
        for (UUID city : a.called()) now = now.join(city);
        forTestsPut(server, now.clock(1));
        return Optional.of(now.joined().size() + " joined the army of " + Leaders.name(server, a.leader()) + ". It sets out when they next look, within 10 seconds");
    }

    public static double forTestsComing(MinecraftServer server, UUID leader) {
        Roamers.Work w = new Roamers.Work(server);
        return lord(w, leader).map(r -> coming(w, r)).orElse(0.0);
    }

    public static void forTestsPut(MinecraftServer server, LordArmy a) {
        Data.get(server).update(l -> {
            List<LordArmy> now = new ArrayList<>(l);
            now.removeIf(x -> x.leader().equals(a.leader()));
            now.add(a);
            return List.copyOf(now);
        });
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> cities) {
        Data.get(server).update(l -> l.stream().filter(a -> !cities.contains(a.leader()) && a.called().stream().noneMatch(cities::contains)).toList());
        cities.forEach(RESTS.get()::remove);
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        List<LordArmy> l = all(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(l::equals).isPresent();
    }
}

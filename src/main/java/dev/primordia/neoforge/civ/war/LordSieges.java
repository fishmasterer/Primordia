package dev.primordia.neoforge.civ.war;

import dev.primordia.core.util.Ids;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import java.util.Map;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.rival.Garrisons;
import dev.primordia.core.civ.clan.ClanRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.Deserters;
import dev.primordia.core.civ.roam.RoamRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.roam.Roamer.Purpose;
import dev.primordia.core.civ.war.BlockadeRules;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.core.civ.war.LordSiegeRules;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.SiegeBodies;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.civ.war.WoundTuning;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.rival.FreeCities;
import dev.primordia.neoforge.civ.rival.RealmBench;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rival lords who besiege an enemy city (docs/sieges.md, "Lords who besiege", rules in {@link LordSiegeRules}). A camp is a few numbers:
 * what it builds, how far it is and what its catapults did to the walls. It stands for as long as a lord of its side does before the
 * city, and nobody has to be near. A city a player's town holds is never besieged, and neither is one that a player besieges.
 */
public final class LordSieges {
    private LordSieges() {}

    /**
     * @param city  the city that is besieged, and {@code by} the city of the lord who began it
     * @param plan  what the camp builds, one after another
     * @param built how much stands: 0 for nothing yet, 1 for the camp, and one more for each engine of the plan
     * @param work  ticks of work on the next
     * @param stood ticks since it began, in which somebody was on
     * @param walls the share of the walls its catapults have broken, 1 when they are open
     */
    public record Camp(UUID city, UUID by, List<CampWork> plan, int built, int work, int stood, double walls) {
        public Camp {
            // Lords' camps made rams once: what a camp from then still has of them is gone, and whatever it was making comes next.
            int of = plan.size(), made = Math.max(0, built - 1);
            if (plan.stream().anyMatch(CampWork::old)) {
                if (made < of && plan.get(made).old()) work = 0;
                built -= (int) plan.subList(0, Math.min(made, of)).stream().filter(CampWork::old).count();
                plan = plan.stream().filter(w -> !w.old()).toList();
                if (plan.isEmpty()) plan = List.of(CampWork.CATAPULT);
            }
            plan = List.copyOf(plan);
        }

        /** The engines that stand. */
        List<CampWork> engines() {
            return plan.subList(0, Math.max(0, Math.min(plan.size(), built - 1)));
        }

        int count(CampWork kind) {
            return (int) engines().stream().filter(kind::equals).count();
        }

        /** Ticks what it works on takes in all; 0 once everything stands. */
        int takes() {
            return built == 0 ? LordSiegeRules.camp() : built > plan.size() ? 0 : LordSiegeRules.takes(plan.get(built - 1));
        }

        /** After so many ticks more. */
        Camp later(int ticks) {
            int all = takes();
            boolean done = all > 0 && work + ticks >= all;
            return new Camp(city, by, plan, done ? built + 1 : built, done || all == 0 ? 0 : work + ticks, stood + ticks, walls);
        }

        /** The same, by whoever goes by another id since. */
        Camp renamed(java.util.Map<UUID, UUID> now) {
            return now.containsKey(by) ? new Camp(city, now.get(by), plan, built, work, stood, walls) : this;
        }

        Camp withWalls(double lost) {
            return new Camp(city, by, plan, built, work, stood, lost);
        }
    }

    public static final class Data extends WorldStore<List<Camp>> {
        public static final String NAME = "primordia_lord_sieges";
        private static final Codec<Camp> CAMP = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("City").forGetter(Camp::city),
                WorldCodecs.UUID.fieldOf("By").forGetter(Camp::by),
                WorldCodecs.list(WorldCodecs.byId(CampWork::of, w -> w.id, "camp work")).fieldOf("Plan").forGetter(Camp::plan),
                WorldCodecs.field(Codec.INT, "Built", 0).forGetter(Camp::built),
                WorldCodecs.field(Codec.INT, "Work", 0).forGetter(Camp::work),
                WorldCodecs.field(Codec.INT, "Stood", 0).forGetter(Camp::stood),
                WorldCodecs.field(Codec.DOUBLE, "Walls", 0.0).forGetter(Camp::walls)
        ).apply(i, Camp::new));
        static final Codec<List<Camp>> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(CAMP, () -> SaveBackups.unreadable(NAME)), "Camps", List.<Camp>of()).forGetter(l -> l)
        ).apply(i, List::copyOf));
        public static final Kind<List<Camp>, Data> KIND = WorldStore.kind(NAME, SaveFormats.LORD_SIEGES, CODEC, List::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(List<Camp> l) {
            super(KIND, l);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    // ---- asking -----------------------------------------------------------------------------------------------------

    public static List<Camp> all(MinecraftServer server) {
        return Data.get(server).get();
    }

    /** The camp of rival lords before a city. */
    public static Optional<Camp> on(MinecraftServer server, UUID city) {
        for (Camp c : all(server)) if (c.city().equals(city)) return Optional.of(c);
        return Optional.empty();
    }

    /** Whether lords have let nothing into a city since the last dawn: their camp has stood for half a day or more. */
    static boolean shutIn(MinecraftServer server, UUID city) {
        return on(server, city).filter(c -> BlockadeRules.shutIn(c.stood(), 24000)).isPresent();
    }

    /** A dawn for a city that lords shut in: it ate from its own store, and once that is empty hunger wears its garrison down, as under a town's siege. */
    static void dayOver(MinecraftServer server, RivalCity c) {
        Camp camp = on(server, c.id()).orElse(null);
        if (camp == null || c.amount(Resource.FOOD) > 0) return;
        int weak = Sieges.starve(server, c, WorldClock.day(server));
        if (weak > 0) tell(server, List.of(c.id(), camp.by()), "civ.siege.starving", ChatFormatting.GOLD, c.name(), weak);
    }

    /** A city, and a side that gave up a siege of it. */
    private record Lifted(UUID city, UUID side) {}

    /** When it did: it doesn't come back for a day. Without this a lord between two cities went from one to the other and back, a siege begun and lifted each time. */
    private static final ServerScoped<Map<Lifted, Long>> LIFTED = ServerScoped.of(java.util.HashMap::new); // memory-only: after a restart they may come a day sooner

    /**
     * Whether a lord of {@code home} may besiege a city their side is at war with: one players hold only while that war goes on, not a rival side's last,
     * nor one that somebody else besieges, and only while their own side holds few enough ({@link LordSiegeRules#most}). From each other they take cities
     * only as far as rival nations round a town may grow ({@link dev.primordia.core.civ.rival.RivalGrowth}).
     */
    static boolean may(MinecraftServer server, RivalCity home, RivalCity c) {
        Long lifted = LIFTED.get().get(new Lifted(c.id(), RealmWars.side(server, home.id())));
        if (lifted != null && WorldClock.now(server) - lifted < LordSiegeRules.AGAIN) return false;
        if (!Roamers.foe(server, home, c) || !RealmWars.atWar(server, home.id(), c.id()) || Sieges.on(server, c.id()).filter(s -> !SiegeAllies.joint(server, home.id(), s)).isPresent() || FreeCities.is(server, c.id())
                || dev.primordia.neoforge.civ.rival.BigCityWorld.building(server, c)) return false;
        if (on(server, c.id()).filter(x -> !RealmWars.side(server, x.by()).equals(RealmWars.side(server, home.id()))).isPresent()) return false;
        if (c.castle()) return true; // it is nobody's last city, and makes no side bigger
        RivalCityData data = RivalCityData.get(server);
        if (!data.conquest(c.id()) && RivalActs.holder(server, c.id()).isEmpty() && RivalActs.yours(server, home.id()) > 0 && !RivalActs.mayTake(server, home.id(), c.id())) return false;
        int cities = (int) data.all().stream().filter(x -> data.onMap(x) && x.dim().equals(c.dim()) && data.conquest(x.id()) == data.conquest(c.id())).count();
        // A town's only city may fall: the town itself remains.
        return (RivalActs.holder(server, c.id()).isPresent() || Roamers.realm(server, c.id()).size() > 1) && Roamers.realm(server, home.id()).size() < LordSiegeRules.most(cities);
    }

    /** Everybody who defends a city: its troops at home who can fight, and its militia, who count for half. */
    private static double inside(MinecraftServer server, RivalCity c) {
        List<Squad> home = CityTroops.defenders(server, c, Integer.MAX_VALUE);
        return home.stream().mapToDouble(s -> s.rank().strength()).sum() + 0.5 * GuardRules.militia(home.size());
    }

    /** What stands against whoever besieges a city: those inside behind their walls, and lords of its side who are near. */
    static double against(Roamers.Work w, RivalCity c) {
        return LordSiegeRules.against(inside(w.server, c), wall(w.server, c), 1, near(w, c).stream().mapToDouble(o -> Roamers.strength(w.server, o)).sum() + parties(w.server, c));
    }

    /** For a city players hold: what their parties near it are worth, with players and captains. */
    private static double parties(MinecraftServer server, RivalCity c) {
        UUID side = RivalActs.holder(server, c.id()).map(t -> TownSides.id(server, t.id())).orElse(null);
        if (side == null) return 0;
        double sum = 0;
        for (dev.primordia.core.civ.war.Party p : Armies.all(server))
            if (c.dim().equals(p.dim()) && Math.hypot(p.x() - c.x(), p.z() - c.z()) <= c.reach() + RoamRules.DEFENDS && TownSides.id(server, p.town()).equals(side))
                sum += p.roster().strength(dev.primordia.neoforge.civ.war.Garrisons.day(server, p.town()));
        return sum;
    }

    private static List<Roamer> near(Roamers.Work w, RivalCity c) {
        List<UUID> realm = Roamers.realm(w.server, c.id());
        return w.out.values().stream().filter(o -> o.lord() && !o.inside(w.now) && o.dim().equals(c.dim()) && Roamers.ours(w.server, realm, o) && o.from(c.x(), c.z()) <= c.reach() + RoamRules.DEFENDS).toList();
    }

    private static int wall(MinecraftServer server, RivalCity c) {
        return switch (RivalCityWorld.wall(server, c)) {
            case NONE -> 0;
            case PALISADE -> 1;
            case STONE -> 2;
        };
    }

    /** Whether a lord has come to a city they are to besiege: outside its wall, or where they stand before its gate. */
    static boolean before(MinecraftServer server, Roamer r, RivalCity c) {
        if (Roamers.at(r, c)) return true;
        double[] post = LordCamps.post(server, c, r.x(), r.z());
        return r.from(post[0], post[1]) <= RoamRules.THERE;
    }

    /** The lords who stand before a city and besiege it, for the side of {@code by}. */
    private static List<Roamer> besiegers(Roamers.Work w, RivalCity c, UUID by) {
        return w.out.values().stream().filter(o -> o.lord() && !o.inside(w.now) && o.purpose().same(Goal.BESIEGE, c.id()) && o.dim().equals(c.dim()) && before(w.server, o, c)
                && RealmWars.side(w.server, o.city()).equals(RealmWars.side(w.server, by))).toList();
    }

    /** What the fit troops of some lords do by their bodies. */
    private static SiegeBodies bodies(MinecraftServer server, List<Roamer> lords, long day) {
        java.util.Map<Squad, Integer> fit = new java.util.LinkedHashMap<>();
        for (Roamer o : lords) for (Squad s : o.roster().stacks()) fit.merge(s, s.fit(day), Integer::sum);
        return Limbs.count(server, fit);
    }

    // ---- each step --------------------------------------------------------------------------------------------------

    /** Every camp goes on for {@link PartyRules#STEP} ticks; {@code look} if the lords also think again. */
    static void step(Roamers.Work w, boolean look) {
        MinecraftServer server = w.server;
        List<Camp> camps = new ArrayList<>(all(server));
        for (Roamer r : w.out.values()) {
            if (!r.lord() || r.inside(w.now) || r.purpose().goal() != Goal.BESIEGE || camps.stream().anyMatch(c -> c.city().equals(r.purpose().target()))) continue;
            RivalCity c = w.city(r.purpose().target()).orElse(null), home = w.city(r.city()).orElse(null);
            if (c == null || home == null || !before(server, r, c) || !may(server, home, c)) continue;
            camps.add(new Camp(c.id(), home.id(), LordSiegeRules.plan(server.overworld().getRandom().nextDouble(), bodies(server, List.of(r), w.day).squads() > 0), 0, 0, 0, 0));
            tell(server, List.of(c.id(), home.id()), "civ.lord_siege.begun", ChatFormatting.RED, Roamers.who(server, r), c.name());
            RivalActs.holder(server, c.id()).ifPresent(t -> RivalActs.tell(server, t, Notify.text("civ.lord_siege.yours", c.name()).withStyle(ChatFormatting.RED)));
        }
        for (Camp camp : List.copyOf(camps)) {
            camps.remove(camp);
            Camp next = step(w, camp.renamed(w.renamed), look);
            if (next != null) camps.add(next);
            else Sieges.fed(server, camp.city(), w.day); // its gates are open, and there is food again
        }
        camps.replaceAll(c -> c.renamed(w.renamed));
        Data.get(server).update(l -> l.equals(camps) ? l : List.copyOf(camps));
    }

    /** One camp; null once it is gone. */
    @javax.annotation.Nullable
    private static Camp step(Roamers.Work w, Camp was, boolean look) {
        MinecraftServer server = w.server;
        RivalCity c = w.city(was.city()).orElse(null), by = w.city(was.by()).orElse(null);
        if (c == null || by == null || !may(server, by, c)) {
            STORMS.get().remove(was.city());
            return null;
        }
        List<Roamer> lords = besiegers(w, c, by.id());
        if (lords.isEmpty()) {
            STORMS.get().remove(c.id());
            tell(server, List.of(c.id(), by.id()), "civ.lord_siege.lifted", ChatFormatting.GRAY, c.name());
            RealmBench.note("siege given up, after days", was.stood() / 24000.0);
            LIFTED.get().put(new Lifted(c.id(), RealmWars.side(server, by.id())), WorldClock.now(server));
            return null;
        }
        if (SiegeAllies.fighting(c.id())) return was; // their troops are in a town's assault: nothing is weighed or built meanwhile
        if (lords.stream().anyMatch(o -> dev.primordia.neoforge.civ.field.LordMeetings.inBattle(o.id()))) return was; // nor while a player fights them on a field
        Storm on = STORMS.get().get(c.id());
        if (on != null) return HELD.get().contains(c.id()) ? was : storm(w, was, on, c, by, lords);
        Camp camp = was.later(PartyRules.STEP);
        int stones = camp.count(CampWork.CATAPULT) * BlockadeRules.stones(was.stood(), camp.stood());
        if (stones > 0) LordCamps.fires(c.id(), stones);
        for (int i = stones; i > 0; i--)
            camp = camp.withWalls(BlockadeRules.struckWalls(camp.walls(), wall(server, c) == 2));
        if (!look) return camp;
        RandomSource luck = server.overworld().getRandom();
        double own = lords.stream().mapToDouble(o -> Roamers.strength(server, o)).sum(), inside = inside(server, c);
        List<Squad> home = CityTroops.defenders(server, c, Integer.MAX_VALUE);
        int many = lords.stream().mapToInt(o -> Roamers.number(server, o)).sum();
        if (BlockadeRules.sally(home.size(), inside, own, false)) {
            UnseenFight fight = UnseenFight.of(inside, own, home.size(), many, luck.nextDouble());
            RealmBench.note("sally " + (fight.won() ? "won" : "lost"), inside / Math.max(0.01, own));
            fell(w, c, by, home, fight.own());
            Map<UUID, List<Squad>> gone = new java.util.HashMap<>();
            lose(w, c, lords, fight.foes(), fight.won(), gone);
            if (fight.won()) Roamers.deserted(w, lords, gone, fight.foes(), false);
            if (!fight.won()) return camp;
            tell(server, List.of(c.id(), by.id()), "civ.lord_siege.sally", ChatFormatting.GREEN, c.name());
            return null;
        }
        SiegeBodies can = bodies(server, lords, w.day);
        int towers = camp.count(CampWork.TOWER), wall = wall(server, c);
        double advantage = LordSiegeRules.advantage(wall, camp.walls() >= 1 || wall == 0, can, towers, camp.count(CampWork.CATAPULT));
        double odds = LordSiegeRules.odds(own, inside, advantage, camp.stood() / 24000.0, can.squads() > 0, towers > 0 || can.parties() > 0);
        if (HELD.get().contains(c.id()) || luck.nextDouble() >= LordSiegeRules.storms(odds, camp.engines().size() + (camp.built() > 0 ? can.squads() + can.parties() : 0), camp.takes() == 0 ? 0 : (double) camp.work() / camp.takes(), !home.isEmpty())) return camp;
        int militia = GuardRules.militia(home.size());
        Storm begins = new Storm(LordSiegeRules.ratio(many, own / Math.max(1, many), home.size() + militia, inside / Math.max(1, home.size() + militia)), many, home.size(), militia, advantage, new java.util.HashMap<>());
        STORMS.get().put(c.id(), begins);
        tell(server, List.of(c.id(), by.id()), "civ.lord_siege.storms", ChatFormatting.RED, Roamers.who(server, lords.get(0)), c.name());
        return storm(w, camp, begins, c, by, lords);
    }

    // ---- the assault ------------------------------------------------------------------------------------------------

    /**
     * An assault that goes on, a round at every step.
     *
     * @param first   the besiegers' strength over the defenders' as it began
     * @param many    how many they were, and {@code troops} the city's
     * @param militia how many of the militia still fight
     * @param gone    whom each lord has lost for good in it
     */
    record Storm(double first, int many, int troops, int militia, double advantage, Map<UUID, List<Squad>> gone) {}

    private static final ServerScoped<Map<UUID, Storm>> STORMS = ServerScoped.of(java.util.HashMap::new); // memory-only: who fell is written down as they fall; after a restart they form up again

    /** The assault on a city, while it is fought. */
    static Optional<Storm> storm(UUID city) {
        return Optional.ofNullable(STORMS.get().get(city));
    }

    /** A town storms the city with them: their own assault, if one goes on, is that one from now on. */
    static void stormOff(UUID city) {
        STORMS.get().remove(city);
    }

    /** The lords before a city have won it in a town's assault (SiegeAllies). */
    static void takenWith(MinecraftServer server, UUID city, UUID by) {
        Roamers.Work w = new Roamers.Work(server);
        RivalCity c = w.city(city).orElse(null), home = w.city(by).orElse(null);
        if (c == null || home == null) return;
        STORMS.get().remove(city);
        LordCamps.taken(city);
        take(w, c, home, besiegers(w, c, by));
        w.keep();
    }

    /** Whether a lord is in the thick of an assault: they think of nothing else until it is over. */
    static boolean storms(Roamer r) {
        return r.purpose().goal() == Goal.BESIEGE && STORMS.get().containsKey(r.purpose().target());
    }

    /** One round of it; null once the city is taken. */
    @javax.annotation.Nullable
    private static Camp storm(Roamers.Work w, Camp camp, Storm s, RivalCity c, RivalCity by, List<Roamer> lords) {
        MinecraftServer server = w.server;
        RandomSource luck = server.overworld().getRandom();
        List<Squad> home = CityTroops.defenders(server, c, Integer.MAX_VALUE);
        int many = lords.stream().mapToInt(o -> Roamers.number(server, o)).sum(), defend = home.size() + s.militia();
        double own = lords.stream().mapToDouble(o -> Roamers.strength(server, o)).sum() / Math.max(1, many);
        double theirs = (home.stream().mapToDouble(x -> x.rank().strength()).sum() + 0.5 * s.militia()) / Math.max(1, defend);
        if (defend > 0 && (many == 0 || LordSiegeRules.givesUp(s.first(), many, own, defend, theirs))) {
            STORMS.get().remove(c.id());
            RealmBench.note("storm beaten off" + (c.castle() ? " (castle)" : " (city)"), (double) s.many() / Math.max(1, s.troops()));
            tell(server, List.of(c.id(), by.id()), "civ.lord_siege.held", ChatFormatting.GRAY, c.name(), s.many() - many);
            Roamers.deserted(w, lords, s.gone(), s.many() - many, false);
            return camp;
        }
        if (defend > 0) {
            LordSiegeRules.Round r = LordSiegeRules.round(many, own, defend, theirs, s.advantage(), new java.util.Random(luck.nextLong()));
            // Whoever falls inside is one of the militia as often as they are many. They go home when it is over: only the city's troops are lost.
            int militia = 0;
            for (int i = 0; i < r.defenders(); i++) if (luck.nextInt(defend - i) < s.militia() - militia) militia++;
            fell(w, c, by, home, r.defenders() - militia);
            lose(w, c, lords, r.attackers(), false, s.gone());
            if (lords.stream().noneMatch(o -> w.out.containsKey(o.id()))) Roamers.deserted(w, lords, s.gone(), s.many() - many + r.attackers(), false); // too few are left to go on
            s = new Storm(s.first(), s.many(), s.troops(), s.militia() - militia, s.advantage(), s.gone());
            STORMS.get().put(c.id(), s);
            LordCamps.fell(c.id(), r, many, defend);
            if (r.defenders() < defend || many <= r.attackers()) return camp;
        }
        STORMS.get().remove(c.id());
        RealmBench.note("storm won" + (c.castle() ? " (castle)" : " (city)"), (double) s.many() / Math.max(1, s.troops()));
        LordCamps.taken(c.id());
        List<Roamer> won = lords.stream().map(o -> w.out.get(o.id())).filter(java.util.Objects::nonNull).toList();
        int stand = won.stream().mapToInt(o -> o.roster().size()).sum(), able = won.stream().mapToInt(o -> Roamers.number(server, o)).sum();
        // Whoever stormed it is known for it.
        double held = s.troops() + 0.5 * s.militia();
        int tribes = dev.primordia.neoforge.tribe.Villages.of(server, c.id()).size();
        Clans.won(server, won, ClanRules.Fight.ASSAULT, held * s.advantage(), Math.max(1, s.many()), (c.castle() ? ClanRules.CASTLE : ClanRules.CITY) + ClanRules.TRIBE * tribes);
        take(w, c, by, won);
        int go = won.stream().map(o -> w.out.get(o.id())).filter(java.util.Objects::nonNull).mapToInt(o -> o.roster().size()).sum();
        tell(server, List.of(c.id(), by.id()), "civ.lord_siege.cost", ChatFormatting.GRAY, Math.max(0, s.many() - able), s.many(), c.name(), Math.max(0, stand - go));
        return null;
    }

    /** So many of a city's troops fall, chosen by chance: some of them dead, the others hurt. */
    private static void fell(Roamers.Work w, RivalCity c, RivalCity by, List<Squad> home, int n) {
        List<Squad> left = new ArrayList<>(home);
        java.util.Collections.shuffle(left, new java.util.Random(w.server.overworld().getRandom().nextLong()));
        for (Squad s : left.subList(0, Math.min(n, left.size())))
            CityTroops.fell(w.server, c.id(), s.id(), w.server.overworld().getRandom().nextDouble() < WoundTuning.now().diesAtHome(s.rank().tier(), false), w.day + 1);
        RealmWars.count(w.server, c.id(), by.id(), Math.min(n, left.size()), 0, 0);
    }

    /**
     * So many of the besiegers fall, from each lord's troops by their number. {@code run} if they are beaten off: they make for home, and one
     * with a handful left is off the roads. Who is in no roster any more goes to {@code gone}: if the fight is lost, some of them have run for good.
     */
    private static void lose(Roamers.Work w, RivalCity c, List<Roamer> lords, int n, boolean run, Map<UUID, List<Squad>> gone) {
        int all = lords.stream().mapToInt(o -> o.roster().fit(w.day)).sum(), left = n;
        for (Roamer o : lords) {
            int falls = Math.min(left, (int) Math.ceil((double) n * o.roster().fit(w.day) / Math.max(1, all)));
            left -= falls;
            Roster now = Roamers.fall(w.server, o.roster(), falls, w.day);
            gone.computeIfAbsent(o.id(), k -> new ArrayList<>()).addAll(Deserters.gone(o.roster(), now));
            RealmWars.count(w.server, o.city(), c.id(), o.roster().fit(w.day) - now.fit(w.day), 0, 0);
            if (now.fit(w.day) < RoamRules.BROKEN) {
                w.home(o.with(now));
            } else {
                RivalCity home = w.city(o.city()).orElse(null);
                w.out.put(o.id(), run && home != null ? o.with(now).with(new Purpose(Goal.HOME, home.id(), home.x() + 0.5, home.z() + 0.5, w.now)) : o.with(now));
            }
        }
    }

    // ---- the city is theirs -----------------------------------------------------------------------------------------

    /** The city falls: whoever was in its garrison is gone, its side has lost it, the lords take what they will and leave troops there. */
    private static void take(Roamers.Work w, RivalCity c, RivalCity by, List<Roamer> lords) {
        MinecraftServer server = w.server;
        RivalCityData data = RivalCityData.get(server);
        RealmWars.count(server, c.id(), by.id(), 0, 1, 0);
        RivalCity theirs = Clans.real(server, by); // what they take goes to their ruler, if their lord has no city
        Optional<UUID> from = dev.primordia.neoforge.civ.rival.Civilizations.of(server, c.id()).map(dev.primordia.core.civ.rival.Civilization::id);
        HeldRules.Spoils how = LordSiegeRules.spoils(c.species().equals(by.species()), dev.primordia.core.civ.roam.TargetRules.mercy(by.trait()), server.overworld().getRandom().nextDouble());
        for (Resource r : Resource.values()) {
            long n = RivalCities.takeStock(server, c.id(), r, how.of(c.amount(r)));
            if (n > 0) RivalCities.payStock(server, theirs.id(), r, n);
        }
        w.out.values().removeIf(o -> o.guards() && o.city().equals(c.id()));
        w.rested.put(c.id(), w.day);
        Optional<UUID> held = RivalActs.holder(server, c.id()).map(dev.primordia.core.civ.Town::id);
        // A city players held is theirs no more.
        RivalActs.holder(server, c.id()).ifPresent(t -> {
            // Those of its garrison who are left are the lord's city's to keep, until they are bought back or let go.
            CityCaptives.taken(server, by, t, c, data.get(c.id()).map(x -> x.roster().garrison()).orElse(List.of()));
            RivalCities.leave(server, c.id(), t.id(), 0, "taken by " + by.name(), dev.primordia.neoforge.civ.rival.Races.nation(server, by.id()), dev.primordia.core.civ.rival.Bar.FORCE);
            RivalActs.tell(server, t, Notify.text("civ.lord_siege.lost", c.name(), lords.isEmpty() ? net.minecraft.network.chat.Component.literal(by.name()) : Roamers.who(server, lords.get(0))).withStyle(ChatFormatting.RED));
        });
        SiegeAllies.takenByLords(server, c, by); // a town that besieged it beside them goes home
        RivalCity now = data.get(c.id()).orElseThrow();
        if (how.levels > 0 && !c.castle()) now = now.grown(Math.max(1, now.level() - how.levels), now.citizens(), now.buildings(), now.stock());
        now = now.withGarrison(Garrisons.of(now, Roster.NONE, w.day)).beaten(w.day);
        data.put(now);
        for (Roamer o : lords) w.out.put(o.id(), leave(server, o, c.id(), o.roster().size()).with(new Purpose(Goal.HOME, by.id(), by.x() + 0.5, by.z() + 0.5, w.now)));
        if (c.castle()) {
            // It is theirs, or their ruler's, until the lords of their side have voted.
            data.setLord(c.id(), theirs.id());
            RivalCity lord = theirs;
            Clans.votes(server, c.id(), by.id());
            tell(server, List.of(c.id(), by.id()), "civ.lord_siege.castle", ChatFormatting.RED, RealmWars.name(server, RealmWars.side(server, by.id())), c.name(), lord.name());
            return;
        }
        List<UUID> heard = List.of(c.id(), by.id());
        UUID was = RealmWars.side(server, by.id());
        RivalActs.takenByLords(server, theirs, now, held, how);
        if (held.isEmpty()) Clans.taken(w, c.id(), from, by.id());
        // The lord of a city that is lost and who leads it no more has nobody to go home to.
        w.out.values().removeIf(o -> o.lord() && o.city().equals(c.id()) && Roamers.leaderless(server, o));
        RealmWars.renamed(server, was, RealmWars.side(server, by.id()));
        String side = RealmWars.name(server, RealmWars.side(server, by.id()));
        tell(server, heard, "civ.lord_siege.taken." + how.key(), ChatFormatting.RED, side, c.name());
    }

    /** A lord leaves troops in a city of their side's ({@link LordSiegeRules#leaves}), the least trained of theirs. They serve that city from then on. */
    static Roamer leave(MinecraftServer server, Roamer r, UUID city, int full) {
        RivalCityData data = RivalCityData.get(server);
        RivalCity c = data.get(city).orElse(null);
        int n = c == null ? 0 : LordSiegeRules.leaves(c.roster().size(), c.guardsAtMost(), r.roster().size(), full);
        if (n <= 0) return r;
        Roster left = Roamers.fewer(r.roster(), n);
        List<Squad> stay = new ArrayList<>();
        for (Squad s : r.roster().stacks()) {
            int gone = s.size() - left.stack(s.id()).map(Squad::size).orElse(0);
            // Its garrison is of its own people: those who stay settle there.
            if (gone > 0) stay.add(RivalArmies.trooped(server, c, Squad.trained(Ids.next(), s.rank(), Optional.empty(), gone, c.species(), RivalCityWorld.claimant(c.id()))));
        }
        data.put(c.withGarrison(Garrisons.with(c, stay)));
        return r.with(left);
    }

    /** How far from the edge of a city everybody hears what goes on before its gate. */
    private static final int HEARD = 96;

    /** News for the towns that have met any of these cities, once each, and a warning for whoever is there to see it. The first of them is the city it is about. */
    private static void tell(MinecraftServer server, java.util.Collection<UUID> cities, String key, ChatFormatting colour, Object... args) {
        Set<UUID> told = new HashSet<>();
        net.minecraft.network.chat.Component line = Notify.text(key, args).withStyle(colour);
        RivalCityData.get(server).get(cities.iterator().next()).ifPresent(c -> {
            for (var p : server.getPlayerList().getPlayers())
                if (p.level().dimension().location().toString().equals(c.dim()) && c.distanceTo(p.getBlockX(), p.getBlockZ()) <= c.reach() + HEARD && told.add(p.getUUID())) Notify.alert(p, line);
        });
        for (UUID city : cities)
            for (var t : RivalActs.townsKnowing(server, city))
                for (UUID m : RivalCities.members(server, t)) {
                    var p = server.getPlayerList().getPlayer(m);
                    if (p != null && told.add(m)) Notify.event(p, "town", line);
                }
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /**
     * The Test menu: a strong lord of the side at war with the nearest city's stands before it with a new camp, or that camp's engines stand
     * at once and the lord has been there for two days. Empty where that can't be.
     */
    public static Optional<String> forTestsNear(net.minecraft.server.level.ServerPlayer p, boolean storm) {
        MinecraftServer server = p.server;
        RivalCity[] two = RealmWars.forTestsNear(p, true).orElse(null);
        if (two == null) return Optional.empty();
        RivalCity c = two[0], by = two[1];
        Camp now = on(server, c.id()).orElse(null);
        if (storm) {
            if (now == null) return Optional.empty();
            forTestsCamp(server, new Camp(now.city(), now.by(), now.plan(), now.plan().size() + 1, 0, 48000, 1));
            return Optional.of("All the engines before " + c.name() + " stand. The assault comes within a minute or two");
        }
        if (!may(server, by, c)) return Optional.empty();
        LIFTED.get().keySet().removeIf(l -> l.city().equals(c.id()));
        Roamer r = Roamers.forTestsLord(server, by.id(), p.getX() + p.getLookAngle().x * 10, p.getZ() + p.getLookAngle().z * 10);
        int many = Math.max(RoamRules.FULL, (int) Math.ceil(5 * inside(server, c)));
        Squad all = RivalArmies.trooped(server, by, Squad.trained(Ids.next(), Squad.Rank.GUARD, Optional.empty(), many, by.species(), RivalCityWorld.claimant(by.id())));
        Roamers.forTestsPut(server, r.with(new Roster(List.of(all))).with(new Purpose(Goal.BESIEGE, c.id(), r.x(), r.z(), 0)));
        return Optional.of(Roamers.who(server, r).getString() + " goes to besiege " + c.name() + " with " + many + " troops");
    }

    /** A camp stands before a city now, with this much built. */
    /** How many sieges by lords are going on. */
    public static int forTestsCount(MinecraftServer server) {
        return Data.get(server).get().size();
    }

    /** What is seen of a siege: pieces of tents, pieces of engines, those about the fire, attackers, defenders, players who read of it, and those who fight somebody. */
    public static int[] forTestsSeen(UUID city) {
        LordCamps.Seen s = LordCamps.forTestsSeen(city);
        return new int[]{s.tents(), s.engines(), s.about(), s.attackers(), s.defenders(), s.readers(), s.fighting()};
    }

    /** At how many places the wall is climbed in an assault, and how many people are on it there. */
    public static int[] forTestsClimbs(UUID city) {
        return LordCamps.forTestsClimbs(city);
    }

    /** Whoever gave up a siege of these may come back at once. */
    static void forTestsAgain(Set<UUID> cities) {
        LIFTED.get().keySet().removeIf(l -> cities.contains(l.city()));
    }

    /** Cities that are not stormed before a test says so: the chance of it is there from the first engine on. */
    private static final ServerScoped<Set<UUID>> HELD = ServerScoped.of(HashSet::new); // memory-only: for tests

    /** Lords of {@code by} have won a city, whoever stands before it. */
    public static void forTestsTake(MinecraftServer server, UUID city, UUID by) {
        Roamers.Work w = new Roamers.Work(server);
        take(w, w.city(city).orElseThrow(), w.city(by).orElseThrow(), List.of());
        w.keep();
    }

    public static boolean forTestsStorms(UUID city) {
        return STORMS.get().containsKey(city);
    }

    /** Keeps those before a city from storming it, or an assault that has begun from going on: its people fight, and no round is decided. */
    public static void forTestsHold(UUID city, boolean hold) {
        if (hold) HELD.get().add(city);
        else HELD.get().remove(city);
    }

    public static void forTestsCamp(MinecraftServer server, Camp camp) {
        STORMS.get().remove(camp.city());
        LIFTED.get().keySet().removeIf(l -> l.city().equals(camp.city()));
        Data.get(server).update(l -> java.util.stream.Stream.concat(l.stream().filter(c -> !c.city().equals(camp.city())), java.util.stream.Stream.of(camp)).toList());
    }

    public static void forTestsForget(MinecraftServer server, Set<UUID> cities) {
        STORMS.get().keySet().removeAll(cities);
        HELD.get().removeAll(cities);
        LIFTED.get().keySet().removeIf(l -> cities.contains(l.city()));
        Data.get(server).update(l -> l.stream().filter(c -> !cities.contains(c.city()) && !cities.contains(c.by())).toList());
    }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        List<Camp> l = all(server);
        return Data.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, l).result().flatMap(t -> Data.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, t).result()).filter(l::equals).isPresent();
    }
}

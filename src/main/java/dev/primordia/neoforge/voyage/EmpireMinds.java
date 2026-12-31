package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.mind.EmpireMind;
import dev.primordia.core.voyage.mind.EmpireTurns;
import dev.primordia.core.voyage.mind.Means;
import dev.primordia.core.voyage.mind.MindWeights;
import dev.primordia.core.voyage.mind.TowardTown;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Threats;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.world.Difficulty;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Empires with minds in the world (brief I; the rules are {@link EmpireTurns}): at each dawn the empires within reach
 * of an online player's system or of their towns' colonies are awake, and each of those whose day it is takes one
 * turn, one a tick, so a dawn never costs a tick much. With nobody on, the galaxy stands still. Everything a turn moves
 * is kept in {@link EmpireRealms.Data}: each empire's means, raw colonies, raids under way, and what
 * empires remember of each other.
 */
public final class EmpireMinds {
    private EmpireMinds() {}

    static final Codec<MindWeights.Row> ROW = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("base", 0.0).forGetter(MindWeights.Row::base),
            Codec.DOUBLE.optionalFieldOf("own", 0.0).forGetter(MindWeights.Row::own),
            Codec.DOUBLE.optionalFieldOf("allies", 0.0).forGetter(MindWeights.Row::allies),
            Codec.DOUBLE.optionalFieldOf("neutral", 0.0).forGetter(MindWeights.Row::neutral),
            Codec.DOUBLE.optionalFieldOf("enemies", 0.0).forGetter(MindWeights.Row::enemies),
            Codec.DOUBLE.optionalFieldOf("at_war", 0.0).forGetter(MindWeights.Row::atWar),
            Codec.DOUBLE.optionalFieldOf("ally", 0.0).forGetter(MindWeights.Row::ally),
            Codec.DOUBLE.optionalFieldOf("player", 0.0).forGetter(MindWeights.Row::player),
            Codec.DOUBLE.optionalFieldOf("opinion", 0.0).forGetter(MindWeights.Row::opinion),
            Codec.DOUBLE.optionalFieldOf("stars", 0.0).forGetter(MindWeights.Row::stars),
            Codec.DOUBLE.optionalFieldOf("developed", 0.0).forGetter(MindWeights.Row::developed)
    ).apply(i, MindWeights.Row::new));
    private static final Codec<EmpireMind.Act> ACT = Codec.STRING.comapFlatMap(
            s -> EmpireMind.Act.byId(s).map(com.mojang.serialization.DataResult::success).orElseGet(() -> com.mojang.serialization.DataResult.error(() -> "unknown act " + s)),
            a -> a.id);
    static final Codec<MindWeights> MIND = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("turn_chance", -1.0).forGetter(MindWeights::turnChance),
            Codec.DOUBLE.optionalFieldOf("floor", 0.0).forGetter(MindWeights::floor),
            Codec.DOUBLE.optionalFieldOf("jitter", -1.0).forGetter(MindWeights::jitter),
            Codec.unboundedMap(ACT, ROW.listOf()).optionalFieldOf("acts", Map.of()).forGetter(MindWeights::acts)
    ).apply(i, (chance, floor, jitter, acts) -> new MindWeights(chance, floor, jitter, acts.isEmpty() ? Map.of() : new EnumMap<>(acts))));

    /** The empires whose turn is still to come this dawn, in order. */
    private static final ServerScoped<Deque<String>> queue = ServerScoped.of(ArrayDeque::new); // memory-only: a restart drops what is left of a dawn's turns; the next dawn queues afresh

    static void register() {
        MindWeights.REGISTRY.validator((id, w, all, problem) -> w.problems(id.equals(MindWeights.DEFAULT_ID), problem));
        ContentPipeline.register(ContentType.of("empire_minds", MIND, MindWeights.REGISTRY));
        WorldClock.every(1, EmpireMinds::tick);
    }

    // ---- the world a turn sees --------------------------------------------------------------------------------

    /** An empire's means, from what was saved, or from the seed the first time. */
    public static Means means(MinecraftServer server, String empireId) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Means m = d.means.get(empireId);
        if (m != null) return m;
        Empire e = Empires.get(empireId).orElse(null);
        m = Means.of(Empires.seed(server), empireId, e == null ? dev.primordia.core.voyage.Temperament.PLAIN : e.temperament());
        if (e != null) {
            d.means.put(empireId, m);
            d.setDirty();
        }
        return m;
    }

    /** Everything a turn reads, over the world's own saved maps. */
    static EmpireTurns.World world(MinecraftServer server) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireTurns.World w = new EmpireTurns.World(Galaxies.galaxy(server), EmpireRealms.realms(server), EmpireRealms.land(server), d.raw, d.minds,
                d.means, d.raids, Relations.ledger(server), Empires.seed(server));
        Set<Integer> closed = new TreeSet<>(EmpireRealms.townStars(server).keySet());
        EmpireRealms.colonies(server, (star, town) -> closed.add(star));
        closed.addAll(WorldBreaker.bare(server));
        w.closed = closed;
        w.playerAt = playerStars(server);
        Map<String, Map<String, Integer>> meters = new TreeMap<>();
        Relations.ledger(server).all().forEach((pair, r) -> {
            Side t = pair.a().is(Side.TOWN) ? pair.a() : pair.b().is(Side.TOWN) ? pair.b() : null;
            Side e = pair.a().is(Empire.SIDE) ? pair.a() : pair.b().is(Empire.SIDE) ? pair.b() : null;
            if (t != null && e != null) meters.computeIfAbsent(EmpireLand.TOWN + t.id(), k -> new HashMap<>()).put(Empire.idOf(e), r.meter());
        });
        w.townMeters = meters;
        Map<String, Integer> pacts = new HashMap<>();
        d.pacts.keySet().forEach(k -> { int bar = k.indexOf('|'); if (bar > 0) pacts.merge(k.substring(bar + 1), 1, Integer::sum); });
        w.pacts = pacts;
        Map<String, Empire> core = new TreeMap<>();
        Empires.core().ifPresent(g -> core.put(g.getKey(), g.getValue()));
        w.core = core;
        w.now = WorldClock.now(server);
        w.dayTicks = RelationRules.STANCE_COOLDOWN_TICKS;
        // Towns: the stars of their colonies that no empire holds, outside their home system, are what a turn can act toward.
        int home = w.galaxy.home().address();
        Map<Integer, String> townAt = new TreeMap<>();
        EmpireRealms.townStars(server).forEach((star, town) -> { if (star != home && !w.land.containsKey(star)) townAt.put(star, EmpireLand.TOWN + town); });
        w.townAt = townAt;
        Set<UUID> open = opened(server, home);
        w.towns = (empire, holder) -> {
            UUID town = UUID.fromString(holder.substring(EmpireLand.TOWN.length()));
            if (!open.contains(town)) return false;
            // Not met yet: only a first word, once; after it, nothing until they meet.
            return Relations.ledger(server).known(Side.town(town), Empire.side(empire)) || !d.marks.containsKey(Talks.mark("first", town, empire));
        };
        return w;
    }

    /**
     * The towns an empire's turn may turn toward at all: someone of the town is on, and it has a colony outside its
     * home system. Every other town is shielded, and only greets, trades and answers.
     */
    static Set<UUID> opened(MinecraftServer server, int home) {
        Set<UUID> on = new TreeSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Voyage.town(p).map(Town::id).ifPresent(on::add);
        Set<UUID> out = new TreeSet<>();
        EmpireRealms.colonies(server, (star, town) -> { if (star != home && on.contains(town)) out.add(town); });
        return out;
    }

    /** The stars online players are at now. */
    static Set<Integer> playerStars(MinecraftServer server) {
        Set<Integer> out = new TreeSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!p.isSpectator()) out.add(Galaxies.at(p).address());
        return out;
    }

    /**
     * The empires awake now: within reach of where an online player is, or of a colony of a town with someone on. An
     * empire's Trade Posts count as its stars here, so the four of the Home Cluster wake for a player at home.
     */
    static Set<String> awake(MinecraftServer server, EmpireTurns.World w) {
        Set<Integer> around = new TreeSet<>(w.playerAt);
        Set<UUID> on = new TreeSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Voyage.town(p).map(Town::id).ifPresent(on::add);
        EmpireRealms.colonies(server, (star, town) -> { if (on.contains(town)) around.add(star); });
        EmpireRealms.townStars(server).forEach((star, town) -> { if (on.contains(town)) around.add(star); });
        Set<String> out = new TreeSet<>(EmpireTurns.awake(w, around));
        // An empire that runs a Trade Post is there too: the post's star counts as one of its own.
        var g = w.galaxy;
        Empires.owners(server).forEach((planet, empire) -> Planets.get(planet).ifPresent(pl -> {
            var at = g.role(pl.starRole());
            for (int a : around) if (a == at.address() || g.stars().get(a).distance(at) <= EmpireLand.REACH) { if (w.realms.containsKey(empire)) out.add(empire); break; }
        }));
        return out;
    }

    // ---- dawn and turns ---------------------------------------------------------------------------------------

    /** A dawn: the awake empires' upkeep, and their turns queued, one to be taken each tick from now. */
    static List<EmpirePolitics.Event> dawn(MinecraftServer server, long day, boolean upkeep) {
        EmpireTurns.World w = world(server);
        Set<String> awake = awake(server, w);
        List<EmpirePolitics.Event> events = EmpireTurns.dawn(w, awake, Empires.owners(server), day, upkeep);
        for (String id : EmpireTurns.queue(w, awake, day)) if (!queue.get().contains(id)) queue.get().add(id);
        EmpireRealms.Data.get(server).setDirty();
        Relations.data(server).setDirty();
        return events;
    }

    /** One turn a tick, while any are queued. */
    static void tick(MinecraftServer server) {
        String id = queue.get().poll();
        if (id == null) return;
        turn(server, id);
    }

    static EmpireTurns.Turn turn(MinecraftServer server, String id) {
        EmpireTurns.World w = world(server);
        // What it picked is done by ships it sends, once they land (Errands); tests share one world, and there it is done at once.
        EmpireMind.Decision picked = EmpireTurns.decide(w, id, WorldClock.day(server));
        EmpireMind.Choice act = picked.choice().filter(c -> !EmpireMind.town(c.target())).orElse(null);
        boolean sent = act != null && !dev.primordia.neoforge.util.SharedTestWorld.is(server) && Errands.carries(server, id, act);
        EmpireTurns.Turn t = new EmpireTurns.Turn(picked, act == null || sent ? List.of() : EmpireTurns.apply(w, id, act, WorldClock.day(server)));
        t.decision().choice().filter(c -> EmpireMind.town(c.target())).ifPresent(c -> towardTown(server, w, id, c));
        done(server, t.events());
        return t;
    }

    /** Ships sent on an empire's turn have landed: what it picked is done now, if it still can be. */
    static void lands(MinecraftServer server, dev.primordia.core.voyage.errand.Errand e) {
        EmpireTurns.World w = world(server);
        String holder = w.land.get(e.to());
        if (!w.realms.containsKey(e.empire()) || w.starsOf(e.empire()).isEmpty()) return;
        EmpireMind.Act act = switch (e.kind()) {
            case SETTLERS -> holder == null && !w.closed(e.to()) && !Errands.aground(server, e.to()) ? EmpireMind.Act.SETTLE : null;
            case BUILDERS -> e.empire().equals(holder) && w.raw(e.to()) && !Errands.aground(server, e.to()) ? EmpireMind.Act.DEVELOP : null;
            case FLEET -> e.other().equals(holder) && !w.raw(e.to()) && w.stance(e.empire(), holder) != dev.primordia.core.faction.Stance.ALLIED
                    && w.raids.stream().noneMatch(r -> r.star() == e.to()) ? EmpireMind.Act.RAID : null;
            case ENVOY -> w.realms.containsKey(e.other()) && w.stance(e.empire(), e.other()) != dev.primordia.core.faction.Stance.WAR ? EmpireMind.Act.ALLY : null;
            case FREIGHT, PATROL, HOME -> null;
        };
        if (act == null) return;
        Errands.done(server, e.empire(), e.kind());
        done(server, EmpireTurns.apply(w, e.empire(), new EmpireMind.Choice(act, e.to(), e.other().isEmpty() ? e.empire() : e.other(), 0), WorldClock.day(server)));
    }

    /** What acts did is saved, shown on the worlds they changed, and told. */
    private static void done(MinecraftServer server, List<EmpirePolitics.Event> events) {
        EmpireRealms.Data.get(server).setDirty();
        Relations.data(server).setDirty();
        // A world somebody has been to is raised now; one nobody has seen is, when it is first landed on (Landings.open).
        for (EmpirePolitics.Event ev : events) if (ev.kind() == EmpirePolitics.Kind.DEVELOPED)
            EmpireRealms.raisedPlanet(server, EmpireLand.star(ev.planet())).filter(p -> dev.primordia.neoforge.worldgen.RuntimePlanets.recipe(server, p).isPresent())
                    .ifPresent(p -> Climates.raise(server, p));
        Empires.happened(server, events);
    }

    /** What an act toward a town comes to ({@link TowardTown}): a call, a declaration, or a raid on one of its colonies. */
    static TowardTown.Step towardTown(MinecraftServer server, EmpireTurns.World w, String id, EmpireMind.Choice c) {
        Empire e = Empires.get(id).orElse(null);
        UUID town = UUID.fromString(c.target().substring(EmpireLand.TOWN.length()));
        if (e == null || EmpireHails.online(server, town).isEmpty()) return TowardTown.Step.NOTHING; // nothing comes to a town with nobody on
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        long today = WorldClock.day(server);
        boolean met = Relations.ledger(server).known(Side.town(town), Empire.side(id));
        var r = Relations.get(server, Side.town(town), Empire.side(id)); // not Empires.relation, which would make them met
        String first = Talks.mark("first", town, id), demand = Talks.mark("demand", town, id), warn = Talks.mark("warn", town, id);
        // Days since the warning, or failing one since the demand; a town that mends things or makes peace is rid of both.
        Long when = d.marks.containsKey(warn) ? d.marks.get(warn) : d.marks.get(demand);
        long since = when == null ? -1 : today - when;
        TowardTown.Step step = TowardTown.step(e, c.act(), met, d.marks.containsKey(first), r.stance(), r.meter(), d.marks.containsKey(demand), since);
        boolean done = switch (step) {
            case NOTHING -> false;
            case WELCOME -> {
                // The first welcome of all comes from whoever would like the town best.
                String from = FirstMeetings.welcomes(EmpireHails.online(server, town).get(0), town, id, awake(server, w));
                d.marks.put(Talks.mark("first", town, from), today);
                Talks.callTown(server, town, from, Calls.Kind.WELCOME, "", 0);
                yield true;
            }
            case WARNING -> {
                if (!met) d.marks.put(first, today);
                d.marks.putIfAbsent(warn, today);
                Talks.callTown(server, town, id, Calls.Kind.WARNING, "", 0);
                yield true;
            }
            case OFFER -> {
                if (GloamPeace.at(server, town)) yield false; // nobody allies with a town at peace with the Gloam
                Talks.callTown(server, town, id, Calls.Kind.ALLIANCE, "", 0); yield true; }
            case FRIENDLY -> { Talks.callTown(server, town, id, Calls.Kind.FRIENDLY, "", 0); yield true; }
            case DEMAND -> {
                // Tribute is demanded once (brief H2): a war-minded empire asks a sum; any other only warns.
                d.marks.put(demand, today);
                if (!EmpireDeals.demand(server, town, id, e)) Talks.callTown(server, town, id, Calls.Kind.WARNING, "", 0);
                yield true;
            }
            case DECLARE -> Empires.theyDeclare(server, town, id, e);
            case RAID -> !Threats.warCalm(today, ColonyThreats.lastTrouble(server, town)) && raidColony(server, id, town, c.star());
        };
        if (done) d.setDirty();
        return done ? step : TowardTown.Step.NOTHING;
    }

    /**
     * An empire raids one of a town's colonies at a star: a real raid ({@link ColonyThreats}), a fight if one of the
     * town is in the system and its turrets' business if not, capped as every raid is, and never while the town is
     * offline or a colony was struck today already.
     */
    static boolean raidColony(MinecraftServer server, String raider, UUID town, int star) {
        if (EmpireHails.online(server, town).isEmpty() || !PrimordiaConfig.RAIDS.get() || server.getWorldData().getDifficulty() == Difficulty.PEACEFUL) return false;
        if (Empires.get(raider).filter(e -> dev.primordia.core.voyage.EmpireRules.raidsColonies(e.trait())).isEmpty()) return false;
        long today = WorldClock.day(server);
        for (Outpost o : new TreeMap<>(Voyage.Data.get(server).outposts(town)).values()) {
            if (EmpireRealms.planetStar(server, o.planet()).filter(s -> s.address() == star).isEmpty() || o.threat() >= today) continue;
            ColonyThreats.strike(server, o, Threats.Kind.RAID, raider);
            StarWars.cameBack(server, town, star, raider);
            Empires.tell(server, town, dev.primordia.neoforge.util.Notify.Tone.DANGER, "voyage.empire.raids_colony", Empires.get(raider).map(Empire::name).orElse(""), Climates.name(o.planet()));
            return true;
        }
        return false;
    }

    /**
     * A raid paid for or ordered from outside an empire's own turn (brief H's paid strikes): at an empire's star it
     * is a raid as a turn makes one, settled at the next dawn; at a town's colony star, a raid on a colony. Returns
     * whether one was made.
     */
    public static boolean raid(MinecraftServer server, String raider, int star) {
        if (!raidable(server, raider, star)) return false;
        EmpireTurns.World w = world(server);
        String victim = w.holder(star);
        if (victim == null || victim.equals(raider)) return false;
        if (EmpireMind.town(victim)) return raidColony(server, raider, UUID.fromString(victim.substring(EmpireLand.TOWN.length())), star);
        if (Empires.get(victim).isEmpty() || w.raw(star)) return false;
        List<EmpirePolitics.Event> events = EmpireTurns.raid(w, raider, victim, star, WorldClock.day(server));
        EmpireRealms.Data.get(server).setDirty();
        Relations.data(server).setDirty();
        Empires.happened(server, events);
        return true;
    }

    /** Every ship of a raid was shot down: it has failed, and is settled now. */
    static void raidFails(MinecraftServer server, EmpireTurns.Raid raid) {
        EmpirePolitics.Event e = EmpireTurns.settleRaid(world(server), raid, false, WorldClock.day(server));
        EmpireRealms.Data.get(server).setDirty();
        Empires.happened(server, List.of(e));
    }

    /** Whether {@link #raid} would raid this empire's star now (a town's colony star aside), so a price can be refused before it is paid. */
    static boolean raidable(MinecraftServer server, String raider, int star) {
        if (Empires.get(raider).isEmpty()) return false;
        EmpireTurns.World w = world(server);
        String victim = w.holder(star);
        if (victim == null || victim.equals(raider)) return false;
        if (EmpireMind.town(victim)) return true;
        return Empires.get(victim).isPresent() && !w.raw(star);
    }

    // ---- what is told of them ---------------------------------------------------------------------------------

    /** An empire's quirk, arms and strength, for the map's card and the Ask topic. */
    static CompoundTag describe(MinecraftServer server, String empireId) {
        CompoundTag t = new CompoundTag();
        if (!EmpireRealms.realms(server).containsKey(empireId)) return t;
        EmpireTurns.World w = world(server);
        Means m = means(server, empireId);
        t.putString("Quirk", m.quirk().id);
        t.putInt("Arms", m.arms());
        t.putInt("Strength", EmpireTurns.strength(w, empireId));
        return t;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** The turns queued, taken off the queue: a test takes them itself, at once. */
    public static List<String> forTestsQueue(MinecraftServer server) {
        List<String> out = new ArrayList<>(queue.get());
        queue.get().clear();
        return out;
    }

    public static EmpireTurns.Turn forTestsTurn(MinecraftServer server, String id) {
        return turn(server, id);
    }

    public static EmpireTurns.World forTestsWorld(MinecraftServer server) {
        return world(server);
    }

    /** What an act of an empire's turn toward a town at one of its stars comes to, as if its score had picked it. */
    public static TowardTown.Step forTestsTowardTown(MinecraftServer server, String id, EmpireMind.Act act, int star, UUID town) {
        return towardTown(server, world(server), id, new EmpireMind.Choice(act, star, EmpireLand.TOWN + town, 2));
    }

    public static boolean forTestsRaidColony(MinecraftServer server, String raider, UUID town, int star) {
        return raidColony(server, raider, town, star);
    }

    /** Whether an empire's turn may act toward a town now (it is not shielded). */
    public static boolean forTestsOpen(MinecraftServer server, String id, UUID town) {
        return world(server).open(id, EmpireLand.TOWN + town);
    }

    /** Whether an empire has demanded tribute of a town. */
    public static boolean forTestsDemanded(MinecraftServer server, UUID town, String id) {
        return EmpireRealms.Data.get(server).marks.containsKey(Talks.mark("demand", town, id));
    }

    public static void forTestsHappened(MinecraftServer server, List<EmpirePolitics.Event> events) {
        Empires.happened(server, events);
    }

    public static Set<String> forTestsAwake(MinecraftServer server) {
        return awake(server, world(server));
    }
}

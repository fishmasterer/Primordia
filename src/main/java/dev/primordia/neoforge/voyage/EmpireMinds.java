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
 * is kept in {@link EmpireRealms.Data}: the treasuries, each empire's means, raw colonies, raids under way, and what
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
            Codec.unboundedMap(ACT, Codec.INT).optionalFieldOf("costs", Map.of()).forGetter(MindWeights::costs),
            Codec.unboundedMap(ACT, ROW.listOf()).optionalFieldOf("acts", Map.of()).forGetter(MindWeights::acts)
    ).apply(i, (chance, floor, jitter, costs, acts) -> new MindWeights(chance, floor, jitter, costs.isEmpty() ? Map.of() : new EnumMap<>(costs),
            acts.isEmpty() ? Map.of() : new EnumMap<>(acts))));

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
                d.treasury, d.means, d.raids, Relations.ledger(server), Empires.seed(server));
        Set<Integer> closed = new TreeSet<>(EmpireRealms.townStars(server).keySet());
        EmpireRealms.colonies(server, (star, town) -> closed.add(star));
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
        return w;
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
        EmpireTurns.Turn t = EmpireTurns.turn(w, id, WorldClock.day(server));
        EmpireRealms.Data.get(server).setDirty();
        Relations.data(server).setDirty();
        Empires.happened(server, t.events());
        return t;
    }

    // ---- what is told of them ---------------------------------------------------------------------------------

    /** An empire's quirk, arms, strength and wealth, for the map's card and the Ask topic. */
    static CompoundTag describe(MinecraftServer server, String empireId) {
        CompoundTag t = new CompoundTag();
        if (!EmpireRealms.realms(server).containsKey(empireId)) return t;
        EmpireTurns.World w = world(server);
        Means m = means(server, empireId);
        t.putString("Quirk", m.quirk().id);
        t.putInt("Arms", m.arms());
        t.putInt("Strength", EmpireTurns.strength(w, empireId));
        t.putString("Wealth", Means.wealth(w.treasury(empireId)));
        return t;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static List<String> forTestsQueue(MinecraftServer server) {
        return new ArrayList<>(queue.get());
    }

    public static EmpireTurns.Turn forTestsTurn(MinecraftServer server, String id) {
        return turn(server, id);
    }

    public static EmpireTurns.World forTestsWorld(MinecraftServer server) {
        return world(server);
    }

    public static Set<String> forTestsAwake(MinecraftServer server) {
        return awake(server, world(server));
    }
}

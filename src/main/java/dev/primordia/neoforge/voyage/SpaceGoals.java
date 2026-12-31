package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.progress.CreatureGoals.Goal;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.voyage.Beats;
import dev.primordia.core.voyage.Beats.Beat;
import dev.primordia.core.voyage.Beats.Now;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireJob;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.core.voyage.VoyageGuide;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The goals of the Voyage stage ({@link Beats}) in the world: how a town stands by them, read from what the game
 * already keeps, the furthest beat it has reached, the goal tracker's lines, and the jobs that help.
 */
public final class SpaceGoals {
    private SpaceGoals() {}

    /** World data {@code primordia_space_beats}: each town's furthest beat. A town is written down once it has a Launch Pad. */
    public static final class Data extends WorldStore<Map<UUID, Beat>> {
        public static final String NAME = "primordia_space_beats";

        private static final Codec<Beat> BEAT = Codec.STRING.xmap(s -> Beat.byId(s).orElse(Beat.COLONY), b -> b.id);
        static final Codec<Map<UUID, Beat>> CODEC = WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, BEAT), "Towns", Map.of()).codec();
        public static final Kind<Map<UUID, Beat>, Data> KIND = WorldStore.kind(NAME, SaveFormats.SPACE_BEATS, CODEC, Map::of, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Map<UUID, Beat> b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    static void register() {
        WorldClock.everyPlayer(100, p -> Voyage.town(p).ifPresent(t -> look(p.server, t)));
    }

    // ---- where a town stands ----------------------------------------------------------------------------------

    /** Writes down the beat a town with a Launch Pad has come to, and tells it of a new one. The first look is silent: an older world's town may be far along. */
    static void look(MinecraftServer server, Town town) {
        if (Voyage.Data.get(server).pad(town.id()).isEmpty()) return;
        Beat had = Data.get(server).get().get(town.id()), is = beat(server, town.id());
        if (is == had) return;
        Data.get(server).update(m -> WorldCodecs.with(m, town.id(), is));
        // Whoever finished the stage before it had this last goal isn't sent on.
        if (had != null) Notify.newsAll(server, RivalCities.members(server, town).stream().filter(m -> !finished(server, m)).toList(), Notify.Tone.NEWS, "voyage.beat." + is.id);
    }

    private static boolean finished(MinecraftServer server, UUID member) {
        ServerPlayer p = server.getPlayerList().getPlayer(member);
        return p != null && dev.primordia.neoforge.stage.Stages.progress(p).completed().contains(dev.primordia.core.stage.Stage.VOYAGE);
    }

    /** A load of spice was handed over for pay: a first sale, wherever it was. */
    static void sold(MinecraftServer server, UUID town) {
        if (beat(server, town) != Beat.COLONY) return;
        Data.get(server).update(m -> WorldCodecs.with(m, town, Beat.NEIGHBOURS));
        TownSavedData.get(server).get(town).ifPresent(t -> Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "voyage.beat." + Beat.NEIGHBOURS.id));
    }

    /** The beat a town is on. */
    public static Beat beat(MinecraftServer server, UUID town) {
        return beat(server, town, now(server, town));
    }

    private static Beat beat(MinecraftServer server, UUID town, Now now) {
        return Beats.reached(now, Data.get(server).get().getOrDefault(town, Beat.COLONY));
    }

    /** How a town stands by the goals. */
    public static Now now(MinecraftServer server, UUID town) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return Now.NOTHING;
        boolean sold = RivalCities.members(server, t).stream().anyMatch(m -> Deeds.count(server, m, DeedEvent.SPICE_SOLD) > 0);
        boolean friend = false;
        int standing = -100;
        String ally = "";
        // Only the empires it has met: a galaxy has thousands.
        for (var known : new TreeMap<>(Relations.ledger(server).relationsOf(Side.town(town))).entrySet()) {
            if (!known.getKey().is(Empire.SIDE)) continue;
            String id = known.getKey().id().replaceFirst("/", ":");
            Relation r = known.getValue();
            if (r.stance() == Stance.WAR || Empires.get(id).map(Empire::core).orElse(true)) continue;
            standing = Math.max(standing, r.meter());
            friend |= friendly(r);
            if (ally.isEmpty() && r.stance() == Stance.ALLIED && !EmpireRealms.Data.get(server).embassies.contains(Empires.key(town, id)))
                ally = Empires.get(id).map(Empire::name).orElse("");
        }
        Set<Integer> stars = stars(server, town);
        TerraRules.Stage best = TerraRules.Stage.BARREN;
        Set<String> spices = new HashSet<>();
        String bare = "";
        for (Outpost o : Voyage.Data.get(server).outposts(town).values()) {
            TerraRules.Stage s = Climates.stage(server, o.planet());
            if (s.compareTo(best) > 0) best = s;
            Climates.spice(server, o.planet()).ifPresent(x -> spices.add(x.id));
            if (bare.isEmpty() && wouldCount(server, o, s, stars)) bare = name(o.planet());
        }
        boolean lit = Kiln.kindled(server, town);
        return new Now(sold, friend, standing, best, stars.size(), spices, bare, ally, lit, Kiln.woken(server, town), lit && Kiln.livingCount(server, town));
    }

    /** What an empire and a town think of each other, if they have met. Asking makes no record of it. */
    private static Optional<Relation> relation(MinecraftServer server, UUID town, String empire) {
        Side a = Side.town(town), b = Empire.side(empire);
        return Relations.ledger(server).known(a, b) ? Optional.of(Relations.get(server, a, b)) : Optional.empty();
    }

    private static boolean friendly(Relation r) {
        return r.stance() == Stance.ALLIED || r.stance() != Stance.WAR && r.band().compareTo(Reputation.Band.FRIENDLY) >= 0;
    }

    /** Whether a colony's star would be its town's if its world were Sheltered: it isn't yet, and no empire holds it. */
    private static boolean wouldCount(MinecraftServer server, Outpost o, TerraRules.Stage s, Set<Integer> stars) {
        return s == TerraRules.Stage.BARREN && Sicknesses.star(server, o.planet())
                .filter(x -> !stars.contains(x.address()) && !EmpireRealms.land(server).containsKey(x.address())).isPresent();
    }

    /**
     * The stars that count as a town's: those it was given, bought or won, those no empire holds where it has the best
     * colony, on a Sheltered world or better, and the home star of each ally it has an embassy with.
     */
    public static Set<Integer> stars(MinecraftServer server, UUID town) {
        Map<Integer, String> land = EmpireRealms.land(server);
        String mine = EmpireLand.TOWN + town;
        Set<Integer> out = new HashSet<>();
        land.forEach((star, holder) -> { if (holder.equals(mine)) out.add(star); });
        List<Beats.Colony> colonies = new ArrayList<>();
        for (Outpost o : Voyage.Data.get(server).allOutposts())
            Sicknesses.star(server, o.planet()).filter(s -> !land.containsKey(s.address()))
                    .ifPresent(s -> colonies.add(new Beats.Colony(s.address(), o.town(), Climates.stage(server, o.planet()), o.founded())));
        Beats.settled(colonies).forEach((star, who) -> { if (who.equals(town)) out.add(star); });
        for (String key : EmpireRealms.Data.get(server).embassies) {
            if (!key.startsWith(town.toString())) continue;
            String id = key.substring(key.indexOf('|') + 1);
            var realm = EmpireRealms.realms(server).get(id);
            if (realm != null && relation(server, town, id).filter(r -> r.stance() == Stance.ALLIED).isPresent()) out.add(realm.home());
        }
        out.addAll(Homes.stars(server, town)); // and that of each it has a Partnership or a Union with
        return out;
    }

    private static String name(String planet) {
        return Planets.get(planet).map(Planet::name).orElse(planet);
    }

    static boolean livesOn(MinecraftServer server, UUID town, String planet) {
        return Voyage.Data.get(server).outposts(town).values().stream().anyMatch(o -> o.planet().equals(planet));
    }

    // ---- jobs that help ---------------------------------------------------------------------------------------

    /** Which of a giver's jobs help a town's goal. */
    static Predicate<EmpireJob> helps(MinecraftServer server, UUID town, String giver) {
        Now now = now(server, town);
        Beat beat = beat(server, town, now);
        boolean home = giver.equals(Jobs.TOWN);
        Relation r = home ? Relation.NEUTRAL : relation(server, town, giver).orElse(Relation.NEUTRAL);
        Beats.Giver g = new Beats.Giver(home, friendly(r), r.stance() == Stance.ALLIED);
        String core = Empires.core().map(Map.Entry::getKey).orElse("");
        return j -> Beats.helps(beat, now, g, j, core);
    }

    /** A job to raise a world of the town's own, where its goal needs one: the furthest along, and asked by one giver at a time. */
    static Optional<EmpireJob> raise(MinecraftServer server, UUID town, String giver) {
        Now now = now(server, town);
        TerraRules.Stage to = Beats.raiseTo(beat(server, town, now), now).orElse(null);
        if (to == null) return Optional.empty();
        Set<String> asked = new HashSet<>();
        EmpireRealms.Data.get(server).boards.forEach((k, b) -> {
            if (k.startsWith(town.toString()) && !k.equals(Empires.key(town, giver))) b.open.stream().filter(EmpireJob::raisesOwn).forEach(j -> asked.add(j.target()));
        });
        Set<Integer> stars = to == TerraRules.Stage.SHELTERED ? stars(server, town) : Set.of();
        return Voyage.Data.get(server).outposts(town).values().stream()
                .filter(o -> !asked.contains(o.planet()) && Climates.stage(server, o.planet()).compareTo(to) < 0)
                .filter(o -> to != TerraRules.Stage.SHELTERED || wouldCount(server, o, Climates.stage(server, o.planet()), stars))
                .max(Comparator.comparing((Outpost o) -> Climates.stage(server, o.planet())).thenComparing(Outpost::planet))
                .map(o -> new EmpireJob(EmpireJob.Kind.TERRAFORM, o.planet(), 2, to == TerraRules.Stage.SETTLED ? Beats.SETTLE_PAY : Beats.SHELTER_PAY, 6).withBase(to.ordinal()));
    }

    // ---- the tracker ------------------------------------------------------------------------------------------

    /** The beat a player's town is on. */
    static Beat beat(ServerPlayer p, Now now) {
        return Voyage.town(p).map(t -> beat(p.server, t.id(), now)).orElse(Beat.COLONY);
    }

    static Now now(ServerPlayer p) {
        return Voyage.town(p).map(t -> now(p.server, t.id())).orElse(Now.NOTHING);
    }

    /** The tracker's lines: a planet to cure, the next of a new pilot's first flights, then what the town's goal needs. */
    static List<Goal> lines(ServerPlayer p) {
        VoyageGuide.State s = Voyage.guideState(p);
        List<Goal> out = new ArrayList<>();
        boolean kiln = Planets.entryAt(p.level()).filter(e -> !e.getValue().life().isNone() && e.getValue().ring() == 0).map(e -> {
            var firsts = Voyage.Data.get(p.server).firsts(p.getUUID(), e.getKey());
            out.add(new Goal("Defeat the Keeper, or calm it with Glow, Dance, Flare and Call", firsts.contains(SurveyRules.APEX) ? 1 : 0, 1));
            // Lit for another town, it is still to do for this one.
            out.add(new Goal("Use the hearth to rekindle the Kiln", firsts.contains(SurveyRules.WAYMARK) && PlanetLife.kilnLit(p) && Kiln.kindled(p) ? 1 : 0, 1));
            return true;
        }).orElse(false);
        Optional<Goal> flight = StoryFlights.goal(p);
        // The first flights lead to the first goal themselves, one step at a time.
        if (!kiln && !(flight.isPresent() && s.pad() && s.ship() && !s.done() && s.beat() == Beat.COLONY)) {
            List<Goal> steps = new ArrayList<>(VoyageGuide.steps(s));
            // The star the town set out to win comes before the ways to find one.
            if (s.pad() && !s.done() && s.beat() != Beat.CROSSING) Voyage.town(p).flatMap(t -> StarFollow.line(p.server, t.id())).ifPresent(g -> steps.add(0, g));
            out.addAll(steps.subList(0, Math.min(VoyageGuide.MAX_STEPS, steps.size())));
        }
        flight.ifPresent(g -> out.add(0, g));
        // A sick planet the town may cure comes first, wherever the pilot is.
        Sicknesses.forTown(p).ifPresent(x -> out.add(0, VoyageGuide.sickStep(x)));
        return out;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsLook(MinecraftServer server, UUID town) {
        look(server, TownSavedData.get(server).get(town).orElseThrow());
    }

    public static boolean forTestsHelps(MinecraftServer server, UUID town, String giver, EmpireJob j) {
        return helps(server, town, giver).test(j);
    }

    public static void forTestsBeat(MinecraftServer server, UUID town, Beat beat) {
        Data.get(server).update(m -> WorldCodecs.with(m, town, beat));
    }

    public static void forTestsForget(MinecraftServer server, UUID town) {
        Data.get(server).update(m -> WorldCodecs.without(m, town));
    }
}

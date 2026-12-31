package dev.primordia.neoforge.voyage;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.StarMemory;
import dev.primordia.core.galaxy.YoungEmpire;
import dev.primordia.core.voyage.fight.StarWar;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Whose the worlds empires live on are, and what their loss does to an empire ({@link StarWar}). The cities themselves,
 * and the bombs on them, are {@link dev.primordia.neoforge.voyage.people.EmpireCities}.
 */
public final class StarWars {
    private StarWars() {}

    /** What an empire builds on a world it lives on. {@code team} is the town it is built for, on a star that town got before anyone landed, or empty. */
    public record Plan(String empire, int cities, boolean grown, String team) {}

    /** The star a generated planet circles, by address, or -1. */
    public static int star(MinecraftServer server, String planet) {
        return Landings.star(server, planet).map(Star::address).orElse(-1);
    }

    /** The empire that holds a planet's star now. */
    public static Optional<String> holder(MinecraftServer server, String planet) {
        int star = star(server, planet);
        return star < 0 ? Optional.empty() : EmpireRealms.empireAt(server, star);
    }

    /** The empire whose people live in a planet's cities: the one that built them, or that began there. */
    public static Optional<String> builder(MinecraftServer server, String planet) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String by = d.settled.get(planet);
        if (by != null) return Optional.of(by);
        return d.young.stream().filter(y -> y.planet().equals(planet)).map(YoungEmpire::id).findFirst();
    }

    /** What an empire would have on this planet, if it is the world of its star that empires live on. Asked only while nobody lives there. */
    public static Optional<Plan> plan(MinecraftServer server, String planet) {
        Star s = Landings.star(server, planet).orElse(null);
        if (s == null || Galaxies.galaxy(server).gloam(s)) return Optional.empty();
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        // An empire that began on this star lives on the planet it began on, not on another.
        if (d.young.stream().anyMatch(y -> y.home() == s.address())) return Optional.empty();
        int index = EmpireLand.raisedPlanet(s);
        if (index < 0 || !dev.primordia.core.galaxy.StarPlanets.id(s.address(), index).dimension().equals(planet) || !Climates.colonies(server, planet).isEmpty()) return Optional.empty();
        String holder = EmpireRealms.land(server).get(s.address());
        if (holder == null) return Optional.empty();
        if (!holder.startsWith(EmpireLand.TOWN)) {
            EmpireGen.Realm r = EmpireRealms.realms(server).get(holder);
            boolean raw = d.raw.contains(s.address());
            return r == null ? Optional.empty() : Optional.of(new Plan(holder, StarWar.cities(raw, r.home() == s.address()), !raw, ""));
        }
        // A star a town was sold or given before anyone landed there: its cities stand, as many as came with it.
        String past = d.passed.get(s.address());
        if (past == null || EmpireRealms.realms(server).get(past.substring(past.indexOf('|') + 1)) == null) return Optional.empty();
        String empire = past.substring(past.indexOf('|') + 1);
        boolean raw = past.startsWith("raw|");
        int cities = StarWar.cities(raw, EmpireRealms.realms(server).get(empire).home() == s.address());
        return Optional.of(new Plan(empire, past.startsWith("bought|") ? StarWar.kept(cities) : cities, !raw, Side.town(UUID.fromString(holder.substring(EmpireLand.TOWN.length()))).key()));
    }

    /** An empire's cities are on this planet from now on. */
    public static void settled(MinecraftServer server, String planet, String empire) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.settled.put(planet, empire);
        d.setDirty();
    }

    /** The body of the empire whose people live here, where the planet has none of its own. */
    public static Optional<Genome> body(PlanetLevel level) {
        return builder(level.getServer(), level.dimension().location().toString()).filter(id -> EmpireRealms.everyone(level.getServer()).containsKey(id))
                .map(id -> EmpireRealms.body(level, id));
    }

    public static String name(String empire) {
        return Empires.get(empire).map(Empire::name).orElse("?");
    }

    /** Whether an empire's guns go for a town's ships. */
    public static boolean hostile(MinecraftServer server, UUID town, String empire) {
        return EmpireFleets.hostile(server, town, empire);
    }

    public static boolean atWar(MinecraftServer server, UUID town, String empire) {
        return Relations.ledger(server).known(Side.town(town), Empire.side(empire)) && Empires.relation(server, town, empire).stance() == Stance.WAR;
    }

    /** Whether a town other than this one has a colony at a planet's star, which nobody can take from under it. */
    public static boolean anothersColony(MinecraftServer server, String planet, UUID town) {
        int at = star(server, planet);
        boolean[] any = {false};
        EmpireRealms.colonies(server, (star, t) -> any[0] |= star == at && !t.equals(town));
        return any[0];
    }

    /** Whether another town has begun to fill the bar of a trade pact with this empire. */
    static boolean anothersPact(MinecraftServer server, UUID town, String empire) {
        return EmpireRealms.Data.get(server).pacts.entrySet().stream()
                .anyMatch(x -> !x.getKey().startsWith(town.toString()) && x.getKey().endsWith("|" + empire) && x.getValue() > 0);
    }

    /** Whether another town has a job of this empire's open at one of its stars. */
    static boolean anothersJob(MinecraftServer server, UUID town, String empire, int star) {
        return EmpireRealms.Data.get(server).boards.entrySet().stream()
                .anyMatch(x -> !x.getKey().startsWith(town.toString()) && x.getKey().endsWith("|" + empire) && x.getValue().open.stream().anyMatch(j -> Jobs.names(server, j, star)));
    }

    /** The towns other than this one that are allied with an empire. */
    private static List<UUID> allies(MinecraftServer server, UUID town, String empire) {
        return TownSavedData.get(server).all().stream().map(Town::id)
                .filter(t -> !t.equals(town) && Relations.ledger(server).known(Side.town(t), Empire.side(empire)) && Empires.relation(server, t, empire).stance() == Stance.ALLIED).toList();
    }

    /** Whether an empire may not be ended by a town: another town is allied with it, and the two towns are not at war. */
    private static boolean spokenFor(MinecraftServer server, UUID town, String empire) {
        return allies(server, town, empire).stream().anyMatch(t -> TownWars.war(server, town, t).isEmpty());
    }

    /**
     * Why a town may not fight for an empire's star, as the message that says so, or empty if it may. What another town
     * has built up with this empire is not undone without it: its colony at the star, its pact, its open job there; and
     * the home star of its ally only by a town it is at war with.
     */
    public static Optional<String> barred(MinecraftServer server, String planet, UUID town, String empire) {
        int star = star(server, planet);
        if (anothersColony(server, planet, town)) return Optional.of("voyage.star_war.colony");
        if (anothersPact(server, town, empire)) return Optional.of("voyage.star_war.pact");
        if (anothersJob(server, town, empire, star)) return Optional.of("voyage.star_war.job");
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empire);
        return realm != null && realm.home() == star && spokenFor(server, town, empire) ? Optional.of("voyage.star_war.ally_home") : Optional.empty();
    }

    /** A city raised its white flag: the towns allied with its empire are called. */
    public static void flagged(MinecraftServer server, UUID town, String planet, String empire) {
        String star = Landings.star(server, planet).map(Star::name).orElse("?");
        for (UUID t : allies(server, town, empire)) Talks.callTown(server, t, empire, Calls.Kind.SIEGE, star, 0);
    }

    public static int rank(ServerPlayer p) {
        return Deeds.rankAround(p);
    }

    /** One of an empire's cities was destroyed: Spore's destroyed city, remembered by it and by whoever it is allied to. */
    public static void razed(ServerPlayer by, UUID town, String empire) {
        Standing.feel(by.server, town, empire, EmpireDeeds.CITY_RAZED, 1, by);
        for (String other : EmpireRealms.realms(by.server).keySet())
            if (!other.equals(empire) && Relations.ledger(by.server).known(Side.town(town), Empire.side(other)) && Empires.between(by.server, other, empire) == Stance.ALLIED)
                Standing.feel(by.server, town, other, EmpireDeeds.CITY_RAZED, 1, by);
    }

    /** Every city at a planet's star is taken or gone: the star is the town's, and the empire may give up the rest. */
    public static void won(MinecraftServer server, UUID town, String planet) {
        int star = star(server, planet);
        String empire = EmpireRealms.empireAt(server, star, town).orElse(null);
        if (empire == null) return;
        EmpireHails.gain(server, town, empire, star, "won");
        EmpireRealms.Data.get(server).marks.put(wonOn(town, star), WorldClock.day(server));
        Standing.feel(server, town, empire, EmpireDeeds.TOOK_STAR);
        heard(server, town, empire, star);
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        int lost = (int) (long) d.marks.merge(captures(town, empire), 1L, Long::sum);
        d.setDirty();
        List<Integer> left = EmpireLand.of(EmpireRealms.land(server), empire);
        if (left.isEmpty()) {
            Empires.tell(server, town, Notify.Tone.NEWS, "voyage.star_war.ended", name(empire));
            return;
        }
        givesUp(server, town, empire, star, lost, left);
        vows(server, town, empire, star);
    }

    /** An empire that has lost enough may give up the stars it has left. */
    private static void givesUp(MinecraftServer server, UUID town, String empire, int star, int lost, List<Integer> left) {
        // An empire another town is allied with, or in a pact with, holds on to what it has left.
        if (anothersPact(server, town, empire) || spokenFor(server, town, empire) || HqFights.bound(server, town, empire)) return;
        // Its headquarters is never given up: it has to be taken there.
        int home = left.stream().filter(s -> HqFights.home(server, s, empire)).findFirst().orElse(-1);
        if (left.size() == 1 && home >= 0) return;
        // Every surrender is its own roll: the clock is in the seed, so it isn't the same for every world or town.
        if (!StarWar.givesUp(lost, left.size(), star * 31L + WorldClock.now(server))) return;
        Empires.tell(server, town, Notify.Tone.NEWS, home < 0 ? "voyage.star_war.gives_up" : "voyage.star_war.keeps_home", name(empire));
        java.util.Set<Integer> others = new java.util.HashSet<>();
        EmpireRealms.colonies(server, (at, t) -> { if (!t.equals(town)) others.add(at); });
        List<Integer> given = left.stream().filter(s -> s != home && !others.contains(s) && !anothersJob(server, town, empire, s)).toList();
        for (int s : given) EmpireHails.gain(server, town, empire, s, "ceded");
        VoyageMoments.ceded(server, town, empire, given);
    }

    // ---- the loser's one raid ------------------------------------------------------------------------------------------

    private static final String BACK = "comes_back";

    /** An empire that still has a star, and raids colonies at all, will come back once for the one it lost. */
    private static void vows(MinecraftServer server, UUID town, String empire, int star) {
        if (!mayComeBack(server, town, empire)) return;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        d.marks.put(back(town, star, empire), WorldClock.day(server));
        d.setDirty();
        Empires.tell(server, town, Notify.Tone.DANGER, "voyage.star_war.comes_back", name(empire),
                Galaxies.galaxy(server).star(star).map(Star::name).orElse(""), StarWar.UNREST_DAYS);
    }

    private static boolean mayComeBack(MinecraftServer server, UUID town, String empire) {
        return Empires.relation(server, town, empire).stance() == Stance.WAR && !EmpireLand.of(EmpireRealms.land(server), empire).isEmpty()
                && Empires.get(empire).filter(e -> dev.primordia.core.voyage.EmpireRules.raidsColonies(e.trait())).isPresent();
    }

    private static String back(UUID town, int star, String empire) {
        return Talks.mark(BACK, town, star + "|" + empire);
    }

    /**
     * A dawn at a colony: whoever lost its star to the town in the last days raids it, once ({@link EmpireMinds#raidColony}). Not while the town
     * is still being left alone after other trouble, and not once there is peace. Returns whether it came.
     */
    static boolean comesBack(MinecraftServer server, Outpost o, long today) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        int star = EmpireRealms.planetStar(server, o.planet()).map(Star::address).orElse(-1);
        String start = back(o.town(), star, "");
        for (String key : d.marks.keySet().stream().filter(k -> k.startsWith(start)).toList()) {
            String empire = key.substring(start.length());
            long since = today - d.marks.get(key);
            if (since > StarWar.UNREST_DAYS || !mayComeBack(server, o.town(), empire)) {
                d.marks.remove(key);
                d.setDirty();
            } else if (since > 0 && !dev.primordia.core.voyage.Threats.calm(today, ColonyThreats.lastTrouble(server, o.town()))
                    && EmpireMinds.raidColony(server, empire, o.town(), star)) return true;
        }
        return false;
    }

    /** An empire has raided a town's colony at a star: if it had lost that star to the town, that was its one raid for it. */
    static void cameBack(MinecraftServer server, UUID town, int star, String empire) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (d.marks.remove(back(town, star, empire)) != null) d.setDirty();
    }

    /** Tests: whether an empire has still to come back for a star; and as if it had lost it on this day. */
    public static boolean forTestsVowed(MinecraftServer server, UUID town, int star, String empire) {
        return EmpireRealms.Data.get(server).marks.containsKey(back(town, star, empire));
    }

    public static void forTestsVow(MinecraftServer server, UUID town, int star, String empire, long day) {
        EmpireRealms.Data.get(server).marks.put(back(town, star, empire), day);
    }

    private static String wonOn(UUID town, int star) {
        return Talks.mark("won_on", town, String.valueOf(star));
    }

    /** Dawns a star a town took by war still pays it half for, or 0: over by itself, or as soon as soldiers enough are posted at its colonies there. */
    public static int unrest(MinecraftServer server, UUID town, int star) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Long day = d.marks.get(wonOn(town, star));
        if (day == null) return 0;
        long since = WorldClock.day(server) - day;
        if (since >= StarWar.UNREST_DAYS) {
            d.marks.remove(wonOn(town, star));
            d.setDirty();
            return 0;
        }
        int soldiers = 0;
        for (Outpost o : Voyage.Data.get(server).outposts(town).values())
            if (star(server, o.planet()) == star) soldiers += dev.primordia.neoforge.civ.war.ColonyPosts.of(server, o).here().size();
        return StarWar.unrest(since, soldiers);
    }

    /** Tests: a town took a star by war on this day. */
    public static void forTestsWon(MinecraftServer server, UUID town, int star, long day) {
        EmpireRealms.Data.get(server).marks.put(wonOn(town, star), day);
    }

    /** A star was taken by force: every other empire the town has met remembers it, the loser's allies the most. */
    private static void heard(MinecraftServer server, UUID town, String loser, int star) {
        Long mercy = EmpireRealms.Data.get(server).marks.remove(mercy(town, loser, star));
        for (var x : EmpireRealms.realms(server).entrySet()) {
            String other = x.getKey();
            if (other.equals(loser) || !Relations.ledger(server).known(Side.town(town), Empire.side(other))) continue;
            double size = StarMemory.heard(Standing.row(EmpireDeeds.TOOK_THEIR_STAR, x.getValue().empire()), Empires.between(server, other, loser) == Stance.ALLIED, mercy != null && mercy > 0);
            Standing.feel(server, town, other, EmpireDeeds.TOOK_THEIR_STAR, size, null);
        }
    }

    private static String mercy(UUID town, String empire, int star) {
        return Talks.mark("mercy", town, empire + "|" + star);
    }

    /**
     * A ship of an empire a town is at war with was stopped, spared or sunk by one of the town
     * ({@link StarMemory#SPARED}, {@link StarMemory#SUNK}): counted for the star it was over, until that star is won or the war ends.
     */
    static void ship(ServerPlayer by, String empire, int what) {
        UUID town = Voyage.town(by).map(Town::id).orElse(null);
        if (town == null || empire.isEmpty() || !atWar(by.server, town, empire)) return;
        EmpireRealms.Data d = EmpireRealms.Data.get(by.server);
        d.marks.merge(mercy(town, empire, Galaxies.at(by).address()), (long) what, Long::sum);
        d.setDirty();
    }

    public static void forTestsShip(ServerPlayer by, String empire, int what) {
        ship(by, empire, what);
    }

    // ---- a people's star --------------------------------------------------------------------------------------

    private static final String PEOPLE = "people_star";

    /**
     * A planet's own people bring their star to a town that is their friend: only where no empire, no other town and
     * not the Gloam hold it. Returns whether it is the town's by them now.
     */
    public static boolean peopleJoin(MinecraftServer server, UUID town, String planet) {
        int star = star(server, planet);
        if (star < 0 || TownSavedData.get(server).get(town).isEmpty()) return false;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = Talks.mark(PEOPLE, town, planet);
        var g = Galaxies.galaxy(server);
        UUID holds = EmpireRealms.townStars(server).get(star);
        if (d.marks.containsKey(key) && town.equals(holds)) return true;
        if (star == g.home().address() || g.star(star).filter(g::gloam).isPresent() || EmpireRealms.land(server).containsKey(star) || holds != null && !holds.equals(town)
                || anothersColony(server, planet, town)) return false;
        EmpireRealms.give(server, star, town);
        d.marks.put(key, (long) star);
        d.setDirty();
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.star.people", g.star(star).map(Star::name).orElse("?"));
        VoyageMoments.starJoined(server, town, planet, star);
        return true;
    }

    /** A planet's people go to space as an empire of their own: the star they had brought a town is theirs again. */
    static void peopleRise(MinecraftServer server, String planet) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        for (var x : List.copyOf(d.marks.entrySet())) {
            String[] parts = x.getKey().split("\\|", 3);
            if (!parts[0].equals(PEOPLE) || !parts[2].equals(planet)) continue;
            d.marks.remove(x.getKey());
            EmpireRealms.land(server).remove((int) (long) x.getValue(), EmpireLand.TOWN + parts[1]);
            d.setDirty();
        }
    }

    /** A star a people brought is the town's only while they live there. */
    public static void peopleGone(MinecraftServer server) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        for (var x : List.copyOf(d.marks.entrySet())) {
            String[] parts = x.getKey().split("\\|", 3);
            if (!parts[0].equals(PEOPLE) || dev.primordia.neoforge.voyage.people.PeopleStars.live(server, parts[2])) continue;
            int star = (int) (long) x.getValue();
            d.marks.remove(x.getKey());
            EmpireRealms.land(server).remove(star, EmpireLand.TOWN + parts[1]);
            d.setDirty();
            Empires.tell(server, UUID.fromString(parts[1]), Notify.Tone.DANGER, "voyage.star.people_gone", Galaxies.galaxy(server).star(star).map(Star::name).orElse("?"));
        }
    }

    /** The planet of a star that whoever holds it lives on, by id. */
    static Optional<String> living(MinecraftServer server, Star s) {
        Optional<String> began = EmpireRealms.Data.get(server).young.stream().filter(y -> y.home() == s.address()).map(YoungEmpire::planet).findFirst();
        return began.or(() -> Optional.of(EmpireLand.raisedPlanet(s)).filter(i -> i >= 0).map(i -> dev.primordia.core.galaxy.StarPlanets.id(s.address(), i).dimension()));
    }

    /** The world an empire lived on at a star was broken: nobody holds the star now, and an empire with none left is no more. */
    static void lost(MinecraftServer server, UUID town, int star, String planet, String empire) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        EmpireRealms.land(server).remove(star);
        d.raw.remove(star);
        d.settled.remove(planet);
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empire);
        if (realm != null && realm.home() == star) d.ended.add(star);
        d.setDirty();
        Jobs.withdraw(server, town, star);
        if (EmpireLand.of(EmpireRealms.land(server), empire).isEmpty()) Empires.tell(server, town, Notify.Tone.NEWS, "voyage.star_war.ended", name(empire));
    }

    private static String captures(UUID town, String empire) {
        return Talks.mark("captures", town, empire);
    }

    /** How many stars a town has taken from an empire in the war they are in. */
    static int taken(MinecraftServer server, UUID town, String empire) {
        return (int) (long) EmpireRealms.Data.get(server).marks.getOrDefault(captures(town, empire), 0L);
    }

    /** A war begins or ends: its captures are counted afresh. */
    static void afresh(MinecraftServer server, UUID town, String empire) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String ships = Talks.mark("mercy", town, empire) + "|";
        if (d.marks.remove(captures(town, empire)) != null | d.marks.keySet().removeIf(k -> k.startsWith(ships))) d.setDirty();
    }
}

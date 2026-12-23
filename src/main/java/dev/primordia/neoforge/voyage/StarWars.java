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
import dev.primordia.core.galaxy.YoungEmpire;
import dev.primordia.core.voyage.fight.StarWar;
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
        String empire = EmpireRealms.empireAt(server, star).orElse(null);
        if (empire == null) return;
        EmpireHails.gain(server, town, empire, star, "won");
        Standing.feel(server, town, empire, EmpireDeeds.TOOK_STAR);
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        int lost = (int) (long) d.marks.merge(captures(town, empire), 1L, Long::sum);
        d.setDirty();
        List<Integer> left = EmpireLand.of(EmpireRealms.land(server), empire);
        if (left.isEmpty()) {
            Empires.tell(server, town, Notify.Tone.NEWS, "voyage.star_war.ended", name(empire));
            return;
        }
        if (!StarWar.givesUp(lost, left.size(), star * 31L + WorldClock.now(server))) return;
        Empires.tell(server, town, Notify.Tone.NEWS, "voyage.star_war.gives_up", name(empire));
        java.util.Set<Integer> others = new java.util.HashSet<>();
        EmpireRealms.colonies(server, (at, t) -> { if (!t.equals(town)) others.add(at); });
        for (int s : left) if (!others.contains(s)) EmpireHails.gain(server, town, empire, s, "ceded");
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
        if (EmpireRealms.Data.get(server).marks.remove(captures(town, empire)) != null) EmpireRealms.Data.get(server).setDirty();
    }
}

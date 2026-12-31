package dev.primordia.core.galaxy;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpirePolitics;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.function.ToIntFunction;

/**
 * Who holds which star, and what wars do to it each dawn: in a war, a border star changes hands every second day. A home star never changes hands between empires, though a town can take it. The Gloam hold their seventh and
 * are never on this map. A holder is an empire id, or {@link #TOWN} and a town's id. Pure: it moves the map it is
 * given and says what happened.
 */
public final class EmpireLand {
    private EmpireLand() {}

    /** How far from a star of its own an empire settles, fights and has neighbours: a level 2 drive's hop. */
    public static final double REACH = DriveRange.of(2);
    /** A war moves a star every this many days. */
    public static final int TAKE_DAYS = 2;
    /** What a town's stars are held as, before its id. */
    public static final String TOWN = "town:";
    /** What comes before a star's address where a planet's id could stand. */
    public static final String STAR = "#";

    /** The star's address in a place written {@code STAR + address}, or -1 for any other place. */
    public static int star(String place) {
        if (place == null || !place.startsWith(STAR)) return -1;
        try {
            return Integer.parseInt(place.substring(STAR.length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Which of a star's planets an empire lives on and raises: the first that is mild by nature, else the first there is; -1 for none. */
    public static int raisedPlanet(Star s) {
        for (Star.Stub stub : s.planets()) if (StarPlanets.climate(s.kind(), stub) == dev.primordia.core.planetgen.RolledPlanet.Climate.MILD) return stub.index();
        return s.planets().isEmpty() ? -1 : s.planets().get(0).index();
    }

    /** From a star to the nearest of these, or a very long way if there are none. */
    static double gap(Galaxy g, Star s, Collection<Integer> stars) {
        double best = 1e9;
        for (int a : stars) best = Math.min(best, g.stars().get(a).distance(s));
        return best;
    }

    /** The stars a world begins with, by address. */
    public static Map<Integer, String> start(Map<String, EmpireGen.Realm> realms) {
        Map<Integer, String> land = new TreeMap<>();
        realms.values().forEach(r -> r.stars().forEach(a -> land.putIfAbsent(a, r.id())));
        return land;
    }

    /** Drops holders that are gone (a datapack took an empire away) and gives every empire its home star, unless a town has taken it. */
    public static void mend(Map<String, EmpireGen.Realm> realms, Map<Integer, String> land) {
        mend(realms, land, Set.of());
    }

    /** {@link #mend(Map, Map)}, but for the home stars of empires that were ended for good. */
    public static void mend(Map<String, EmpireGen.Realm> realms, Map<Integer, String> land, Set<Integer> ended) {
        land.values().removeIf(h -> !h.startsWith(TOWN) && !realms.containsKey(h));
        realms.values().stream().filter(r -> !ended.contains(r.home())).forEach(r -> land.compute(r.home(), (star, h) -> h != null && h.startsWith(TOWN) ? h : r.id()));
    }

    /** The stars one holder has, by address. */
    public static List<Integer> of(Map<Integer, String> land, String holder) {
        List<Integer> out = new ArrayList<>();
        land.forEach((a, h) -> { if (h.equals(holder)) out.add(a); });
        out.sort(null);
        return out;
    }

    /** The pairs of empires that have dealings ({@link EmpirePolitics#pair}): the written ones, and any whose stars are in reach of each other. */
    public static Set<String> neighbours(Galaxy g, Map<String, EmpireGen.Realm> realms, Map<Integer, String> land) {
        Set<String> out = new HashSet<>();
        List<String> written = realms.values().stream().filter(r -> r.people() == 0).map(EmpireGen.Realm::id).toList();
        for (String a : written) for (String b : written) if (a.compareTo(b) < 0) out.add(EmpirePolitics.pair(a, b));
        land.forEach((star, holder) -> { if (realms.containsKey(holder)) beside(g, realms, land, star, holder, out); });
        return out;
    }

    /** {@link #neighbours(Galaxy, Map, Map)}, only the pairs one empire is in. */
    public static Set<String> neighbours(Galaxy g, Map<String, EmpireGen.Realm> realms, Map<Integer, String> land, String of) {
        Set<String> out = new HashSet<>();
        EmpireGen.Realm self = realms.get(of);
        if (self == null) return out;
        if (self.people() == 0) realms.values().forEach(r -> { if (r.people() == 0 && !r.id().equals(of)) out.add(EmpirePolitics.pair(of, r.id())); });
        for (int star : of(land, of)) beside(g, realms, land, star, of, out);
        return out;
    }

    private static void beside(Galaxy g, Map<String, EmpireGen.Realm> realms, Map<Integer, String> land, int star, String holder, Set<String> out) {
        for (Star s : g.near(g.stars().get(star), REACH)) {
            String other = land.get(s.address());
            if (other != null && !other.equals(holder) && realms.containsKey(other)) out.add(EmpirePolitics.pair(holder, other));
        }
    }

    /** The star of {@code from}'s nearest to a place, its home star aside. */
    public static Optional<Integer> border(Galaxy g, Map<Integer, String> land, EmpireGen.Realm from, Collection<Integer> to) {
        return of(land, from.id()).stream().filter(a -> a != from.home())
                .min(Comparator.comparingDouble((Integer a) -> gap(g, g.stars().get(a), to)).thenComparing(a -> a));
    }

    /**
     * One dawn of wars, after {@link EmpirePolitics#wars}: in a war, every {@link #TAKE_DAYS} days its winner takes a
     * border star of the loser's within reach. Which side has the better of a whole war is drawn when it begins, in
     * proportion to the two strengths. A war where neither side is awake stands still. Settling is an empire's own
     * turn now ({@code mind.EmpireTurns}).
     *
     * @param awake the empires near a player, or null for all of them
     */
    public static List<EmpirePolitics.Event> wars(Galaxy g, Map<String, EmpireGen.Realm> realms, Map<Integer, String> land, RelationLedger ledger,
                                                  Set<String> awake, ToIntFunction<String> strength, long day, long seed, long now, long dayTicks) {
        List<EmpirePolitics.Event> out = new ArrayList<>();
        List<String> ids = EmpirePolitics.dealing(ledger, realms.keySet(), awake);
        for (int i = 0; i < ids.size(); i++) for (int j = i + 1; j < ids.size(); j++) {
            String a = ids.get(i), b = ids.get(j);
            if (awake != null && !awake.contains(a) && !awake.contains(b)) continue;
            Relation rel = ledger.get(Empire.side(a), Empire.side(b));
            long days = (now - rel.stanceSince()) / dayTicks;
            if (rel.stance() != Stance.WAR || days <= 0 || days % TAKE_DAYS != 0) continue;
            int pa = Math.max(1, strength.applyAsInt(a)), pb = Math.max(1, strength.applyAsInt(b));
            boolean aWins = new SplittableRandom(seed * 31 + EmpirePolitics.pair(a, b).hashCode() * 1_000_003L + rel.stanceSince()).nextDouble() < (double) pa / (pa + pb);
            String winner = aWins ? a : b, loser = aWins ? b : a;
            List<Integer> mine = of(land, winner);
            border(g, land, realms.get(loser), mine).filter(s -> gap(g, g.stars().get(s), mine) <= REACH).ifPresent(s -> {
                land.put(s, winner);
                out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.STAR_TAKEN, winner, loser, STAR + s, day));
            });
        }
        return out;
    }

    /** Whether a star outside the Gloam's seventh is within a hop of it. */
    public static boolean bordersGloam(Galaxy g, Star s) {
        return !g.gloam(s) && g.near(s, REACH).stream().anyMatch(g::gloam);
    }
}

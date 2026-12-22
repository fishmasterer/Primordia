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

/**
 * Who holds which star, and what the empires do about it each dawn: settle a free star within reach, and in a war take
 * a border star every second day. A home star never changes hands between empires. The Gloam hold their seventh and
 * are never on this map. A holder is an empire id, or {@link #TOWN} and a town's id. Pure: it moves the map it is
 * given and says what happened.
 */
public final class EmpireLand {
    private EmpireLand() {}

    /** How far from a star of its own an empire settles, fights and has neighbours: a level 2 drive's hop. */
    public static final double REACH = DriveRange.of(2);
    /** An empire this big settles no more, and one this big wins no more in a war. */
    public static final int SETTLED_MAX = 8, HELD_MAX = 12;
    /** A war moves a star every this many days. */
    public static final int TAKE_DAYS = 2;
    /** What a town's stars are held as, before its id. */
    public static final String TOWN = "town:";
    /** What comes before a star's address where a planet's id could stand. */
    public static final String STAR = "#";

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

    /** Drops holders that are gone (a datapack took an empire away) and gives every empire its home star. */
    public static void mend(Map<String, EmpireGen.Realm> realms, Map<Integer, String> land) {
        land.values().removeIf(h -> !h.startsWith(TOWN) && !realms.containsKey(h));
        realms.values().forEach(r -> land.put(r.home(), r.id()));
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
        for (EmpireGen.Realm a : realms.values()) for (EmpireGen.Realm b : realms.values())
            if (a.id().compareTo(b.id()) < 0 && a.people() == 0 && b.people() == 0) out.add(EmpirePolitics.pair(a.id(), b.id()));
        for (var x : land.entrySet()) for (var y : land.entrySet())
            if (x.getKey() < y.getKey() && !x.getValue().equals(y.getValue()) && realms.containsKey(x.getValue()) && realms.containsKey(y.getValue())
                    && g.stars().get(x.getKey()).distance(g.stars().get(y.getKey())) <= REACH) out.add(EmpirePolitics.pair(x.getValue(), y.getValue()));
        return out;
    }

    /** The star of {@code from}'s nearest to a place, its home star aside. */
    public static Optional<Integer> border(Galaxy g, Map<Integer, String> land, EmpireGen.Realm from, Collection<Integer> to) {
        return of(land, from.id()).stream().filter(a -> a != from.home())
                .min(Comparator.comparingDouble((Integer a) -> gap(g, g.stars().get(a), to)).thenComparing(a -> a));
    }

    /**
     * One dawn, after {@link EmpirePolitics#dawn} has moved the stances.
     *
     * @param closed stars nobody may settle: the ones towns hold through their colonies
     */
    public static List<EmpirePolitics.Event> dawn(Galaxy g, Map<String, EmpireGen.Realm> realms, Map<Integer, String> land, Set<Integer> closed,
                                                  RelationLedger ledger, long day, long seed, long now, long dayTicks) {
        List<EmpirePolitics.Event> out = new ArrayList<>();
        List<String> ids = new ArrayList<>(new TreeMap<>(realms).keySet());
        // Wars first, so ground just won isn't settled over.
        for (int i = 0; i < ids.size(); i++) for (int j = i + 1; j < ids.size(); j++) {
            String a = ids.get(i), b = ids.get(j);
            Relation rel = ledger.get(Empire.side(a), Empire.side(b));
            long days = (now - rel.stanceSince()) / dayTicks;
            if (rel.stance() != Stance.WAR || days <= 0 || days % TAKE_DAYS != 0) continue;
            // One side has the better of a whole war, by a draw made when it began.
            boolean luck = new SplittableRandom(seed * 31 + EmpirePolitics.pair(a, b).hashCode() * 1_000_003L + rel.stanceSince()).nextBoolean();
            boolean fa = realms.get(a).empire().temperament().fights(), fb = realms.get(b).empire().temperament().fights();
            boolean aWins = fa == fb ? luck : fa;
            String winner = aWins ? a : b, loser = aWins ? b : a;
            List<Integer> mine = of(land, winner);
            if (mine.size() >= HELD_MAX) continue;
            border(g, land, realms.get(loser), mine).filter(s -> gap(g, g.stars().get(s), mine) <= REACH).ifPresent(s -> {
                land.put(s, winner);
                out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.STAR_TAKEN, winner, loser, STAR + s, day));
            });
        }
        Set<Integer> held = new HashSet<>(land.keySet());
        held.addAll(closed);
        for (String id : ids) {
            List<Integer> mine = of(land, id);
            // The bigger it is the slower it grows: about every eighth dawn from one star, every thirtieth from seven.
            if (mine.size() >= SETTLED_MAX || new SplittableRandom(seed * 31 + id.hashCode() * 7919L + day * 0x9E3779B97F4A7C15L).nextInt(4 + 4 * mine.size()) != 0) continue;
            EmpireGen.nearestFree(g, mine, held).ifPresent(s -> {
                land.put(s.address(), id);
                held.add(s.address());
                out.add(new EmpirePolitics.Event(EmpirePolitics.Kind.STAR_SETTLED, id, "", STAR + s.address(), day));
            });
        }
        return out;
    }

    /** Whether a star outside the Gloam's seventh is within a hop of it. */
    public static boolean bordersGloam(Galaxy g, Star s) {
        return !g.gloam(s) && g.stars().stream().anyMatch(o -> g.gloam(o) && o.distance(s) <= REACH);
    }
}

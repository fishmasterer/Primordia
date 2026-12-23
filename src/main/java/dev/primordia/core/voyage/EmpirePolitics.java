package dev.primordia.core.voyage;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.ToIntFunction;

/**
 * What the empires' wars come to each dawn (voyage.md, "Empires and spice", layer 2): a war ends after a few days, and
 * its winner, by strength, takes one of the loser's Trade Posts. No empire ever loses its last post. The Gloam are at
 * war with every empire, always. What empires choose to do to each other is their minds' turn ({@code mind.EmpireTurns});
 * this only ends what they began. Pure: it moves the ledger and the post map it is given and reports what happened.
 */
public final class EmpirePolitics {
    private EmpirePolitics() {}

    /** Days a war between two empires lasts, and one with a neighbour who brokers peace between them. */
    public static final int WAR_DAYS = 6, BROKERED_DAYS = 3;
    /** Where two empires' meter rests after their war. */
    public static final int AFTER_WAR = -5;
    /** The most missed dawns made up at once. */
    public static final int CATCH_UP = 3;

    public enum Kind { WAR, ALLIANCE, PEACE, POST_TAKEN, STAR_SETTLED, STAR_TAKEN, STAR_GIVEN, DEVELOPED, RAID, RAID_WON, RAID_HELD }

    /**
     * Something that happened between two empires.
     *
     * @param a      for a war, the one that declared it; for a taken post or star, the one that took it; for a raid, the raider
     * @param planet the planet whose post changed hands, the star that did as "#" and its address, or ""
     */
    public record Event(Kind kind, String a, String b, String planet, long day) {}

    private static SplittableRandom rng(long seed, String a, String b, long day) {
        return new SplittableRandom(seed * 31 + a.hashCode() * 1_000_003L + b.hashCode() * 7919L + day * 0x9E3779B97F4A7C15L);
    }

    /** Two empires' ids in one order, as {@code near} holds them. */
    public static String pair(String a, String b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    /**
     * One dawn of wars. A war where neither side is awake stands still, as the galaxy does with nobody near.
     *
     * @param empires  every empire by id
     * @param owners   planet id to the empire that runs its post; a taken post is moved here
     * @param awake    the empires near a player, or null for all of them
     * @param strength an empire's strength ({@code mind.Means#strength}): a war's winner is drawn in proportion
     * @param now      the world clock, for the ledger's stance times
     * @param dayTicks ticks in a day on that clock
     */
    public static List<Event> wars(RelationLedger ledger, Map<String, Empire> empires, Map<String, String> owners, Set<String> awake,
                                   ToIntFunction<String> strength, long day, long seed, long now, long dayTicks) {
        List<Event> out = new ArrayList<>();
        List<String> ids = dealing(ledger, empires.keySet(), awake);
        for (int i = 0; i < ids.size(); i++) for (int j = i + 1; j < ids.size(); j++) {
            String a = ids.get(i), b = ids.get(j);
            Empire ea = empires.get(a), eb = empires.get(b);
            Side sa = Empire.side(a), sb = Empire.side(b);
            if (ea.core() || eb.core()) {
                // The Gloam and everyone else: war, with nothing to say about it.
                Relation r = ledger.get(sa, sb);
                if (r.stance() != Stance.WAR || r.meter() != RelationRules.MIN) ledger.restore(sa, sb, new Relation(RelationRules.MIN, Stance.WAR, Math.max(1, r.stanceSince()), 0, 0));
                continue;
            }
            Relation rel = ledger.get(sa, sb);
            if (rel.stance() != Stance.WAR || awake != null && !awake.contains(a) && !awake.contains(b)) continue;
            if (now - rel.stanceSince() < (brokered(ledger, empires, a, b) ? BROKERED_DAYS : WAR_DAYS) * dayTicks) continue;
            ledger.restore(sa, sb, new Relation(AFTER_WAR, Stance.NEUTRAL, Math.max(1, now), 0, 0));
            out.add(new Event(Kind.PEACE, a, b, "", day));
            SplittableRandom r = rng(seed, a, b, day);
            int pa = Math.max(1, strength.applyAsInt(a)), pb = Math.max(1, strength.applyAsInt(b));
            boolean aWins = r.nextDouble() < (double) pa / (pa + pb);
            String winner = aWins ? a : b, loser = aWins ? b : a;
            List<String> held = new ArrayList<>();
            owners.forEach((planet, owner) -> { if (owner.equals(loser)) held.add(planet); });
            held.sort(null);
            if (held.size() > 1 && owners.containsValue(winner)) { // empires further out have no posts here, and win none
                String planet = held.get(r.nextInt(held.size()));
                owners.put(planet, winner);
                out.add(new Event(Kind.POST_TAKEN, winner, loser, planet, day));
            }
        }
        return out;
    }

    /**
     * The empires a dawn has to look at, in order: all of the core's, and of the Reach's thousands only those awake and
     * those somebody awake has met. The rest have no quarrel that could move while nobody is near.
     */
    public static List<String> dealing(RelationLedger ledger, Set<String> all, Set<String> awake) {
        List<String> out = new ArrayList<>(all);
        if (awake != null) {
            Set<String> met = new java.util.HashSet<>(awake);
            for (String a : awake) ledger.relationsOf(Empire.side(a)).keySet().forEach(s -> { if (s.is(Empire.SIDE)) met.add(Empire.idOf(s)); });
            out.removeIf(id -> id.startsWith(dev.primordia.core.galaxy.EmpireGen.REACH) && !met.contains(id));
        }
        out.sort(null);
        return out;
    }

    /** Whether a third empire that brokers peace has met both. */
    private static boolean brokered(RelationLedger ledger, Map<String, Empire> empires, String a, String b) {
        for (var e : empires.entrySet())
            if (e.getValue().temperament().brokers() && !e.getKey().equals(a) && !e.getKey().equals(b)
                    && ledger.known(Empire.side(e.getKey()), Empire.side(a)) && ledger.known(Empire.side(e.getKey()), Empire.side(b))) return true;
        return false;
    }
}

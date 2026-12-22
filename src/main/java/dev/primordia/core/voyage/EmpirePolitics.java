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

/**
 * What the empires do to each other each dawn (voyage.md, "Empires and spice", layer 2), the way Civilization's rival
 * cities act on each other: meters drift by trait and chance, friends ally, enemies go to war, a war ends after a few
 * days, and its winner takes one of the loser's Trade Posts. No empire ever loses its last post. The Gloam are at
 * war with every empire, always. Pure: it moves the ledger and the post map it is given and reports what happened.
 */
public final class EmpirePolitics {
    private EmpirePolitics() {}

    /** Days a war between two empires lasts, and one with a neighbour who brokers peace between them. */
    public static final int WAR_DAYS = 6, BROKERED_DAYS = 3;
    /** One stance may change each dawn for this many empires. */
    public static final int EMPIRES_A_CHANGE = 8;
    /** Where two empires' meter rests after their war. */
    public static final int AFTER_WAR = -5;
    /** How far chance moves a pair's meter each dawn, either way. */
    public static final int CHANCE = 4;
    /** The extra drift between an empire and one of a temperament it cools toward. */
    public static final int COOLS = -3;
    /** The most missed dawns made up at once. */
    public static final int CATCH_UP = 3;

    public enum Kind { WAR, ALLIANCE, PEACE, POST_TAKEN, STAR_SETTLED, STAR_TAKEN, STAR_GIVEN }

    /**
     * Something that happened between two empires.
     *
     * @param a      for a war, the one that declared it; for a taken post or star, the one that took it
     * @param planet the planet whose post changed hands, the star that did as "#" and its address, or ""
     */
    public record Event(Kind kind, String a, String b, String planet, long day) {}

    private static SplittableRandom rng(long seed, String a, String b, long day) {
        return new SplittableRandom(seed * 31 + a.hashCode() * 1_000_003L + b.hashCode() * 7919L + day * 0x9E3779B97F4A7C15L);
    }

    /** How a pair's meter moves in a dawn before chance. */
    public static int drift(Empire a, Empire b) {
        Temperament ta = a.temperament(), tb = b.temperament();
        int d = ta.drift() + tb.drift();
        if (ta.cools().contains(b.trait()) || tb.cools().contains(a.trait())) d += COOLS;
        return d;
    }

    /** Two empires' ids in one order, as {@code near} holds them. */
    public static String pair(String a, String b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    /** Whether the first of two empires beats the second: a fighter beats one that isn't, and otherwise it's chance. */
    static boolean beats(Temperament a, Temperament b, boolean chance) {
        return a.fights() == b.fights() ? chance : a.fights();
    }

    public static List<Event> dawn(RelationLedger ledger, Map<String, Empire> empires, Map<String, String> owners, long day, long seed, long now, long dayTicks) {
        return dawn(ledger, empires, owners, null, day, seed, now, dayTicks);
    }

    /**
     * One dawn. Few stances change in one ({@link #EMPIRES_A_CHANGE}), so the news stays readable.
     *
     * @param empires every empire by id
     * @param owners  planet id to the empire that runs its post; a taken post is moved here
     * @param near    the pairs ({@link #pair}) that have dealings, or null for all of them
     * @param now     the world clock, for the ledger's stance times
     * @param dayTicks ticks in a day on that clock
     */
    public static List<Event> dawn(RelationLedger ledger, Map<String, Empire> empires, Map<String, String> owners, Set<String> near, long day, long seed, long now, long dayTicks) {
        List<Event> out = new ArrayList<>();
        List<String> ids = new ArrayList<>(empires.keySet());
        ids.sort(null);
        int changes = Math.max(1, ids.size() / EMPIRES_A_CHANGE);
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
            if (near != null && rel.stance() != Stance.WAR && !near.contains(pair(a, b))) continue;
            SplittableRandom r = rng(seed, a, b, day);
            Temperament ta = ea.temperament(), tb = eb.temperament();
            if (rel.stance() == Stance.WAR) {
                if (now - rel.stanceSince() < (brokered(empires, near, a, b) ? BROKERED_DAYS : WAR_DAYS) * dayTicks) continue;
                ledger.restore(sa, sb, new Relation(AFTER_WAR, Stance.NEUTRAL, Math.max(1, now), 0, 0));
                out.add(new Event(Kind.PEACE, a, b, "", day));
                boolean aWins = beats(ta, tb, r.nextBoolean());
                String winner = aWins ? a : b, loser = aWins ? b : a;
                List<String> held = new ArrayList<>();
                owners.forEach((planet, owner) -> { if (owner.equals(loser)) held.add(planet); });
                held.sort(null);
                if (held.size() > 1 && owners.containsValue(winner)) { // empires further out have no posts here, and win none
                    String planet = held.get(r.nextInt(held.size()));
                    owners.put(planet, winner);
                    out.add(new Event(Kind.POST_TAKEN, winner, loser, planet, day));
                }
                continue;
            }
            int delta = drift(ea, eb) + r.nextInt(-CHANCE, CHANCE + 1);
            // An alliance holds what it has; neutral pairs wander.
            if (rel.stance() == Stance.ALLIED) delta = Math.min(delta, 0) / 2;
            ledger.change(sa, sb, delta, now);
            rel = ledger.get(sa, sb);
            if (changes <= 0 || rel.stance() != Stance.NEUTRAL) continue;
            if (rel.meter() <= Math.max(ta.warAt(), tb.warAt())) {
                if (ledger.setStance(sa, sb, Stance.WAR, now) == RelationLedger.StanceResult.CHANGED) {
                    boolean aDeclares = ta.fights() || !tb.fights() && r.nextBoolean();
                    out.add(new Event(Kind.WAR, aDeclares ? a : b, aDeclares ? b : a, "", day));
                    changes--;
                }
            } else if (rel.meter() >= RelationRules.ALLY_MIN) {
                if (ledger.setStance(sa, sb, Stance.ALLIED, now) == RelationLedger.StanceResult.CHANGED) {
                    out.add(new Event(Kind.ALLIANCE, a, b, "", day));
                    changes--;
                }
            }
        }
        return out;
    }

    /** Whether a third empire that brokers peace has dealings with both. */
    private static boolean brokered(Map<String, Empire> empires, Set<String> near, String a, String b) {
        for (var e : empires.entrySet())
            if (e.getValue().temperament().brokers() && !e.getKey().equals(a) && !e.getKey().equals(b)
                    && (near == null || near.contains(pair(e.getKey(), a)) && near.contains(pair(e.getKey(), b)))) return true;
        return false;
    }
}

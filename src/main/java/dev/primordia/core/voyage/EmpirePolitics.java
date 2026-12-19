package dev.primordia.core.voyage;

import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.RelationRules;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * What the empires do to each other each dawn (voyage.md, "Empires and spice", layer 2), the way Civilization's rival
 * cities act on each other: meters drift by trait and chance, friends ally, enemies go to war, a war ends after a few
 * days, and its winner takes one of the loser's Trade Posts. No empire ever loses its last post. The Gloam are at
 * war with every empire, always. Pure: it moves the ledger and the post map it is given and reports what happened.
 */
public final class EmpirePolitics {
    private EmpirePolitics() {}

    /** Days a war between two empires lasts. */
    public static final int WAR_DAYS = 6;
    /** Where two empires' meter rests after their war. */
    public static final int AFTER_WAR = -5;
    /** The meter at which two neutral empires go to war, and the higher one a Warlike empire needs. */
    public static final int WAR_AT = -60, WARLIKE_WAR_AT = -35;
    /** How far chance moves a pair's meter each dawn, either way. */
    public static final int CHANCE = 4;
    /** A Devout empire's extra drift toward a Warlike one. */
    public static final int DEVOUT_ON_WARLIKE = -3;
    /** The most missed dawns made up at once. */
    public static final int CATCH_UP = 3;

    public enum Kind { WAR, ALLIANCE, PEACE, POST_TAKEN }

    /**
     * Something that happened between two empires.
     *
     * @param a      for a war, the one that declared it; for a taken post, the one that took it
     * @param planet the planet whose post changed hands, or ""
     */
    public record Event(Kind kind, String a, String b, String planet, long day) {}

    private static SplittableRandom rng(long seed, String a, String b, long day) {
        return new SplittableRandom(seed * 31 + a.hashCode() * 1_000_003L + b.hashCode() * 7919L + day * 0x9E3779B97F4A7C15L);
    }

    /** How a pair's meter moves in a dawn before chance. */
    public static int drift(Empire.Trait a, Empire.Trait b) {
        int d = a.drift + b.drift;
        if (a == Empire.Trait.DEVOUT && b == Empire.Trait.WARLIKE || b == Empire.Trait.DEVOUT && a == Empire.Trait.WARLIKE) d += DEVOUT_ON_WARLIKE;
        return d;
    }

    /**
     * One dawn. At most one stance changes a dawn, so the news stays readable.
     *
     * @param empires every empire by id
     * @param owners  planet id to the empire that runs its post; a taken post is moved here
     * @param now     the world clock, for the ledger's stance times
     * @param dayTicks ticks in a day on that clock
     */
    public static List<Event> dawn(RelationLedger ledger, Map<String, Empire> empires, Map<String, String> owners, long day, long seed, long now, long dayTicks) {
        List<Event> out = new ArrayList<>();
        List<String> ids = new ArrayList<>(empires.keySet());
        ids.sort(null);
        boolean stanceChanged = false;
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
            SplittableRandom r = rng(seed, a, b, day);
            Relation rel = ledger.get(sa, sb);
            Empire.Trait ta = ea.traitOrTrader(), tb = eb.traitOrTrader();
            if (rel.stance() == Stance.WAR) {
                if (now - rel.stanceSince() < WAR_DAYS * dayTicks) continue;
                ledger.restore(sa, sb, new Relation(AFTER_WAR, Stance.NEUTRAL, Math.max(1, now), 0, 0));
                out.add(new Event(Kind.PEACE, a, b, "", day));
                // The winner: a Warlike empire beats one that isn't; otherwise chance.
                boolean aWins = ta == Empire.Trait.WARLIKE && tb != Empire.Trait.WARLIKE || !(tb == Empire.Trait.WARLIKE && ta != Empire.Trait.WARLIKE) && r.nextBoolean();
                String winner = aWins ? a : b, loser = aWins ? b : a;
                List<String> held = new ArrayList<>();
                owners.forEach((planet, owner) -> { if (owner.equals(loser)) held.add(planet); });
                held.sort(null);
                if (held.size() > 1) {
                    String planet = held.get(r.nextInt(held.size()));
                    owners.put(planet, winner);
                    out.add(new Event(Kind.POST_TAKEN, winner, loser, planet, day));
                }
                continue;
            }
            int delta = drift(ta, tb) + r.nextInt(-CHANCE, CHANCE + 1);
            // An alliance holds what it has; neutral pairs wander.
            if (rel.stance() == Stance.ALLIED) delta = Math.min(delta, 0) / 2;
            ledger.change(sa, sb, delta, now);
            rel = ledger.get(sa, sb);
            if (stanceChanged || rel.stance() != Stance.NEUTRAL) continue;
            boolean warlike = ta == Empire.Trait.WARLIKE || tb == Empire.Trait.WARLIKE;
            if (rel.meter() <= (warlike ? WARLIKE_WAR_AT : WAR_AT)) {
                if (ledger.setStance(sa, sb, Stance.WAR, now) == RelationLedger.StanceResult.CHANGED) {
                    boolean aDeclares = ta == Empire.Trait.WARLIKE || tb != Empire.Trait.WARLIKE && r.nextBoolean();
                    out.add(new Event(Kind.WAR, aDeclares ? a : b, aDeclares ? b : a, "", day));
                    stanceChanged = true;
                }
            } else if (rel.meter() >= RelationRules.ALLY_MIN) {
                if (ledger.setStance(sa, sb, Stance.ALLIED, now) == RelationLedger.StanceResult.CHANGED) {
                    out.add(new Event(Kind.ALLIANCE, a, b, "", day));
                    stanceChanged = true;
                }
            }
        }
        return out;
    }
}

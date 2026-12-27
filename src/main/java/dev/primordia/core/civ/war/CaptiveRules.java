package dev.primordia.core.civ.war;

import dev.primordia.core.claim.Claimant;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** How many foes a won fight makes captives, how many can be held, who comes to serve and what the rest are sold for (docs/captives.md). Pure. */
public final class CaptiveRules {
    private CaptiveRules() {}

    /** The share of the foes knocked out who are taken; the others get away. */
    public static final double TAKEN = 0.5;
    /** A party guards one captive for so many of its troops. */
    public static final int GUARDS = 2;
    /** A Barracks of this level or better has a Jail for so many. */
    public static final int JAIL_LEVEL = 2, JAIL = 16;
    /** The share of its recruit price that a troop fetches in any city but its own, which pays all of it. */
    public static final double RANSOM = 0.5;
    private static final double[] AGREES = {0.40, 0.30, 0.20, 0.12, 0.06, 0.03};

    /** The most captives a party of so many troops can hold. */
    public static int party(int troops) {
        return Math.max(0, troops) / GUARDS;
    }

    /** The most a town can hold, with Barracks of these levels. */
    public static int jail(List<Integer> barracks) {
        return JAIL * (int) barracks.stream().filter(l -> l >= JAIL_LEVEL).count();
    }

    /** The chance each dawn that one of a rank offers to serve. */
    public static double agrees(Squad.Rank rank) {
        return AGREES[rank.ordinal()];
    }

    /** Who of the beaten doesn't get away: half of all who were knocked out, whoever it happens to be. {@code down} is how many of each stack that was, and so is what comes back. */
    public static List<Integer> caught(List<Integer> down, Random luck) {
        List<Integer> who = new ArrayList<>(), out = new ArrayList<>(Collections.nCopies(down.size(), 0));
        for (int i = 0; i < down.size(); i++) for (int k = 0; k < down.get(i); k++) who.add(i);
        Collections.shuffle(who, luck);
        for (int i : who.subList(0, (int) Math.round(who.size() * TAKEN))) out.set(i, out.get(i) + 1);
        return out;
    }

    /** The best of those, where not all can be held. {@code tiers} is the tier of each stack. */
    public static List<Integer> best(List<Integer> caught, List<Integer> tiers, int room) {
        List<Integer> out = new ArrayList<>(Collections.nCopies(caught.size(), 0));
        int left = Math.max(0, room);
        for (int i : java.util.stream.IntStream.range(0, caught.size()).boxed().sorted(Comparator.comparingInt(i -> -tiers.get(i))).toList()) {
            out.set(i, Math.min(left, caught.get(i)));
            left -= out.get(i);
        }
        return out;
    }

    /** Both at once, where nobody is there to choose. */
    public static List<Integer> taken(List<Integer> down, List<Integer> tiers, int room, Random luck) {
        return best(caught(down, luck), tiers, room);
    }

    /** Some as captives: their wounds are seen to, and what they had learnt and were owed is behind them. */
    public static Squad captive(Squad s) {
        return new Squad(s.id(), s.rank(), s.troop(), s.size(), List.of(), s.species(), s.home(), 0, 0);
    }

    /** What a city pays for each of a stack, before the money scale. */
    public static double ransom(Squad s, UUID city) {
        return SquadTuning.now().price(s.rank().tier()) * (s.home().equals(new Claimant(Claimant.CITY, city)) ? 1 : RANSOM);
    }
}

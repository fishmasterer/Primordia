package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** How many captives can be held and which, who comes to serve and what the rest are sold for (docs/captives.md). Pure. */
public final class CaptiveRules {
    private CaptiveRules() {}

    /** A party guards one captive for so many of its troops. */
    public static final int GUARDS = 2;
    /** A Barracks of this level or better has a Jail for so many. */
    public static final int JAIL_LEVEL = 2, JAIL = 16;
    /** The share of its recruit price that a troop fetches in any city. */
    public static final double RANSOM = 0.25;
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

    /** Who is held of all who were knocked out and live, {@code caught} of each stack: the best, where there isn't room for all. {@code tiers} is the tier of each stack. */
    public static List<Integer> best(List<Integer> caught, List<Integer> tiers, int room) {
        List<Integer> out = new ArrayList<>(Collections.nCopies(caught.size(), 0));
        int left = Math.max(0, room);
        for (int i : java.util.stream.IntStream.range(0, caught.size()).boxed().sorted(Comparator.comparingInt(i -> -tiers.get(i))).toList()) {
            out.set(i, Math.min(left, caught.get(i)));
            left -= out.get(i);
        }
        return out;
    }

    /** Some as captives: their wounds are seen to, and what they had learnt and were owed is behind them. */
    public static Squad captive(Squad s) {
        return new Squad(s.id(), s.rank(), s.troop(), s.size(), List.of(), s.species(), s.home(), 0, 0);
    }

    /** What a city pays for each of a stack, before the money scale. */
    /** The same in credits, for whoever's talents bring so many hundredths more. */
    public static int ransom(Squad s, int more) { return (int) Math.floor(dev.primordia.core.civ.CivTuning.money(ransom(s)) * (100 + more) / 100.0); }

    public static double ransom(Squad s) {
        return SquadTuning.now().price(s.rank().tier()) * RANSOM;
    }
}

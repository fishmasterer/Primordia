package dev.primordia.core.civ.roam;

import dev.primordia.core.civ.war.Squad;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Robbers' hideouts and how one is cleared out (docs/roaming-parties.md, "Hideouts"). As in Bannerlord few go in, their chief comes last with
 * a few about them and offers to settle it between the two of you. Distances in blocks, times in ticks. The numbers are ours and not playtested.
 */
public final class HideoutRules {
    private HideoutRules() {}

    /** How many of a party go in: more would be heard. Bannerlord's number. */
    public static final int GO_IN = 10;
    /** Those who stay at home beside their chief: at least so many, and so many more for each level of the city they rob. */
    public static final int GUARDS = 6, GUARDS_LEVEL = 2;
    /** How many of those come out with their chief at the end. */
    public static final int ABOUT_CHIEF = 3;
    /** Days a hideout is lived in, and days after it fell that robbers keep off its road. */
    public static final int LASTS = 8, QUIET = 5;
    /** How many come to make up for those who fell, each dawn. */
    public static final int JOIN = 2;
    /** The most crates it holds. */
    public static final int STASH = 12;
    /** What lies in the chief's chest for each who stays at home, before the money scale. */
    public static final double CHEST = 50;
    /** How much better the two cities on its road think of whoever cleared it. */
    public static final int THANKS = 5;
    /** Who comes this near sees it without any skill, and may talk to them from this near. */
    public static final int SEEN = 40, TALK = 12;
    /** The share of their health a player has left whom the chief beats alone: knocked out, and not dead. */
    public static final double SPARED = 0.25;
    /** How long the chief waits for an answer before all of them come. */
    public static final int ANSWER = 20 * 20;

    /** How many stay at home, their chief not counted, by the level of the city they rob, 1 to 5. */
    public static int guards(int level) {
        return GUARDS + GUARDS_LEVEL * Math.max(1, Math.min(5, level));
    }

    /** What tiers those are, the first for tier 1. Robbers are never better than Veterans. */
    public static int[] tiers(int level) {
        return RoamRules.tiers(guards(level), Math.min(3, level));
    }

    public static Squad.Rank chief(int level) {
        return level >= 5 ? Squad.Rank.CHAMPION : level >= 3 ? Squad.Rank.ELITE : Squad.Rank.VETERAN;
    }

    /** How many times their health a chief has who fights a player alone, as a leader stands out from a line troop. Not playtested. */
    public static double aloneHealth(int level) {
        return level >= 5 ? 3 : 2.5;
    }

    /** How many times as hard they strike then. */
    public static double aloneBlow(int level) {
        return level >= 5 ? 1.75 : 1.5;
    }

    /** What the chest holds, before the money scale. */
    public static double chest(int level) {
        return CHEST * guards(level);
    }

    /** How many of so many foes wait to come out with their chief: never more than a third. */
    public static int about(int foes) {
        return Math.min(ABOUT_CHIEF, Math.max(0, foes) / 3);
    }

    /** Of stacks of so many, of these tiers, how many of each go in: the best first. */
    public static List<Integer> goIn(List<Integer> fit, List<Integer> tiers) {
        List<Integer> out = new ArrayList<>(java.util.Collections.nCopies(fit.size(), 0));
        int left = GO_IN;
        for (int i : java.util.stream.IntStream.range(0, fit.size()).boxed().sorted(Comparator.comparingInt(i -> -tiers.get(i))).toList()) {
            out.set(i, Math.min(left, Math.max(0, fit.get(i))));
            left -= out.get(i);
        }
        return out;
    }
}

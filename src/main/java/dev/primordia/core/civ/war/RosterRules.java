package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.List;

/**
 * How many troops a party and a garrison hold, what they eat on the road, and who leaves when they are too many, unpaid or hungry.
 * Pure. Wages, learning and wounds are the same as for any {@link Squad} ({@link SquadRules}).
 */
public final class RosterRules {
    private RosterRules() {}

    /** The troops in a party of someone nobody has heard of, for each rank of their name, and with a Marshal in the town. */
    public static final int PARTY = 16, PER_RANK = 8, MARSHAL = 8;
    /** The highest rank a name has. */
    public static final int RANKS = 5;
    /** The troops a garrison holds for each level of each Barracks. */
    public static final int GARRISON = 24;
    /** A party sets out with food for so many days, and carries that many at most. */
    public static final int PACK_DAYS = 3, MOST_DAYS = 10;
    /** Days without pay or food after which some leave, and the share of a stack that does each dawn. */
    public static final int PATIENCE = 2;
    public static final double LEAVE = 0.1;

    /** The most troops a party may have. */
    public static int party(int rank, boolean marshal) {
        return PARTY + PER_RANK * Math.max(0, Math.min(RANKS, rank)) + (marshal ? MARSHAL : 0);
    }

    /** The most troops a town's garrison may have, with Barracks of these levels. */
    public static int garrison(List<Integer> barracks) {
        return GARRISON * barracks.stream().mapToInt(l -> Math.max(1, l)).sum();
    }

    /** How many of its citizens a town can make troops in a day: one for every 20, and one at least. */
    public static int calls(int citizens) {
        return Math.max(1, citizens / 20);
    }

    /** How many more fit under a limit; none if there are too many already, and those stay. */
    public static int room(Roster r, int most) {
        return Math.max(0, most - r.size());
    }

    /** What so many troops eat a day, at home or on the road. */
    public static int eats(int troops) {
        return (int) Math.ceil(Math.max(0, troops) * SquadTuning.now().eats());
    }

    /** The whole days a store of food lasts them. */
    public static int days(int food, int troops) {
        return troops <= 0 ? 0 : Math.max(0, food) / eats(troops);
    }

    /** What is left of a stack at dawn after so many days in a row without pay or food: one in ten leaves, the hurt last. */
    public static Squad leaves(Squad s, int daysWithout) {
        return daysWithout <= PATIENCE || s.size() == 0 ? s : fewer(s, (int) Math.ceil(s.size() * LEAVE));
    }

    /** A stack without {@code n} of its own, the hurt last to go. What those had learnt goes with them. */
    public static Squad fewer(Squad s, int n) {
        int left = Math.max(0, s.size() - Math.max(0, n));
        return left == s.size() ? s : s.withXp(s.size() == 0 ? 0 : (int) ((long) s.xp() * left / s.size())).withSize(left);
    }

    /** One of a party that is over its limit goes: of the lowest rank there is. */
    public static Roster.Split crowded(Roster r, int most, long day) {
        Squad least = r.stacks().stream().min(java.util.Comparator.comparing(Squad::rank).thenComparing(Squad::size)).orElse(null);
        return least == null || r.size() <= most ? new Roster.Split(r, java.util.Optional.empty()) : r.take(least.id(), 1, day);
    }

    /**
     * How many of the fallen of each stack of a garrison are dead, whoever won: each lives by the chance of its tier ({@link WoundTuning}), as on a battlefield.
     *
     * @param fell   how many of each stack fell
     * @param tiers  the tier of each stack
     * @param seen   whether anybody was there to see the fight
     */
    public static List<Integer> dead(List<Integer> fell, List<Integer> tiers, boolean seen, java.util.Random luck) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < fell.size(); i++) {
            int dead = 0;
            for (int k = 0; k < fell.get(i); k++) if (luck.nextDouble() < WoundTuning.now().diesAtHome(tiers.get(i), seen)) dead++;
            out.add(dead);
        }
        return out;
    }

    // ---- morale -----------------------------------------------------------------------------------------------------

    /** A party's morale with nothing to raise or lower it, as in Bannerlord. */
    public static final int MORALE = 50;
    /** What each dawn without pay or food takes from it, and each troop over the limit, down to the most that takes. */
    public static final int UNPAID = 10, HUNGRY = 15, CROWDED = 1, MOST_CROWDED = 20;
    /** What a fight does to it, the most that recent fights do, and how much of it wears off each dawn. */
    public static final int WON = 10, LOST = -20, MOST_SPIRIT = 30, WEARS_OFF = 5;

    /** One thing that raises or lowers a party's morale. */
    public record Reason(String key, int amount) {}

    /** What makes up a party's morale; those that do nothing aren't listed. */
    public static List<Reason> reasons(Roster r, int most, int hungry, int spirit) {
        return reasons(r, most, hungry, spirit, 0);
    }

    /** The same with what a hero who goes with them adds. */
    public static List<Reason> reasons(Roster r, int most, int hungry, int spirit, int heroes) {
        int unpaid = r.stacks().stream().mapToInt(Squad::unpaid).max().orElse(0);
        List<Reason> out = new ArrayList<>(List.of(new Reason("base", MORALE)));
        for (Reason x : List.of(new Reason("spirit", spirit), new Reason("heroes", heroes), new Reason("unpaid", -UNPAID * unpaid), new Reason("hungry", -HUNGRY * hungry),
                new Reason("crowded", -Math.min(MOST_CROWDED, CROWDED * Math.max(0, r.size() - most))))) if (x.amount() != 0) out.add(x);
        return out;
    }

    /** 0 to 100. */
    public static int morale(List<Reason> reasons) {
        return Math.max(0, Math.min(100, reasons.stream().mapToInt(Reason::amount).sum()));
    }

    /** The nerve a fighter starts a battle with beyond its own: a tenth of it either way at the ends. */
    public static double nerve(int morale) {
        return (morale - MORALE) * 0.2;
    }

    /** What a fight leaves of what those before it did. */
    public static int spirit(int was, boolean won) {
        return Math.max(-MOST_SPIRIT, Math.min(MOST_SPIRIT, was + (won ? WON : LOST)));
    }

    /** That a dawn later. */
    public static int wornOff(int spirit) {
        return spirit > 0 ? Math.max(0, spirit - WEARS_OFF) : Math.min(0, spirit + WEARS_OFF);
    }

    // ---- wounds -----------------------------------------------------------------------------------------------------

    /** The day someone hurt on the road is well again: none. A share of them mends each dawn instead. */
    public static final long ROAD = Long.MAX_VALUE;
    /** On the road one in so many of a stack's hurt mends each dawn, and one more with a healer in their town. */
    public static final int MENDS = 5;

    /** These hurt are on the road now. */
    public static Squad marching(Squad s, long day) {
        return s.withHurt(java.util.Collections.nCopies(s.size() - s.fit(day), ROAD));
    }

    /** These hurt are home now, where all of them are well by the next dawn. */
    public static Squad resting(Squad s, long day) {
        return s.withHurt(java.util.Collections.nCopies(s.size() - s.fit(day), day + 1));
    }

    /** A dawn on the road. */
    public static Squad mended(Squad s, long day, boolean healer) {
        return mended(s, day, healer, 0);
    }

    /** The same with the share of them a hero who goes with them mends besides. */
    public static Squad mended(Squad s, long day, boolean healer, double more) {
        int hurt = s.size() - s.fit(day);
        return hurt == 0 ? s : s.withHurt(java.util.Collections.nCopies(Math.max(0, hurt - (int) Math.ceil(hurt * (1.0 / MENDS + more) - 1e-9) - (healer ? 1 : 0)), ROAD));
    }
}

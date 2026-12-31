package dev.primordia.core.civ.war;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.tribe.TribeRules;
import java.util.ArrayList;
import java.util.List;

/**
 * How many troops a party and a garrison hold, what they eat on the road, and who leaves when they are too many, unpaid or hungry.
 * Pure. Wages, learning and wounds are the same as for any {@link Squad} ({@link SquadRules}).
 */
public final class RosterRules {
    private RosterRules() {}

    /** The troops in a party of a town of level 1, for each level its town has above that, and with a Marshal in the town. */
    public static final int PARTY = 30, PER_LEVEL = 25, MARSHAL = 20;
    /** The highest level a town has. */
    public static final int LEVELS = 5;
    /** The troops a garrison holds for each level of each Barracks. */
    public static final int GARRISON = 50;
    /** A party sets out with food for so many days, and carries that many at most. */
    public static final int PACK_DAYS = 3, MOST_DAYS = 10;
    /** The most troops a party may have. */
    public static int party(int townLevel, boolean marshal) {
        return PARTY + PER_LEVEL * (Math.max(1, Math.min(LEVELS, townLevel)) - 1) + (marshal ? MARSHAL : 0);
    }

    /** The most troops a town's garrison may have, with Barracks of these levels. */
    public static int garrison(List<Integer> barracks) {
        return GARRISON * barracks.stream().mapToInt(l -> Math.max(1, l)).sum();
    }

    /** How many of its citizens a town can make troops in a day: one for every 7, and one at least. */
    public static int calls(int citizens) {
        return Math.max(1, citizens / 7);
    }

    /** How many more fit under a limit; none if there are too many already, and those stay. */
    public static int room(Roster r, int most) {
        return Math.max(0, most - r.size());
    }

    /** The most of its own citizens a town can have under arms: the free guard, and some from each House, more from a raised one. */
    public static int raises(List<Integer> houses) {
        SquadTuning n = SquadTuning.now();
        return n.freeGuard() + houses.stream().mapToInt(l -> (int) (n.perHouse() * BuildingLevels.factor(Math.max(1, l)))).sum();
    }

    /** What so many troops eat a day on the road: as much as so many citizens ({@link TribeRules#upkeep}), which is less each past the first 20. */
    public static int eats(int troops) {
        return (int) Math.ceil(TribeRules.upkeep(troops) * SquadTuning.now().eats());
    }

    /** What a party of so many troops and captives eats a day, {@code free} of its troops nothing ({@link #free}). */
    public static int eats(int mouths, int free) {
        return eats(Math.max(0, mouths - Math.max(0, free)));
    }

    /** How many of these troops eat nothing: a town has one free guard, and {@code before} of its troops have had their share of it. */
    public static int free(int troops, int before) {
        return Math.max(0, Math.min(troops, SquadTuning.now().freeGuard() - before));
    }

    /** The same with nobody on the road. */
    public static int eatsHome(int troops, int captives) {
        return eatsHome(troops, captives, 0);
    }

    /** What a garrison and the captives in its Jail eat a day at home: each as a citizen past the first 20 does. The free guard eats nothing, and those of the town who are {@code out} on the road come first in it. */
    public static int eatsHome(int troops, int captives, int out) {
        return (int) Math.ceil(TribeRules.UPKEEP_IN_A_CROWD * (Math.max(0, troops - free(troops, out)) + Math.max(0, captives)) * SquadTuning.now().eats());
    }

    /** What a dawn without food does. The first makes them slow. From the second on they won't leave the town's land, and from the third some fall ill. Nobody leaves for it. */
    public static final int STAYS_AFTER = 2, ILL_AFTER = 3;

    /** How fast they are after so many dawns without food. */
    public static double pace(int hungry) {
        return hungry > 0 ? SquadTuning.now().hungryPace() : 1;
    }

    /** The most days anything says a store lasts. */
    public static final int LASTS = 99;

    /** The whole days a store of food lasts a party. One that eats nothing never runs out. */
    public static int days(int food, int mouths, int free) {
        int eats = eats(mouths, free);
        return mouths <= 0 ? 0 : eats == 0 ? LASTS : Math.min(LASTS, Math.max(0, food) / eats);
    }

    /** A stack without {@code n} of its own, the hurt last to go. What those had learnt goes with them. */
    public static Squad fewer(Squad s, int n) {
        int left = Math.max(0, s.size() - Math.max(0, n));
        return left == s.size() ? s : s.withXp(s.size() == 0 ? 0 : (int) ((long) s.xp() * left / s.size())).withSize(left);
    }

    /** How many leave each dawn while there are more than fit: a quarter of those too many, and one at least. */
    public static int crowded(int troops, int most) {
        return troops <= most ? 0 : Math.max(1, (troops - most) / 4);
    }

    /** What an unpaid garrison loses each dawn beside those its morale loses it, however few were unpaid. */
    public static final int UNPAID_GARRISON = 5;
    /** With morale under this some leave each dawn, and no more of them than the chance of a troop of level {@code MANY_LEVEL} would take. */
    public static final double LEAVES_UNDER = 10, MANY_LEVEL = 20;

    /** The chance at dawn that a troop of this level leaves with this morale, which can be below 0. */
    public static double leaves(double level, double morale) {
        return morale >= LEAVES_UNDER ? 0 : 1 - Math.pow(Math.min(1, level / 100), (LEAVES_UNDER - morale) / 100);
    }

    /** What is left after a dawn with this morale: each may leave by its own chance, the last stack asked first, and in a stack the hurt. */
    public static Roster disheartened(Roster r, double morale, java.util.Random luck) {
        int most = (int) (r.size() * leaves(MANY_LEVEL, morale));
        List<Squad> out = new ArrayList<>(r.stacks());
        for (int i = out.size() - 1; i >= 0 && most > 0; i--) {
            Squad s = out.get(i);
            double chance = leaves(WoundTuning.now().level(s.rank().tier()), morale);
            int go = 0;
            for (int k = 0; k < s.size() && go < most; k++) if (luck.nextDouble() < chance) go++;
            out.set(i, gone(s, go));
            most -= go;
        }
        return new Roster(out);
    }

    /** Without so many, from the last stack on, and in a stack the hurt first. */
    public static Roster gone(Roster r, int n) {
        List<Squad> out = new ArrayList<>(r.stacks());
        for (int i = out.size() - 1; i >= 0 && n > 0; i--) {
            int go = Math.min(n, out.get(i).size());
            out.set(i, gone(out.get(i), go));
            n -= go;
        }
        return new Roster(out);
    }

    private static Squad gone(Squad s, int n) {
        return n <= 0 ? s : fewer(s, n).withHurt(s.hurt().subList(Math.min(n, s.hurt().size()), s.hurt().size()));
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
    /** What it takes from morale while nobody is paid, or a part of it for a part of them, and while they have nothing to eat. */
    public static final int UNPAID = 20, HUNGRY = 30;
    /** What each dawn without pay adds to recent events, by the share of them, and again for what that share grew. */
    public static final double UNPAID_DAWN = 3;
    /** What a lost fight does to recent events, the most they ever come to, and the share of them that wears off each dawn. */
    public static final double LOST = -20, MOST_SPIRIT = 100, WEARS_OFF = 0.1;

    /** One thing that raises or lowers a party's morale. */
    public record Reason(String key, int amount) {}

    /** What makes up a party's morale; those that do nothing aren't listed. */
    public static List<Reason> reasons(Roster r, int most, int hungry, double spirit) {
        return reasons(r, most, hungry, spirit, 0, 0);
    }

    /** The same with what a hero who goes with them adds, and for how many kinds of food they have with them ({@link Fare}). */
    public static List<Reason> reasons(Roster r, int most, int hungry, double spirit, int heroes, int fare) {
        List<Reason> out = new ArrayList<>(List.of(new Reason("base", MORALE)));
        for (Reason x : List.of(new Reason("spirit", (int) Math.round(spirit)), new Reason("heroes", heroes), new Reason("fare", Fare.morale(fare, hungry)), new Reason("unpaid", (int) -Math.round(UNPAID * unpaid(r))),
                new Reason("hungry", hungry > 0 ? -HUNGRY : 0), new Reason("crowded", (int) -Math.round(Math.sqrt(Math.max(0, r.size() - most)))))) if (x.amount() != 0) out.add(x);
        return out;
    }

    /** The share of their wages that wasn't paid at the last dawn. */
    public static double unpaid(Roster r) {
        double all = r.stacks().stream().mapToDouble(SquadRules::wage).sum();
        return all <= 0 ? 0 : r.stacks().stream().filter(s -> s.unpaid() > 0).mapToDouble(SquadRules::wage).sum() / all;
    }

    /** 0 to 100, as it is shown and as they fight. */
    public static int morale(List<Reason> reasons) {
        return Math.max(0, Math.min(100, sum(reasons)));
    }

    /** The same for who leaves: hunger makes nobody go. */
    public static int stays(List<Reason> reasons) {
        return sum(reasons.stream().filter(r -> !r.key().equals("hungry")).toList());
    }

    /** The same however low it is. */
    public static int sum(List<Reason> reasons) {
        return reasons.stream().mapToInt(Reason::amount).sum();
    }

    /** The courage a fighter starts a battle with beyond its own: 25 either way at the ends. */
    public static double nerve(int morale) {
        return (morale - MORALE) * 0.5;
    }

    /** Recent events with one more. */
    public static double spirit(double was, double more) {
        return Math.max(-MOST_SPIRIT, Math.min(MOST_SPIRIT, was + more));
    }

    /** What a win counts for by where it is: in the open, or at a town that is raided or goes out to raid. */
    public static final double IN_THE_FIELD = 0.5, AT_A_PLACE = 0.6;

    /**
     * What a won fight adds to them: half of the renown it is worth, and a little. Beating a few weak foes is next to nothing.
     *
     * @param ours   the power of the winners as it began ({@link SquadRules#power}), and {@code theirs} of the beaten
     * @param where  {@link #IN_THE_FIELD} or {@link #AT_A_PLACE}
     */
    public static double won(double ours, double theirs, double where) {
        if (theirs <= 0) return 0.5;
        double odds = Math.min(10, (theirs + 10) / (ours + 10)); // so that a handful who beat a few more are not proud beyond measure
        return 0.5 + 0.5 * 0.75 * where * Math.pow(theirs, 0.75) * Math.pow(odds, 0.45);
    }

    /** Recent events a dawn later: a tenth of them has worn off, and going without pay adds to them. {@code was} is the share unpaid the dawn before. */
    public static double dawn(double spirit, double was, double unpaid) {
        return spirit(spirit * (1 - WEARS_OFF), -UNPAID_DAWN * (unpaid + Math.max(0, unpaid - was)));
    }

    // ---- wounds -----------------------------------------------------------------------------------------------------

    /** The day someone hurt on the road is well again: none. A share of them mends each dawn instead. */
    public static final long ROAD = Long.MAX_VALUE;
    /** How many mend each dawn on the road, whatever the size of the party, and at home. */
    public static final int MENDS = 5, MENDS_HOME = 15;
    /** The share of the healthy who fall ill each dawn without food, on the road and in a garrison. */
    public static final double STARVED = 0.25, STARVED_HOME = 0.1;

    /** These hurt are on the road now. */
    public static Squad marching(Squad s, long day) {
        return s.withHurt(java.util.Collections.nCopies(s.size() - s.fit(day), ROAD));
    }

    /** These hurt are home now, where a stack is well by the next dawn if there are beds enough ({@link #beds}). */
    public static Squad resting(Squad s, long day) {
        return s.withHurt(java.util.Collections.nCopies(s.size() - s.fit(day), day + 1));
    }

    /** At home so many are well again each dawn, one stack after the other from any of them on. Says of each of the hurt when that is. */
    public static Roster beds(Roster r, long day, java.util.Random luck) {
        List<Squad> out = new ArrayList<>(r.stacks());
        int n = 0, from = out.isEmpty() ? 0 : luck.nextInt(out.size());
        for (int i = 0; i < out.size(); i++) {
            int at = (from + i) % out.size();
            List<Long> back = new ArrayList<>();
            for (int k = out.get(at).size() - out.get(at).fit(day); k > 0; k--) back.add(day + 1 + n++ / MENDS_HOME);
            out.set(at, out.get(at).withHurt(back));
        }
        return new Roster(out);
    }

    /** A dawn without food: nobody mends, and this share of the healthy of each stack is hurt until {@code back}. Nobody dies of it. */
    public static Roster starved(Roster r, double share, long back) {
        return r.each(s -> s.withHurt(java.util.Collections.nCopies(s.hurt().size() + (int) Math.round((s.size() - s.hurt().size()) * share), back)));
    }

    /** How many a party mends at dawn: twice as many with a healer in its town, and {@code more} is what a hero who goes with it adds, as a share. */
    public static int mends(boolean healer, double more) {
        return (int) Math.round(MENDS * (1 + (healer ? WoundTuning.now().perSkill() * WoundTuning.now().healerSkill() : 0) + more));
    }

    /** A dawn on the road: so many of the hurt are well, one stack after the other from any of them on. */
    public static Roster mended(Roster r, long day, int n, java.util.Random luck) {
        List<Squad> out = new ArrayList<>(r.stacks());
        int from = out.isEmpty() ? 0 : luck.nextInt(out.size());
        for (int i = 0; i < out.size() && n > 0; i++) {
            int at = (from + i) % out.size(), hurt = out.get(at).size() - out.get(at).fit(day), well = Math.min(n, hurt);
            out.set(at, out.get(at).withHurt(java.util.Collections.nCopies(hurt - well, ROAD)));
            n -= well;
        }
        return new Roster(out);
    }
}

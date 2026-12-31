package dev.primordia.core.civ.war;

import dev.primordia.core.civ.war.Squad.Rank;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * How squads train, are paid, get hurt and are counted, the same for a player's town and a rival city. A day is whatever its
 * owner counts by: a town's online days, a rival city's server days. Pure.
 */
public final class SquadRules {
    private SquadRules() {}

    // ---- strength ---------------------------------------------------------------------------------------------------

    /** What a squad is worth in a fight on {@code day}, in Guards. */
    public static double strength(Squad s, long day) {
        return s.fit(day) * s.rank().strength();
    }

    public static double strength(Collection<Squad> squads, long day) {
        double n = 0;
        for (Squad s : squads) n += strength(s, day);
        return n;
    }

    /** Members of these squads who can fight on {@code day}. */
    public static int fit(Collection<Squad> squads, long day) {
        int n = 0;
        for (Squad s : squads) n += s.fit(day);
        return n;
    }

    /** Citizens who arm beside the garrison when the bell rings: more the more there are, and the better they like it there (Order, 0 to 100). */
    public static int militia(int citizens, int order) {
        return (int) Math.floor(Math.max(0, citizens) * SquadTuning.now().militiaShare() * Math.max(0, Math.min(100, order)) / 50);
    }

    /** What so many militia are worth in a fight, in Guards. */
    public static double militiaStrength(int militia) {
        return Math.max(0, militia) * SquadTuning.now().militiaStrength();
    }

    // ---- wages ------------------------------------------------------------------------------------------------------

    /** What a squad is paid a day, before the money scale. The hurt are paid too. */
    public static double wage(Squad s) {
        return s.size() * wage(s.rank());
    }

    /** What one soldier of a rank is paid a day, before the money scale. */
    public static double wage(Rank r) {
        SquadTuning n = SquadTuning.now();
        return r.wage() * n.levyWage() * n.armyCost();
    }

    /** What a town owes a squad a day, before the money scale: nothing while its troops eat in place of wages ({@link SquadTuning#townWages}). */
    public static double due(Squad s) {
        return wage(s) * SquadTuning.now().townWages();
    }

    public static Squad paid(Squad s) {
        return s.withUnpaid(0);
    }

    /** A day without its wage. */
    public static Squad unpaid(Squad s) {
        return s.withUnpaid(s.unpaid() + 1);
    }

    // ---- learning ---------------------------------------------------------------------------------------------------

    /** Days of drill at once, by the level of the squad's Barracks and whether a leader who is good at guarding drills it. */
    public static int drillADay(int barracksLevel, boolean goodLeader) {
        return Math.max(1, barracksLevel) + (goodLeader ? 1 : 0);
    }

    /** {@code fit} of its members drilled for {@code days}: that teaches Levies most, Guards and Veterans a little, and better troops nothing. */
    public static Squad drilled(Squad s, int fit, int days) {
        double each = s.rank() == Rank.LEVY ? SquadTuning.now().drill() : s.rank().compareTo(Rank.VETERAN) <= 0 ? SquadTuning.now().drillBetter() : 0;
        return learnt(s, Math.max(0, fit) * Math.max(0, days) * each);
    }

    /** They learnt so much, up to what raises every one of them. A stack with nobody in it learns nothing, and none forgets what it had beyond that. */
    public static Squad learnt(Squad s, double xp) {
        long n = Math.round(Math.max(0, xp)), most = Math.max(s.xp(), needs(s));
        return s.size() == 0 || n == 0 ? s : s.withXp((int) Math.min(most, s.xp() + n));
    }

    /** What a soldier's tier counts for. */
    public static double power(int tier) {
        int t = Math.max(1, tier);
        return (2 + t) * (10 + t) * 0.02;
    }

    /** The same in a blow, whether it deals it or takes it. */
    private static double blow(int tier) {
        return power(tier) + SquadTuning.now().hitLeast();
    }

    /**
     * What a hit by a soldier of tier {@code by} teaches: for the {@code share} of a foe's whole health it took, and as much again as all of that health when
     * it felled the foe. Health counts as a hundred, whatever ours is, so the figures are Bannerlord's.
     */
    public static double lesson(int by, int tier, double share, boolean felled) {
        return SquadTuning.now().hit() * blow(by) * blow(tier) * 100 * (Math.max(0, Math.min(1, share)) + (felled ? 1 : 0));
    }

    /** What soldiers of tier {@code by} would learn, had a town of this strength no others, from so many raiders nobody saw it meet: it fells as many as it can, half a Guard to each. */
    public static double lessonUnseen(int by, double strength, int raiders) {
        return SquadTuning.now().unseen() * lesson(by, 1, 1, true) * Math.min(Math.max(0, raiders), Math.max(0, strength) * 2);
    }

    /** How much of its lessons a fight is worth: little when the foes were less than half as strong. */
    public static double worth(double own, double foes) {
        return foes >= own * SquadTuning.now().worthyFoe() ? 1 : SquadTuning.now().weakFoe();
    }

    // ---- upgrades ---------------------------------------------------------------------------------------------------

    /** What all of them together have to learn for the next rank; 0 for the last. */
    public static int needs(Squad s) {
        return s.size() * s.rank().lesson();
    }

    /** Whether they can still learn: there is something to become, and not all of them are ready for it. */
    public static boolean learns(Squad s) {
        return s.size() > 0 && s.xp() < needs(s) && s.troop().filter(t -> !t.into().isEmpty()).isPresent();
    }

    /** What a weapon teaches the stack it is given to, which wears it out in drill: as much as it is worth, as Bannerlord's quartermaster has it. */
    public static int teaches(dev.primordia.core.weapon.Weapon w) {
        return w.worth();
    }

    /** How many of them have learnt enough to be raised, if there is something to become. Nothing happens until their town does it. */
    public static int raises(Squad s) {
        return s.rank().lesson() == 0 || s.troop().filter(t -> !t.into().isEmpty()).isEmpty() ? 0 : Math.min(s.size(), s.xp() / s.rank().lesson());
    }

    public static boolean ready(Squad s) {
        return raises(s) > 0;
    }

    /** What one member's better parts cost to go up to {@code r}, before the money scale: half of what such a recruit costs more. */
    public static double cost(Rank r) {
        return r == Rank.LEVY ? 0 : (SquadTuning.now().price(r.tier()) - SquadTuning.now().price(r.tier() - 1)) / 2;
    }

    /** The Barracks level an upgrade to this rank takes. */
    public static int barracksFor(Rank r) {
        return r.compareTo(Rank.ELITE) >= 0 ? 3 : 1;
    }

    /** The rank a rival city's squads have by its level: only the greatest have Elites. */
    public static Rank rankAt(int level) {
        return level >= 5 ? Rank.ELITE : level >= 4 ? Rank.VETERAN : level >= 2 ? Rank.GUARD : Rank.LEVY;
    }

    // ---- who beats whom ---------------------------------------------------------------------------------------------

    /** Shots from the front do this much of their damage to the shielded. */
    public static final double SHIELDED_SHOTS = 0.5;

    /** How much of its damage a troop's blow or shot does to another: by their traits from the front, and a little more to anyone from the side or behind. */
    public static double edge(Troop.Role by, Troop.Role to, boolean front) {
        double edge = SquadTuning.now().edge();
        if (!front) return SquadTuning.now().flank();
        boolean shot = shoots(by);
        if (shot) return to.has(Troop.Trait.SHIELDED) ? SHIELDED_SHOTS : edge;
        if (by.has(Troop.Trait.SHOCK) && (to.has(Troop.Trait.SHIELDED) || to.has(Troop.Trait.BRACED))) return edge;
        return by.has(Troop.Trait.FAST) && shoots(to) ? edge : 1;
    }

    private static boolean shoots(Troop.Role r) {
        return r.has(Troop.Trait.SHOOTER) || r.has(Troop.Trait.THROWER);
    }

    /** Whether these stop a charge from the front: the braced any, the shielded all but a heavy one. */
    public static boolean stopsCharge(Troop.Role who, Troop.Role charging) {
        return who.has(Troop.Trait.BRACED) || who.has(Troop.Trait.SHIELDED) && !charging.has(Troop.Trait.HEAVY);
    }

    /** The cosine of the angle from where a body faces up to which it is struck from the front: 100 degrees. */
    public static final double FRONT = Math.cos(Math.toRadians(100));
    /** Ticks a charge's first blow leaves its foe down, and ticks without a blow before it can charge again. */
    public static final int KNOCKED_DOWN = 30, CHARGE_REST = 200;

    // ---- wounds and losses ------------------------------------------------------------------------------------------

    /** The online or server day on which someone hurt on {@code day} is well again. */
    public static long back(long day, boolean healer) {
        return day + (healer ? SquadTuning.now().healedDays() : SquadTuning.now().hurtDays());
    }

    /** At a raid nobody sees, the share of a town's own who fall when its strength only just suffices. */
    public static final double FALLEN_UNSEEN = 0.5;

    /** Whether a town whose players are away holds against so many raiders: it takes half a Guard for each. */
    public static boolean holdsUnseen(double strength, int raiders) {
        return strength * 2 >= raiders;
    }

    /** How many of its fit members fall in that fight: fewer the stronger the town is. */
    public static int fallenUnseen(double strength, int raiders, int fit) {
        if (fit <= 0 || raiders <= 0) return 0;
        double odds = strength <= 0 ? 1 : raiders / 2.0 / strength;
        return (int) Math.floor(fit * Math.min(1, FALLEN_UNSEEN * odds));
    }

    /** After a fight on {@code day} in which so many fell, {@code gone} of them for good: the rest are hurt for days. */
    public static Squad after(Squad s, int fallen, int gone, long day, boolean healer) {
        List<Long> hurt = new ArrayList<>(s.stillHurt(day));
        int down = Math.max(0, Math.min(fallen, s.size() - hurt.size()));
        int dead = Math.max(0, Math.min(gone, down));
        long back = back(day, healer);
        for (int i = dead; i < down; i++) hurt.add(back);
        return s.withSize(s.size() - dead).withHurt(hurt);
    }

    /** A new day: whoever is well again is no longer listed. */
    public static Squad healed(Squad s, long day) {
        List<Long> still = s.stillHurt(day);
        return still.size() == s.hurt().size() ? s : s.withHurt(still);
    }
}

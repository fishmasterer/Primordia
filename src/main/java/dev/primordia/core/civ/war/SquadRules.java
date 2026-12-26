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
    public static int wage(Squad s) {
        return s.size() * s.rank().wage();
    }

    public static Squad paid(Squad s) {
        return s.withUnpaid(0);
    }

    /** A day without its wage. */
    public static Squad unpaid(Squad s) {
        return s.withUnpaid(s.unpaid() + 1);
    }

    /** Whether it has gone without for so long that it stands down. */
    public static boolean standsDown(Squad s) {
        return s.unpaid() >= SquadTuning.now().unpaidDays();
    }

    // ---- training ---------------------------------------------------------------------------------------------------

    /** Days of drill at once, by the level of the squad's Barracks and whether a leader who is good at guarding drills it. */
    public static int drillADay(int barracksLevel, boolean goodLeader) {
        return Math.max(1, barracksLevel) + (goodLeader ? 1 : 0);
    }

    /** Drilled for {@code days}, which only teaches Levies: better troops learn from fights. */
    public static Squad drilled(Squad s, int days) {
        if (s.rank() != Rank.LEVY || s.size() == 0 || days <= 0) return s;
        return s.withTraining(Rank.LEVY, s.wins(), Math.min(SquadTuning.now().drillDays(), s.drill() + days));
    }

    /** It fought and its side won. */
    public static Squad won(Squad s) {
        return s.size() == 0 ? s : s.withTraining(s.rank(), s.wins() + 1, s.drill());
    }

    /** Whether a won fight teaches anybody anything: the losers were at least half as strong. */
    public static boolean teaches(double winners, double losers) {
        return losers >= winners * SquadTuning.now().worthyFoe();
    }

    // ---- upgrades ---------------------------------------------------------------------------------------------------

    /** Fights it must win at its rank before the next one; 0 for the best. */
    public static int winsNeeded(Rank r) {
        SquadTuning n = SquadTuning.now();
        return switch (r) {
            case LEVY -> n.winsToGuard();
            case GUARD -> n.winsToVeteran();
            case VETERAN -> n.winsToElite();
            case ELITE -> n.winsToChampion();
            case CHAMPION -> n.winsToParagon();
            case PARAGON -> 0;
        };
    }

    /** Whether it has learnt enough to be upgraded, and there is something to become. Nothing happens until its town does it. */
    public static boolean ready(Squad s) {
        return s.size() > 0 && s.troop().filter(t -> !t.into().isEmpty()).isPresent()
                && (s.wins() >= winsNeeded(s.rank()) || s.rank() == Rank.LEVY && s.drill() >= SquadTuning.now().drillDays());
    }

    /** The squad as one of the troops its own can become, for good. */
    public static Squad upgraded(Squad s, Troop to) {
        return s.withTraining(s.rank(), 0, 0).withTroop(to);
    }

    /** What one member's better parts cost to go up to {@code r}, before the money scale. */
    public static int cost(Rank r) {
        SquadTuning n = SquadTuning.now();
        return switch (r) {
            case LEVY -> 0;
            case GUARD -> n.guardCost();
            case VETERAN -> n.veteranCost();
            case ELITE -> n.eliteCost();
            case CHAMPION -> n.championCost();
            case PARAGON -> n.paragonCost();
        };
    }

    /** What a newcomer to a squad of this rank costs, who catches up on everything the others were given. */
    public static int newcomerCost(Rank r) {
        int n = 0;
        for (Rank x : Rank.values()) if (x.compareTo(r) <= 0) n += cost(x);
        return n;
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

    /** Of {@code fallen}, how many are gone for good: none when their side won. A single loss rounds down, so a skirmish costs nobody. */
    public static int lost(int fallen, boolean won) {
        return won ? 0 : (int) Math.floor(Math.max(0, fallen) * SquadTuning.now().lostShare());
    }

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

    // ---- filling up -------------------------------------------------------------------------------------------------

    /** Members who join it over {@code days}, of {@code willing} who could. */
    public static int joins(Squad s, int willing, int days) {
        return Math.max(0, Math.min(willing, Math.min(SquadTuning.now().refill() * Math.max(0, days), SquadTuning.now().size() - s.size())));
    }

    /** The squad after that. */
    public static Squad refilled(Squad s, int willing, int days) {
        int n = joins(s, willing, days);
        return n == 0 ? s : s.withSize(s.size() + n);
    }

    /** The most of a town's citizens who may serve at once. */
    public static int most(int citizens) {
        return (int) Math.floor(Math.max(0, citizens) * SquadTuning.now().mostShare());
    }
}

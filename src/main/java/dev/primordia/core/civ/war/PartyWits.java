package dev.primordia.core.civ.war;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * What a party that nobody steers makes of others near it, as a lord's does in Bannerlord (its {@code DefaultMobilePartyAIModel}):
 * go for a foe, run from one, or take no notice and carry on with what it was doing. It weighs both sides with whoever is near enough to
 * help, never chases what it can't catch, and runs only from somebody close. Pure. Distances in blocks, paces in blocks a second.
 * None of the numbers is playtested.
 */
public final class PartyWits {
    private PartyWits() {}

    /** Parties this near fight together, and count in full; from there on they count for less, down to nothing at the second. */
    public static final int TOGETHER = 24, SEES = 3 * TOGETHER;
    /** What friends beside the other side count for: a little less than one's own. */
    public static final double THEIR_FRIENDS = 0.9;
    /** How near a stronger foe is dreaded: whoever could beat it easily is run from at more than three times this. */
    public static final double CAUTION = 20;
    /** How many seconds a chase may take before it is worth nothing much. */
    public static final double CHASE = 180;
    /** What it does already counts this much more when it would both run and fight. */
    public static final double KEEPS = 1.25;
    /** How far it looks for somewhere safe. */
    public static final int REFUGE = 400;

    /**
     * Another party: how strong it is, how fast, and whether it is coming to the place this one keeps, so that nobody has to catch it.
     *
     * @param looms from how many times as far off as others it is noticed and run from: 1, more for an army ({@link #looms}), and by
     *              who looks and how large the other's leader is ({@link dev.primordia.core.skill.ScoutRules})
     */
    public record Other(UUID id, double x, double z, double strength, double pace, boolean comes, double looms) {
        public Other(UUID id, double x, double z, double strength, double pace, boolean comes) {
            this(id, x, z, strength, pace, comes, 1);
        }

        /** As somebody sees it who sees so many times as far as others. */
        public Other seen(double eyes) {
            return eyes == 1 ? this : new Other(id, x, z, strength, pace, comes, looms * eyes);
        }

        /** As an army sees it, which turns aside for nobody sooner than it has to. */
        public Other plain() {
            return looms == 1 ? this : new Other(id, x, z, strength, pace, comes);
        }

        double from(double ox, double oz) {
            return Math.hypot(x - ox, z - oz);
        }
    }

    /** The furthest off an army is noticed, as many times as far as one party. */
    public static final double LOOMS = 2;

    /** From how much further off a party is noticed that so many others have joined: a quarter for each. */
    public static double looms(int joined) {
        return Math.min(LOOMS, 1 + 0.25 * Math.max(0, joined));
    }

    /** Whether an army marches past a party without stopping to fight: one of less than half its strength. */
    public static boolean passesBy(double army, double party) {
        return 2 * party < army;
    }

    public enum What { CARRY_ON, ATTACK, FLEE }

    /** What it does, and about whom. */
    public record Act(What what, Optional<Other> foe) {
    }

    /** It carries on. */
    public static final Act NOTHING = new Act(What.CARRY_ON, Optional.empty());

    /** How much of somebody's strength counts for a party this far from them. */
    public static double beside(double far) {
        return Math.max(0, Math.min(1, (SEES - far) / (SEES - TOGETHER)));
    }

    /** How a party stands against a foe: its strength over theirs, each with the friends near them. */
    public static double odds(Other own, List<Other> friends, Other foe, List<Other> foes) {
        double ours = own.strength, theirs = foe.strength;
        for (Other f : friends) ours += f.strength * beside(f.from(own.x, own.z));
        for (Other f : foes) if (!f.id.equals(foe.id)) theirs += THEIR_FRIENDS * f.strength * beside(f.from(foe.x, foe.z));
        return theirs <= 0 ? Double.MAX_VALUE : ours / theirs;
    }

    /** What going for a foe is worth: over 1 it is done. Nothing if they are too strong, or as fast and not coming here. */
    public static double attack(double odds, double far, double pace, Other foe) {
        if (!UnseenFight.dares(odds, 1)) return 0;
        double seconds = far / Math.max(1e-6, pace - foe.pace);
        double close = far <= TOGETHER ? 100 : foe.comes ? Math.max(1, CHASE / Math.max(1, far / pace)) : foe.pace >= pace ? 0 : Math.min(100, CHASE / seconds);
        return 1.06 * Math.min(3, 0.5 * (1 + odds)) * close;
    }

    /** How bold a lord is by their character: each step of valour makes them go for a foe a little sooner, and each of mercy a little later. */
    public static double nerve(int valour, int mercy) {
        return 0.9 + 0.1 * valour - 0.05 * mercy;
    }

    /** One on the way to defend a place turns aside for a foe only this much as readily. */
    public static final double BUSY = 0.33;

    /** What running from a foe is worth: over 1 it is done. Nothing from a weaker one. */
    public static double flee(double odds, double far) {
        return odds >= 1 ? 0 : 0.943 * Math.min(3, 1 / Math.max(1e-6, odds)) * Math.max(0, Math.min(4, 4 - far / CAUTION));
    }

    /**
     * What a party does now.
     *
     * @param with    those who would fight beside it, and {@code shields} all who would help it if it were attacked
     * @param foes    all it could meet; it goes only for those within {@code reach} of the place it keeps, at {@code x} and {@code z}
     * @param runs    whether it may run, and {@code running} whether it does already
     */
    public static Act decide(Other own, List<Other> with, List<Other> shields, List<Other> foes, double x, double z, double reach, boolean runs, boolean running) {
        return decide(own, with, shields, foes, x, z, reach, runs, running, 1, f -> true);
    }

    /**
     * The same for one with a character of their own ({@link #nerve}), who may not go for everybody: {@code may} says for whom. Those they may
     * not go for they still run from.
     */
    public static Act decide(Other own, List<Other> with, List<Other> shields, List<Other> foes, double x, double z, double reach, boolean runs, boolean running, double nerve, Predicate<Other> may) {
        Other prey = null, dread = null;
        double most = 1, worst = 1;
        for (Other f : foes) {
            double far = f.from(own.x, own.z);
            double a = nerve <= 0 || f.from(x, z) > reach || !may.test(f) ? 0 : nerve * attack(odds(own, with, f, foes), far, own.pace, f);
            double b = !runs || far > SEES * f.looms ? 0 : flee(odds(own, shields, f, foes), far / f.looms);
            if (a > most) {
                most = a;
                prey = f;
            }
            if (b > worst) {
                worst = b;
                dread = f;
            }
        }
        if (dread != null && (prey == null || worst * (running ? KEEPS : 1) >= most * (running ? 1 : KEEPS))) return new Act(What.FLEE, Optional.of(dread));
        return prey == null ? NOTHING : new Act(What.ATTACK, Optional.of(prey));
    }

    /**
     * Where a party runs: to the nearest of these safe places that isn't beyond somebody it runs from, or else the way of eight that
     * takes it furthest from all of them, the strongest counting most.
     */
    public static double[] away(Other own, List<Other> foes, List<double[]> safe) {
        List<Other> near = foes.stream().filter(f -> f.from(own.x, own.z) <= SEES * f.looms).toList();
        Optional<double[]> to = safe.stream().filter(s -> Math.hypot(s[0] - own.x, s[1] - own.z) <= REFUGE).filter(s -> near.stream().noneMatch(f -> beyond(own, f, s)))
                .min(Comparator.comparingDouble(s -> Math.hypot(s[0] - own.x, s[1] - own.z)));
        if (to.isPresent()) return to.get();
        double[] best = {own.x, own.z};
        double most = -1;
        for (int i = 0; i < 8; i++) {
            double nx = own.x + Math.cos(i * Math.PI / 4) * SEES, nz = own.z + Math.sin(i * Math.PI / 4) * SEES, sum = 0;
            for (Other f : near) sum += f.strength * f.from(nx, nz);
            if (sum > most) {
                most = sum;
                best = new double[] {nx, nz};
            }
        }
        return best;
    }

    /** Whether the way to a place leads towards a foe: less than 60 degrees off it. Somebody who is there already goes nowhere. */
    private static boolean beyond(Other own, Other foe, double[] to) {
        double ax = to[0] - own.x, az = to[1] - own.z, bx = foe.x - own.x, bz = foe.z - own.z, a = Math.hypot(ax, az), b = Math.hypot(bx, bz);
        return a > TOGETHER && b > 1e-6 && (ax * bx + az * bz) / (a * b) > 0.5;
    }

    /** Whether somebody on the straight way from one place to another comes by a third. */
    public static boolean passes(double fx, double fz, double tx, double tz, double x, double z) {
        double dx = tx - fx, dz = tz - fz, l = dx * dx + dz * dz, t = l < 1e-6 ? 0 : Math.max(0, Math.min(1, ((x - fx) * dx + (z - fz) * dz) / l));
        return Math.hypot(fx + dx * t - x, fz + dz * t - z) <= 2 * TOGETHER;
    }

    // ---- when it goes home ------------------------------------------------------------------------------------------

    /** Whether it goes home to mend: a third of it are hurt, or fewer than half are left of those it set out with. */
    public static boolean worn(int troops, int fit, int setOut) {
        return 3 * (troops - fit) >= troops || 2 * troops < setOut;
    }

    /** Whether it stays there still: more than a tenth are hurt. */
    public static boolean mending(int troops, int fit) {
        return 10 * (troops - fit) > troops;
    }

    /** How many of its garrison a town lets go with it: what is well there beyond half of what the garrison may hold. */
    public static int spares(int fit, int most) {
        return Math.max(0, fit - (most + 1) / 2);
    }
}

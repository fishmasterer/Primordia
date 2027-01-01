package dev.primordia.core.craft;

import java.util.Set;

import dev.primordia.core.anim.Seated;
import dev.primordia.core.companion.Abilities;

/**
 * A machine is built round the body inside it (docs/vehicles.md, "Built around your body"): how a seat fits, how many jobs a pair of
 * hands does, what its senses show, and what its body is good for when the hull is gone. Nothing here forbids anything: a bad fit is slower.
 */
public final class CraftRules {
    private CraftRules() {}

    // ---- the seat ---------------------------------------------------------------------------------------------

    /** A body that sits at this share of its size or more sits properly: a hand's breadth is nothing. */
    public static final double FITS = 0.78;
    /** What is left of how fast a machine turns, and of how fast a weapon is loaded, with the worst fit there is. */
    public static final double LEAST_TURN = 0.7;

    public static boolean cramped(double share) {
        return share < FITS;
    }

    /** How badly a body fits, 0 for one that sits properly to 1 for the worst there is. */
    public static double squeeze(double share) {
        return Math.clamp((FITS - share) / (FITS - Seated.LEAST), 0, 1);
    }

    /** What a cramped one keeps of its machine's turning, and of its own pace at a job. */
    public static double turn(double share) {
        return 1 - (1 - LEAST_TURN) * squeeze(share);
    }

    /** The hundredths of its turning it loses, as the editors say it. */
    public static int loses(double share) {
        return (int) Math.round(100 * (1 - turn(share)));
    }

    // ---- hands ------------------------------------------------------------------------------------------------

    /** The most jobs one body does from one seat. */
    public static final int MOST_JOBS = 4;
    /** An arm that reaches this far, in the body's own blocks, does the work of two. */
    public static final double LONG_REACH = 0.9;

    /**
     * How many jobs a body does at once from one seat. One pair of arms works one: steering. Each arm past that takes another, and a long
     * one counts twice. A body with none leans to steer, which is one job too.
     */
    public static int jobs(int arms, int longArms) {
        return Math.clamp(arms + longArms - 1, 1, MOST_JOBS);
    }

    /**
     * How long whoever flies waits between uses of the tool belt, as a share of the plain wait: with a hand to spare no longer, with both
     * hands on the controls a little, and a body that leans on them has to let go for it. None of it with a gunner aboard.
     */
    public static double toolWait(boolean armed, int jobs, boolean gunner) {
        return gunner || jobs > 1 ? 1 : armed ? 1.15 : 1.35;
    }

    /** Whether whoever flies also has a hand for the engines, after the controls and the belt. */
    public static boolean engineHand(int jobs) {
        return jobs > 2;
    }

    /** How long a crew takes to load a weapon, as a share of the plain time, by whoever aboard is best at it. */
    public static double reload(boolean driver, boolean armed, int jobs, double share) {
        double hands = driver ? toolWait(armed, jobs, false) : armed ? jobs > 1 ? 0.85 : 1 : 1.35;
        return hands / turn(share);
    }

    // ---- senses -----------------------------------------------------------------------------------------------

    /** The perception of a body with plain eyes, and the sharpest there is. */
    public static final double PLAIN_EYES = 8, SHARP_EYES = 32;

    /** How far whoever watches the map sees things, as a share of the plain reach: sharp eyes half as far again. Dull ones lose nothing. */
    public static double sight(double perception) {
        return 1 + 0.5 * Math.clamp((perception - PLAIN_EYES) / (SHARP_EYES - PLAIN_EYES), 0, 1);
    }

    /** What one aboard senses that an instrument would have to. */
    public enum Sense {
        /** Sees in the dark without lamps. */ NIGHT, /** Hears what the ground hides. */ ECHO
    }

    public static boolean has(Set<String> abilities, Sense s) {
        return switch (s) {
            case NIGHT -> abilities.contains(Abilities.NIGHT_EYES);
            case ECHO -> abilities.contains(Abilities.ECHO) || abilities.contains(Abilities.SIDE_LINE);
        };
    }

    // ---- pulling ----------------------------------------------------------------------------------------------

    /** A body this tall pulls what a harness says; a bigger one pulls more, by its height. */
    public static final double PULLER = 1.8;

    /** How much a body in the harness pulls, as a share of what the harness gives. Never less than half. */
    public static double pulls(double height) {
        return Math.clamp(height / PULLER, 0.5, 1.5);
    }

    // ---- when it breaks ---------------------------------------------------------------------------------------

    /** How a body gets out of a wreck. */
    public enum Escape {
        /** On its own wings. */ GLIDES, /** Out of a sinking hull. */ SWIMS, /** Under the ground, out of sight. */ DIGS, /** On its feet. */ WALKS
    }

    /** What a body does first when its machine breaks up, there where it is. */
    public static Escape escape(Set<String> abilities, boolean aloft, boolean water) {
        if (aloft && abilities.contains(Abilities.GLIDE)) return Escape.GLIDES;
        if (water && (abilities.contains(Abilities.SWIM) || abilities.contains(Abilities.GILLS))) return Escape.SWIMS;
        if (!aloft && !water && abilities.contains(Abilities.DIG)) return Escape.DIGS;
        return Escape.WALKS;
    }

    // ---- cockpits ---------------------------------------------------------------------------------------------

    /** How tall a body a cockpit of a ship holds, in blocks: a plain one a body as tall as a person, a snug one a small one, and the bigger ones anybody. */
    public static final double SNUG = 1.1, PLAIN = 1.85, ROOMY = 2.5;

    /** How a body sits in a cockpit that holds one {@code tall}. */
    public static double inCockpit(double height, double tall) {
        return Math.clamp(tall / Math.max(0.1, height), Seated.LEAST, 1);
    }
}

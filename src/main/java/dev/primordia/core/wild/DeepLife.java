package dev.primordia.core.wild;

import dev.primordia.core.wild.spawn.HerdRhythm;

import java.util.Map;

/**
 * How the kinds of life in the caves live (docs/habitats.md, "Life in the Deep"). As in the sea ({@link SeaLife}), a way
 * of life belongs to the niche, by its id, so nothing about it is saved. Pure.
 */
public final class DeepLife {
    private DeepLife() {}

    /** A way of life. {@code NONE} is that of everything else. */
    public enum Way {
        /** Eats a garden bare, then the herd moves on to the next. */
        GRAZE,
        /** Digs at grub nests; into a crack when chased. */
        DIG,
        /** Hangs from the roof and drops on what walks under. */
        DROP,
        /** Has no eyes. It goes by what it hears. */
        LISTEN,
        /** Hangs from the roof of a hall and glides about in it. */
        GLIDE,
        NONE
    }

    private static final Map<String, Way> WAYS = Map.of("mat_grazers", Way.GRAZE, "grub_diggers", Way.DIG, "ceiling_droppers", Way.DROP,
            "blind_hunters", Way.LISTEN, "roof_gliders", Way.GLIDE);

    public static Way of(String niche) { return WAYS.getOrDefault(niche == null ? "" : niche, Way.NONE); }

    /** Whether it spends its time under the roof. */
    public static boolean hangs(Way way) { return way == Way.DROP || way == Way.GLIDE; }

    // ---- hearing ---------------------------------------------------------------------------------------------------

    /**
     * Whether a blind hunter hears somebody: a sprint as far as a sentry sees, a walk as far as a sleeper wakes, and
     * neither a crouch nor somebody who stands still.
     */
    public static boolean hears(boolean moving, boolean sprinting, boolean crouching, double distance) {
        return moving && !crouching && HerdRhythm.notices(sprinting, false, distance);
    }

    /** It loses whoever it is after once it has heard nothing of them for so many ticks, unless they are this close. */
    public static final int FORGETS = 3 * 20;
    public static final double TOUCH = 2.5;

    // ---- light -----------------------------------------------------------------------------------------------------

    /** In light like this a player is seen by the hunters of a cave, and from so many times as far. */
    public static final int LIT = 8;
    public static final double LIT_NOTICED = 2;

    // ---- gardens ---------------------------------------------------------------------------------------------------

    /** A grazer looks for a bite this near, and takes one about this often. */
    public static final int BITE_WITHIN = 8, BITE_EVERY = 600;
    /** With nothing left to eat a herd makes for the next garden this near, for no longer than so many ticks, and looks for one this often. */
    public static final int NEXT_WITHIN = 64, WALKS = 90 * 20, LOOKS_EVERY = 400;
    /** A digger looks for a grub nest this near, and opens one about this often. */
    public static final int DIGS_WITHIN = 14, DIGS_EVERY = 2400;
    /** How far a digger looks for a crack to hide in. */
    public static final int HIDES_WITHIN = 10;

    // ---- under the roof --------------------------------------------------------------------------------------------

    /** Room under one that hangs, blocks, and how far round it looks for a place. */
    public static final int ROOM = 3, ROOM_MOST = 14, ROOF_WITHIN = 7;
    /** Grit falls for so many ticks before a dropper does. Whoever moves on in that time is missed. */
    public static final int GRIT = 12;
    /** How far to the side of it a dropper still falls on somebody. */
    public static final double UNDER = 1.1;
    /** Ticks a glider hangs before it goes for a glide, and stays on the ground after. */
    public static final int HANGS = 700, LANDED = 240;
    /** After a fight, or with no place found, it is on the ground for so many ticks. */
    public static final int RESTS = 100;
}

package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * An apex's own move, learnt by whoever deals with it: a helpful one from an apex befriended, a fighting one from an apex defeated.
 * A player has one of them ready at a time, from the moment it is won. All the numbers are here, to be tuned at a playtest.
 * Blocks, ticks and hearts' halves.
 */
public enum ApexMove {
    LONG_TONGUE("SWAMP", true, "mire"),
    TONGUE_LASH("SWAMP", false, "mire"),
    RAM("BADLANDS", true, "ravager"),
    FURROW("BADLANDS", false, "ravager"),
    SLATES("HILLS", true, "scree"),
    ROLL("HILLS", false, "scree"),
    ANCHOR("COAST", true, "wreck"),
    SHELL("COAST", false, "wreck"),
    MOW("PLAINS", true, "mantis"),
    SCYTHE("PLAINS", false, "mantis"),
    FELL("FOREST", true, "hart"),
    TOSS("FOREST", false, "hart"),
    PRIDE_CALL("SAVANNA", true, "sun"),
    GRASS_FIRE("SAVANNA", false, "sun"),
    CLAMP("DESERT", true, "dune"),
    STING("DESERT", false, "dune"),
    SNOW_RAMP("SNOWY", true, "colossus"),
    BOULDER("SNOWY", false, "colossus"),
    VINE("JUNGLE", true, "stalker"),
    DROP("JUNGLE", false, "stalker"),
    CLICK("CAVES", true, "bellow"),
    SNUFF("CAVES", false, "bellow"),
    BUBBLE("REEF", true, "elder"),
    WAVE("REEF", false, "elder"),
    GRASP("NETHER", true, "ribwalker"),
    BONE_HANDS("NETHER", false, "ribwalker");

    /** The land of its apex ({@link dev.primordia.core.crown.Crown.Land}), as a save names it. */
    public final String land;
    /** From an apex befriended, and never a blow. */
    public final boolean helpful;
    /** The apex's sculpted body, whose pose it borrows. */
    public final String body;

    ApexMove(String land, boolean helpful, String body) {
        this.land = land;
        this.helpful = helpful;
        this.body = body;
    }

    public static final int HELPFUL_WAIT = 60 * 20, FIGHTING_WAIT = 45 * 20;
    /** A fighting move rests this long in an apex's arena, where it must not decide the fight. No rest is longer. */
    public static final int ARENA_WAIT = 90 * 20;

    /**
     * How many of its player's own plain blows each fighting move is worth (playtest, Jan 2027: as fixed numbers they were less than
     * one blow of a grown body with a weapon). The fixed numbers beside them are the least a move does, and all it does to an apex.
     */
    public static final double LASH_TIMES = 3, FURROW_TIMES = 4, ROLL_TIMES = 3, SHELL_TIMES = 4, SCYTHE_TIMES = 4, TOSS_TIMES = 4,
            GRASS_FIRE_TIMES = 2.5, STING_TIMES = 8, STING_GREAT_TIMES = 10, BOULDER_TIMES = 3, DROP_TIMES = 5, WAVE_TIMES = 2.5, HANDS_TIMES = 2;
    /** How hard the screen of whoever lands a move kicks ({@code CombatRules.shakeTicks}). */
    public static final double LANDS_SHAKE = 0.45;

    /** What a move does: so many of its player's plain blows, never less than {@code least}, and to an apex only that. */
    public static float blow(float least, double times, double plain, boolean apex) { return apex ? least : (float) Math.max(least, plain * times); }
    /** No switching, and no haul, this soon after a blow given or taken. */
    public static final int CALM = 5 * 20;
    /** Nobody a move held, pulled, threw or knocked down can be again for this long, whoever does it. */
    public static final int SPARED = 10 * 20;

    public static final double TONGUE_REACH = 16, TONGUE_ROUND = 2;
    public static final int TONGUE_STACKS = 8, TONGUE_BACK = 8;
    public static final double LASH_FRONT = 2, LASH_STEP = 1.6;
    public static final float LASH_DAMAGE = 6;
    public static final int LASH_SPENT = 50, LASH_SPENT_GREAT = 16;

    public static final double RAM_FAR = 14, RAM_SPEED = 0.5, RAM_TURN = 15 / 20.0;
    public static final int RAM_MOST = 3;

    public static final double FURROW_FAR = 14, FURROW_WIDE = 3, FURROW_THROW = 4;
    public static final float FURROW_DAMAGE = 10;

    public static final int SLATES_LASTS = 10 * 20, VEIN_MOST = 24, VEIN_FAR = 8, VEIN_EACH_TICK = 3;

    public static final int ROLL_LASTS = 3 * 20, ROLL_DOWN = 20;
    public static final double ROLL_FASTER = 1.5, ROLL_TURN = 7;
    public static final float ROLL_DAMAGE = 8, ROLL_TAKES = 0.5f;

    public static final int ANCHOR_LASTS = 10 * 60 * 20;
    public static final double ANCHOR_FAR = 160, ANCHOR_BRINGS = 8;

    public static final int SHELL_LASTS = 3 * 20;
    public static final double SHELL_REACH = 5, SHELL_THROW = 5;
    public static final float SHELL_DAMAGE = 8;

    public static final double MOW_REACH = 8, MOW_ARC = 150;
    /** How long one swing takes to go round, ticks, and the most it picks. */
    public static final int MOW_TICKS = 8, MOW_MOST = 100;
    public static final double SCYTHE_REACH = 5, SCYTHE_ARC = 170, SCYTHE_THROW = 2;
    public static final float SCYTHE_DAMAGE = 10;
    public static final int SCYTHE_DOWN = 20;

    public static final double FELL_REACH = 6;
    public static final double TOSS_REACH = 5, TOSS_HIGH = 6;
    public static final float TOSS_DAMAGE = 8;
    public static final int TOSS_TICKS = 10, TOSS_DOWN = 40;

    public static final double PRIDE_REACH = 20, PRIDE_NEAR = 3;
    public static final int PRIDE_LASTS = 45 * 20, PRIDE_MOST = 12;
    public static final double GRASS_FIRE_FAR = 12, GRASS_FIRE_SPEED = 0.8;
    public static final float GRASS_FIRE_DAMAGE = 7;
    public static final int GRASS_FIRE_BURNS = 4 * 20;

    public static final double CLAMP_REACH = 5, STING_REACH = 5;
    public static final float STING_DAMAGE = 14, STING_GREAT = 20;
    public static final int STING_DOWN = 20;

    public static final double SNOW_FAR = 25, SNOW_STEEP = 0.5;
    public static final int SNOW_LASTS = 60 * 20, SNOW_CRUMBLES = 5 * 20, SNOW_EACH_TICK = 6;
    public static final double BOULDER_FAR = 20, BOULDER_ROUND = 3;
    public static final float BOULDER_DAMAGE = 8;
    public static final int BOULDER_FREEZES = 35;

    public static final double VINE_FAR = 28;
    public static final int VINE_LONG = 28, VINE_LASTS = 120 * 20;
    public static final double DROP_FAR = 20, DROP_HIGH = 5, DROP_ROUND = 2.5;
    public static final float DROP_DAMAGE = 12;
    public static final int DROP_TICKS = 16, DROP_DOWN = 20;

    public static final double CLICK_ROUND = 24, SNUFF_ROUND = 22;
    public static final int CLICK_LASTS = 14 * 20, SNUFF_LASTS = 8 * 20;

    public static final double BUBBLE_ROUND = 12, WAVE_ROUND = 11, WAVE_BACK = 9;
    public static final int BUBBLE_BREATH = 150 * 20, BUBBLE_RISES = 4 * 20, BUBBLE_SINKS = 10 * 20;
    public static final float WAVE_DAMAGE = 6;
    public static final int WAVE_DOWN = 25;

    public static final double GRASP_REACH = 10;
    public static final int GRASP_LASTS = 30 * 20;
    public static final double HANDS_FAR = 20, HANDS_ROUND = 5;
    public static final float HANDS_DAMAGE = 4;
    public static final int HANDS_MOST = 8, HANDS_HOLD = 50;

    /** What a greater foe (a rival chief, an alpha, a giant, an apex) takes of a wide blow, and how much of its stagger bar that fills. */
    public static final float GREAT_TAKES = 0.5f;
    public static final double GREAT_STAGGER = 0.25;
    /** Against an apex, whose fight the moves must not decide: less stagger, no softer blows while rolling, and some of a blow comes through the shell. */
    public static final double APEX_STAGGER = 0.1;
    public static final float APEX_THROUGH_SHELL = 0.35f;

    public int rests() { return helpful ? HELPFUL_WAIT : FIGHTING_WAIT; }

    /** How long it rests when it was used in an apex's arena or not. */
    public int rests(boolean arena) { return arena && !helpful ? ARENA_WAIT : rests(); }

    public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

    /** Not where nothing may change or anyone go astray: an arena, a battlefield, a ship's rooms. */
    public boolean staysOut() { return this == RAM || this == ANCHOR || this == CLAMP || this == SNOW_RAMP || this == VINE || this == BUBBLE; }

    /** The move of this land's apex, dealt with this way, or null where there is none yet. */
    public static ApexMove of(String land, boolean befriended) {
        for (ApexMove m : values()) if (m.land.equals(land) && m.helpful == befriended) return m;
        return null;
    }

    /** Every move somebody has, in the order of this list. */
    public static List<ApexMove> earned(Collection<String> befriended, Collection<String> defeated) {
        List<ApexMove> out = new ArrayList<>();
        for (ApexMove m : values()) if ((m.helpful ? befriended : defeated).contains(m.land)) out.add(m);
        return out;
    }

    /** The one that is ready: the one chosen, or else the first of them; null with none. */
    public static ApexMove ready(List<ApexMove> earned, String chosenLand) {
        for (ApexMove m : earned) if (m.land.equals(chosenLand)) return m;
        return earned.isEmpty() ? null : earned.get(0);
    }

    /** How far a yaw may come round to another at once, degrees. */
    public static double steer(double yaw, double to, double most) {
        double d = ((to - yaw) % 360 + 540) % 360 - 180;
        return yaw + Math.clamp(d, -most, most);
    }

    /** Whether a furrow that is {@code from} to {@code to} blocks along its way meets a body so wide there, as seen from where it began. */
    public static boolean ripped(double yaw, double dx, double dz, double half, double from, double to) {
        double a = Math.toRadians(yaw), along = -Math.sin(a) * dx + Math.cos(a) * dz, side = Math.cos(a) * dx + Math.sin(a) * dz;
        return along + half >= from && along - half < to && Math.abs(side) <= FURROW_WIDE / 2 + half;
    }

    /** How high a ramp's top is a share {@code t} of the way along it, in half blocks over the block its maker stands in: no step of it is higher than half a block. */
    public static int snowTop(double feet, double rise, double t) { return (int) Math.floor((feet + rise * t) * 2 + 1e-6); }

    /** Whether something so wide there is in a swing {@code arc} degrees wide that reaches {@code far} past a body {@code own} wide to each side. */
    public static boolean swept(double yaw, double dx, double dz, double half, double own, double far, double arc) {
        double away = Math.hypot(dx, dz);
        if (away - half - own > far) return false;
        return away <= half + own || Math.abs(bearing(yaw, dx, dz)) <= arc / 2 + Math.toDegrees(Math.asin(Math.min(1, half / away)));
    }

    /** How far to the right of the way they face it is, degrees from -180 to 180. */
    public static double bearing(double yaw, double dx, double dz) { return ((Math.toDegrees(Math.atan2(-dx, dz)) - yaw) % 360 + 540) % 360 - 180; }

    /** Which side of its way it throws a body to: 1 or -1, along (cos yaw, sin yaw). */
    public static int aside(double yaw, double dx, double dz) {
        double a = Math.toRadians(yaw);
        return Math.cos(a) * dx + Math.sin(a) * dz >= 0 ? 1 : -1;
    }

    /** The same ore, in whatever stone it lies. */
    public static String ore(String block) { return block.replace("deepslate_", ""); }
}

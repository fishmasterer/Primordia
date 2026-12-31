package dev.primordia.core.tribe;

/**
 * The one way to win a rival by peace (Tribe plan, "Five rivals, five meetings"): the relation meter itself. Everything
 * done for a rival moves it, and at {@link #JOIN} the rival offers to join, which the chief accepts at its Totem. Each
 * rival also has one thing it wants most ({@link RivalKind}), worth more than anything else and different for each of
 * the five. War is apart from this: a chief beaten and a Totem broken win at once.
 */
public final class RivalWants {
    private RivalWants() {}

    /**
     * The kinds of thing a chief does for a rival. The same kind over and over is worth less and then nothing, until
     * another kind is done or a new day comes. So effort and variety set the pace, never waiting (30 Dec 2026: "it does feel like
     * waiting around sometimes"). A want met before counts again after a good song (a Musical one's after a gift), so no
     * way to win by peace is without music, and none is one easy thing repeated. Trading is no deed.
     */
    public enum Deed { NONE, FOOD, MUSIC, FIGHT }

    /** From here up a rival offers to join. */
    public static final int JOIN = 90;
    /** Its want met for the first time, and met again. */
    public static final int MET = 50, AGAIN = 15;
    /** The Proud one's champion beat the chief's kin: it liked the fight all the same, for the first one lost in a day. */
    public static final int GOOD_FIGHT = 10;
    /** A pact that waited for its price in a save from before Dec 2026, honoured once ({@link RivalTribe#settled}). */
    public static final int PACT = 30;
    /** What each rival won adds to every one not yet won, on top of their feuds and friendships. */
    public static final int WORD_SPREADS = 10;
    /** A good performance alone, with one or two kin, and with a full band. */
    public static final int SONG_ALONE = 12, SONG_BAND = 20, SONG_FULL = 30;
    /** A second good performance in a row for the same rival is worth this share, and so is the third. */
    public static final int SONG_AGAIN_SHARE = 3;
    /** Good performances in a row that warm a rival. Past them it has heard enough until something else is done for it. */
    public static final int SONGS_IN_A_ROW = 3;
    /** The most a deed's warmth carries over to a rival's friends and enemies, as if it were a full band's song. */
    public static final int RIPPLES = 30;

    // ---- the five wants ----------------------------------------------------------------------------------------

    /** The Hungry one: hand loads of the food it asks for, and a single load once it was met before. */
    public static final int LOADS = 2, LOADS_AGAIN = 1;

    /**
     * The Proud one: its champion's health and attack, as a share of what the kin that faces it has by its body alone.
     * A kin nobody armed hits for no more than its body and loses; one with its hunting skill and a weapon wins narrowly.
     * The body meant is the chief's own, so a better one designed for fighters counts in full.
     */
    public static final double CHAMPION_HEALTH = 1.1, CHAMPION_ATTACK = 1.1;
    /** A bout is settled on points after this long, and whoever would be left with this share of their health yields. */
    public static final int BOUT_TICKS = 60 * 20;
    public static final double YIELD = 0.3;
    /** The chief says yes to the kin that would fight within this long of being asked. */
    public static final int ASK_TICKS = 10 * 20;
    /** How near its Totem a kin stands to be picked for the bout. */
    public static final double RING = 16;

    /** The Frightened one: a beast comes while the chief is this near its camp, and gives up when they are this far. */
    public static final double BEAST_NEAR = 48, BEAST_FAR = 96;
    /** After a beast that wasn't driven off, the next comes this much later. */
    public static final int BEAST_GAP = 2 * 60 * 20;

    // ---- the trail ---------------------------------------------------------------------------------------------

    /** Visits to a camp before a trail to it shows, how near counts as a visit, and how far away the last one ends. */
    public static final int TRAIL_VISITS = 2;
    public static final double VISIT_NEAR = 24, VISIT_ENDS = 64;
    /** How much faster the tribe goes on its trails, and how far to the side of one still counts. */
    public static final double TRAIL_SPEED = 0.30, TRAIL_HALF = 4;

    /** What a good performance is worth with this many kin playing along; {@code again}: not the first in a row. */
    public static int song(int band, boolean again) {
        int full = band >= MusicRules.BAND_FULL ? SONG_FULL : band > 0 ? SONG_BAND : SONG_ALONE;
        return again ? Math.max(1, Math.round(full / (float) SONG_AGAIN_SHARE)) : full;
    }

    /** What a good performance is worth when the rival has heard {@code heard} good ones in a row already; {@code since}: any since its want was met or the day began. */
    public static int songAfter(int heard, boolean since, int band) { return heard >= SONGS_IN_A_ROW ? 0 : song(band, since || heard > 0); }

    /** Whether a performance is what the Musical one wants to hear: a full band, and not one note missed. */
    public static boolean flawless(int band, int slips) {
        return band >= MusicRules.BAND_FULL && slips == 0;
    }

    /** Whether a rival at this meter offers to join. */
    public static boolean offers(int meter) { return meter >= JOIN; }

    /** How far along the way to joining a meter is, 0 to {@link #JOIN}. */
    public static int along(int meter) { return Math.max(0, Math.min(JOIN, meter)); }

    /**
     * What a rival from before the one meter had come to: it needed three performances or twelve route points, and
     * then to be friendly or a pact. Its meter is raised to this once, so no song or load is forgotten.
     */
    public static int cameTo(int performances, int points) {
        return Math.max(Math.min(3, Math.max(0, performances)) * JOIN / 3, Math.min(12, Math.max(0, points)) * (JOIN - PACT) / 12);
    }

    /** Whether the kin won a bout that ran out of time: the greater share of health left. */
    public static boolean onPoints(double kin, double champion) { return kin > champion; }

    /** Whether a place is on the straight way between two others, but not right at either end. */
    public static boolean onTrail(double ax, double az, double bx, double bz, double x, double z) {
        double dx = bx - ax, dz = bz - az, length = Math.hypot(dx, dz);
        if (length < 1) return false;
        double along = ((x - ax) * dx + (z - az) * dz) / length, side = Math.abs((x - ax) * -dz + (z - az) * dx) / length;
        return along >= 0 && along <= length && side <= TRAIL_HALF;
    }

    /** What the chief can do for this rival next, for the goal line and its Totem: its want, or the ways besides it. */
    public static String words(RivalTribe r, long day) {
        boolean played = r.meeting().row(Deed.MUSIC, day) > 0;
        if (!r.meeting().wants(day)) return played || r.kind() == RivalKind.MUSICAL ? "give them food, then play for them" : "play for them";
        return switch (r.kind()) {
            case HUNGRY -> "bring them " + (r.wantLoads() - r.meeting().loads()) * RivalRules.handLoad(r.wantAsk()) + " "
                    + r.wantAsk().name().toLowerCase(java.util.Locale.ROOT);
            case PROUD -> "let your best kin face their best fighter at their Totem";
            case MUSICAL -> "play them a song without one missed note, with " + MusicRules.BAND_FULL + " kin beside you";
            case FRIGHTENED -> "drive off the beast that prowls round their camp";
            case WARLIKE -> "dare them at their Totem, then beat back their raid on your camp";
        };
    }
}

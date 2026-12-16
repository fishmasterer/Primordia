package dev.primordia.core.tribe;

import dev.primordia.core.anim.Activity;

/**
 * The tribe's daily life between jobs: what makes a camp look lived in rather than staffed. The shape comes from games
 * that do this well. Spore's tribe members dance, play music and eat at the fire when they have nothing to do;
 * Minecraft villagers keep a day (work, then a gathering at the bell, then bed) and their children play tag; RimWorld
 * colonists gather at a campfire to socialise; Kingdom's and Valheim's camps centre on a fire at night. Here:
 * <ul>
 *   <li>Dusk: everyone not on an order walks to the hearth (a campfire by the Totem, or the Totem itself) and stands in
 *   a ring facing it. Members take turns dancing, the rest watch or eat, and one keeps a drum beat.</li>
 *   <li>Night: idle members and hatchlings sleep near the hearth; workers keep working.</li>
 *   <li>Day: idle adults wander over to each other and chatter; hatchlings play tag.</li>
 *   <li>Coming home: after the chief has been away a while, members near them run up and cheer.</li>
 * </ul>
 * Plain Java; the world side is {@code neoforge.tribe.TribeLife}. All numbers are invented, to be tuned in play.
 */
public final class TribeLifeRules {
    private TribeLifeRules() {}

    public enum Phase { DAY, GATHER, NIGHT }

    /** Day ticks (0 = sunrise, 12000 = sunset) of the dusk gathering: from just before sunset to full dark. */
    public static final int GATHER_FROM = 11_500, GATHER_TO = 13_800;
    /** Night ends a little before sunrise so sleepers are up as it gets light. */
    public static final int NIGHT_TO = 23_200;

    public static Phase phase(long dayTime) {
        long t = Math.floorMod(dayTime, 24_000L);
        if (t >= GATHER_FROM && t < GATHER_TO) return Phase.GATHER;
        if (t >= GATHER_TO && t < NIGHT_TO) return Phase.NIGHT;
        return Phase.DAY;
    }

    /** About 1.8 blocks of ring per member, never tighter than 3 blocks round the hearth or wider than 9. */
    public static double ringRadius(int members) {
        return Math.max(3.0, Math.min(9.0, members * 1.8 / (2 * Math.PI)));
    }

    /** Where member {@code index} of {@code count} stands, as an offset {x, z} from the hearth. */
    public static double[] ringSlot(int index, int count, double radius) {
        double a = 2 * Math.PI * index / Math.max(1, count);
        return new double[]{Math.sin(a) * radius, Math.cos(a) * radius};
    }

    /** Sleepers lie just outside the ring, so the fire stays visible between them. */
    public static double sleepRadius(int members) {
        return ringRadius(members) + 1.5;
    }

    /** One turn round the fire, in ticks: each member dances for {@link #DANCE_TICKS} of it and eats once. */
    public static final int TURN_TICKS = 240, DANCE_TICKS = 80, EAT_AT = 150;

    /**
     * What member {@code index} does at the hearth on {@code tick}: dancing (shown as the celebrate hop) in turns, so
     * about a third of the ring is dancing at any moment and the dancers move round the circle, else watching.
     */
    public static Activity atHearth(int index, long tick) {
        long t = Math.floorMod(tick + index * 83L, (long) TURN_TICKS);
        return t < DANCE_TICKS ? Activity.CELEBRATE : Activity.NONE;
    }

    /** Whether member {@code index} takes a bite on {@code tick} (once per turn, while watching). */
    public static boolean eatsAt(int index, long tick) {
        return Math.floorMod(tick + index * 83L, (long) TURN_TICKS) == EAT_AT;
    }

    /** A two-second bar, "boom . boom . boom-boom boom": the beats are the ticks within the bar. */
    static final int BAR = 40;
    static final int[] BEATS = {0, 10, 20, 25, 30};

    /** 0 for no beat, 1 for a beat, 2 for the bar's downbeat (played louder and lower). */
    public static int drum(long tick) {
        int t = (int) Math.floorMod(tick, (long) BAR);
        if (t == 0) return 2;
        for (int b : BEATS) if (b == t) return 1;
        return 0;
    }

    /** The chief counts as away beyond this many blocks from the Totem, or offline. */
    public static final double AWAY_RANGE = 48;
    /** Members cheer when the chief comes back within this range after being away at least {@link #WELCOME_AFTER}. */
    public static final double HOME_RANGE = 20;
    /** Two minutes, so walking to the edge of the claim and back doesn't set it off. */
    public static final int WELCOME_AFTER = 2_400;

    /**
     * The next value of the chief's away timer, in ticks, after {@code step} ticks. Grows while away, holds in the
     * band between home and away, and resets on getting home (when {@link #welcomes} decides about a cheer).
     */
    public static int away(int awayTicks, boolean online, double distance, int step) {
        if (!online || distance > AWAY_RANGE) return Math.min(awayTicks + step, 1_000_000);
        if (distance <= HOME_RANGE) return 0;
        return awayTicks;
    }

    /** Whether coming home now earns a welcome. */
    public static boolean welcomes(int awayTicks, boolean online, double distance) {
        return online && distance <= HOME_RANGE && awayTicks >= WELCOME_AFTER;
    }

    /** On a free day check (about every half second), how often an idle adult goes to chat: about once a minute. */
    public static final int CHAT_ODDS = 120;
    /** A chat lasts about five seconds. */
    public static final int CHAT_TICKS = 100;
    /** Hatchlings start a game of tag about every 20 seconds while there's someone to chase. */
    public static final int PLAY_ODDS = 40;
    /** A round of tag lasts at most this long before the hatchling loses interest. */
    public static final int PLAY_TICKS = 400;
}

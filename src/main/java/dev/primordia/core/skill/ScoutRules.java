package dev.primordia.core.skill;

import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.sense.Sense;
import dev.primordia.core.sense.Senses;
import dev.primordia.core.wild.spawn.Niche.Rhythm;

import java.util.Optional;
import java.util.Set;

/**
 * How far a party sees and what it reads from tracks (docs/scouting.md): Bannerlord's rules, with one of its map's units as 8 blocks and an hour
 * as a thousand ticks, and with what a party sees, hears and smells made ours: it goes by the bodies in it ({@link Senses}). What a reading tells is
 * ours too where it speaks of horses, which nobody here has. Pure. None of it is playtested.
 */
public final class ScoutRules {
    private ScoutRules() {}

    public static final int HOUR = 1_000;

    // ---- sight ------------------------------------------------------------------------------------------------------

    /** What a party of ordinary eyes sees by day, what each point of skill adds, and the most anybody sees. */
    private static final double DAY = 96, POINT = 0.48, MOST = 480;
    /** What is left of it at night without night eyes, and in woods. */
    private static final double NIGHT = 0.5, WOODS = 0.7;

    /** The perception and the size in the middle of the wild species a world makes, measured on 5,200 of them (ScoutTests prints and checks both). */
    public static final double PERCEPTION = 17, SIZE = 1.45;
    /** An ordinary body: what whoever has none of their own is taken for. */
    public static final Senses ORDINARY = new Senses(PERCEPTION, Set.of(Sense.EYES), false, false, false, SIZE);

    /** How far eyes see, as a share of ordinary ones: this much with none at all, this much more at ordinary perception, and this at most. */
    private static final double BLIND = 0.6, KEEN = 0.4, KEENEST = 1.6;

    /** How far a body sees by day, as a share of what ordinary eyes do. */
    public static double eyes(Senses s) {
        return s.has(Sense.EYES) ? Math.max(BLIND, Math.min(KEENEST, BLIND + KEEN * s.perception() / PERCEPTION)) : BLIND;
    }

    /** Whoever is more than the first above the ground sees a block further for each block, and the second at most. */
    private static final double TALL = 4, HEIGHT = 64;

    /** What standing or flying so high above the ground adds. */
    public static double height(double above) { return Math.max(0, Math.min(HEIGHT, above - TALL)); }

    /** How far a party looks, in blocks, with these senses and the best scout there; {@code more} is what talents and height add. */
    public static double sight(Senses s, double scouting, boolean night, double more) {
        return Math.min(MOST, DAY * eyes(s) * (night && !s.nightEyes() ? NIGHT : 1) + POINT * scouting + more);
    }

    /** What each point adds to that. */
    public static double further(double scouting) { return POINT * scouting; }

    /** How far off so many are seen by somebody with this sight: a few stay hidden longer, and the woods hide everyone. */
    public static double shows(double sight, int size, boolean woods) {
        return sight * Math.min(1, 1.1 - 0.5 * Math.exp(-size / 200.0)) * (woods ? WOODS : 1);
    }

    /** How far ears hear a party, what each point of skill adds, how much further echo does, and what rain leaves of it. */
    private static final double HEARS = 64, HEARD = 0.24, ECHO = 1.5, RAIN = 0.5;

    /** How far off others are heard, whatever the light and the land: nothing without ears. */
    public static double hearing(Senses s, double scouting, boolean rain) {
        return s.has(Sense.EARS) ? (HEARS + HEARD * scouting) * (s.echo() ? ECHO : 1) * (rain ? RAIN : 1) : 0;
    }

    /** How near the warmth of others shows them at night as daylight would. */
    public static final int WARMTH = 48;

    /**
     * What a party notices others by, all in blocks.
     *
     * @param sight   how far it sees now
     * @param hearing how far it hears now
     * @param warm    how far it would see by day, if it feels heat and it is night; else 0
     */
    public record Look(double sight, double hearing, double warm) {
        public static Look of(Senses s, double scouting, boolean night, boolean rain, double more) {
            return new Look(ScoutRules.sight(s, scouting, night, more), ScoutRules.hearing(s, scouting, rain), night && s.has(Sense.HEAT) ? ScoutRules.sight(s, scouting, false, more) : 0);
        }

        /** Nobody further off than this is noticed. */
        public double most() { return Math.max(sight, hearing); }
    }

    /** What a party knows of another: nothing, that somebody is there and about how many, or who it is. */
    public enum Notice { NONE, HEARD, SEEN }

    /** Whether so many are seen from {@code far} off, or at least heard. */
    public static Notice notices(Look look, int size, boolean woods, double far) {
        double seen = Math.max(shows(look.sight, size, woods), Math.min(WARMTH, shows(look.warm, size, woods)));
        return far <= seen ? Notice.SEEN : far <= look.hearing ? Notice.HEARD : Notice.NONE;
    }

    /** What ground a hideout lies on. */
    public enum Ground { OPEN, WOODS, UNDER }

    /** How much more sight is worth to find a hideout with the sense that fits the ground, and how good eyes must be for open ground. */
    private static final double FITS = 1.5, SHARP = 1.2;

    /** Whether a party has the sense that fits: a nose in woods, ears under the ground, heat at night, or sharp eyes in the open by day. */
    public static boolean fits(Senses s, Ground ground, boolean night) {
        return night && s.has(Sense.HEAT) || switch (ground) {
            case WOODS -> s.has(Sense.NOSE);
            case UNDER -> s.has(Sense.EARS);
            case OPEN -> !night && eyes(s) >= SHARP;
        };
    }

    /** What a party's sight counts for when it looks for a hideout: whoever feels heat loses nothing by night. */
    public static double seeks(Look look, Senses s, Ground ground, boolean night) {
        return Math.max(look.sight, look.warm) * (fits(s, ground, night) ? FITS : 1);
    }

    /** How far off a robbers' hideout may be spotted, and the odds of it in an hour. */
    public static double hideout(double sight, double far) {
        double reach = 1.2 * sight;
        return far >= reach ? 0 : 1 - (far / reach) * (far / reach);
    }

    // ---- tracks -----------------------------------------------------------------------------------------------------

    /** The longest a track lasts. */
    public static final int LONGEST = 28 * HOUR;

    /** How often tracks are looked for: four times an hour. */
    public static final int LOOK = HOUR / 4;

    /** The odds that a party on the road leaves none this hour. */
    public static double leavesNone(int size) { return 0.5 - 0.01 * size; }

    /** How long a track lasts, in ticks: longer after many, half as long in snow. {@code luck} is from 0 to 1. */
    public static int lasts(int size, double luck, boolean snow) {
        return (int) (LONGEST * Math.min(1, (0.5 + 0.5 * luck + 0.007 * size) / 2) * (snow ? 0.5 : 1));
    }

    /** How far off tracks are found, in blocks: nobody finds any without the skill. */
    public static double reach(double scouting) { return 0.8 * scouting; }

    /** How far a nose finds tracks, and how far whoever has no eyes for them does, as shares of the reach of eyes. */
    private static final double SCENT = 1.25, GROPES = 0.6;

    /**
     * What somebody finds a track of so many by, this old and this far off: its prints with the eyes, or else its scent with the nose. The dark
     * hides prints from all but night eyes and never hides scent; rain takes scent away. Whoever has no eyes still makes prints out from
     * nearer by. Their talents let them look {@code further}.
     */
    public static Optional<Sense> finds(Senses s, double scouting, double further, long age, double far, int size, boolean night, boolean rain) {
        double reach = reach(scouting) * (1 + further);
        if (finds(scouting, reach * (s.has(Sense.EYES) ? 1 : GROPES), age, far, size, night && !s.nightEyes())) return Optional.of(Sense.EYES);
        return s.has(Sense.NOSE) && !rain && finds(scouting, reach * SCENT, age, far, size, false) ? Optional.of(Sense.NOSE) : Optional.empty();
    }

    private static boolean finds(double scouting, double reach, long age, double far, int size, boolean night) {
        return reach > 0 && far <= reach && scouting > -75 + 100.0 * age / LONGEST + 100 * far / reach + Math.max(0, 100 - size) * (night ? 10 : 1);
    }

    /** What a track tells, one thing more for each 25 points: some of it from the prints, which are for the eyes, and some from the scent. */
    public enum Fact {
        SIZE(Sense.EYES), AGE(Sense.NOSE), SPEED(Sense.EYES), SKILL(Sense.EYES), KIND(Sense.EYES), FOOD(Sense.NOSE), LADEN(Sense.EYES), ENEMY(Sense.NOSE), PEOPLE(Sense.NOSE), NAME(Sense.NOSE);

        public final Sense by;

        Fact(Sense by) { this.by = by; }
    }

    /** Without the sense for it a fact takes this many times the points. */
    private static final double WITHOUT = 1.5;

    /** The points a fact takes. Over {@link Skill#TOP} it is out of reach. */
    public static double takes(Senses s, Fact f) { return 25 * (f.ordinal() + 1) * (s.has(f.by) ? 1 : WITHOUT); }

    public static boolean tells(Senses s, double scouting, Fact f) { return scouting >= takes(s, f); }

    /** A number as the track gives it, from and to: ten wide at first, a tenth less for each 30 points, and exact at the top. */
    public static int[] about(double scouting, int n, long seed) {
        int wide = (int) Math.round(10 - Math.floor(Math.min(Skill.TOP, scouting) / 30));
        if (wide <= 0) return new int[]{n, n};
        int from = Math.max(0, n - (int) Math.floorMod(seed, wide + 1L));
        return new int[]{from, from + wide};
    }

    // ---- who notices a player's party, and from how far --------------------------------------------------------------

    /** How far off a body is noticed, as a share of how far an ordinary one is: by its size, between these, and less if it hides. */
    public static final double LITTLE = 0.8, LARGE = 1.25;
    private static final double SMALL_SHARE = 0.6, SIZE_SHARE = 0.4, HIDES = 0.8;

    public static double shown(Senses s) {
        return Math.max(LITTLE, Math.min(LARGE, SMALL_SHARE + SIZE_SHARE * s.size() / SIZE)) * (s.stealth() ? HIDES : 1);
    }

    /** How far a rival party sees in the hours its people are awake, if they aren't the day, and a night people by day. */
    private static final double AWAKE = 96, ASLEEP = 48;

    /** How far a rival party sees others, as a share of {@link PartyWits#SEES}, which is what a people of the day always does. */
    public static double rival(Rhythm waking, long dayTime, boolean night) {
        int t = (int) Math.floorMod(dayTime, 24_000L);
        return switch (waking) {
            case NOCTURNAL -> night ? AWAKE : ASLEEP;
            case CREPUSCULAR -> t >= 22_000 || t < 3_000 || t >= 10_500 && t < 14_500 ? AWAKE : PartyWits.SEES; // as wild creatures of dusk and dawn are out (HerdRhythm)
            default -> PartyWits.SEES;
        } / PartyWits.SEES;
    }

    // ---- what teaches -----------------------------------------------------------------------------------------------

    /** A hideout spotted. */
    public static final int HIDEOUT = 500;
    /** What Bannerlord's experience for a track is times here: there are far fewer parties. */
    private static final int TRACK = 20;
    public static final double LORD = 10, ROBBERS = 4, CARAVAN = 3;

    /** A track found: more for an old one and for a few. {@code whose} is one of the three for an enemy, or 1 for anybody else's. */
    public static double found(long age, int size, double whose) {
        return TRACK * 0.2 * (1 + (double) age / HOUR) * (1 + 0.02 * Math.max(0, 100 - size)) * whose;
    }

    /** An hour on the road at this many blocks a second with so many: rough land teaches more. Nothing for hardly moving. */
    public static double travelled(double pace, int men, boolean rough) {
        double n = pace * (1 + Math.pow(Math.max(0, men), 0.66)) * (rough ? 0.25 : 0.15);
        return n < 5 ? 0 : 5 * n;
    }

    /** A city, castle or town met; a stretch of land nobody has lived near; a structure on it; and a map begun. */
    public static final int MET = 400, LAND = 10, STRUCTURE = 100, MAP = 50;
    /** Land that nobody has been near for longer than this many ticks in all is new. */
    public static final int NEW = 60 * 20;
}

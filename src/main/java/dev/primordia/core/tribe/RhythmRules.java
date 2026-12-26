package dev.primordia.core.tribe;

import dev.primordia.core.tribe.MusicRules.Instrument;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The music route's rhythm game (Sky, 25 Dec 2026: "a simple rhythm mini game with beats similar to the ritual dance
 * they do every night"). Each call of a performance is a pattern: the rival chief plays it for a bar, then the player
 * plays it back in the next bar on the Z, X and C keys (drum, flute, horn). The bar is the dusk ritual's: two seconds,
 * eight steps of five ticks ({@code TribeLifeRules.BAR}).
 *
 * <p>Pacing (approved 25 Dec 2026): one performance per rival a day, three to win; they grow from 4 calls to 6 to an
 * 8-call finale that ends on a long pattern; a call passes with about 3 of 4 notes in time; a performance passes with
 * at most {@link MusicRules#missesAllowed} failed calls (one more if the chief rehearsed that day). After a failure
 * there is one more try that day, then the rival waits until tomorrow. Patterns heard yesterday come last today.
 *
 * <p>Plain Java; the world side is {@code neoforge.tribe.RivalMusic} and the HUD is {@code neoforge.client.RhythmClient}.
 */
public final class RhythmRules {
    private RhythmRules() {}

    /** Ticks per step at the ritual's speed, and in the tutorial's slow songs. */
    public static final int STEP_TICKS = 5, SLOW_STEP_TICKS = 8;
    /** Steps in a bar, and in the count-in before each call. */
    public static final int BAR_STEPS = 8;
    /** Ticks between one call's last note and the next call's count-in. */
    public static final int GAP_TICKS = 30;
    /** Ticks after a call's answer bar the server waits for the player's result before counting it unanswered. */
    public static final int RESULT_GRACE_TICKS = 60;
    /** Ticks a hit pauses the song before the call starts again. */
    public static final int HIT_PAUSE_TICKS = 40;
    /** Timing windows, in ticks either side of the note: perfect, and good. Anything wider is a miss. */
    public static final double PERFECT_TICKS = 1.0, GOOD_TICKS = 2.5;
    /** Stray presses forgiven in a call before each one costs a hit (so mashing every key never passes). */
    public static final int STRAY_FREE = 1;
    /** Calls in a practice session at the home Totem, and the passes in it that make the chief "Rehearsed". */
    public static final int PRACTICE_CALLS = 4, PRACTICE_PASSES = 3;
    /** Failed performances a rival sits through in a day before it waits for tomorrow. */
    public static final int TRIES_PER_DAY = 2;

    /**
     * One pattern: a name, its notes ({@code D} drum, {@code F} flute, {@code H} horn, {@code .} rest, one per step;
     * 8 steps or a long 16), the flute's notes as degrees of the ritual's pentatonic scale, and how many instruments it
     * belongs to (1 drum only, 2 drum and flute, 3 all three).
     */
    public record Pattern(String name, String notes, int[] flute, int kinds) {
        public int steps() { return notes.length(); }

        public boolean longOne() { return steps() > BAR_STEPS; }

        /** The instrument on step {@code i}, or null for a rest. */
        public Instrument at(int i) {
            return switch (notes.charAt(i)) {
                case 'D' -> Instrument.DRUM;
                case 'F' -> Instrument.FLUTE;
                case 'H' -> Instrument.HORN;
                default -> null;
            };
        }

        public int noteCount() {
            int n = 0;
            for (int i = 0; i < steps(); i++) if (at(i) != null) n++;
            return n;
        }

        public Set<Instrument> uses() {
            Set<Instrument> out = EnumSet.noneOf(Instrument.class);
            for (int i = 0; i < steps(); i++) if (at(i) != null) out.add(at(i));
            return out;
        }

        /** The pentatonic degree (0-5) of the {@code n}th flute note. */
        public int fluteDegree(int n) {
            return flute.length == 0 ? 2 : flute[Math.floorMod(n, flute.length)];
        }

        /**
         * The pitch the note on step {@code i} sounds at: the drum as at the dusk ritual (the bar's downbeat lower), the
         * flute on its pentatonic degree, the horn a little lower on a downbeat.
         */
        public float pitch(int i) {
            Instrument k = at(i);
            if (k == null) return 1f;
            boolean down = i % BAR_STEPS == 0;
            return switch (k) {
                case DRUM -> down ? 0.7f : 0.85f;
                case HORN -> down ? 0.9f : 1.0f;
                case FLUTE -> {
                    int n = 0;
                    for (int j = 0; j < i; j++) if (at(j) == Instrument.FLUTE) n++;
                    yield flutePitch(fluteDegree(n));
                }
            };
        }

        /** The note's volume: the drum's downbeat louder, as at the ritual. */
        public float volume(int i) {
            return at(i) == Instrument.DRUM && i % BAR_STEPS != 0 ? 0.6f : 0.9f;
        }

        /** Notes of the instruments in {@code stands} that a band playing along carries for the player. */
        public int carried(Set<Instrument> stands) {
            int n = 0;
            for (int i = 0; i < steps(); i++) if (at(i) != null && stands.contains(at(i))) n++;
            return n;
        }
    }

    private static Pattern p(String name, String notes, int kinds, int... flute) {
        return new Pattern(name, notes, flute, kinds);
    }

    /** The 30 patterns heard in the previews Sky approved (rhythm-music-previews), 10 for each size of rival. */
    public static final List<Pattern> ALL = List.of(
            p("Ritual", "D.D.DDD.", 1), p("March", "D.D.D.D.", 1), p("Heartbeat", "DD..DD..", 1),
            p("Hunt", "D..D..D.", 1), p("Gallop", "D.DD.DD.", 1), p("Pounding", "DDD.DDD.", 1),
            p("Prowl", "D...D.DD", 1), p("Drumroll", "D.DDDD.D", 1), p("Tracker", "DD.DD.D.", 1),
            p("Long walk", "D.D.DDD.D..D..D.", 1),
            p("Fireside", "D.D.DDF.", 2, 4), p("Birdcall", "D.F.D.F.", 2, 3, 5), p("Firefly", "DD.F.DF.", 2, 2, 4),
            p("Riverstep", "D..FD.FF", 2, 1, 3, 2), p("Ember", "DFD.DF..", 2, 4, 2), p("Morning", "F.D.F.D.", 2, 2, 4),
            p("Bluebird", "D.FFD.F.", 2, 3, 4, 5), p("Creek", "DF.DF.DF", 2, 1, 2, 3), p("Lullaby", "F..DF..D", 2, 4, 2),
            p("Moonrise", "D.F.DDF.D.FFD.F.", 2, 2, 3, 4, 5, 4),
            p("Great dance", "D.F.DDH.", 3, 3), p("Elder", "H.D.FDD.", 3, 0), p("Storm", "DDF.H.FD", 3, 5, 3),
            p("Gathering", "D.DFH.DF", 3, 2, 4), p("Thunder", "H..DFDH.", 3, 3), p("Tusk", "H.DDF.H.", 3, 3),
            p("Hearthfire", "DFH.DFH.", 3, 2, 4), p("Wildfire", "DDFHD.FH", 3, 5, 4), p("Chieftain", "H.F.DDDH", 3, 4),
            p("Grand dance", "D.F.DDH.H.DFD.FH", 3, 3, 4, 5));

    /** The tutorial's three lessons: the drum alone, then the flute joins, then the horn. Played slow. */
    public static final List<Pattern> LESSONS = List.of(byName("Ritual"), byName("Birdcall"), byName("Great dance"));

    public static Pattern byName(String name) {
        for (Pattern x : ALL) if (x.name().equals(name)) return x;
        throw new IllegalArgumentException(name);
    }

    public static int indexOf(Pattern x) {
        return ALL.indexOf(x);
    }

    /** A rival's patterns: those for the number of instruments it wants (1 to 3). */
    public static List<Pattern> group(int kinds) {
        int k = Math.max(1, Math.min(3, kinds));
        List<Pattern> out = new ArrayList<>();
        for (Pattern x : ALL) if (x.kinds() == k) out.add(x);
        return out;
    }

    /** Calls in a rival's next performance, by how many it has already enjoyed: 4, then 6, then 8. */
    public static int callsFor(int passedSoFar) {
        return passedSoFar <= 0 ? 4 : passedSoFar == 1 ? 6 : 8;
    }

    /**
     * The patterns of one performance. The rival's short patterns are put in an order fixed by its seed, and each day
     * starts {@code 4} further along it, so yesterday's first four never open today's (a retry that day is the same
     * song). The finale (8 calls) closes on the group's long pattern; shorter performances leave it out.
     */
    public static List<Pattern> pick(int kinds, long seed, int passedSoFar, long day) {
        int n = callsFor(passedSoFar);
        List<Pattern> pool = new ArrayList<>(), longs = new ArrayList<>();
        for (Pattern x : group(kinds)) (x.longOne() ? longs : pool).add(x);
        Collections.shuffle(pool, new Random(seed * 31 + 17));
        boolean finale = n >= 8 && !longs.isEmpty();
        int shorts = finale ? n - 1 : n;
        int from = (int) Math.floorMod(day * callsFor(0), (long) pool.size());
        List<Pattern> out = new ArrayList<>(n);
        for (int i = 0; i < shorts; i++) out.add(pool.get((from + i) % pool.size()));
        // Within the day's run the order is the day's own, so the same neighbours don't always follow each other.
        Collections.shuffle(out, new Random(seed * 7919L + day));
        if (finale) out.add(longs.get(0));
        return out;
    }

    /** Practice at the home Totem: {@link #PRACTICE_CALLS} patterns from every group the chief can play. */
    public static List<Pattern> practice(Set<Instrument> owned, long seed) {
        List<Pattern> pool = new ArrayList<>();
        for (Pattern x : ALL) if (owned.containsAll(x.uses())) pool.add(x);
        if (pool.isEmpty()) pool.addAll(group(1));
        Collections.shuffle(pool, new Random(seed));
        List<Pattern> out = new ArrayList<>();
        for (int i = 0; i < PRACTICE_CALLS; i++) out.add(pool.get(i % pool.size()));
        return out;
    }

    // ---- timing ----------------------------------------------------------------------------------------------------

    /** Ticks from a call's start to the chief's first note (one bar of count-in). */
    public static int chiefStart(int stepTicks) {
        return BAR_STEPS * stepTicks;
    }

    /** Ticks from a call's start to the player's first note. */
    public static int answerStart(Pattern x, int stepTicks) {
        return chiefStart(stepTicks) + x.steps() * stepTicks;
    }

    /** Ticks from a call's start to the end of the player's bar. */
    public static int callLength(Pattern x, int stepTicks) {
        return answerStart(x, stepTicks) + x.steps() * stepTicks;
    }

    public enum Judgement { PERFECT, GOOD, MISS }

    /** How a press {@code offset} ticks from its note is judged. */
    public static Judgement judge(double offset) {
        double a = Math.abs(offset);
        return a <= PERFECT_TICKS ? Judgement.PERFECT : a <= GOOD_TICKS ? Judgement.GOOD : Judgement.MISS;
    }

    /**
     * Whether a call passes: {@code hits} notes in time (a band's carried notes included), less any stray presses past
     * {@link #STRAY_FREE}, must reach three quarters of the notes, rounded up.
     */
    public static boolean passes(int hits, int strays, int notes) {
        if (notes <= 0) return true;
        int score = Math.min(hits, notes) - Math.max(0, strays - STRAY_FREE);
        return score * 4 >= notes * 3;
    }

    /** Notes a call needs: three quarters, rounded up. */
    public static int needed(int notes) {
        return (notes * 3 + 3) / 4;
    }

    /** Failed calls a performance may have: the band's allowance, and one more for a chief who rehearsed today. */
    public static int slipsAllowed(int band, boolean rehearsed) {
        return MusicRules.missesAllowed(band) + (rehearsed ? 1 : 0);
    }

    /**
     * Whether a rival takes another try today after {@code failsToday} failed performances: one retry, then it waits
     * for tomorrow ({@link #TRIES_PER_DAY}).
     */
    public static boolean triesLeftToday(int failsToday) {
        return failsToday < TRIES_PER_DAY;
    }

    /** The pitch a flute note on degree {@code d} sounds at: the ritual's pentatonic tune ({@code TribeLife.PENTATONIC}). */
    public static float flutePitch(int d) {
        int[] scale = {0, 2, 4, 7, 9, 12};
        return (float) Math.pow(2, (scale[Math.max(0, Math.min(5, d))] - 6) / 12.0);
    }

    // ---- where the song is drawn -----------------------------------------------------------------------------------

    /** Pixels from the top of the judgement that pops over the song log to the bottom of its lanes, and of the title and chips. */
    public static final int LOG_HEIGHT = 54 + 9 + 12 + 26, TITLE_HEIGHT = 27;

    /**
     * The bottom of the song's lanes on a screen {@code height} high, over the hearts, food, air and stamina, which reach
     * {@code bars} up from the bottom with the next row's place counted in (0.39.0 playtest: a creature with rows of hearts had them over the song).
     */
    public static int songBottom(int height, int bars) {
        return height - Math.max(49, bars) - 3;
    }

    /** Whether the song fits between the bars and its own title, {@code top} from the top. If not, the bars wait until it ends. */
    public static boolean fitsOverBars(int height, int bars, int top) {
        return songBottom(height, bars) - LOG_HEIGHT >= top + TITLE_HEIGHT;
    }
}

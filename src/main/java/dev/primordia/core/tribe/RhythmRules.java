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
 * From 26 Dec 2026 each performance climbs from easy to hard and fierce patterns ({@link Level}, {@link #MIX}).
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
    /** Timing windows, in ticks either side of the note: perfect, and good. Anything wider is a miss. Quick songs have narrower ones ({@link #good}). */
    public static final double PERFECT_TICKS = 1.0, GOOD_TICKS = 2.5;
    /** Stray presses forgiven in a call before each one costs a hit (so mashing every key never passes). */
    public static final int STRAY_FREE = 1;
    /** Calls in a practice session at the home Totem, and the passes in it that make the chief "Rehearsed". */
    public static final int PRACTICE_CALLS = 4, PRACTICE_PASSES = 3;
    /** Failed performances a rival sits through in a day before it waits for tomorrow. */
    public static final int TRIES_PER_DAY = 2;

    /**
     * How hard a pattern is: its speed, and the steps in its bar. An easy one is a bar of eight at the ritual's speed. The
     * others are played on sixteen quicker steps, with notes off the beat, runs, and two instruments at once.
     */
    public enum Level {
        EASY(STEP_TICKS, BAR_STEPS), HARD(4, 2 * BAR_STEPS), FIERCE(3, 2 * BAR_STEPS);

        /** Ticks per step, and steps in a bar. */
        public final int step, bar;

        Level(int step, int bar) {
            this.step = step;
            this.bar = bar;
        }

        /** The level whose speed this is: anything slower than a hard song is easy. */
        public static Level ofStep(int stepTicks) {
            return stepTicks <= FIERCE.step ? FIERCE : stepTicks <= HARD.step ? HARD : EASY;
        }
    }

    /**
     * One pattern: a name, its notes, one letter a step ({@code D} drum, {@code F} flute, {@code H} horn, {@code .} rest;
     * two at once are {@code f} drum and flute, {@code h} drum and horn, {@code x} flute and horn), the flute's notes as
     * degrees of the ritual's pentatonic scale, how many instruments it belongs to (1 drum only, 2 drum and flute, 3 all
     * three), and how hard it is.
     */
    public record Pattern(String name, String notes, int[] flute, int kinds, Level level) {
        public int steps() { return notes.length(); }

        /** Twice as long as the others of its level: kept for the finale. */
        public boolean longOne() { return steps() > level.bar; }

        /** Whether {@code i} is played on step {@code step}. */
        public boolean has(int step, Instrument i) {
            return (switch (i) {
                case DRUM -> "Dfh";
                case FLUTE -> "Ffx";
                case HORN -> "Hhx";
            }).indexOf(notes.charAt(step)) >= 0;
        }

        /** The instruments on a step: none for a rest, two for a chord. */
        public List<Instrument> at(int step) {
            List<Instrument> out = new ArrayList<>(2);
            for (Instrument i : Instrument.values()) if (has(step, i)) out.add(i);
            return out;
        }

        /** Notes to play; a chord is two. */
        public int noteCount() {
            int n = 0;
            for (int i = 0; i < steps(); i++) n += at(i).size();
            return n;
        }

        public Set<Instrument> uses() {
            Set<Instrument> out = EnumSet.noneOf(Instrument.class);
            for (int i = 0; i < steps(); i++) out.addAll(at(i));
            return out;
        }

        /** The pentatonic degree (0-5) of the {@code n}th flute note. */
        public int fluteDegree(int n) {
            return flute.length == 0 ? 2 : flute[Math.floorMod(n, flute.length)];
        }

        /**
         * The pitch {@code i} sounds at on step {@code step}: the drum as at the dusk ritual (the bar's downbeat lower),
         * the flute on its pentatonic degree, the horn a little lower on a downbeat.
         */
        public float pitch(int step, Instrument i) {
            boolean down = step % BAR_STEPS == 0;
            return switch (i) {
                case DRUM -> down ? 0.7f : 0.85f;
                case HORN -> down ? 0.9f : 1.0f;
                case FLUTE -> {
                    int n = 0;
                    for (int j = 0; j < step; j++) if (has(j, Instrument.FLUTE)) n++;
                    yield flutePitch(fluteDegree(n));
                }
            };
        }

        /** The note's volume: the drum's downbeat louder, as at the ritual. */
        public float volume(int step, Instrument i) {
            return i == Instrument.DRUM && step % BAR_STEPS != 0 ? 0.6f : 0.9f;
        }

        /** Notes of the instruments in {@code stands} that a band playing along carries for the player. */
        public int carried(Set<Instrument> stands) {
            int n = 0;
            for (int i = 0; i < steps(); i++) for (Instrument k : at(i)) if (stands.contains(k)) n++;
            return n;
        }
    }

    private static Pattern p(String name, String notes, int kinds, int... flute) {
        return new Pattern(name, notes, flute, kinds, Level.EASY);
    }

    private static Pattern hard(String name, String notes, int kinds, int... flute) {
        return new Pattern(name, notes, flute, kinds, Level.HARD);
    }

    private static Pattern fierce(String name, String notes, int kinds, int... flute) {
        return new Pattern(name, notes, flute, kinds, Level.FIERCE);
    }

    /**
     * The patterns, 25 for each size of rival: 10 easy ones (heard in the previews Sky approved, rhythm-music-previews),
     * 8 hard, 6 fierce and the fierce long one its finale ends on (Sky, 26 Dec 2026: "way more difficult rhythms").
     */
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
            p("Grand dance", "D.F.DDH.H.DFD.FH", 3, 3, 4, 5),

            hard("Stampede", "D.DDD.DDD.DDD.D.", 1), hard("Crossroads", "D..D..DD.D.DD.D.", 1),
            hard("Skitter", "D..DD.DDD..DD.D.", 1), hard("Ambush", "D...DDD...DDD.DD", 1),
            hard("Footrace", "DD.DD.DD.DD.DD..", 1), hard("Stumble", "D.DD.D.D.DD.D.DD", 1),
            hard("Rattle", "D.DD.D.DD.D.DD.D", 1), hard("Hailstones", "DDD..DDD..DDD.D.", 1),
            hard("Kingfisher", "D.FFD.F.DFF.D.F.", 2, 2, 3, 4, 3, 5, 2), hard("Crosswind", "D..FD.F.D..FD.FF", 2, 4, 3, 1),
            hard("Magpie", "DF.DF.DF.FD.FD..", 2, 1, 2, 3, 4, 5), hard("Rapids", "DFDF..DFDF..D.F.", 2, 2, 4, 3, 5, 2),
            hard("Fox step", "D.FFD.FfD.FFD.f.", 2, 3, 4, 5), hard("Dragonfly", "f..F.DF.f..F.DF.", 2, 2, 3, 4, 4, 3, 1),
            hard("Cicada", "FF.DFF.DFF.DF.D.", 2, 4, 4, 3, 3, 2, 2, 1), hard("Cloudburst", "D.DFF.DDF.DFF...", 2, 5, 4, 3, 2, 1),
            hard("Mammoth", "h.DDF.H.DDFFH.h.", 3, 1, 2), hard("War camp", "D.DH.DFF.DH.DFF.", 3, 3, 4, 2),
            hard("Bonfire", "DFH.DFH.DFH.D.h.", 3, 2, 3, 4), hard("Stone circle", "h.F.DF.Hh.F.DFF.", 3, 2, 3, 4, 2),
            hard("Eclipse", "H.FF.DD.H.FF.Dh.", 3, 4, 1), hard("Long hunt", "D.FH.DFH.D.FH.h.", 3, 2, 3, 5),
            hard("Tidebreak", "DDF.HH.FDDF.H.H.", 3, 4, 3, 1), hard("Sunrise", "x.DD.D.Fx.DD.DF.", 3, 1, 3, 2, 4),

            fierce("Avalanche", "DDDD..DDDD..DDD.", 1), fierce("Frenzy", "DD.DDD.DD.DDD.D.", 1),
            fierce("Earthquake", "D.DDDD.D.DDD.DD.", 1), fierce("Landslide", "DDD.DD.DDDD.D.DD", 1),
            fierce("Lightning", "D..DDDD..DD.DDD.", 1), fierce("Swarm", "DDDD.DD.DD.DDD.D", 1),
            fierce("Whirlwind", "DFDFD.FFDFDFD.F.", 2, 1, 2, 3, 4, 3, 2, 5), fierce("Hornet", "FFFD.FFFD.DFDF..", 2, 3, 4, 3, 4, 5, 4, 2, 1),
            fierce("Cascade", "f.FFD.DFf.FFDDF.", 2, 5, 4, 3, 2, 5, 4, 3, 1), fierce("Wildcat", "DDFFDDFF.DFDF.f.", 2, 2, 3, 3, 4, 2, 4, 5),
            fierce("Monsoon", "DF.DFDF.DFDFD.FF", 2, 1, 2, 3, 4, 3, 2, 1), fierce("Falcon", "f.DFf.DF.FDFDFf.", 2, 4, 5, 4, 2, 3, 4, 5, 5),
            fierce("Volcano", "DFHD.DFHDF.HDFh.", 3, 2, 3, 4, 5), fierce("Cyclone", "HFDHFD.DFHDFH.D.", 3, 4, 3, 2, 1),
            fierce("Uproar", "h.FDh.FDHFDFf.h.", 3, 2, 3, 4, 3, 5), fierce("Meteor", "DDFFHHD.FHFDFHD.", 3, 3, 4, 5, 4, 2),
            fierce("Wolfstorm", "x.DDx.DDFHDFHDx.", 3, 2, 3, 4, 3, 5), fierce("Titan", "h.hFDDFHh.FHDFf.", 3, 1, 2, 3, 4, 5),
            fierce("Thousand feet", "D..D..D.DD.DD.D.DDD.DDD.DDDD.DD.", 1),
            fierce("Storm flight", "D.FFD.F.DFDF.DF.f.FFD.DFDFDFf.f.", 2, 1, 2, 3, 2, 3, 4, 5, 4, 3, 2, 3, 4, 5, 5),
            fierce("World shaker", "h..FD.FHDFH.DFH.x.DDx.DFHDFHf.h.", 3, 2, 3, 4, 3, 5, 4, 3, 2, 5));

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

    /**
     * The calls of each performance, by the rival's instruments (1 to 3) and how many performances it has enjoyed: how many
     * are easy, hard and fierce. A finale opens on the group's easy long pattern and ends on its fierce one, both counted here.
     */
    private static final int[][][] MIX = {
            {{2, 2, 0}, {1, 4, 1}, {1, 4, 3}},
            {{1, 3, 0}, {1, 3, 2}, {1, 3, 4}},
            {{1, 2, 1}, {0, 3, 3}, {1, 2, 5}}};

    /** Calls of a level in a rival's next performance. */
    public static int callsOf(Level level, int kinds, int passedSoFar) {
        return MIX[Math.max(1, Math.min(3, kinds)) - 1][Math.max(0, Math.min(2, passedSoFar))][level.ordinal()];
    }

    /** Calls in a rival's next performance, by how many it has already enjoyed: 4, then 6, then 8. */
    public static int callsFor(int passedSoFar) {
        return passedSoFar <= 0 ? 4 : passedSoFar == 1 ? 6 : 8;
    }

    /**
     * The patterns of one performance, from easy to fierce ({@link #MIX}). The rival's patterns of each level are put in an
     * order fixed by its seed, and each day starts further along it, so a first performance never repeats yesterday's (a
     * retry that day is the same song). Only the finale (8 calls) has the long patterns: one to open and one to close.
     */
    public static List<Pattern> pick(int kinds, long seed, int passedSoFar, long day) {
        boolean finale = passedSoFar >= 2;
        List<Pattern> out = new ArrayList<>(callsFor(passedSoFar));
        for (Level level : Level.values()) {
            List<Pattern> pool = new ArrayList<>(), longs = new ArrayList<>();
            for (Pattern x : group(kinds)) if (x.level() == level) (x.longOne() ? longs : pool).add(x);
            boolean ends = finale && !longs.isEmpty();
            int n = callsOf(level, kinds, passedSoFar) - (ends ? 1 : 0);
            Collections.shuffle(pool, new Random(seed * 31 + 17 + level.ordinal()));
            int from = (int) Math.floorMod(day * n, (long) pool.size());
            List<Pattern> part = new ArrayList<>();
            for (int i = 0; i < n; i++) part.add(pool.get((from + i) % pool.size()));
            // Within the day's run the order is the day's own, so the same neighbours don't always follow each other.
            Collections.shuffle(part, new Random(seed * 7919L + day));
            if (ends) part.add(longs.get(0));
            out.addAll(part);
        }
        return out;
    }

    /**
     * Practice at the home Totem: {@link #PRACTICE_CALLS} patterns the chief has the instruments for, two easy, one hard
     * and one fierce. The first three are enough to be Rehearsed.
     */
    public static List<Pattern> practice(Set<Instrument> owned, long seed) {
        Set<Instrument> with = owned.stream().anyMatch(i -> i == Instrument.DRUM) ? owned : EnumSet.of(Instrument.DRUM);
        Random rng = new Random(seed);
        List<Pattern> out = new ArrayList<>();
        for (Level level : Level.values()) {
            List<Pattern> pool = new ArrayList<>();
            for (Pattern x : ALL) if (x.level() == level && with.containsAll(x.uses())) pool.add(x);
            Collections.shuffle(pool, rng);
            out.addAll(pool.subList(0, level == Level.EASY ? PRACTICE_CALLS - 2 : 1));
        }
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

    /** The perfect window at a speed, in ticks either side of the note. */
    public static double perfect(int stepTicks) {
        return Math.max(0.75, Math.min(PERFECT_TICKS, stepTicks * 0.2));
    }

    /** The good window at a speed, in ticks either side of the note: half a step, but never under 1.75 ticks (88 ms). */
    public static double good(int stepTicks) {
        return Math.max(1.75, Math.min(GOOD_TICKS, stepTicks * 0.5));
    }

    /** How a press {@code offset} ticks from its note is judged at a speed. */
    public static Judgement judge(double offset, int stepTicks) {
        double a = Math.abs(offset);
        return a <= perfect(stepTicks) ? Judgement.PERFECT : a <= good(stepTicks) ? Judgement.GOOD : Judgement.MISS;
    }

    /** Stray presses forgiven in a call of so many notes: {@link #STRAY_FREE}, and one for every eight in a longer one. */
    public static int strayFree(int notes) {
        return Math.max(STRAY_FREE, notes / 8);
    }

    /**
     * Whether a call passes: {@code hits} notes in time (a band's carried notes included), less any stray presses past
     * {@link #strayFree}, must reach three quarters of the notes, rounded up.
     */
    public static boolean passes(int hits, int strays, int notes) {
        if (notes <= 0) return true;
        int score = Math.min(hits, notes) - Math.max(0, strays - strayFree(notes));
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

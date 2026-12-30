package dev.primordia.core.tribe;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules.Judgement;
import dev.primordia.core.tribe.RhythmRules.Level;
import dev.primordia.core.tribe.RhythmRules.Pattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The song match: two players at either one's Totem play the same calls of the rhythm game ({@link RhythmRules}), for fun
 * or for what both put in, and the higher score wins (Sky, 30 Dec 2026). Scoring follows the well-known rhythm games:
 * Perfect and Good by timing, more for notes in a row, a bonus for a full combo and a grade at the end.
 *
 * <p>Each player is judged on their own clock with their own delay taken off ({@link #delay}), because a phone player
 * sees, hears and taps through a video stream. When a result reaches the server never matters.
 *
 * <p>Plain Java; the world side is {@code neoforge.tribe.SongMatches}, and what is staked is held by {@code neoforge.tribe.Wagers}.
 */
public final class SongMatchRules {
    private SongMatchRules() {}

    /** Both players are asked, accept and play within this many blocks of the Totem; while playing, this many more are forgiven. */
    public static final int RANGE = 32, SLACK = 8;
    /** Stacks one player can put in, and the slots of their pack they can come from (not armour, not the off hand). */
    public static final int MOST_STACKS = 10, PACK_SLOTS = 36;
    /** Ticks an invitation waits for its answer. */
    public static final int INVITE_TICKS = 20 * 120;
    /** Ticks a match waits when both players have gone, before it is off. */
    public static final int WAIT_TICKS = 20 * 60;
    /** Points of a note, before the run's bonus. */
    public static final int PERFECT = 100, GOOD = 50;
    /** What a press on no note costs, so that hitting every key all the time never pays. */
    public static final int STRAY = 25;
    /** Each note in a row adds this many hundredths to a note, up to the most. */
    public static final int RUN_STEP = 1, RUN_MOST = 50;
    /** For playing every note without a miss or a stray press. */
    public static final int FULL_COMBO = 1000;

    /** How hard the song is: its easy, hard and fierce calls. */
    public enum Tune {
        GENTLE(6, 2, 0), LIVELY(3, 3, 2), WILD(1, 3, 4);

        private final int[] calls;

        Tune(int... calls) { this.calls = calls; }

        public int calls(Level level) { return calls[level.ordinal()]; }

        public int calls() { return Arrays.stream(calls).sum(); }

        public static Tune of(int ordinal) { return values()[Math.floorMod(ordinal, values().length)]; }
    }

    /** The calls of a match, the same for both players: from easy to fierce, never the same one twice, never a finale's long ones. */
    public static List<Pattern> calls(Tune tune, long seed) {
        Random rng = new Random(seed);
        List<Pattern> out = new ArrayList<>();
        for (Level level : Level.values()) {
            List<Pattern> pool = new ArrayList<>();
            for (Pattern x : RhythmRules.ALL) if (x.level() == level && !x.longOne()) pool.add(x);
            Collections.shuffle(pool, rng);
            out.addAll(pool.subList(0, tune.calls(level)));
        }
        return out;
    }

    // ---- what a player did in a call --------------------------------------------------------------------------------

    /** An offset that means the note was never played, and a note number that means a press on no note. */
    public static final int MISSED = Short.MAX_VALUE, NO_NOTE = -1;

    /**
     * One thing that happened in a player's bar, in the order it happened: a note played {@code offsetMs} from its time (the
     * player's delay already taken off), a note missed, or a press on nothing. Notes are numbered step by step, and within
     * a step drum, flute, horn.
     */
    public record Beat(int note, int offsetMs) {
        public static final Beat STRAY = new Beat(NO_NOTE, 0);

        public static Beat missed(int note) { return new Beat(note, MISSED); }
    }

    /** The number of the note of {@code i} on {@code step}, or {@link #NO_NOTE}. */
    public static int noteAt(Pattern x, int step, Instrument i) {
        if (!x.has(step, i)) return NO_NOTE;
        int n = 0;
        for (int k = 0; k < step; k++) n += x.at(k).size();
        return n + x.at(step).indexOf(i);
    }

    public static Judgement judge(int offsetMs, int stepTicks) {
        return offsetMs == MISSED ? Judgement.MISS : RhythmRules.judge(offsetMs / 50.0, stepTicks);
    }

    /** The most beats a call can hold: every note, and as many strays as still matter. Anything more is left out. */
    public static int mostBeats(Pattern x) {
        return x.noteCount() + 200;
    }

    // ---- the score --------------------------------------------------------------------------------------------------

    /** A player's score so far. Built up one call after another with {@link #with}. */
    public record Score(int points, int perfect, int good, int missed, int strays, int run, int best) {
        public static final Score NONE = new Score(0, 0, 0, 0, 0, 0, 0);

        public int notes() { return perfect + good + missed; }

        public Score with(Judgement j) {
            if (j == Judgement.MISS) return new Score(points, perfect, good, missed + 1, strays, 0, best);
            int base = j == Judgement.PERFECT ? PERFECT : GOOD;
            int add = base * (100 + Math.min(RUN_MOST, run * RUN_STEP)) / 100;
            return new Score(points + add, perfect + (j == Judgement.PERFECT ? 1 : 0), good + (j == Judgement.GOOD ? 1 : 0), missed, strays, run + 1, Math.max(best, run + 1));
        }

        public Score stray() {
            return new Score(Math.max(0, points - STRAY), perfect, good, missed, strays + 1, 0, best);
        }

        /**
         * The score after a call. Beats are what the player's own game says happened; each note counts once, one that is
         * not there is ignored, and one never mentioned was missed.
         */
        public Score with(Pattern x, int stepTicks, List<Beat> beats) {
            boolean[] had = new boolean[x.noteCount()];
            Score s = this;
            for (Beat b : beats.subList(0, Math.min(beats.size(), mostBeats(x)))) {
                if (b.note() == NO_NOTE) { s = s.stray(); continue; }
                if (b.note() < 0 || b.note() >= had.length || had[b.note()]) continue;
                had[b.note()] = true;
                s = s.with(judge(b.offsetMs(), stepTicks));
            }
            for (boolean h : had) if (!h) s = s.with(Judgement.MISS);
            return s;
        }

        /** Every note played, and no press on nothing. */
        public boolean fullCombo() { return notes() > 0 && missed == 0 && strays == 0; }

        /** Points with the full combo's bonus: what the match is decided on. */
        public int total() { return points + (fullCombo() ? FULL_COMBO : 0); }

        /** How well it was played, 0 to 1: a Good is half a Perfect, and four strays cost a note. */
        public double accuracy() {
            return notes() == 0 ? 0 : Math.max(0, (perfect + 0.5 * good - 0.25 * strays) / notes());
        }

        public char grade() {
            double a = accuracy();
            return a >= 0.95 ? 'S' : a >= 0.85 ? 'A' : a >= 0.70 ? 'B' : a >= 0.50 ? 'C' : 'D';
        }
    }

    /** 0 if the first player won, 1 if the second did, -1 for a tie. */
    public static int winner(Score a, Score b) {
        return Integer.compare(a.total(), b.total()) == 0 ? -1 : a.total() > b.total() ? 0 : 1;
    }

    // ---- each player's delay ----------------------------------------------------------------------------------------

    /** The timing test: so many beats, this far apart; the first few are only to find the beat. */
    public static final int TEST_BEATS = 12, TEST_FREE = 3, TEST_NEEDS = 6, TEST_BEAT_MS = 800;
    /** The delays that are believed. Before the beat is a player who leads it a little; the most is a very slow stream. */
    public static final int LEAST_DELAY = -100, MOST_DELAY = 600;
    /** Taps may stray this far from the middle one, on average, before the test is asked for again. */
    public static final int TEST_SPREAD_MS = 70;

    /** What the timing test found. {@code good}: steady enough to use. */
    public record Delay(int ms, int spreadMs, boolean good) {}

    /**
     * A player's delay, from taps along to a steady beat: {@code taps} are milliseconds since the first beat. Each belongs to
     * the beat it can have been late for, so a delay of up to {@link #MOST_DELAY} is told from being early for the next.
     */
    public static Delay delay(List<Integer> taps) {
        Integer[] by = new Integer[TEST_BEATS];
        for (int t : taps) {
            int beat = Math.floorDiv(t - LEAST_DELAY, TEST_BEAT_MS), off = t - beat * TEST_BEAT_MS;
            if (beat < TEST_FREE || beat >= TEST_BEATS || off > MOST_DELAY || by[beat] != null) continue;
            by[beat] = off;
        }
        int[] offs = Arrays.stream(by).filter(java.util.Objects::nonNull).mapToInt(x -> x).sorted().toArray();
        if (offs.length < TEST_NEEDS) return new Delay(0, 0, false);
        int mid = offs[offs.length / 2];
        int spread = (int) Arrays.stream(offs).map(o -> Math.abs(o - mid)).average().orElse(0);
        return new Delay(mid, spread, spread <= TEST_SPREAD_MS);
    }
}

package dev.primordia.core;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Pattern;
import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.core.tribe.SongMatchRules.Beat;
import dev.primordia.core.tribe.SongMatchRules.Score;
import dev.primordia.core.tribe.SongMatchRules.Tune;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/** Dependency-free checks for the song match (core.tribe.SongMatchRules). Run with {@code ./gradlew songMatchTests}. */
public final class SongMatchTests {
    private static int passed, failed;

    public static void main(String[] args) {
        calls();
        scoring();
        mashing();
        delays();
        System.out.println("Song match tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else { failed++; System.out.println("FAILED: " + what); }
    }

    private static void calls() {
        for (Tune t : Tune.values()) for (long seed = 0; seed < 50; seed++) {
            List<Pattern> a = SongMatchRules.calls(t, seed);
            check("both players get the same notes", a.equals(SongMatchRules.calls(t, seed)));
            check("eight calls, none twice, none long", a.size() == 8 && t.calls() == 8 && new HashSet<>(a).size() == 8 && a.stream().noneMatch(Pattern::longOne));
            check("from easy to fierce", a.stream().map(p -> p.level().ordinal()).toList().equals(a.stream().map(p -> p.level().ordinal()).sorted().toList()));
        }
        for (Pattern x : RhythmRules.ALL) {
            List<Integer> n = new ArrayList<>();
            for (int s = 0; s < x.steps(); s++) for (Instrument i : Instrument.values()) if (x.has(s, i)) n.add(SongMatchRules.noteAt(x, s, i));
            boolean inOrder = n.size() == x.noteCount();
            for (int i = 0; i < n.size(); i++) inOrder &= n.get(i) == i;
            check("notes are numbered in order in " + x.name(), inOrder);
        }
        check("no note there", SongMatchRules.noteAt(RhythmRules.byName("Ritual"), 1, Instrument.DRUM) == SongMatchRules.NO_NOTE);
    }

    private static Score play(Tune t, long seed, int offsetMs) {
        Score s = Score.NONE;
        for (Pattern x : SongMatchRules.calls(t, seed)) {
            List<Beat> b = new ArrayList<>();
            for (int i = 0; i < x.noteCount(); i++) b.add(new Beat(i, offsetMs));
            s = s.with(x, x.level().step, b);
        }
        return s;
    }

    private static void scoring() {
        Score perfect = play(Tune.LIVELY, 4, 10), good = play(Tune.LIVELY, 4, 70), none = play(Tune.LIVELY, 4, SongMatchRules.MISSED);
        check("all perfect", perfect.missed() == 0 && perfect.good() == 0 && perfect.fullCombo() && perfect.grade() == 'S' && perfect.best() == perfect.notes());
        check("all good is a full combo worth less", good.fullCombo() && good.perfect() == 0 && good.total() < perfect.total() && good.grade() == 'C');
        check("early is as good as late", play(Tune.LIVELY, 4, -70).equals(good));
        check("nothing played", none.total() == 0 && none.grade() == 'D' && !none.fullCombo() && none.notes() == perfect.notes());
        check("a full combo's bonus", perfect.total() == perfect.points() + SongMatchRules.FULL_COMBO);
        Pattern x = RhythmRules.byName("March"); // four drums
        Score one = Score.NONE.with(x, 5, List.of(new Beat(0, 0), new Beat(0, 0), new Beat(9, 0), new Beat(-7, 0)));
        check("a note counts once, one that isn't there never, the rest are missed", one.perfect() == 1 && one.missed() == 3 && one.notes() == 4);
        check("a run is worth more", Score.NONE.with(x, 5, List.of(new Beat(0, 0), new Beat(1, 0), new Beat(2, 0), new Beat(3, 0))).points() == 100 + 101 + 102 + 103);
        Score broken = Score.NONE.with(x, 5, List.of(new Beat(0, 0), new Beat(1, 0), Beat.STRAY, new Beat(2, 0), new Beat(3, 0)));
        check("a stray breaks the run and the full combo", broken.best() == 2 && !broken.fullCombo() && broken.points() == 201 - 25 + 201);
        check("never below nothing", Score.NONE.stray().points() == 0);
        check("the run goes on over calls", Score.NONE.with(x, 5, List.of(new Beat(0, 0), new Beat(1, 0), new Beat(2, 0), new Beat(3, 0))).with(x, 5, List.of(new Beat(0, 0))).best() == 5);
        check("who won", SongMatchRules.winner(perfect, good) == 0 && SongMatchRules.winner(good, perfect) == 1 && SongMatchRules.winner(good, good) == -1);
        List<Beat> flood = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) flood.add(Beat.STRAY);
        check("a flood is cut", Score.NONE.with(x, 5, flood).strays() == SongMatchRules.mostBeats(x));
    }

    /** Hitting every key as fast as a hand can, against someone who plays half the notes. */
    private static void mashing() {
        Score mash = Score.NONE, half = Score.NONE;
        for (Pattern x : SongMatchRules.calls(Tune.LIVELY, 4)) {
            int st = x.level().step;
            boolean[] had = new boolean[x.noteCount()];
            List<Beat> b = new ArrayList<>(), h = new ArrayList<>();
            for (int ms = 0; ms < x.steps() * st * 50; ms += 100) for (Instrument i : Instrument.values()) {
                int hit = -1, off = 0;
                for (int s = 0; s < x.steps(); s++) {
                    int n = SongMatchRules.noteAt(x, s, i), o = ms - s * st * 50;
                    if (n >= 0 && !had[n] && SongMatchRules.judge(o, st) != RhythmRules.Judgement.MISS) { hit = n; off = o; break; }
                }
                if (hit < 0) b.add(Beat.STRAY);
                else { had[hit] = true; b.add(new Beat(hit, off)); }
            }
            for (int i = 0; i < x.noteCount(); i += 2) h.add(new Beat(i, 0));
            mash = mash.with(x, st, b);
            half = half.with(x, st, h);
        }
        check("mashing loses to half a song: " + mash.total() + " to " + half.total(), mash.total() < half.total());
    }

    private static List<Integer> taps(int delay, int shake, long seed) {
        Random r = new Random(seed);
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < SongMatchRules.TEST_BEATS; i++) out.add(i * SongMatchRules.TEST_BEAT_MS + delay + (shake == 0 ? 0 : r.nextInt(2 * shake + 1) - shake));
        return out;
    }

    private static void delays() {
        for (int d : new int[]{-60, 0, 35, 180, 320, 550}) {
            var x = SongMatchRules.delay(taps(d, 0, 1));
            check("a delay of " + d + " is found", x.good() && x.ms() == d);
            var y = SongMatchRules.delay(taps(d, 30, d));
            check("and with an unsteady hand", y.good() && Math.abs(y.ms() - d) <= 30);
        }
        check("too few taps", !SongMatchRules.delay(taps(100, 0, 1).subList(0, 6)).good());
        check("no taps", !SongMatchRules.delay(List.of()).good());
        check("tapping at random is asked for again", !SongMatchRules.delay(taps(250, 330, 3)).good());
        List<Integer> one = new ArrayList<>(taps(180, 0, 1));
        one.set(7, one.get(7) + 300);
        check("one bad tap changes nothing", SongMatchRules.delay(one).ms() == 180);
        // The point of it: the same hands through a slow stream score the same once the delay is off.
        int phone = 240, hands = 30, measured = SongMatchRules.delay(taps(phone, 0, 1)).ms();
        check("a phone player scores as at a computer", play(Tune.WILD, 9, hands + phone - measured).equals(play(Tune.WILD, 9, hands)));
        check("and would lose without it", play(Tune.WILD, 9, hands + phone).total() == 0);
    }
}

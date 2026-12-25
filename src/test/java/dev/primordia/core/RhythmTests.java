package dev.primordia.core;

import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Judgement;
import dev.primordia.core.tribe.RhythmRules.Pattern;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;

/** Dependency-free checks for the music route's rhythm game (core.tribe.RhythmRules). Run with {@code ./gradlew rhythmTests}. */
public final class RhythmTests {
    private static int passed, failed;

    public static void main(String[] args) {
        patterns();
        picking();
        timingAndJudging();
        passing();
        System.out.println("Rhythm tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void patterns() {
        check("30 patterns", RhythmRules.ALL.size() == 30);
        check("names are unique", new HashSet<>(RhythmRules.ALL.stream().map(Pattern::name).toList()).size() == 30);
        for (int k = 1; k <= 3; k++) {
            List<Pattern> g = RhythmRules.group(k);
            check("10 patterns for " + k + " instruments", g.size() == 10);
            check("one long pattern for " + k, g.stream().filter(Pattern::longOne).count() == 1);
            for (Pattern x : g) {
                check(x.name() + " is a bar or two", x.steps() == 8 || x.steps() == 16);
                check(x.name() + " opens on a note, like the ritual's downbeat", x.at(0) != null);
                check(x.name() + " uses only its group's instruments", MusicRules.wanted(k == 1 ? 1 : k == 2 ? 8 : 11).containsAll(x.uses()));
                check(x.name() + " uses every one of them", x.uses().size() == k);
                check(x.name() + " has as many flute degrees as it needs", x.flute().length >= (x.uses().contains(Instrument.FLUTE) ? 1 : 0));
            }
        }
        check("the ritual is the ritual's beat", RhythmRules.byName("Ritual").notes().equals("D.D.DDD."));
        check("lessons go drum, flute, horn", RhythmRules.LESSONS.get(0).uses().equals(EnumSet.of(Instrument.DRUM))
                && RhythmRules.LESSONS.get(1).uses().contains(Instrument.FLUTE) && RhythmRules.LESSONS.get(2).uses().contains(Instrument.HORN));
        check("a band with a horn stand carries the horn's notes", RhythmRules.byName("Thunder").carried(EnumSet.of(Instrument.HORN)) == 2);
        check("flute pitch is the ritual's scale", Math.abs(RhythmRules.flutePitch(3) - (float) Math.pow(2, 1 / 12.0)) < 1e-4);
    }

    static void picking() {
        check("performances grow 4, 6, 8", RhythmRules.callsFor(0) == 4 && RhythmRules.callsFor(1) == 6 && RhythmRules.callsFor(2) == 8 && RhythmRules.callsFor(5) == 8);
        for (int k = 1; k <= 3; k++)
            for (long seed = 1; seed < 40; seed++)
                for (int passedSoFar = 0; passedSoFar < 3; passedSoFar++) {
                    long day = seed * 3 + passedSoFar;
                    List<Pattern> a = RhythmRules.pick(k, seed, passedSoFar, day);
                    check("calls count (" + k + "," + seed + "," + passedSoFar + ")", a.size() == RhythmRules.callsFor(passedSoFar));
                    check("a retry that day is the same song", a.equals(RhythmRules.pick(k, seed, passedSoFar, day)));
                    check("all from the group", RhythmRules.group(k).containsAll(a));
                    boolean finale = passedSoFar >= 2;
                    check("only the finale ends long", a.get(a.size() - 1).longOne() == finale);
                    check("no long pattern before the end", a.subList(0, a.size() - 1).stream().noneMatch(Pattern::longOne));
                    if (!finale) check("no repeats in a short performance", new HashSet<>(a).size() == a.size());
                    // Yesterday's patterns come last: a 4-call performance never repeats yesterday's 4.
                    if (passedSoFar == 0) {
                        List<Pattern> y = RhythmRules.pick(k, seed, 0, day - 1);
                        check("yesterday's 4 don't come back", a.stream().noneMatch(y::contains));
                    }
                }
        check("different days, different songs", !RhythmRules.pick(3, 9, 0, 10).equals(RhythmRules.pick(3, 9, 0, 11)));
        List<Pattern> drumOnly = RhythmRules.practice(EnumSet.of(Instrument.DRUM), 4);
        check("practice is 4 songs", drumOnly.size() == RhythmRules.PRACTICE_CALLS);
        check("practice uses only instruments you have", drumOnly.stream().allMatch(x -> x.uses().equals(EnumSet.of(Instrument.DRUM))));
        check("practice with nothing falls back to the drum", RhythmRules.practice(EnumSet.noneOf(Instrument.class), 4).size() == 4);
    }

    static void timingAndJudging() {
        Pattern r = RhythmRules.byName("Ritual"), longOne = RhythmRules.byName("Grand dance");
        check("a bar of count-in", RhythmRules.chiefStart(RhythmRules.STEP_TICKS) == 40);
        check("the answer follows the chief's bar", RhythmRules.answerStart(r, 5) == 80 && RhythmRules.callLength(r, 5) == 120);
        check("a long call is twice as long", RhythmRules.callLength(longOne, 5) == 40 + 160);
        check("a call is 6 s, so 4 calls with gaps are about 30 s", (4 * (RhythmRules.callLength(r, 5) + RhythmRules.GAP_TICKS)) / 20 == 30);
        check("slow lessons are slower", RhythmRules.callLength(r, RhythmRules.SLOW_STEP_TICKS) > RhythmRules.callLength(r, RhythmRules.STEP_TICKS));
        check("on the beat is perfect", RhythmRules.judge(0.4) == Judgement.PERFECT && RhythmRules.judge(-1.0) == Judgement.PERFECT);
        check("a little off is good", RhythmRules.judge(2.0) == Judgement.GOOD && RhythmRules.judge(-2.5) == Judgement.GOOD);
        check("too far is a miss", RhythmRules.judge(2.6) == Judgement.MISS);
        check("windows never overlap the next step", RhythmRules.GOOD_TICKS * 2 <= RhythmRules.STEP_TICKS);
    }

    static void passing() {
        check("3 of 4 passes", RhythmRules.passes(3, 0, 4));
        check("2 of 4 fails", !RhythmRules.passes(2, 0, 4));
        check("5 of 5 passes, 3 of 5 fails", RhythmRules.passes(5, 0, 5) && !RhythmRules.passes(3, 0, 5));
        check("one stray press is forgiven", RhythmRules.passes(3, 1, 4));
        check("mashing fails", !RhythmRules.passes(4, 6, 4));
        check("needed rounds up", RhythmRules.needed(5) == 4 && RhythmRules.needed(4) == 3 && RhythmRules.needed(6) == 5);
        check("hits beyond the notes don't count", !RhythmRules.passes(9, 4, 4));
        check("slips: 1, 2 with a band, 3 rehearsed with a band", RhythmRules.slipsAllowed(0, false) == 1
                && RhythmRules.slipsAllowed(2, false) == 2 && RhythmRules.slipsAllowed(2, true) == 3);
        check("one retry a day", RhythmRules.triesLeftToday(0) && RhythmRules.triesLeftToday(1) && !RhythmRules.triesLeftToday(2));
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}

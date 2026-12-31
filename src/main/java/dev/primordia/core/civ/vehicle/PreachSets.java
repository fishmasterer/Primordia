package dev.primordia.core.civ.vehicle;

import dev.primordia.core.civ.Anthem;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Level;
import dev.primordia.core.tribe.RhythmRules.Pattern;

import java.util.ArrayList;
import java.util.List;

/**
 * Playing for a city's crowd: a <b>set</b> is four calls of the rhythm game ({@link RhythmRules}) made of the city's own
 * anthem, played from a vehicle that preaches there. The calls played back well are its stars, and stars win citizens at
 * once ({@link PreachRules} says how many a vehicle is good for). A city that already leans to the town sends a performer of
 * its own, and then a failed call loses some again. The crowd's temper, 0 to 100 a day, says how near it is to driving the
 * town's preachers off.
 */
public final class PreachSets {
    private PreachSets() {}

    /** Calls in a set, and the notes a bar of the tune may have before drums go under its beats. */
    public static final int CALLS = 4, LEAST_NOTES = 3, MOST_NOTES = 6;
    /** The standing's progress, under {@link PreachRules#ROUTE}: sets played and the crowd's temper (in hundredths), each with the online day it is of, plus one. */
    public static final String SETS = "sets", SETS_DAY = "setsDay", TEMPER = "temper", TEMPER_DAY = "temperDay";
    /** The temper at which a crowd drives the preachers off, in hundredths. */
    public static final int FULL = 100 * 100;

    private static FleetTuning.Sets tuning() {
        return FleetTuning.now().sets();
    }

    // ---- what a set is worth ------------------------------------------------------------------------------------

    /** Two calls of the four played back are one star, three are two and all of them three. */
    public static int stars(int passed) {
        return Math.max(0, Math.min(CALLS, passed) - 1);
    }

    /** What a set is worth after so many before it at that city that day. */
    public static double share(int before) {
        return Math.max(tuning().least(), 1 - tuning().less() * Math.max(0, before));
    }

    /**
     * Citizens a set wins.
     *
     * @param strength what the vehicles there are good for in a minute ({@link PreachRules#strength})
     * @param before   sets played there earlier that day
     */
    public static double burst(int stars, double strength, double ease, int before) {
        double one = FleetTuning.now().strength();
        return one <= 0 ? 0 : stars * tuning().citizens() * strength / one * ease * share(before);
    }

    /** Whether the city sends its performer out to answer. */
    public static boolean duel(int bar) {
        return bar >= tuning().duelFrom();
    }

    /** Hundredths of a citizen the town has left after a failed call of a duel. */
    public static int lost(int swayed) {
        return PreachRules.after(swayed, -tuning().duelLoss(), swayed);
    }

    // ---- temper -------------------------------------------------------------------------------------------------

    /** The temper, in hundredths, after a call. */
    public static int afterCall(int temper, boolean angry, boolean passed) {
        FleetTuning.Sets t = tuning();
        return clamp(temper + 100 * (passed ? -(angry ? t.angryPass() : t.pass()) : angry ? t.angryFail() : t.fail()));
    }

    /** The temper, in hundredths, after so many seconds of preaching with nobody playing. Only an angry crowd minds. */
    public static int unattended(int temper, boolean angry, int seconds) {
        return angry ? clamp(temper + 100 * tuning().angryMinute() * seconds / 60) : temper;
    }

    private static int clamp(double temper) {
        return (int) Math.round(Math.max(0, Math.min(FULL, temper)));
    }

    /** The mark, 0 to 100, that a temper going from one to the other has just come up to; 0 for none. */
    public static int passed(int before, int after) {
        for (int mark : new int[]{tuning().warns(), tuning().shows()}) if (before < 100 * mark && after >= 100 * mark) return mark;
        return 0;
    }

    /** How many of so many listeners show their anger. */
    public static int grumbling(int temper, int listeners) {
        return temper < 100 * tuning().shows() ? 0 : Math.min(listeners, (int) Math.ceil((double) listeners * temper / FULL));
    }

    /** How many of so many listeners lean to the town. */
    public static int leaning(int bar, int listeners) {
        return Math.min(listeners, (int) Math.round(bar * listeners / 100.0));
    }

    // ---- kept in the standing -----------------------------------------------------------------------------------

    /** The sets a town has played at a city on this online day. */
    public static int played(CityStanding s, long online) {
        return today(s, SETS, SETS_DAY, online);
    }

    public static CityStanding withPlayed(CityStanding s, long online, int n) {
        return with(s, SETS, SETS_DAY, online, n);
    }

    /** The temper of a city's crowd to a town on this online day, in hundredths. */
    public static int temper(CityStanding s, long online) {
        return today(s, TEMPER, TEMPER_DAY, online);
    }

    public static CityStanding withTemper(CityStanding s, long online, int temper) {
        return with(s, TEMPER, TEMPER_DAY, online, temper);
    }

    private static int today(CityStanding s, String key, String day, long online) {
        return s.progress(PreachRules.ROUTE, day) == (int) online + 1 ? s.progress(PreachRules.ROUTE, key) : 0; // 0 is never
    }

    private static CityStanding with(CityStanding s, String key, String day, long online, int n) {
        return s.withProgress(PreachRules.ROUTE, day, (int) online + 1).withProgress(PreachRules.ROUTE, key, n);
    }

    // ---- the music ----------------------------------------------------------------------------------------------

    /** Ticks a step of a call takes: the tune's own tempo, no quicker than the dusk ritual, or a hard or fierce call's speed. */
    public static int step(Anthem a, Pattern call) {
        return call.level() == Level.EASY ? Math.max(RhythmRules.STEP_TICKS, a.tempo().ticks) : call.level().step;
    }

    /**
     * The calls of a set: the two halves of the city's anthem at its own tempo, then the whole tune twice at a hard song's
     * speed, one half in front and then the other, with drums under its beats and where it rests. In a duel every call is
     * the whole tune: twice hard, then twice fierce with the drums.
     */
    public static List<Pattern> calls(Anthem a, boolean duel) {
        List<Pattern> out = new ArrayList<>();
        for (int i = 0; i < CALLS; i++) {
            boolean drums = i >= CALLS / 2;
            Pattern one = bar(a, i % 2, drums);
            if (!duel && !drums) out.add(one);
            else out.add(join(one, bar(a, 1 - i % 2, drums), duel && drums ? Level.FIERCE : Level.HARD, drums));
        }
        return out;
    }

    /** Steps in the order a bar is filled up with drums; its other end is what is left out first when it has too many notes. */
    private static final int[] BEATS = {0, 4, 2, 6, 1, 5, 3, 7};

    /** One half of an anthem as a bar: the tune's low notes are the drum's, the middle ones the horn's and the high ones the flute's. */
    static Pattern bar(Anthem a, int half, boolean drums) {
        List<Integer> pitches = a.steps().stream().filter(n -> n != Anthem.REST).distinct().sorted().toList();
        int[] degree = new int[RhythmRules.BAR_STEPS];
        char[] notes = new char[RhythmRules.BAR_STEPS];
        int count = 0;
        for (int i = 0; i < notes.length; i++) {
            int n = a.steps().get(half * RhythmRules.BAR_STEPS + i);
            notes[i] = '.';
            if (n == Anthem.REST) continue;
            // By its place among the tune's own pitches; a tune of one note goes round the three.
            double up = pitches.size() == 1 ? count % 3 / 2.0 : (double) pitches.indexOf(n) / (pitches.size() - 1);
            notes[i] = "DHF".charAt((int) Math.round(2 * up));
            degree[i] = (int) Math.round(5 * up);
            count++;
        }
        if (count == 0) { // the tune rests all through it
            List<Pattern> own = RhythmRules.group(3).stream().filter(p -> p.level() == Level.EASY && !p.longOne()).toList();
            return own.get(Math.floorMod(a.steps().hashCode() + half, own.size()));
        }
        int want = Math.max(LEAST_NOTES, Math.min(MOST_NOTES, count + (drums ? 2 : 0)));
        for (int i = 0; i < BEATS.length && count < want; i++) if (notes[BEATS[i]] == '.') {
            notes[BEATS[i]] = 'D';
            count++;
        }
        for (boolean any : new boolean[]{false, true}) // drums are left out before the rest of the tune
            for (int i = BEATS.length - 1; i >= 0 && count > want; i--) if (any ? notes[BEATS[i]] != '.' : notes[BEATS[i]] == 'D') {
                notes[BEATS[i]] = '.';
                count--;
            }
        List<Integer> flute = new ArrayList<>();
        for (int i = 0; i < notes.length; i++) if (notes[i] == 'F') flute.add(degree[i]);
        return new Pattern("", new String(notes), flute.stream().mapToInt(Integer::intValue).toArray(), 3, Level.EASY);
    }

    /** Two bars as one call; with {@code beats}, the drum also strikes under the tune on the first and middle step of each. */
    private static Pattern join(Pattern a, Pattern b, Level level, boolean beats) {
        List<Integer> flute = new ArrayList<>();
        for (Pattern p : List.of(a, b)) for (int i = 0, n = 0; i < p.steps(); i++) if (p.has(i, Instrument.FLUTE)) flute.add(p.fluteDegree(n++));
        char[] notes = (a.notes() + b.notes()).toCharArray();
        if (beats) for (int i = 0; i < notes.length; i += RhythmRules.BAR_STEPS / 2) notes[i] = switch (notes[i]) {
            case 'F' -> 'f';
            case 'H' -> 'h';
            default -> notes[i];
        };
        return new Pattern("", new String(notes), flute.stream().mapToInt(Integer::intValue).toArray(), 3, level);
    }
}

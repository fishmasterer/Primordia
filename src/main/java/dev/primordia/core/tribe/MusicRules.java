package dev.primordia.core.tribe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Befriending a rival tribe by music (Tribe playtest, Dec 2026: "two ways, befriend or defeat; you collect the
 * instruments and play the ones they ask for"). The chief starts a performance at the rival's Totem; the rival
 * chief calls for an instrument, the player plays it, and so on for {@link #CALLS} calls. A performance with at most
 * {@link #MISSES_ALLOWED} misses passes, and {@link RivalRules#TRIALS_TO_WIN} passed performances befriend the rival
 * once it is friendly. A wary or hostile one must be fed that day before it listens ({@link RivalRules#listens}).
 * Bigger tribes want to hear more kinds of instrument, so the three instruments are worth collecting.
 *
 * <p>All numbers are invented and checked at the next play-test.
 */
public final class MusicRules {
    private MusicRules() {}

    /** The tribe's instruments, in the order a chief comes to need them. */
    public enum Instrument {
        DRUM("Hide Drum"), FLUTE("Reed Flute"), HORN("Tusk Horn");

        public final String title;

        Instrument(String title) { this.title = title; }
    }

    /** Calls in one performance, and how many may be missed (a wrong instrument or no answer in time). */
    public static final int CALLS = 4, MISSES_ALLOWED = 1;
    /** Ticks to answer a call (6 s), the pause before the next one, and the pause before the first. */
    public static final int CALL_TICKS = 120, GAP_TICKS = 30, START_TICKS = 50;
    /** The chief must stay this close to the rival's Totem while performing. */
    public static final double RANGE = 16;

    /**
     * The band: kin of the chief's tribe standing within {@link #RANGE} of the rival's Totem play along (Spore's tribal
     * stage: you bring members to a rival and they play with you). Any band forgives one more miss, and a full band of
     * {@link #BAND_FULL} makes a good performance count for two. Lead them there with the Rally order.
     */
    public static final int BAND_FULL = 3;

    /** Misses a performance may have with this many kin playing along. */
    public static int missesAllowed(int band) {
        return MISSES_ALLOWED + (band > 0 ? 1 : 0);
    }

    /** How many performances a good one counts for with this many kin playing along. */
    public static int worth(int band) {
        return band >= BAND_FULL ? 2 : 1;
    }

    /** The instrument a new chief starts with, by its own diet: plant-eaters the flute, meat-eaters the horn, others the drum. */
    public static Instrument first(dev.primordia.core.progress.Diet diet) {
        return switch (diet) {
            case HERBIVORE -> Instrument.FLUTE;
            case CARNIVORE -> Instrument.HORN;
            default -> Instrument.DRUM;
        };
    }

    /** How many kinds of instrument a rival of this starting size wants to hear: 1 for a small tribe, 3 for a big one. */
    public static int kinds(int size) {
        return size <= 7 ? 1 : size <= 10 ? 2 : 3;
    }

    /** The instruments a rival of this size calls for: the drum first, then the flute, then the horn. */
    public static List<Instrument> wanted(int size) {
        return List.of(Instrument.values()).subList(0, kinds(size));
    }

    /** The wanted instruments that are not among {@code owned}. */
    public static List<Instrument> missing(List<Instrument> wanted, List<Instrument> owned) {
        List<Instrument> out = new ArrayList<>(wanted);
        out.removeAll(owned);
        return out;
    }

    /**
     * The calls of one performance: every wanted instrument at least once (in a shuffled order), the rest picked at
     * random. Fixed by the rival's seed and how many performances it has heard, so a retry is the same tune.
     */
    public static List<Instrument> calls(List<Instrument> wanted, long seed, int performance) {
        return calls(wanted, seed, performance, java.util.Optional.empty());
    }

    /**
     * As {@link #calls(List, long, int)}, but a rival with a favourite instrument (brief T2, {@link RivalPersonality#favourite})
     * fills each open call with it half the time, so a tribe with that instrument's stand answers more of them.
     */
    public static List<Instrument> calls(List<Instrument> wanted, long seed, int performance, java.util.Optional<Instrument> favourite) {
        if (wanted.isEmpty()) return List.of();
        Random rng = new Random(seed * 31 + performance);
        List<Instrument> order = new ArrayList<>(wanted);
        Collections.shuffle(order, rng);
        boolean fav = favourite.isPresent() && wanted.contains(favourite.get());
        List<Instrument> out = new ArrayList<>(CALLS);
        for (int i = 0; i < CALLS; i++) {
            if (i < order.size()) out.add(order.get(i));
            else if (fav && rng.nextBoolean()) out.add(favourite.get());
            else out.add(wanted.get(rng.nextInt(wanted.size())));
        }
        return out;
    }

    /**
     * Instrument stands (brief T2, Spore's tribal instruments): when the rival calls for an instrument the tribe has a
     * stand for and kin are playing along, the band answers the call itself if the chief hasn't after this many ticks
     * (half the time to answer). So a tribe with one stand can answer about a third of a big rival's calls without
     * the chief, and one with all three, all of them.
     */
    public static final int BAND_ANSWER_TICKS = CALL_TICKS / 2;

    /** Whether the band answers a call for {@code call}: it has kin there and a stand for that instrument. */
    public static boolean bandAnswers(int band, java.util.Set<Instrument> stands, Instrument call) {
        return band > 0 && stands.contains(call);
    }

    /** The share of these calls a band with these stands could answer on its own: 0 to 1. */
    public static double bandShare(List<Instrument> calls, java.util.Set<Instrument> stands) {
        if (calls.isEmpty()) return 0;
        int n = 0;
        for (Instrument i : calls) if (stands.contains(i)) n++;
        return (double) n / calls.size();
    }

    /** The instruments a chief can bring: those carried, and those the tribe has a stand for. */
    public static List<Instrument> brought(List<Instrument> carried, java.util.Set<Instrument> stands) {
        List<Instrument> out = new ArrayList<>(carried);
        for (Instrument i : Instrument.values()) if (stands.contains(i) && !out.contains(i)) out.add(i);
        return out;
    }

    public enum Result { GOING, PASSED, FAILED }

    /** A performance under way: calls answered so far (right or not) and the misses among them. */
    public record Performance(int answered, int misses) {
        public static final Performance START = new Performance(0, 0);

        /** The call was answered with the right instrument. */
        public Performance right() { return new Performance(answered + 1, misses); }

        /** The call was answered with the wrong instrument, or not in time. */
        public Performance miss() { return new Performance(answered + 1, misses + 1); }

        public Result result() {
            return result(0);
        }

        /** The result with {@code band} kin playing along ({@link MusicRules#missesAllowed}). */
        public Result result(int band) {
            if (misses > missesAllowed(band)) return Result.FAILED;
            return answered >= CALLS ? Result.PASSED : Result.GOING;
        }
    }

    /** "the Hide Drum and the Reed Flute". */
    public static String words(List<Instrument> list) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) b.append(i == list.size() - 1 ? " and " : ", ");
            b.append("the ").append(list.get(i).title);
        }
        return b.toString();
    }
}

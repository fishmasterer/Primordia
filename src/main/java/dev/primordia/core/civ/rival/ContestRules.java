package dev.primordia.core.civ.rival;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The peaceful contest of won cities (rival multiplayer design, step 6). A town courts a city another town holds
 * with trade and festivals. Each of its bars there stops at {@link #CHALLENGE_CAP} while the city is held. Once the fullest passes
 * the holder's loyalty the holder is told, and told again each day; if it stays ahead for {@link #OVERTAKE_DAYS} of
 * the holder's online days, the city passes to it. Home cities are safe: within {@link #HOME_SAFE} blocks of the
 * holder's Hall, the holder's first {@link #FIRST_WINS_SAFE} wins, and Charter cities never change hands this way.
 * Pure rules.
 */
public final class ContestRules {
    private ContestRules() {}

    /** A challenger's bars stop here while another town holds the city. */
    public static final int CHALLENGE_CAP = 75;
    /** The holder's online days a challenger must stay ahead. */
    public static final int OVERTAKE_DAYS = 3;
    /** Cities this close to the holder's Hall (blocks) are safe. */
    public static final int HOME_SAFE = 256;
    /** A town's first wins that are safe. */
    public static final int FIRST_WINS_SAFE = 2;

    /** Whether a held city can't be contested. */
    public static boolean safe(double distanceToHolderHall, boolean chartered, boolean firstWin) {
        return chartered || firstWin || distanceToHolderHall <= HOME_SAFE;
    }

    /** The most a non-holder's bars can reach. */
    public static int cap(boolean heldByAnother) {
        return heldByAnother ? CHALLENGE_CAP : 100;
    }

    /** The town ahead of the holder: the other town that stands best there, strictly above the holder's loyalty (lowest id on a tie). */
    public static Optional<UUID> challenger(Map<UUID, Integer> loyalty, UUID holder) {
        int mine = loyalty.getOrDefault(holder, 0);
        int top = loyalty.entrySet().stream().filter(e -> !e.getKey().equals(holder)).mapToInt(Map.Entry::getValue).max().orElse(-1);
        if (top <= mine) return Optional.empty();
        return loyalty.entrySet().stream().filter(e -> !e.getKey().equals(holder) && e.getValue() == top)
                .map(Map.Entry::getKey).min(UUID::compareTo);
    }

    /** A challenger ahead since the holder's online day {@code since}. */
    public record Lead(UUID challenger, long since) {}

    /** What a day of the contest does. */
    public enum Outcome { NONE, CLEARED, NEW, STILL, PASSES }

    /** The day's step: who leads now, from when, and what happens. */
    public record Step(Optional<Lead> lead, Outcome outcome, long daysLeft) {}

    /**
     * One of the holder's online days: a new challenger starts the count, the same one keeps it, and after
     * {@link #OVERTAKE_DAYS} the city passes. A challenger that falls back (or changes) restarts it.
     */
    public static Step day(Optional<Lead> was, Optional<UUID> ahead, long holderOnline) {
        if (ahead.isEmpty()) return new Step(Optional.empty(), was.isPresent() ? Outcome.CLEARED : Outcome.NONE, 0);
        if (was.isEmpty() || !was.get().challenger().equals(ahead.get()))
            return new Step(Optional.of(new Lead(ahead.get(), holderOnline)), Outcome.NEW, OVERTAKE_DAYS);
        long held = holderOnline - was.get().since();
        if (held >= OVERTAKE_DAYS) return new Step(Optional.empty(), Outcome.PASSES, 0);
        return new Step(was, Outcome.STILL, OVERTAKE_DAYS - held);
    }
}

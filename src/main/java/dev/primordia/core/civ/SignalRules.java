package dev.primordia.core.civ;

import java.util.List;
import java.util.Optional;

/**
 * Signal Posts (research 13.2): one in each of your cities. Two posts link once a Road or Rail route joins their
 * cities; ringing one takes you to a linked post after a 5-second channel that a hit or a step away breaks. Only you
 * and what you carry go through: never the stockpile. Posts never link to cities you don't hold.
 */
public final class SignalRules {
    private SignalRules() {}

    /** Ticks of the channel, and how far you may drift during it. */
    public static final int CHANNEL = 5 * 20;
    public static final double DRIFT = 1.5;
    /** The lowest route grade that links two posts (TradeRoute.Grade ordinal: Trail 0, Road 1, Rail 2). */
    public static final int LINK_GRADE = 1;

    /** Whether a won city's post links to its town's: the route between them is a Road or better. */
    public static boolean linked(int routeGrade) {
        return routeGrade >= LINK_GRADE;
    }

    /** The destination after {@code current} in the list, wrapping; the first if {@code current} isn't in it. */
    public static <T> Optional<T> next(List<T> linked, T current) {
        if (linked.isEmpty()) return Optional.empty();
        int i = linked.indexOf(current);
        return Optional.of(linked.get((i + 1) % linked.size()));
    }

    /** A channel breaks if its caller was hurt or moved too far. */
    public static boolean broken(boolean hurt, double moved) {
        return hurt || moved > DRIFT;
    }
}

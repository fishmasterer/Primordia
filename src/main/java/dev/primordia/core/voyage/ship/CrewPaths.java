package dev.primordia.core.voyage.ship;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** The ways through a ship's rooms for the creatures that crew it: over the decks, the stairs and the ladders, round what stands in them. */
public final class CrewPaths {
    private CrewPaths() {}

    /** Whether a body two blocks high can stand here: room for it, and a deck, a step or a ladder under it. {@code clear}: nothing of a player's is in the way. */
    public static boolean stands(Rooms.Shell shell, Rooms.Spot s, Predicate<Rooms.Spot> clear) {
        Rooms.Piece in = shell.pieces().get(s), over = shell.pieces().get(up(s, 1)), under = shell.pieces().get(up(s, -1));
        if (in != Rooms.Piece.FREE && in != Rooms.Piece.LADDER || over != Rooms.Piece.FREE && over != Rooms.Piece.LADDER || under == null) return false;
        if (in == Rooms.Piece.FREE && under != Rooms.Piece.STEP && under != Rooms.Piece.LADDER && !deck(under)) return false;
        return clear.test(s) && clear.test(up(s, 1));
    }

    private static boolean deck(Rooms.Piece p) {
        return p == Rooms.Piece.DECK || p == Rooms.Piece.DECK_COCKPIT || p == Rooms.Piece.DECK_CABIN || p == Rooms.Piece.DECK_HOLD || p == Rooms.Piece.DECK_ENGINE;
    }

    private static Rooms.Spot up(Rooms.Spot s, int by) {
        return new Rooms.Spot(s.x(), s.y() + by, s.z());
    }

    /** Every place that can be walked to from here, each with the one before it on the shortest way; the first has itself. */
    public static Map<Rooms.Spot, Rooms.Spot> from(Rooms.Shell shell, Rooms.Spot start, Predicate<Rooms.Spot> clear) {
        Map<Rooms.Spot, Rooms.Spot> came = new HashMap<>();
        ArrayDeque<Rooms.Spot> open = new ArrayDeque<>();
        came.put(start, start);
        open.add(start);
        while (!open.isEmpty()) {
            Rooms.Spot at = open.poll();
            for (Side s : Side.values()) {
                if (s.y != 0) {
                    // Up and down only on a ladder, and off its top.
                    Rooms.Spot to = up(at, s.y);
                    if (shell.pieces().get(s.y > 0 ? at : to) == Rooms.Piece.LADDER) go(shell, at, to, came, open, clear);
                    continue;
                }
                Rooms.Spot to = new Rooms.Spot(at.x() + s.x, at.y(), at.z() + s.z);
                go(shell, at, to, came, open, clear);
                // A stair's step is walked onto and off, one block higher or lower.
                if (shell.pieces().get(to) == Rooms.Piece.STEP) go(shell, at, up(to, 1), came, open, clear);
                if (shell.pieces().get(up(at, -1)) == Rooms.Piece.STEP) go(shell, at, up(to, -1), came, open, clear);
            }
        }
        return came;
    }

    private static void go(Rooms.Shell shell, Rooms.Spot from, Rooms.Spot to, Map<Rooms.Spot, Rooms.Spot> came, ArrayDeque<Rooms.Spot> open, Predicate<Rooms.Spot> clear) {
        if (came.containsKey(to) || !stands(shell, to, clear)) return;
        came.put(to, from);
        open.add(to);
    }

    /** The way to one of the places {@link #from} found, without the start. */
    public static List<Rooms.Spot> way(Map<Rooms.Spot, Rooms.Spot> came, Rooms.Spot to) {
        List<Rooms.Spot> out = new ArrayList<>();
        for (Rooms.Spot s = to; came.containsKey(s) && !came.get(s).equals(s); s = came.get(s)) out.add(s);
        Collections.reverse(out);
        return out;
    }

    /** Whether a place to stand is plain floor, and not on a ladder or a stair. */
    public static boolean floor(Rooms.Shell shell, Rooms.Spot s) {
        Rooms.Piece under = shell.pieces().get(up(s, -1));
        return shell.pieces().get(s) == Rooms.Piece.FREE && under != Rooms.Piece.LADDER && under != Rooms.Piece.STEP;
    }

    /** The nearest place of these to one of the pieces that no other creature stands at, on the same deck if there is one. Never on a ladder or in the bay door's way. */
    public static Optional<Rooms.Spot> beside(Rooms.Shell shell, Collection<Rooms.Spot> places, Rooms.Spot piece, Collection<Rooms.Spot> taken) {
        Rooms.Entry door = shell.entry();
        return places.stream()
                .filter(s -> !taken.contains(s) && floor(shell, s))
                .filter(s -> door == null || Math.abs(s.x() + 0.5 - door.x()) + Math.abs(s.z() + 0.5 - door.z()) > 1.6 || Math.abs(s.y() - door.y()) > 1)
                .min(Comparator.<Rooms.Spot>comparingInt(s -> Math.abs(s.x() - piece.x()) + Math.abs(s.z() - piece.z()) + 6 * Math.max(0, Math.abs(s.y() - piece.y()) - 1))
                        .thenComparingInt(Rooms.Spot::x).thenComparingInt(Rooms.Spot::y).thenComparingInt(Rooms.Spot::z));
    }

    /** The first of a job's pieces that the ship has, the lowest and northernmost of its kind. */
    public static Optional<Rooms.Spot> station(Rooms.Shell shell, CrewWork.Job job) {
        for (Rooms.Piece p : job.stations) {
            Optional<Rooms.Spot> at = first(shell, p);
            if (at.isPresent()) return at;
        }
        return Optional.empty();
    }

    /** The first piece of a kind, always the same one. */
    public static Optional<Rooms.Spot> first(Rooms.Shell shell, Rooms.Piece piece) {
        return shell.all(piece).stream().min(ORDER);
    }

    public static final Comparator<Rooms.Spot> ORDER = Comparator.comparingInt(Rooms.Spot::y).thenComparingInt(Rooms.Spot::z).thenComparingInt(Rooms.Spot::x);
}

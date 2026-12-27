package dev.primordia.core.moment;

import java.util.List;

/**
 * Which stretches of a moment are shown, one after another. A moment is written once, on its own clock ("film" seconds),
 * and a shorter version of it is only another cut.
 */
public record Cut(List<Piece> pieces) {
    /** From one film second to another. */
    public record Piece(double from, double to) {
        public Piece {
            if (!(to > from)) throw new IllegalArgumentException("a piece must run forwards: " + from + " to " + to);
        }

        double length() { return to - from; }
    }

    public Cut {
        if (pieces.isEmpty()) throw new IllegalArgumentException("a cut needs a piece");
        pieces = List.copyOf(pieces);
    }

    /** Pairs of film seconds: from, to, from, to. */
    public static Cut of(double... at) {
        List<Piece> out = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < at.length; i += 2) out.add(new Piece(at[i], at[i + 1]));
        return new Cut(out);
    }

    /** How long this cut plays, in seconds. */
    public double length() { return pieces.stream().mapToDouble(Piece::length).sum(); }

    /** The film second shown after playing for {@code seconds}. */
    public double film(double seconds) {
        double left = Math.max(0, seconds);
        for (Piece p : pieces) {
            if (left < p.length()) return p.from() + left;
            left -= p.length();
        }
        return pieces.getLast().to();
    }

    /** After how many seconds of playing the film has reached second {@code film}; for one that was cut out, when it jumps past it. */
    public double clock(double film) {
        double played = 0;
        for (Piece p : pieces) {
            if (film < p.to()) return played + Math.max(0, film - p.from());
            played += p.length();
        }
        return played;
    }
}

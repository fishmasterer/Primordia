package dev.primordia.core.contest;

import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Quality;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * One championship, all of it settled when it is announced: the prize, who has come and who would beat whom. Only the bouts of the player,
 * who has the first place in the draw, are fought.
 *
 * @param rivals everyone but the player, in the order of the draw
 * @param seed   decides the bouts the player isn't in
 */
public record Contest(Design prize, Quality quality, List<Fighter> rivals, long seed) {
    /** The player's place in the draw. */
    public static final int YOU = 0;

    public Contest { rivals = List.copyOf(rivals); }

    /** Whether it is a whole draw: 8 fighters, or 16. */
    public boolean whole() { return rivals.size() >= 3 && Integer.bitCount(rivals.size() + 1) == 1; }

    public int rounds() { return Integer.numberOfTrailingZeros(rivals.size() + 1); }

    /** The rival at a place of the draw, from 1. */
    public Fighter at(int place) { return rivals.get(place - 1); }

    /** The places still in when {@code round} begins, from 0, if the player has won so far. Neighbours meet. */
    public List<Integer> left(int round) {
        List<Integer> in = new ArrayList<>();
        for (int i = 0; i <= rivals.size(); i++) in.add(i);
        for (int r = 0; r < round; r++) in = next(in, r, true);
        return in;
    }

    /** Who the player meets in {@code round}. */
    public Fighter opponent(int round) { return at(left(round).get(1)); }

    /** Who wins it all when the player is beaten in {@code round}. */
    public Fighter winnerWithout(int round) {
        List<Integer> in = left(round);
        for (int r = round; in.size() > 1; r++) in = next(in, r, r != round);
        return at(in.getFirst());
    }

    private List<Integer> next(List<Integer> in, int round, boolean youWin) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i += 2) {
            int a = in.get(i), b = in.get(i + 1);
            out.add(a == YOU ? youWin ? a : b : beats(a, b, round) ? a : b);
        }
        return out;
    }

    private boolean beats(int a, int b, int round) {
        double x = ContestRules.might(at(a).grade()), y = ContestRules.might(at(b).grade());
        return new SplittableRandom(seed * 31 + round * 1009L + a * 37L + b).nextDouble() < x * x / (x * x + y * y);
    }
}

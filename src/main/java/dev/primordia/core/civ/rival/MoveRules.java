package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivDifficulty;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * When rival nations move against a player's side, how many at once, by which way, and how long ahead it shows. A nation's lean is Spore's
 * ({@link RivalAims#leaning}); that it reads the doors of its target as the player reads a rival city's, and the rhythm, are ours. Pure.
 */
public final class MoveRules {
    private MoveRules() {}

    /** Dawns between moves, and the fewest there ever are. */
    public static final int GAP = 3, LEAST_GAP = 2;
    /** Days a move is announced ahead without a Watchtower. */
    public static final int WARNING = 1;
    /** How much an open door counts for, and one half open. A shut one counts for nothing. */
    private static final double OPEN = 2, HALF = 1;
    /** Points of 100 from which a nation that leads is nearly there. */
    public static final int LAST_PUSH = 75;
    /** How many of its next moves on a city a nation that was beaten there leaves out. */
    public static final int SKIPS = 2;

    /** How many moves land on the same dawn, by the cities the player's side has. */
    public static int atOnce(int yours) {
        return yours < 4 ? 1 : 2;
    }

    public static int gap(CivDifficulty d) {
        return Math.max(LEAST_GAP, GAP + switch (d) {
            case EASY -> 1;
            case NORMAL -> 0;
            case HARD -> -1;
        });
    }

    /** Days ahead that a town is warned. {@code earlier} is what its Watchtowers add. */
    public static int warned(int earlier) {
        return WARNING + Math.max(0, earlier);
    }

    /** Whether it is time to choose the move that lands on day {@code lands}: a dawn before the town is warned of it. */
    public static boolean choose(long today, long lands, int earlier) {
        return today >= lands - warned(earlier) - 1;
    }

    /** How open a door is to a nation. */
    public enum Door { OPEN, HALF, SHUT }

    /**
     * The Force door as a rival sees it. It raids from as many as there are Defenders and storms only from twice as many, and nobody who thinks well of a
     * town attacks it.
     */
    public static Door force(double sends, int defenders, int standing) {
        if (standing >= 0 || sends <= 0 || sends < defenders) return Door.SHUT;
        return sends >= 2.0 * defenders ? Door.OPEN : Door.HALF;
    }

    /**
     * Which way a nation goes: each way's share of its lean, times how open that door is.
     *
     * @param lean the share of each way, any sum
     * @param roll 0 to 1
     * @return empty if every door it would use is shut
     */
    public static Optional<Bar> way(Map<Bar, Double> lean, Map<Bar, Door> doors, double roll) {
        Map<Bar, Double> chance = new EnumMap<>(Bar.class);
        double sum = 0;
        for (Bar b : Bar.values()) {
            double c = Math.max(0, lean.getOrDefault(b, 0.0)) * switch (doors.getOrDefault(b, Door.SHUT)) {
                case OPEN -> OPEN;
                case HALF -> HALF;
                case SHUT -> 0;
            };
            if (c <= 0) continue;
            chance.put(b, c);
            sum += c;
        }
        double at = Math.max(0, Math.min(1, roll)) * sum;
        Bar last = null;
        for (var e : chance.entrySet()) {
            last = e.getKey();
            at -= e.getValue();
            if (at < 0) return Optional.of(last);
        }
        return Optional.ofNullable(last);
    }

    /**
     * How far a move that isn't over has come.
     *
     * @param set    whether its party has set out, or it has been carried out
     * @param leads  whether its nation leads that number at the target, and {@code points} how full that is, of 100
     */
    public static RivalMove.Stage stage(RivalMove m, long today, int earlier, boolean set, boolean leads, int points) {
        if (set && leads) return points >= LAST_PUSH && !m.firstTown() ? RivalMove.Stage.LAST_PUSH : RivalMove.Stage.LEADING;
        if (set) return RivalMove.Stage.ROAD;
        return today >= m.lands() - warned(earlier) ? RivalMove.Stage.CHOSEN : RivalMove.Stage.EYES;
    }
}

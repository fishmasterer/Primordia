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

    /** From this many cities on two nations press a player on one day, and at {@link #LATE} the last nations stand together and one may give itself up. */
    public static final int PAIR = 4, LATE = 6;
    /** The dawn at {@link #PAIR} cities on which that first happens, counted from 0, and for how many more it is tried when it can't be. */
    public static final int PAIR_AFTER = 2, PAIR_TRIES = 3;
    /** What a nation with one city left has to think of a town to ask for a treaty, and to give in to one it fears. */
    public static final int ASKS = 20, FEARS = -50;
    /** How many times its Defenders a town has to be able to send before it gives in, and how likely that is each dawn. */
    private static final int BEATEN = 3;
    private static final double GIVES = 0.25;

    /** What a ruler with one city left comes to a town with. */
    public enum Offer { TREATY, GIVES_IN }

    /**
     * @param cities how many cities its nation has
     * @param army   the strength the town can send
     * @param roll   0 to 1
     */
    public static Optional<Offer> offer(int yours, int cities, int standing, double army, int defenders, double roll) {
        if (yours < LATE || cities != 1) return Optional.empty();
        if (standing >= ASKS) return Optional.of(Offer.TREATY);
        return standing <= FEARS && army >= BEATEN * (double) defenders && roll < GIVES ? Optional.of(Offer.GIVES_IN) : Optional.empty();
    }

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

    /** The strength of a party it sends, or of one from the nation whose cities in reach have so many Defenders: at most half of those. */
    public static int sends(int yours, int defenders, CivDifficulty d) {
        int most = yours < 2 ? 8 : yours < 4 ? 20 : yours < 6 ? 36 : 50;
        double times = switch (d) {
            case EASY -> 0.75;
            case NORMAL -> 1;
            case HARD -> 1.25;
        };
        return (int) Math.min(Math.round(most * times), defenders / 2);
    }

    /** How many stage vehicles come to play. */
    public static int crews(int yours) {
        return yours < 2 ? 1 : yours < 4 ? 2 : yours < 6 ? 3 : 4;
    }

    /** How many deliveries it makes a day. None come to a town without other cities. */
    public static int deliveries(int yours) {
        return yours < 2 ? 0 : crews(yours);
    }

    /** The way a leaning goes. */
    public static Bar way(RivalAims.Leaning l) {
        return switch (l) {
            case HAWK -> Bar.FORCE;
            case PREACHER -> Bar.SWAY;
            case DOVE -> Bar.TRADE;
        };
    }

    /** The share of each way for a nation of so many cities: Spore's, but a city on its own goes by its trait. */
    public static Map<Bar, Double> lean(RivalAims.Leaning own, int cities) {
        if (cities < 2) return Map.of(way(own), 1.0);
        AimTuning t = AimTuning.now();
        double hawk = cities == 2 ? t.majorHawk() : t.largeHawk(), preacher = cities == 2 ? t.majorPreacher() : t.largePreacher();
        return Map.of(Bar.FORCE, hawk, Bar.SWAY, preacher, Bar.TRADE, Math.max(0, 1 - hawk - preacher));
    }

    /**
     * Which way a nation goes: each way's share of its lean, times how open that door is.
     *
     * @param lean the share of each way, any sum
     * @param roll 0 to 1
     * @return empty if every door it would use is shut
     */
    public static Optional<Bar> way(Map<Bar, Double> lean, Map<Bar, WayIn> doors, double roll) {
        Map<Bar, Double> chance = new EnumMap<>(Bar.class);
        double sum = 0;
        for (Bar b : Bar.values()) {
            double c = Math.max(0, lean.getOrDefault(b, 0.0)) * switch (doors.getOrDefault(b, WayIn.SHUT)) {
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

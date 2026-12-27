package dev.primordia.core.contest;

import dev.primordia.core.weapon.CarvingRules.Prize;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * A championship that a city holds in its colosseum (docs/championships.md): sixteen enter and half of them go on in each of four rounds. The
 * sides of a round are drawn by lot, so whoever fought beside you may stand against you next. What it is fought for and who else enters are
 * settled when it opens; how each round is drawn follows from its seed, and only the player's own match is fought.
 *
 * @param day    the day it opened
 * @param lords  how many of the fighters are lords
 * @param rivals the fifteen others; the player is {@link #YOU}, and rival {@code i} here is fighter {@code i + 1}
 */
public record Championship(UUID city, long day, Prize prize, int lords, List<Fighter> rivals, long seed) {
    public static final int YOU = 0, FIGHTERS = 16, ROUNDS = 4;

    /** Sides that meet, by the numbers of who is on them. The half of the sides that stands longest goes on. */
    public record Match(List<List<Integer>> sides) {
        public Match { sides = sides.stream().map(List::copyOf).toList(); }

        /** The side a fighter is on, or -1. */
        public int side(int fighter) {
            for (int i = 0; i < sides.size(); i++) if (sides.get(i).contains(fighter)) return i;
            return -1;
        }

        /** How many sides go on. */
        public int through() { return sides.size() / 2; }

        public int size() { return sides.stream().mapToInt(List::size).sum(); }
    }

    public Championship { rivals = List.copyOf(rivals); }

    public boolean whole() { return rivals.size() == FIGHTERS - 1; }

    public Fighter at(int fighter) { return rivals.get(fighter - 1); }

    /** Somebody else in some of the places: the player's heroes, who come in for the last of the soldiers. */
    public Championship with(List<Fighter> heroes) {
        List<Fighter> in = new ArrayList<>(rivals);
        for (int i = 0; i < heroes.size() && i < in.size() - lords; i++) in.set(in.size() - 1 - i, heroes.get(i));
        return new Championship(city, day, prize, lords, in, seed);
    }

    /** Everybody, as the first round finds them. */
    public static List<Integer> everybody() { return java.util.stream.IntStream.range(0, FIGHTERS).boxed().toList(); }

    private SplittableRandom lot(int round, int what) { return new SplittableRandom(seed * 31 + round * 1009L + what); }

    /** The matches of a round, from 0, between those who are still in. The last is always one against one. */
    public List<Match> round(int round, List<Integer> in) {
        SplittableRandom random = lot(round, 7);
        List<Integer> order = new ArrayList<>(in);
        java.util.Collections.shuffle(order, random);
        int[][] ways = switch (in.size()) { // {matches, sides, on each}
            case 16 -> new int[][] {{2, 2, 4}, {2, 4, 2}, {4, 2, 2}};
            case 8 -> new int[][] {{1, 2, 4}, {1, 4, 2}, {2, 2, 2}};
            case 4 -> new int[][] {{1, 2, 2}, {2, 2, 1}};
            default -> new int[][] {{1, 2, 1}};
        };
        int[] way = ways[random.nextInt(ways.length)];
        List<Match> out = new ArrayList<>();
        int next = 0;
        for (int m = 0; m < way[0]; m++) {
            List<List<Integer>> sides = new ArrayList<>();
            for (int s = 0; s < way[1]; s++) {
                sides.add(order.subList(next, next + way[2]));
                next += way[2];
            }
            out.add(new Match(sides));
        }
        return out;
    }

    /** Who goes on from a match that nobody watches: the stronger side does more often. The player counts for nothing in one. */
    public List<Integer> settle(int round, Match m) {
        SplittableRandom random = lot(round, m.sides().getFirst().getFirst() * 37 + 11);
        List<List<Integer>> left = new ArrayList<>(m.sides()), on = new ArrayList<>();
        while (on.size() < m.through()) {
            double all = left.stream().mapToDouble(this::might).sum(), at = random.nextDouble() * all;
            int pick = 0;
            while (pick < left.size() - 1 && (at -= might(left.get(pick))) >= 0) pick++;
            on.add(left.remove(pick));
        }
        return on.stream().flatMap(List::stream).sorted().toList();
    }

    private double might(List<Integer> side) {
        double sum = 1e-6;
        for (int f : side) if (f != YOU) sum += ContestRules.might(at(f).grade());
        return sum * sum;
    }

    /** Who wins it in the end when the player has no more part in it and these are left before {@code round}. */
    public Fighter champion(int round, List<Integer> in) {
        List<Integer> left = in;
        for (int r = round; left.size() > 1; r++) {
            List<Integer> on = new ArrayList<>();
            for (Match m : round(r, left)) on.addAll(settle(r, m));
            left = on;
        }
        return at(left.getFirst() == YOU ? 1 : left.getFirst());
    }
}

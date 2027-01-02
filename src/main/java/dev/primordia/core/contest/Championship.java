package dev.primordia.core.contest;

import dev.primordia.core.people.Contest;
import dev.primordia.core.weapon.CarvingRules.Prize;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;

/**
 * A championship that a city holds in its colosseum (docs/championships.md): sixteen enter and half of them go on in each of four rounds. The
 * sides of a round are drawn by lot, so whoever fought beside you may stand against you next. What it is fought for and who else enters are
 * settled when it opens; how each round is drawn follows from its seed, and only the player's own match is fought.
 *
 * @param day    the day it opened
 * @param lords  how many of the fighters are lords
 * @param rivals the fifteen others; the player is {@link #YOU}, and rival {@code i} here is fighter {@code i + 1}
 * @param contest how it is held ({@link TrialRules#holds}). One from before there was more than one is a fight
 * @param held    the class it is held for: that of its host's people. Empty for one from before there were classes, until somebody works it out
 * @param guests  other players' creatures who come to it, settled when a player enters. They have no places among the rivals until {@link #received}
 */
public record Championship(UUID city, long day, Prize prize, int lords, List<Fighter> rivals, long seed, Contest contest, Optional<BodyClass> held, List<GuestRules.Guest> guests) {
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

    public Championship {
        rivals = List.copyOf(rivals);
        guests = List.copyOf(guests);
    }

    public Championship(UUID city, long day, Prize prize, int lords, List<Fighter> rivals, long seed, Contest contest, Optional<BodyClass> held) { this(city, day, prize, lords, rivals, seed, contest, held, List.of()); }

    public Championship(UUID city, long day, Prize prize, int lords, List<Fighter> rivals, long seed) { this(city, day, prize, lords, rivals, seed, Contest.FIGHT, Optional.empty()); }

    /** The same, held for a class. */
    public Championship in(BodyClass c) { return new Championship(city, day, prize, lords, rivals, seed, contest, Optional.of(c), guests); }

    /** The same, with these guests asked to it. */
    public Championship inviting(List<GuestRules.Guest> who) { return new Championship(city, day, prize, lords, rivals, seed, contest, held, who); }

    /** With its guests in their places, which soldiers would have had. */
    public Championship received() {
        List<Fighter> in = new ArrayList<>(rivals);
        for (int i = 0; i < guests.size() && i < GuestRules.MOST; i++) if (GuestRules.place(i) > lords) in.set(GuestRules.place(i) - 1, guests.get(i).fighter());
        return new Championship(city, day, prize, lords, in, seed, contest, held, guests);
    }

    /**
     * What those who enter bring to it, for the matches that nobody watches.
     *
     * @param in what a race is run in
     * @param of the body of each but the player
     * @param above how many classes above the championship's each counts as, which costs them as it does a player ({@link BodyClass})
     */
    public record Field(RaceRules.Medium in, IntFunction<Build> of, IntUnaryOperator above) {
        public static final Field PLAIN = new Field(RaceRules.Medium.GROUND, f -> Build.PLAIN);

        /** With nobody who pays for their class. */
        public Field(RaceRules.Medium in, IntFunction<Build> of) { this(in, of, f -> 0); }
    }

    public boolean whole() { return rivals.size() == FIGHTERS - 1; }

    public Fighter at(int fighter) { return rivals.get(fighter - 1); }

    /** Somebody else in some of the places: the player's heroes, who come in for the last of the soldiers. */
    public Championship with(List<Fighter> heroes) {
        List<Fighter> in = new ArrayList<>(rivals);
        for (int i = 0; i < heroes.size() && i < in.size() - lords; i++) in.set(in.size() - 1 - i, heroes.get(i));
        return new Championship(city, day, prize, lords, in, seed, contest, held, guests);
    }

    /** Everybody, as the first round finds them. */
    public static List<Integer> everybody() { return java.util.stream.IntStream.range(0, FIGHTERS).boxed().toList(); }

    private SplittableRandom lot(int round, int what) { return new SplittableRandom(seed * 31 + round * 1009L + what); }

    /** The matches of a round, from 0, between those who are still in. The last is always one against one, and in a race everybody runs for themselves. */
    public List<Match> round(int round, List<Integer> in) {
        SplittableRandom random = lot(round, 7);
        List<Integer> order = new ArrayList<>(in);
        java.util.Collections.shuffle(order, random);
        int[][] ways = TrialRules.race(contest) ? switch (in.size()) { // {matches, sides, on each}
            case 16 -> new int[][] {{4, 4, 1}, {8, 2, 1}};
            case 8 -> new int[][] {{2, 4, 1}, {4, 2, 1}};
            case 4 -> new int[][] {{1, 4, 1}, {2, 2, 1}};
            default -> new int[][] {{1, 2, 1}};
        } : switch (in.size()) {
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

    /** Who goes on from a match that nobody watches: the side that is better at this contest does more often, and in a race whoever is there first that day. The player counts for nothing in one. */
    public List<Integer> settle(int round, Match m, Field field) {
        if (TrialRules.race(contest)) return m.sides().stream().flatMap(List::stream).sorted(Comparator.comparingDouble(f -> takes(round, f, field))).limit(m.size() / 2).sorted().toList();
        SplittableRandom random = lot(round, m.sides().getFirst().getFirst() * 37 + 11);
        List<List<Integer>> left = new ArrayList<>(m.sides()), on = new ArrayList<>();
        while (on.size() < m.through()) {
            double all = left.stream().mapToDouble(s -> might(s, field)).sum(), at = random.nextDouble() * all;
            int pick = 0;
            while (pick < left.size() - 1 && (at -= might(left.get(pick), field)) >= 0) pick++;
            on.add(left.remove(pick));
        }
        return on.stream().flatMap(List::stream).sorted().toList();
    }

    /** With everybody in the same body, where only how good they are counts. */
    public List<Integer> settle(int round, Match m) { return settle(round, m, Field.PLAIN); }

    private double might(List<Integer> side, Field field) {
        double sum = 1e-6;
        for (int f : side) if (f != YOU) sum += TrialRules.might(contest, field.of.apply(f), at(f).grade()) * BodyClass.might(field.above.applyAsInt(f));
        return sum * sum;
    }

    /** How fast a racer is in a round: their pace times this. */
    public double spread(int round, int fighter) { return RaceRules.spread(seed * 31 + round * 1009L + fighter * 131L); }

    private double takes(int round, int f, Field field) { return f == YOU ? Double.MAX_VALUE : RaceRules.takes(field.of.apply(f), field.in, RaceCourse.ROUND, spread(round, f)) + RaceRules.ALL * BodyClass.gate(field.above.applyAsInt(f)); }

    /** Who is still in before {@code round} and each one after it, when the player has no more part in it. The last has only who won. */
    private List<List<Integer>> rest(int round, List<Integer> in, Field field) {
        List<List<Integer>> out = new ArrayList<>(List.of(in));
        for (int r = round; out.getLast().size() > 1; r++) {
            List<Integer> on = new ArrayList<>();
            for (Match m : round(r, out.getLast())) on.addAll(settle(r, m, field));
            out.add(on);
        }
        return out;
    }

    /** Who wins it in the end when the player has no more part in it and these are left before {@code round}. */
    public Fighter champion(int round, List<Integer> in, Field field) {
        int won = rest(round, in, field).getLast().getFirst();
        return at(won == YOU ? 1 : won);
    }

    /** The last round a fighter comes to then, from 1, one more than there are for who wins it, and 0 for one who was out before. */
    public int reached(int round, List<Integer> in, Field field, int fighter) {
        List<List<Integer>> rest = rest(round, in, field);
        int out = 0;
        for (int i = 0; i < rest.size(); i++) if (rest.get(i).contains(fighter)) out = round + i + 1;
        return out;
    }

    public Fighter champion(int round, List<Integer> in) { return champion(round, in, Field.PLAIN); }
}

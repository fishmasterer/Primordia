package dev.primordia.core.anim;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/**
 * Picks a gait for any arrangement of legs and gives each leg its phase offset in the step cycle.
 * Inspired by Spore's approach of deriving motion from leg count, leg length and symmetry, at a much
 * smaller scale.
 *
 * <p>Phase convention: each leg's cycle runs 0..1. From 0 to {@code duty} the foot is planted (stance);
 * from {@code duty} to 1 it swings forward.
 */
public final class GaitPlanner {
    public enum Gait { CRAWL, HOP, BIPED, TROT, WAVE }

    /** side: -1 = left, 0 = centre line, +1 = right. reach = hip-to-foot length in blocks. */
    public record Leg(int index, double seg, int side, double reach, double bend) {
        public Leg(int index, double seg, int side, double reach) { this(index, seg, side, reach, 0); }
    }

    public record LegPhase(Leg leg, double offset) {}

    public record GaitPlan(Gait gait, double duty, List<LegPhase> legs, double stepLength) {
        /**
         * Step-cycle frequency (cycles/second) at a body speed in blocks/second. Chosen so planted feet don't
         * slide: in stance a foot travels stepLength backwards in duty/frequency seconds, matching the body.
         */
        public double frequency(double blocksPerSecond) {
            if (stepLength <= 0) return 0;
            return Math.min(4.0, Math.max(0, blocksPerSecond * duty / stepLength));
        }
    }

    /** How long a step is, of the legs' mean reach. */
    static final double STEP = 0.8;

    private GaitPlanner() {}

    public static List<Leg> extractLegs(Genome genome, PartLookup parts) {
        List<Leg> legs = new ArrayList<>();
        for (PartPlacement p : genome.parts()) {
            PartDefinition def = parts.get(p.partId()).orElse(null);
            if (def == null || !def.slot().is(PartSlot.LEG)) continue;
            double reach = def.reach() * p.reachScale();
            double bend = p.shape().bend();
            legs.add(new Leg(legs.size(), p.seg(), sideOf(p.angleDeg()), reach, bend));
            if (p.mirror()) legs.add(new Leg(legs.size(), p.seg(), sideOf(360 - p.angleDeg()), reach, bend));
        }
        return legs;
    }

    static int sideOf(double angleDeg) {
        double a = ((angleDeg % 360) + 360) % 360;
        if (a < 1e-6 || Math.abs(a - 180) < 1e-6) return 0;
        return a < 180 ? 1 : -1;
    }

    public static GaitPlan plan(List<Leg> legs) { return plan(legs, false); }

    /** @param ripple whether many legs step one rank after another from back to front, as those of the apexes do, whose legs were sculpted for it */
    public static GaitPlan plan(List<Leg> legs, boolean ripple) {
        if (legs.isEmpty()) return new GaitPlan(Gait.CRAWL, 1.0, List.of(), 0);

        double meanReach = legs.stream().mapToDouble(Leg::reach).average().orElse(0);
        double stepLength = STEP * meanReach;

        if (legs.size() == 1) {
            return new GaitPlan(Gait.HOP, 0.5, List.of(new LegPhase(legs.get(0), 0)), stepLength);
        }
        if (legs.size() == 2) {
            List<Leg> sorted = sortedBySide(legs);
            return new GaitPlan(Gait.BIPED, 0.6,
                    List.of(new LegPhase(sorted.get(0), 0.0), new LegPhase(sorted.get(1), 0.5)), stepLength);
        }

        List<List<Leg>> ranks = ranksBackToFront(legs);
        if (legs.size() == 4 && ranks.size() == 2 && isPair(ranks.get(0)) && isPair(ranks.get(1))) {
            // Trot: diagonal pairs move together (front-left with back-right).
            List<LegPhase> out = new ArrayList<>();
            List<Leg> back = sortedBySide(ranks.get(0)), front = sortedBySide(ranks.get(1));
            out.add(new LegPhase(front.get(0), 0.0)); // front-left
            out.add(new LegPhase(back.get(1), 0.0));  // back-right
            out.add(new LegPhase(front.get(1), 0.5)); // front-right
            out.add(new LegPhase(back.get(0), 0.5));  // back-left
            return new GaitPlan(Gait.TROT, 0.5, out, stepLength);
        }

        if (ripple) {
            List<LegPhase> out = new ArrayList<>();
            int n = ranks.size();
            for (int i = 0; i < n; i++) for (Leg leg : ranks.get(i)) out.add(new LegPhase(leg, leg.side() > 0 ? ((double) i / n + 0.5) % 1.0 : (double) i / n));
            return new GaitPlan(Gait.WAVE, 0.75, out, stepLength);
        }

        // Many legs: every other one on a side swings together, as an insect's do, and those between them half a cycle later, as do those across.
        // So a foot keeps its distance from the next but one, and has only its neighbours to pass (FootLanes).
        List<LegPhase> out = new ArrayList<>();
        int[] nth = new int[3];
        for (List<Leg> rank : ranks) for (Leg leg : rank) out.add(new LegPhase(leg, ((leg.side() > 0 ? 1 : 0) + nth[leg.side() + 1]++) % 2 * 0.5));
        return new GaitPlan(Gait.WAVE, 0.75, out, stepLength);
    }

    /** Groups legs at (nearly) the same spine position into ranks, ordered tail to head. */
    static List<List<Leg>> ranksBackToFront(List<Leg> legs) {
        TreeMap<Long, List<Leg>> bySeg = new TreeMap<>();
        for (Leg leg : legs.stream().sorted(Comparator.comparingDouble(Leg::seg)).toList()) bySeg.computeIfAbsent(Math.round(leg.seg() * 20), k -> new ArrayList<>()).add(leg);
        return new ArrayList<>(bySeg.values());
    }

    private static boolean isPair(List<Leg> rank) {
        return rank.size() == 2 && rank.get(0).side() != rank.get(1).side();
    }

    private static List<Leg> sortedBySide(List<Leg> legs) {
        List<Leg> s = new ArrayList<>(legs);
        s.sort(Comparator.comparingInt(Leg::side).thenComparingInt(Leg::index));
        return s;
    }
}

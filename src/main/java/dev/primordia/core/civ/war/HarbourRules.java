package dev.primordia.core.civ.war;

import java.util.Optional;

/**
 * A walled city with open water outside one of its gates has its harbour there: a chain across the water that a ram
 * boat works in place of the gate, two ballistae on the docks, and patrol skiffs. Nothing is dug or built for it; the
 * land decides. Distances out are from the wall ring, distances along from the gate's middle.
 */
public final class HarbourRules {
    private HarbourRules() {}

    /** Open water must begin this near the wall, and run on this far, this much of it wet. */
    public static final int REACH = 20, DEEP = 8;
    public static final double OPEN = 0.9;
    /** Half the width of water it takes, and of the chain across it. */
    public static final int LANE = 4, CHAIN_HALF = 6;
    /** The chain lies this far off the quay. */
    public static final int CHAIN_OUT = 4;
    /** Ballistae on the docks, and how far along from the gate each stands. */
    public static final int BALLISTAE = 2, ASIDE = 4;
    /** Patrol skiffs, each with one of the garrison at the oars, and what one does to a boat it runs into. */
    public static final int SKIFFS = 2;
    public static final double STRIKE = 3;
    /** Boats this far along the shore from the gate, or this far off the quay, are in the harbour. */
    public static final int WATERS = 24;
    /** A barge puts its party ashore from this near the quay. */
    public static final int LANDS = 5;

    /** Whether the ground at a place outside a gate is under water. */
    public interface Water {
        boolean at(SiegeRules.Gate gate, int out, int along);
    }

    /** A harbour: its gate, the last dry row before the water, and the first row of water. */
    public record Harbour(SiegeRules.Gate gate, int docks, int quay) {
        /** A point's distance out from a ring, given its offset from the city's centre. */
        public double out(double dx, double dz, int ring) {
            return dx * gate.dx + dz * gate.dz - ring;
        }

        /** And along from the gate's middle, either way. */
        public double along(double dx, double dz) {
            return Math.abs(gate.dx == 0 ? dx : dz);
        }

        /** Whether a point is in the harbour's waters. */
        public boolean waters(double dx, double dz, int ring) {
            double out = out(dx, dz, ring);
            return out >= quay && out <= quay + WATERS && along(dx, dz) <= WATERS;
        }

        /** Whether a box (offsets from the centre) lies against the chain. */
        public boolean atChain(double minX, double minZ, double maxX, double maxZ, int ring, double reach) {
            double mid = quay + CHAIN_OUT + 0.5 + ring, half = 0.5 + reach;
            boolean x = gate.dx == 0;
            double sign = x ? gate.dz : gate.dx, a = (x ? minZ : minX) * sign, b = (x ? maxZ : maxX) * sign;
            double lo = x ? minX : minZ, hi = x ? maxX : maxZ;
            return Math.min(a, b) <= mid + half && Math.max(a, b) >= mid - half && lo <= CHAIN_HALF + reach && hi >= -CHAIN_HALF - reach;
        }

        /** Whether a barge here is at the docks. */
        public boolean lands(double dx, double dz, int ring) {
            double out = out(dx, dz, ring);
            return out >= docks && out <= quay + LANDS && along(dx, dz) <= CHAIN_HALF + 2;
        }
    }

    /** The harbour of a city, by the water round it: at the gate with water nearest, if any has enough. */
    public static Optional<Harbour> find(Water w) {
        Harbour best = null;
        for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
            for (int out = 3; out <= REACH && (best == null || out < best.quay()); out++) {
                if (!open(w, g, out)) continue;
                int docks = docks(w, g, out);
                if (docks > 0) best = new Harbour(g, docks, out);
                break;
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean open(Water w, SiegeRules.Gate g, int from) {
        int wet = 0, all = 0;
        for (int out = from; out < from + DEEP; out++) for (int a = -LANE; a <= LANE; a++) {
            all++;
            if (w.at(g, out, a)) wet++;
            else if (out == from + CHAIN_OUT && a == 0) return false; // the chain needs water under it
        }
        return wet >= OPEN * all;
    }

    /** The outermost row before the water that is dry right across, or 0. */
    private static int docks(Water w, SiegeRules.Gate g, int quay) {
        for (int out = quay - 1; out >= 2; out--) {
            boolean dry = true;
            for (int a = -LANE - 1; a <= LANE + 1 && dry; a++) dry = !w.at(g, out, a);
            if (dry) return out;
        }
        return 0;
    }
}

package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.HeldKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Unity Spire (unity-spire-design.md): one banner hook for each city on the town's Atlas. A banner is the town's
 * own when it holds the city (or the city that absorbed it), allied when a town allied with it does. Allied banners
 * count only up to the number of the town's own, so at least half are its own (research section 6, decision 5).
 * The leader raises the last banner once the count is full, and that ends the Civilization stage for good.
 */
public final class SpireRules {
    private SpireRules() {}

    /** DNA for raising the last banner: the end of a stage (founding a tribe pays 300). */
    public static final int RAISED_DNA = 500;

    /** Whose banner hangs on a hook. */
    /** TAKEN: another town, not an ally, holds the city (step 6). It hangs no banner and is excused from the need. */
    public enum Hook { OWN, ALLIED, OUT, TAKEN }

    /** The mark a banner carries: how its city joined (win-routes section 6). */
    public enum Mark { COIN, LANTERN, BLADE, PLAIN }

    public static Mark mark(HeldKind kind) {
        return switch (kind) {
            case PARTNER -> Mark.COIN;
            case KINDRED -> Mark.LANTERN;
            case OCCUPIED -> Mark.BLADE;
            case JOINED, CHARTERED -> Mark.PLAIN;
        };
    }

    /** The mark of a city that surrendered: the route its town had used most, if it had used any ({@code CityDealings.mostUsed}). */
    public static Mark mark(HeldKind kind, java.util.Optional<dev.primordia.core.civ.rival.Bar> surrenderedTo) {
        return kind == HeldKind.JOINED && surrenderedTo.isPresent() ? mark(surrenderedTo.get().wins) : mark(kind);
    }

    /**
     * The count on a Spire: the Atlas size, the town's own banners, the allied ones (before the half floor), and the
     * cities other towns hold. Those are excused from the need, no more of them than the town's own banners, so
     * losing a contested city slows a town and never locks it out.
     */
    public record Count(int atlas, int own, int allied, int taken) {
        public Count(int atlas, int own, int allied) {
            this(atlas, own, allied, 0);
        }

        /** Allied banners that count: no more than the town's own. */
        public int alliedCounted() {
            return Math.min(allied, own);
        }

        /** Cities held by other towns that are excused: no more than the town's own banners. */
        public int excused() {
            return Math.min(taken, own);
        }

        /** Banners the Spire needs. */
        public int need() {
            return atlas - excused();
        }

        public int banners() {
            return own + alliedCounted();
        }

        public int out() {
            return atlas - own - allied - taken;
        }

        public boolean full() {
            return atlas > 0 && banners() >= need();
        }

        /** "Spire: 5 of 7 banners (4 yours, 1 allied)". */
        public String line() {
            if (atlas == 0) return "Spire: no cities on your Atlas yet";
            StringBuilder s = new StringBuilder("Spire: " + banners() + " of " + need() + " banners");
            if (allied == 0) s.append(own == banners() && own > 0 ? " (all yours)" : "");
            else {
                s.append(" (").append(own).append(" yours, ").append(alliedCounted()).append(" allied");
                if (allied > alliedCounted()) s.append("; ").append(allied - alliedCounted()).append(" more allied wait on your own, half must be yours");
                s.append(")");
            }
            if (excused() > 0) s.append(", ").append(excused()).append(excused() == 1 ? " city" : " cities").append(" held by other towns excused");
            return s.toString();
        }
    }

    public static Count count(List<Hook> hooks) {
        int own = 0, allied = 0, taken = 0;
        for (Hook h : hooks) {
            if (h == Hook.OWN) own++;
            else if (h == Hook.ALLIED) allied++;
            else if (h == Hook.TAKEN) taken++;
        }
        return new Count(hooks.size(), own, allied, taken);
    }

    /** Why the leader can't raise the last banner, checked in this order. */
    public enum Refusal { NOT_LEADER, NOT_BUILT, RAISED, NOT_FULL }

    public static Optional<Refusal> raise(boolean leader, boolean built, boolean raised, Count c) {
        if (!leader) return Optional.of(Refusal.NOT_LEADER);
        if (!built) return Optional.of(Refusal.NOT_BUILT);
        if (raised) return Optional.of(Refusal.RAISED);
        if (!c.full()) return Optional.of(Refusal.NOT_FULL);
        return Optional.empty();
    }

    // ---- the hooks ----------------------------------------------------------------------------------------------

    /** Tiers of hooks above the Spire Stone, bottom first, and hooks on each face of a tier. */
    public static final int[] TIERS = {6, 9, 12};
    public static final int PER_FACE = 2;

    /**
     * A hook: where a wall banner hangs, as an offset from the Spire Stone, and the face it looks out of
     * ({@code 'n'}, {@code 'e'}, {@code 's'} or {@code 'w'}). The shaft is 3 wide, so each face has a hook either side of
     * its middle, one block out from the shaft.
     */
    public record HookPos(int dx, int dy, int dz, char facing) {}

    /** Every hook in fill order: bottom tier first, then north, east, south, west, left to right. 24 in all. */
    public static List<HookPos> hooks() {
        List<HookPos> out = new ArrayList<>();
        for (int y : TIERS) {
            out.add(new HookPos(-1, y, -2, 'n'));
            out.add(new HookPos(1, y, -2, 'n'));
            out.add(new HookPos(2, y, -1, 'e'));
            out.add(new HookPos(2, y, 1, 'e'));
            out.add(new HookPos(1, y, 2, 's'));
            out.add(new HookPos(-1, y, 2, 's'));
            out.add(new HookPos(-2, y, 1, 'w'));
            out.add(new HookPos(-2, y, -1, 'w'));
        }
        return out;
    }
}

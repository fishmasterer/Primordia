package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownBuilding;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Where a rival city's blocks go (rival cities foundation design, "Built in the world lazily"): the same
 * {@link CityPlan} street grid as a player's town, its buildings on plots nearest the plaza first, and a wall by size:
 * none for a village, a palisade for a town, stone for a city, with a gate where each avenue meets it.
 * Pure: the mod side asks this where to put things.
 */
public final class RivalCityLayout {
    private RivalCityLayout() {}

    /** The wall a city of each size has. */
    public enum Wall {
        NONE(0), PALISADE(3), STONE(4);

        /** Blocks high above the ground. */
        public final int height;

        Wall(int height) {
            this.height = height;
        }

        public static Wall of(CitySize size) {
            return switch (size) {
                case VILLAGE -> NONE;
                case TOWN -> PALISADE;
                case CITY -> STONE;
            };
        }
    }

    /** Half-width of the street grid of a size: the last street's outer edge. */
    public static int gridEdge(CitySize size) {
        return CityPlan.FIRST_STREET + size.rings * CityPlan.STEP;
    }

    /** Half-width of the wall ring, one block of verge outside the grid. */
    public static int wallRing(CitySize size) {
        return gridEdge(size) + 2;
    }

    /** Half-width of the ground a city of this size covers: the wall plus a block, or the grid plus a block. */
    public static int footprint(CitySize size) {
        return Wall.of(size) == Wall.NONE ? gridEdge(size) + 1 : wallRing(size) + 1;
    }

    /** The most ground a city can ever cover: what it claims from the start, so it can grow without meeting claims. */
    public static int maxFootprint() {
        return footprint(CitySize.CITY);
    }

    /** What sits at a wall-ring offset: wall, gate, or nothing (not on the ring, or no wall at this size). */
    public enum WallPart { WALL, GATE }

    public static Optional<WallPart> wallAt(int dx, int dz, CitySize size) {
        if (Wall.of(size) == Wall.NONE) return Optional.empty();
        int r = wallRing(size);
        int ax = Math.abs(dx), az = Math.abs(dz);
        if (Math.max(ax, az) != r) return Optional.empty();
        return Optional.of(Math.min(ax, az) <= CityPlan.AVENUE ? WallPart.GATE : WallPart.WALL);
    }

    /** Every wall-ring offset of a size, gates included, in a fixed order. */
    public static List<int[]> wallCells(CitySize size) {
        List<int[]> out = new ArrayList<>();
        if (Wall.of(size) == Wall.NONE) return out;
        int r = wallRing(size);
        for (int i = -r; i <= r; i++) {
            out.add(new int[]{i, -r});
            out.add(new int[]{i, r});
            if (i != -r && i != r) {
                out.add(new int[]{-r, i});
                out.add(new int[]{r, i});
            }
        }
        return out;
    }

    /**
     * The plots in the order a city fills them: inner ring first, then round the quarters, so its first buildings
     * ring the plaza on every side. The same at every size, so a building keeps its plot as the city grows.
     */
    public static final List<CityPlan.Plot> PLOT_ORDER = order();

    private static List<CityPlan.Plot> order() {
        List<CityPlan.Plot> all = new ArrayList<>(CityPlan.plots(CitySize.CITY.rings));
        all.sort(Comparator.comparingInt(CityPlan.Plot::ring).thenComparingInt(p -> p.ex() + p.ez())
                .thenComparingInt(p -> p.quarter().ordinal()).thenComparingInt(CityPlan.Plot::ex));
        return List.copyOf(all);
    }

    /** The plot of a city's {@code index}-th building, if the grid has room. */
    public static Optional<CityPlan.Plot> plotFor(int index) {
        return index >= 0 && index < PLOT_ORDER.size() ? Optional.of(PLOT_ORDER.get(index)) : Optional.empty();
    }

    /** The plot of a city's first building of a kind (where its market keeper stands, say). */
    public static Optional<CityPlan.Plot> plotOf(List<TownBuilding> buildings, TownBuilding kind) {
        int i = buildings.indexOf(kind);
        return i < 0 ? Optional.empty() : plotFor(i);
    }

    /** Buildings placed in one pass at most, and the ticks between passes (design: 2 every 5 seconds). */
    public static final int PER_PASS = 2, PASS_TICKS = 100;

    // ---- the site ---------------------------------------------------------------------------------------------

    /** Whether ground can hold a city. */
    public enum Site { GOOD, WET, STEEP, CLAIMED, BUILT }

    /** The plaza may rise or fall this much at most (design); the rest of the footprint twice that. */
    public static final int PLAZA_RANGE = 6, FOOTPRINT_RANGE = 12;
    /** More than one sample in this many wet and the site is wet. */
    public static final int WET_SHARE = 8;

    /** One sampled column: its offset from the centre, its ground height, and whether water tops it. */
    public record Sample(int dx, int dz, int y, boolean wet) {}

    /** Offsets to sample over a footprint: every 4 blocks, edges included. */
    public static List<int[]> sampleOffsets(int half) {
        List<int[]> out = new ArrayList<>();
        for (int x = -half; x <= half; x += 4) for (int z = -half; z <= half; z += 4) out.add(new int[]{x, z});
        for (int i = -half; i <= half; i += 4) {
            out.add(new int[]{half, i});
            out.add(new int[]{i, half});
        }
        out.add(new int[]{half, half});
        int p = CityPlan.PLAZA;
        for (int[] o : new int[][]{{0, 0}, {p, p}, {-p, p}, {p, -p}, {-p, -p}}) out.add(o);
        return out;
    }

    /**
     * Judges the sampled ground: wet if any plaza column is water or more than one in {@link #WET_SHARE} of the
     * footprint is; steep if the plaza's heights spread more than {@link #PLAZA_RANGE} or the footprint's more than
     * {@link #FOOTPRINT_RANGE}.
     */
    public static Site judge(List<Sample> samples) {
        int wet = 0, pMin = Integer.MAX_VALUE, pMax = Integer.MIN_VALUE, fMin = Integer.MAX_VALUE, fMax = Integer.MIN_VALUE;
        for (Sample s : samples) {
            boolean plaza = Math.abs(s.dx()) <= CityPlan.PLAZA && Math.abs(s.dz()) <= CityPlan.PLAZA;
            if (s.wet()) {
                if (plaza) return Site.WET;
                wet++;
            }
            if (plaza) { pMin = Math.min(pMin, s.y()); pMax = Math.max(pMax, s.y()); }
            fMin = Math.min(fMin, s.y());
            fMax = Math.max(fMax, s.y());
        }
        if (!samples.isEmpty() && wet * WET_SHARE > samples.size()) return Site.WET;
        if (pMax != Integer.MIN_VALUE && pMax - pMin > PLAZA_RANGE) return Site.STEEP;
        if (fMax - fMin > FOOTPRINT_RANGE) return Site.STEEP;
        return Site.GOOD;
    }

    /** The plaza's level: the middle of its sampled heights, so the city sits in its ground rather than on a peak. */
    public static int plazaY(List<Sample> samples) {
        List<Integer> ys = new ArrayList<>();
        for (Sample s : samples) if (Math.abs(s.dx()) <= CityPlan.PLAZA && Math.abs(s.dz()) <= CityPlan.PLAZA) ys.add(s.y());
        if (ys.isEmpty()) for (Sample s : samples) ys.add(s.y());
        ys.sort(Integer::compare);
        return ys.get(ys.size() / 2);
    }
}

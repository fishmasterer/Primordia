package dev.primordia.core.civ;

import java.util.Arrays;
import java.util.Optional;

/**
 * How much of a city's plan the ground round a Hall could take: the plots level and dry enough to build on, and whether
 * the citizens could raise the Hall itself. It covers a City's land: a Great City's outer wards are extra, and no reason to
 * turn down a site that suits a City.
 * Rough ground is a warning, never a refusal: a player may build a city anywhere they like.
 */
public record SiteSurvey(int usable, int plots, boolean hall) {
    /** A plot is level when this share of its columns is within {@link #STEP} of its middle height. */
    static final double LEVEL_SHARE = 0.8;
    static final int STEP = 1;
    /** The share of a plot that may be water. */
    static final double WET_SHARE = 0.1;
    /** The most a plot may stand over or under the Hall's ground: the streets climb a block at a time. */
    static final int REACH = 12;
    /**
     * With a smaller share of its plots usable than this, a site is rough. Ordinary rolling land has about half of them
     * (18 random spots of a real world), so only ground worse than that is worth stopping a player for.
     */
    public static final double GOOD_SHARE = 0.45;

    /** One column of ground: its height over the Hall's ground, and whether water or lava lies on it. */
    public record Column(int rise, boolean wet) {}

    /** Reads a column at an offset from the Hall; empty where it can't be told (not loaded, or something built there). */
    @FunctionalInterface
    public interface Ground {
        Optional<Column> at(int dx, int dz);
    }

    public static SiteSurvey of(Ground ground) {
        return of(ground, CitySize.CITY.rings);
    }

    static SiteSurvey of(Ground ground, int rings) {
        int usable = 0, plots = 0;
        for (CityPlan.Plot p : CityPlan.plots(rings)) {
            Optional<Boolean> fits = usable(ground, p);
            if (fits.isEmpty()) continue;
            plots++;
            if (fits.get()) usable++;
        }
        boolean hall = true;
        for (int x = CityGrid.HALL_X0; x <= CityGrid.HALL_X1; x++)
            for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++) {
                Optional<Column> c = ground.at(x, z);
                if (c.isPresent() && (c.get().rise() > TownDress.MAX_RISE || c.get().rise() < -TownDress.MAX_DIP)) hall = false;
            }
        return new SiteSurvey(usable, plots, hall);
    }

    /** Whether one plot could be built on; empty when less than half of it can be told. */
    static Optional<Boolean> usable(Ground ground, CityPlan.Plot p) {
        int all = CityPlan.PLOT * CityPlan.PLOT, n = 0, wet = 0;
        int[] rises = new int[all];
        for (int x = 0; x < CityPlan.PLOT; x++)
            for (int z = 0; z < CityPlan.PLOT; z++) {
                Optional<Column> c = ground.at(p.minX() + x, p.minZ() + z);
                if (c.isEmpty()) continue;
                rises[n++] = c.get().rise();
                if (c.get().wet()) wet++;
            }
        if (n * 2 < all) return Optional.empty();
        Arrays.sort(rises, 0, n);
        int middle = rises[n / 2], level = 0;
        for (int i = 0; i < n; i++) if (Math.abs(rises[i] - middle) <= STEP) level++;
        return Optional.of(level >= n * LEVEL_SHARE && wet <= n * WET_SHARE && Math.abs(middle) <= REACH);
    }

    /** Whether the player should be warned. A site nothing can be told of is not. */
    public boolean rough() {
        return !hall || fewPlots();
    }

    /** Whether too few plots are usable; a rough site without this is only too steep for the Hall. */
    public boolean fewPlots() {
        return usable < plots * GOOD_SHARE;
    }
}

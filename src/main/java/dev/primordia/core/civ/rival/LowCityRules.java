package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.dwell.DwellSites;
import dev.primordia.core.dwell.Dwelling;

import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import java.util.Random;

/**
 * The first cities of the sea floor and the caves (docs/low-cities.md): one of each a world, looked for round its first town.
 * They are free cities: anyone may trade with them, and nobody wins one.
 */
public final class LowCityRules {
    private LowCityRules() {}

    public static final List<Dwelling> HOMES = List.of(Dwelling.WATER, Dwelling.UNDERGROUND);
    /** The level they are founded at: whole cities, inside their walls. */
    public static final int LEVEL = 4;
    /** How far from the first town's Hall they are looked for, and how far when nothing takes them there. */
    public static final int FROM = 450, TO = 1800, FAR = 3600;

    /** Places tried in the near ring, and as many again further out. Open sea wide enough is rare, and quick to tell; rock is everywhere. */
    public static int tries(Dwelling home) { return home == Dwelling.WATER ? 600 : 60; }

    /** Places looked at in one go. Most of those for the sea are on land, which is quick to tell. */
    public static int looks(Dwelling home) { return home == Dwelling.WATER ? 40 : 4; }

    /** The {@code n}-th place to try, always the same for the same world: ever further out, all the way round. */
    public static int[] spot(long seed, Dwelling home, int n, int hallX, int hallZ) {
        int all = tries(home);
        Random rng = new Random(seed * 31 + home.ordinal() * 9_000_011L + n * 0x9E3779B97F4A7C15L);
        double share = (double) (n % all) / all, from = n < all ? FROM : TO, to = n < all ? TO : FAR;
        double d = from + (to - from) * share, angle = rng.nextDouble() * Math.PI * 2;
        return new int[] {hallX + (int) Math.round(Math.cos(angle) * d), hallZ + (int) Math.round(Math.sin(angle) * d)};
    }

    /** The plan a city of this home stands on, walled all the way round, and how it is turned. */
    public static CityGround ground(Dwelling home, long seed) {
        return CityGround.on(home == Dwelling.WATER ? CityShape.HARBOUR_FORT : CityShape.HILL, (int) Math.floorMod(seed >> 7, 4L)).seen(false);
    }

    /** Water from the streets of the sea's city to the surface at the least, so that all but the towers of its keep stay under it. Few seas are this deep all over, so its bed is dug out to it. */
    public static final int DEEP = 32;
    /** The seabed rises no nearer to the surface than this anywhere under it: past that is a bank or a shore, and digging one away would show. */
    public static final int COVER = 6;
    private static final int COLUMNS = 7;

    /** The height of its streets over a seabed: the bed itself, or lower where the water over it is shallow. */
    public static int floor(int bed, int seaLevel) {
        return Math.min(bed, seaLevel - DEEP);
    }

    /** The height its streets would have round {@code x, z} by the world's noise, or empty where that isn't all under water. */
    public static OptionalInt bed(CoastRules.Land land, CityGround ground, int x, int z) {
        CityShape.Rect b = ground.bounds(CitySize.CITY);
        int[] beds = new int[COLUMNS * COLUMNS];
        int n = 0;
        for (int i = 0; i < beds.length; i++) {
            int dx = b.x0() + (b.x1() - b.x0()) * (i % COLUMNS) / (COLUMNS - 1), dz = b.z0() + (b.z1() - b.z0()) * (i / COLUMNS) / (COLUMNS - 1);
            if (ground.beyond(dx, dz, CitySize.CITY) > 0) continue;
            beds[n] = land.ground(x + dx, z + dz);
            if (beds[n++] > land.seaLevel() - COVER) return OptionalInt.empty();
        }
        Arrays.sort(beds, 0, n);
        int bed = beds[n / 2];
        return land.seaLevel() - bed > DwellSites.DEEPEST ? OptionalInt.empty() : OptionalInt.of(floor(bed, land.seaLevel()));
    }
}

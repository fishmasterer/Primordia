package dev.primordia.core.galaxy;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.galaxy.PlanetCharacter.Place;
import dev.primordia.core.galaxy.PlanetCharacter.Tech;
import dev.primordia.core.terrain.Ground;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.SplittableRandom;

/**
 * Where a planet's people live (docs/generated-planets.md, "Character"): camps or cities on level dry ground, clear of
 * the landing pads, the sites and the lair, well inside the edge. Placed like {@link PlanetSites}, on numbers of its
 * own, after the sites, so the sites are the same with or without a people.
 */
public final class PeoplePlaces {
    private PeoplePlaces() {}

    /** In blocks: from any pad, from the middle at most, from a site's edge, from the lair. */
    static final int FROM_PAD = 150, FROM_MIDDLE = 700, FROM_SITE = 80, FROM_LAIR = 150;
    /** A tribe's camps: how many, how big, how far apart, and how far the first is from the first pad. */
    public static final int CAMPS_FEWEST = 2, CAMPS_MOST = 4, CAMP = 16, CAMP_NEAR = 180, CAMP_FAR = 400, FIRST_NEAR = 200, FIRST_FAR = 350;
    /** A nations world's cities and nations, and how far apart its cities are at least. */
    public static final int CITIES_FEWEST = 3, CITIES_MOST = 5, NATIONS_FEWEST = 2, NATIONS_MOST = 3, CITY_APART = 300;
    /** How uneven a camp's ground may be, in blocks. A city's is {@link RivalCityLayout#FOOTPRINT_RANGE}. */
    static final int CAMP_LEVEL = 4;
    private static final int TRIES = 600;

    /** A city's radius: the footprint of a small city. */
    public static int city() {
        return RivalCityLayout.footprint(CitySize.TOWN);
    }

    /**
     * Where a people of this tech lives on a planet; empty when there is no room for it. A {@link Tech#CITY} or
     * {@link Tech#NATIONS} world with no room for its cities has none, and the dealer falls back to camps.
     */
    public static List<Place> roll(PlanetRecipe planet, Tech tech, long seed) {
        Random r = new Random(new SplittableRandom(seed ^ 0x2B992DDFA23249D6L).nextLong());
        Ground ground = new Ground(planet.script());
        return switch (tech) {
            case TRIBE -> camps(planet, ground, r);
            case CITY -> cities(planet, ground, r, 1, 1);
            case NATIONS -> cities(planet, ground, r, CITIES_FEWEST + r.nextInt(CITIES_MOST - CITIES_FEWEST + 1), NATIONS_FEWEST + r.nextInt(NATIONS_MOST - NATIONS_FEWEST + 1));
            default -> List.of();
        };
    }

    /** Room for up to {@code want} cities of one people that came from elsewhere, an empire's: fewer where fewer fit. */
    public static List<Place> settlements(PlanetRecipe planet, long seed, int want) {
        return settlements(planet, seed, want, List.of());
    }

    /** As above, with the places of the {@code first} of them already chosen. */
    public static List<Place> settlements(PlanetRecipe planet, long seed, int want, List<Place> first) {
        Random r = new Random(new SplittableRandom(seed ^ 0x5E771EL).nextLong());
        Ground ground = new Ground(planet.script());
        List<Place> out = new ArrayList<>(first);
        while (out.size() < want) {
            List<Place> have = out, one = List.of();
            for (int i = 0; i < TRIES && one.isEmpty(); i++) {
                int x = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE, z = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE;
                if (clear(planet, have, x, z, city(), CITY_APART) && level(planet, ground, x, z, city(), RivalCityLayout.FOOTPRINT_RANGE)) one = List.of(new Place(x, z, r.nextInt(4), city(), 0));
            }
            if (one.isEmpty()) return out;
            out.add(one.get(0));
        }
        return out;
    }

    private static List<Place> camps(PlanetRecipe planet, Ground ground, Random r) {
        int want = CAMPS_FEWEST + r.nextInt(CAMPS_MOST - CAMPS_FEWEST + 1);
        var pad = planet.script().pads().get(0);
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < TRIES && out.size() < want; i++) {
            int x, z;
            if (out.isEmpty()) {
                double a = r.nextDouble() * 2 * Math.PI, d = FIRST_NEAR + r.nextDouble() * (FIRST_FAR - FIRST_NEAR);
                x = pad.x() + (int) Math.round(StrictMath.cos(a) * d);
                z = pad.z() + (int) Math.round(StrictMath.sin(a) * d);
            } else {
                // Out from one already there: they are one people, not strangers across the planet.
                Place from = out.get(r.nextInt(out.size()));
                double a = r.nextDouble() * 2 * Math.PI, d = CAMP_NEAR + r.nextDouble() * (CAMP_FAR - CAMP_NEAR);
                x = from.x() + (int) Math.round(StrictMath.cos(a) * d);
                z = from.z() + (int) Math.round(StrictMath.sin(a) * d);
            }
            if (!clear(planet, out, x, z, CAMP, CAMP_NEAR) || !level(planet, ground, x, z, CAMP, CAMP_LEVEL)) continue;
            out.add(new Place(x, z, r.nextInt(4), CAMP, 0));
        }
        return out; // one camp if only one fits: no room for any and the planet is wild
    }

    private static List<Place> cities(PlanetRecipe planet, Ground ground, Random r, int want, int nations) {
        int size = city();
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < TRIES && out.size() < want; i++) {
            int x = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE, z = r.nextInt(FROM_MIDDLE * 2 + 1) - FROM_MIDDLE;
            if (!clear(planet, out, x, z, size, CITY_APART) || !level(planet, ground, x, z, size, RivalCityLayout.FOOTPRINT_RANGE)) continue;
            out.add(new Place(x, z, r.nextInt(4), size, 0));
        }
        if (want == 1) return out;
        if (out.size() < CITIES_FEWEST) return List.of();
        // Nations hold the cities nearest one another, so a nation's land lies together: each takes the nearest free one.
        nations = Math.min(nations, out.size());
        List<Place> held = new ArrayList<>();
        int[] owner = new int[out.size()];
        java.util.Arrays.fill(owner, -1);
        for (int n = 0; n < nations; n++) owner[n * out.size() / nations] = n;
        boolean left = true;
        while (left) {
            left = false;
            for (int i = 0; i < out.size(); i++) {
                if (owner[i] >= 0) continue;
                left = true;
                int best = -1;
                double near = Double.MAX_VALUE;
                for (int j = 0; j < out.size(); j++) {
                    if (owner[j] < 0) continue;
                    double d = Math.hypot(out.get(i).x() - out.get(j).x(), out.get(i).z() - out.get(j).z());
                    if (d < near) { near = d; best = j; }
                }
                owner[i] = owner[best];
            }
        }
        for (int i = 0; i < out.size(); i++) held.add(new Place(out.get(i).x(), out.get(i).z(), out.get(i).turn(), size, owner[i]));
        return held;
    }

    /** Clear of the pads, the sites, the lair, the others of its people, and inside the edge. */
    static boolean clear(PlanetRecipe planet, List<Place> others, int x, int z, int size, int apart) {
        if (Math.hypot(x, z) > FROM_MIDDLE) return false;
        for (var pad : planet.script().pads()) if (Math.hypot(pad.x() - x, pad.z() - z) < FROM_PAD + size) return false;
        for (Site s : planet.sites()) if (Math.hypot(s.x() - x, s.z() - z) < FROM_SITE + size + s.kind().radius) return false;
        for (Place p : others) if (Math.hypot(p.x() - x, p.z() - z) < apart) return false;
        return !planet.life().apex() || Math.hypot(planet.life().lairX() - x, planet.life().lairZ() - z) >= FROM_LAIR + size;
    }

    /** Whether the ground across a place is dry and no more uneven than {@code level}. */
    static boolean level(PlanetRecipe planet, Ground ground, int x, int z, int size, int level) {
        boolean fluid = !planet.fluid().equals("minecraft:air");
        double low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        int step = Math.max(4, size / 3);
        for (int dx = -size; dx <= size; dx += step) for (int dz = -size; dz <= size; dz += step) {
            if (ground.field().fill(x + dx, z + dz) != null) return false; // a pool in a crater
            double y = ground.height(x + dx, z + dz);
            low = Math.min(low, y);
            high = Math.max(high, y);
            if (high - low > level || fluid && y <= planet.seaLevel() + 1) return false;
        }
        return true;
    }

    /** How much of a planet is level dry ground a people could live on, in samples: the most of a star's living planets gets them. */
    public static int room(PlanetRecipe planet) {
        Ground ground = new Ground(planet.script());
        int n = 0;
        for (int x = -FROM_MIDDLE; x <= FROM_MIDDLE; x += 50) for (int z = -FROM_MIDDLE; z <= FROM_MIDDLE; z += 50)
            if (Math.hypot(x, z) <= FROM_MIDDLE && level(planet, ground, x, z, CAMP, CAMP_LEVEL)) n++;
        return n;
    }
}

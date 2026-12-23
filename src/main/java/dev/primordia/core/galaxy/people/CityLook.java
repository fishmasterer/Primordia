package dev.primordia.core.galaxy.people;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.tribe.CampPlan;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A planet city's plan (docs/planet-peoples.md, "Cities"): the home world's {@link CityBuilder}, in the look of the
 * nation that built it and the colour of the one that holds it, with the planet's own ground, trunks and leaves in
 * place of the home world's.
 */
public final class CityLook {
    private CityLook() {}

    /** How tall the launch tower stands when it is done, and how far its middle is beyond the city's plan. */
    public static final int TOWER = 42, TOWER_OUT = 13;

    private static final Set<String> GRASS = Set.of("grass_block", "moss_block"), EARTH = Set.of("dirt", "coarse_dirt", "podzol", "rooted_dirt");

    public static CityKit kit(Cities all, City c, PlanetRecipe planet) {
        CityKit.Look look = look(all, c);
        return CityKit.of(look, wood(CampKit.of(planet, c.x(), c.z()).fence(), look), all.nationOf(c).colour());
    }

    public static CityKit.Look look(Cities all, City c) {
        return CityKit.Look.of(all.nations().get(c.founder()).trait());
    }

    /** The planks a city builds with: its trees' where they have any, else its look's own. */
    static String wood(String fence, CityKit.Look look) {
        String b = fence.substring(fence.indexOf(':') + 1);
        // Nether wood has no _log, which the plans ask for.
        return b.endsWith("_fence") && !b.startsWith("crimson") && !b.startsWith("warped") ? b.substring(0, b.length() - "_fence".length()) : look.defaultWood;
    }

    /** What bombs leave of a city: its ground, and stumps of its walls a few blocks high. */
    public static CityBuilder.Plan ruin(CityBuilder.Plan whole, long seed) {
        CityBuilder.Plan out = new CityBuilder.Plan(whole.half);
        whole.forEach((x, y, z, b) -> {
            // The same height for each patch of three by three, so walls are left as stumps and not as a scatter of blocks.
            int h = Math.floorMod(new java.util.SplittableRandom(seed * 31 + Math.floorDiv(x, 3) * 73_856_093L + Math.floorDiv(z, 3) * 19_349_663L).nextInt(), 8);
            if (y <= 0 || y <= h - 3) out.set(x, y, z, b);
        });
        return out;
    }

    public static CityBuilder.Plan plan(Cities all, City c, PlanetRecipe planet, long seed) {
        CityBuilder.Plan built = CityBuilder.build(kit(all, c, planet), c.size(), (int) (seed + c.index()));
        CampPlan.Biome own = CampKit.of(planet, c.x(), c.z());
        String top = CampKit.ground(planet, c.x(), c.z()), under = planet.palette().under();
        CityBuilder.Plan out = new CityBuilder.Plan(built.half);
        built.forEach((x, y, z, b) -> {
            String id = b.indexOf('[') < 0 ? b : b.substring(0, b.indexOf('['));
            if (GRASS.contains(id)) out.set(x, y, z, top);
            else if (EARTH.contains(id)) out.set(x, y, z, under);
            else if (id.endsWith("_leaves") && !own.roof().endsWith("_leaves")) out.set(x, y, z, own.roof());
            else out.set(x, y, z, b);
        });
        return out;
    }

    /** What stands of a launch tower after so many dawns, from its foot: a lattice, and once it is done the ship on it. */
    public static Map<List<Integer>, String> tower(int dawns, boolean done, String colour) {
        Map<List<Integer>, String> out = new LinkedHashMap<>();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) out.put(List.of(x, 0, z), Math.max(Math.abs(x), Math.abs(z)) == 4 ? "polished_andesite" : "smooth_stone");
        int high = done ? TOWER : Math.min(TOWER, 2 + dawns * TOWER / CityRules.TO_SPACE);
        for (int y = 1; y <= high; y++) {
            for (int[] leg : new int[][]{{2, -1}, {4, -1}, {2, 1}, {4, 1}}) out.put(List.of(leg[0], y, leg[1]), "iron_bars");
            if (y % 6 == 0) for (int x = 2; x <= 4; x++) for (int z = -1; z <= 1; z++) out.put(List.of(x, y, z), "cut_copper");
        }
        // The ship goes up beside it, a dawn behind.
        int hull = Math.min(high - 6, TOWER - 8);
        for (int y = 2; y <= hull; y++)
            for (int x = -2; x <= 0; x++) for (int z = -1; z <= 1; z++) out.put(List.of(x, y, z), y % 9 == 0 ? colour + "_concrete" : "white_concrete");
        if (done) for (int y = hull + 1; y <= hull + 4; y++) out.put(List.of(-1, y, 0), y == hull + 4 ? "lightning_rod" : colour + "_concrete");
        return out;
    }
}

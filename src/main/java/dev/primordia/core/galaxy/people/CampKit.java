package dev.primordia.core.galaxy.people;

import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Ground;
import dev.primordia.core.tribe.CampPlan;

import java.util.List;
import java.util.Map;

/**
 * What a planet's camp is built of (docs/planet-peoples.md, "Building"): the planet's own ground and plants where it
 * stands, put into {@link CampPlan}'s layout. Walls of the trunks of its trees, roofs of their crowns, the thorn ring of
 * its small plants; on a planet with no trees, walls of its rock and roofs of its ground.
 */
public final class CampKit {
    private CampKit() {}

    /** The fire's blocks: a campfire on a hay bale, whose smoke stands tall enough to be seen from 200 blocks. */
    public static final String FIRE = "minecraft:campfire[lit=true,signal_fire=true]", UNDER_FIRE = "minecraft:hay_block";

    /** The kit for a camp at {@code x, z}: the dressing of the region it stands in, else the planet's own. */
    public static CampPlan.Biome of(PlanetRecipe planet, int x, int z) {
        Dressing d = dressing(planet, x, z);
        PlanetRecipe.Palette pal = planet.palette();
        String top = d != null && !d.top().isEmpty() && !d.top().equals(Dressing.BANDS) ? d.top() : pal.surface();
        String under = d != null && !d.under().isEmpty() && !d.under().equals(Dressing.BANDS) ? d.under() : pal.under();
        String rock = pal.rock();
        Dressing.Thing tree = null, small = null;
        if (d != null) for (Dressing.Thing t : d.things()) {
            if (t.wet()) continue;
            if (tree == null && !t.shape().lifeless() && t.shape() != Dressing.Shape.COVER && solid(t.body()) && solid(t.accent())) tree = t;
            if (small == null && t.shape() == Dressing.Shape.COVER) small = t;
        }
        String wall = tree != null ? tree.body() : rock, wallAlt = tree != null ? stripped(tree.body()) : under;
        String roof = tree != null ? leaves(tree.accent()) : top;
        String fence = tree != null ? fence(tree.body()) : "minecraft:bone_block";
        String plant = small != null ? small.body() : fence;
        return CampPlan.kit("planet", wall, wallAlt, roof, fence, top, under, plant, wall, under, rock);
    }

    /** The small plant of the region a camp stands in (what a sick camp of another region asks for), or "" if it has none. */
    public static String plant(PlanetRecipe planet, int x, int z) {
        Dressing d = dressing(planet, x, z);
        if (d != null) for (Dressing.Thing t : d.things()) if (!t.wet() && t.shape() == Dressing.Shape.COVER) return t.body();
        return "";
    }

    /** The top block of the ground where a camp stands, which its clearing is graded into. */
    public static String ground(PlanetRecipe planet, int x, int z) {
        Dressing d = dressing(planet, x, z);
        return d != null && !d.top().isEmpty() && !d.top().equals(Dressing.BANDS) ? d.top() : planet.palette().surface();
    }

    /** The plan for a camp of this people at its place: the kit, a colour by camp, its temper's props, the signal fire. */
    public static Map<CampPlan.Pos, String> plan(PlanetRecipe planet, Camp c, long seed) {
        Map<CampPlan.Pos, String> plan = new java.util.HashMap<>(CampPlan.camp(of(planet, c.x(), c.z()), CampPlan.colour(c.index()),
                (int) (seed + c.index()), CampPlan.mood(c.trait())));
        plan.put(new CampPlan.Pos(0, 0, 0), UNDER_FIRE);
        plan.put(new CampPlan.Pos(0, 1, 0), FIRE);
        return CampPlan.turned(plan, c.turn());
    }

    static Dressing dressing(PlanetRecipe planet, int x, int z) {
        Ground ground = new Ground(planet.script());
        int region = new DressingField(ground.field()).region(x, z, ground.height(x, z));
        List<dev.primordia.core.terrain.Region> regions = planet.script().regions();
        if (region > 0 && region <= regions.size() && regions.get(region - 1).dressing() != null) return regions.get(region - 1).dressing();
        return planet.script().dressing();
    }

    /** Whether a block is one a hut can be made of: whole, not glass, not a light. */
    static boolean solid(String id) {
        if (id == null || id.isEmpty()) return false;
        String b = id.substring(id.indexOf(':') + 1);
        return !b.contains("glass") && !b.contains("froglight") && !b.contains("amethyst") && !b.contains("bud") && !b.contains("pickle")
                && !b.contains("roots") && !b.contains("grass") && !b.contains("fern") && !b.contains("bush");
    }

    private static String stripped(String wood) {
        String b = wood.substring(wood.indexOf(':') + 1);
        if (b.startsWith("stripped_") || !(b.endsWith("_wood") || b.endsWith("_hyphae") || b.endsWith("_log") || b.endsWith("_stem"))) return wood;
        return "minecraft:stripped_" + b;
    }

    private static String leaves(String accent) {
        return accent.endsWith("_leaves") ? accent + "[persistent=true]" : accent;
    }

    /** A fence of the tree's wood, where there is one; bone posts where there isn't. */
    static String fence(String wood) {
        String b = wood.substring(wood.indexOf(':') + 1).replace("stripped_", "");
        for (String kind : List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "crimson", "warped"))
            if (b.equals(kind + "_wood") || b.equals(kind + "_log") || b.equals(kind + "_hyphae") || b.equals(kind + "_stem")) return "minecraft:" + kind + "_fence";
        return "minecraft:bone_block";
    }
}

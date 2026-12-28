package dev.primordia.core.civ;

import dev.primordia.core.tribe.CampPlan;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a city of the sea floor or the caves is built of (docs/low-cities.md). Its plan, its looks and its wards are those of
 * any city; {@link Land#SEA} and {@link Land#CAVES} give its masonry, and this puts something else for all that needs trees,
 * fire or the sun: whale bone, coral and sea lanterns under water, basalt, mud and mushrooms in the rock.
 */
public final class LowCity {
    private LowCity() {}

    /** The colours of a reef. */
    private static final List<String> CORALS = List.of("tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block");

    private static final List<String> WOODS = List.of("dark_oak", "oak", "birch", "spruce", "acacia", "jungle", "mangrove", "cherry", "bamboo");
    private static final Set<String> CROPS = Set.of("wheat", "carrots", "potatoes", "beetroots");

    /** Things there is another of in the sea. "" keeps the water where they would be. */
    private static final Map<String, String> SEA = Map.ofEntries(
            Map.entry("torch", "sea_lantern"), Map.entry("lantern", "sea_lantern"), Map.entry("soul_lantern", "sea_lantern"), Map.entry("campfire", "sea_lantern"),
            Map.entry("soul_campfire", "sea_lantern"), Map.entry("wall_torch", ""), Map.entry("lever", ""), Map.entry("cactus", ""), Map.entry("dead_bush", ""),
            Map.entry("farmland", "sand"), Map.entry("melon", "horn_coral_block"), Map.entry("pumpkin", "horn_coral_block"), Map.entry("carved_pumpkin", "horn_coral_block"),
            Map.entry("hay_block", "dried_kelp_block"), Map.entry("furnace", "chiseled_sandstone"), Map.entry("blast_furnace", "chiseled_sandstone"),
            Map.entry("smoker", "chiseled_sandstone"), Map.entry("bookshelf", "chiseled_sandstone"), Map.entry("lectern", "chiseled_sandstone"),
            Map.entry("composter", "barrel"), Map.entry("water_cauldron", "decorated_pot"), Map.entry("cauldron", "decorated_pot"),
            Map.entry("stonecutter", "sandstone_wall"), Map.entry("grindstone", "sandstone_wall"), Map.entry("anvil", "sandstone_wall"),
            Map.entry("grass_block", "sand"), Map.entry("dirt_path", "sandstone"), Map.entry("coarse_dirt", "gravel"), Map.entry("podzol", "sand"), Map.entry("packed_mud", "smooth_sandstone"),
            Map.entry("cobblestone", "prismarine"), Map.entry("mossy_cobblestone", "prismarine"), Map.entry("stone", "prismarine"), Map.entry("stone_bricks", "prismarine_bricks"),
            Map.entry("cobbled_deepslate", "dark_prismarine"), Map.entry("cobblestone_wall", "prismarine_wall"), Map.entry("mossy_cobblestone_wall", "prismarine_wall"),
            Map.entry("cobbled_deepslate_wall", "prismarine_wall"), Map.entry("mossy_stone_brick_wall", "prismarine_wall"), Map.entry("stone_brick_wall", "prismarine_wall"),
            Map.entry("stone_brick_stairs", "prismarine_brick_stairs"), Map.entry("stone_brick_slab", "prismarine_brick_slab"));

    /** And in the rock, where there is fire but no sun. */
    private static final Map<String, String> CAVES = Map.ofEntries(
            Map.entry("farmland", "mycelium"), Map.entry("melon", "shroomlight"), Map.entry("pumpkin", "shroomlight"), Map.entry("carved_pumpkin", "shroomlight"),
            Map.entry("hay_block", "moss_block"), Map.entry("grass_block", "moss_block"), Map.entry("podzol", "moss_block"), Map.entry("dirt_path", "coarse_dirt"),
            Map.entry("sand", "tuff"), Map.entry("cactus", "brown_mushroom"), Map.entry("dead_bush", "brown_mushroom"));

    /** A finished plan as this kit's land builds it. Nothing but the plans of the two low lands changes. */
    static CityBuilder.Plan dress(CityBuilder.Plan p, CityKit k) {
        if (k.land() == null || !k.land().low()) return p;
        boolean sea = k.land().growth() == Land.Growth.REEF;
        List<Object[]> to = new ArrayList<>();
        p.forEach((x, y, z, b) -> {
            String now = sea ? sea(b, x, z) : caves(b, x, z);
            if (!now.equals(b)) to.add(new Object[] {x, y, z, now});
        });
        for (Object[] c : to) p.set((Integer) c[0], (Integer) c[1], (Integer) c[2], (String) c[3]);
        return p;
    }

    private static String sea(String b, int x, int z) {
        int at = b.indexOf('[');
        String id = at < 0 ? b : b.substring(0, at), props = at < 0 ? "" : b.substring(at);
        String named = SEA.get(id);
        if (named != null) return named.isEmpty() ? "air" : named.equals("barrel") ? "barrel[facing=up]" : named;
        if (CROPS.contains(id) || id.equals("seagrass")) return "seagrass";
        if (id.endsWith("_coral_block")) return id;
        if (id.endsWith("_coral") && !id.startsWith("potted_")) return id + "[waterlogged=true]";
        if (id.startsWith("potted_") || id.endsWith("candle")) return "sea_pickle[pickles=" + (1 + (int) (CampPlan.h(x, 0, z, 31) * 3)) + ",waterlogged=true]";
        if (id.endsWith("_bed")) return id.replace("_bed", "_wool");
        if (id.endsWith("_wall_banner") || id.endsWith("_carpet") || id.endsWith("_door")) return "air";
        if (id.endsWith("_banner")) return id.replace("_banner", "_wool");
        return wood(id, props, "smooth_sandstone", "smooth_sandstone_stairs", "smooth_sandstone_slab", "prismarine_wall", "", "waxed_oxidized_copper_trapdoor", "bone_block", b);
    }

    private static String caves(String b, int x, int z) {
        int at = b.indexOf('[');
        String id = at < 0 ? b : b.substring(0, at), props = at < 0 ? "" : b.substring(at);
        String named = CAVES.get(id);
        if (named != null) return named;
        if (id.endsWith("_mushroom_block")) return id;
        if (CROPS.contains(id)) return CampPlan.h(x, 0, z, 32) < .6 ? "brown_mushroom" : "red_mushroom";
        return wood(id, props, "packed_mud", "mud_brick_stairs", "mud_brick_slab", "mud_brick_wall", "waxed_exposed_copper_door", "waxed_exposed_copper_trapdoor", "polished_basalt", b);
    }

    /** What stands for a block of wood; anything else stays what it is. */
    private static String wood(String id, String props, String planks, String stairs, String slab, String fence, String door, String trapdoor, String log, String else_) {
        for (String w : WOODS) {
            if (id.equals("stripped_" + w + "_log") || id.equals(w + "_log") || id.equals(w + "_wood") || id.equals("stripped_" + w + "_wood")) return log + (props.contains("axis=") ? props : "[axis=y]");
            if (!id.startsWith(w + "_")) continue;
            switch (id.substring(w.length() + 1)) {
                case "planks" -> { return planks; }
                case "stairs" -> { return stairs + props; }
                case "slab" -> { return slab + props; }
                case "fence" -> { return fence; }
                case "fence_gate" -> { return "air"; }
                case "door" -> { return door.isEmpty() ? "air" : door + props; }
                case "trapdoor" -> { return trapdoor + props; }
                default -> { }
            }
        }
        return else_;
    }

    /** What stands where a land city has a tree: a branching coral, or a mushroom under its cap. */
    static void tree(CityBuilder.Plan p, Land.Growth growth, int x, int y, int z, int height, int seed, int reach) {
        double h = CampPlan.h(x, y, z, seed + 33);
        if (growth == Land.Growth.REEF) {
            String coral = CORALS.get((int) (h * CORALS.size()));
            for (int dy = 0; dy < height; dy++) p.set(x, y + dy, z, coral);
            int[][] ways = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
            for (int i = 0; i < 4; i++) {
                int from = 1 + (int) (CampPlan.h(x + i, y, z, seed + 34) * (height - 1)), long_ = Math.min(reach, 1 + i % 2);
                for (int d = 1; d <= long_; d++) leaf(p, x + ways[i][0] * d, y + from, z + ways[i][1] * d, coral);
                for (int up = 1; up <= 2; up++) leaf(p, x + ways[i][0] * long_, y + from + up, z + ways[i][1] * long_, coral);
            }
            leaf(p, x, y + height, z, coral);
            return;
        }
        String cap = h < .55 ? "brown_mushroom_block" : h < .85 ? "red_mushroom_block" : "shroomlight";
        for (int dy = 0; dy < height; dy++) p.set(x, y + dy, z, "mushroom_stem");
        int out = Math.min(2, reach);
        for (int dx = -out; dx <= out; dx++) for (int dz = -out; dz <= out; dz++) {
            boolean corner = Math.abs(dx) == out && Math.abs(dz) == out, rim = Math.max(Math.abs(dx), Math.abs(dz)) == out;
            if (!corner) leaf(p, x + dx, y + height, z + dz, cap);
            if (rim && !corner && !cap.startsWith("brown")) leaf(p, x + dx, y + height - 1, z + dz, cap);
        }
    }

    private static void leaf(CityBuilder.Plan p, int x, int y, int z, String b) {
        if (p.get(x, y, z) == null) p.set(x, y, z, b);
    }
}

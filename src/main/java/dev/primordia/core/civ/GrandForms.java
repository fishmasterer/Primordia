package dev.primordia.core.civ;

import java.util.HashMap;
import java.util.Map;

/**
 * What a town's buildings look like once they are raised to level 2 and 3 ({@link BuildingLevels}). A House gains a
 * storey and one of {@link #PAINTS} coats of plaster and tile, then a bay window hanging over the street, lanterns under
 * it, and a dormer or a banner. A ward building gains a lantern turret on its roof, then a taller one with a spire.
 *
 * <p>These have blueprint ids of their own, so a form never changes under an order that names it: buildings raised before
 * 0.44 stand in the plainer {@code /l2} and {@code /l3} until the citizens have rebuilt them ({@code TownRefits}).
 */
final class GrandForms {
    private GrandForms() {}

    /** Coats of plaster and tile Houses are told apart by. */
    static final int PAINTS = 8;
    /** How far a House's awning and bay window hang over the street, and from what height: people walk under them. */
    static final int OVERHANG = 1, HEADROOM = 3;

    /** Storeys of a House at a level: one more than it had, so raising it always shows. */
    static int storeys(int storeys) {
        return storeys + 1;
    }

    /** Draws a raised House on the lot of {@code f}. */
    static void house(CityBuilder.Plan p, CityBuilder.Frame f, CityKit kit, TownForms.Form form, int level, int paint) {
        CityKit k = painted(kit, paint);
        boolean gable = form.variant() >= 2;
        int storeys = storeys(form.storeys()), n = CityGrid.LOT;
        CityBuilder.house(p, f, k, storeys, form.variant() % 2 == 1, gable, TownForms.SEED);
        if (level < BuildingLevels.MAX) return;
        // The bay over the street, under a little roof of its own.
        int bay = CityBuilder.STOREY;
        for (int x = 2; x <= 4; x++) {
            f.set(p, x, bay, n, k.post() + "[axis=x]");
            f.set(p, x, bay + 1, n, k.planks());
            f.set(p, x, bay + 2, n, "glass_pane");
            f.set(p, x, bay + 3, n, "glass_pane");
            f.set(p, x, bay + 4, n, k.roofStair("north", false));
        }
        for (int x : new int[] {2, 4}) f.set(p, x, bay - 1, n, k.look() == CityKit.Look.HERMIT ? "soul_lantern[hanging=true]" : "lantern[hanging=true]");
        int top = storeys * CityBuilder.STOREY;
        if (gable || k.roofShape() != CityKit.RoofShape.GABLE) {
            f.set(p, 3, top - 3, n, k.hi() + "_wall_banner[facing=south]");
            return;
        }
        for (int x = 2; x <= 4; x++) { // a dormer in the street's side of the roof
            String wall = k.wall().at(x, top, n - 1);
            f.set(p, x, top, n - 1, wall);
            f.set(p, x, top + 1, n - 1, x == 3 ? "glass_pane" : wall);
            f.set(p, x, top + 2, n - 1, x == 3 ? k.roofSlab() : k.roofStair(x == 2 ? "east" : "west", false));
            f.set(p, x, top + 2, n - 2, k.roofFull());
        }
    }

    /** What a raised ward building gains on its roof: a turret, or on a Temple's dome a lit finial. */
    static void crown(CityBuilder.Plan p, CityKit k, TownBuilding kind, int level) {
        if (kind != TownBuilding.TEMPLE) {
            turret(p, k, level);
            return;
        }
        int[] top = {0, 0, 0};
        p.forEach((x, y, z, b) -> { if (!TownWall.isAir(b) && y > top[1]) { top[0] = x; top[1] = y; top[2] = z; } });
        int y = top[1] + 1, light = y + (level >= BuildingLevels.MAX ? 4 : 1);
        for (; y < light; y++) p.set(top[0], y, top[2], k.roofFull());
        p.set(top[0], light, top[2], "sea_lantern");
        p.set(top[0], light + 1, top[2], "lightning_rod");
        if (level >= BuildingLevels.MAX) for (int[] d : new int[][] {{0, -1}, {1, 0}, {0, 1}, {-1, 0}})
            p.set(top[0] + d[0], light - 2, top[2] + d[1], k.roofStair(CityBuilder.direction(-d[0], -d[1]), false));
    }

    /** Puts a lantern turret on the roof of a finished ward building: where it is highest, nearest the middle. */
    static void turret(CityBuilder.Plan p, CityKit k, int level) {
        Map<Long, Integer> roof = new HashMap<>();
        p.forEach((x, y, z, b) -> { if (!TownWall.isAir(b) && !b.contains("campfire") && !b.equals(k.chimney())) roof.merge(TownWall.key(x, z), y, Math::max); });
        int n = TownForms.WARD, cx = 0, cz = 0, best = Integer.MIN_VALUE;
        for (int x = 3; x < n - 3; x++)
            for (int z = 3; z < n - 3; z++) {
                int low = Integer.MAX_VALUE, high = 0;
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                    int y = roof.getOrDefault(TownWall.key(x + dx, z + dz), 0);
                    low = Math.min(low, y);
                    high = Math.max(high, y);
                }
                int score = 20 * low - 4 * (high - low) - Math.abs(2 * x - n + 1) - Math.abs(2 * z - n + 1);
                if (score > best) { best = score; cx = x; cz = z; }
            }
        int base = 0;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) base = Math.max(base, roof.getOrDefault(TownWall.key(cx + dx, cz + dz), 0));
        boolean spire = level >= BuildingLevels.MAX;
        int light = base + (spire ? 4 : 1), post = light + 2;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                int x = cx + dx, z = cz + dz;
                boolean corner = dx != 0 && dz != 0;
                for (int y = roof.getOrDefault(TownWall.key(x, z), 0) + 1; y < light; y++)
                    p.set(x, y, z, corner && k.timber() ? k.post() + "[axis=y]" : k.stone().at(x, y, z));
                for (int y = light; y < post; y++)
                    p.set(x, y, z, corner ? k.timber() ? k.post() + "[axis=y]" : k.stone().at(x, y, z) : dx == 0 && dz == 0 && y == light ? "sea_lantern" : dx == 0 && dz == 0 ? "air" : "glass_pane");
            }
        spire(p, k, cx, cz, 2, post, spire ? 2 : 1);
    }

    /** A pointed roof from half-width {@code r} at height {@code y}, each ring {@code steep} high, under a lit tip. Returns the height of the tip. */
    static int spire(CityBuilder.Plan p, CityKit k, int cx, int cz, int r, int y, int steep) {
        for (int i = r; i >= 0; i--) {
            int high = i == r ? 1 : steep;
            for (int q = 0; q < high; q++, y++)
                for (int x = -i; x <= i; x++)
                    for (int z = -i; z <= i; z++) {
                        if (Math.abs(x) != i && Math.abs(z) != i) continue;
                        p.set(cx + x, y, cz + z, q < high - 1 || i == 0 ? k.roofFull()
                                : k.roofStair(z == i ? "north" : z == -i ? "south" : x == i ? "west" : "east", false));
                    }
        }
        p.set(cx, y, cz, "lightning_rod");
        return y;
    }

    /** A House's own coat: the look's plaster and tile, or others that go with them. A town in its land's style keeps the land's. */
    static CityKit painted(CityKit k, int paint) {
        int i = Math.floorMod(paint, PAINTS);
        if (k.land() != null || i == 0) return k;
        String[] tiles = switch (i) { // none for the look's own
            case 2, 5 -> k.look() == CityKit.Look.MARTIAL ? null : new String[] {"dark_oak", "dark_oak_planks"};
            case 3 -> k.look() == CityKit.Look.HEARTH ? new String[] {"brick", "bricks"} : new String[] {"deepslate_tile", "deepslate_tiles"};
            default -> null;
        };
        CityKit.Mix wall = switch (k.look()) {
            case MERCHANT -> pick(i, k, CityKit.mix("white_terracotta", 1), CityKit.mix("bricks", 6, "granite", 1), CityKit.mix("smooth_sandstone", 6, "sandstone", 1),
                    CityKit.mix("stripped_oak_wood", 1));
            case HEARTH -> pick(i, k, CityKit.mix("white_terracotta", 1), CityKit.mix("mushroom_stem", 1), CityKit.mix("stripped_spruce_wood", 1), CityKit.mix("smooth_sandstone", 1));
            case DEVOUT -> pick(i, k, CityKit.mix("smooth_quartz", 1), CityKit.mix("white_terracotta", 1), CityKit.mix("cut_sandstone", 4, "smooth_sandstone", 2), CityKit.mix("calcite", 1));
            case MARTIAL -> pick(i, k, CityKit.mix("stone_bricks", 5, "andesite", 1), CityKit.mix("polished_andesite", 4, "stone_bricks", 1), CityKit.mix("light_gray_terracotta", 1),
                    CityKit.mix("deepslate_bricks", 5, "polished_deepslate", 1));
            case BUILDER -> pick(i, k, CityKit.mix("polished_tuff", 4, "tuff_bricks", 1), CityKit.mix("white_terracotta", 1), CityKit.mix("bricks", 1), CityKit.mix("smooth_stone", 1));
            case HERMIT -> pick(i, k, CityKit.mix("stripped_dark_oak_wood", 1), CityKit.mix("stripped_spruce_wood", 1), CityKit.mix("brown_terracotta", 1), CityKit.mix("mossy_stone_bricks", 3, "stone_bricks", 2));
        };
        return k.withCoat(wall, tiles == null ? k.roof() : tiles[0], tiles == null ? k.roofFull() : tiles[1]);
    }

    private static CityKit.Mix pick(int i, CityKit k, CityKit.Mix... walls) {
        return i % (walls.length + 1) == 0 ? k.wall() : walls[i % (walls.length + 1) - 1];
    }
}

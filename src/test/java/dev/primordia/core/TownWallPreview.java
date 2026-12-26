package dev.primordia.core;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownRampart;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.work.Blueprint;

import java.util.HashMap;
import java.util.Map;

/**
 * Dumps your town's wall on hilly land for tools/town-preview/render.py, the north-east corner and the two gates beside
 * it: {@code TownWallPreview [look...]}. For each size, the wall as it stands on the land and on level ground.
 */
public final class TownWallPreview {
    public static void main(String[] a) {
        for (String look : a.length == 0 ? new String[] {"hearth"} : a) {
            CityKit k = TownWall.kit(look.equals("hearth") ? "oak" : look + ":oak");
            for (CitySize s : CitySize.values()) {
                String n = look + "-" + s.name().toLowerCase();
                scene(n + "-hills", CityBuilder.wallPlan(k, s), true, false);
                scene(n + "-hills-new", TownRampart.fitted(k, s, TownWallPreview::hills), true, true);
                scene(n + "-level-new", TownRampart.fitted(k, s, (x, z) -> 0), false, true);
            }
        }
    }

    /** Rolling land, level about the Hall, with a rise to the north, a dip to the east and a cliff by the corner. */
    static int hills(int x, int z) {
        double far = Math.min(1, Math.max(0, (Math.max(Math.abs(x), Math.abs(z)) - 14) / 14.0));
        double h = 3.2 * Math.sin(x / 9.0 + 1) + 2.6 * Math.cos((z + 6) / 8.0) + 1.5 * Math.sin((x + z) / 6.0);
        if (x + z * 0.4 > 22) h -= Math.min(7, (x + z * 0.4 - 22) * 1.6);
        return (int) Math.round(h * far);
    }

    /** {@code fitted} false: the wall as it was laid before, level with the Hall, dips banked with dirt and hills gone round. */
    private static void scene(String name, CityBuilder.Plan wall, boolean hilly, boolean fitted) {
        System.out.println("# " + name);
        Map<Long, String> out = new HashMap<>();
        int hi = wall.half <= 32 ? 28 : 50;
        for (int x = -8; x <= hi; x++)
            for (int z = -hi; z <= 8; z++) {
                int g = hilly ? hills(x, z) : 0;
                for (int y = -14; y <= g; y++) out.put(CityBuilder.Plan.keyOf(x, y, z), y == g ? "grass_block[snowy=false]" : y > g - 3 ? "dirt" : "stone");
                boolean stands = fitted || g <= 3 && g >= -8;
                boolean any = false;
                for (int y = -14; y < 45; y++) {
                    String b = wall.get(x, y, z);
                    if (b == null || !stands) continue;
                    out.put(CityBuilder.Plan.keyOf(x, y, z), b);
                    any = true;
                }
                if (any && !fitted) for (int y = g + 1; y < 1; y++) out.putIfAbsent(CityBuilder.Plan.keyOf(x, y, z), "dirt");
            }
        for (int x = -8; x <= hi; x++)
            for (int z = -hi; z <= 8; z++)
                for (int y = -14; y < 45; y++) {
                    String b = out.get(CityBuilder.Plan.keyOf(x, y, z));
                    if (b != null && !Blueprint.blockId(b).equals(Blueprint.AIR) && !TownWall.isAir(b)) System.out.println(x + " " + y + " " + z + " " + (b.contains(":") ? b : "minecraft:" + b));
                }
    }
}

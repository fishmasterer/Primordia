package dev.primordia.core;

import dev.primordia.core.civ.road.BridgeShape;
import dev.primordia.core.civ.road.RoadRules;
import dev.primordia.core.civ.road.RouteLine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A road's bridge coming off a hill, in each of the three makes, for tools/town-preview/render.py. */
public final class BridgePreview {
    public static void main(String[] a) {
        for (int tier = 0; tier <= 2; tier++) {
            draw("bridge_" + tier, tier, new RouteLine(List.of(new RouteLine.Point(0, 0), new RouteLine.Point(47, 0))));
            draw("bridge_level_" + tier, tier, new RouteLine(List.of(new RouteLine.Point(0, 0), new RouteLine.Point(38, 0))));
            draw("bridge_ravine_" + tier, tier, new RouteLine(List.of(new RouteLine.Point(0, 0), new RouteLine.Point(29, 0))));
            draw("bridge_wide_ravine_" + tier, tier, new RouteLine(List.of(new RouteLine.Point(0, 0), new RouteLine.Point(48, 0))));
            draw("bridge_slant_" + tier, tier, new RouteLine(List.of(new RouteLine.Point(0, 0), new RouteLine.Point(40, 34))));
        }
    }

    /** Whether this one runs down to low ground, with no far side. */
    private static boolean line(String name) {
        return !name.contains("level") && !name.contains("ravine");
    }

    private static void draw(String name, int tier, RouteLine line) {
        List<RouteLine.Point> cols = line.columns();
        int hill = name.contains("ravine") ? 22 : 11, far = name.contains("wide") ? 41 : name.contains("ravine") ? 22 : 31;
        java.util.function.IntFunction<RoadRules.Ground> ground = i -> new RoadRules.Ground(i < 7 || !line(name) && i > far ? hill : -1, false);
        var plan = RoadRules.plan(cols.size(), ground, Set.of(7));
        Map<String, String> blocks = new LinkedHashMap<>();
        for (int i = 0; i < cols.size(); i++) if (i < 7 || !line(name) && i > far) for (int s = -6; s <= 6; s++) for (int y = 0; y <= hill; y++) {
            RouteLine.Point p = RouteLine.side(cols, i, s);
            blocks.put(p.x() + " " + y + " " + p.z(), y == hill ? "minecraft:grass_block" : "minecraft:dirt");
        }
        for (int i = 0; i < plan.reach(); i++) {
            RoadRules.Cell c = plan.cells().get(i);
            if (c.deck()) {
                for (var p : BridgeShape.column(cols, plan.cells(), i, tier, ground)) {
                    int down = p.role() == BridgeShape.Role.LEG ? 0 : p.y();
                    for (int y = p.y(); y >= Math.max(0, down); y--) blocks.put(p.x() + " " + y + " " + p.z(), p.block());
                }
                if (i > 0 && plan.cells().get(i - 1).y() == c.y() + 1) for (int s = -BridgeShape.half(cols, plan.cells(), i); s <= BridgeShape.half(cols, plan.cells(), i); s++) {
                    RouteLine.Point p = RouteLine.side(cols, i, s);
                    blocks.put(p.x() + " " + (c.y() + 1) + " " + p.z(), BridgeShape.step(tier));
                }
            } else for (int s = -BridgeShape.half(cols, plan.cells(), i); s <= BridgeShape.half(cols, plan.cells(), i); s++) {
                RouteLine.Point p = RouteLine.side(cols, i, s);
                blocks.put(p.x() + " " + c.y() + " " + p.z(), dev.primordia.core.civ.TownStreets.block(tier));
            }
        }
        System.out.println("# " + name);
        blocks.forEach((k, v) -> System.out.println(k + " " + v));
    }
}

package dev.primordia.core;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Land;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;

/**
 * Cities and town buildings in their land's style, for tools/town-preview/render.py. Args: {@code look:land:size} for a
 * city, {@code look:land:forms} for a town's buildings side by side.
 */
public final class LandPreview {
    public static void main(String[] args) {
        for (String arg : args) {
            String[] a = arg.split(":");
            CityKit.Look look = TownForms.lookNamed(a[0]).orElseThrow();
            String palette = TownForms.paletteOn(a[1], look, null);
            CityKit.Mix earth = Land.named(a[1]).orElseThrow().earth();
            System.out.println("# " + String.join("-", a));
            if (a[2].equals("forms")) {
                int i = 0;
                for (TownBuilding kind : TownBuilding.values()) for (boolean ward : new boolean[] {false, true}) {
                    if (ward ? !TownForms.wardSized(kind) : !TownForms.plotForm(kind)) continue;
                    int ox = i % 4 * 18, oz = i / 4 * 18;
                    i++;
                    new TownForms.Form(kind, palette, ward, 0, TownForms.STOREYS).blueprint().cells().forEach(c -> put(ox + c.x(), c.y(), oz + c.z(), c.block()));
                }
                continue;
            }
            CitySize size = CitySize.valueOf(a[2].toUpperCase(java.util.Locale.ROOT));
            CityBuilder.Plan p = CityBuilder.build(TownForms.kit(palette), size, 5);
            p.forEach(LandPreview::put);
            for (int x = -p.half - 5; x <= p.half + 5; x++) for (int z = -p.half - 5; z <= p.half + 5; z++)
                if (Math.max(Math.abs(x), Math.abs(z)) > p.half) put(x, 0, z, earth.at(x, 0, z));
        }
    }

    private static void put(int x, int y, int z, String b) {
        if (!b.equals("air") && !b.equals("minecraft:air")) System.out.println(x + " " + y + " " + z + " " + (b.contains(":") ? b : "minecraft:" + b));
    }
}

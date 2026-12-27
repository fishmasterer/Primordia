package dev.primordia.core;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownWall;

/** Dumps castles for tools/town-preview/render.py: {@code CastlePreview [palette...]}. */
public final class CastlePreview {
    public static void main(String[] a) {
        for (String palette : a.length == 0 ? new String[] {"oak"} : a) {
            System.out.println("# castle-" + palette.replace(':', '-').replace('@', '-'));
            CityBuilder.build(TownForms.kit(palette), CitySize.CASTLE, 7).forEach((x, y, z, b) -> {
                if (!TownWall.isAir(b)) System.out.println(x + " " + y + " " + z + " " + (b.contains(":") ? b : "minecraft:" + b));
            });
        }
    }
}

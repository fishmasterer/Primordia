package dev.primordia.core;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.CityGround;

import java.util.Locale;

/**
 * Writes big cities for {@code tools/town-preview/render.py}:
 * {@code java -cp <test classpath> dev.primordia.core.BigCityPreview merchant::river martial:taiga:hill:town:1}
 * (look, land, plan, size, quarter turns).
 */
public final class BigCityPreview {
    public static void main(String[] args) {
        StringBuilder out = new StringBuilder();
        for (String a : args) {
            String[] part = a.toUpperCase(Locale.ROOT).split(":");
            out.append("# ").append(a.replace(':', '-')).append('\n');
            CityGround on = CityGround.on(CityShape.valueOf(part[2]), part.length > 4 ? Integer.parseInt(part[4]) : 0);
            CitySize size = part.length > 3 ? CitySize.valueOf(part[3]) : CitySize.CITY;
            BigCityBuilder.build(part[1].equals("REEF") || part[1].equals("HOLLOW") ? on.seen(false) : on, BigCityTests.kit(CityKit.Look.valueOf(part[0]), part[1].toLowerCase(Locale.ROOT)), 5, size)
                    .forEach((x, y, z, b) -> {
                        if (!b.equals("air")) out.append(x).append(' ').append(y).append(' ').append(z).append(" minecraft:").append(b).append('\n');
                    });
        }
        System.out.print(out);
    }

    private BigCityPreview() {}
}

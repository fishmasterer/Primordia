package dev.primordia.core;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;

import java.util.Locale;

/**
 * Writes big cities for {@code tools/town-preview/render.py}:
 * {@code java -cp <test classpath> dev.primordia.core.BigCityPreview merchant::river martial:taiga:hill}.
 */
public final class BigCityPreview {
    public static void main(String[] args) {
        StringBuilder out = new StringBuilder();
        for (String a : args) {
            String[] part = a.toUpperCase(Locale.ROOT).split(":");
            out.append("# ").append(a.replace(':', '-')).append('\n');
            BigCityBuilder.build(CityShape.valueOf(part[2]), BigCityTests.kit(CityKit.Look.valueOf(part[0]), part[1].toLowerCase(Locale.ROOT)), 5)
                    .forEach((x, y, z, b) -> {
                        if (!b.equals("air")) out.append(x).append(' ').append(y).append(' ').append(z).append(" minecraft:").append(b).append('\n');
                    });
        }
        System.out.print(out);
    }

    private BigCityPreview() {}
}

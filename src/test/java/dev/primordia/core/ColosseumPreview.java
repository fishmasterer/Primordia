package dev.primordia.core;

import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.Colosseum;
import dev.primordia.core.civ.ColosseumDoor;
import dev.primordia.core.civ.ColosseumGate;

import java.util.Locale;

/** Writes colosseums for {@code tools/town-preview/render.py}: {@code java -cp <test classpath> dev.primordia.core.ColosseumPreview merchant::0 devout:desert:1}, or gatehouses with {@code merchant::0:gate}. */
public final class ColosseumPreview {
    public static void main(String[] args) {
        StringBuilder out = new StringBuilder();
        for (String a : args) {
            String[] part = a.split(":");
            int front = Integer.parseInt(part[2]);
            boolean along = front % 2 == 0;
            ColosseumDoor c = part.length > 3 ? new ColosseumGate(along ? ColosseumGate.WIDE : ColosseumGate.DEEP, along ? ColosseumGate.DEEP : ColosseumGate.WIDE, front) : front == 1 || front == 2 ? new Colosseum(Colosseum.SHORT, Colosseum.LONG, front) : new Colosseum(Colosseum.LONG, Colosseum.SHORT, front);
            out.append("# ").append(a.replace(':', '-')).append('\n');
            java.util.Map<String, String> all = new java.util.LinkedHashMap<>();
            c.build(BigCityTests.kit(CityKit.Look.valueOf(part[0].toUpperCase(Locale.ROOT)), part[1]), (x, y, z, b) -> all.put(x + " " + y + " " + z, b));
            all.forEach((at, b) -> { if (!b.equals("air")) out.append(at).append(" minecraft:").append(b).append('\n'); });
        }
        System.out.print(out);
    }

    private ColosseumPreview() {}
}

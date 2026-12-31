package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.Map;

/**
 * How a hide or a shell drawn in rows breathes: each row (bones {@code row0, row1 ...} from the head back, tools/art/redesign/fine_hides.py) lifts a hair
 * with every breath, one after another.
 */
final class HideMotion {
    private HideMotion() {}

    /** Whether the part is a hide in rows. */
    static boolean has(PartArt art) {
        return art.geo().bone("row0").isPresent();
    }

    static boolean row(GeoModel.Bone bone) {
        return bone.name().length() == 4 && bone.name().startsWith("row");
    }

    /** Adds how many times its size each row is, along its own axes, to {@code size}. */
    static void add(Map<String, Vec3> size, PartArt art, double t, double rest, long seed) {
        double off = (seed & 0xFFFF) / 65536.0 * 2 * Math.PI;
        for (GeoModel.Bone b : art.geo().bones()) {
            if (!row(b)) continue;
            double up = Math.sin(2 * Math.PI * 0.28 * t + off - 0.5 * (b.name().charAt(3) - '0')) * (1 - 0.3 * rest);
            size.put(b.name(), new Vec3(1 + 0.012 * up, 1 + 0.03 * up, 1));
        }
    }
}

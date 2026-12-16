package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.tidepool.MicroSwimmers;
import dev.primordia.core.tidepool.SwimParts;

import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * Dumps box meshes of the sea's swimmers (a Spawnling and a few designs of each micro-swimmer kind) as CSV, for an
 * offline mock render of the Tide Pool. Usage: java -cp ... dev.primordia.core.SeaLifeExport [variants] > sea.csv
 */
public final class SeaLifeExport {
    public static void main(String[] args) {
        int variants = args.length > 0 ? Integer.parseInt(args[0]) : 3;
        System.out.println("body,kind,height,rgb,c0x,c0y,c0z,c1x,c1y,c1z,c2x,c2y,c2z,c3x,c3y,c3z,c4x,c4y,c4z,c5x,c5y,c5z,c6x,c6y,c6z,c7x,c7y,c7z");
        dump("spawnling", "SPAWNLING", 0.3, SwimParts.starter(new UUID(7, 42), "Spawnling"), 0.1);
        Random rng = new Random(2026);
        for (MicroSwimmers.Kind k : MicroSwimmers.Kind.values())
            for (int v = 0; v < variants; v++) dump(k.name().toLowerCase(Locale.ROOT) + v, k.name(), k.height, MicroSwimmers.design(k, rng), 0.25 * v);
    }

    static void dump(String name, String kind, double height, Genome g, double phase) {
        Paint paint = g.paint();
        CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
        CreatureRig.Pose pose = rig.pose(new CreatureRig.Motion(phase, phase, 0.2 * Math.sin(phase * 6), 1), CreatureRig.FLAT);
        for (OrientedBox box : BodyMesher.build(g, LookPreview.PARTS, rig, pose)) {
            int rgb = switch (box.paint()) {
                case BASE -> paint.base();
                case ACCENT -> paint.accent();
                case DETAIL -> paint.detail();
                case WHITE -> 0xF2EFE6;
            };
            StringBuilder sb = new StringBuilder();
            sb.append(name).append(',').append(kind).append(',').append(height).append(',').append(rgb);
            for (int i = 0; i < 8; i++) {
                Vec3 c = box.corner(i);
                sb.append(String.format(Locale.ROOT, ",%.4f,%.4f,%.4f", c.x(), c.y(), c.z()));
            }
            System.out.println(sb);
        }
    }
}

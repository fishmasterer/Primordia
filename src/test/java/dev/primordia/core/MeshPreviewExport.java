package dev.primordia.core;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;

import java.util.List;
import java.util.Locale;

/** Dumps the box meshes of a few test creatures over one walk cycle, for tools/preview_mesh.py. */
public final class MeshPreviewExport {
    public static void main(String[] args) {
        int frames = Integer.parseInt(args.length > 0 ? args[0] : "48");
        Object[][] bodies = {
                {"Gravelback", CoreTests.decorated(), new Paint(0x6B5A3E, 0xC9A227, 0x2E2A24, "")},
                {"Strider", CoreTests.genome(List.of(
                        CoreTests.place("primordia:leg_fast", 0.45, 90, 1.2, true),
                        CoreTests.place("primordia:mouth_crusher", 1.0, 0, 0.8, false),
                        CoreTests.place("primordia:eyes_basic", 0.9, 35, 1.2, true),
                        CoreTests.place("primordia:fin_tail", 0.0, 0, 0.8, false))),
                        new Paint(0x3E6B5A, 0xE0D8B0, 0x1E2A24, "")},
                {"Skitter", CoreTests.genome(List.of(
                        CoreTests.place("primordia:leg_stout", 0.1, 90, 0.8, true),
                        CoreTests.place("primordia:leg_stout", 0.5, 90, 0.8, true),
                        CoreTests.place("primordia:leg_stout", 0.9, 90, 0.8, true),
                        CoreTests.place("primordia:mouth_crusher", 1.0, 0, 0.9, false),
                        CoreTests.place("primordia:spikes_back", 0.35, 0, 0.7, false),
                        CoreTests.place("primordia:eyes_basic", 0.95, 50, 1.0, true))),
                        new Paint(0x3A3460, 0xA040C0, 0x15131F, "")},
        };
        System.out.println("body,frame,paint,rgb,c0x,c0y,c0z,c1x,c1y,c1z,c2x,c2y,c2z,c3x,c3y,c3z,c4x,c4y,c4z,c5x,c5y,c5z,c6x,c6y,c6z,c7x,c7y,c7z");
        for (Object[] b : bodies) {
            Genome g = (Genome) b[1];
            Paint paint = (Paint) b[2];
            CreatureRig rig = new CreatureRig(g, CoreTests.PARTS);
            for (int f = 0; f < frames; f++) {
                double phase = (double) f / frames;
                // A gentle left turn halfway through shows the spine bend.
                double bend = 0.35 * Math.sin(2 * Math.PI * phase);
                CreatureRig.Pose pose = rig.pose(new CreatureRig.Motion(phase, phase, bend, 1), CreatureRig.FLAT);
                for (OrientedBox box : BodyMesher.build(g, CoreTests.PARTS, rig, pose)) {
                    int rgb = switch (box.paint()) {
                        case BASE -> paint.base();
                        case ACCENT -> paint.accent();
                        case DETAIL -> paint.detail();
                        case WHITE -> 0xF2EFE6;
                    };
                    StringBuilder sb = new StringBuilder();
                    sb.append(b[0]).append(',').append(f).append(',').append(box.paint()).append(',').append(rgb);
                    for (int i = 0; i < 8; i++) {
                        Vec3 c = box.corner(i);
                        sb.append(String.format(Locale.ROOT, ",%.4f,%.4f,%.4f", c.x(), c.y(), c.z()));
                    }
                    System.out.println(sb);
                }
            }
        }
    }
}

package dev.primordia.core;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;

import java.io.IOException;

/**
 * How feet and bodies move: rows of moments from the side. Each leg walking and running, one starting and stopping, one backing away.
 *
 * <p>Usage: ./gradlew treadPreview -Pout=/tmp/tread.png
 */
public final class TreadPreview {
    private TreadPreview() {}

    private record Row(String leg, double speed, boolean starts) {}

    public static void main(String[] args) throws IOException {
        Row[] rows = {new Row("leg_stout", 0.1, false), new Row("leg_fast", 0.3, false), new Row("leg_strider", 0.12, false), new Row("leg_paddle", 0.1, false),
                new Row("leg_fast", -0.1, false), new Row("leg_stout", 0.25, true)};
        int cols = 8, tw = 300, th = 240;
        LookPreview r = new LookPreview(tw * cols, th * rows.length);
        Paint paint = new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes");
        for (int y = 0; y < rows.length; y++) {
            Genome g = LocomotionSheet.body(LocomotionSheet.legs(rows[y].leg()), paint);
            CreatureRig rig = new CreatureRig(g, LookPreview.PARTS);
            CreatureLook look = CreatureLook.build(g, LookPreview.PARTS, rig, LookPreview.classpathArt());
            RigAnimator a = new RigAnimator();
            for (int t = 0, x = 0; x < cols; t++) {
                double v = !rows[y].starts() ? rows[y].speed() : t >= 4 && t < 34 ? rows[y].speed() : 0;
                a.tick(rig.plan(), g.spineLength(), new RigAnimator.Move(0, v, 0, true, 0, 1, false, false, false, 0));
                boolean take = rows[y].starts() ? t == 3 || t == 6 || t == 8 || t == 12 || t == 30 || t == 36 || t == 38 || t == 44 : t >= 40 && (t - 40) % 2 == 0;
                if (!take) continue;
                LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.45, 0), 95, 6, 3.6, x * tw, y * th, tw, th);
                r.clear(0x9CC7F0, 0xD7E8F7, c);
                r.ground(c);
                r.creature(c, g, look, a.motion(1), 0, FaceInput.NONE);
                x++;
            }
        }
        r.save(args.length > 0 ? args[0] : "tread.png");
    }
}

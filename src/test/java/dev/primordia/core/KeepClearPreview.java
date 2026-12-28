package dev.primordia.core;

import dev.primordia.core.anim.KeepClear;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.io.IOException;
import java.util.List;

/**
 * Bodies beside a ledge, a wall and on a hillside: right in their place above, and where {@link KeepClear} has them drawn below.
 *
 * <p>Usage: java -cp ... dev.primordia.core.KeepClearPreview out.png
 */
public final class KeepClearPreview {
    /** A corner of a block, seen from the body: the preview draws in the body's own frame. */
    private static Vec3 seen(double wx, double y, double wz, double yaw) {
        double c = Math.cos(Math.toRadians(yaw)), s = Math.sin(Math.toRadians(yaw));
        return new Vec3(-wx * c - wz * s, y, -wx * s + wz * c);
    }

    private static void blocks(LookPreview r, LookPreview.Cam c, List<double[]> solid, double yaw) {
        for (double[] b : solid) {
            double x0 = Math.max(b[0], -3), x1 = Math.min(b[3], 3), z0 = Math.max(b[2], -3), z1 = Math.min(b[5], 3);
            for (double x = x0; x < x1 - 1e-9; x = Math.min(x1, Math.floor(x + 1 + 1e-9))) for (double z = z0; z < z1 - 1e-9; z = Math.min(z1, Math.floor(z + 1 + 1e-9))) {
                double ex = Math.min(x1, Math.floor(x + 1 + 1e-9)), ez = Math.min(z1, Math.floor(z + 1 + 1e-9));
                r.quad(c, new Vec3[]{seen(x, b[4], z, yaw), seen(ex, b[4], z, yaw), seen(ex, b[4], ez, yaw), seen(x, b[4], ez, yaw)}, null, null,
                        ((int) Math.floor(x) + (int) Math.floor(z) & 1) == 0 ? 0x6FA048 : 0x679843, 1, false);
            }
            for (double z = z0; z < z1; z++) for (double y = b[1]; y < b[4]; y++) for (double x : new double[]{x0, x1})
                r.quad(c, new Vec3[]{seen(x, y, z, yaw), seen(x, y, z + 1, yaw), seen(x, y + 1, z + 1, yaw), seen(x, y + 1, z, yaw)}, null, null,
                        ((int) (z + 9) + (int) (y + 9) & 1) == 0 ? 0x86603F : 0x7C5838, 1, false);
        }
    }

    public static void main(String[] args) throws IOException {
        List<KeepClearTests.Body> bodies = KeepClearTests.wild();
        KeepClearTests.Place[] places = {KeepClearTests.HILL, KeepClearTests.LEDGE, KeepClearTests.WALL};
        int[] who = {4, 20, 7}, yaw = {225, 270, 315};
        int w = 560, h = 420;
        LookPreview r = new LookPreview(w * 3, h * 2);
        for (int i = 0; i < 3; i++) for (int row = 0; row < 2; row++) {
            KeepClearTests.Body b = bodies.get(who[i]);
            List<double[]> solid = places[i].at(b.width());
            double[] off = row == 0 ? new double[2] : new KeepClear().best(b.outline(), KeepClearTests.blocks(b, solid), yaw[i], 1, b.width());
            Vec3 wall = seen(1, 0, 0, yaw[i]); // looked at from the open side, a little along it
            LookPreview.Cam c = LookPreview.Cam.orbit(new Vec3(0, 0.6, 0), Math.toDegrees(Math.atan2(wall.x(), wall.z())) + 50, 30, 9, i * w, row * h, w, h);
            r.clear(0x9CC7F0, 0xD7E8F7, c);
            blocks(r, c, solid, yaw[i]);
            Vec3 at = seen(off[0], 0, off[1], yaw[i]);
            for (OrientedBox o : KeepClearTests.drawn(b, solid, yaw[i], off))
                r.box(c, new OrientedBox(o.center().add(at), o.ax(), o.ay(), o.az(), o.hx(), o.hy(), o.hz(), o.paint(), o.skin()), b.look().atlas(), 0, false);
        }
        r.save(args[0]);
    }
}

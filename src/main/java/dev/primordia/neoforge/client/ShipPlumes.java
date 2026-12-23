package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.Plume;
import dev.primordia.core.voyage.ship.ShipAnim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws engines' burns as plumes ({@link Plume}): each flame box of a module becomes a cone of added light, white at the
 * nozzle, the engine's colour along it and fading at the tail, with a brighter, narrower core inside, wavering as it burns
 * and pinched into rings on a boost.
 */
final class ShipPlumes {
    private ShipPlumes() {}

    static void draw(List<ShipMesh.Face> flames, ShipAnim.Moment at, Matrix4f pose) {
        // The faces of one box on one engine burn as one plume.
        Map<String, List<ShipMesh.Face>> boxes = new LinkedHashMap<>();
        for (ShipMesh.Face f : flames) {
            ShipAnim.Motion grow = stretch(f);
            if (grow == null) continue;
            boxes.computeIfAbsent(f.box().hashCode() + ":" + grow.at()[0] + ":" + grow.at()[1] + ":" + grow.at()[2], k -> new ArrayList<>()).add(f);
        }
        if (boxes.isEmpty()) return;
        VertexConsumer vc = Minecraft.getInstance().renderBuffers().bufferSource().getBuffer(RenderType.lightning());
        int seed = 0;
        for (List<ShipMesh.Face> box : boxes.values()) {
            ShipMesh.Face first = box.get(0);
            ShipAnim.Motion grow = stretch(first);
            float bright = at.bright(first.motions());
            if (bright < 0.02f) continue;
            List<float[]> corners = new ArrayList<>();
            for (ShipMesh.Face f : box) for (float[] c0 : f.corners()) {
                float[] c = c0.clone();
                at.place(f.motions(), c);
                corners.add(c);
            }
            Plume p = Plume.of(corners, grow.at(), grow.way());
            if (p.length() < 0.5f) continue;
            double boost = grow.on() == ShipAnim.On.BOOST ? 1 : at.get(ShipAnim.On.BOOST) * 0.5;
            cone(vc, pose, p, 1, 1, bright * 0.65, boost, at.time(), seed);
            cone(vc, pose, p, 0.45, 0.6, bright, boost, at.time(), seed + 7);
            seed += 3;
        }
    }

    private static ShipAnim.Motion stretch(ShipMesh.Face f) {
        for (ShipAnim.Motion m : f.motions()) if (m.does() == ShipAnim.Does.STRETCH) return m;
        return null;
    }

    /** One layer: {@code wide} and {@code longer} its share of the plume's width and length. */
    private static void cone(VertexConsumer vc, Matrix4f pose, Plume p, double wide, double longer, double alpha, double boost, double time, int seed) {
        float[] w = p.way();
        // Two ways across the burn.
        float[] u = Math.abs(w[1]) < 0.9f ? cross(w, new float[]{0, 1, 0}) : cross(w, new float[]{1, 0, 0}), v = cross(w, u);
        int n = Plume.RINGS, m = Plume.SIDES;
        float[][][] ring = new float[n + 1][m + 1][];
        int[] colour = new int[n + 1];
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, r = p.radius() * wide * Plume.width(t, boost, time, seed), along = p.length() * longer * t;
            int a = (int) (255 * Math.max(0, Math.min(1, alpha * Plume.light(t, boost))));
            colour[i] = a << 24 | Plume.colour(t, boost);
            for (int j = 0; j <= m; j++) {
                double ang = j * Math.PI * 2 / m;
                float cu = (float) (Math.cos(ang) * r), cv = (float) (Math.sin(ang) * r);
                ring[i][j] = new float[]{(p.base()[0] + w[0] * (float) along + u[0] * cu + v[0] * cv) / 16f,
                        (p.base()[1] + w[1] * (float) along + u[1] * cu + v[1] * cv) / 16f, (p.base()[2] + w[2] * (float) along + u[2] * cu + v[2] * cv) / 16f};
            }
        }
        for (int i = 0; i < n; i++) for (int j = 0; j < m; j++) {
            float[] a = ring[i][j], b = ring[i][j + 1], c = ring[i + 1][j + 1], d = ring[i + 1][j];
            // Both ways round: it is seen from inside and out, and the light adds up like a body of flame.
            quad(vc, pose, a, b, c, d, colour[i], colour[i], colour[i + 1], colour[i + 1]);
            quad(vc, pose, d, c, b, a, colour[i + 1], colour[i + 1], colour[i], colour[i]);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f pose, float[] a, float[] b, float[] c, float[] d, int ca, int cb, int cc, int cd) {
        vc.addVertex(pose, a[0], a[1], a[2]).setColor(ca);
        vc.addVertex(pose, b[0], b[1], b[2]).setColor(cb);
        vc.addVertex(pose, c[0], c[1], c[2]).setColor(cc);
        vc.addVertex(pose, d[0], d[1], d[2]).setColor(cd);
    }

    private static float[] cross(float[] a, float[] b) {
        float[] c = {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
        float l = (float) Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]);
        return l < 1e-6f ? new float[]{1, 0, 0} : new float[]{c[0] / l, c[1] / l, c[2] / l};
    }
}

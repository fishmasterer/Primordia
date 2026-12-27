package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipJob;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** A ship in the dry dock: as much of it as is built, and the arm that puts the next module on, which swings from one to the next. */
final class DryDockArm {
    private DryDockArm() {}

    static final ResourceLocation METAL = ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
    /** Where each arm's hook hangs now, eased toward the module it works on: x, y, z and when that was. */
    private static final Map<Object, double[]> HOOKS = new WeakHashMap<>();
    private static final float ARM = 0.18f;
    /** The colour the arm's iron is painted. */
    static final int BRASS = 0xFFE0A83A;

    static void draw(ShipEntity s, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int paint) {
        draw(s, s.work(), s.shown(), s.design(), s.ramp(partial), pose, buffers, light, overlay, paint);
    }

    /** {@code whose} is what this arm belongs to, {@code design} the ship whose place on the pad it is, and {@code shown} as much of it as stands. */
    static void draw(Object whose, ShipJob job, ShipLayout shown, ShipLayout design, float ramp, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int paint) {
        ShipMesh.Model whole = ShipMesh.model(design);
        // A part built ship keeps its place: its own middle moves with every module.
        float[] at = whole.origin(), now = ShipMesh.model(shown).origin();
        if (!shown.modules().isEmpty()) {
            pose.pushPose();
            pose.translate((at[0] - now[0]) / 16f, (at[1] - now[1]) / 16f, (at[2] - now[2]) / 16f);
            ShipClient.ShipRenderer.draw(shown, pose, buffers, light, overlay, paint, 0, ramp);
            pose.popPose();
        }
        List<ShipJob.Step> steps = job.steps();
        ShipJob.Step next = steps.isEmpty() ? null : steps.get(Math.min(job.done(), steps.size() - 1));
        double[] to = next == null || next.module() == null ? new double[]{0, whole.frame().high(), 0} : ShipMesh.middle(design, next.module());
        arm(whose, to, (float) whole.frame().hw() + 1.2f, (float) whole.frame().high() + 1.6f, pose, buffers.getBuffer(RenderType.entitySolid(METAL)), light);
    }

    /** The arm of {@code whose} on a post {@code side} blocks from the middle and {@code top} high, its hook on the way to a place. */
    static void arm(Object whose, double[] to, float side, float top, PoseStack pose, VertexConsumer vc, int light) {
        double millis = net.minecraft.Util.getMillis();
        double[] hook = HOOKS.computeIfAbsent(whose, k -> new double[]{to[0], to[1], to[2], millis});
        double ease = 1 - Math.exp(-(millis - hook[3]) / 250);
        for (int k = 0; k < 3; k++) hook[k] += (to[k] - hook[k]) * ease;
        hook[3] = millis;

        box(vc, pose, side - 0.45f, 0, -0.45f, side + 0.45f, 0.3f, 0.45f, light, BRASS);
        box(vc, pose, side - ARM, 0.3f, -ARM, side + ARM, top + ARM, ARM, light, BRASS);
        // The boom turns about the post's top, and the cable hangs from its end.
        double dx = hook[0] - side, dz = hook[2];
        float reach = (float) Math.max(0.5, Math.hypot(dx, dz)), down = (float) Math.min(top - 0.2, Math.max(0.6, hook[1] + 0.6));
        pose.pushPose();
        pose.translate(side, 0, 0);
        pose.mulPose(com.mojang.math.Axis.YP.rotation((float) Math.atan2(-dz, dx)));
        box(vc, pose, -0.7f, top - ARM, -ARM, reach + ARM, top + ARM, ARM, light, BRASS);
        box(vc, pose, reach - 0.04f, down, -0.04f, reach + 0.04f, top, 0.04f, light, BRASS);
        box(vc, pose, reach - 0.22f, down - 0.2f, -0.22f, reach + 0.22f, down, 0.22f, light, BRASS);
        pose.popPose();
    }

    /** A box in a block's texture, its texture a block to a block. */
    static void box(VertexConsumer vc, PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1, int light, int colour) {
        float[][][] faces = {
                {{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {0, 1, 0}}, {{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {0, -1, 0}},
                {{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {0, 0, 1}}, {{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {0, 0, -1}},
                {{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {1, 0, 0}}, {{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {-1, 0, 0}}};
        PoseStack.Pose last = pose.last();
        for (float[][] f : faces) for (int k = 0; k < 4; k++) {
            float[] c = f[k], n = f[4];
            // Seen along the face: two of the three directions.
            float u = n[0] != 0 ? c[2] - z0 : c[0] - x0, v = n[1] != 0 ? c[2] - z0 : c[1] - y0;
            vc.addVertex(last, c[0], c[1], c[2]).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(last, n[0], n[1], n[2]);
        }
    }
}

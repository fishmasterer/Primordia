package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.neoforge.client.CreatureRenderer;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/** Mud, dust, snow and scratches, drawn over a body in its own pixels. */
final class Coat {
    private Coat() {}

    /** How much of the coat a corner of a face has. {@code up}: how much the face looks up, from -1 to 1. */
    interface Cover {
        float at(double y, double up, double boxY);

        /** Whether a box between these heights may have any. */
        default boolean reaches(double low, double high) { return true; }
    }

    static final int MUD = 0x4A3526, SNOW = 0xF4F8FC, CUT = 0x7A1218;

    /** From the ground up to {@code height}, thinning out over its last third. */
    static Cover below(double height, double most) {
        double soft = Math.max(0.04, height * 0.35);
        return new Cover() {
            @Override
            public float at(double y, double up, double boxY) { return (float) (most * Mth.clamp((height - y) / soft, 0, 1)); }

            @Override
            public boolean reaches(double low, double high) { return low < height; }
        };
    }

    /** On what looks up, over {@code height}. */
    static Cover above(double height, double most) {
        return new Cover() {
            @Override
            public float at(double y, double up, double boxY) { return boxY < height || up < 0.55 ? 0 : (float) (most * Mth.clamp((up - 0.55) / 0.2, 0, 1)); }

            @Override
            public boolean reaches(double low, double high) { return low + high > 2 * height; }
        };
    }

    /** All bodies' coats, kept until every body is drawn: a change of buffers for each body would cost more than the coats do. */
    private static MultiBufferSource.BufferSource own;

    private static final java.util.function.Supplier<RenderType> SHINE = () -> RenderType.eyes(GroundTypes.plain());

    private static MultiBufferSource.BufferSource own() {
        if (own == null) {
            var kept = new Object2ObjectLinkedOpenHashMap<RenderType, ByteBufferBuilder>();
            for (var p : List.of(GroundTypes.grime(), GroundTypes.scratches())) kept.put(GroundTypes.COAT.apply(p), new ByteBufferBuilder(1 << 16));
            kept.put(SHINE.get(), new ByteBufferBuilder(1 << 12));
            own = MultiBufferSource.immediateWithBuffers(kept, new ByteBufferBuilder(256));
        }
        return own;
    }

    /** An eye's pupil lit up from within, in a colour that is added to what is there. */
    static void shine(OrientedBox eye, List<LivingSkin.Spot> pupil, PoseStack.Pose pose, int colour) {
        VertexConsumer vc = own().getBuffer(SHINE.get());
        for (LivingSkin.Spot s : pupil) CreatureRenderer.eyePixel(vc, pose, eye, s, 0.5f, 0.5f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, colour);
    }

    /** Draws what was put on this frame's bodies. */
    static void flush() { if (own != null) own.endBatch(); }

    /** Puts a coat on a body, to be drawn at {@link #flush}. */
    static void draw(List<OrientedBox> boxes, int count, PoseStack.Pose pose, net.minecraft.resources.ResourceLocation picture,
                     int rgb, int light, int overlay, Cover cover) {
        VertexConsumer vc = own().getBuffer(GroundTypes.COAT.apply(picture));
        // Where the camera is in the body's own space: only what faces it needs a coat.
        Vector3f eye = pose.pose().invert(new Matrix4f()).transformPosition(new Vector3f());
        Vec3[] corners = new Vec3[8];
        float[] a = new float[4];
        for (int b = 0; b < count; b++) {
            OrientedBox box = boxes.get(b);
            double cy = box.center().y(), tall = Math.abs(box.ax().y()) * box.hx() + Math.abs(box.ay().y()) * box.hy() + Math.abs(box.az().y()) * box.hz();
            if (!cover.reaches(cy - tall, cy + tall)) continue;
            boolean any = false;
            for (int f = 0; f < 6; f++) {
                if (box.skin() != null && box.skin().bare(f)) continue;
                Vec3 n = box.faceNormal(f);
                Vec3 c0 = box.center();
                double out = f < 2 ? box.hx() : f < 4 ? box.hy() : box.hz();
                if ((eye.x - c0.x()) * n.x() + (eye.y - c0.y()) * n.y() + (eye.z - c0.z()) * n.z() <= out) continue;
                int[] idx = OrientedBox.FACES.get(f);
                float most = 0;
                for (int k = 0; k < 4; k++) {
                    int c = idx[k];
                    double y = cy + ((c & 1) != 0 ? 1 : -1) * box.ax().y() * box.hx() + ((c & 2) != 0 ? 1 : -1) * box.ay().y() * box.hy() + ((c & 4) != 0 ? 1 : -1) * box.az().y() * box.hz();
                    most = Math.max(most, a[k] = cover.at(y, n.y(), cy));
                }
                if (most < 0.02f) continue;
                if (!any) {
                    for (int i = 0; i < 8; i++) corners[i] = box.corner(i);
                    any = true;
                }
                for (int k = 0; k < 4; k++) {
                    int c = idx[k], sx = (c & 1) != 0 ? 1 : -1, sy = (c & 2) != 0 ? 1 : -1, sz = (c & 4) != 0 ? 1 : -1;
                    float u, v;
                    if (box.skin() != null) {
                        float[] uv = box.skin().corner(f, sx, sy, sz);
                        u = uv[0];
                        v = uv[1];
                    } else { // no picture of its own: as many pixels as it is big
                        u = (float) ((f < 2 ? sz * box.hz() : sx * box.hx()) * 16) + b * 7;
                        v = (float) ((f == 2 || f == 3 ? sz * box.hz() : sy * box.hy()) * 16) + b * 5;
                    }
                    Vec3 p = corners[c];
                    vc.addVertex(pose, (float) p.x(), (float) p.y(), (float) p.z()).setColor((int) (a[k] * 255) << 24 | rgb)
                            .setUv(u / GroundTypes.REPEAT, v / GroundTypes.REPEAT).setOverlay(overlay).setLight(light)
                            .setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
                }
            }
        }
    }
}

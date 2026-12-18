package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Small 3D pictures of parts for the editor's part list: each part alone, as it would sit on your body, in your
 * colours, turned three-quarters toward you. Plain painted boxes (no art atlas), built once per part and paint.
 */
final class PartThumbs {
    record Thumb(List<OrientedBox> boxes, Genome genome, Vec3 centre, double size) {}

    private final Map<String, Thumb> cache = new HashMap<>();
    private Paint paintFor;

    /** The picture of {@code def} in {@code body}'s paint, or null if it can't be built. */
    Thumb get(PartDefinition def, Genome body) {
        if (!body.paint().equals(paintFor)) {
            cache.clear();
            paintFor = body.paint();
        }
        return cache.computeIfAbsent(def.id(), id -> make(def, body));
    }

    private static Thumb make(PartDefinition def, Genome body) {
        try {
            Genome g = body.withParts(List.of(GenomeEdits.defaultPlacement(def, body)));
            CreatureRig rig = new CreatureRig(g, PartDataLoader.INSTANCE);
            CreatureRig.Pose pose = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT);
            List<OrientedBox> all = BodyMesher.build(g, PartDataLoader.INSTANCE, rig, pose);
            int body0 = Math.min(pose.spine().size() - 1, all.size());
            List<OrientedBox> part = all.size() > body0 ? all.subList(body0, all.size()) : all;
            double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, max = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (OrientedBox b : part) {
                for (int i = 0; i < 8; i++) {
                    Vec3 c = b.corner(i);
                    min[0] = Math.min(min[0], c.x()); min[1] = Math.min(min[1], c.y()); min[2] = Math.min(min[2], c.z());
                    max[0] = Math.max(max[0], c.x()); max[1] = Math.max(max[1], c.y()); max[2] = Math.max(max[2], c.z());
                }
            }
            Vec3 lo = new Vec3(min[0], min[1], min[2]), hi = new Vec3(max[0], max[1], max[2]);
            return new Thumb(List.copyOf(part), g, lo.add(hi).scale(0.5), Math.max(0.05, hi.sub(lo).length()));
        } catch (RuntimeException e) {
            return null; // a part that can't be built alone just has no picture
        }
    }

    /** Draws {@code t} centred on (cx, cy), fitting a {@code px}-pixel square. */
    static void draw(GuiGraphics g, Thumb t, int cx, int cy, int px) {
        if (t == null) return;
        float s = (float) (px / t.size());
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 150);
        ps.scale(s, s, -s);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-20));
        ps.mulPose(Axis.YP.rotationDegrees(210));
        ps.scale(-1, 1, 1);
        ps.translate(-t.centre().x(), -t.centre().y(), -t.centre().z());
        Lighting.setupForEntityInInventory();
        var vc = g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(CreatureRenderer.SKIN));
        PoseStack.Pose last = ps.last();
        for (OrientedBox b : t.boxes()) {
            CreatureRenderer.drawBox(vc, last, b, 0xFF000000 | CreatureRenderer.colour(t.genome(), b.paint()), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }
}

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
    record Thumb(List<OrientedBox> boxes, Genome genome, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, Vec3 centre, double size) {}

    private final Map<String, Thumb> cache = new HashMap<>();
    private Genome bareFor;

    /** The picture of {@code def} in {@code body}'s paint, or null if it can't be built. */
    Thumb get(PartDefinition def, Genome body) {
        // Rebuilt when the body's shape or paint changes (its parts don't matter: each picture has only its own).
        Genome bare = body.withParts(List.of());
        if (!bare.equals(bareFor)) {
            cache.clear();
            bareFor = bare;
        }
        if (!cache.containsKey(def.id())) cache.put(def.id(), make(def, body)); // a part with no picture stays null
        return cache.get(def.id());
    }

    private static Thumb make(PartDefinition def, Genome body) {
        try {
            // Built the way the editor builds the creature (same look, art and placement), keeping only the part's boxes.
            Genome g = GenomeEdits.addPart(body.withParts(List.of()), def);
            if (g.parts().isEmpty()) return null;
            CreatureRig rig = new CreatureRig(g, PartDataLoader.INSTANCE);
            CreatureRig.Pose pose = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT);
            var look = dev.primordia.neoforge.client.look.CreatureLooks.get(g, rig);
            List<OrientedBox> all = BodyMesher.build(g, PartDataLoader.INSTANCE, rig, pose, null, 0, look.look(),
                    dev.primordia.core.look.FaceInput.NONE);
            int body0 = Math.min(all.size(), look.look() != null ? look.look().bodyBoxes() : pose.spine().size() - 1);
            List<OrientedBox> part = all.subList(body0, all.size());
            if (part.isEmpty()) return null;
            double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, max = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            for (OrientedBox b : part) {
                for (int i = 0; i < 8; i++) {
                    Vec3 c = b.corner(i);
                    min[0] = Math.min(min[0], c.x()); min[1] = Math.min(min[1], c.y()); min[2] = Math.min(min[2], c.z());
                    max[0] = Math.max(max[0], c.x()); max[1] = Math.max(max[1], c.y()); max[2] = Math.max(max[2], c.z());
                }
            }
            Vec3 lo = new Vec3(min[0], min[1], min[2]), hi = new Vec3(max[0], max[1], max[2]);
            return new Thumb(List.copyOf(part), g, look, lo.add(hi).scale(0.5), Math.max(0.05, hi.sub(lo).length()));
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
        CreatureRenderer.drawLook(t.boxes(), t.genome(), t.look(), ps.last(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
    }
}

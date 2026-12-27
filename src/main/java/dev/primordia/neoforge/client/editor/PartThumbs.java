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
import dev.primordia.neoforge.client.ui.Pictures;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.List;

/**
 * Small 3D pictures of parts for the editor's part list: each part alone, as it would sit on your body, in your
 * colours, turned three-quarters toward you. Each is built and drawn once ({@link Pictures}), and again when the body has changed.
 */
public final class PartThumbs {
    private record Thumb(List<OrientedBox> boxes, Genome genome, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, Vec3 centre, double size) {}

    private final Pictures pictures = new Pictures();

    /** Once a frame, before the list is drawn. The body's own parts don't matter: each picture has only its own. */
    public void frame(GuiGraphics g, Genome body) {
        pictures.frame(g, body.withParts(List.of()));
    }

    /** Draws the picture of {@code def} on {@code body}, in a square of {@code px} centred on (cx, cy). */
    public void draw(GuiGraphics g, PartDefinition def, Genome body, int cx, int cy, int px) {
        pictures.draw(g, def.id(), cx, cy, px, (to, x, y, size) -> paint(to, make(def, body), x, y, size));
    }

    /** Draws a whole body (null: the classic one) in the creature's colours and size, with a plain face to know it by. */
    void drawBody(GuiGraphics g, String bodyId, Genome creature, int cx, int cy, int px) {
        pictures.draw(g, "body " + bodyId, cx, cy, px, (to, x, y, size) -> {
            Genome plain = creature.withParts(List.of());
            for (String id : List.of("primordia:mouth_basic", "primordia:eyes_basic")) {
                var def = PartDataLoader.INSTANCE.get(id).orElse(null);
                if (def != null) plain = GenomeEdits.addPart(plain, def);
            }
            paint(to, make(dev.primordia.core.part.HomeBodies.wear(plain, bodyId, PartDataLoader.INSTANCE), true, false), x, y, size);
        });
    }

    public void close() {
        pictures.close();
    }

    private static Thumb make(PartDefinition def, Genome body) {
        try {
            // A whole body is drawn in place of the plain one, so its picture is all of it.
            boolean whole = dev.primordia.core.part.PartCategories.of(def) == dev.primordia.core.part.PartCategories.Category.KITS;
            // Built the way the editor builds the creature (same look, art and placement), keeping only the part's boxes.
            return make(GenomeEdits.addPart(body.withParts(List.of()), def), whole, dev.primordia.neoforge.client.look.CreatureLooks.sea(body));
        } catch (RuntimeException e) {
            return null; // a part that can't be built alone just has no picture
        }
    }

    /** A picture of all of a creature, or of only its parts. */
    private static Thumb make(Genome g, boolean whole, boolean sea) {
        try {
            if (g.parts().isEmpty()) return null;
            CreatureRig rig = new CreatureRig(g, PartDataLoader.INSTANCE);
            CreatureRig.Pose pose = rig.pose(new CreatureRig.Motion(0, 0, 0, 0), CreatureRig.FLAT);
            var look = dev.primordia.neoforge.client.look.CreatureLooks.get(g, rig, dev.primordia.core.look.TroopBody.NONE, sea);
            List<OrientedBox> all = BodyMesher.build(g, PartDataLoader.INSTANCE, rig, pose, null, 0, look.look(),
                    dev.primordia.core.look.FaceInput.NONE);
            int body0 = Math.min(all.size(), look.look() != null ? look.look().bodyBoxes() : pose.spine().size() - 1);
            List<OrientedBox> part = whole ? all : all.subList(body0, all.size());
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

    private static void paint(GuiGraphics g, Thumb t, int cx, int cy, int px) {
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

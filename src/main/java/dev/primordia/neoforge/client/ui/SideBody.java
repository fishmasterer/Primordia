package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.part.PartLookup;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Living bodies seen from the side on a line of the screen, and single parts of one: the display of a befriending and the pictures of the pop-ups. */
public final class SideBody {
    private SideBody() {}

    private static final PartLookup PARTS = WeaponLook.with(TroopParts.with(PartDataLoader.INSTANCE));

    /** How far a body reaches at rest: behind, ahead and up, in its own blocks. */
    public record Reach(double back, double front, double up) {}

    private static final Map<Genome, Reach> REACH = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Genome, Reach> e) { return size() > 12; }
    };

    public static Reach reach(Genome genome, CreatureRig rig) {
        return REACH.computeIfAbsent(genome, k -> {
            var rest = new CreatureRig.Motion(0, 0, 0, 0);
            double back = 0, front = 0, up = 0.1;
            for (OrientedBox b : BodyMesher.build(genome, PARTS, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0, CreatureLooks.get(genome, rig).look(), FaceInput.NONE))
                for (int i = 0; i < 8; i++) {
                    Vec3 p = b.corner(i);
                    back = Math.max(back, -p.z());
                    front = Math.max(front, p.z());
                    up = Math.max(up, p.y());
                }
            return new Reach(back, front, up);
        });
    }

    /** Draws a body with its feet at (x, y), {@code scale} to a block. {@code yaw}: 90 looks left and -90 right, and more than that turns it to whoever looks. */
    public static void draw(GuiGraphics g, Genome genome, CreatureRig rig, CreatureRig.Motion motion, FaceInput face, double x, double y, double scale, double yaw, boolean lies) {
        var look = CreatureLooks.get(genome, rig);
        List<OrientedBox> boxes = BodyMesher.build(genome, PARTS, rig, rig.pose(motion, CreatureRig.FLAT), motion, 0, look.look(), face);
        PoseStack ps = g.pose();
        ps.pushPose();
        stand(ps, x, y, scale, yaw);
        if (lies) {
            ps.translate(0, genome.maxRadius(), 0);
            ps.mulPose(Axis.ZP.rotationDegrees(80));
        }
        ps.scale(-1, 1, 1);
        boxes(g, boxes, genome, look);
        ps.popPose();
    }

    private static void stand(PoseStack ps, double x, double y, double scale, double yaw) {
        float s = (float) scale;
        ps.translate(x, y, 120);
        ps.scale(s, s, -s);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-6));
        ps.mulPose(Axis.YP.rotationDegrees((float) yaw)); // side on, turned a little to whoever looks
    }

    private static void boxes(GuiGraphics g, List<OrientedBox> boxes, Genome genome, CreatureLooks.Entry look) {
        g.flush();
        Lighting.setupForEntityInInventory();
        CreatureRenderer.drawLook(boxes, genome, look, g.pose().last(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
    }

    /** One part by itself, cut from a body that wears it. {@code size}: how much of a block it takes up, its longest way. */
    private record Cut(Genome genome, CreatureLooks.Entry look, List<OrientedBox> boxes, Vec3 middle, double size) {}

    private static String cutId = "", none = ""; // none: the last one with nothing to show, so it isn't looked for every frame
    private static Cut cut;

    /** Draws a part of a body with its middle at (x, y), {@code wide} at its longest. False if there is no such part. */
    public static boolean part(GuiGraphics g, Genome wearer, String id, double x, double y, double wide, double yaw) {
        var def = PARTS.get(id).orElse(null);
        if (def == null || id.equals(none)) return false;
        Genome genome = cut != null && cutId.equals(id) ? cut.genome : GenomeEdits.addPart(wearer, def);
        CreatureRig rig = CreaturePortrait.rig(genome);
        var look = CreatureLooks.get(genome, rig);
        if (look.look() == null) return false;
        if (cut == null || !cutId.equals(id) || cut.look != look) {
            var rest = new CreatureRig.Motion(0, 0, 0, 0);
            var mesh = look.look().mesh(PARTS, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0, FaceInput.NONE);
            List<OrientedBox> own = new ArrayList<>();
            double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
            for (int i = 0; i < mesh.boxes().size() && i < mesh.owners().size(); i++) {
                if (mesh.owners().get(i) != genome.parts().size() - 1) continue;
                OrientedBox b = mesh.boxes().get(i);
                own.add(b);
                for (int c = 0; c < 8; c++) {
                    Vec3 p = b.corner(c);
                    double[] at = {p.x(), p.y(), p.z()};
                    for (int k = 0; k < 3; k++) {
                        lo[k] = Math.min(lo[k], at[k]);
                        hi[k] = Math.max(hi[k], at[k]);
                    }
                }
            }
            if (own.isEmpty()) {
                none = id;
                return false;
            }
            cutId = id;
            cut = new Cut(genome, look, own, new Vec3((lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2),
                    Math.max(0.05, Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2]))));
        }
        g.pose().pushPose();
        stand(g.pose(), x, y, wide / cut.size, yaw);
        g.pose().scale(-1, 1, 1);
        g.pose().translate(-cut.middle.x(), -cut.middle.y(), -cut.middle.z());
        boxes(g, cut.boxes, cut.genome, cut.look);
        g.pose().popPose();
        return true;
    }

    /** Draws boxes cut from a body, such as its head alone, with their {@code joint} at (x, y). */
    static void cut(GuiGraphics g, List<OrientedBox> boxes, Genome genome, CreatureLooks.Entry look, Vec3 joint, double x, double y, double scale, double yaw) {
        g.pose().pushPose();
        stand(g.pose(), x, y, scale, yaw);
        g.pose().scale(-1, 1, 1);
        g.pose().translate(-joint.x(), -joint.y(), -joint.z());
        boxes(g, boxes, genome, look);
        g.pose().popPose();
    }

    public static void clear() {
        REACH.clear();
        cut = null;
        cutId = none = "";
    }
}

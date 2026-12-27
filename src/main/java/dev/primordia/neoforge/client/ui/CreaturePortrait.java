package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.TroopParts;
import dev.primordia.core.part.PartLookup;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Draws a live, idling creature in a GUI rectangle: the species card portrait and the HUD pack roster. */
public final class CreaturePortrait {
    private CreaturePortrait() {}

    private static final Map<Genome, CreatureRig> RIGS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Genome, CreatureRig> e) {
            return size() > 40; // the journal's grids show up to 17 bodies at once
        }
    };

    static CreatureRig rig(Genome genome) {
        return RIGS.computeIfAbsent(genome, g -> new CreatureRig(g, PartDataLoader.INSTANCE));
    }

    /** The yaw for a three-quarter front view, head to the right: the same angle the editor opens at. */
    public static final float FRONT = 210;

    /**
     * Draws {@code genome} standing in the box, turned {@code yaw} degrees (same convention as the editor preview;
     * use {@link #FRONT} for portraits), tipped {@code pitch} degrees down, with a floor disc under its feet when {@code floor} is set.
     */
    public static void draw(GuiGraphics g, Genome genome, int x0, int y0, int x1, int y1, float yaw, float pitch,
                            boolean floor, FaceInput face) {
        draw(g, genome, rig(genome), TroopBody.NONE, x0, y0, x1, y1, yaw, pitch, floor, face);
    }

    private static final PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(TroopParts.with(PartDataLoader.INSTANCE));

    /** The same for a body drawn as a troop's is. */
    public static void draw(GuiGraphics g, Genome genome, CreatureRig rig, TroopBody body, int x0, int y0, int x1, int y1, float yaw, float pitch,
                            boolean floor, FaceInput face) {
        double time = Util.getNanos() / 1e9;
        CreatureRig.Motion motion = new CreatureRig.Motion(0, time, 0, 0);
        CreatureRig.Pose pose = rig.pose(motion, CreatureRig.FLAT);
        var look = CreatureLooks.get(genome, rig, body);
        List<OrientedBox> boxes = BodyMesher.build(genome, PARTS, rig, pose, motion, 0, look.look(), face);

        double size = Math.max(genome.spineLength() + 0.6, Math.max(rig.bodyHeight() + genome.maxRadius() * 2, rig.longNeck() ? rig.top() + 0.2 : 0) + 0.4);
        float scale = (float) (Math.min(x1 - x0, y1 - y0) * 0.85 / size);
        int cx = (x0 + x1) / 2;
        // Stand the feet a little above the bottom edge so the floor disc shows.
        float feetY = y1 - (y1 - y0) * 0.12f;
        if (floor) {
            int dw = Math.min(x1 - x0 - 4, (int) (scale * genome.spineLength() * 1.1 + 12));
            int dh = Math.max(4, dw / 4);
            g.blitSprite(Tidepool.sprite("floor_disc"), cx - dw / 2, (int) feetY - dh / 2, dw, dh);
        }

        g.enableScissor(x0, y0, x1, y1);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, feetY, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        Lighting.setupForEntityInInventory();
        var buffers = g.bufferSource();
        CreatureRenderer.drawLook(boxes, genome, look, ps.last(), buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
        g.disableScissor();
    }
}

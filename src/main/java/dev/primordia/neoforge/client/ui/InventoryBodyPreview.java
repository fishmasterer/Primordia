package dev.primordia.neoforge.client.ui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.PreviewFit;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ClientForms;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * The inventory's player preview for a creature body. Vanilla sizes that box for a 1.8 block human (30 px a block,
 * turned about half the hitbox height), which crops or loses most creature shapes; this fits the body by the real
 * corners of its parts instead, whole and centred, and still turns it after the mouse the way vanilla does.
 */
public final class InventoryBodyPreview {
    private InventoryBodyPreview() {}

    /** Base view: the three-quarter front the portraits use, looked at a little from above. */
    static final float YAW = CreaturePortrait.FRONT, PITCH = 10;
    /**
     * How far the body turns and tips after the mouse at most. Vanilla turns a human up to 31 degrees, but a long body
     * turned that far side-on no longer fits the narrow box at a useful size, so the body turns less and the eyes and
     * head make up the rest.
     */
    static final float YAW_SWING = 15, PITCH_SWING = 10;
    /** Vanilla's mouse angle, atan(d / 40), tops out at pi/2. */
    static final float MAX_ANGLE = (float) (Math.PI / 2);
    static final int MARGIN = 3;

    private static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(PartDataLoader.INSTANCE);
    private static Genome fitFor;
    private static int fitW, fitH;
    private static PreviewFit.Fit fit;

    /**
     * Draws {@code entity}'s creature body in the box, if it has one, turned by vanilla's mouse angles.
     *
     * @return false when the entity is not a creature-bodied player, so vanilla should draw it
     */
    public static boolean draw(GuiGraphics g, int x0, int y0, int x1, int y1, float angleX, float angleY, LivingEntity entity) {
        if (!(entity instanceof Player player) || player.isSpectator()) return false;
        var form = ClientForms.get(player).orElse(null);
        if (form == null) return false;
        Genome genome = form.shown().genome();
        CreatureRig rig = form.shown().rig();
        int w = x1 - x0, h = y1 - y0;
        if (fit == null || !genome.equals(fitFor) || w != fitW || h != fitH) {
            // Fit the resting body once per body and box, so the size stays put while it idles and turns.
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            var restLook = CreatureLooks.get(genome, rig);
            List<OrientedBox> restBoxes = BodyMesher.build(genome, PARTS, rig, rig.pose(rest, CreatureRig.FLAT), rest, 0,
                    restLook.look(), FaceInput.NONE);
            fit = PreviewFit.fit(restBoxes, w, h, MARGIN, YAW, PITCH, YAW_SWING, PITCH_SWING);
            fitFor = genome;
            fitW = w;
            fitH = h;
        }

        // Follow the mouse like vanilla: the body turns a little, the eyes and head look further.
        // angleX and angleY are vanilla's atan(distance from the box's middle to the mouse / 40), each within +-pi/2.
        float cx = (x0 + x1) / 2f, cy = (y0 + y1) / 2f;
        float fx = angleX, fy = angleY;
        float yaw = YAW - fx / MAX_ANGLE * YAW_SWING, pitch = PITCH - fy / MAX_ANGLE * PITCH_SWING;
        long seed = player.getUUID().getMostSignificantBits() ^ player.getUUID().getLeastSignificantBits();
        FaceInput face = new FaceInput(Math.toRadians(fx * 30), Math.toRadians(-fy * 25), seed, false, false);

        double time = Util.getNanos() / 1e9;
        CreatureRig.Motion motion = new CreatureRig.Motion(0, time, 0, 0);
        var look = CreatureLooks.get(genome, rig);
        List<OrientedBox> boxes = BodyMesher.build(genome, PARTS, rig, rig.pose(motion, CreatureRig.FLAT), motion, 0, look.look(), face);

        float s = (float) fit.scale();
        g.enableScissor(x0, y0, x1, y1);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 150);
        ps.scale(s, s, -s);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        ps.translate(-fit.centre().x(), -fit.centre().y(), -fit.centre().z());
        Lighting.setupForEntityInInventory();
        CreatureRenderer.drawLook(boxes, genome, look, ps.last(), g.bufferSource(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
        g.disableScissor();
        return true;
    }
}

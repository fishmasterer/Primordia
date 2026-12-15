package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.OrientedBox.Paint;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartSlot;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * What you see of your own body in first person: your forelimb (claw, pincer or grasping hand) when the body
 * has arms, or your lower jaw snapping up when it doesn't. Replaces the human arm. Held items still draw as
 * usual.
 */
public final class FirstPersonBody {
    private FirstPersonBody() {}

    public enum Style { CLAW, PINCER, GRASPER, JAWS }

    public static Style style(Genome g) {
        for (var p : g.parts()) {
            var def = PartDataLoader.INSTANCE.get(p.partId()).orElse(null);
            if (def == null || !def.slot().is(PartSlot.ARM)) continue;
            String id = p.partId();
            if (id.contains("pincer")) return Style.PINCER;
            if (id.contains("claw")) return Style.CLAW;
            return Style.GRASPER;
        }
        return Style.JAWS;
    }

    /** Boxes in camera space (x right, y up, -z forward) for an arm on the right; mirror x for the left. */
    static List<OrientedBox> armBoxes(Style style) {
        List<OrientedBox> out = new ArrayList<>();
        Vec3 shoulder = new Vec3(0.6, -0.8, -0.3), wrist = new Vec3(0.4, -0.36, -0.9);
        out.add(OrientedBox.between(shoulder, wrist, 0.10, 0.10, Vec3.UP, Paint.ACCENT));
        Vec3 fwd = wrist.sub(shoulder).normalize();
        out.add(OrientedBox.between(wrist.sub(fwd.scale(0.04)), wrist.add(fwd.scale(0.08)), 0.11, 0.09, Vec3.UP, Paint.BASE));
        Vec3 hand = wrist.add(fwd.scale(0.08));
        switch (style) {
            case CLAW -> {
                for (int i = -1; i <= 1; i++) {
                    Vec3 base = hand.add(new Vec3(i * 0.06, 0.03, 0));
                    Vec3 mid = base.add(new Vec3(i * 0.01, 0.02, -0.12));
                    Vec3 tip = mid.add(new Vec3(0, -0.06, -0.07));
                    out.add(OrientedBox.between(base, mid, 0.022, 0.022, Vec3.UP, Paint.DETAIL));
                    out.add(OrientedBox.between(mid, tip, 0.016, 0.016, Vec3.UP, Paint.WHITE));
                }
            }
            case PINCER -> {
                Vec3 upper = hand.add(new Vec3(-0.02, 0.07, -0.22));
                Vec3 lower = hand.add(new Vec3(0.02, -0.05, -0.18));
                out.add(OrientedBox.between(hand.add(new Vec3(0, 0.03, 0)), upper, 0.05, 0.035, Vec3.UP, Paint.DETAIL));
                out.add(OrientedBox.between(hand.add(new Vec3(0, -0.02, 0)), lower, 0.045, 0.03, Vec3.UP, Paint.DETAIL));
            }
            case GRASPER -> {
                for (int i = -1; i <= 1; i++) {
                    Vec3 base = hand.add(new Vec3(i * 0.055, 0.0, 0));
                    out.add(OrientedBox.between(base, base.add(new Vec3(i * 0.015, -0.02, -0.1)), 0.02, 0.02, Vec3.UP, Paint.ACCENT));
                }
                Vec3 thumb = hand.add(new Vec3(-0.1, -0.02, 0.02));
                out.add(OrientedBox.between(thumb, thumb.add(new Vec3(-0.03, 0.02, -0.07)), 0.022, 0.022, Vec3.UP, Paint.ACCENT));
            }
            case JAWS -> {}
        }
        return out;
    }

    /** A lower jaw at the bottom of the view; {@code open} 0 = closed (raised), 1 = wide open (lowered). */
    static List<OrientedBox> jawBoxes(boolean teeth) {
        List<OrientedBox> out = new ArrayList<>();
        // Two sides of the jaw meeting in front, like a V seen from above.
        Vec3 tip = new Vec3(0, -0.5, -0.95);
        out.add(OrientedBox.between(new Vec3(0.5, -0.56, -0.45), tip, 0.06, 0.07, Vec3.UP, Paint.ACCENT));
        out.add(OrientedBox.between(new Vec3(-0.5, -0.56, -0.45), tip, 0.06, 0.07, Vec3.UP, Paint.ACCENT));
        if (teeth) {
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i <= 3; i++) {
                    double t = i / 4.0;
                    Vec3 c = new Vec3(0.5 * side * (1 - t), -0.56 + 0.06 * t + 0.08, -0.45 - 0.5 * t);
                    out.add(OrientedBox.between(c, c.add(new Vec3(0, 0.06, 0)), 0.018, 0.018, new Vec3(0, 0, -1), Paint.WHITE));
                }
            }
        }
        return out;
    }

    /**
     * @param swing  attack swing progress 0..1
     * @param equip  how far the hand is lowered while switching items, 0..1
     * @param right  draw on the right side
     */
    public static void render(Genome genome, Style style, boolean teeth, float swing, float equip, boolean right,
                              PoseStack poseStack, MultiBufferSource buffers, int light) {
        poseStack.pushPose();
        float s = Mth.sqrt(swing);
        if (style == Style.JAWS) {
            // Bite: the jaw drops open, then snaps shut.
            float open = Mth.sin(swing * Mth.PI);
            poseStack.translate(0, -0.18 * open - 0.4 * equip, 0.05 * open);
        } else {
            float side = right ? 1 : -1;
            // Strike: the forelimb lunges in toward the crosshair and the claws rake down.
            poseStack.translate(side * -0.2 * Mth.sin(s * Mth.PI), 0.12 * Mth.sin(s * Mth.PI), -0.3 * Mth.sin(s * Mth.PI));
            poseStack.translate(0, -0.5 * equip, 0);
            poseStack.translate(0.4 * side, -0.36, -0.9);
            poseStack.mulPose(Axis.XP.rotationDegrees(-25 * Mth.sin(swing * swing * Mth.PI)));
            poseStack.translate(-0.4 * side, 0.36, 0.9);
            if (!right) poseStack.scale(-1, 1, 1);
        }
        PoseStack.Pose last = poseStack.last();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CreatureRenderer.SKIN));
        List<OrientedBox> boxes = style == Style.JAWS ? jawBoxes(teeth) : armBoxes(style);
        for (OrientedBox b : boxes) {
            CreatureRenderer.drawBox(vc, last, b, CreatureRenderer.colour(genome, b.paint()), light, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
    }
}

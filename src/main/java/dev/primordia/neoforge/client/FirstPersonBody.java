package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FirstPersonLook;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.List;

/**
 * What you see of your own body in first person: your creature's own arm, or its mouth when it has no arms, drawn
 * from the same art as the body others see ({@link FirstPersonLook}). Replaces the human arm. Held items still
 * draw as usual.
 */
public final class FirstPersonBody {
    private FirstPersonBody() {}

    private static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(PartDataLoader.INSTANCE);

    /** Seconds for the idle sway, kept small enough to stay smooth. */
    private static double seconds() {
        return (net.minecraft.Util.getMillis() % 3_600_000L) / 1000.0;
    }

    /**
     * @param swing  attack swing progress 0..1
     * @param equip  how far the hand is lowered while switching items, 0..1
     * @param right  draw on the right side
     * @param marks  the marks of use on it ({@link dev.primordia.core.look.UseMarks#of})
     */
    public static void render(Genome genome, CreatureRig rig, float swing, float equip, boolean right, int marks,
                              PoseStack poseStack, MultiBufferSource buffers, int light) {
        var entry = CreatureLooks.get(genome, rig, marks);
        CreatureLook look = entry.look();
        PartPlacement arm = FirstPersonLook.armOf(look, PARTS), mouth = arm != null ? null : FirstPersonLook.mouthOf(look, PARTS);
        List<OrientedBox> boxes = arm != null ? FirstPersonLook.arm(look, arm, swing, seconds())
                : mouth != null ? FirstPersonLook.mouth(look, mouth, swing, seconds()) : List.of();
        if (boxes.isEmpty()) return; // a part without art of its own: a clear view beats a stand-in shape
        poseStack.pushPose();
        poseStack.translate(0, -0.6 * equip, 0);
        // The hand's render type has no back-face culling, so mirroring for left-handers is harmless.
        if (!right) poseStack.scale(-1, 1, 1);
        CreatureRenderer.drawLook(boxes, genome, entry, poseStack.last(), buffers, light, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }
}

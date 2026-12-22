package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.SpitGlob;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** A quill in flight: two crossed strips along the way it goes, like an arrow without its fletching. */
final class QuillRenderer extends EntityRenderer<SpitGlob> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/entity/quill.png");

    QuillRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public ResourceLocation getTextureLocation(SpitGlob quill) { return TEXTURE; }

    @Override
    public void render(SpitGlob quill, float yaw, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
        poses.pushPose();
        poses.translate(0, 0.1, 0);
        poses.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partial, quill.yRotO, quill.getYRot()) - 90));
        poses.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, quill.xRotO, quill.getXRot())));
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (int i = 0; i < 2; i++) {
            poses.mulPose(Axis.XP.rotationDegrees(90));
            PoseStack.Pose p = poses.last();
            vertex(out, p, -0.4f, -0.05f, 0, 1, light);
            vertex(out, p, 0.4f, -0.05f, 1, 1, light);
            vertex(out, p, 0.4f, 0.05f, 1, 0, light);
            vertex(out, p, -0.4f, 0.05f, 0, 0, light);
        }
        poses.popPose();
        super.render(quill, yaw, partial, poses, buffers, light);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose p, float x, float y, float u, float v, int light) {
        out.addVertex(p, x, y, 0).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 1, 0);
    }
}

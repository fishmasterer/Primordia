package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.companion.Shot;
import dev.primordia.neoforge.form.SpitGlob;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * A Space weapon part's bolt: a bright core in a coloured glow, two crossed strips along the way it flies. Coral light
 * for the beam, pale steel for the rail spike, and blue for both that stun, so a stun is known at sight.
 */
final class BoltRenderer extends EntityRenderer<SpitGlob> {
    BoltRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public ResourceLocation getTextureLocation(SpitGlob bolt) { return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS; }

    @Override
    protected int getBlockLightLevel(SpitGlob bolt, net.minecraft.core.BlockPos pos) { return 15; }

    @Override
    public void render(SpitGlob bolt, float yaw, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
        Shot s = bolt.shot();
        float length = s == Shot.BEAM ? 1.1f : s == Shot.RAIL ? 0.8f : s == Shot.STUN ? 0.25f : 0.18f;
        float width = s == Shot.STUN ? 0.16f : s == Shot.SPARKS ? 0.08f : 0.05f;
        int glow = s == Shot.BEAM ? 0xFF6A4A : s == Shot.RAIL ? 0xB8C4D0 : 0x4AB8FF;
        poses.pushPose();
        poses.translate(0, 0.1, 0);
        poses.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partial, bolt.yRotO, bolt.getYRot()) - 90));
        poses.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, bolt.xRotO, bolt.getXRot())));
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        for (int i = 0; i < 2; i++) {
            poses.mulPose(Axis.XP.rotationDegrees(90));
            strip(out, poses.last().pose(), length, width, 0x90000000 | glow);
            strip(out, poses.last().pose(), length * 0.9f, width * 0.45f, 0xFFFFFFFF);
        }
        poses.popPose();
        super.render(bolt, yaw, partial, poses, buffers, LightTexture.FULL_BRIGHT);
    }

    /** Both faces, since this kind of quad is only seen from the front. */
    private static void strip(VertexConsumer out, Matrix4f m, float l, float w, int argb) {
        out.addVertex(m, -l, -w, 0).setColor(argb);
        out.addVertex(m, l, -w, 0).setColor(argb);
        out.addVertex(m, l, w, 0).setColor(argb);
        out.addVertex(m, -l, w, 0).setColor(argb);
        out.addVertex(m, -l, w, 0).setColor(argb);
        out.addVertex(m, l, w, 0).setColor(argb);
        out.addVertex(m, l, -w, 0).setColor(argb);
        out.addVertex(m, -l, -w, 0).setColor(argb);
    }
}

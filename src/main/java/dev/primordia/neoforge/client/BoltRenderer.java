package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.ShotFeel;
import dev.primordia.neoforge.form.SpitGlob;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * A Space weapon part's bolt: a bright core in a coloured glow, two crossed strips along the way it flies with a streak behind,
 * and a flash where it left that everyone near sees. Coral light
 * for the beam, pale steel for the rail spike, and blue for both that stun, so a stun is known at sight.
 */
final class BoltRenderer extends EntityRenderer<SpitGlob> {
    BoltRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override
    public ResourceLocation getTextureLocation(SpitGlob bolt) { return net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS; }

    @Override
    protected int getBlockLightLevel(SpitGlob bolt, net.minecraft.core.BlockPos pos) { return 15; }

    /** The flash stays where the bolt left, blocks behind it by the time it is drawn. */
    @Override
    public boolean shouldRender(SpitGlob bolt, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return bolt.tickCount <= ShotFeel.FLASH_TICKS + 1 || super.shouldRender(bolt, frustum, x, y, z);
    }

    @Override
    public void render(SpitGlob bolt, float yaw, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
        Shot s = bolt.shot();
        ShotFeel feel = ShotFeel.of(s);
        double age = bolt.tickCount + partial;
        Vec3 at = bolt.getPosition(partial), start = bolt.startedAt(), side = Vec3.ZERO;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (bolt.getOwner() == Minecraft.getInstance().getCameraEntity() && !camera.isDetached()) {
            // Your own leaves from low at your side, so it doesn't blind you, and closes on its true path in a few ticks.
            Vec3 left = new Vec3(camera.getLeftVector()), up = new Vec3(camera.getUpVector());
            side = left.scale(-0.35).add(up.scale(-0.3));
        }
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());
        double flash = ShotFeel.flashAt(age);
        if (flash > 0) {
            Vec3 off = start.add(side).subtract(at);
            float wide = (float) (feel.flash() * flash * 0.5);
            poses.pushPose();
            poses.translate(off.x, off.y + 0.1, off.z);
            poses.mulPose(entityRenderDispatcher.cameraOrientation());
            poses.mulPose(Axis.ZP.rotationDegrees(bolt.getId() * 37 % 90));
            for (int i = 0; i < 2; i++) { // a four-pointed star
                poses.mulPose(Axis.ZP.rotationDegrees(90));
                strip(out, poses.last().pose(), -wide, wide, wide * 0.3f, 0xA0000000 | feel.colour());
                strip(out, poses.last().pose(), -wide * 0.6f, wide * 0.6f, wide * 0.15f, 0xF0FFFFFF);
            }
            poses.popPose();
        }
        float ahead = s == Shot.STUN ? 0.25f : 0.18f, tail = (float) feel.tailAt(at.distanceTo(start));
        float width = s == Shot.STUN ? 0.16f : s == Shot.SPARKS ? 0.08f : 0.05f;
        side = side.scale(Math.max(0, 1 - age / 4));
        poses.pushPose();
        poses.translate(side.x, side.y + 0.1, side.z);
        poses.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partial, bolt.yRotO, bolt.getYRot()) - 90));
        poses.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partial, bolt.xRotO, bolt.getXRot())));
        for (int i = 0; i < 2; i++) {
            poses.mulPose(Axis.XP.rotationDegrees(90));
            strip(out, poses.last().pose(), -tail, ahead, width, 0x90000000 | feel.colour());
            strip(out, poses.last().pose(), -tail * 0.7f, ahead * 0.9f, width * 0.45f, 0xFFFFFFFF);
        }
        poses.popPose();
        super.render(bolt, yaw, partial, poses, buffers, LightTexture.FULL_BRIGHT);
    }

    /** Both faces, since this kind of quad is only seen from the front. */
    private static void strip(VertexConsumer out, Matrix4f m, float from, float to, float w, int argb) {
        out.addVertex(m, from, -w, 0).setColor(argb);
        out.addVertex(m, to, -w, 0).setColor(argb);
        out.addVertex(m, to, w, 0).setColor(argb);
        out.addVertex(m, from, w, 0).setColor(argb);
        out.addVertex(m, from, w, 0).setColor(argb);
        out.addVertex(m, to, w, 0).setColor(argb);
        out.addVertex(m, to, -w, 0).setColor(argb);
        out.addVertex(m, from, -w, 0).setColor(argb);
    }
}

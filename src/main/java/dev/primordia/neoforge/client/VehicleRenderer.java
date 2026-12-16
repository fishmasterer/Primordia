package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws a vehicle from {@link VehicleMesh}'s boxes in vanilla block textures, tiled once per block: painted birch
 * planks and dyed wool in the design's two colours, oak, iron, diamond, copper and redstone for the stat parts. Flashes red when hit, like any mob.
 */
public class VehicleRenderer extends EntityRenderer<VehicleEntity> {
    public VehicleRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.9f;
    }

    @Override
    public ResourceLocation getTextureLocation(VehicleEntity v) {
        return CreatureRenderer.SKIN;
    }

    /** Vanilla block textures by role, so a vehicle reads as wood, wool and metal like the blocks it is built from. */
    static ResourceLocation texture(VehicleMesh.Role r) {
        return ResourceLocation.withDefaultNamespace("textures/block/" + switch (r) {
            case PAINT, ACCENT -> "birch_planks";
            case CLOTH, BANNER, CREST -> "white_wool";
            case WOOD -> "oak_planks";
            case DARK_WOOD -> "dark_oak_planks";
            case IRON -> "iron_block";
            case DIAMOND -> "diamond_block";
            case COPPER -> "copper_block";
            case REDSTONE -> "redstone_block";
            case GLOW -> "glowstone";
        } + ".png");
    }

    @Override
    public void render(VehicleEntity v, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        float rot = Mth.rotLerp(partial, v.yRotO, v.getYRot());
        pose.mulPose(Axis.YP.rotationDegrees(-rot));
        double t = v.tickCount + partial;
        boolean moving = v.getDeltaMovement().horizontalDistanceSqr() > 1e-4 || v.walkDist != v.walkDistO;
        double arm = Math.min(1.0, (v.sinceThrow + partial) / 4.0);
        if (v.sinceThrow > 20) arm = Math.max(0, 1 - (v.sinceThrow - 20 + partial) / 40.0);
        int overlay = OverlayTexture.pack(0, OverlayTexture.v(v.hurtTime > 0));
        var last = pose.last();
        for (VehicleMesh.Piece p : VehicleMesh.pieces(v.design(), t, moving, arm)) {
            boolean glow = p.role() == VehicleMesh.Role.GLOW;
            VertexConsumer vc = buffers.getBuffer(glow ? RenderType.eyes(texture(p.role())) : RenderType.entityCutoutNoCull(texture(p.role())));
            drawTiled(vc, last, p, colour(v, p.role()), glow ? 0xF000F0 : light, overlay);
        }
        pose.popPose();
        super.render(v, yaw, partial, pose, buffers, light);
    }

    /** A box with its texture tiled once per block on every face, as block faces are. */
    static void drawTiled(VertexConsumer vc, PoseStack.Pose pose, VehicleMesh.Piece p, int argb, int light, int overlay) {
        OrientedBox b = box(p);
        Vec3[] ax = {b.ax().scale(b.hx()), b.ay().scale(b.hy()), b.az().scale(b.hz())};
        double[] size = {2 * b.hx(), 2 * b.hy(), 2 * b.hz()};
        for (int axis = 0; axis < 3; axis++) for (int sign = -1; sign <= 1; sign += 2) {
            int u = (axis + 1) % 3, w = (axis + 2) % 3;
            Vec3 c = b.center().add(ax[axis].scale(sign));
            Vec3 du = ax[u], dw = ax[w];
            if (sign < 0) { Vec3 tmp = du; du = dw; dw = tmp; int ti = u; u = w; w = ti; }
            Vec3[] q = {c.sub(du).sub(dw), c.add(du).sub(dw), c.add(du).add(dw), c.sub(du).add(dw)};
            float us = (float) Math.max(size[u], 1 / 16.0), ws = (float) Math.max(size[w], 1 / 16.0);
            float[][] uv = {{0, ws}, {us, ws}, {us, 0}, {0, 0}};
            Vec3 n = ax[axis].scale(sign / Math.max(1e-6, Math.sqrt(ax[axis].dot(ax[axis]))));
            for (int k = 0; k < 4; k++)
                vc.addVertex(pose, (float) q[k].x(), (float) q[k].y(), (float) q[k].z()).setColor(argb).setUv(uv[k][0], uv[k][1])
                        .setOverlay(overlay).setLight(light).setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
        }
    }

    static OrientedBox box(VehicleMesh.Piece p) {
        double c = Math.cos(p.turn()), s = Math.sin(p.turn());
        Vec3 ax = new Vec3(1, 0, 0), ay = new Vec3(0, c, s), az = new Vec3(0, -s, c);
        return new OrientedBox(new Vec3(p.x(), p.y(), p.z()), ax, ay, az, p.hx(), p.hy(), p.hz(), OrientedBox.Paint.BASE);
    }

    static int colour(VehicleEntity v, VehicleMesh.Role r) {
        int rgb = switch (r) {
            case PAINT, BANNER -> v.design().looks().paint();
            case ACCENT, CLOTH -> v.design().looks().accent();
            case CREST -> crest(v.design().looks().paint());
            default -> 0xFFFFFF; // the block texture's own colours
        };
        return 0xFF000000 | rgb;
    }

    /** The crest shows as the body colour's opposite, so it reads on the cloth. */
    static int crest(int paint) {
        return 0xFFFFFF ^ paint;
    }
}

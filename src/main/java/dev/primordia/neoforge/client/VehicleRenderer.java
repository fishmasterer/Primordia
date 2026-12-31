package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws a vehicle from {@link VehicleMesh}'s boxes in the mod's vehicle textures: painted boards, hull strakes, trim,
 * canvas and banner in the design's two colours; spoked wheels, gears, crates, rope, riveted plates and the rest in
 * their own. Cut-out textures give wheels, gears, the crest and the banner's swallowtail their shapes. Flashes red when
 * hit, like any mob.
 */
public class VehicleRenderer extends EntityRenderer<VehicleEntity> {
    public VehicleRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0.9f;
    }

    /** One on a pad whose Workshop shows something else in its place isn't drawn. */
    @Override
    public boolean shouldRender(VehicleEntity v, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return !YardView.hides(v) && !CampView.without(v) && super.shouldRender(v, frustum, x, y, z);
    }

    @Override
    protected float getShadowRadius(VehicleEntity v) {
        return shadowRadius * (float) v.size();
    }

    @Override
    public ResourceLocation getTextureLocation(VehicleEntity v) {
        return CreatureRenderer.SKIN;
    }

    /** The vehicle textures, one per material (assets/primordia/textures/entity/vehicle, painted by tools/vehicle-preview/textures.py). */
    static ResourceLocation texture(VehicleMesh.Role r) {
        String name = r == VehicleMesh.Role.GLOW ? "lantern" : r.name().toLowerCase(java.util.Locale.ROOT);
        return ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "textures/entity/vehicle/" + name + ".png");
    }

    @Override
    public void render(VehicleEntity v, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        float rot = Mth.rotLerp(partial, v.yRotO, v.getYRot());
        pose.mulPose(Axis.YP.rotationDegrees(-rot));
        if (v.knockedOut()) { // down on one side
            pose.translate(0.15 * v.size(), -0.12 * v.size(), 0);
            pose.mulPose(Axis.ZP.rotationDegrees(-11));
            pose.mulPose(Axis.XP.rotationDegrees(4));
        } else tip(pose, v, partial, v.middle());
        pose.scale((float) v.size(), (float) v.size(), (float) v.size());
        double t = v.knockedOut() ? 0 : v.tickCount + partial;
        boolean moving = v.getDeltaMovement().horizontalDistanceSqr() > 1e-4 || v.walkDist != v.walkDistO;
        double arm = Math.min(1.0, (v.sinceThrow + partial) / 4.0);
        if (v.sinceThrow > 20) arm = Math.max(0, 1 - (v.sinceThrow - 20 + partial) / 40.0);
        if (v.design().has(dev.primordia.core.civ.vehicle.VehiclePart.RAM)) arm = v.sinceRam < 20 ? (v.sinceRam + partial) / 20.0 : 0;
        int overlay = OverlayTexture.NO_OVERLAY;
        if (v.design().frame() != null) {
            ShipClient.ShipRenderer.now = v.rig.at(partial);
            ShipClient.ShipRenderer.lifts = v.knockedOut() ? java.util.Map.of() : v.lifts(partial);
            ShipClient.ShipRenderer.lifted = 16 * (float) (dev.primordia.core.voyage.ship.ShipLayout.UP / v.size());
            drawFrame(v.design().frame().layout(), pose, buffers, light, overlay);
            ShipClient.ShipRenderer.lifts = java.util.Map.of();
            ShipClient.ShipRenderer.now = dev.primordia.core.voyage.ship.ShipAnim.Moment.STILL;
            penned(v, partial, pose, buffers, light);
        } else drawAll(v.design(), VehicleMesh.pieces(v.design(), t, moving, arm, v.sails() ? 1 - v.furled(partial) : 1), pose, buffers, light, overlay, t);
        HurtLooks.draw(v, pose, buffers);
        pose.popPose();
        super.render(v, yaw, partial, pose, buffers, light);
    }

    /** Those in its pen, standing in it. They are made here from what the server sent, and are in no world. */
    private void penned(VehicleEntity v, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var sent = v.seenPenned();
        if (v.pennedOf != sent) {
            v.pennedOf = sent;
            java.util.List<net.minecraft.world.entity.Entity> in = new java.util.ArrayList<>();
            for (var t : sent.getList("In", net.minecraft.nbt.Tag.TAG_COMPOUND))
                net.minecraft.world.entity.EntityType.create((net.minecraft.nbt.CompoundTag) t, v.level()).ifPresent(e -> {
                    e.setYRot(0);
                    e.yRotO = 0;
                    if (e instanceof net.minecraft.world.entity.LivingEntity l) l.yBodyRot = l.yBodyRotO = l.yHeadRot = l.yHeadRotO = 0;
                    in.add(e);
                });
            v.pennedSeen = in;
        }
        for (int i = 0; i < Math.min(v.pennedSeen.size(), v.stalls().size()); i++) {
            var e = v.pennedSeen.get(i);
            double[] at = v.stalls().get(i);
            float size = Math.min(1, 1.1f / Math.max(0.1f, e.getBbWidth()));
            e.tickCount = v.tickCount + i * 37;
            pose.pushPose();
            pose.translate(at[0] / v.size(), at[1] / v.size(), at[2] / v.size()); // the pose is a cell to a unit
            pose.scale(size / (float) v.size(), size / (float) v.size(), size / (float) v.size());
            entityRenderDispatcher.getRenderer(e).render(e, 0, partial, pose, buffers, light);
            pose.popPose();
        }
    }

    /** Tips a pose that faces its way as its body lies, about {@code middle} over where the pose is. */
    static void tip(PoseStack pose, VehicleEntity v, float partial, double middle) {
        var lie = v.lie(partial);
        pose.translate(0, middle + lie.rise(), 0);
        pose.mulPose(Axis.XP.rotationDegrees((float) -lie.nose()));
        pose.mulPose(Axis.ZP.rotationDegrees((float) lie.lean()));
        pose.translate(0, -middle, 0);
    }

    /** Draws a vehicle built from parts, whose cells are a block a side where a ship's are more. */
    static void drawFrame(dev.primordia.core.voyage.ship.ShipLayout l, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float block = (float) (1 / dev.primordia.core.voyage.ship.ShipLayout.ACROSS), up = (float) (1 / dev.primordia.core.voyage.ship.ShipLayout.UP);
        pose.pushPose();
        pose.scale(block, up, block);
        ShipClient.ShipRenderer.draw(l, pose, buffers, light, overlay, dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT.accent());
        pose.popPose();
    }

    /** Draws a design's boxes; the Workshop's preview uses this too. */
    public static void drawAll(dev.primordia.core.civ.vehicle.VehicleDesign d, java.util.List<VehicleMesh.Piece> pieces, PoseStack pose,
                               MultiBufferSource buffers, int light, int overlay, double t) {
        var last = pose.last();
        for (VehicleMesh.Piece p : pieces) {
            boolean glow = p.role() == VehicleMesh.Role.GLOW;
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(texture(p.role())));
            drawBox(vc, last, p, glow ? flicker(t, p) : colour(d, p.role()), glow ? LightTexture.FULL_BRIGHT : light, overlay);
        }
    }

    /** A lantern's flame wavers: two slow waves and a quick one, each lantern out of step with the others. */
    static int flicker(double t, VehicleMesh.Piece p) {
        double seed = p.x() * 3.1 + p.z() * 1.7;
        double k = 0.8 + 0.12 * Math.sin(t * 0.31 + seed) * Math.sin(t * 0.17 + seed * 2) + 0.08 * Math.sin(t * 1.9 + seed);
        int v = (int) Math.round(255 * Math.max(0.6, Math.min(1.0, k)));
        int b = (int) Math.round(v * 0.92);
        return 0xFF000000 | v << 16 | v << 8 | b;
    }

    /**
     * One box. Side faces run u along the box's length and v down its height, so boards lie level and cloth hangs
     * upright; tops run u across, v along. Tiled roles repeat their texture once per block like block faces, fit roles
     * stretch it once per face, and discs draw only their two flat faces.
     */
    static void drawBox(VertexConsumer vc, PoseStack.Pose pose, VehicleMesh.Piece p, int argb, int light, int overlay) {
        Vec3[] ax = axes(p);
        double[] h = {p.hx(), p.hy(), p.hz()};
        Vec3 centre = new Vec3(p.x(), p.y(), p.z());
        for (int axis = 0; axis < 3; axis++) {
            if (p.role().disc && axis != 0) continue;
            int ua = axis == 0 ? 2 : 0, va = axis == 1 ? 2 : 1;
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 c = centre.add(ax[axis].scale(sign * h[axis]));
                Vec3 du = ax[ua].scale(h[ua]), dv = ax[va].scale(h[va]);
                Vec3[] q = {c.sub(du).add(dv), c.add(du).add(dv), c.add(du).sub(dv), c.sub(du).sub(dv)};
                float us = p.role().fit ? 1 : (float) Math.max(2 * h[ua], 1 / 16.0), vs = p.role().fit ? 1 : (float) Math.max(2 * h[va], 1 / 16.0);
                float[][] uv = {{0, 0}, {us, 0}, {us, vs}, {0, vs}};
                Vec3 n = ax[axis].scale(sign);
                for (int k = 0; k < 4; k++)
                    vc.addVertex(pose, (float) q[k].x(), (float) q[k].y(), (float) q[k].z()).setColor(argb).setUv(uv[k][0], uv[k][1])
                            .setOverlay(overlay).setLight(light).setNormal(pose, (float) n.x(), (float) n.y(), (float) n.z());
            }
        }
    }

    /** The box's unit axes: turned about x, rolled about z, then yawed about y. */
    static Vec3[] axes(VehicleMesh.Piece p) {
        double c = Math.cos(p.turn()), s = Math.sin(p.turn());
        Vec3[] a = {new Vec3(1, 0, 0), new Vec3(0, c, s), new Vec3(0, -s, c)};
        double cr = Math.cos(p.roll()), sr = Math.sin(p.roll()), cy = Math.cos(p.yaw()), sy = Math.sin(p.yaw());
        for (int i = 0; i < 3; i++) {
            Vec3 v = a[i];
            double x = cr * v.x() - sr * v.y(), y = sr * v.x() + cr * v.y(), z = v.z();
            a[i] = new Vec3(cy * x + sy * z, y, -sy * x + cy * z);
        }
        return a;
    }

    static int colour(dev.primordia.core.civ.vehicle.VehicleDesign d, VehicleMesh.Role r) {
        int rgb = switch (r) {
            case PAINT, HULL, BANNER, SHIELD -> d.looks().paint();
            case ACCENT, CLOTH -> d.looks().accent();
            case CREST -> crest(d.looks().paint());
            default -> 0xFFFFFF; // the texture's own colours
        };
        return 0xFF000000 | rgb;
    }

    /** The crest shows as the body colour's opposite, so it reads on the cloth. */
    static int crest(int paint) {
        return 0xFFFFFF ^ paint;
    }
}

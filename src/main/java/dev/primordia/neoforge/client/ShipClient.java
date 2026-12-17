package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.VehicleMesh;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Voyage on the client: the ship's renderer, and the jump key it climbs with. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ShipClient {
    private ShipClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Voyage.SHIP.get(), ShipRenderer::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        ShipEntity.climbKey = () -> Minecraft.getInstance().options.keyJump.isDown();
    }

    /**
     * Draws a ship from {@link ShipMesh}'s boxes in the vehicle textures, painted in the owner's species colours. It
     * banks into turns and noses up or down with its climb, like a plane, and flashes red when hit.
     */
    public static class ShipRenderer extends EntityRenderer<ShipEntity> {
        public ShipRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 1.0f;
        }

        @Override
        public ResourceLocation getTextureLocation(ShipEntity s) {
            return CreatureRenderer.SKIN;
        }

        @Override
        public void render(ShipEntity s, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            float rot = Mth.rotLerp(partial, s.yRotO, s.getYRot());
            pose.mulPose(Axis.YP.rotationDegrees(-rot));
            var v = s.getDeltaMovement();
            double speed = Math.max(0.05, v.horizontalDistance());
            float pitch = (float) Math.toDegrees(Math.atan2(v.y, speed)) * 0.5f;
            float bank = Mth.clamp((s.getYRot() - s.yRotO) * 3f, -20f, 20f);
            pose.translate(0, 0.5, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-pitch));
            pose.mulPose(Axis.ZP.rotationDegrees(bank));
            pose.translate(0, -0.5, 0);
            int paint = 0xEDE6D6, accent = 0x3E8E9E;
            var owner = s.owner() == null ? null : s.level().getPlayerByUUID(s.owner());
            if (owner != null) {
                var g = dev.primordia.neoforge.form.Forms.get(owner).genome();
                if (g.isPresent()) {
                    paint = g.get().paint().base() & 0xFFFFFF;
                    accent = g.get().paint().accent() & 0xFFFFFF;
                }
            }
            int overlay = OverlayTexture.pack(0, OverlayTexture.v(s.hurtTime > 0));
            double t = s.tickCount + partial;
            var last = pose.last();
            for (VehicleMesh.Piece p : ShipMesh.pieces(s.hull(), t, s.thrust())) {
                boolean glow = p.role() == VehicleMesh.Role.GLOW;
                VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(VehicleRenderer.texture(p.role())));
                int rgb = switch (p.role()) {
                    case PAINT, HULL -> paint;
                    case ACCENT, CLOTH -> accent;
                    default -> 0xFFFFFF;
                };
                VehicleRenderer.drawBox(vc, last, p, glow ? VehicleRenderer.flicker(t, p) : 0xFF000000 | rgb,
                        glow ? LightTexture.FULL_BRIGHT : light, overlay);
            }
            pose.popPose();
            super.render(s, yaw, partial, pose, buffers, light);
        }
    }
}

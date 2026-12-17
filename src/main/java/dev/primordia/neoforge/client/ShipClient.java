package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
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
     * Draws a ship from {@link ShipMesh}'s model and its own texture, the trim in the owner's species colour. It
     * banks into turns and noses up or down with its climb, like a plane, and flashes red when hit.
     */
    public static class ShipRenderer extends EntityRenderer<ShipEntity> {
        public ShipRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 1.0f;
        }

        private static final java.util.Map<dev.primordia.core.voyage.Hull, java.util.List<ShipMesh.Face>> FACES =
                new java.util.EnumMap<>(dev.primordia.core.voyage.Hull.class);

        static java.util.List<ShipMesh.Face> faces(dev.primordia.core.voyage.Hull h) {
            return FACES.computeIfAbsent(h, ShipMesh::faces);
        }

        /** Each hull's own texture, painted by tools/ship-preview/paint.py. */
        static ResourceLocation texture(dev.primordia.core.voyage.Hull h) {
            return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/entity/ship/" + h.id + ".png");
        }

        static float[] normal(char side) {
            return switch (side) {
                case 'u' -> new float[]{0, 1, 0};
                case 'd' -> new float[]{0, -1, 0};
                case 's' -> new float[]{0, 0, 1};
                case 'n' -> new float[]{0, 0, -1};
                case 'e' -> new float[]{1, 0, 0};
                default -> new float[]{-1, 0, 0};
            };
        }

        @Override
        public ResourceLocation getTextureLocation(ShipEntity s) {
            return texture(s.hull());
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
            int paint = 0x368CA0;
            var owner = s.owner() == null ? null : s.level().getPlayerByUUID(s.owner());
            if (owner != null) {
                var g = dev.primordia.neoforge.form.Forms.get(owner).genome();
                if (g.isPresent()) {
                    paint = g.get().paint().base() & 0xFFFFFF;
                }
            }
            int overlay = OverlayTexture.pack(0, OverlayTexture.v(s.hurtTime > 0));
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(texture(s.hull())));
            var last = pose.last();
            float aw = ShipMesh.ATLAS_W, ah = ShipMesh.atlasHeight(s.hull());
            for (ShipMesh.Face f : faces(s.hull())) {
                ShipMesh.Mat m = f.box().mat();
                int argb = 0xFF000000 | (m == ShipMesh.Mat.TRIM ? paint : 0xFFFFFF);
                int lit = m.lit() ? LightTexture.FULL_BRIGHT : light;
                float[] n = normal(f.side());
                float[][] uv = {{f.u(), f.v()}, {f.u() + f.w(), f.v()}, {f.u() + f.w(), f.v() + f.h()}, {f.u(), f.v() + f.h()}};
                for (int k = 0; k < 4; k++) {
                    float[] c = f.corners()[k];
                    vc.addVertex(last, c[0] / 16f, c[1] / 16f, c[2] / 16f).setColor(argb).setUv(uv[k][0] / aw, uv[k][1] / ah)
                            .setOverlay(overlay).setLight(lit).setNormal(last, n[0], n[1], n[2]);
                }
            }
            pose.popPose();
            super.render(s, yaw, partial, pose, buffers, light);
        }
    }
}

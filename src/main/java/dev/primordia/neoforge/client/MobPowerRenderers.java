package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.mobpower.Decoy;
import dev.primordia.neoforge.mobpower.ThrownRod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

/** What the mobs' powers leave in the world: a shed fleece in its player's shape, and a rod on its way. */
final class MobPowerRenderers {
    private MobPowerRenderers() {}

    static final class DecoyRenderer extends EntityRenderer<Decoy> {
        /** One body, built once: it stands for six seconds and doesn't move. */
        private int of = -1;
        private Genome genome;
        private CreatureRig rig;
        private MeshLod.TickCache cache;

        DecoyRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 0.5f;
        }

        @Override
        public void render(Decoy e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            super.render(e, yaw, partial, pose, buffers, light);
            Genome g = e.genome().orElse(null);
            if (g == null) return;
            if (of != e.getId() || genome != g) {
                of = e.getId();
                genome = g;
                rig = new CreatureRig(g, PartDataLoader.INSTANCE);
                cache = new MeshLod.TickCache();
            }
            float scale = (float) (e.getBbHeight() / Math.max(0.2, rig.bodyHeight() + g.maxRadius()));
            pose.pushPose();
            if (e.hurtTime > 0) pose.translate(0.04 * Math.sin((e.hurtTime - partial) * 3), 0, 0);
            CreatureRenderer.renderStill(e, g, rig, cache, e.getYRot(), scale, pose, buffers, light);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(Decoy e) { return CreatureRenderer.SKIN; }

        @Override
        protected boolean shouldShowName(Decoy e) { return false; }
    }

    static final class RodRenderer extends EntityRenderer<ThrownRod> {
        RodRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

        @Override
        public void render(ThrownRod e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
            pose.mulPose(Axis.XP.rotationDegrees(90 + e.getXRot() + (e.tickCount + partial) * 50)); // end over end
            MobPowerClient.upright(pose);
            Minecraft.getInstance().getItemRenderer().renderStatic(MobPowerClient.rod(), ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, e.level(), e.getId());
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(ThrownRod e) { return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS; }
    }
}

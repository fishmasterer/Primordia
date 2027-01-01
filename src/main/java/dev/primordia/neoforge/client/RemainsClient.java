package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.remains.RemainsRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.remains.RemainsEntity;
import dev.primordia.neoforge.remains.RemainsTouch;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * Remains on the client: the same blocky body, greyed and lying on its side, and a line under the crosshair that
 * names what a right-click would take ("Take: Tail club").
 */
public final class RemainsClient {
    private RemainsClient() {}

    /** How many steps the colour goes out of an apex in. */
    static final int STEPS = 4;
    /** Greyed copies of designs, by key and step, so each body's look is built once. */
    private static final Long2ObjectOpenHashMap<Genome> GREY = new Long2ObjectOpenHashMap<>();

    static Genome grey(long key, Genome g) { return grey(key, g, STEPS); }

    /** With its colour so many of the {@link #STEPS} gone. */
    static Genome grey(long design, Genome g, int step) {
        long key = design * STEPS + step - 1;
        Genome cached = GREY.get(key);
        if (cached != null) return cached;
        Paint p = g.paint();
        Genome out = new Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(),
                new Paint(fade(p.base(), step), fade(p.accent(), step), fade(p.detail(), step), p.pattern()), g.generation(), g.dnaSpent(), g.build());
        if (GREY.size() > 64) GREY.clear();
        GREY.put(key, out);
        return out;
    }

    private static int fade(int rgb, int step) { return net.minecraft.util.FastColor.ARGB32.lerp((float) step / STEPS, 0xFF000000 | rgb, 0xFF000000 | fade(rgb)) & 0xFFFFFF; }

    /** Mostly grey with a hint of the living colour, a little darker. */
    static int fade(int rgb) {
        int r = rgb >> 16 & 0xFF, gr = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        int lum = (r * 30 + gr * 59 + b * 11) / 100;
        r = (int) ((r * 0.2 + lum * 0.8) * 0.8);
        gr = (int) ((gr * 0.2 + lum * 0.8) * 0.8);
        b = (int) ((b * 0.2 + lum * 0.8) * 0.8);
        return r << 16 | gr << 8 | b;
    }

    public static final class Renderer extends EntityRenderer<RemainsEntity> {
        public Renderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            this.shadowRadius = 0.4f;
        }

        /** As wide as the body: it lies over the middle of it. */
        @Override
        protected float getShadowRadius(RemainsEntity e) { return Math.max(shadowRadius, e.getBbWidth() / 2); }

        @Override
        public boolean shouldRender(RemainsEntity e, net.minecraft.client.renderer.culling.Frustum view, double x, double y, double z) {
            return !dev.primordia.neoforge.client.moment.GrantMoment.leavesOut(e) && !dev.primordia.neoforge.client.moment.CityMoment.leavesOut(e) && !dev.primordia.neoforge.client.moment.VoyageMoment.leavesOut(e) && !dev.primordia.neoforge.client.moment.EndingMoment.leavesOut(e) && super.shouldRender(e, view, x, y, z);
        }

        @Override
        public void render(RemainsEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
            super.render(e, yaw, partialTick, pose, buffers, light);
            Genome g = e.genome().orElse(null);
            if (g == null) return;
            long key = e.genomeKey();
            Genome grey = grey(key, g);
            CreatureRig rig = dev.primordia.neoforge.species.ClientGenomes.rig(key, g);
            // It is drawn from where its feet were; the entity is in the middle of where it lies.
            var feet = e.feet();
            pose.pushPose();
            pose.translate(feet.x, 0, feet.z);
            // Remains never move, so the mesh is built once per detail tier and kept on the entity.
            CreatureRenderer.renderBody(e, grey, rig, null, e.meshCache(), true, dev.primordia.core.remains.LyingBody.motion(g, e.apex()), 0, 0, e.getYRot(), false, e.bodyScale(),
                    e.getX() + feet.x, e.getY(), e.getZ() + feet.z, entityRenderDispatcher.camera.getPosition(), entityRenderDispatcher.shouldRenderHitBoxes(),
                    pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(RemainsEntity e) {
            return CreatureRenderer.SKIN;
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        /** The take prompt under the crosshair while you look at Remains. */
        @SubscribeEvent
        public static void hud(RenderGuiEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || mc.screen != null) return;
            if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof RemainsTouch touch)) return;
            RemainsEntity r = touch.getParent();
            if (ClientForms.self().isEmpty()) return; // only a creature can take a part
            String line;
            if (r.takesLeft() <= 0) {
                line = Tidepool.tr("remains.nothing_left");
            } else {
                var zone = r.zoneAt(hit.getLocation());
                String part = r.partAt(zone).orElse(null);
                if (part == null) return;
                var def = PartDataLoader.INSTANCE.get(part).orElse(null);
                boolean lost = def != null && r.burned() && RemainsRules.familyOf(def).burns();
                line = lost ? Tidepool.tr("remains.take_burned", JournalScreen.partName(part))
                        : Tidepool.tr("remains.take", JournalScreen.partName(part));
            }
            GuiGraphics g = e.getGuiGraphics();
            var font = mc.font;
            int x = g.guiWidth() / 2, y = g.guiHeight() / 2 + 10;
            g.drawCenteredString(font, line, x, y, r.takesLeft() > 0 ? Tidepool.GILT : Tidepool.MUTED);
            if (r.bitesLeft() > 0 && ClientForms.self().map(f -> dev.primordia.core.progress.Diet.of(f.genome, PartDataLoader.INSTANCE).eatsMeat()).orElse(false))
                g.drawCenteredString(font, Tidepool.tr("remains.feed"), x, y + 10, Tidepool.MUTED);
        }
    }
}

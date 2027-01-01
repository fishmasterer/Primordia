package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.remains.Skeleton;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ground.BoneBirds;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.remains.BonesEntity;
import dev.primordia.neoforge.remains.OldBones;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;

/**
 * A player's old bones on the client: the skeleton, coming out of the ground as it is dug; and the way back to it, a scent that
 * runs along the ground and birds that circle over the place. Only their own player has the last two.
 */
public final class OldBonesClient {
    private OldBonesClient() {}

    private record Laid(Genome pale, CreatureRig rig, Skeleton.Laid bones) {}

    /** Each design's skeleton, built once: bones don't move. */
    private static final Long2ObjectOpenHashMap<Laid> LAID = new Long2ObjectOpenHashMap<>();
    private static List<Vec3> places = List.of();

    /** Whether any lie anywhere, in another world too. */
    private static boolean any;

    public static void receive(OldBones.Places msg) {
        places = msg.at();
        any = msg.any();
    }

    static boolean any() { return any; }

    /** The nearest of this player's bones, or null. */
    private static Vec3 nearest(Vec3 to) {
        Vec3 best = null;
        for (Vec3 v : places) if (best == null || v.distanceToSqr(to) < best.distanceToSqr(to)) best = v;
        return best;
    }

    public static final class Renderer extends EntityRenderer<BonesEntity> {
        /** How deep they lie before the first scrape, of a block. */
        private static final float DEEP = 0.14f;

        public Renderer(EntityRendererProvider.Context ctx) { super(ctx); }

        private static Laid laid(long key, Genome g) {
            Laid l = LAID.get(key);
            if (l != null) return l;
            Genome pale = Skeleton.bleached(g);
            CreatureRig rig = new CreatureRig(pale, PartDataLoader.INSTANCE);
            l = new Laid(pale, rig, Skeleton.lay(pale, PartDataLoader.INSTANCE, rig, CreatureLooks.get(pale, rig).look()));
            if (LAID.size() > 32) LAID.clear();
            LAID.put(key, l);
            return l;
        }

        @Override
        public void render(BonesEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            super.render(e, yaw, partial, pose, buffers, light);
            Genome g = e.genome().orElse(null);
            if (g == null || dev.primordia.neoforge.client.death.DeathView.hides(e)) return;
            skeleton(laid(e.genomeKey(), g), e.bodyScale(), e.getYRot(), DEEP * (1 - Mth.lerp(partial, e.outBefore, e.out)), pose, buffers, light);
        }

        /** A design's bones with their middle at the pose's place, {@code deep} in the ground. */
        public static void skeleton(Genome g, float s, float yaw, float deep, PoseStack pose, MultiBufferSource buffers, int light) {
            skeleton(laid(g.id().getLeastSignificantBits() ^ g.hashCode(), g), s, yaw, deep, pose, buffers, light);
        }

        private static void skeleton(Laid l, float s, float yaw, float deep, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.translate(0, -deep * s, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-yaw));
            pose.scale(s, s, s);
            var last = pose.last();
            var plain = buffers.getBuffer(RenderType.entityCutoutNoCull(CreatureRenderer.SKIN));
            for (OrientedBox b : l.bones.boxes()) if (b.skin() == null) CreatureRenderer.drawBox(plain, last, b, 0xFF000000 | Skeleton.colour(b.paint()), light, OverlayTexture.NO_OVERLAY);
            var look = CreatureLooks.get(l.pale, l.rig);
            if (look.look() != null) {
                var skinned = buffers.getBuffer(RenderType.entityCutoutNoCull(look.atlas()));
                for (OrientedBox b : l.bones.boxes()) if (b.skin() != null) CreatureRenderer.drawSkinned(skinned, last, b, look.width(), look.height(), light, OverlayTexture.NO_OVERLAY);
            }
            pose.popPose();
        }

        @Override
        public ResourceLocation getTextureLocation(BonesEntity e) { return CreatureRenderer.SKIN; }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        /** The scent begins this far from the bones: nearer, they are in sight. */
        private static final double NEAR = 5;
        private static int along;

        @SubscribeEvent
        public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
            places = List.of();
            any = false;
            LAID.clear();
        }

        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            var p = mc.player;
            if (p == null || mc.level == null || mc.isPaused()) return;
            // A held strike goes on digging, as a held use does by itself.
            if (mc.screen == null && mc.options.keyAttack.isDown() && p.tickCount % (BonesEntity.BETWEEN + 1) == 0
                    && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof BonesEntity b && b.isOf(p)) {
                mc.gameMode.interactAt(p, b, hit, InteractionHand.MAIN_HAND);
                p.swing(InteractionHand.MAIN_HAND);
            }
            if (places.isEmpty() || !p.isAlive() || p.isSpectator() || p.tickCount % 2 != 0) return;
            Vec3 to = nearest(p.position());
            Vec3 way = to.subtract(p.position());
            double far = way.length();
            if (far < NEAR) return;
            // A wisp at a time, each a step further along, so that the scent seems to run off ahead. It keeps to the ground.
            along = (along + 1) % 12;
            double d = Math.min(2 + along * 0.9, far);
            double flat = Math.max(1e-3, Math.hypot(way.x, way.z));
            double x = p.getX() + way.x / flat * Math.min(d, flat), z = p.getZ() + way.z / flat * Math.min(d, flat);
            double sway = Math.sin(d * 0.9 + p.tickCount * 0.03) * 0.35;
            x -= way.z / flat * sway;
            z += way.x / flat * sway;
            double y = flat < NEAR ? p.getY() + way.y / far * d : ground(mc, x, p.getY(), z);
            mc.level.addParticle(Motes.SCENT.type(), x, y + 0.25, z, way.x / flat * 0.02, 0.004, way.z / flat * 0.02);
        }

        /** The ground near a height, or that height in the air or under water. */
        private static double ground(Minecraft mc, double x, double y, double z) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int dy = 3; dy >= -4; dy--) {
                at.set(Mth.floor(x), Mth.floor(y) + dy - 1, Mth.floor(z));
                if (!mc.level.getBlockState(at).getCollisionShape(mc.level, at).isEmpty() && mc.level.getBlockState(at.above()).getCollisionShape(mc.level, at.above()).isEmpty()) return at.getY() + 1;
            }
            return y;
        }

        @SubscribeEvent
        public static void sky(RenderLevelStageEvent e) {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || places.isEmpty()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null || !mc.level.dimensionType().hasSkyLight()) return;
            BoneBirds.draw(mc.level, mc.renderBuffers().bufferSource(), e.getCamera().getPosition(), nearest(mc.player.position()), e.getPartialTick().getGameTimeDeltaPartialTick(false));
        }

        /** What a look at the bones says under the crosshair. */
        @SubscribeEvent
        public static void hud(RenderGuiEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || mc.screen != null) return;
            if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof BonesEntity b)) return;
            var g = e.getGuiGraphics();
            int x = g.guiWidth() / 2, y = g.guiHeight() / 2 + 14;
            boolean mine = b.isOf(mc.player);
            g.drawCenteredString(mc.font, mine ? Tidepool.tr("remains.bones.dig") : Tidepool.tr("remains.bones.whose", b.ownerName()), x, y, mine ? Tidepool.GILT : Tidepool.MUTED);
            if (!mine || b.dug() == 0) return;
            g.fill(x - 21, y + 11, x + 21, y + 15, 0xA0000000);
            g.fill(x - 20, y + 12, x - 20 + 40 * b.dug() / BonesEntity.SCRAPES, y + 14, 0xFF000000 | Skeleton.BONE);
        }
    }
}

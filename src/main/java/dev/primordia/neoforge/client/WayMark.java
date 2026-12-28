package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;

/** The camp the player marked on the Totem's Rivals page: a pale beam over it with its name and distance, until they get there or take the mark off. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WayMark {
    private WayMark() {}

    /** Blocks from the camp at which the way is found. */
    private static final double THERE = 20;

    @Nullable private static String name, dim;
    private static BlockPos at = BlockPos.ZERO;

    /** Whether this camp is the marked one. Two players' tribes can have the same name. */
    static boolean on(String who, BlockPos camp) { return who.equals(name) && camp.equals(at); }

    /** Marks a camp, or takes the mark off if it is this one's. */
    static void toggle(String who, String dimension, BlockPos camp) {
        name = on(who, camp) ? null : who;
        dim = dimension;
        at = camp;
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) { name = null; }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture() || name == null || mc.player == null || mc.level == null
                || !mc.level.dimension().location().toString().equals(dim)) return;
        if (Math.hypot(at.getX() + 0.5 - mc.player.getX(), at.getZ() + 0.5 - mc.player.getZ()) < THERE) {
            name = null;
            return;
        }
        Vec3 spot = Vec3.atBottomCenterOf(at), cam = e.getCamera().getPosition(), to = spot.subtract(cam);
        double far = Math.hypot(to.x, to.z);
        // Beyond what is drawn of the world, the beam stands nearer along the same line.
        double shown = Math.min(far, 96) / far;
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(to.x * shown - 0.5, to.y * shown, to.z * shown - 0.5);
        BeaconRenderer.renderBeaconBeam(pose, buffers, BeaconRenderer.BEAM_LOCATION, e.getPartialTick().getGameTimeDeltaPartialTick(false), 1f, mc.level.getGameTime(), 0, FindMarkers.BEAM, FindMarkers.GOLD, 0.2f, 0.35f);
        pose.popPose();
        buffers.endBatch();
        FindMarkers.label(mc, pose, e.getCamera(), spot.add(0, 3, 0), far, name, FindMarkers.PALE, 0);
        FindMarkers.label(mc, pose, e.getCamera(), spot.add(0, 3, 0), far, (int) Math.round(far) + "m", FindMarkers.GOLD, 1);
    }
}

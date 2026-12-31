package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.LessonPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import javax.annotation.Nullable;

/**
 * A pale beam over a place with its name and distance. There is one for the camp the player marked on the Totem's Rivals page, until they get
 * there or take the mark off, and one for where a lesson at their first city sends them, until the server moves it or puts it out.
 */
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

    /** Where a lesson's light stands, or null for none. */
    @Nullable private static LessonPayload lesson;

    /** The server moves a lesson's light, puts it out, or shows what came along when the town was founded. */
    public static void told(LessonPayload m) {
        if (m.what() == LessonPayload.CARD) dev.primordia.neoforge.client.moment.FoundingCard.show();
        else lesson = m.what() == LessonPayload.LIGHT ? m : null;
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        name = null;
        lesson = null;
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture() || mc.player == null || mc.level == null) return;
        String here = mc.level.dimension().location().toString();
        if (name != null && here.equals(dim)) {
            if (flat(mc, at.getX(), at.getZ()) < THERE) name = null;
            else beam(mc, e, at, name);
        }
        if (lesson != null && here.equals(lesson.dim()) && flat(mc, lesson.x(), lesson.z()) >= NEAR) {
            // Its ground isn't known until that land is loaded: until then the beam stands on the player's own height.
            int y = mc.level.hasChunk(lesson.x() >> 4, lesson.z() >> 4) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, lesson.x(), lesson.z()) : mc.player.getBlockY();
            beam(mc, e, new BlockPos(lesson.x(), y, lesson.z()), lesson.name());
        }
    }

    /** Blocks from a lesson's place at which its light no longer helps. */
    private static final double NEAR = 5;

    private static double flat(Minecraft mc, int x, int z) {
        return Math.hypot(x + 0.5 - mc.player.getX(), z + 0.5 - mc.player.getZ());
    }

    private static void beam(Minecraft mc, RenderLevelStageEvent e, BlockPos at, String name) {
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

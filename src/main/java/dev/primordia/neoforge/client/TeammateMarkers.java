package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.TeammatesPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Where your teammates are: a see-through label over each one in your dimension with their name and distance, the
 * leader marked, at the same size on screen however far away (like a tribe marker). Close teammates are left to
 * their own name tag. Far ones are drawn on the line towards them, so the label stays inside the view distance.
 * The list comes from the server ({@link TeammatesPayload}); downed teammates have their own red marker instead.
 * Turned on and off from the team menu.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class TeammateMarkers {
    private TeammateMarkers() {}

    /** Shown unless turned off in the team menu (this session). */
    public static volatile boolean enabled = true;

    static final int TEAL = 0xFF7FE3D4, GOLD = 0xFFE8C25A;
    /** Players of an allied town who are no teammates. */
    static final int ALLY = 0xFFC9B6F2;
    /** Nearer than this, the vanilla name tag is enough. */
    static final double NEAR = 12;
    /** Labels farther than this are drawn at this distance along the line to the teammate. */
    static final double FAR = 64;

    @SubscribeEvent
    public static void world(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture() || !enabled) return;
        Minecraft mc = Minecraft.getInstance();
        var list = ClientState.teammates.mates();
        if (mc.player == null || mc.level == null || mc.options.hideGui || list.isEmpty()) return;
        PoseStack pose = e.getPoseStack();
        Camera camera = e.getCamera();
        Vec3 cam = camera.getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (TeammatesPayload.Mate m : list) {
            Vec3 at = where(mc, m, pt).add(0, 2.4, 0);
            double dist = at.distanceTo(cam);
            if (dist < NEAR) continue;
            Vec3 draw = dist > FAR ? cam.add(at.subtract(cam).scale(FAR / dist)) : at;
            String name = (m.leader() ? "\u2605 " : "") + m.name();
            label(mc, pose, camera, draw, Math.min(dist, FAR), name, m.ally() ? ALLY : m.leader() ? GOLD : TEAL, 0);
            label(mc, pose, camera, draw, Math.min(dist, FAR), Tidepool.tr("team.marker_distance", (int) Math.round(dist)), 0xFFE6F4EF, 1);
        }
    }

    /** The teammate's own position when loaded nearby, else where the server says they are. */
    private static Vec3 where(Minecraft mc, TeammatesPayload.Mate m, float pt) {
        Entity e = mc.level.getEntity(m.entityId());
        if (e != null && e.isAlive()) return e.getPosition(pt);
        return new Vec3(m.x() + 0.5, m.y(), m.z() + 0.5);
    }

    /** One line of see-through text over {@code at}, kept at about the same size on screen at any distance. */
    private static void label(Minecraft mc, PoseStack pose, Camera camera, Vec3 at, double dist, String text, int colour, int line) {
        Vec3 cam = camera.getPosition();
        float scale = 0.025f * (float) Math.max(1, dist / 8);
        pose.pushPose();
        pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
        pose.mulPose(camera.rotation());
        pose.scale(scale, -scale, scale);
        Font font = mc.font;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        font.drawInBatch(text, -font.width(text) / 2f, line * 10 - 10, colour, false, pose.last().pose(), buffers,
                Font.DisplayMode.SEE_THROUGH, 0x55000000, LightTexture.FULL_BRIGHT);
        pose.popPose();
        buffers.endBatch();
    }
}

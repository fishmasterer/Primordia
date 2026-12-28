package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.DownedAlliesPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Where your downed allies lie (your companions, teammates and teammates' companions), so you can get to them before
 * the revive timer runs out:
 * <ul>
 *   <li>in the world, a pulsing red beam rises from each one, with a label over it (name, seconds left and
 *       distance) that shows through walls and keeps the same size on screen however far away it is;</li>
 *   <li>on the HUD, when one is out of view, a red arrow at the screen's edge points the way, with its distance.</li>
 * </ul>
 * The list comes from the server ({@link DownedAlliesPayload}), since an ally may be beyond render range; when the
 * entity is loaded its own position is used, so the marker sits exactly on it.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DownedMarkers {
    private DownedMarkers() {}

    static final int RED = 0xFFE5646B, RED_LIGHT = 0xFFF08A80;
    /** How tall the beam is, in blocks. */
    static final int BEAM = 40;

    @SubscribeEvent
    public static void world(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture()) return; // see HutStakePreview: survives Sodium
        Minecraft mc = Minecraft.getInstance();
        var list = ClientState.downed.markers();
        if (mc.player == null || mc.level == null || list.isEmpty()) return;
        PoseStack pose = e.getPoseStack();
        Camera camera = e.getCamera();
        Vec3 cam = camera.getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        long time = mc.level.getGameTime();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pulse = 0.5f + 0.5f * Mth.sin((time + pt) / 5f);
        for (DownedAlliesPayload.Marker m : list) {
            Vec3 at = where(mc, m, pt);
            double dist = at.distanceTo(cam);
            if (dist > 2.5) { // not when you are standing on them
                pose.pushPose();
                pose.translate(at.x - cam.x - 0.5, at.y - cam.y, at.z - cam.z - 0.5);
                int colour = net.minecraft.util.FastColor.ARGB32.lerp(pulse, RED, RED_LIGHT);
                BeaconRenderer.renderBeaconBeam(pose, buffers, BeaconRenderer.BEAM_LOCATION, pt, 1f, time, 0, BEAM, colour, 0.15f, 0.3f);
                pose.popPose();
            }
            buffers.endBatch();
            // Time and distance on lines of their own, in words: "28m 20s" read as minutes and seconds.
            label(mc, pose, camera, at.add(0, 2.6, 0), dist, m.name(), RED_LIGHT, -1);
            label(mc, pose, camera, at.add(0, 2.6, 0), dist, m.seconds() > 0 ? Tidepool.tr("downed_marker.left", m.seconds()) : Tidepool.tr("downed_marker"),
                    pulse > 0.5f ? RED : RED_LIGHT, 0);
            label(mc, pose, camera, at.add(0, 2.6, 0), dist, Tidepool.tr("downed_marker.away", (int) Math.round(dist)), RED_LIGHT, 1);
        }
    }

    /** The ally's own position when the client has it loaded, else where the server says it lies. */
    static Vec3 where(Minecraft mc, DownedAlliesPayload.Marker m, float pt) {
        Entity e = mc.level.getEntity(m.entityId());
        if (e != null && e.isAlive() && e.distanceToSqr(m.x(), m.y(), m.z()) < 9) return e.getPosition(pt);
        return new Vec3(m.x(), m.y(), m.z());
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
                Font.DisplayMode.SEE_THROUGH, 0x66000000, LightTexture.FULL_BRIGHT);
        pose.popPose();
        buffers.endBatch();
    }

    // ---- HUD: an arrow at the screen's edge for allies out of view -------------------------------------------------

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        var list = ClientState.downed.markers();
        if (mc.options.hideGui || mc.player == null || mc.level == null || list.isEmpty()) return;
        GuiGraphics g = e.getGuiGraphics();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 cam = camera.getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        int w = g.guiWidth(), h = g.guiHeight();
        // Half the horizontal field of view, from the vertical FOV setting and the screen's shape.
        double halfV = Math.toRadians(mc.options.fov().get() / 2.0);
        double halfH = Math.toDegrees(Math.atan(Math.tan(halfV) * w / (double) h));
        boolean blink = (mc.level.getGameTime() / 6) % 2 == 0;
        Font font = mc.font;
        for (DownedAlliesPayload.Marker m : list) {
            Vec3 at = where(mc, m, pt);
            double dx = at.x - cam.x, dz = at.z - cam.z;
            float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz)); // Minecraft yaw that faces the ally
            float rel = Mth.wrapDegrees(bearing - camera.getYRot());
            if (Math.abs(rel) < halfH - 4) continue; // in view: the world label shows it
            double rad = Math.toRadians(rel);
            int rx = w / 2 - 22, ry = h / 2 - 22;
            float ax = (float) (w / 2.0 + Math.sin(rad) * rx), ay = (float) (h / 2.0 - Math.cos(rad) * ry);
            g.pose().pushPose();
            g.pose().translate(ax, ay, 200);
            g.pose().pushPose();
            g.pose().mulPose(Axis.ZP.rotationDegrees(rel));
            arrow(g, 0xC0000000, 1);
            arrow(g, blink ? RED : RED_LIGHT, 0);
            g.pose().popPose();
            String text = Tidepool.tr("downed_marker.blocks", (int) Math.round(Math.sqrt(dx * dx + dz * dz)));
            int ty = Math.cos(rad) > 0.3 ? 9 : -18; // under the arrow, or over it near the bottom edge
            g.drawString(font, text, -font.width(text) / 2, ty, RED_LIGHT, true);
            String name = Tidepool.fit(font, m.name(), 80);
            g.drawString(font, name, -font.width(name) / 2, ty + 9, 0xFFFFFFFF, true);
            g.pose().popPose();
        }
    }

    /** A small arrow pointing up from the origin; {@code grow} pixels bigger all round for its dark outline. */
    private static void arrow(GuiGraphics g, int colour, int grow) {
        for (int r = -grow; r < 8 + grow; r++) {
            int half = Math.max(0, r / 2) + grow;
            g.fill(-half - 1, r - 6, half + 1, r - 5, colour);
        }
    }
}

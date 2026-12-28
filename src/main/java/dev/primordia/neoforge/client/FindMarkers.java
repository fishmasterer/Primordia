package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Finds;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;

/**
 * The finds a lit beacon shows ({@link Finds}): a pale beam over each of the planet's other finds, with its name and
 * distance, for as long as the beacon burns for your team. Like {@link DownedMarkers}, drawn from what the server says,
 * since a find is usually far beyond render range.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class FindMarkers {
    private FindMarkers() {}

    static final int GOLD = 0xFFE8C46A, PALE = 0xFFF5E2B0;
    static final int BEAM = 64;

    private static List<Finds.Marker> markers = List.of();
    private static long until;
    private static Object level;

    public static void set(Finds.MarkersPayload msg) {
        markers = List.copyOf(msg.markers());
        until = msg.until();
        level = Minecraft.getInstance().level;
    }

    @SubscribeEvent
    public static void world(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || markers.isEmpty()) return;
        if (mc.level != level || mc.level.getGameTime() >= until) { // another world, or the beacon has burnt out
            markers = List.of();
            return;
        }
        PoseStack pose = e.getPoseStack();
        Camera camera = e.getCamera();
        Vec3 cam = camera.getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        long time = mc.level.getGameTime();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (Finds.Marker m : markers) {
            Vec3 at = new Vec3(m.x() + 0.5, m.y(), m.z() + 0.5);
            double dist = Math.hypot(at.x - cam.x, at.z - cam.z);
            if (dist < 8) continue; // you are there
            pose.pushPose();
            pose.translate(at.x - cam.x - 0.5, at.y - cam.y, at.z - cam.z - 0.5);
            BeaconRenderer.renderBeaconBeam(pose, buffers, BeaconRenderer.BEAM_LOCATION, pt, 1f, time, 0, BEAM, GOLD, 0.2f, 0.35f);
            pose.popPose();
            buffers.endBatch();
            String name = I18n.get("primordia.msg.voyage.life.site." + m.kind());
            label(mc, pose, camera, at.add(0, 3, 0), dist, name, PALE, 0);
            label(mc, pose, camera, at.add(0, 3, 0), dist, (int) Math.round(dist) + "m", GOLD, 1);
        }
    }

    /** One line of see-through text over {@code at}, about the same size on screen at any distance. */
    static void label(Minecraft mc, PoseStack pose, Camera camera, Vec3 at, double dist, String text, int colour, int line) {
        Vec3 cam = camera.getPosition();
        // Labels far off are drawn nearer along the same line, so the far plane doesn't swallow them.
        Vec3 to = at.subtract(cam);
        double shown = Math.min(to.length(), 96);
        Vec3 near = cam.add(to.normalize().scale(shown));
        float scale = 0.025f * (float) Math.max(1, shown / 8);
        pose.pushPose();
        pose.translate(near.x - cam.x, near.y - cam.y, near.z - cam.z);
        pose.mulPose(camera.rotation());
        pose.scale(scale, -scale, scale);
        Font font = mc.font;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        font.drawInBatch(text, -font.width(text) / 2f, line * 10 - 10, colour, false, pose.last().pose(), buffers,
                Font.DisplayMode.SEE_THROUGH, 0x66000000, LightTexture.FULL_BRIGHT);
        pose.popPose();
        buffers.endBatch();
    }
}

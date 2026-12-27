package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Soar;
import dev.primordia.core.companion.WingRules;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The thin white lines that the wingtips of a gliding body draw in the air: none in a slow level glide, clear in a dive or a tight turn. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
final class WingTrails {
    private WingTrails() {}

    /** How long a line lasts, how close together its points are, ticks; and its width and strength at the wingtip. */
    private static final double LASTS = 10, APART = 0.5, WIDE = 0.035, STRONG = 0.4;

    private record Point(double time, double strength, Vec3 left, Vec3 right) {}

    private static final Map<Integer, List<Point>> TRAILS = new HashMap<>();

    /** A body has just been drawn in the world: where its wingtips are now. */
    static void drawn(Entity entity, CreatureRig.Motion motion, List<OrientedBox> boxes, PoseStack.Pose pose, Vec3 camera) {
        Minecraft mc = Minecraft.getInstance();
        if (motion.glide() < 0.5 || mc.screen != null || entity.level() != mc.level) return;
        double speed = entity.position().subtract(entity.xo, entity.yo, entity.zo).length();
        double strength = Math.min(1, 1.3 * WingRules.rush(speed) + Math.max(0, Math.abs(motion.soar().bank()) - 0.25) + 0.5 * motion.soar().heave());
        double now = now(mc);
        List<Point> line = TRAILS.computeIfAbsent(entity.getId(), id -> new ArrayList<>());
        Point p = new Point(now, strength, world(Soar.tip(boxes, 1), pose, camera), world(Soar.tip(boxes, -1), pose, camera));
        // The last point follows the wingtip until the next is due.
        if (line.size() > 1 && now - line.get(line.size() - 2).time < APART) line.set(line.size() - 1, p);
        else line.add(p);
    }

    private static double now(Minecraft mc) { return mc.level.getGameTime() + (double) mc.getTimer().getGameTimeDeltaPartialTick(false); }

    private static Vec3 world(dev.primordia.core.anim.Vec3 at, PoseStack.Pose pose, Vec3 camera) {
        Vector3f v = pose.pose().transformPosition(new Vector3f((float) at.x(), (float) at.y(), (float) at.z()));
        return camera.add(v.x, v.y, v.z);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || TRAILS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            TRAILS.clear();
            return;
        }
        double now = now(mc);
        TRAILS.values().removeIf(line -> {
            line.removeIf(p -> now - p.time > LASTS || p.time > now + 1);
            return line.isEmpty();
        });
        if (TRAILS.isEmpty()) return;
        Vec3 eye = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        Matrix4f m = e.getPoseStack().last().pose();
        for (List<Point> line : TRAILS.values())
            for (int i = 1; i < line.size(); i++) {
                Point a = line.get(i - 1), b = line.get(i);
                if (b.time - a.time > 3) continue; // the wings were folded, or out of sight, in between
                strip(vc, m, a.left.subtract(eye), b.left.subtract(eye), a, b, now);
                strip(vc, m, a.right.subtract(eye), b.right.subtract(eye), a, b, now);
            }
        buffers.endBatch(RenderType.debugQuads());
    }

    private static void strip(VertexConsumer vc, Matrix4f m, Vec3 from, Vec3 to, Point a, Point b, double now) {
        Vec3 side = to.subtract(from).cross(to).normalize();
        if (side.lengthSqr() < 0.5 || from.distanceToSqr(to) > 25) return;
        double ka = Math.max(0, 1 - (now - a.time) / LASTS), kb = Math.max(0, 1 - (now - b.time) / LASTS);
        int ca = colour(a.strength * ka * ka), cb = colour(b.strength * kb * kb);
        Vec3 sa = side.scale(WIDE * (0.4 + 0.6 * ka)), sb = side.scale(WIDE * (0.4 + 0.6 * kb));
        corner(vc, m, from.subtract(sa), ca);
        corner(vc, m, from.add(sa), ca);
        corner(vc, m, to.add(sb), cb);
        corner(vc, m, to.subtract(sb), cb);
    }

    private static int colour(double strength) { return (int) (255 * STRONG * Math.min(1, strength)) << 24 | 0xFFFFFF; }

    private static void corner(VertexConsumer vc, Matrix4f m, Vec3 at, int colour) { vc.addVertex(m, (float) at.x, (float) at.y, (float) at.z).setColor(colour); }
}

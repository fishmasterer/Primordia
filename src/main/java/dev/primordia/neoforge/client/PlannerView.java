package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.PlanView;
import dev.primordia.core.moment.Ease;
import dev.primordia.neoforge.Primordia;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The planner's map mode (docs/planner.md): while its screen is open over the player's own town, the view stands high above it, and what the
 * planner has to say is drawn on the plots themselves. The player stays at the Hall. It all ends with the screen.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PlannerView {
    private PlannerView() {}

    /** How long the view takes to rise from the player's eyes, in milliseconds. */
    private static final long RISE = 700;

    /** Something laid over some plots: a plate on the ground, or with {@code whole} a veil over all that stands there. {@code edge} is an outline's colour, 0 for none. */
    record Mark(List<CityPlan.Plot> plots, int fill, int edge, boolean whole) {}

    @Nullable private static PlanView view;
    private static BlockPos hall = BlockPos.ZERO;
    private static double farthest;
    private static int edge;
    private static long since;
    @Nullable private static Vec3 fromEye;
    private static float fromYaw, fromPitch;
    private static List<Mark> marks = List.of();
    private static List<GhostBlocks.Ghost> ghost = List.of();
    /** The ground and the top of what stands on it, by plot, until the planner is sent again. */
    private static final Map<CityPlan.Plot, int[]> HEIGHTS = new HashMap<>();

    /** Whether the view is above the town. */
    public static boolean on() {
        return view != null && Minecraft.getInstance().screen instanceof PlannerScreen;
    }

    /**
     * Puts the view over the town whose Hall is here, or says no: when the land isn't loaded that far, or the player sees too short a way.
     * A view that is there already stays as the player left it.
     */
    static boolean over(BlockPos at, int rings) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        int out = CityPlan.edge(rings) + 2;
        if (view != null && hall.equals(at) && edge == out) return true;
        for (int i = 0; i < 4; i++) if (!mc.level.hasChunkAt(at.offset((i & 1) == 0 ? -out : out, 0, (i & 2) == 0 ? -out : out))) return false;
        PlanView v = PlanView.whole(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, out, aspect(mc), mc.options.getEffectiveRenderDistance() * 16);
        if (v == null) return false;
        if (view == null) {
            Camera c = mc.gameRenderer.getMainCamera();
            fromEye = mc.player.getEyePosition();
            fromYaw = c.getYRot();
            fromPitch = c.getXRot();
            since = Util.getMillis();
        }
        view = v;
        hall = at.immutable();
        edge = out;
        farthest = v.dist();
        changed();
        return true;
    }

    static void end() {
        view = null;
        marks = List.of();
        ghost = List.of();
        HEIGHTS.clear();
    }

    /** What stands in the town may have changed. */
    static void changed() {
        HEIGHTS.clear();
    }

    static void show(List<Mark> laid, List<GhostBlocks.Ghost> building) {
        marks = laid;
        ghost = building;
    }

    // ---- moving it ------------------------------------------------------------------------------------------------------

    /** Takes hold of the ground and drags it, by so much of the screen. */
    static void drag(double dx, double dy) {
        if (view == null) return;
        double k = 2 * view.dist() * Math.tan(Math.toRadians(view.fov()) / 2), a = Math.toRadians(view.yaw());
        double right = -dx * k * aspect(Minecraft.getInstance()), ahead = dy * k / Math.sin(Math.toRadians(view.pitch()));
        view = view.at(Mth.clamp(view.x() - Math.cos(a) * right - Math.sin(a) * ahead, hall.getX() - edge, hall.getX() + edge), view.y(),
                Mth.clamp(view.z() - Math.sin(a) * right + Math.cos(a) * ahead, hall.getZ() - edge, hall.getZ() + edge));
    }

    static void turn(double by) {
        if (view != null) view = view.from(view.yaw() + by, view.pitch(), view.dist());
    }

    static void zoom(double by) {
        if (view != null) view = view.from(view.yaw(), view.pitch(), Mth.clamp(view.dist() * Math.pow(0.88, by), PlanView.NEAREST, farthest));
    }

    // ---- between the screen and the world ---------------------------------------------------------------------------------

    private static double aspect(Minecraft mc) {
        return mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight());
    }

    /** The plot under a point of the screen (0 to 1 each way, from the top left): the one what is seen there stands on. */
    @Nullable
    static CityPlan.Plot at(double sx, double sy, int rings) {
        Minecraft mc = Minecraft.getInstance();
        if (view == null || mc.level == null || mc.player == null || rising() < 1) return null;
        double[] e = view.eye(), d = view.ray(sx * 2 - 1, 1 - sy * 2, aspect(mc));
        Vec3 eye = new Vec3(e[0], e[1], e[2]);
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(new Vec3(d[0], d[1], d[2]).scale(farthest * 3)), ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, mc.player));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos at = hit.getBlockPos();
        return CityPlan.plotAt(at.getX() - hall.getX(), at.getZ() - hall.getZ(), rings).orElse(null);
    }

    /** Where the top of what stands on some plots is on the screen, 0 to 1 each way; null when it is out of sight. */
    @Nullable
    static double[] top(List<CityPlan.Plot> plots) {
        if (view == null) return null;
        AABB b = box(plots, true);
        double[] s = view.onScreen((b.minX + b.maxX) / 2, b.maxY, (b.minZ + b.maxZ) / 2, aspect(Minecraft.getInstance()));
        return s == null ? null : new double[]{(s[0] + 1) / 2, (1 - s[1]) / 2};
    }

    /** The ground on a plot, as a building would stand on it, and the top of what is there. */
    private static int[] heights(CityPlan.Plot p) {
        return HEIGHTS.computeIfAbsent(p, q -> {
            Level level = Minecraft.getInstance().level;
            int x0 = hall.getX() + q.minX(), z0 = hall.getZ() + q.minZ(), top = Integer.MIN_VALUE;
            for (int x = 0; x < CityPlan.PLOT; x++) for (int z = 0; z < CityPlan.PLOT; z++) top = Math.max(top, level.getHeight(Heightmap.Types.WORLD_SURFACE, x0 + x, z0 + z));
            return new int[]{ground(level, x0 + CityPlan.PLOT / 2, z0 + CityPlan.PLOT / 2), top};
        });
    }

    /** The first free block over the ground, under any plants and trees. The server sends no height map without leaves. */
    private static int ground(Level level, int x, int z) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
        for (int i = 0; i < 32; i++) {
            BlockState s = level.getBlockState(at);
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && !s.canBeReplaced()) break;
            at.move(0, -1, 0);
        }
        return at.getY() + 1;
    }

    /** The ground a building put on this plot would stand on. */
    static int groundOf(CityPlan.Plot p) {
        return heights(p)[0];
    }

    private static AABB box(List<CityPlan.Plot> plots, boolean whole) {
        double x0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE, low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (CityPlan.Plot p : plots) {
            int[] h = heights(p);
            x0 = Math.min(x0, hall.getX() + p.minX());
            z0 = Math.min(z0, hall.getZ() + p.minZ());
            x1 = Math.max(x1, hall.getX() + p.minX() + CityPlan.PLOT);
            z1 = Math.max(z1, hall.getZ() + p.minZ() + CityPlan.PLOT);
            low = Math.min(low, Math.min(h[0], hall.getY()));
            high = Math.max(high, whole ? h[1] : h[0]);
        }
        return new AABB(x0, whole ? low : high, z0, x1, high + 0.1, z1);
    }

    // ---- the view ---------------------------------------------------------------------------------------------------------

    /** How far the view has risen, 0 to 1. */
    private static double rising() {
        return Ease.soft(0, RISE, Util.getMillis() - since);
    }

    /** Where the camera stands, or null to leave it ({@code CameraMixin}). */
    @Nullable
    public static Vec3 place() {
        if (!on()) return null;
        double[] e = view.eye();
        Vec3 to = new Vec3(e[0], e[1], e[2]);
        double k = rising();
        return fromEye == null || k >= 1 ? to : fromEye.lerp(to, k);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        if (!on()) return;
        double k = rising();
        e.setYaw((float) (view.yaw() - Mth.wrapDegrees(view.yaw() - fromYaw) * (1 - k)));
        e.setPitch((float) Mth.lerp(k, fromPitch, view.pitch()));
        e.setRoll(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (on() && e.usedConfiguredFov()) e.setFOV(Mth.lerp(rising(), e.getFOV(), view.fov()));
    }

    /** From up here the far end of the town would be lost in it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fog(ViewportEvent.RenderFog e) {
        if (!on()) return;
        e.setNearPlaneDistance((float) (farthest * 4));
        e.setFarPlaneDistance((float) (farthest * 6));
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        if (on()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block e) {
        if (on()) e.setCanceled(true);
    }

    /** Nothing but the town and the planner. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hud(RenderGuiEvent.Pre e) {
        if (on()) e.setCanceled(true);
    }

    // ---- on the plots -----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !on() || Minecraft.getInstance().level == null) return; // see HutStakePreview: survives Sodium
        Vec3 cam = e.getCamera().getPosition();
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        VertexConsumer faces = buffers.getBuffer(RenderType.debugQuads());
        for (Mark m : marks) if (m.fill() != 0) fill(faces, pose.last().pose(), box(m.plots(), m.whole()).inflate(m.whole() ? 0.05 : -0.15, 0, m.whole() ? 0.05 : -0.15), m.fill(), m.whole());
        buffers.endBatch(RenderType.debugQuads());
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        for (Mark m : marks) if (m.edge() != 0) {
            AABB b = box(m.plots(), m.whole()).inflate(m.whole() ? 0.1 : -0.15, 0, m.whole() ? 0.1 : -0.15);
            LevelRenderer.renderLineBox(pose, lines, b, (m.edge() >> 16 & 255) / 255f, (m.edge() >> 8 & 255) / 255f, (m.edge() & 255) / 255f, 1);
        }
        buffers.endBatch(RenderType.lines());
        pose.popPose();
        GhostBlocks.render(pose, cam, ghost, 0.7f);
    }

    /** The top of a box, and its sides too if it is a whole one. */
    private static void fill(VertexConsumer v, Matrix4f m, AABB b, int c, boolean sides) {
        float x0 = (float) b.minX, x1 = (float) b.maxX, y0 = (float) b.minY, y1 = (float) b.maxY, z0 = (float) b.minZ, z1 = (float) b.maxZ;
        quad(v, m, c, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        if (!sides) return;
        quad(v, m, c, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(v, m, c, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1);
        quad(v, m, c, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
        quad(v, m, c, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(VertexConsumer v, Matrix4f m, int c, float... p) {
        for (int i = 0; i < 12; i += 3) v.addVertex(m, p[i], p[i + 1], p[i + 2]).setColor(c);
    }
}

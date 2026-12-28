package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.PadCamera;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.Pads;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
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
import java.util.List;

/**
 * What stands on a pad as the screens over it show it: a Workshop's vehicle, or a ship at its berth ({@link DockScreen}, {@link ShipEditorScreen}). The Workshop's pad as its two screens show it (docs/vehicles.md, "The two screens"): while one of them is open the view
 * stands beside the pad in the world, and the vehicle on the screen is drawn on it. The player stays where they are. A pad
 * that isn't loaded, as when the Planner opens a Workshop far off, has no such view, and the screens draw their own.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class YardView {
    private YardView() {}

    /** A screen that is drawn over the pad. */
    interface Over {}

    /** How long the view takes to go there from the player's eyes, in milliseconds. */
    private static final long GO = 500;
    /** Of the ways round to begin from, the first with this share of a clear view is taken: from the front, either side, then from behind. */
    private static final double CLEAR = 0.85;
    private static final float[] ROUND = {215, 145, 325, 35};

    @Nullable private static BlockPos workshop;
    @Nullable private static VehiclePad pad;
    /** The ship whose berth this is, or null: a new one stands in the middle of the launch pad. */
    @Nullable private static ShipEntity berthed;
    private static boolean ships;
    /** The middle of what stands there, its ground, and the way its nose points as a yaw of the game's. */
    private static double middleX, middleZ, floor, facing;
    private static long since;
    @Nullable private static Vec3 fromEye;
    private static float fromYaw, fromPitch;

    /** What is drawn on the pad in place of the vehicle that stands there; with no layers that one is seen. */
    private static List<ShipPreview.Layer> layers = List.of();
    private static List<ShipPreview.Plate> plates = List.of();
    private static float yaw = 215, pitch = 24, zoom = 1;
    /** Where the middle of the vehicle's foot lies in the build space, how large it is and how far it reaches: all of these are eased. */
    @Nullable private static float[] foot;
    private static float size = 1.5f, radius = 4, middle = 1.5f;
    @Nullable private static float[] lookAt;
    private static float away = 10;
    /** From the build space, in cells, to the screen across and down 0 to 1, as the last frame of the world had it. */
    @Nullable private static Matrix4f seen;

    // ---- for the screens --------------------------------------------------------------------------------------

    /** Turns to the pad of this Workshop, unless the view is there. */
    static void at(BlockPos at) {
        Minecraft mc = Minecraft.getInstance();
        boolean there = on() && at.equals(workshop) && !ships;
        if (there) return;
        workshop = null;
        seen = null;
        if (mc.level == null || mc.player == null || !mc.level.isLoaded(at) || !(mc.level.getBlockState(at).getBlock() instanceof dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlock)) return;
        ships = false;
        berthed = null;
        pad = Pads.of(mc.level, at);
        VehiclePad.Column m = pad.middle();
        stand(mc, at, m.x() + 0.5, m.z() + 0.5, Pads.survey(mc.level, pad).floor(), Math.toDegrees(Math.atan2(-pad.dx(), pad.dz())));
    }

    /** Turns to the berth of a ship: where it stands, or the middle of its launch pad while it has none. */
    static void berth(BlockPos at, @Nullable ShipEntity ship) {
        Minecraft mc = Minecraft.getInstance();
        if (on() && at.equals(workshop) && ships) {
            if (ship != null && ship != berthed) { // another was taken out: the view goes over to it from where it is
                middleX = ship.getX();
                middleZ = ship.getZ();
                floor = ship.getY();
                facing = ship.getYRot();
            }
            berthed = ship;
            return;
        }
        workshop = null;
        seen = null;
        if (mc.level == null || mc.player == null || !mc.level.isLoaded(at)) return;
        ships = true;
        berthed = ship;
        pad = null;
        if (ship != null) stand(mc, at, ship.getX(), ship.getZ(), ship.getY(), ship.getYRot());
        else stand(mc, at, at.getX() + 0.5, at.getZ() + 0.5, at.getY() + 1, mc.player.getYRot());
    }

    private static void stand(Minecraft mc, BlockPos at, double x, double z, double ground, double nose) {
        workshop = at.immutable();
        middleX = x;
        middleZ = z;
        floor = ground;
        facing = nose;
        Camera c = mc.gameRenderer.getMainCamera();
        fromEye = mc.player.getEyePosition();
        fromYaw = c.getYRot();
        fromPitch = c.getXRot();
        since = Util.getMillis();
        layers = List.of();
        plates = List.of();
        foot = lookAt = null;
        zoom = 1;
        away = 0;
        if (ships) {
            radius = 9;
            middle = 2;
        }
        pitch = 24;
        yaw = ROUND[0];
        for (float a : ROUND) {
            double far = PadCamera.fit(radius, aspect(), 1);
            if (clear(camera(), a, pitch, far) >= far * CLEAR) {
                yaw = a;
                break;
            }
        }
    }

    /** Whether the view is at a pad. */
    public static boolean on() {
        return workshop != null && Minecraft.getInstance().screen instanceof Over;
    }

    static float yaw() {
        return yaw;
    }

    /** Looks from these angles, this near. */
    static void from(float round, float down, float near) {
        yaw = round;
        pitch = down;
        zoom = near;
    }

    /**
     * What stands on the pad. {@code whole} is what the view is fitted to.
     *
     * @param still keeps the vehicle where it is on the pad, however it changes
     * @param spot  what to look at, in cells, or null for the middle of it
     */
    static void show(ShipLayout whole, List<ShipPreview.Layer> of, List<ShipPreview.Plate> marks, boolean still, @Nullable float[] spot) {
        layers = List.copyOf(of);
        plates = List.copyOf(marks);
        lookAt = spot;
        if (whole.modules().isEmpty()) return;
        ShipMesh.Model m = ShipMesh.model(whole);
        float[] to = {-m.origin()[0] / 16f / (float) ShipLayout.ACROSS, -m.origin()[1] / 16f / (float) ShipLayout.UP, -m.origin()[2] / 16f / (float) ShipLayout.ACROSS};
        float big = ships ? (float) ShipLayout.ACROSS : (float) FrameStats.size(whole), tall = ships ? (float) m.frame().high() : (float) (m.frame().high() / ShipLayout.UP) * big;
        float wide = (float) (Math.hypot(m.frame().hl(), m.frame().hw()) / ShipLayout.ACROSS) * big;
        float reach = Math.max(2.5f, (float) Math.hypot(wide, tall / 3));
        if (foot == null) {
            foot = to;
            size = big;
            radius = reach;
            middle = tall / 2;
        } else if (!still) {
            for (int k = 0; k < 3; k++) foot[k] += (to[k] - foot[k]) * 0.2f;
            size += (big - size) * 0.2f;
            radius += (reach - radius) * 0.2f;
            middle += (tall / 2 - middle) * 0.2f;
        }
    }

    /** How far a ship's gear and ramp are folded up, 0 to 1, and how bright its engines are; and who sits in it. */
    private static float[] motion = {0, 0, 1};
    @Nullable private static java.util.function.Consumer<PoseStack> pilot;

    /**
     * What moves on a ship that a screen draws here, until it is told otherwise.
     *
     * @param now   as {@link #motion}, or null for a ship at rest
     * @param sits  draws whoever sits in it, with the pose at the build space's corner, a cell a unit; or null
     */
    static void alive(@Nullable float[] now, @Nullable java.util.function.Consumer<PoseStack> sits) {
        motion = now == null ? new float[]{0, 0, 1} : now;
        pilot = sits;
    }

    /** Nothing of the screen's: the vehicle that stands on the pad, whose layout this is. */
    static void parked(ShipLayout whole) {
        show(whole, List.of(), List.of(), false, null);
    }

    /** From the build space, in cells, to a screen this large, to be divided through by its w; a larger z is nearer. Null before the first frame. */
    @Nullable
    static Matrix4f view(int width, int height) {
        return seen == null ? null : new Matrix4f().scale(width, height, 1).mul(seen);
    }

    /** How many pixels of a screen this high a cell takes at the vehicle. */
    static float cell(int height) {
        return (float) (height * size / (2 * Math.max(1, away) * Math.tan(Math.toRadians(PadCamera.FOV) / 2)));
    }

    /** Whether a vehicle in the world isn't drawn, since something else stands in its place. */
    static boolean hides(ShipEntity s) {
        return on() && ships && !layers.isEmpty() && s == berthed;
    }

    static boolean hides(VehicleEntity v) {
        return on() && !ships && !layers.isEmpty() && pad.holds(v.getX(), v.getY(), v.getZ());
    }

    /** Whether what a Workshop builds isn't drawn on its pad, for the same reason. */
    static boolean covers(BlockPos at) {
        return on() && !layers.isEmpty() && at.equals(workshop);
    }

    // ---- the camera -------------------------------------------------------------------------------------------

    private static double aspect() {
        var w = Minecraft.getInstance().getWindow();
        return w.getWidth() / (double) Math.max(1, w.getHeight());
    }

    /** What is looked at: the middle of the vehicle, or a part of it, a little low so that the row at the foot of the screen hides nothing. */
    private static PadCamera camera() {
        double x = middleX, y = floor + middle, z = middleZ;
        if (lookAt != null && foot != null) {
            double f = Math.toRadians(-facing), dx = (lookAt[0] - foot[0]) * size, dz = (lookAt[2] - foot[2]) * size;
            x += dx * Math.cos(f) + dz * Math.sin(f);
            z += -dx * Math.sin(f) + dz * Math.cos(f);
            y = floor + (lookAt[1] - foot[1]) * size;
        }
        return new PadCamera(x, y - Math.max(1, away) * 0.045, z, facing);
    }

    /** How far off the eye can stand that way with nothing before it. */
    private static double clear(PadCamera c, float round, float down, double far) {
        Minecraft mc = Minecraft.getInstance();
        double[] e = c.eye(round, down, far);
        Vec3 from = new Vec3(c.x(), c.y() + 1, c.z());
        var hit = mc.level.clip(new ClipContext(from, new Vec3(e[0], e[1], e[2]), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS ? far : Math.max(2, hit.getLocation().distanceTo(from) - 0.4);
    }

    private static double gone() {
        return Ease.soft(0, GO, Util.getMillis() - since);
    }

    /** Where the camera stands, or null to leave it ({@code CameraMixin}). */
    @Nullable
    public static Vec3 place() {
        Minecraft mc = Minecraft.getInstance();
        if (!on() || mc.level == null || mc.player == null) return null;
        PadCamera c = camera();
        float to = (float) clear(c, yaw, pitch, PadCamera.fit(radius, aspect(), zoom));
        away = away <= 0 || to < away ? to : away + (to - away) * 0.15f; // never a frame inside a wall
        double[] e = c.eye(yaw, pitch, away);
        Vec3 at = new Vec3(e[0], e[1], e[2]);
        double k = gone();
        return fromEye == null || k >= 1 ? at : fromEye.lerp(at, k);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        if (!on()) return;
        double k = gone(), to = camera().look(yaw);
        e.setYaw((float) (to - Mth.wrapDegrees(to - fromYaw) * (1 - k)));
        e.setPitch((float) Mth.lerp(k, fromPitch, pitch));
        e.setRoll(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (on() && e.usedConfiguredFov()) e.setFOV(Mth.lerp(gone(), e.getFOV(), PadCamera.FOV));
    }

    /** Before PlayerFormClient, which draws a creature's own limb in the hand's place. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void hand(RenderHandEvent e) {
        if (on()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block e) {
        if (on()) e.setCanceled(true);
    }

    /** Nothing but the pad and the screen. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hud(RenderGuiEvent.Pre e) {
        if (on()) e.setCanceled(true);
    }

    // ---- on the pad -------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !on() || foot == null) return; // see HutStakePreview: survives Sodium
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        ps.pushPose();
        ps.translate(middleX - cam.x, floor - cam.y, middleZ - cam.z);
        ps.mulPose(Axis.YP.rotationDegrees((float) -facing));
        ps.scale(size, ships ? (float) ShipLayout.UP : size, size);
        ps.translate(-foot[0], -foot[1], -foot[2]);
        Matrix4f grid = new Matrix4f(ps.last().pose());
        // The game's clip space goes from -1 to 1 up the screen and away from the eye.
        seen = new Matrix4f().translate(0.5f, 0.5f, 0).scale(0.5f, -0.5f, -2000).mul(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).mul(grid);
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(middleX, floor + 1, middleZ));
        if (pilot != null && !layers.isEmpty()) { // before the glass
            ps.pushPose();
            pilot.accept(ps);
            ps.popPose();
        }
        ShipClient.ShipRenderer.glowLevel = motion[2];
        for (ShipPreview.Layer l : layers) if (l.alpha() >= 1) layer(ps, l, light);
        ShipClient.ShipRenderer.glowLevel = 1;
        var sheet = buffers.getBuffer(RenderType.textBackground());
        for (ShipPreview.Plate p : plates) p.draw(sheet, grid);
        buffers.endBatch(RenderType.textBackground());
        for (ShipPreview.Layer l : layers) if (l.alpha() < 1) layer(ps, l, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }

    /** One of them in the build space, a cell a unit. */
    private static void layer(PoseStack ps, ShipPreview.Layer l, int light) {
        if (l.ship().modules().isEmpty()) return;
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        int paint = ships ? ShipClient.speciesPaint(Minecraft.getInstance().player) : VehicleLooks.DEFAULT.accent();
        float[] o = ShipMesh.model(l.ship()).origin();
        ps.pushPose();
        ps.scale(1 / (float) ShipLayout.ACROSS, 1 / (float) ShipLayout.UP, 1 / (float) ShipLayout.ACROSS);
        ps.translate(-o[0] / 16f, -o[1] / 16f, -o[2] / 16f);
        if (l.alpha() >= 1) ShipClient.ShipRenderer.draw(l.ship(), ps, buffers, light, OverlayTexture.NO_OVERLAY, paint, motion[0], motion[1]);
        else {
            buffers.endBatch(); // the tint is for all that is drawn next
            RenderSystem.setShaderColor(1, 1, 1, l.alpha());
            ShipClient.ShipRenderer.faint(l.ship(), ps, buffers, paint);
        }
        buffers.endBatch();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        ps.popPose();
    }
}

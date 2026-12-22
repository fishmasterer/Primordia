package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.SteerRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * The pilot's hands and eyes: the ship comes round to where they look, a key lets them look about without that, and the view
 * stands in the cockpit or behind the whole ship. Only the pilot's own view goes with the ship; everyone else looks freely.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class HelmClient {
    private HelmClient() {}

    /** Look about without steering, for as long as it is held (or until it is pressed again, with {@code lookAroundToggle}). */
    public static final KeyMapping LOOK = new KeyMapping("key.primordia.look_around", GLFW.GLFW_KEY_LEFT_ALT, "key.categories.primordia");
    /** The same key sidesteps on foot: each counts only where it does something. */
    private static final IKeyConflictContext ABOARD = where(true), AFOOT = where(false);

    private static IKeyConflictContext where(boolean aboard) {
        return new IKeyConflictContext() {
            @Override
            public boolean isActive() {
                LocalPlayer p = Minecraft.getInstance().player;
                return (p != null && p.getVehicle() instanceof ShipEntity) == aboard && Minecraft.getInstance().screen == null;
            }

            @Override
            public boolean conflicts(IKeyConflictContext other) {
                return other == this || other != ABOARD && other != AFOOT;
            }
        };
    }


    private static boolean looking, back;
    /** The pilot's look up or down when they began to look about: the ship goes on that way. */
    private static float pitch;
    private static long frameAt;

    /** What {@link ShipEntity} asks of the pilot on this computer. */
    static final ShipEntity.Helm HELM = new ShipEntity.Helm() {
        @Override
        public boolean byView() {
            return PrimordiaConfig.get(PrimordiaClientConfig.STEER_BY_LOOKING);
        }

        @Override
        public boolean looking() {
            return looking || back;
        }

        @Override
        public float pitch(Player p) {
            return looking || back ? pitch : p.getXRot();
        }
    };

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        LOOK.setKeyConflictContext(ABOARD);
        EvadeClient.EVADE.setKeyConflictContext(AFOOT);
        e.register(LOOK);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre e) {
        LocalPlayer p = Minecraft.getInstance().player;
        boolean flies = p != null && p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p, was = looking;
        boolean pressed = false;
        while (LOOK.consumeClick()) pressed = true;
        if (!flies) {
            looking = back = false;
            return;
        }
        looking = PrimordiaConfig.get(PrimordiaClientConfig.LOOK_AROUND_TOGGLE) ? was != pressed : LOOK.isDown();
        if (looking && !was && !back) pitch = p.getXRot();
        if (looking) back = false;
        else if (was) back = true;
    }

    /** After looking about, the view swings back to the nose, and only then does the ship follow it again. */
    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre e) {
        long now = net.minecraft.Util.getMillis();
        double dt = Math.min(0.1, (now - frameAt) / 1000.0);
        frameAt = now;
        LocalPlayer p = Minecraft.getInstance().player;
        if (!back || p == null || !(p.getVehicle() instanceof ShipEntity s)) return;
        double yaw = SteerRules.wrap(s.getViewYRot(e.getPartialTick().getGameTimeDeltaPartialTick(false)) - p.getYRot()), up = pitch - p.getXRot(), k = 1 - Math.exp(-dt * 14);
        p.turn(yaw * k / 0.15, up * k / 0.15);
        if (Math.abs(yaw) < 1.5 && Math.abs(up) < 1.5) back = false;
    }

    // ---- the view ---------------------------------------------------------------------------------------------

    /** The ship whose inside is all round the picture: the one the viewer sits in, in first person. */
    static boolean inside(ShipEntity s) {
        Minecraft mc = Minecraft.getInstance();
        return mc.getCameraEntity() != null && mc.getCameraEntity().getVehicle() == s && mc.options.getCameraType().isFirstPerson() && s.work() == null;
    }

    private static boolean level(ShipEntity s) {
        return inside(s) && !PrimordiaConfig.get(PrimordiaClientConfig.SHIP_LEANS);
    }

    /** Turns a pose at a ship's place to how the ship lies: its heading, its nose and its bank. */
    static void lie(PoseStack pose, ShipEntity s, float partial) {
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, s.yRotO, s.getYRot())));
        if (level(s)) return;
        double middle = s.model().frame().high() / 2;
        pose.translate(0, middle, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-s.nose(partial)));
        pose.mulPose(Axis.ZP.rotationDegrees(s.bank(partial)));
        pose.translate(0, -middle, 0);
    }

    /** A place on a ship, as its model has it, in the world. */
    static Vec3 onShip(ShipEntity s, double[] at, float partial) {
        PoseStack pose = new PoseStack();
        lie(pose, s, partial);
        Vector3f v = pose.last().pose().transformPosition(new Vector3f((float) at[0], (float) at[1], (float) at[2]));
        return s.getPosition(partial).add(v.x, v.y, v.z);
    }

    /** How far behind the ship the view stood last, and when. */
    private static double stands;
    private static long stoodAt;

    /** Where the camera stands for someone in a ship, or null to leave it. Called by the camera itself once it has its angles. */
    public static Vec3 view(Camera camera, BlockGetter level, Entity viewer, boolean detached, float partial) {
        if (!(viewer.getVehicle() instanceof ShipEntity s) || s.work() != null) return null;
        if (!detached) return onShip(s, ShipCockpit.eye(s, viewer), partial);
        ShipMesh.Frame f = s.model().frame();
        Vec3 from = s.getPosition(partial).add(0, f.high() * 0.5 + 0.4, 0);
        Vec3 away = new Vec3(camera.getLookVector()).scale(-1);
        double far = SteerRules.behind(f.hl(), f.hw(), f.high());
        double room = far;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = from.add(((i & 1) * 2 - 1) * 0.15, ((i >> 1 & 1) * 2 - 1) * 0.15, ((i >> 2 & 1) * 2 - 1) * 0.15);
            HitResult hit = level.clip(new ClipContext(corner, corner.add(away.scale(far)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, s));
            if (hit.getType() != HitResult.Type.MISS) room = Math.min(room, hit.getLocation().distanceTo(from));
        }
        // In at once, so it is never inside a hill; back out at its ease, so that treetops going by don't make it jump.
        long now = net.minecraft.Util.getMillis();
        stands = room < stands || now - stoodAt > 250 ? room : stands + (room - stands) * (1 - Math.exp(-(now - stoodAt) / 350.0));
        stoodAt = now;
        return from.add(away.scale(stands));
    }

    /** In the cockpit the picture tips with the ship, less than the ship does. */
    @SubscribeEvent
    public static void tip(ViewportEvent.ComputeCameraAngles e) {
        Entity viewer = e.getCamera().getEntity();
        if (viewer != null && viewer.getVehicle() instanceof ShipEntity s && inside(s) && !level(s)) {
            double off = SteerRules.wrap(e.getYaw() - Mth.rotLerp((float) e.getPartialTick(), s.yRotO, s.getYRot()));
            e.setRoll((float) (e.getRoll() + s.bank((float) e.getPartialTick()) * 0.7 * Math.cos(Math.toRadians(off))));
        }
    }

    /** Hands are on the controls: neither they nor what they hold are in the picture. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hand(RenderHandEvent e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && p.getVehicle() instanceof ShipEntity) e.setCanceled(true);
    }

    // ---- the others aboard ------------------------------------------------------------------------------------

    /** Fits a body to its seat and tips it with the ship. Looks only: what it can be hit by, and its name, stay as they are. */
    static void sit(LivingEntity e, PoseStack pose, float partial, double length) {
        if (!(e.getVehicle() instanceof ShipEntity s)) return;
        double middle = s.model().frame().high() / 2;
        Vec3 seat = e.getPosition(partial).subtract(s.getPosition(partial));
        float yaw = -Mth.rotLerp(partial, s.yRotO, s.getYRot());
        pose.translate(-seat.x, -seat.y + middle, -seat.z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.mulPose(Axis.XP.rotationDegrees(-s.nose(partial)));
        pose.mulPose(Axis.ZP.rotationDegrees(s.bank(partial)));
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.translate(seat.x, seat.y - middle, seat.z);
        float k = (float) SteerRules.seated(e.getBbWidth(), e.getBbHeight(), length);
        pose.scale(k, k, k);
    }

    /** Draws a player as the creature they are, small enough for a cockpit and looking out of it, at the pose: for the Shipyard. */
    static void sitFor(net.minecraft.world.entity.player.Player p, PoseStack pose, float partial) {
        float k = (float) SteerRules.seated(p.getBbWidth(), p.getBbHeight(), Math.max(p.getBbWidth(), 1.5 * p.getBbHeight()));
        pose.scale(k, k, k);
        float[] was = {p.getYRot(), p.yRotO, p.yBodyRot, p.yBodyRotO, p.yHeadRot, p.yHeadRotO, p.getXRot(), p.xRotO};
        p.setYRot(0);
        p.yRotO = p.yBodyRot = p.yBodyRotO = p.yHeadRot = p.yHeadRotO = 0;
        p.setXRot(0);
        p.xRotO = 0;
        var mc = net.minecraft.client.Minecraft.getInstance();
        var draw = mc.getEntityRenderDispatcher();
        draw.setRenderShadow(false);
        try {
            draw.render(p, 0, 0, 0, 0, partial, pose, mc.renderBuffers().bufferSource(), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
        } finally {
            draw.setRenderShadow(true);
            p.setYRot(was[0]);
            p.yRotO = was[1];
            p.yBodyRot = was[2];
            p.yBodyRotO = was[3];
            p.yHeadRot = was[4];
            p.yHeadRotO = was[5];
            p.setXRot(was[6]);
            p.xRotO = was[7];
        }
        mc.renderBuffers().bufferSource().endBatch();
    }

    /** Creatures aboard; players drawn as their own creature do the same in {@link PlayerFormClient}. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void before(RenderLivingEvent.Pre<?, ?> e) {
        if (!(e.getEntity().getVehicle() instanceof ShipEntity)) return;
        e.getPoseStack().pushPose();
        sit(e.getEntity(), e.getPoseStack(), e.getPartialTick(), e.getEntity().getBbWidth());
    }

    @SubscribeEvent
    public static void after(RenderLivingEvent.Post<?, ?> e) {
        if (e.getEntity().getVehicle() instanceof ShipEntity) e.getPoseStack().popPose();
    }
}

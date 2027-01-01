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
    /** Lets the throttle go to nothing, and boosts. On foot these keys are abilities. */
    public static final KeyMapping CUT = new KeyMapping("key.primordia.cut_throttle", GLFW.GLFW_KEY_X, "key.categories.primordia"),
            BOOST = new KeyMapping("key.primordia.boost", GLFW.GLFW_KEY_R, "key.categories.primordia"),
            /** Turns the autopilot on and off, from any seat of someone who may fly. */
            AUTO = new KeyMapping("key.primordia.autopilot", GLFW.GLFW_KEY_Z, "key.categories.primordia");
    /** The same key sidesteps on foot, and another gives up while downed: each counts only where it does something. */
    private static final IKeyConflictContext ABOARD = where(() -> !GiveUpClient.downed() && aboard()),
            AFOOT = where(() -> !GiveUpClient.downed() && !aboard()), DOWNED = where(GiveUpClient::downed);

    private static boolean aboard() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof ShipEntity;
    }

    /** For a key whose own is a ship's key too at first, as O is for the party and for docking: aboard, the ship's goes first. */
    private static IKeyConflictContext gives(KeyMapping mine) {
        KeyMapping[] ships = {ShipPowerClient.SEAT, ShipPowerClient.INSIDE, ShipPowerClient.DOCK, ShipPowerClient.MARK, ShipPowerClient.HAIL};
        return new IKeyConflictContext() {
            @Override
            public boolean isActive() {
                return !aboard() || java.util.Arrays.stream(ships).noneMatch(k -> k.getKey().equals(mine.getKey()));
            }

            @Override
            public boolean conflicts(IKeyConflictContext other) {
                return other != ABOARD;
            }
        };
    }

    private static IKeyConflictContext where(java.util.function.BooleanSupplier here) {
        return new IKeyConflictContext() {
            @Override
            public boolean isActive() {
                return here.getAsBoolean() && Minecraft.getInstance().screen == null;
            }

            @Override
            public boolean conflicts(IKeyConflictContext other) {
                return other == this || other != ABOARD && other != AFOOT && other != DOWNED;
            }
        };
    }


    private static boolean looking, back;
    /** Forward held last tick, and the tick count left in which a second press of it boosts (vanilla's sprint tap). */
    private static boolean forwardWas;
    private static int tapLeft;
    /** As vanilla's double-tap to sprint: the second press within this many ticks. */
    static final int TAP_TICKS = 7;
    /** The pilot's look up or down when they began to look about: the ship goes on that way. */
    private static float pitch;
    private static long frameAt;
    /** The autopilot had the ship last tick, and whether every key that steers has been let go since: only a new press takes the ship back. */
    private static boolean autoWas, letGo;

    /** What {@link ShipEntity} asks of the pilot on this computer. */
    static final ShipEntity.Helm HELM = new ShipEntity.Helm() {
        @Override
        public boolean byView() {
            return PrimordiaConfig.get(PrimordiaClientConfig.STEER_BY_LOOKING);
        }

        @Override
        public boolean throttleStays() {
            return PrimordiaConfig.get(PrimordiaClientConfig.THROTTLE_STAYS);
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
        for (KeyMapping k : new KeyMapping[]{CUT, BOOST, AUTO}) {
            k.setKeyConflictContext(ABOARD);
            e.register(k);
        }
        for (KeyMapping k : new KeyMapping[]{EvadeClient.EVADE, PlayerFormClient.ABILITY[0], PlayerFormClient.ABILITY[1], PlayerFormClient.STYLE_ABILITY}) k.setKeyConflictContext(AFOOT);
        for (KeyMapping k : new KeyMapping[]{PlayerFormClient.PARTY, PlayerFormClient.SKILLS, PlayerFormClient.STANCE, PlayerFormClient.HEAVY, PlayerFormClient.BURROW}) k.setKeyConflictContext(gives(k));
        e.register(LOOK);
        GiveUpClient.GIVE_UP.setKeyConflictContext(DOWNED);
        e.register(GiveUpClient.GIVE_UP);
        e.register(GateClient.LEAVE);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre e) {
        LocalPlayer p = Minecraft.getInstance().player;
        boolean flies = p != null && p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p, was = looking;
        boolean pressed = false;
        while (LOOK.consumeClick()) pressed = true;
        boolean cut = false, boost = false;
        while (CUT.consumeClick()) cut = true;
        while (BOOST.consumeClick()) boost = true;
        while (AUTO.consumeClick()) if (p != null && p.getVehicle() instanceof ShipEntity s) auto(!s.auto());
        // One key for both, as a player may set it: it docks where there is something to dock with, and boosts elsewhere.
        boolean docks = boost && flies && ShipPowerClient.DOCK.consumeClick();
        if (docks) {
            while (ShipPowerClient.DOCK.consumeClick()) { }
            boost = false;
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.AskDock(true));
        }
        if (!flies) {
            autoWas = false;
            looking = back = false;
            forwardWas = false;
            tapLeft = 0;
            return;
        }
        if (((ShipEntity) p.getVehicle()).auto()) {
            // They look about as they like; any key that flies the ship takes it back.
            boolean steers = p.input.forwardImpulse != 0 || p.input.leftImpulse != 0 || ShipEntity.climbKey.getAsBoolean() || ShipEntity.sinkKey.getAsBoolean();
            if (!autoWas) letGo = false;
            autoWas = looking = true;
            back = false;
            pitch = 0;
            if (letGo && steers || cut || boost) {
                auto(false);
                letGo = false; // asked once
            } else if (!steers) letGo = true;
            return;
        }
        if (autoWas) {
            autoWas = looking = was = false;
            back = true;
            ((ShipEntity) p.getVehicle()).takeOver();
        }
        // Minecraft's own way to sprint, double-tapping forward, boosts too, beside the boost key.
        boolean forward = Minecraft.getInstance().options.keyUp.isDown();
        if (forward && !forwardWas) {
            if (tapLeft > 0) {
                boost = true;
                tapLeft = 0;
            } else tapLeft = TAP_TICKS;
        } else if (tapLeft > 0) tapLeft--;
        forwardWas = forward;
        ShipEntity ship = (ShipEntity) p.getVehicle();
        if (cut) ship.cut();
        if (boost && ship.boostReady() >= 1) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.Boost());
        looking = PrimordiaConfig.get(PrimordiaClientConfig.LOOK_AROUND_TOGGLE) ? was != pressed : LOOK.isDown();
        if (looking && !was && !back) pitch = p.getXRot();
        if (looking) back = false;
        else if (was) back = true;
    }

    /** Asks for the autopilot, or to have the ship back. */
    static void auto(boolean on) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.Autopilot.Press(on));
    }

    /** Lets the throttle go to nothing, from the action wheel. */
    static void cut() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p) s.cut();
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
    /** How far the ship has drawn away from the view, as a share of that: a little at speed, more on a boost. */
    private static double drawn;
    private static long stoodAt;

    /** Where the camera stands for someone in a ship, or null to leave it. Called by the camera itself once it has its angles. */
    public static Vec3 view(Camera camera, BlockGetter level, Entity viewer, boolean detached, float partial) {
        if (!(viewer.getVehicle() instanceof ShipEntity s) || s.work() != null) return null;
        if (!detached) return onShip(s, ShipCockpit.eye(s, viewer), partial);
        ShipMesh.Frame f = s.model().frame();
        Vec3 middle = s.getPosition(partial).add(0, f.high() * 0.5 + 0.4, 0);
        Vec3 away = new Vec3(camera.getLookVector()).scale(-1), up = new Vec3(camera.getUpVector());
        long now = net.minecraft.Util.getMillis();
        double dt = Math.min(0.25, (now - stoodAt) / 1000.0), pace = Math.min(1.35, s.position().subtract(s.xo, s.yo, s.zo).length() / Math.max(0.01, s.fullSpeed(dev.primordia.neoforge.voyage.space.Deep.is(s.level()))));
        drawn += (0.1 * pace + (s.boosting() ? 0.12 : 0) - drawn) * (1 - Math.exp(-dt / 0.5));
        double far = SteerRules.behind(f.hl(), f.hw(), f.high()) * (1 + drawn);
        Vec3 nose = Vec3.directionFromRotation(0, Mth.rotLerp(partial, s.yRotO, s.getYRot()));
        Vec3 top = middle.add(up.scale(SteerRules.over(f.hl(), f.hw(), f.high(), up.y, up.dot(nose), up.x * nose.z - up.z * nose.x, far)));
        HitResult roof = level.clip(new ClipContext(middle, top.add(up.scale(0.3)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, s));
        Vec3 from = roof.getType() == HitResult.Type.MISS ? top : middle.add(up.scale(Math.max(0, roof.getLocation().distanceTo(middle) - 0.3)));
        double room = far;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = from.add(((i & 1) * 2 - 1) * 0.15, ((i >> 1 & 1) * 2 - 1) * 0.15, ((i >> 2 & 1) * 2 - 1) * 0.15);
            HitResult hit = level.clip(new ClipContext(corner, corner.add(away.scale(far)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, s));
            if (hit.getType() != HitResult.Type.MISS) room = Math.min(room, hit.getLocation().distanceTo(from));
        }
        // In at once, so it is never inside a hill; back out at its ease, so that treetops going by don't make it jump.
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

    // ---- the marks in the view from behind ---------------------------------------------------------------------

    private static double fov = 70;
    /** Which way the ship goes, smoothed, in blocks a tick; {@code reach} is how far off what the viewer aims at was last seen to be. */
    private static Vec3 goes = Vec3.ZERO;
    private static double reach;
    private static boolean onTarget;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (e.usedConfiguredFov()) fov = e.getFOV();
    }

    @SubscribeEvent
    public static void aims(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getVehicle() instanceof ShipEntity s) || mc.options.getCameraType().isFirstPerson()) {
            goes = Vec3.ZERO;
            return;
        }
        goes = goes.lerp(new Vec3(s.getX() - s.xo, s.getY() - s.yo, s.getZ() - s.zo), 0.3);
        dev.primordia.neoforge.voyage.ShipTools.Aim a = dev.primordia.neoforge.voyage.ShipTools.aim(mc.player, s, BeltClient.range(s));
        reach = a.end().distanceTo(mc.player.getEyePosition());
        onTarget = a.target() != null;
    }

    /**
     * Seen from behind, the ship has no glass to look through, so the picture says two things itself: where a shot would land,
     * which is not quite the middle as the view stands over the ship, and which way the ship really goes while it comes round.
     */
    @SubscribeEvent
    public static void marks(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Post e) {
        if (!e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !(mc.player.getVehicle() instanceof ShipEntity s) || s.work() != null
                || mc.options.getCameraType() != net.minecraft.client.CameraType.THIRD_PERSON_BACK) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        var g = e.getGuiGraphics();
        if (goes.length() > 0.1) {
            double[] at = onScreen(g, goes.normalize().scale(256));
            if (at != null) way(g, (int) Math.round(at[0]), (int) Math.round(at[1]));
        }
        Vec3 aimed = mc.player.getEyePosition(partial).add(mc.player.getViewVector(partial).scale(reach));
        double[] at = onScreen(g, aimed.subtract(mc.gameRenderer.getMainCamera().getPosition()));
        if (at != null) reticle(g, (int) Math.round(at[0]), (int) Math.round(at[1]), onTarget ? 0xFFFF8A5C : 0xFFE8F4F0);
    }

    /** Where on the screen this player's shots go: the marks behind a ship, else the middle. */
    static double[] aimedAt(net.minecraft.client.gui.GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        double[] at = null;
        if (mc.player != null && mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_BACK)
            at = onScreen(g, mc.player.getEyePosition().add(mc.player.getViewVector(1).scale(reach)).subtract(mc.gameRenderer.getMainCamera().getPosition()));
        return at != null ? at : new double[]{g.guiWidth() / 2.0, g.guiHeight() / 2.0};
    }

    /** Which way over the edge of the screen something this far from the camera is: across and down, 1 long. */
    static double[] wayTo(Vec3 off) {
        Camera c = Minecraft.getInstance().gameRenderer.getMainCamera();
        double x = -off.dot(new Vec3(c.getLeftVector())), y = -off.dot(new Vec3(c.getUpVector())), l = Math.hypot(x, y);
        return l < 1e-6 ? new double[]{0, 1} : new double[]{x / l, y / l};
    }

    /** How many of the screen's pixels a block is at something this far from the camera and in front of it. */
    static double scale(net.minecraft.client.gui.GuiGraphics g, Vec3 off) {
        return g.guiHeight() / 2.0 / Math.tan(Math.toRadians(fov / 2)) / Math.max(0.1, off.dot(new Vec3(Minecraft.getInstance().gameRenderer.getMainCamera().getLookVector())));
    }

    /** Where something this far from the camera is on the screen, or null behind it or off the edge. */
    @org.jetbrains.annotations.Nullable
    static double[] onScreen(net.minecraft.client.gui.GuiGraphics g, Vec3 off) {
        double[] at = project(g, off);
        return at == null || at[0] < 8 || at[1] < 8 || at[0] > g.guiWidth() - 8 || at[1] > g.guiHeight() - 8 ? null : at;
    }

    /** The same past the edges too: null only behind the camera. */
    @org.jetbrains.annotations.Nullable
    static double[] project(net.minecraft.client.gui.GuiGraphics g, Vec3 off) {
        Camera c = Minecraft.getInstance().gameRenderer.getMainCamera();
        double z = off.dot(new Vec3(c.getLookVector()));
        if (z < 0.1) return null;
        double k = g.guiHeight() / 2.0 / Math.tan(Math.toRadians(fov / 2)) / z;
        return new double[]{g.guiWidth() / 2.0 - off.dot(new Vec3(c.getLeftVector())) * k, g.guiHeight() / 2.0 - off.dot(new Vec3(c.getUpVector())) * k};
    }

    /** Four short lines round a dot, with a dark edge so they show against snow and sky. */
    private static void reticle(net.minecraft.client.gui.GuiGraphics g, int x, int y, int colour) {
        for (int pass = 0; pass < 2; pass++) {
            int o = 1 - pass, c = pass == 0 ? 0x90101418 : colour;
            g.fill(x - o, y - o, x + 1 + o, y + 1 + o, c);
            g.fill(x - 9 - o, y - o, x - 4 + o, y + 1 + o, c);
            g.fill(x + 5 - o, y - o, x + 10 + o, y + 1 + o, c);
            g.fill(x - o, y - 9 - o, x + 1 + o, y - 4 + o, c);
            g.fill(x - o, y + 5 - o, x + 1 + o, y + 10 + o, c);
        }
    }

    /** A small open square with wings: the way the ship goes. */
    private static void way(net.minecraft.client.gui.GuiGraphics g, int x, int y) {
        for (int pass = 0; pass < 2; pass++) {
            int o = 1 - pass, c = pass == 0 ? 0x70101418 : 0xFF6AE8D8;
            g.fill(x - 3 - o, y - 3 - o, x + 4 + o, y - 2 + o, c);
            g.fill(x - 3 - o, y + 3 - o, x + 4 + o, y + 4 + o, c);
            g.fill(x - 3 - o, y - 3 - o, x - 2 + o, y + 4 + o, c);
            g.fill(x + 3 - o, y - 3 - o, x + 4 + o, y + 4 + o, c);
            g.fill(x - 8 - o, y - o, x - 3 + o, y + 1 + o, c);
            g.fill(x + 4 - o, y - o, x + 9 + o, y + 1 + o, c);
        }
    }

    // ---- the others aboard ------------------------------------------------------------------------------------

    /** Whether a rider isn't drawn for the viewer, who looks out from another seat of the same ship: the head in front would be all they see. */
    static boolean hides(Entity e) {
        Entity viewer = Minecraft.getInstance().getCameraEntity();
        return e != viewer && e.getVehicle() instanceof ShipEntity s && inside(s) && ShipMesh.inTheWay(s.design(), s.seatOf(e), s.seatOf(viewer));
    }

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
        float k = (float) SteerRules.seated(e.getBbWidth(), dev.primordia.neoforge.form.Movement.drawnHeight(e), length, s.glass());
        pose.scale(k, k, k);
    }

    /** Draws a player as the creature they are, small enough for a cockpit and looking out of it, at the pose: for the Shipyard. */
    static void sitFor(net.minecraft.world.entity.player.Player p, PoseStack pose, float partial, double room) {
        double high = dev.primordia.neoforge.form.Movement.drawnHeight(p);
        float k = (float) SteerRules.seated(p.getBbWidth(), high, Math.max(p.getBbWidth(), 1.5 * high), room);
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
        if (e.isCanceled() || !(e.getEntity().getVehicle() instanceof ShipEntity)) return;
        if (hides(e.getEntity())) {
            e.setCanceled(true); // and then there is no Post
            return;
        }
        e.getPoseStack().pushPose();
        sit(e.getEntity(), e.getPoseStack(), e.getPartialTick(), e.getEntity().getBbWidth());
    }

    @SubscribeEvent
    public static void after(RenderLivingEvent.Post<?, ?> e) {
        if (e.getEntity().getVehicle() instanceof ShipEntity) e.getPoseStack().popPose();
    }
}

package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculatePlayerTurnEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays staged moments ({@link Moment}) for this player: moves and turns the view, draws the bars and fades, holds the
 * controls if the moment takes them, and lets the player hold Jump to skip. One plays at a time. Everything it changes
 * comes back when the moment ends, however it ends.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class MomentPlayer {
    private MomentPlayer() {}

    /** Ticks the skip key is held; ticks the view takes to turn from where the player looked to where the moment looks. */
    private static final int HOLD = 20, TURN = 40;

    private static Moment now;
    private static int ticks, held, turning;
    private static boolean pressed, own, looked, jumpWasDown, jump;
    private static float fromYaw, fromPitch;
    private static CameraType before;
    private static LocalPlayer who;
    private static final List<Toast> toasts = new ArrayList<>();

    /** How much of staged moments this player wants. */
    public static Opening.Length length() { return PrimordiaConfig.get(PrimordiaClientConfig.STAGED_MOMENTS); }

    /** Starts a moment, unless the player turned them off or one that holds the controls is playing. */
    public static boolean play(Moment m, double from) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || length() == Opening.Length.OFF || now != null && now.holds() && !m.holds()) return false;
        stop();
        now = m;
        who = mc.player;
        ticks = (int) Math.round(from * 20);
        held = turning = 0;
        pressed = own = looked = false;
        jumpWasDown = jump = mc.options.keyJump.isDown();
        if (m.holds()) {
            before = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            if (mc.screen instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
            mc.getToasts().clear(); // one already up would hang over the whole scene
        }
        return true;
    }

    /** Moves the one that plays to another second of it. */
    static void seek(Moment m, double to) {
        if (now == m) ticks = (int) Math.round(to * 20);
    }

    public static void stop() {
        Moment m = now;
        if (m == null) return;
        now = null;
        who = null;
        Minecraft mc = Minecraft.getInstance();
        if (before != null) mc.options.setCameraType(before);
        before = null;
        List<Toast> late = List.copyOf(toasts);
        toasts.clear();
        late.forEach(mc.getToasts()::addToast);
        m.ended();
    }

    public static boolean playing() { return now != null; }

    /** Whether a moment has the player's controls. */
    public static boolean holding() { return now != null && now.holds() && !own; }

    private static double seconds(float partial) { return (ticks + partial) / 20.0; }

    private static float partial() { return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false); }

    private static View view(float partial) { return now == null ? null : now.view(Math.min(seconds(partial), now.length()), partial); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (now == null) return;
        if (mc.level == null || mc.player == null || mc.player != who && !now.holds() || !mc.player.isAlive() || !now.alive()
                || !now.holds() && (mc.player.hurtTime > 0 || mc.screen != null)) {
            stop();
            return;
        }
        who = mc.player;
        if (mc.isPaused()) return;
        ticks++;
        double s = seconds(0);
        if (s >= now.length()) {
            stop();
            return;
        }
        if (now.alone(s) && mc.gui.overlayMessageTime > 0) mc.gui.overlayMessageTime++; // it counts down once a tick: it waits until it can be read
        Moment m = now;
        m.tick(s);
        if (now != m) return;
        View v = view(0);
        if (v == null) return;
        if (v.look()) looked = true;
        else if (looked) { // the moment takes the view from where the player was looking
            looked = false;
            turning = TURN;
            fromYaw = mc.player.getYRot();
            fromPitch = mc.player.getXRot();
        } else if (turning > 0) turning--;
        if (!own && v.own() > 0 && m.holds()) { // and gives it back where it looks now
            own = true;
            mc.player.setYRot((float) v.yaw());
            mc.player.setXRot((float) v.pitch());
            mc.player.yRotO = mc.player.getYRot();
            mc.player.xRotO = mc.player.getXRot();
        }
        if (!holding()) return;
        for (KeyMapping key : new KeyMapping[]{mc.options.keyInventory, mc.options.keySwapOffhand, mc.options.keyDrop, mc.options.keyTogglePerspective, mc.options.keyAttack, mc.options.keyUse})
            while (key.consumeClick()) pressed = true;
        boolean down = mc.options.keyJump.isDown();
        if (down && !jump) m.pressed(s);
        jump = down;
        if (now != m) return;
        if (!down) jumpWasDown = false;
        held = down && !jumpWasDown && m.canSkip(s) ? held + 1 : 0;
        if (held >= HOLD) {
            held = 0;
            jumpWasDown = true;
            m.skip();
        }
    }

    // ---- the view -----------------------------------------------------------------------------------------------

    /** Where the camera stands, or null to leave it ({@code CameraMixin}). */
    public static Vec3 place(Camera camera, float partial) {
        View v = view(partial);
        return v == null ? null : new Vec3(v.x(), v.y(), v.z()).lerp(camera.getPosition(), v.own());
    }

    /** Whether the view is from outside the player, so their body shows. */
    public static boolean outside(float partial) {
        View v = view(partial);
        return v != null && v.body();
    }

    /** Whether the view stands somewhere of its own, not in the player's eyes. */
    public static boolean away() {
        View v = view(0);
        return v != null && v.own() < 0.5;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        float pt = (float) e.getPartialTick();
        View v = view(pt);
        if (v == null) return;
        if (!v.look()) {
            double yaw = v.yaw(), pitch = v.pitch();
            if (turning > 0) {
                double k = Ease.soft(0, TURN, TURN - turning + pt);
                yaw = fromYaw + Mth.wrapDegrees(yaw - fromYaw) * k;
                pitch = Mth.lerp(k, fromPitch, pitch);
            }
            e.setYaw((float) (yaw + Mth.wrapDegrees(e.getYaw() - yaw) * v.own()));
            e.setPitch((float) Mth.lerp(v.own(), pitch, e.getPitch()));
        }
        e.setRoll((float) (e.getRoll() + v.roll() * (1 - v.own())));
        double hard = PrimordiaConfig.get(PrimordiaClientConfig.SCREEN_SHAKE) ? v.shake() * Minecraft.getInstance().options.damageTiltStrength().get() : 0;
        if (hard > 0.001) {
            double t = seconds(pt);
            e.setYaw((float) (e.getYaw() + Math.sin(t * 43) * hard * 0.5));
            e.setPitch((float) (e.getPitch() + Math.sin(t * 51 + 1) * hard * 0.6));
            e.setRoll((float) (e.getRoll() + Math.sin(t * 39 + 2) * hard));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        View v = view((float) e.getPartialTick());
        if (v != null && e.usedConfiguredFov() && v.fov() > 0) e.setFOV(Mth.lerp(v.own(), v.fov(), e.getFOV()));
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        if (now != null && (now.holds() || outside(e.getPartialTick()))) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block e) {
        if (holding()) e.setCanceled(true);
    }

    // ---- the screen ---------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void screen(RenderGuiEvent.Pre e) {
        float pt = partial();
        View v = view(pt);
        if (v == null) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        now.overlay(g, seconds(pt));
        // Someone who asked the game for fewer flashes gets half of a white fade.
        fill(g, w, h, 0xFFFBF2, v.white() * (Minecraft.getInstance().options.hideLightningFlash().get() ? 0.5 : 1));
        fill(g, w, h, 0x000000, v.black());
        int bar = (int) Math.round(h * 0.105 * v.bars());
        g.fill(0, 0, w, bar, 0xFF000000);
        g.fill(0, h - bar, w, h, 0xFF000000);
        if (holding() && now.canSkip(seconds(pt)) && (pressed || held > 0 || now.hintAtOnce())) hint(g, w, h, pt);
        g.flush();
        if (now.holds() && (v.bars() > 0 || holding() || now.alone(seconds(pt)))) e.setCanceled(true);
    }

    private static void fill(GuiGraphics g, int w, int h, int rgb, double k) {
        int a = (int) Math.round(255 * Ease.clamp(k));
        if (a > 2) g.fill(0, 0, w, h, a << 24 | rgb);
    }

    private static void hint(GuiGraphics g, int w, int h, float partial) {
        Minecraft mc = Minecraft.getInstance();
        Component line = Component.translatable("primordia.ui.moment.skip", mc.options.keyJump.getTranslatedKeyMessage());
        int wide = mc.font.width(line), x = w - wide - 12, y = h - (int) (h * 0.0525) - 5;
        g.drawString(mc.font, line, x, y, 0xFFB8C4C0, false);
        if (held > 0) g.fill(x, y + 10, x + (int) (wide * Math.min(1, (held + partial) / HOLD)), y + 11, 0xFF7FE8C8);
    }

    // ---- the controls -------------------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void walk(MovementInputUpdateEvent e) {
        if (!holding()) return;
        var in = e.getInput();
        in.forwardImpulse = in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
    }

    /** A sensitivity of minus a third stands the mouse still in vanilla's own sum. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void turn(CalculatePlayerTurnEvent e) {
        if (!holding()) return;
        View v = view(partial());
        if (v != null && !v.look()) e.setMouseSensitivity(-1 / 3.0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void click(InputEvent.InteractionKeyMappingTriggered e) {
        if (!holding()) return;
        e.setSwingHand(false);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void key(InputEvent.Key e) {
        if (e.getAction() == GLFW.GLFW_PRESS && holding()) pressed = true;
    }

    /** Bags and the mod's own screens wait; the pause menu, chat and the like don't. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void open(ScreenEvent.Opening e) {
        Screen s = e.getNewScreen();
        if (s != null && holding() && (s instanceof AbstractContainerScreen<?> || s.getClass().getName().startsWith("dev.primordia"))) e.setCanceled(true);
    }

    /** Pop-ups wait until it is over. */
    @SubscribeEvent
    public static void toast(ToastAddEvent e) {
        if (now == null || !now.holds()) return;
        toasts.add(e.getToast());
        e.setCanceled(true);
    }
}

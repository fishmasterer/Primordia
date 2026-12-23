package dev.primordia.neoforge.client;

import com.mojang.math.Axis;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.ShotFeel;
import dev.primordia.core.companion.Strain;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.network.ShotAimPayload;
import dev.primordia.neoforge.network.ShotFeedbackPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Firing a Space weapon part ({@link ShotFeel}): hold the Spit key to aim and zoom, let go to fire, and the view kicks.
 * Four marks close on the crosshair while it charges and light up when it is ready; a cross tells a hit, blue for a
 * knockout and red for a kill. The kick is the view's alone: where you aim never moves, and it follows the screen shake
 * setting and Minecraft's Damage Tilt.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ShotClient {
    private ShotClient() {}

    /** The Spit key, among the ability keys. */
    static final int KEY = 3;
    private static final int MARK_TICKS = 8;

    /** The shot being wound up, and since when. */
    @Nullable private static Shot charging;
    private static long since, firedAt = -100, markedAt = -100;
    private static Shot fired = Shot.BEAM;
    private static int mark;
    /** The key went down for a shot and is still down. */
    private static boolean held;
    private static double zoomWas, zoom;

    /** How hot your part is, as the server last said. */
    static Strain strain = Strain.COLD;
    private static long refusedAt = -100;

    /** The Space shot your body has, or null. */
    @Nullable static Shot mine() { return Shot.of(PlayerFormClient.selfAbilities()).filter(Shot::fromSpace).orElse(null); }

    static void pressed() { held = true; }

    static void tick(Minecraft mc, boolean down) {
        if (held && (!down || mc.screen != null || mc.player == null)) {
            held = false;
            if (charging != null && mc.player != null) PacketDistributor.sendToServer(new ShotAimPayload(false));
        }
        zoomWas = zoom;
        double to = charging != null && held ? ShotFeel.of(charging).zoom() - 1 : 0;
        zoom += (to - zoom) * 0.4;
        if (Math.abs(zoom) < 0.002) zoom = 0;
        if (charging != null && mc.level != null && mc.level.getGameTime() - since > charging.tell() + ShotFeel.HOLD_TICKS + 40) charging = null; // it never came
    }

    static void feedback(ShotFeedbackPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || msg.shot() < 0 || msg.shot() >= Shot.values().length) return;
        Shot s = Shot.values()[msg.shot()];
        long now = mc.level.getGameTime();
        switch (msg.event()) {
            case ShotFeedbackPayload.CHARGE -> {
                charging = s;
                since = now;
                if (held) PacketDistributor.sendToServer(new ShotAimPayload(true));
            }
            case ShotFeedbackPayload.FIRED -> {
                charging = null;
                held = false;
                fired = s;
                firedAt = now;
            }
            case ShotFeedbackPayload.LOST -> charging = null;
            case ShotFeedbackPayload.TOO_HOT -> {
                held = false;
                refusedAt = now;
                mc.getSoundManager().play(SimpleSoundInstance.forUI(PrimordiaSounds.SHOT_OVERHEAT.get(), 1.6f, 0.25f));
            }
            default -> {
                if (now - markedAt < 3 && msg.event() < mark) return; // a knockout isn't hidden by the hit that made it
                boolean again = now == markedAt && msg.event() == mark; // three sparks at once are one sound
                mark = msg.event();
                markedAt = now;
                if (!again) mc.getSoundManager().play(SimpleSoundInstance.forUI(
                        mark == ShotFeedbackPayload.KNOCKED_OUT ? PrimordiaSounds.MARK_OUT.get() : PrimordiaSounds.MARK_HIT.get(), mark == ShotFeedbackPayload.KILLED ? 0.75f : 1, 0.5f));
            }
        }
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        charging = null;
        strain = Strain.COLD;
        held = false;
        zoom = zoomWas = 0;
        firedAt = markedAt = -100;
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        double z = Mth.lerp(e.getPartialTick(), zoomWas, zoom);
        if (e.usedConfiguredFov() && z > 0) e.setFOV(e.getFOV() / (1 + z));
    }

    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !PrimordiaConfig.get(PrimordiaClientConfig.SCREEN_SHAKE)) return;
        double up = ShotFeel.of(fired).kickAt(mc.level.getGameTime() - firedAt + e.getPartialTick()) * mc.options.damageTiltStrength().get();
        if (up <= 0) return;
        e.setPitch((float) (e.getPitch() - up));
        e.setRoll((float) (e.getRoll() + up * 0.25));
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.CROSSHAIR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "shot"), ShotClient::draw);
        }
    }

    private static void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) return;
        double now = mc.level.getGameTime() + delta.getGameTimeDeltaPartialTick(false);
        if (charging != null) {
            double share = Math.min(1, (now - since) / charging.tell());
            marks(g, 0, (float) (14 - 8 * share), 4, share >= 1 ? 0xFF000000 | ShotFeel.of(charging).colour() : 0xB0FFFFFF);
        }
        // Under the crosshair, how hot the part is; overheated, it blinks red and runs down until it will fire again.
        double hot = ClientState.socialStance ? 0 : strain.at(now);
        if (hot > 0 && mine() != null) {
            int x = g.guiWidth() / 2 - 10, y = g.guiHeight() / 2 + 10;
            boolean blink = strain.overheated() && (now % 10 < 5 || now - refusedAt < 4);
            g.fill(x, y, x + 20, y + 3, 0x80000000);
            g.fill(x, y, x + (int) Math.ceil(20 * hot), y + 3, strain.overheated() ? blink ? 0xFFFF5A3C : 0xFFB03A28 : hot < 0.5 ? 0xD0F2D06B : 0xF0F4A261);
        }
        double age = now - markedAt;
        if (age >= 0 && age < MARK_TICKS) {
            int rgb = mark == ShotFeedbackPayload.KILLED ? 0xE84A3C : mark == ShotFeedbackPayload.KNOCKED_OUT ? 0x4AB8FF : 0xFFFFFF;
            int alpha = (int) (255 * (1 - age / MARK_TICKS));
            if (alpha > 8) marks(g, 45, (float) (4 + age * 0.4), mark == ShotFeedbackPayload.HIT ? 4 : 6, alpha << 24 | rgb);
        }
    }

    /** Four short strokes round the crosshair, {@code gap} from its middle. */
    private static void marks(GuiGraphics g, float turn, float gap, int length, int argb) {
        var pose = g.pose();
        for (int i = 0; i < 4; i++) {
            pose.pushPose();
            pose.translate(g.guiWidth() / 2f, g.guiHeight() / 2f, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(turn + 90 * i));
            pose.translate(-0.5f, gap, 0);
            g.fill(0, 0, 1, length, argb);
            pose.popPose();
        }
    }
}

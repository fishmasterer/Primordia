package dev.primordia.neoforge.client;

import com.mojang.math.Axis;
import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.ShotFeel;
import dev.primordia.core.companion.Strain;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.ShotFeedbackPayload;
import dev.primordia.neoforge.network.ShotTriggerPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Ranged mode: the Spit key turns it on and off for a body with a shooting part. While it is on, attack is the trigger
 * and use aims (held, or tapped to stay aimed), and neither reaches your hands. How each part fires is the server's to
 * keep ({@code PlayerShots}, {@link FireRule}); this sends what your fingers do and shows how it feels ({@link ShotFeel}):
 * a zoom, a kick of the view (never of your aim; it follows the screen shake setting and Minecraft's Damage Tilt), marks
 * round the crosshair that close as you aim or charge, the heat under it, and a cross for a hit, blue for a knockout and
 * red for a kill.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ShotClient {
    private ShotClient() {}

    /** The shot, among the abilities. */
    static final int KEY = 3;
    private static final int MARK_TICKS = 8;
    /** Use let go sooner than this was a tap: you stay aimed until the next one. */
    private static final int TAP_TICKS = 5;

    /** Ranged mode is on, and the shot your body fires in it. */
    private static boolean on;
    @Nullable private static Shot mine;
    /** What the server was last told of the trigger and the aim. */
    private static boolean toldHeld, toldAiming;
    private static boolean stayAimed;
    /** Since when use has been held, in ticks; -1 when it isn't. */
    private static int useHeld = -1;

    /** The shot being wound up, and since when. */
    @Nullable private static Shot charging;
    private static long since, firedAt = -100, markedAt = -100;
    private static Shot fired = Shot.BEAM;
    private static int mark;
    /** How far into the aim the view is, 0 to 1. */
    private static double aimWas, aim;

    /** How hot your part is, as the server last said. */
    static Strain strain = Strain.COLD;
    private static long refusedAt = -100;

    /** The shot your body has, or null. */
    @Nullable static Shot mine() { return Shot.of(PlayerFormClient.selfAbilities()).orElse(null); }

    static boolean on() { return on; }

    /** The shot's key was pressed: false if this body has nothing to shoot. */
    static boolean toggle(Minecraft mc) {
        Shot s = mine();
        if (s == null || mc.player == null) return false;
        on = !on;
        mine = s;
        stayAimed = false;
        useHeld = -1;
        Tidepool.click();
        mc.player.displayClientMessage(on
                ? Component.translatable("primordia.ui.ranged.on", mc.options.keyAttack.getTranslatedKeyMessage(), mc.options.keyUse.getTranslatedKeyMessage(), java.util.Optional.ofNullable(Moves.keyOf(dev.primordia.core.companion.MoveKeys.SHOT)).orElse(PlayerFormClient.GLOW).getTranslatedKeyMessage())
                : Component.translatable("primordia.ui.ranged.off"), true);
        return true;
    }

    /** Whether attack and use are the trigger and the aim now: not in a crew seat, whose tool belt has them, nor while building. */
    private static boolean works(Minecraft mc) {
        return on && mine != null && mc.player != null && !BeltClient.crewing() && !WalkClient.on();
    }

    /** Before Minecraft reads its keys this tick, so a shot never bites, breaks or places, and after Controlify has pressed them. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void keys(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (on) {
            mine = mine();
            if (mine == null || mc.player == null || mc.player.isSpectator() || ClientState.socialStance || ClientForms.self().map(f -> f.downed).orElse(true)) on = false;
        }
        boolean held = false, pulled = false, aiming = false;
        if (works(mc) && mc.screen == null) {
            while (mc.options.keyAttack.consumeClick()) pulled = true;
            while (mc.options.keyUse.consumeClick()) if (useHeld < 0) useHeld = 0;
            held = mc.options.keyAttack.isDown();
            if (mc.options.keyUse.isDown()) useHeld = Math.max(0, useHeld) + 1;
            else if (useHeld >= 0) {
                stayAimed = !stayAimed && useHeld <= TAP_TICKS;
                useHeld = -1;
            }
            aiming = stayAimed || useHeld >= 0;
            if (held || aiming) mc.player.setSprinting(false);
        } else {
            useHeld = -1;
            stayAimed = false;
        }
        if (mc.player != null && (pulled || held != toldHeld || aiming != toldAiming)) PacketDistributor.sendToServer(new ShotTriggerPayload(held, pulled, aiming));
        toldHeld = held;
        toldAiming = aiming;
        aimWas = aim;
        aim += ((aiming ? 1 : 0) - aim) * 0.45;
        if (Math.abs(aim) < 0.005) aim = 0;
        if (charging != null && mc.level != null && mc.level.getGameTime() - since > FireRule.of(charging).charge() + ShotFeel.HOLD_TICKS + 40) charging = null; // it never came
    }

    /** A held trigger never breaks a block or uses an item. */
    @SubscribeEvent
    public static void hands(InputEvent.InteractionKeyMappingTriggered e) {
        if (!(e.isAttack() || e.isUseItem()) || !works(Minecraft.getInstance())) return;
        e.setSwingHand(false);
        e.setCanceled(true);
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
            }
            case ShotFeedbackPayload.FIRED -> {
                charging = null;
                fired = s;
                firedAt = now;
            }
            case ShotFeedbackPayload.LOST -> charging = null;
            case ShotFeedbackPayload.TOO_HOT -> {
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
        on = stayAimed = toldHeld = toldAiming = false;
        useHeld = -1;
        aim = aimWas = 0;
        firedAt = markedAt = -100;
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        double z = mine == null ? 0 : Mth.lerp(e.getPartialTick(), aimWas, aim) * (ShotFeel.of(mine).zoom() - 1);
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
            double share = Math.min(1, (now - since) / FireRule.of(charging).charge());
            marks(g, 0, (float) (14 - 8 * share), 4, share >= 1 ? 0xFF000000 | ShotFeel.of(charging).colour() : 0xB0FFFFFF);
        } else if (works(mc)) { // ranged mode: they open with each shot and close as you aim
            double open = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), aimWas, aim), kick = ShotFeel.of(mine).kickAt(now - firedAt);
            marks(g, 0, (float) (9 - 4 * open + Math.min(4, kick * 1.5)), 4, 0xD0000000 | ShotFeel.of(mine).colour());
        }
        // Under the crosshair, how hot the part is; overheated, it blinks red and runs down until it will fire again.
        double hot = ClientState.socialStance ? 0 : strain.at(now);
        if (hot > 0) {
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

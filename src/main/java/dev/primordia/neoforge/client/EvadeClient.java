package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.EvadePayload;
import dev.primordia.neoforge.network.EvadeStatePayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.function.BooleanSupplier;

/**
 * Client side of the Evade key and the stamina bar. The key braces the moment it goes down, so a parry never waits to see
 * whether it is a tap; let go quickly and it is a sidestep.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class EvadeClient {
    private EvadeClient() {}

    /** Left Alt (Option on a Mac): by the thumb, and used by neither Minecraft nor Primordia. */
    public static final KeyMapping EVADE = new KeyMapping("key.primordia.evade", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, PlayerFormClient.CATEGORY);

    /** Held no longer than this, it was a tap. */
    private static final int TAP_TICKS = 4;
    /** While bracing, the view turns to an attacker this close, this many degrees a tick. */
    private static final double FACE_RANGE = 12, FACE_TURN = 20;

    /** Whether a controller is in use; the Controlify bridge sets it. */
    public static BooleanSupplier onController = () -> false;

    static EvadeStatePayload state = EvadeStatePayload.NONE;
    private static int held = -1;
    /** Whether the use button braces on a battlefield ({@link BattleView#guards}), and whether it is what holds this one: it never sidesteps. */
    private static boolean guarded, byUse;

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { e.register(EVADE); }

        /** Over the health and food rows, whatever their height, and under the held item's name. */
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.AIR_LEVEL, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "stamina"), EvadeClient::bar);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        boolean pressed = false;
        while (EVADE.consumeClick()) pressed = true;
        boolean guard = BattleView.guards(mc);
        if (held < 0) HandsClient.bracesNoMore();
        if (held < 0) byUse = guard && !guarded && !pressed;
        pressed |= byUse;
        guarded = guard;
        if (p == null) {
            held = -1;
            return;
        }
        boolean can = mc.screen == null && usable(p);
        if (held < 0) {
            if (!pressed || !can) return;
            send(EvadePayload.HOLD, 0, 0);
            HandsClient.braces(p);
            held = 0;
        }
        if (!can) {
            send(EvadePayload.RELEASE, 0, 0);
            held = -1;
        } else if (byUse ? !guard : !EVADE.isDown()) {
            if (held <= TAP_TICKS && !byUse) step(p);
            else send(EvadePayload.RELEASE, 0, 0);
            held = -1;
        } else {
            held++;
            HandsClient.braces(p);
            if (held > TAP_TICKS && state.bracing()) {
                p.setSprinting(false);
                faceAttacker(p);
            }
        }
    }

    static boolean usable(LocalPlayer p) {
        return ClientForms.self().isPresent() && !dev.primordia.neoforge.stage.Stages.isSpawnling(p) && !p.isPassenger() && !p.isSpectator();
    }

    /** A sidestep the way the movement keys or the left stick point; from the action wheel too. */
    static void step(LocalPlayer p) {
        float forward = p.input.forwardImpulse, left = p.input.leftImpulse;
        double yaw = Math.toRadians(p.getYRot());
        send(EvadePayload.STEP, (float) (left * Math.cos(yaw) - forward * Math.sin(yaw)), (float) (forward * Math.cos(yaw) + left * Math.sin(yaw)));
    }

    private static void send(int action, float dx, float dz) {
        PacketDistributor.sendToServer(new EvadePayload(action, dx, dz, PrimordiaConfig.get(PrimordiaClientConfig.TIMING_HELP)));
    }

    /** Turns to the nearest wild creature that is winding up or striking: the right stick can rest while you brace. */
    private static void faceAttacker(LocalPlayer p) {
        boolean on = switch (PrimordiaConfig.get(PrimordiaClientConfig.FACE_ATTACKER)) {
            case ON -> true;
            case OFF -> false;
            case CONTROLLER -> onController.getAsBoolean();
        };
        if (!on) return;
        p.level().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(FACE_RANGE),
                        c -> !c.isTame() && (c.combatPhase() == MoveRules.Phase.TELL || c.combatPhase() == MoveRules.Phase.STRIKE))
                .stream().min(Comparator.comparingDouble(p::distanceToSqr))
                .ifPresent(c -> p.setYRot((float) MoveRules.turnToward(p.getYRot(),
                        MoveRules.yawToward(c.getX() - p.getX(), c.getZ() - p.getZ()), FACE_TURN)));
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        state = EvadeStatePayload.NONE;
        ClientState.packFight = dev.primordia.neoforge.network.PackFightPayload.NONE;
        held = -1;
    }

    // ---- the bar --------------------------------------------------------------------------------------------

    private static final int BAR_H = 5, WINDED = 0xFFC8463C;

    private static void bar(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!state.shown() || mc.options.hideGui || mc.player == null || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;
        // As wide as the body's stamina, so a big body's longer bar shows.
        int w = Math.round(state.max() * 0.9f), x = (g.guiWidth() - w) / 2;
        int above = Math.max(mc.gui.leftHeight, mc.gui.rightHeight), y = g.guiHeight() - above - BAR_H + 7;
        g.fill(x - 1, y - 1, x + w + 1, y + BAR_H, state.bracing() ? Tidepool.GILT : 0xFF070D10);
        g.fill(x, y, x + w, y + BAR_H - 1, 0xFF24363A);
        var fill = HudAnim.of("stamina", state.stamina() / (double) Math.max(1, state.max()));
        boolean blink = state.winded() && net.minecraft.Util.getMillis() / 150 % 2 == 0;
        if (state.winded()) g.fill(x, y, x + w, y + BAR_H - 1, blink ? WINDED : 0xFF5A2320);
        HudAnim.fill(g, x, y, w, BAR_H - 1, fill, state.winded() ? WINDED : Tidepool.SAND);
        mc.gui.leftHeight = mc.gui.rightHeight = above + BAR_H + 2;
    }
}

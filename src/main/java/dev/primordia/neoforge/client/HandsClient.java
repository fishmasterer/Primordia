package dev.primordia.neoforge.client;

import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.battle.Aim;
import dev.primordia.core.battle.BlowKind;
import dev.primordia.core.battle.Hand;
import dev.primordia.core.battle.Side;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HandsPayloads.Comes;
import dev.primordia.neoforge.network.HandsPayloads.Does;
import dev.primordia.neoforge.network.HandsPayloads.On;
import dev.primordia.neoforge.network.HandsPayloads.Shown;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's side of a fight by sides: hold the attack button to draw a blow back to the side they last moved the mouse to, let go to
 * strike, brace to put it away, and brace on the side a blow comes from. {@code neoforge.form.OwnHands} runs it.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class HandsClient {
    private HandsClient() {}

    /** Ticks after the press in which the mouse may still pick the side of a blow. */
    private static final int LATE = 3;
    /** How much further than for a press the mouse has to move to turn a brace that is up already. */
    private static final double OVER = 4;
    /** Speed with a blow drawn, and going backwards. */
    private static final float DRAWN = 0.8f, BACKWARDS = 0.75f;
    /** How many times in a game the hint is shown. */
    private static final int HINTS = 3;

    private static boolean on;
    private static int hints;
    private static final Aim aim = new Aim();
    private static float yaw, pitch;
    /** The blow the player draws, for how many ticks, and whether the attack button was pressed since the last tick. */
    @Nullable private static Side drawn, last;
    private static int held;
    private static boolean pressed, wasDown;
    /** Whether the server has been told to draw one and not yet to let it go: it always is, whatever has come of the blow. */
    private static boolean asked;
    /** The side of their brace, and whether it is up. */
    @Nullable private static Side brace;
    private static boolean braces;

    /** What a player is seen to do, and since when. */
    private record Seen(Shown is, long since, long told) {}

    /** Ticks without a word after which nobody is seen to do anything any more. */
    private static final int SILENT = 60;

    private static final Map<Integer, Seen> seen = new HashMap<>();

    private record Coming(int from, long lands, long since, @Nullable Side side, boolean step) {}

    private static final List<Coming> coming = new ArrayList<>();

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.CROSSHAIR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "sides"), HandsClient::marks);
        }
    }

    /** Whether this player's blows and braces go by sides now. */
    static boolean on() { return on; }

    // ---- told by the server -------------------------------------------------------------------------------------

    public static void told(On msg) {
        on = msg.on();
        letGo();
        coming.clear();
        Minecraft mc = Minecraft.getInstance();
        if (on && mc.player != null && hints++ < HINTS) mc.gui.setOverlayMessage(Component.translatable("primordia.ui.sides.hint", mc.options.keyAttack.getTranslatedKeyMessage(), EvadeClient.EVADE.getTranslatedKeyMessage()), false);
    }

    public static void told(Shown msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        Seen was = seen.get(msg.player());
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null && msg.player() == p.getId() && msg.what() == Shown.NOTHING && was != null && was.is.what() == Shown.DRAWS) drawn = null; // it was broken off
        if (msg.what() == Shown.NOTHING) {
            if (was != null && was.is.what() == Shown.STRIKES) seen.put(msg.player(), new Seen(was.is, was.since, level.getGameTime())); // its blow still follows through
            else seen.remove(msg.player());
        } else seen.put(msg.player(), new Seen(msg, was != null && was.is.equals(msg) ? was.since : level.getGameTime(), level.getGameTime()));
    }

    public static void told(Comes msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        coming.removeIf(c -> c.from == msg.from());
        coming.add(new Coming(msg.from(), level.getGameTime() + Mth.clamp(msg.in(), 0, 100), level.getGameTime(), msg.side(), msg.step()));
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        on = false;
        letGo();
        coming.clear();
        seen.clear();
    }

    // ---- the keys -----------------------------------------------------------------------------------------------

    private static void letGo() {
        drawn = brace = null;
        braces = pressed = wasDown = asked = false;
        held = 0;
    }

    private static void send(byte what, @Nullable Side side) {
        PacketDistributor.sendToServer(new Does(what, side));
    }

    private static boolean works(Minecraft mc) {
        return on && mc.player != null && !mc.player.isSpectator() && !mc.player.isPassenger() && !ShotClient.on() && !BattleView.watches();
    }

    /** The attack button draws a blow, and does nothing else. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void attack(InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isAttack() || !works(Minecraft.getInstance())) return;
        pressed = true;
        e.setSwingHand(false);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        aim.turned(Mth.wrapDegrees(p.getYRot() - yaw), p.getXRot() - pitch);
        yaw = p.getYRot();
        pitch = p.getXRot();
        long now = mc.level.getGameTime();
        seen.values().removeIf(s -> Math.abs(now - s.told) > SILENT);
        if (!on) return;
        coming.removeIf(c -> now > c.lands || !(mc.level.getEntity(c.from) instanceof CreatureEntity by) || !by.isAlive() || now > c.since + 2 && by.combatPhase() != MoveRules.Phase.TELL);
        boolean down = mc.screen == null && works(mc) && mc.options.keyAttack.isDown(), press = pressed || down && !wasDown;
        pressed = false;
        wasDown = down;
        if (drawn != null) {
            held++;
            Side late = held <= LATE && down ? aim.flicked(1) : null;
            if (late != null && late != drawn) send(Does.DRAW, drawn = late);
            if (!down) letsGo();
        } else if (asked && !down) letsGo();
        else if (press && works(mc) && mc.screen == null && !braces) {
            Side by = picked(p, false);
            drawn = by == null ? Aim.next(last) : by;
            held = 0;
            asked = true;
            send(Does.DRAW, drawn);
            if (!down) letsGo(); // no more than a tap
        }
    }

    private static void letsGo() {
        send(Does.LOOSE, null);
        if (drawn != null) last = drawn;
        drawn = null;
        asked = false;
    }

    /** The side the mouse or the stick says; null for none. */
    @Nullable
    private static Side picked(LocalPlayer p, boolean all) {
        boolean pad = EvadeClient.onController.getAsBoolean();
        Side by = pad ? null : aim.flicked(1);
        return by != null ? by : Aim.pushed(-p.input.leftImpulse, p.input.forwardImpulse, all || pad);
    }

    /** When they begin to brace, and in every tick that they do: to which side. */
    static void braces(LocalPlayer p) {
        if (!on) return;
        boolean itself = EvadeClient.onController.getAsBoolean() || PrimordiaConfig.get(PrimordiaClientConfig.BRACE_SIDE) == PrimordiaClientConfig.BraceSide.BY_ITSELF;
        Side to = itself ? null : braces ? aim.flicked(OVER) : picked(p, true);
        if (!itself && to == null) to = brace == null ? Side.HIGH : brace;
        if (braces && to == brace) return;
        braces = true;
        brace = to;
        drawn = null;
        asked = false;
        send(Does.BRACE, to);
    }

    static void bracesNoMore() {
        braces = false;
    }

    @SubscribeEvent
    public static void walks(MovementInputUpdateEvent e) {
        if (!on) return;
        var in = e.getInput();
        float slow = (drawn != null ? DRAWN : 1) * (in.forwardImpulse < 0 ? BACKWARDS : 1);
        in.forwardImpulse *= slow;
        in.leftImpulse *= slow;
    }

    // ---- what is seen -------------------------------------------------------------------------------------------

    /** Ticks a blow is seen to follow through, and of its drawing back the share that is shown while it is held. */
    private static final int THROUGH = 4;
    private static final double BACK = 0.5;

    /** How a player's body fights with what it wears, or null when it fights as always. */
    @Nullable
    static FightStyle.Kit kit(Player p, ClientForms.Form f) {
        if (!seen.containsKey(p.getId()) && !(on && p == Minecraft.getInstance().player)) return null;
        return f.kit();
    }

    /** The move a player's body makes now. */
    static RigAnimator.Combat cue(Player p) {
        Seen s = seen.get(p.getId());
        if (s == null) return RigAnimator.Combat.NONE;
        long gone = p.level().getGameTime() - s.since;
        return switch (s.is.what()) {
            case Shown.DRAWS -> cue(MoveRules.Phase.TELL, BACK * Math.min(1, gone / (double) Math.max(1, s.is.ticks())), s.is.side());
            case Shown.STRIKES -> {
                if (gone < Hand.LANDS) yield cue(MoveRules.Phase.TELL, BACK + (1 - BACK) * (gone + 1) / Hand.LANDS, s.is.side());
                if (gone < Hand.LANDS + THROUGH) yield cue(MoveRules.Phase.STRIKE, 1, s.is.side());
                seen.remove(p.getId());
                yield RigAnimator.Combat.NONE;
            }
            default -> cue(MoveRules.Phase.GUARD, 1, s.is.side());
        };
    }

    private static RigAnimator.Combat cue(MoveRules.Phase phase, double progress, @Nullable Side side) {
        return new RigAnimator.Combat(MoveRules.Kind.SNAP, phase, progress, 0, phase == MoveRules.Phase.GUARD ? null : BlowKind.QUICK, side);
    }

    // ---- the marks round the crosshair --------------------------------------------------------------------------

    /** Their own blow is green, as nothing else in a fight is; what comes at them is white, or red to step away from. */
    private static final int OWN = 0xFF8FE07A, IDLE = 0x50FFFFFF, COMES = 0xFFFFFFFF, STEP = 0xFFE0402C, BRACED = 0xFFF0C36A, EDGE = 0xB0101010;
    private static final int NEAR = 9, FAR = 17;

    private static void marks(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!works(mc) || mc.options.hideGui || mc.screen != null) return;
        int x = g.guiWidth() / 2, y = g.guiHeight() / 2;
        float now = mc.level.getGameTime() + delta.getGameTimeDeltaPartialTick(false);
        Seen own = seen.get(mc.player.getId());
        boolean ready = own != null && own.is.what() == Shown.DRAWS && now - own.since >= own.is.ticks();
        for (Side s : Side.values()) {
            boolean mine = s == drawn, up = braces && s == brace;
            chevron(g, x, y, s, NEAR, mine && ready ? 5 : 4, mine ? OWN : up ? BRACED : IDLE, mine || up);
        }
        Coming first = null;
        for (Coming c : coming) if (first == null || c.lands < first.lands) first = c;
        for (Coming c : coming) {
            int size = c == first ? 7 : 5, colour = c.step ? STEP : COMES;
            if (c.side != null) chevron(g, x, y, c.side, FAR, size, colour, true);
            else for (Side s : new Side[]{Side.LEFT, Side.RIGHT}) chevron(g, x, y, s, FAR, size, colour, true);
        }
    }

    /** An arrowhead on one side of a point, so far from it, that points away from it. */
    private static void chevron(GuiGraphics g, int x, int y, Side side, int off, int size, int colour, boolean edged) {
        if (edged) arrow(g, x, y, side, off - 1, size + 1, 4, EDGE);
        arrow(g, x, y, side, off, size, 2, colour);
    }

    private static void arrow(GuiGraphics g, int x, int y, Side side, int off, int size, int thick, int colour) {
        for (int i = -size; i <= size; i++) {
            int out = off + size - Math.abs(i);
            switch (side) {
                case HIGH -> g.fill(x + i, y - out - thick, x + i + 1, y - out, colour);
                case LOW -> g.fill(x + i, y + out, x + i + 1, y + out + thick, colour);
                case LEFT -> g.fill(x - out - thick, y + i, x - out, y + i + 1, colour);
                case RIGHT -> g.fill(x + out, y + i, x + out + thick, y + i + 1, colour);
            }
        }
    }
}

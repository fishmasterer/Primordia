package dev.primordia.neoforge.client;

import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.ApexMoveAskPayload;
import dev.primordia.neoforge.network.ApexMovePosePayload;
import dev.primordia.neoforge.network.ApexMovesPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The apexes' own moves on the player's side: what the server said of them, the key (a tap does the one that is ready, holding it opens the ring), and every player's body in one. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ApexMoveClient {
    private ApexMoveClient() {}

    /** Ticks the key is held for the ring to open. */
    private static final int HOLD = 6;
    /** Ticks a body takes to come out of a move. */
    private static final int EASE = 8;
    /** The Wreckback's own clip throws the door open so many ticks after it shut it. */
    private static final int DOOR = 28;

    static ApexMovesPayload mine = ApexMovesPayload.NONE;
    private static long restsUntil;
    private static int held = -1;

    private record Pose(ApexMove move, long from, long until) {}

    private static final Map<Integer, Pose> POSES = new HashMap<>();
    /** Where the camera was before a move that is only seen from outside, or null. */
    private static CameraType was;

    public static void told(ApexMovesPayload msg) {
        mine = msg;
        var level = Minecraft.getInstance().level;
        restsUntil = level == null ? 0 : level.getGameTime() + msg.rests();
        if (Minecraft.getInstance().screen instanceof TrophiesScreen t) t.told();
    }

    public static void poses(ApexMovePosePayload msg) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || msg.move() < 0 || msg.move() >= ApexMove.values().length) return;
        long now = mc.level.getGameTime();
        ApexMove m = ApexMove.values()[msg.move()];
        Pose had = POSES.get(msg.player());
        POSES.put(msg.player(), msg.ticks() > 0 || had == null ? new Pose(m, now, now + msg.ticks()) : new Pose(had.move, had.from, now));
        if (m == ApexMove.CLICK && msg.ticks() > 0 && mc.player != null && msg.player() == mc.player.getId()) ClickSight.start(mc);
        if (mc.player == null || msg.player() != mc.player.getId() || msg.ticks() <= 0 || m != ApexMove.ROLL && m != ApexMove.SHELL || !mc.options.getCameraType().isFirstPerson()) return;
        was = mc.options.getCameraType(); // from inside a ball one sees nothing
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    // ---- which --------------------------------------------------------------------------------------------------------------

    static ApexMove ready() { return mine.ready() < 0 || mine.ready() >= ApexMove.values().length ? null : ApexMove.values()[mine.ready()]; }

    /** Those they have, in their order. */
    static List<ApexMove> earned() {
        List<ApexMove> out = new ArrayList<>();
        for (ApexMove m : ApexMove.values()) for (var w : mine.won()) if (w.land().equals(m.land) && w.way() == (m.helpful ? ApexMovesPayload.FRIEND : ApexMovesPayload.BEATEN)) out.add(m);
        return out;
    }

    static int restLeft(long now) { return (int) Math.max(0, restsUntil - now); }

    public static String name(ApexMove m) { return Tidepool.tr("apex_move." + m.id()); }

    public static String does(ApexMove m) { return Tidepool.tr("apex_move." + m.id() + ".does"); }

    /** When the moves can be used: which key does it, or what is still to be done for them. */
    public static String when() { return mine.unlocked() ? Tidepool.tr("apex_move.yours", PlayerFormClient.APEX_MOVE.getTranslatedKeyMessage().getString()) : Tidepool.tr("apex_move.waits"); }

    public static String glyph(ApexMove m) { return "move_" + m.id(); }

    static void use() { PacketDistributor.sendToServer(new ApexMoveAskPayload(ApexMoveAskPayload.USE, "")); }

    static void choose(ApexMove m) { PacketDistributor.sendToServer(new ApexMoveAskPayload(ApexMoveAskPayload.READY, m.name())); }

    /** Whether the wheel offers to change it: there is something to change to, or an apex whose end nobody wrote down. */
    static boolean changes() { return mine.unlocked() && earned().size() > 1 || mine.won().stream().anyMatch(w -> w.way() == ApexMovesPayload.UNKNOWN); }

    // ---- the key ------------------------------------------------------------------------------------------------------------

    /** With no screen open, once a tick. */
    static void keys(Minecraft mc) {
        var key = PlayerFormClient.APEX_MOVE;
        boolean fresh = false;
        while (key.consumeClick()) fresh = true;
        if (ClientForms.self().isEmpty() || ShipPowerClient.aboard() || RhythmClient.active()) {
            held = -1;
            return;
        }
        if (fresh && held < 0) held = 0;
        if (held < 0) return;
        if (key.isDown()) {
            if (++held < HOLD) return;
            held = -1;
            if (mine.won().isEmpty()) use(); // the server says how one is won
            else mc.setScreen(new ApexMoveScreen(true));
            return;
        }
        held = -1;
        use();
    }

    // ---- the bodies -----------------------------------------------------------------------------------------------------------

    /** Whether nothing of this player is to be seen but the ball they are rolled up in. */
    static boolean rolled(Player p) {
        Pose q = POSES.get(p.getId());
        return q != null && q.move == ApexMove.ROLL && p.level().getGameTime() < q.until;
    }

    /** Before every tick of a player's body: borrows the apex's own way to move. */
    static RigAnimator.Combat borrow(Player p, RigAnimator a) {
        Pose q = POSES.get(p.getId());
        if (q == null) return RigAnimator.Combat.NONE;
        long now = p.level().getGameTime();
        if (now >= q.until + EASE || now < q.from) {
            POSES.remove(p.getId());
            a.apex(null);
            return RigAnimator.Combat.NONE;
        }
        a.apex(q.move.body);
        if (now >= q.until) return RigAnimator.Combat.NONE;
        Kind k = switch (q.move) {
            case LONG_TONGUE, TONGUE_LASH -> Kind.TONGUE;
            case RAM, FURROW -> Kind.FURROW;
            case SLATES -> Kind.SLATES;
            case ROLL -> Kind.ROLL_UP;
            case ANCHOR -> Kind.ANCHOR;
            case SHELL -> Kind.DOOR_SHUT;
            case MOW -> Kind.MOW;
            case SCYTHE -> Kind.SCYTHE;
            case FELL, TOSS -> Kind.TOSS;
            case PRIDE_CALL -> Kind.PRIDE;
            case CLAMP -> Kind.CLAMP;
            case STING -> Kind.STING;
            case SNOW_RAMP -> Kind.AVALANCHE;
            case BOULDER -> Kind.BOULDER;
            case VINE -> Kind.SNARE;
            case DROP -> Kind.DROP;
            case CLICK, SNUFF -> Kind.SNUFF;
            case BUBBLE -> Kind.BUBBLES;
            case WAVE -> Kind.TAIL_WAVE;
            case GRASP, BONE_HANDS -> Kind.GRASP;
            case GRASS_FIRE -> Kind.SWAT;
        };
        long all = q.until - q.from, shuts = all - DOOR;
        if (q.move == ApexMove.SHELL && now - q.from < shuts) return new RigAnimator.Combat(k, Phase.TELL, (now - q.from) / (double) shuts, 6);
        return new RigAnimator.Combat(k, Phase.STRIKE, (now - q.from) / (double) all, 0);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (was == null || mc.player == null) return;
        Pose q = POSES.get(mc.player.getId());
        if (q != null && mc.player.level().getGameTime() < q.until) return;
        if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(was);
        was = null;
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        if (was != null) Minecraft.getInstance().options.setCameraType(was);
        was = null;
        mine = ApexMovesPayload.NONE;
        POSES.clear();
        held = -1;
    }
}

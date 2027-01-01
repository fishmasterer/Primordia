package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.companion.MobPower;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.MobPowerAskPayload;
import dev.primordia.neoforge.network.MobPowerLookPayload;
import dev.primordia.neoforge.network.MobPowersPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The mobs' powers on the player's side ({@link MobPower}): what the server said of them, their button, and what every player's body shows of one.
 * A tap does the one that is ready and holding opens the ring of those you have; a Fuse that is ready is held itself, and crouching opens the ring instead.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class MobPowerClient {
    private MobPowerClient() {}

    /** Ticks the button is held for the ring to open. */
    private static final int HOLD = 6;

    static MobPowersPayload mine = MobPowersPayload.NONE;
    private static long restsUntil;
    private static int held = -1;
    /** The button is down for a Fuse; and for one from the wheel, when it lets go by itself. */
    private static boolean fusing;
    private static long letsGo = -1;
    /** Where the camera was before they lay down, or null. */
    private static CameraType was;

    private record Look(MobPowerLookPayload of, long from) {}

    private static final Map<Integer, Look> LOOKS = new HashMap<>();

    public static void told(MobPowersPayload msg) {
        mine = msg;
        var level = Minecraft.getInstance().level;
        restsUntil = level == null ? 0 : level.getGameTime() + msg.rests();
    }

    public static void seen(MobPowerLookPayload msg) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (msg.power() < 0 && msg.bare() == 0) LOOKS.remove(msg.player());
        else LOOKS.put(msg.player(), new Look(msg, mc.level.getGameTime() - msg.age()));
        if (mc.player == null || msg.player() != mc.player.getId() || was != null || !is(msg, MobPower.PLAY_DEAD) || !mc.options.getCameraType().isFirstPerson()) return;
        was = mc.options.getCameraType(); // from the ground one sees nothing
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    private static boolean is(MobPowerLookPayload l, MobPower m) { return l.power() == m.ordinal(); }

    // ---- which ----------------------------------------------------------------------------------------------------------------

    static MobPower ready() { return mine.ready() < 0 || mine.ready() >= MobPower.values().length ? null : MobPower.values()[mine.ready()]; }

    static List<MobPower> has() {
        List<MobPower> out = new ArrayList<>();
        for (MobPower m : MobPower.values()) if ((mine.has() & 1 << m.ordinal()) != 0) out.add(m);
        return out;
    }

    static int restLeft(long now) { return (int) Math.max(0, restsUntil - now); }

    public static String name(MobPower m) { return Tidepool.tr("mob_power." + m.id()); }

    public static String does(MobPower m) { return Tidepool.tr("mob_power." + m.id() + ".does"); }

    public static String glyph(MobPower m) { return "power_" + m.id(); }

    private static void ask(int what, int of) { PacketDistributor.sendToServer(new MobPowerAskPayload(what, of)); }

    static void choose(MobPower m) { ask(MobPowerAskPayload.READY, m.ordinal()); }

    /** From the action wheel, where nothing can be held: a Fuse burns to its full strength by itself. */
    static void use() {
        ask(MobPowerAskPayload.PRESS, 0);
        var level = Minecraft.getInstance().level;
        if (ready() != null && ready().held() && level != null) letsGo = level.getGameTime() + MobPower.FUSE_FULL;
    }

    // ---- the button -----------------------------------------------------------------------------------------------------------

    /** With no screen open, once a tick. */
    static void keys(Minecraft mc) {
        var key = PlayerFormClient.MOB_POWER;
        boolean fresh = false;
        while (key.consumeClick()) fresh = true;
        if (ClientForms.self().isEmpty() || ShipPowerClient.aboard() || RhythmClient.active()) {
            held = -1;
            return;
        }
        MobPower m = ready();
        boolean several = has().size() > 1;
        if (fresh && held < 0 && !fusing) {
            if (several && mc.player.isCrouching() && !mine.busy()) {
                mc.setScreen(new MobPowerScreen(true));
                return;
            }
            if (m != null && m.held() && restLeft(mc.level.getGameTime()) == 0) {
                fusing = true;
                ask(MobPowerAskPayload.PRESS, 0);
                return;
            }
            if (!several || mine.busy()) { // there is nothing to choose, so it doesn't wait to see whether this is a hold
                ask(MobPowerAskPayload.PRESS, 0);
                return;
            }
            held = 0;
        }
        if (held < 0) return;
        if (key.isDown()) {
            if (++held < HOLD) return;
            held = -1;
            mc.setScreen(new MobPowerScreen(true));
            return;
        }
        held = -1;
        ask(MobPowerAskPayload.PRESS, 0);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        if (fusing && (mc.screen != null || !PlayerFormClient.MOB_POWER.isDown())) { // also when a screen takes the button away
            fusing = false;
            ask(MobPowerAskPayload.RELEASE, 0);
        }
        if (letsGo >= 0 && now >= letsGo) {
            letsGo = -1;
            ask(MobPowerAskPayload.RELEASE, 0);
        }
        if (was != null && !lies(mc.player)) {
            if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(was);
            was = null;
        }
    }

    /** Whoever plays dead stays where they are. */
    @SubscribeEvent
    public static void moves(MovementInputUpdateEvent e) {
        if (!lies(e.getEntity())) return;
        var in = e.getInput();
        in.forwardImpulse = in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
        if (was != null) Minecraft.getInstance().options.setCameraType(was);
        was = null;
        mine = MobPowersPayload.NONE;
        LOOKS.clear();
        held = -1;
        letsGo = -1;
        fusing = false;
    }

    // ---- the bodies -----------------------------------------------------------------------------------------------------------

    /** Whether this player plays dead. */
    static boolean lies(Player p) {
        Look l = LOOKS.get(p.getId());
        return l != null && is(l.of, MobPower.PLAY_DEAD);
    }

    /** The parts of theirs that are spent for now, a bit for each power: they aren't drawn. */
    static int bare(Player p) {
        Look l = LOOKS.get(p.getId());
        return l == null ? 0 : l.of.bare();
    }

    /** How near a Fuse is to bursting, 0 to 1. */
    private static float fuse(Player p, float partial) {
        Look l = LOOKS.get(p.getId());
        return l == null || !is(l.of, MobPower.FUSE) ? 0 : Mth.clamp((p.level().getGameTime() - l.from + partial) / MobPower.FUSE_BURSTS, 0, 1);
    }

    /** How much bigger the body looks as it swells. */
    static float swell(Player p, float partial) {
        float k = fuse(p, partial);
        return k == 0 ? 1 : 1 + 0.14f * k + 0.02f * Mth.sin(k * k * 60);
    }

    /** How white it flashes. */
    static float flash(Player p, float partial) {
        float k = fuse(p, partial);
        return k > 0 && (int) (k * k * 16) % 2 == 1 ? 0.5f : 0;
    }

    private static final ItemStack ROD = new ItemStack(Items.BLAZE_ROD);

    /** The rods of a ring go round their player. */
    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || LOOKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        var cam = e.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        boolean any = false;
        for (Look l : LOOKS.values()) {
            if (!is(l.of, MobPower.ROD_RING) || !(mc.level.getEntity(l.of.player()) instanceof Player p) || p.isInvisible()) continue;
            double age = mc.level.getGameTime() - l.from + partial, up = Math.min(1, age / MobPower.RING_TELL), r = Math.max(MobPower.RING_ROUND, p.getBbWidth() / 2 + 0.6) * up;
            var at = p.getPosition(partial).subtract(cam);
            for (int i = 0; i < l.of.count(); i++) {
                double a = age * 0.18 + i * 2 * Math.PI / MobPower.RODS;
                PoseStack pose = new PoseStack();
                pose.translate(at.x + Math.sin(a) * r, at.y + p.getBbHeight() * (0.3 + 0.3 * up) + 0.12 * Math.sin(age * 0.2 + i * 1.7), at.z + Math.cos(a) * r);
                pose.mulPose(Axis.YP.rotation((float) a));
                upright(pose);
                mc.getItemRenderer().renderStatic(ROD, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, i);
                any = true;
            }
        }
        if (any) buffers.endBatch();
    }

    /** A rod is painted from corner to corner: this stands it on its end. */
    static void upright(PoseStack pose) { pose.mulPose(Axis.ZP.rotationDegrees(45)); }

    static ItemStack rod() { return ROD; }
}

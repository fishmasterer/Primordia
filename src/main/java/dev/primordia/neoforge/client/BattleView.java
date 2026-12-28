package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.client.moment.MomentPlayer;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * How a player sees a battle (docs/battlefields.md): from behind their own body, unless they set it otherwise, and once they have fallen,
 * from behind one of their groups. The view they came with is given back when they leave.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BattleView {
    private BattleView() {}

    /** Blocks the view stands behind a group's middle, and over the ground there. */
    private static final double BEHIND = 9, OVER = 3.5;
    /** The share of the way to its group the view goes in a second, and the ticks before one who fell is told what the buttons do. */
    private static final double GLIDES = 0.95;
    private static final int TOLD = 80;

    /** The view the player came with, while this has changed it. */
    @Nullable private static CameraType before;
    private static boolean seen, watching, sneaks;
    private static int group, since;
    @Nullable private static Vec3 at;
    private static long movedAt;

    /** They fell. */
    static void fell() {
        watching = true;
        at = null;
        since = 0;
        group = -1;
        next(1);
    }

    /** Whether the view follows a group now, and not the player. */
    static boolean watches() {
        return watching && row() != null;
    }

    /** Where the player looks from, for orders. */
    static Vec3 eye(Minecraft mc) {
        return watches() ? mc.gameRenderer.getMainCamera().getPosition() : mc.player.getEyePosition();
    }

    /** Whether the use button braces: on a battlefield or in a fight by sides, with nothing in either hand. */
    static boolean guards(Minecraft mc) {
        LocalPlayer p = mc.player;
        return p != null && (on(mc) || HandsClient.on()) && !watches() && mc.options.keyUse.isDown() && p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty();
    }

    private static boolean on(Minecraft mc) {
        return mc.level != null && FieldLevel.is(mc.level.dimension());
    }

    @Nullable
    private static FieldGroupsPayload.Row row() {
        List<FieldGroupsPayload.Row> all = BattleOrdersClient.groups();
        return group < 0 || group >= all.size() || all.get(group).count() == 0 ? null : all.get(group);
    }

    /** To the next group that still stands, or the one before; one that runs only when there is no other. */
    private static void next(int way) {
        List<FieldGroupsPayload.Row> all = BattleOrdersClient.groups();
        for (boolean broken : new boolean[]{false, true}) for (int i = 1; i <= all.size(); i++) {
            int n = Math.floorMod((group < 0 && way < 0 ? 0 : group) + way * i, all.size());
            if (all.get(n).count() == 0 || all.get(n).broken() != broken) continue;
            group = n;
            return;
        }
        group = -1;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !on(mc)) {
            if (before != null && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(before);
            before = null;
            seen = watching = false;
            return;
        }
        // Once: whoever then changes the view has it their way. A staged moment gives back the view it found, so it goes first.
        if (!seen && !MomentPlayer.playing()) {
            seen = true;
            if (PrimordiaConfig.get(PrimordiaClientConfig.BATTLE_FROM_BEHIND)) behind(mc);
        }
        if (!watching) return;
        if (BattleOrdersClient.groups().isEmpty()) { // it is over
            watching = false;
            return;
        }
        if (row() == null || row().broken()) next(1);
        if (since == 0) behind(mc);
        if (++since == TOLD) tell(mc);
        boolean down = mc.options.keyShift.isDown() && mc.screen == null;
        if (down && !sneaks) watching = false;
        sneaks = down;
    }

    private static void behind(Minecraft mc) {
        if (!mc.options.getCameraType().isFirstPerson()) return;
        if (before == null) before = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
    }

    private static void tell(Minecraft mc) {
        FieldGroupsPayload.Row r = row();
        if (r == null) return;
        mc.player.displayClientMessage(Component.translatable("primordia.ui.battle.watching", Component.translatable("primordia.ui.battle.group." + r.sort().name().toLowerCase(Locale.ROOT)),
                mc.options.keyAttack.getTranslatedKeyMessage(), mc.options.keyUse.getTranslatedKeyMessage(), mc.options.keyShift.getTranslatedKeyMessage()), true);
    }

    /** Where the camera stands, or null to leave it ({@code CameraMixin}). */
    @Nullable
    public static Vec3 place(Camera camera) {
        FieldGroupsPayload.Row r = watching ? row() : null;
        Minecraft mc = Minecraft.getInstance();
        if (r == null || !on(mc)) return null;
        double[] xz = FieldMapView.place(r);
        Vec3 to = new Vec3(xz[0], r.y() + OVER, xz[1]);
        long now = net.minecraft.Util.getMillis();
        double k = at == null ? 1 : 1 - Math.pow(1 - GLIDES, Mth.clamp((now - movedAt) / 1000.0, 0, 1));
        at = at == null ? to : at.lerp(to, k);
        movedAt = now;
        Vec3 look = new Vec3(camera.getLookVector());
        Vec3 back = at.subtract(look.scale(BEHIND));
        HitResult hit = mc.level.clip(new ClipContext(at, back, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.MISS ? back : hit.getLocation().add(look.scale(0.3));
    }

    /** Their own body stays where it is while they watch. */
    @SubscribeEvent
    public static void walk(MovementInputUpdateEvent e) {
        if (!watches()) return;
        var in = e.getInput();
        in.forwardImpulse = in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void click(InputEvent.InteractionKeyMappingTriggered e) {
        if (!watches()) return;
        e.setSwingHand(false);
        e.setCanceled(true);
        if (e.getHand() == net.minecraft.world.InteractionHand.OFF_HAND || !e.isAttack() && !e.isUseItem()) return;
        next(e.isAttack() ? 1 : -1);
        tell(Minecraft.getInstance());
    }
}

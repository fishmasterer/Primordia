package dev.primordia.neoforge.client;

import dev.primordia.core.phone.PhoneWire.Phase;
import dev.primordia.neoforge.Primordia;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * A finger on the world itself, as in Bedrock's touch controls (docs/phone.md): a tap uses, places or hits what is under it, and a finger held still breaks
 * the block there, or draws the bow and eats what is in the hand. The game acts on what the player looks at, so for as long as it takes the player is taken to
 * look where the finger is; the view itself doesn't turn.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WorldTouch {
    private WorldTouch() {}

    /** How long a finger rests before it holds, in milliseconds. */
    private static final long HOLD = 250;

    /** From the picture back into the world, seen from the camera. */
    static final Matrix4f back = new Matrix4f();
    private static Vec3 eye = Vec3.ZERO;
    private static boolean known;

    private static boolean down, picking;
    private static float x, y;
    private static long since;
    /** The key that is held for the finger, or null. */
    @Nullable private static KeyMapping held;

    @SubscribeEvent
    static void lens(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY || !PhoneBridge.connected()) return;
        back.set(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert();
        eye = e.getCamera().getPosition();
        known = true;
    }

    static void finger(Phase phase, float px, float py) {
        x = px;
        y = py;
        int tile = TidePoolHud.touched;
        switch (phase) {
            case DOWN -> {
                stop();
                // A Spawnling's two parts to choose from lie over the world.
                TidePoolHud.touched = TidePoolHud.tileAt(px, py);
                if (TidePoolHud.touched >= 0) return;
                down = true;
                since = Util.getMillis();
            }
            case MOVE -> {
                if (tile >= 0 && TidePoolHud.tileAt(px, py) != tile) TidePoolHud.touched = -1; // slid off it: nothing is chosen
            }
            case UP -> {
                boolean tap = down && held == null;
                stop();
                if (tile >= 0) {
                    if (TidePoolHud.tileAt(px, py) == tile) TidePoolHud.take(tile);
                } else if (tap) tap();
            }
            case CANCEL -> stop();
        }
    }

    /** Lets go of whatever the finger held. */
    static void stop() {
        down = false;
        TidePoolHud.touched = -1;
        if (held != null) held.setDown(false);
        held = null;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (!down) return;
        if (mc.player == null || mc.screen != null) {
            stop();
            return;
        }
        if (held != null || Util.getMillis() - since < HOLD) return;
        held = uses(mc.player) ? mc.options.keyUse : mc.options.keyAttack;
        held.setDown(true);
        mc.gameRenderer.pick(1);
        // The first blow is a click of its own, as with a mouse: a block's breaking goes on from it.
        if (held == mc.options.keyAttack) mc.startAttack();
    }

    /** Whether what is in the hand is something that is held to use it: food, a bow, a shield. */
    private static boolean uses(LocalPlayer p) {
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack i = p.getItemInHand(h);
            if (!i.isEmpty()) return i.getUseDuration(p) > 0;
        }
        return false;
    }

    private static void tap() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || !known) return;
        float[] at = towards(p);
        turned(p, at, () -> {
            picking = true;
            mc.gameRenderer.pick(1);
            picking = false;
            Entity who = mc.hitResult instanceof EntityHitResult h ? h.getEntity() : null;
            if (who instanceof Enemy && !p.isShiftKeyDown()) mc.startAttack();
            else if (!(who instanceof LivingEntity) || p.isShiftKeyDown()) mc.startUseItem();
            else {
                // Somebody who has nothing to do with a use, and is nobody's friend, is hit.
                boolean any = false;
                for (InteractionHand h : InteractionHand.values()) {
                    var r = mc.gameMode.interactAt(p, who, (EntityHitResult) mc.hitResult, h);
                    if (!r.consumesAction()) r = mc.gameMode.interact(p, who, h);
                    if (!r.consumesAction()) continue;
                    if (r.shouldSwing()) p.swing(h);
                    any = true;
                    break;
                }
                if (!any && !friend(who, p)) mc.startAttack();
            }
        });
        mc.gameRenderer.pick(1);
    }

    private static boolean friend(Entity who, LocalPlayer me) {
        return who.isAlliedTo(me) || who instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null
                || who instanceof dev.primordia.neoforge.entity.CreatureEntity c && BattleHud.ours(c);
    }

    /** The end of the game's own look at what is ahead: while a finger holds, it looks again, along the finger. */
    public static void picked(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (picking || held == null || mc.player == null || !known) return;
        turned(mc.player, towards(mc.player), () -> {
            picking = true;
            mc.gameRenderer.pick(partial);
            picking = false;
        });
    }

    /** The turn and tilt with which the player's own eyes look at what is under the finger. From behind the player the camera sees past them, so what it sees comes first. */
    private static float[] towards(LocalPlayer p) {
        Vector3f far = back.transformProject(new Vector3f(x * 2 - 1, 1 - y * 2, 0.9f));
        Vec3 way = new Vec3(far.x, far.y, far.z).normalize(), from = p.getEyePosition(1);
        double reach = Math.max(p.blockInteractionRange(), p.entityInteractionRange()) + eye.distanceTo(from);
        HitResult seen = p.level().clip(new ClipContext(eye, eye.add(way.scale(reach)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        Vec3 to = eye.distanceToSqr(from) < 0.25 ? way : seen.getLocation().add(way.scale(0.01)).subtract(from).normalize();
        return new float[] {(float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90, (float) (-Math.asin(Mth.clamp(to.y, -1, 1)) * Mth.RAD_TO_DEG)};
    }

    /** Does something as if the player looked that way, and turns them back. */
    private static void turned(LocalPlayer p, float[] way, Runnable what) {
        float yaw = p.getYRot(), pitch = p.getXRot(), yaw0 = p.yRotO, pitch0 = p.xRotO, head = p.yHeadRot, head0 = p.yHeadRotO;
        p.setYRot(way[0]);
        p.setXRot(way[1]);
        p.yRotO = p.yHeadRot = p.yHeadRotO = way[0];
        p.xRotO = way[1];
        try {
            what.run();
        } finally {
            p.setYRot(yaw);
            p.setXRot(pitch);
            p.yRotO = yaw0;
            p.xRotO = pitch0;
            p.yHeadRot = head;
            p.yHeadRotO = head0;
        }
    }
}

package dev.thumbwise.client;

import dev.thumbwise.Settings;
import dev.thumbwise.Thumbwise;
import dev.thumbwise.client.mixin.MinecraftAccess;
import dev.thumbwise.core.Aim;
import dev.thumbwise.core.Pace;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

/**
 * Holding attack goes on hitting, and near misses count.
 *
 * Every blow goes through the game's own attack, so other mods hear of it as of any click. One that cancels the click has a move of its own on the button
 * (Primordia's drawn blows and shots, a ship's tools): then holding is left to it until the button is let go.
 */
@EventBusSubscriber(modid = Thumbwise.ID, value = Dist.CLIENT)
public final class Fighting {
    private Fighting() {}

    /** Ticks for which whoever was hit counts as the one that is being fought. */
    private static final int FIGHT = 200;
    private static final Pace pace = new Pace();
    private static final Map<Integer, Long> foes = new HashMap<>();
    private static long now;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        now++;
        if (p == null || mc.level == null) { foes.clear(); pace.release(); return; }
        foes.values().removeIf(t -> now - t > FIGHT);
        if (!mc.options.keyAttack.isDown() || mc.screen != null || !Phone.on() || !Settings.HOLD_ATTACK.get()) { pace.release(); return; }
        if (mc.gameMode == null || mc.gameMode.isDestroying() || p.isUsingItem() || !pace.due(now, p.getAttackStrengthScale(0))) return;
        EntityHitResult hit = mc.hitResult instanceof EntityHitResult h && foe(h.getEntity(), p) ? h : near(mc, p, 1, true);
        if (hit == null) return;
        mc.hitResult = hit;
        ((MinecraftAccess) mc).thumbwise$attack();
    }

    /** Before anybody else sees the click, so that they all see the same target. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void aim(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (!e.isAttack() || mc.player == null || mc.hitResult instanceof EntityHitResult || !Phone.on()) return;
        EntityHitResult near = near(mc, mc.player, 1, mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK);
        if (near != null) mc.hitResult = near;
    }

    /** After everybody else, to know whether one of them took it. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void heard(InputEvent.InteractionKeyMappingTriggered e) {
        if (e.isAttack()) pace.press(now, e.isCanceled());
    }

    @SubscribeEvent
    public static void hit(AttackEntityEvent e) {
        if (e.getEntity() == Minecraft.getInstance().player && e.getTarget() instanceof LivingEntity) foes.put(e.getTarget().getId(), now);
    }

    /** The end of the game's look at what is ahead. Only a tap needs it this early, and a tap by a friend or a cow may mean the ground beside it. */
    public static void looked(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.hitResult instanceof EntityHitResult || !Phone.fingerLooks() || !Phone.on() || mc.gameMode != null && mc.gameMode.isDestroying()) return;
        EntityHitResult near = near(mc, mc.player, partial, true);
        if (near != null) mc.hitResult = near;
    }

    /** Somebody to go on hitting: a monster, or whoever the player hit a moment ago. Never one of their own. */
    private static boolean foe(Entity who, LocalPlayer me) { return target(who, me) && (who instanceof Enemy || foes.containsKey(who.getId())); }
    private static boolean target(Entity who, LocalPlayer me) {
        return who instanceof LivingEntity l && l.isAlive() && who != me && who.isPickable() && who.isAttackable() && !who.isSpectator() && !(who instanceof ArmorStand)
                && !who.isAlliedTo(me) && !who.isPassengerOfSameVehicle(me) && !(who instanceof OwnableEntity o && me.getUUID().equals(o.getOwnerUUID()));
    }

    /** Whom the look only just misses, in reach and in sight, or null. */
    private static EntityHitResult near(Minecraft mc, LocalPlayer p, float partial, boolean foesOnly) {
        double most = Settings.NEAR_ANGLE.get(), reach = p.entityInteractionRange();
        if (!Settings.NEAR_MISSES.get() || most <= 0) return null;
        Vec3 eye = p.getEyePosition(partial), look = p.getViewVector(partial);
        // While a finger holds something the game looks along the finger. Where that look ended says which way it went.
        if (mc.hitResult != null && mc.hitResult.getLocation().distanceToSqr(eye) > 0.25) look = mc.hitResult.getLocation().subtract(eye).normalize();
        double block = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK ? mc.hitResult.getLocation().distanceTo(eye) : Double.MAX_VALUE;
        double[] from = {eye.x, eye.y, eye.z}, way = {look.x, look.y, look.z};
        EntityHitResult best = null;
        double least = most;
        for (Entity who : mc.level.getEntities(p, p.getBoundingBox().inflate(reach + 1), w -> foesOnly ? foe(w, p) : target(w, p) && (!(w instanceof Player) || foes.containsKey(w.getId())))) {
            AABB b = who.getBoundingBox().inflate(who.getPickRadius());
            Aim.Off off = Aim.off(from, way, new double[] {b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ});
            if (off == null || off.angle() > least || off.distance() > reach || off.distance() > block) continue;
            Vec3 at = new Vec3(off.x(), off.y(), off.z());
            if (mc.level.clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            least = off.angle();
            best = new EntityHitResult(who, at);
        }
        return best;
    }
}

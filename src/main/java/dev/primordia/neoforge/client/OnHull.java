package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.voyage.ship.HullWalk;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * The player on foot on a ship ({@link HullWalk}). A player's own game says where they are, so all of it happens there: after
 * their step, before the server hears of it, and once more when the ship has moved too, so that the deck stays under their feet.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class OnHull {
    private OnHull() {}

    /** The ship they are on or by, where they are on it, and where that was in the world. */
    @Nullable private static ShipEntity ship;
    private static double[] place;
    private static Vec3 last;
    private static float yaw;
    /** Whether they stand on it, and whether they go where it goes: also a moment after a jump. */
    private static boolean stands, carried;

    @SubscribeEvent
    public static void stepped(PlayerTickEvent.Post e) {
        if (e.getEntity() == Minecraft.getInstance().player) step((LocalPlayer) e.getEntity(), false);
    }

    @SubscribeEvent
    public static void ticked(ClientTickEvent.Post e) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) ship = null;
        else if (!Minecraft.getInstance().isPaused()) step(p, true);
    }

    private static boolean walks(LocalPlayer p) {
        return p.isAlive() && !p.isPassenger() && !p.isSpectator() && !p.isSleeping() && !p.noPhysics;
    }

    private static boolean solid(ShipEntity s) {
        return s.isAlive() && s.work() == null && !s.hull().isEmpty();
    }

    private static void step(LocalPlayer p, boolean end) {
        if (!walks(p)) {
            ship = null;
            return;
        }
        if (ship != null && (ship.level() != p.level() || !solid(ship) || !near(p, ship))) ship = null;
        if (ship == null) {
            if (end) find(p);
            return;
        }
        Matrix4f now = lie(ship);
        double[] to;
        if (carried) {
            // Their own step, on a ship that may have turned since: along its decks, however it leans.
            Vec3 own = p.position().subtract(last).yRot(ship.getYRot() * Mth.DEG_TO_RAD);
            to = new double[]{place[0] + own.x, place[1] + own.y, place[2] + own.z};
        } else to = on(now, p.position());
        double[] by = {to[0] - place[0], to[1] - place[1], to[2] - place[2]};
        HullWalk.Step s = HullWalk.walk(ship.hull(), place, by, p.getBbWidth() / 2, p.getBbHeight(), p.maxUpStep(), stands);
        boolean rests = end && stands && by[1] == 0;
        if (carried || s.touch()) {
            Vector3f at = now.transformPosition(new Vector3f((float) s.at()[0], (float) s.at()[1], (float) s.at()[2]));
            Vec3 there = ship.position().add(at.x, at.y, at.z);
            if (p.level().noBlockCollision(p, p.getBoundingBox().move(there.subtract(p.position())).deflate(1e-3))) p.setPos(there);
            else carried = stands = false; // the land takes them off it
        }
        if (s.ground() || rests) {
            stands = carried = true;
            p.setOnGround(true);
            p.resetFallDistance();
            Vec3 v = p.getDeltaMovement();
            if (v.y < 0) p.setDeltaMovement(v.x, 0, v.z);
        } else if (!end) stands = false;
        if (carried && !stands && (p.onGround() || p.getAbilities().flying || p.isFallFlying() || p.isInWater() || !HullWalk.over(ship.hull(), s.at()))) carried = false;
        float turned = Mth.wrapDegrees(ship.getYRot() - yaw);
        if (carried && turned != 0) {
            p.setYRot(p.getYRot() + turned);
            p.setYHeadRot(p.getYHeadRot() + turned);
        }
        keep(p, now);
    }

    private static void keep(LocalPlayer p, Matrix4f now) {
        last = p.position();
        place = on(now, last);
        yaw = ship.getYRot();
    }

    private static void find(LocalPlayer p) {
        for (ShipEntity s : p.level().getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(24)))
            if (solid(s) && near(p, s) && (ship == null || s.distanceToHull(p.position()) < ship.distanceToHull(p.position()))) ship = s;
        if (ship == null) return;
        stands = carried = false;
        keep(p, lie(ship));
    }

    private static boolean near(LocalPlayer p, ShipEntity s) {
        return s.distanceToHull(p.position()) < 16;
    }

    private static Matrix4f lie(ShipEntity s) {
        PoseStack pose = new PoseStack();
        HelmClient.lie(pose, s, 1);
        return pose.last().pose();
    }

    private static double[] on(Matrix4f lie, Vec3 world) {
        Vec3 d = world.subtract(ship.position());
        Vector3f v = new Matrix4f(lie).invert().transformPosition(new Vector3f((float) d.x, (float) d.y, (float) d.z));
        return new double[]{v.x, v.y, v.z};
    }
}

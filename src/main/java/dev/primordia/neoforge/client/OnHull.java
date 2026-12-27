package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ship.HullWalk;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Decked;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The player on foot on a ship or a vehicle with decks ({@link HullWalk}). A player's own game says where they are, so all of it happens there: after
 * their step, before the server hears of it, and once more when the ship has moved too, so that the deck stays under their feet.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class OnHull {
    private OnHull() {}

    /** The ship they are on or by, where they are on it, and where that was in the world. */
    @Nullable private static Entity ship;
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

    /** Whoever jumps at a vehicle gets up on it, though its deck is a little higher than they jump. Onto a ship's ramp they just walk. */
    private static boolean climbs(LocalPlayer p) {
        if (ship instanceof ShipEntity) return p.onGround();
        return ship instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity && !p.onGround() && !p.getAbilities().flying;
    }

    private static boolean solid(Entity s) {
        return s instanceof Decked d && !s.isRemoved() && d.firm() && !d.hull().isEmpty();
    }

    private static List<double[]> hull(Entity s) {
        return ((Decked) s).footing();
    }

    private static void step(LocalPlayer p, boolean end) {
        if (!walks(p) || DoorView.inTransit()) { // through a ship's open doorway its hull is no wall
            ship = null;
            return;
        }
        if (ship != null && (ship.level() != p.level() || !solid(ship) || !near(p, ship))) ship = null;
        if (ship == null) {
            carried = stands = false;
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
        HullWalk.Step s = HullWalk.walk(hull(ship), place, by, p.getBbWidth() / 2, p.getBbHeight(), p.maxUpStep(), stands || climbs(p));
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
        if (carried && !stands && (p.onGround() || p.getAbilities().flying || p.isFallFlying() || p.isInWater() || !HullWalk.over(hull(ship), s.at()))) carried = false;
        float turned = Mth.wrapDegrees(ship.getYRot() - yaw);
        if (carried && turned != 0) {
            p.setYRot(p.getYRot() + turned);
            p.setYHeadRot(p.getYHeadRot() + turned);
        }
        keep(p, now);
        if (end) find(p);
    }

    private static void keep(LocalPlayer p, Matrix4f now) {
        last = p.position();
        place = on(now, last);
        yaw = ship.getYRot();
    }

    /** The nearest one. Whoever is on one already changes to another only where they stand on that and are past the first's edge. */
    private static void find(LocalPlayer p) {
        Entity best = ship;
        double least = ship == null ? NEAR : apart(p, ship);
        for (Entity s : p.level().getEntities(p, p.getBoundingBox().inflate(24), OnHull::solid)) {
            double d = apart(p, s);
            if (s != ship && d < least && (!carried || d < 1e-4)) {
                best = s;
                least = d;
            }
        }
        if (best == ship) return;
        ship = best;
        stands = carried = false;
        keep(p, lie(ship));
    }

    /** As far as this from one, squared, its boxes are looked at. */
    private static final double NEAR = 16;

    private static double apart(LocalPlayer p, Entity s) {
        return ((Decked) s).distanceToHull(p.position());
    }

    private static boolean near(LocalPlayer p, Entity s) {
        return apart(p, s) < NEAR;
    }

    private static Matrix4f lie(Entity s) {
        PoseStack pose = new PoseStack();
        if (s instanceof ShipEntity flown) HelmClient.lie(pose, flown, 1);
        else pose.mulPose(Axis.YP.rotationDegrees(-s.getYRot()));
        return pose.last().pose();
    }

    private static double[] on(Matrix4f lie, Vec3 world) {
        Vec3 d = world.subtract(ship.position());
        Vector3f v = new Matrix4f(lie).invert().transformPosition(new Vector3f((float) d.x, (float) d.y, (float) d.z));
        return new double[]{v.x, v.y, v.z};
    }
}

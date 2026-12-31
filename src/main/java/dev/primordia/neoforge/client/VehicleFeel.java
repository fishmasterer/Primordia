package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.Handling;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** What a vehicle under way feels like: riders and the view tip with its body ({@link Handling}), and a boat leaves a wake. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class VehicleFeel {
    private VehicleFeel() {}

    /** How near a boat's wake is drawn, in blocks, and the speeds its wake and its spray begin at, in blocks a second. */
    private static final double RANGE = 64, WAKE = 1.2, SPRAY = 4;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        boolean leans = PrimordiaConfig.get(PrimordiaClientConfig.SHIP_LEANS);
        for (VehicleEntity v : mc.level.getEntitiesOfClass(VehicleEntity.class, mc.player.getBoundingBox().inflate(RANGE))) {
            v.steady = !leans && aboard(v);
            if (v.isInWater() && !v.knockedOut()) wake(v);
        }
    }

    /** Whether the viewer looks out from a seat of it. */
    private static boolean aboard(VehicleEntity v) {
        Minecraft mc = Minecraft.getInstance();
        return mc.getCameraEntity() != null && mc.getCameraEntity().getVehicle() == v && mc.options.getCameraType().isFirstPerson();
    }

    /** Ripples that spread from both sides of the stern, and spray off the bow at speed. */
    private static void wake(VehicleEntity v) {
        if (v.flies() == null && v.design().chassis().domain != VehiclePart.Domain.SEA) return;
        double dx = v.getX() - v.xo, dz = v.getZ() - v.zo, speed = Math.hypot(dx, dz) * 20;
        if (speed < WAKE) return;
        RandomSource r = v.getRandom();
        double yaw = v.getYRot() * Mth.DEG_TO_RAD, fx = -Math.sin(yaw), fz = Math.cos(yaw), half = v.getBbWidth() * 0.4;
        double y = v.getY() + v.getFluidHeight(FluidTags.WATER) + 0.03, share = Math.min(1, speed / 8);
        double[] length = v.length();
        // Going astern, the stern is what cuts the water.
        boolean ahead = dx * fx + dz * fz >= 0;
        double stern = ahead ? length[0] : length[1], bow = ahead ? length[1] : length[0];
        for (int side = -1; side <= 1; side += 2) {
            double sx = fz * side, sz = -fx * side;
            if (r.nextFloat() < 0.35 + 0.65 * share)
                v.level().addParticle(ParticleTypes.FISHING, v.getX() + fx * stern + sx * half, y, v.getZ() + fz * stern + sz * half,
                        sx * (0.03 + 0.06 * share), 0.01, sz * (0.03 + 0.06 * share));
            if (speed > SPRAY) for (int i = 0; i < 1 + (int) (2 * share); i++)
                v.level().addParticle(ParticleTypes.SPLASH, v.getX() + fx * bow * 0.9 + sx * half * (0.5 + r.nextDouble() * 0.5), y + 0.05, v.getZ() + fz * bow * 0.9 + sz * half * (0.5 + r.nextDouble() * 0.5),
                        dx + sx * 0.12 * share, 0, dz + sz * 0.12 * share);
        }
        if (r.nextFloat() < share * 0.5)
            v.level().addParticle(ParticleTypes.BUBBLE_POP, v.getX() + fx * stern + (r.nextDouble() - 0.5) * half, y, v.getZ() + fz * stern + (r.nextDouble() - 0.5) * half, 0, 0.01, 0);
    }

    /** Seen from outside, the camera stands as much further back as the vehicle is bigger. */
    @SubscribeEvent
    public static void back(CalculateDetachedCameraDistanceEvent e) {
        if (e.getCamera().getEntity() != null && e.getCamera().getEntity().getVehicle() instanceof VehicleEntity v) e.setDistance((float) (e.getDistance() * v.size() * 1.25));
    }

    /** The picture from a seat tips with the body, less than it does. */
    @SubscribeEvent
    public static void view(ViewportEvent.ComputeCameraAngles e) {
        Entity viewer = e.getCamera().getEntity();
        if (viewer == null || !(viewer.getVehicle() instanceof VehicleEntity v) || !aboard(v) || v.knockedOut()) return;
        float partial = (float) e.getPartialTick();
        Handling.Lie lie = v.lie(partial);
        double off = Math.toRadians(Mth.wrapDegrees(e.getYaw() - Mth.rotLerp(partial, v.yRotO, v.getYRot())));
        // Looking ahead its lean tips the horizon; looking out over its side, its nose does.
        // On land the ground tips it all the time, and a horizon that swings with every block makes a driver sick.
        double share = v.aloft() || v.isInWater() ? 0.6 : 0.25;
        e.setRoll((float) (e.getRoll() + share * (lie.lean() * Math.cos(off) + lie.nose() * Math.sin(off))));
    }

    /** Tips a rider with the body, about where they sit: the seat itself has moved already. */
    static void sit(LivingEntity e, PoseStack pose, float partial) {
        if (!(e.getVehicle() instanceof VehicleEntity v) || v.knockedOut()) return;
        Vec3 seat = e.getVehicleAttachmentPoint(v);
        Handling.Lie lie = v.lie(partial);
        float yaw = -Mth.rotLerp(partial, v.yRotO, v.getYRot());
        pose.translate(seat.x, seat.y, seat.z);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.mulPose(Axis.XP.rotationDegrees((float) -lie.nose()));
        pose.mulPose(Axis.ZP.rotationDegrees((float) lie.lean()));
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.translate(-seat.x, -seat.y, -seat.z);
    }

    /** How a creature's body sits on the seat it has aboard a vehicle, or null for one that stands: on foot, on a perch, or by one knocked out. */
    @javax.annotation.Nullable
    static dev.primordia.core.anim.Seated.Sitting seated(Entity e, dev.primordia.core.anim.CreatureRig rig, dev.primordia.core.anim.CreatureRig.Motion motion, float scale) {
        if (!(e.getVehicle() instanceof VehicleEntity v) || v.knockedOut()) return null;
        var at = v.place(e);
        return at == null || at.stands() ? null : dev.primordia.core.anim.Seated.sit(rig, motion,
                new dev.primordia.core.anim.Seated.Seat(edge(e), at.floor(), at.room(), at.wide()), scale);
    }

    /** How far the front edge of a seat is from its middle, in cells. */
    private static final double EDGE = 0.28;

    /** The same in blocks, for the seat someone has. */
    static double edge(Entity e) {
        return EDGE * ((VehicleEntity) e.getVehicle()).size();
    }

    /** The way the seat faces that someone has, degrees: a body sits square on it, whichever way its head looks. */
    static float faces(Entity e, float partial) {
        VehicleEntity v = (VehicleEntity) e.getVehicle();
        return Mth.rotLerp(partial, v.yRotO, v.getYRot()) + 90 * v.place(e).turn();
    }

    /** Vanilla's mobs and models aboard; a creature, and a player drawn as theirs, do the same in {@link CreatureRenderer} and {@link PlayerFormClient}. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void before(RenderLivingEvent.Pre<?, ?> e) {
        if (e.isCanceled() || !(e.getEntity().getVehicle() instanceof VehicleEntity)) return;
        e.getPoseStack().pushPose();
        sit(e.getEntity(), e.getPoseStack(), e.getPartialTick());
    }

    @SubscribeEvent
    public static void after(RenderLivingEvent.Post<?, ?> e) {
        if (e.getEntity().getVehicle() instanceof VehicleEntity) e.getPoseStack().popPose();
    }
}

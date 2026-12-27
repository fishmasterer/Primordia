package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.FrameStats;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.core.civ.vehicle.VehicleStages;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.civ.vehicle.Pads;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlock;
import dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A Vehicle Workshop's pad: a post at each corner, the crane arm beside it, as much of the vehicle as is built, and chocks
 * under one that is parked there. None of it is in anybody's way, and the vehicle is an entity only once it is done.
 */
public class WorkshopRenderer implements BlockEntityRenderer<VehicleWorkshopBlockEntity> {
    private static final ResourceLocation WOOD = ResourceLocation.withDefaultNamespace("textures/block/stripped_spruce_log.png");
    private static final float SIDE = VehiclePad.WIDE / 2f - 0.5f, END = VehiclePad.LONG / 2f - 0.15f, ARM_TOP = 6.4f;
    private static final int LOOK_EVERY = 20;

    /** How high the pad lies and what is parked there, looked up now and then. */
    private record Look(long at, double floor, VehicleEntity on) {}

    private static final Map<VehicleWorkshopBlockEntity, Look> LOOKS = new WeakHashMap<>();

    public WorkshopRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(VehicleWorkshopBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = be.getLevel();
        if (level == null || !(be.getBlockState().getBlock() instanceof VehicleWorkshopBlock)) return;
        BlockPos pos = be.getBlockPos();
        VehiclePad pad = Pads.of(level, pos);
        long now = level.getGameTime();
        Look look = LOOKS.get(be);
        if (look == null || Math.abs(now - look.at()) >= LOOK_EVERY) LOOKS.put(be, look = new Look(now, Pads.survey(level, pad).floor(), Pads.on(level, pad)));
        VehiclePad.Column m = pad.middle();
        int bright = LevelRenderer.getLightColor(level, new BlockPos(m.x(), pos.getY() + 1, m.z()));

        pose.pushPose();
        pose.translate(m.x() + 0.5 - pos.getX(), look.floor() - pos.getY(), m.z() + 0.5 - pos.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-be.getBlockState().getValue(VehicleWorkshopBlock.FACING).toYRot()));
        VertexConsumer wood = buffers.getBuffer(RenderType.entitySolid(WOOD));
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) {
            float px = x * (VehiclePad.WIDE / 2f - 0.15f), pz = z * END;
            DryDockArm.box(wood, pose, px - 0.13f, -1.1f, pz - 0.13f, px + 0.13f, 1.3f, pz + 0.13f, bright, 0xFFFFFFFF);
        }
        VertexConsumer metal = buffers.getBuffer(RenderType.entitySolid(DryDockArm.METAL));
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) {
            float px = x * (VehiclePad.WIDE / 2f - 0.15f), pz = z * END;
            DryDockArm.box(metal, pose, px - 0.17f, 1.3f, pz - 0.17f, px + 0.17f, 1.45f, pz + 0.17f, bright, DryDockArm.BRASS);
        }

        double[] hook = {0, 4.6, -END + 1.5}; // at rest over the end by the Workshop
        if (be.stage() > 0 && !YardView.covers(pos)) hook = building(be.building().orElseThrow().layout(), be.stage(), now, pose, buffers, bright, overlay);
        DryDockArm.arm(be, hook, SIDE, ARM_TOP, pose, buffers.getBuffer(RenderType.entitySolid(DryDockArm.METAL)), bright);
        pose.popPose();

        VehicleEntity v = look.on();
        if (v != null && !v.isRemoved() && !v.isVehicle() && !v.isInWater() && !v.railed() && !YardView.hides(v) && Pads.on(level, pad) == v) chocks(v, pos, partial, pose, buffers, bright);
    }

    /** Draws as much of the vehicle as stands, and says where the arm works: on each part of this stage in turn. */
    private static double[] building(ShipLayout whole, int stage, long now, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        ShipLayout shown = VehicleStages.shown(whole, stage);
        float size = (float) FrameStats.size(whole), across = size / (float) ShipLayout.ACROSS, up = size / (float) ShipLayout.UP;
        if (!shown.modules().isEmpty()) {
            // A part-built vehicle keeps its place: its own middle moves with every part.
            float[] at = ShipMesh.model(whole).origin(), is = ShipMesh.model(shown).origin();
            pose.pushPose();
            pose.translate((at[0] - is[0]) / 16f * across, (at[1] - is[1]) / 16f * up, (at[2] - is[2]) / 16f * across);
            pose.scale(size, size, size);
            VehicleRenderer.drawFrame(shown, pose, buffers, light, overlay);
            pose.popPose();
        }
        List<ShipLayout.Placed> parts = VehicleStages.parts(whole, stage);
        if (parts.isEmpty()) return new double[]{0, 3, 0};
        double[] to = ShipMesh.middle(whole, parts.get((int) (now / 30 % parts.size())));
        return new double[]{to[0] * across, to[1] * up, to[2] * across};
    }

    /** Wooden blocks before and behind a parked vehicle. */
    private static void chocks(VehicleEntity v, BlockPos pos, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        VertexConsumer wood = buffers.getBuffer(RenderType.entitySolid(WOOD));
        var at = v.getPosition(partial);
        double[] length = v.length();
        pose.pushPose();
        pose.translate(at.x - pos.getX(), at.y - pos.getY(), at.z - pos.getZ());
        pose.mulPose(Axis.YP.rotationDegrees(-v.getViewYRot(partial)));
        float wide = v.getBbWidth() / 2 * 0.8f;
        for (int x = -1; x <= 1; x += 2) for (double end : length) {
            float z = (float) (end + Math.signum(end) * 0.12), cx = x * wide;
            DryDockArm.box(wood, pose, cx - 0.22f, 0, z - 0.15f, cx + 0.22f, 0.18f, z + 0.15f, light, 0xFFFFFFFF);
            float in = z - (float) Math.signum(end) * 0.07f;
            DryDockArm.box(wood, pose, cx - 0.22f, 0.18f, in - 0.08f, cx + 0.22f, 0.32f, in + 0.08f, light, 0xFFFFFFFF);
        }
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(VehicleWorkshopBlockEntity be) {
        var level = be.getLevel();
        return level == null ? new AABB(be.getBlockPos()) : Pads.box(Pads.of(level, be.getBlockPos())).inflate(1);
    }

    @Override
    public boolean shouldRenderOffScreen(VehicleWorkshopBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}

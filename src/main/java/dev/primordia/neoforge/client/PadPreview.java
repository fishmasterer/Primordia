package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.Pads;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The outline of a Vehicle Workshop's pad: while a player holds a Workshop, where it would lie; and for a minute after one said
 * that its pad is blocked. What is in the way is outlined red, or amber where a town's builders would clear it.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PadPreview {
    private PadPreview() {}

    private static final int TICKS = 20 * 60, LOOK_EVERY = 5;
    private static BlockPos blocked;
    private static ResourceKey<Level> where;
    private static long until;
    private static VehiclePad looked;
    private static Pads.Survey lies;
    private static long at;

    /** Shows what blocks a Workshop's pad for a while. */
    static void show(BlockPos workshop) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        blocked = workshop;
        where = level.dimension();
        until = level.getGameTime() + TICKS;
    }

    /** The pad to draw now, or null. */
    private static VehiclePad pad(Minecraft mc) {
        for (InteractionHand hand : InteractionHand.values()) {
            var held = mc.player.getItemInHand(hand);
            if (!held.is(Vehicles.WORKSHOP_ITEM.get()) && !held.is(Vehicles.FIELD_WORKSHOP_ITEM.get())) continue;
            if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
            var ctx = new BlockPlaceContext(mc.player, hand, held, hit);
            return ctx.canPlace() ? Pads.of(ctx.getClickedPos(), ctx.getHorizontalDirection().getOpposite()) : null;
        }
        if (blocked == null) return null;
        if (!mc.level.dimension().equals(where) || mc.level.getGameTime() > until || !(mc.level.getBlockState(blocked).getBlock() instanceof dev.primordia.neoforge.civ.vehicle.VehicleWorkshopBlock)) {
            blocked = null;
            return null;
        }
        return Pads.of(mc.level, blocked);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture()) return; // see HutStakePreview: survives Sodium
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        VehiclePad pad = pad(mc);
        if (pad == null) return;
        long now = mc.level.getGameTime();
        if (!pad.equals(looked) || Math.abs(now - at) >= LOOK_EVERY) {
            looked = pad;
            at = now;
            lies = Pads.survey(mc.level, pad);
        }
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        boolean clear = lies.clear();
        AABB box = Pads.box(pad);
        float r = clear ? 0.45f : 1f, g = clear ? 1f : 0.75f, b = clear ? 0.75f : 0.3f;
        double floor = lies.floor() + 0.03;
        LevelRenderer.renderLineBox(pose, lines, new AABB(box.minX, floor, box.minZ, box.maxX, pad.y() + VehiclePad.HIGH, box.maxZ), r, g, b, 0.35f);
        LevelRenderer.renderLineBox(pose, lines, new AABB(box.minX, floor, box.minZ, box.maxX, floor + 0.02, box.maxZ), r, g, b, 1f);
        VehiclePad.Column m = pad.middle();
        // Where a vehicle stands, with a line the way it faces.
        LevelRenderer.renderLineBox(pose, lines, new AABB(m.x() - 1, floor, m.z() - 1, m.x() + 2, floor + 0.02, m.z() + 2).expandTowards(pad.dx(), 0, pad.dz()).expandTowards(-pad.dx(), 0, -pad.dz()), r, g, b, 0.6f);
        for (BlockPos p : lies.inTheWay()) {
            boolean land = RivalCityWorld.natural(mc.level.getBlockState(p));
            LevelRenderer.renderLineBox(pose, lines, new AABB(p).inflate(0.01), 1f, land ? 0.7f : 0.25f, 0.2f, 0.9f);
        }
        for (BlockPos p : lies.holes()) LevelRenderer.renderLineBox(pose, lines, new AABB(p).deflate(0.05), 1f, 0.7f, 0.2f, 0.5f);
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }
}

package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.tribe.HutStakeItem;
import dev.primordia.neoforge.tribe.TribeHuts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;
import java.util.Optional;

/**
 * The Hut Stake's and Building Plans' ghost outline (design list 06): while one is held, every block of the hut is outlined where
 * the player looks, green over clear ground and red where something built is in the way. The claim check happens on
 * the server when the stake goes down. Placeholder look until the design thread's art lands: plain line boxes.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class HutStakePreview {
    private HutStakePreview() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        // AFTER_ENTITIES, where the sea flora draws: AFTER_TRANSLUCENT_BLOCKS fires from inside vanilla's section
        // renderer, which renderer mods such as Sodium replace, so there the outline never showed (0.16.0 playtest).
        // Drawing mid-way through the translucent layer's render state was fragile even without them.
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack held = mc.player.getMainHandItem();
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        List<BlockPos> cells;
        if (held.getItem() instanceof HutStakeItem) {
            TribeHuts.Stake s = held.get(TribeHuts.STAKE.get());
            Optional<HutKind> k = s == null ? Optional.empty() : s.kind();
            Optional<Blueprint> bp = k.flatMap(TribeHuts::blueprint);
            if (bp.isEmpty()) return;
            cells = TribeHuts.footprint(bp.get(), HutStakeItem.origin(hit.getBlockPos(), hit.getDirection(), mc.level), s.turns());
        } else if (held.getItem() instanceof dev.primordia.neoforge.work.BuildingPlansItem) {
            // Building Plans get the same ghost (0.16.0 playtest: they showed only corner sparkles after placing).
            Optional<Blueprint> bp = dev.primordia.neoforge.work.Blueprints.get(dev.primordia.neoforge.work.BuildingPlansItem.blueprintOf(held));
            if (bp.isEmpty() || mc.player.isShiftKeyDown()) return; // sneak-use cancels a plan instead
            BlockPos origin = hit.getDirection() == net.minecraft.core.Direction.UP ? hit.getBlockPos().above() : hit.getBlockPos().relative(hit.getDirection());
            cells = TribeHuts.footprint(bp.get(), origin, dev.primordia.neoforge.work.Work.turnsToFace(mc.player.getDirection().getOpposite()));
        } else return;

        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (BlockPos p : cells) {
            boolean clear = TribeHuts.clearable(mc.level.getBlockState(p));
            // A blocked cell's box sits just outside the block in the way, so the block doesn't hide it.
            if (clear) LevelRenderer.renderLineBox(pose, lines, new AABB(p).deflate(0.03), 0.35f, 0.95f, 0.45f, 0.55f);
            else LevelRenderer.renderLineBox(pose, lines, new AABB(p).inflate(0.02), 1.0f, 0.25f, 0.2f, 0.9f);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }
}

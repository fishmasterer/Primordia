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
 * The Hut Stake's ghost outline (design list 06): while the stake is held, every block of the hut is outlined where
 * the player looks, green over clear ground and red where something built is in the way. The claim check happens on
 * the server when the stake goes down. Placeholder look until the design thread's art lands: plain line boxes.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class HutStakePreview {
    private HutStakePreview() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ItemStack held = mc.player.getMainHandItem();
        if (!(held.getItem() instanceof HutStakeItem)) return;
        TribeHuts.Stake s = held.get(TribeHuts.STAKE.get());
        Optional<HutKind> k = s == null ? Optional.empty() : s.kind();
        if (k.isEmpty() || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        Optional<Blueprint> bp = TribeHuts.blueprint(k.get());
        if (bp.isEmpty()) return;
        BlockPos origin = HutStakeItem.origin(hit.getBlockPos(), hit.getDirection(), mc.level);
        List<BlockPos> cells = TribeHuts.footprint(bp.get(), origin, s.turns());

        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (BlockPos p : cells) {
            boolean clear = TribeHuts.clearable(mc.level.getBlockState(p));
            AABB box = new AABB(p).deflate(0.03);
            if (clear) LevelRenderer.renderLineBox(pose, lines, box, 0.35f, 0.95f, 0.45f, 0.55f);
            else LevelRenderer.renderLineBox(pose, lines, box, 1.0f, 0.25f, 0.2f, 0.9f);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }
}

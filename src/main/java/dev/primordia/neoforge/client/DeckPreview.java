package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Decks;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * What a landing deck still wants, drawn in the world for a minute after the player was told of it: a ghost of each missing
 * plate, and a red outline round each block in the way. What has been put right since isn't drawn.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DeckPreview {
    private DeckPreview() {}

    private static final int TICKS = 20 * 60;
    private static VoyagePayloads.DeckView shown;
    private static ResourceKey<Level> where;
    private static long until;

    public static void show(VoyagePayloads.DeckView msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        shown = msg;
        where = level.dimension();
        until = level.getGameTime() + TICKS;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (shown == null || e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture()) return; // see HutStakePreview: survives Sodium
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().equals(where) || mc.level.getGameTime() > until) {
            shown = null;
            return;
        }
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        BlockState plate = Decks.PLATE.get().defaultBlockState();
        List<GhostBlocks.Ghost> ghosts = new ArrayList<>();
        for (BlockPos b : shown.missing()) if (!mc.level.getBlockState(b).is(Decks.PLATE.get())) ghosts.add(new GhostBlocks.Ghost(b, plate));
        GhostBlocks.render(pose, cam, ghosts, GhostBlocks.ALPHA);
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        for (BlockPos b : shown.wrong()) {
            BlockState s = mc.level.getBlockState(b);
            // On the deck itself land that isn't the town's stays red whatever is on it.
            if (b.getY() == shown.pad().getY() || !s.getCollisionShape(mc.level, b).isEmpty())
                if (!s.is(Decks.PLATE.get())) LevelRenderer.renderLineBox(pose, lines, new AABB(b).inflate(0.02), 1.0f, 0.25f, 0.2f, 0.9f);
        }
        pose.popPose();
        buffers.endBatch(RenderType.lines());
    }
}

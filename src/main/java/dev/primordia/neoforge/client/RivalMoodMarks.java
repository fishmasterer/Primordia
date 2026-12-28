package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.RivalMoodsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * A coloured mark over a rival's Totem while you are near (Spore shows each tribe's mood over its village): a dot and the
 * mood in a word, so it doesn't rest on colour alone. Hidden by walls like a name tag, and by F1.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class RivalMoodMarks {
    private RivalMoodMarks() {}

    /** What another tribe's neighbours are to it: its ally, its friend or its rival. */
    private static String bond(RivalMoodsPayload.Mark m) {
        return m.won() ? "ally_of" : m.mood() == dev.primordia.core.tribe.RivalRules.Mood.FRIENDLY ? "friend_of" : "rival_of";
    }

    @SubscribeEvent
    public static void world(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CampView.picture()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || ClientState.rivalMoods.marks().isEmpty()) return;
        PoseStack pose = e.getPoseStack();
        Vec3 cam = e.getCamera().getPosition();
        Font font = mc.font;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        for (RivalMoodsPayload.Mark m : ClientState.rivalMoods.marks()) {
            if (!mc.level.getBlockState(m.totem()).is(Primordia.RIVAL_TOTEM.get())) continue; // another world, or it fell just now
            Vec3 at = Vec3.atBottomCenterOf(m.totem()).add(0, 2.7, 0);
            float scale = 0.03f * (float) Math.max(1, at.distanceTo(cam) / 12);
            boolean theirs = !m.owner().isEmpty(); // another tribe's neighbours: say whose, and how the two get on, in a quiet grey
            String text = theirs ? Tidepool.tr("tribe.mood." + bond(m) + (m.owner().equals(RivalMoodsPayload.Mark.SOMEONE) ? "_another" : ""), m.owner())
                    : "\u25cf " + Tidepool.tr("tribe.mood." + (m.won() ? "won" : m.mood().name().toLowerCase(java.util.Locale.ROOT)));
            int colour = theirs ? 0xFFB8B8B8 : m.won() ? 0xFF6FC3FF : switch (m.mood()) {
                case FRIENDLY -> 0xFF7BD66B;
                case WARY -> 0xFFF2C14E;
                case HOSTILE -> 0xFFF06A5E;
            };
            pose.pushPose();
            pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
            pose.mulPose(e.getCamera().rotation());
            pose.scale(scale, -scale, scale);
            font.drawInBatch(text, -font.width(text) / 2f, -10, colour, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0x66000000, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffers.endBatch();
    }
}

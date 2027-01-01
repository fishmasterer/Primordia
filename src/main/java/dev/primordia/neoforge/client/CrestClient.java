package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.CrownMesh;
import dev.primordia.core.anim.GearMesh;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.CrestPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The kings in sight, of creatures and of the world: the crest on their heads and the title over them (docs/crowns.md). */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CrestClient {
    private CrestClient() {}

    /** By entity id. */
    private static final Map<Integer, CrestPayload> KINGS = new HashMap<>();

    public static void receive(CrestPayload msg) {
        if (msg.kind().isEmpty() && !msg.world()) KINGS.remove(msg.entity());
        else KINGS.put(msg.entity(), msg);
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(msg.entity()) instanceof Player p) p.refreshDisplayName();
    }

    static void render(Player p, CreatureRig rig, CreatureRig.Pose pose, List<OrientedBox> boxes, int bodyBoxes, PoseStack.Pose last, MultiBufferSource buffers, ResourceLocation skin,
                       int light, int overlay) {
        CrestPayload king = KINGS.get(p.getId());
        if (king == null || !king.crown() && (!king.worn() || king.kind().isEmpty())) return;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(skin));
        List<GearMesh.Piece> made = king.crown() ? CrownMesh.world(rig, pose, boxes, bodyBoxes) : CrownMesh.boxes(StageGoals.Style.parse(king.kind()), rig, pose, boxes, bodyBoxes);
        double over = ArmourRenderer.shown(p, net.minecraft.world.entity.EquipmentSlot.HEAD) ? dev.primordia.core.look.Barding.CROWN_LIFT : 0; // it goes on top of a helmet
        for (GearMesh.Piece b : made) CreatureRenderer.drawBox(vc, last, over == 0 ? b.box() : b.box().placed(1, b.box().ay().scale(over)), 0xFF000000 | b.rgb(), light, overlay);
    }

    /** The name over a king's head. The server names them in chat and in the player list itself. */
    @SubscribeEvent
    public static void name(PlayerEvent.NameFormat e) {
        CrestPayload king = e.getEntity().level().isClientSide ? KINGS.get(e.getEntity().getId()) : null;
        if (king != null) e.setDisplayname(Component.translatable(king.world() ? "primordia.name.world" : "primordia.name.king", e.getDisplayname()));
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) { KINGS.clear(); }
}

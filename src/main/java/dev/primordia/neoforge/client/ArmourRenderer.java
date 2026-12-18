package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.BodyMesher.ArmourSlot;
import dev.primordia.core.anim.CreatureRig;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

import java.util.List;

/**
 * Draws worn armour on a creature body as plates over the matching boxes, using the armour's own texture
 * (so iron looks like iron, and modded armour works) and the enchantment glint.
 */
public final class ArmourRenderer {
    private ArmourRenderer() {}

    /** Default leather colour, as vanilla uses. */
    static final int LEATHER = 0xFFA06540;

    static EquipmentSlot equipment(ArmourSlot slot) {
        return switch (slot) {
            case HEAD -> EquipmentSlot.HEAD;
            case CHEST -> EquipmentSlot.CHEST;
            case LEGS -> EquipmentSlot.LEGS;
            case FEET -> EquipmentSlot.FEET;
        };
    }

    /** Region of the 64x32 armour texture to stretch over each plate: helmet front, chest front, leg front. */
    static float[] uv(ArmourSlot slot) {
        return switch (slot) {
            case HEAD -> new float[]{8 / 64f, 0 / 32f, 16 / 64f, 8 / 32f};
            case CHEST -> new float[]{20 / 64f, 20 / 32f, 28 / 64f, 32 / 32f};
            case LEGS, FEET -> new float[]{4 / 64f, 20 / 32f, 8 / 64f, 32 / 32f};
        };
    }

    public static void render(LivingEntity entity, CreatureRig rig, CreatureRig.Pose pose, List<dev.primordia.core.anim.OrientedBox> boxes, int bodyBoxes, PoseStack.Pose last,
                              MultiBufferSource buffers, int light, int overlay) {
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaClientConfig.SHOW_ARMOUR)) return;
        List<BodyMesher.ArmourPlate> plates = null;
        for (ArmourSlot slot : ArmourSlot.values()) {
            ItemStack stack = entity.getItemBySlot(equipment(slot));
            if (!(stack.getItem() instanceof ArmorItem armour) || armour.getEquipmentSlot() != equipment(slot)) continue;
            if (plates == null) plates = BodyMesher.armour(rig, pose, boxes, bodyBoxes);
            boolean inner = slot == ArmourSlot.LEGS;
            float[] uv = uv(slot);
            for (var layer : armour.getMaterial().value().layers()) {
                ResourceLocation tex = layer.texture(inner);
                int colour = layer.dyeable() ? 0xFF000000 | DyedItemColor.getOrDefault(stack, LEATHER) : 0xFFFFFFFF;
                VertexConsumer vc = buffers.getBuffer(RenderType.armorCutoutNoCull(tex));
                for (var p : plates) if (p.slot() == slot) CreatureRenderer.drawBox(vc, last, p.box(), colour, light, overlay, uv);
            }
            if (stack.hasFoil()) {
                VertexConsumer glint = buffers.getBuffer(RenderType.armorEntityGlint());
                for (var p : plates) if (p.slot() == slot) CreatureRenderer.drawBox(glint, last, p.box(), 0xFFFFFFFF, light, overlay, uv);
            }
        }
    }
}

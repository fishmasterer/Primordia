package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.MeshLod;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.vanilla.CardDisplays;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderItemInFrameEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Species Cards on display (vanilla bridges audit, idea 2, after Supplementaries' statues): a recorded card in an item
 * frame shows a small figure of its creature, and one on an armour stand ({@link CardDisplays}) stands there in its
 * place, full size. Looks only: the server knows nothing of it beyond the card in the frame or on the stand.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SpeciesCardDisplays {
    private SpeciesCardDisplays() {}

    /** A design's rig and mesh, built once and kept for the last few designs on show. */
    private record Shown(CreatureRig rig, MeshLod.TickCache cache, double height, double length) {}

    private static final Map<Genome, Shown> SHOWN = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Genome, Shown> eldest) {
            return size() > 32;
        }
    };

    private static Shown shown(Genome g) {
        return SHOWN.computeIfAbsent(g, k -> {
            CreatureRig rig = new CreatureRig(k, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
            return new Shown(rig, new MeshLod.TickCache(), rig.bodyHeight() + k.maxRadius(), k.spineLength() + 2 * k.maxRadius());
        });
    }

    /** In a frame: a figure about half a block across, standing on the frame's lower edge and facing out. */
    @SubscribeEvent
    public static void frame(RenderItemInFrameEvent e) {
        Genome g = CardDisplays.design(e.getItemStack());
        if (g == null) return;
        e.setCanceled(true);
        Shown s = shown(g);
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        float scale = (float) (0.5 / Math.max(0.2, Math.max(s.height(), s.length())));
        pose.translate(0, -0.25, 0.03);
        // A frame on a floor or ceiling turns with the frame's own rotation, like any item in it.
        CreatureRenderer.renderStill(e.getItemFrameEntity(), g, s.rig(), s.cache(), 180 + e.getItemFrameEntity().getRotation() * 45f, scale,
                pose, e.getMultiBufferSource(), e.getPackedLight());
        pose.popPose();
    }

    /** On an armour stand: the creature stands there full size, facing the way the stand faces. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void stand(RenderLivingEvent.Pre<?, ?> e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ArmorStand stand)) return;
        ItemStack head = stand.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
        Genome g = CardDisplays.design(head);
        if (g == null) return;
        e.setCanceled(true);
        Shown s = shown(g);
        float scale = stand.isSmall() ? 0.5f : 1.0f;
        CreatureRenderer.renderStill(stand, g, s.rig(), s.cache(), stand.yBodyRot, scale, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight());
    }
}

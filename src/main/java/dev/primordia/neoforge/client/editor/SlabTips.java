package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/** Tips in the creature editor look like the rest of it: a dark slab with a pale edge in place of the game's purple one. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class SlabTips {
    private SlabTips() {}

    @SubscribeEvent
    public static void colour(RenderTooltipEvent.Color e) {
        if (!(Minecraft.getInstance().screen instanceof EditorScreen)) return;
        e.setBackground(0xF50F171D);
        e.setBorderStart(0x50FFFFFF);
        e.setBorderEnd(0x28FFFFFF);
    }
}

package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/** Tips in the creature editor look like the rest of it: dark hide with a bone edge in place of the game's purple box. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class EditorTips {
    private EditorTips() {}

    @SubscribeEvent
    public static void colour(RenderTooltipEvent.Color e) {
        if (!(Minecraft.getInstance().screen instanceof EditorScreen)) return;
        e.setBackground(0xF52C1A11);
        e.setBorderStart(0xC0D8C49A);
        e.setBorderEnd(0x808F7650);
    }
}

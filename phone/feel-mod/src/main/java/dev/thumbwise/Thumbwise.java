package dev.thumbwise;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Minecraft made easier to play by touch. All of it happens in the player's own game. */
@Mod(value = Thumbwise.ID, dist = Dist.CLIENT)
public final class Thumbwise {
    public static final String ID = "thumbwise";

    public Thumbwise(IEventBus bus, ModContainer mod) {
        mod.registerConfig(ModConfig.Type.CLIENT, Settings.SPEC);
        mod.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}

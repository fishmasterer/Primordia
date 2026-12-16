package dev.primordia.neoforge.client;

import net.minecraft.client.Minecraft;

/** Client-only calls made from common code inside an {@code isClientSide} check, so servers never load them. */
public final class ClientHooks {
    private ClientHooks() {}

    public static void openBlueprintCard(dev.primordia.core.civ.TownBuilding kind) {
        Minecraft.getInstance().setScreen(new BlueprintCardScreen(kind));
    }
}

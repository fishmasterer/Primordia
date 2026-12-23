package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.civ.vehicle.WorkshopPayloads;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Civilization vehicles on the client: the renderer and the Workshop screen. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class VehicleClient {
    private VehicleClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Vehicles.VEHICLE.get(), VehicleRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.civ.war.CityEngines.ENGINE.get(), SiegeEngineRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.civ.war.Harbours.CHAIN.get(), HarbourChainRenderer::new);
    }

    public static void open(dev.primordia.neoforge.civ.war.SiegeCamp.Open msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SiegeCampScreen s && s.banner().equals(msg.banner())) s.refresh(msg);
        else mc.setScreen(new SiegeCampScreen(msg));
    }

    public static void open(WorkshopPayloads.Open msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof VehicleWorkshopScreen s && s.pos().equals(msg.pos())) s.refresh(msg);
        else mc.setScreen(new VehicleWorkshopScreen(msg));
    }
}

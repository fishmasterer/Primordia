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
        e.registerEntityRenderer(Vehicles.WRECK.get(), WreckRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.civ.war.CityEngines.ENGINE.get(), SiegeEngineRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.civ.war.Harbours.CHAIN.get(), HarbourChainRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.civ.war.CityEngines.LADDER.get(), SiegeLadderRenderer::new);
    }

    /** The pilot of a vehicle of the air: the jump key climbs, the sprint key sinks. */
    @SubscribeEvent
    public static void fly(net.neoforged.neoforge.client.event.ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v) || v.flies() == null) return;
        boolean keys = mc.screen == null && v.getControllingPassenger() == mc.player;
        v.lift = !keys ? 0 : mc.options.keyJump.isDown() ? 1 : mc.options.keySprint.isDown() ? -1 : 0;
    }

    public static void open(dev.primordia.neoforge.civ.war.SiegeCamp.Open msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SiegeCampScreen s && s.banner().equals(msg.banner())) s.refresh(msg);
        else mc.setScreen(new SiegeCampScreen(msg));
    }

    public static void open(WorkshopPayloads.Open msg) {
        Minecraft mc = Minecraft.getInstance();
        if (!msg.pad().blocked().isEmpty() && msg.pad().on().isEmpty()) PadPreview.show(msg.pos());
        if (mc.screen instanceof VehicleEditorScreen s && s.pos().equals(msg.pos())) s.refresh(msg);
        else if (mc.screen instanceof YardScreen s && s.pos().equals(msg.pos())) s.refresh(msg);
        else if (msg.says().isEmpty()) {
            VehicleEditorScreen back = VehicleEditorScreen.resume(msg);
            mc.setScreen(back != null ? back : msg.first() && msg.pad().worker().isEmpty() ? VehicleEditorScreen.first(msg) : new YardScreen(msg));
        }
    }

    /** Who changes a vehicle at a pad now, and the design they have on it. */
    public static void bench(WorkshopPayloads.Bench msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof VehicleEditorScreen s && s.pos().equals(msg.pos())) s.bench(msg);
        else if (mc.screen instanceof YardScreen s && s.pos().equals(msg.pos())) s.bench(msg);
    }
}

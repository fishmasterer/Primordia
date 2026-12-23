package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import dev.primordia.neoforge.worldgen.PlanetSkyMsg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What this client was told of planets' days and skies ({@link PlanetSkyMsg}), and the planet's own time of day put on
 * this client's world while it is on one, every tick and every frame, so its sun, light and clocks follow the planet
 * and not the world's day the server sends each second.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PlanetSkyClient {
    private PlanetSkyClient() {}

    /** The last few planets told of: the one you are on, and the one your ship is over. */
    private static final Map<ResourceLocation, PlanetSkyMsg> told = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ResourceLocation, PlanetSkyMsg> eldest) {
            return size() > 8;
        }
    };

    public static void arrive(PlanetSkyMsg msg) {
        told.put(msg.dimension(), msg);
        keepTime();
    }

    /** The sky to draw in a world: its own planet's, or, in a ship's rooms, that of the planet the ship is over. */
    @Nullable
    static PlanetSkyMsg forLevel(ClientLevel level) {
        PlanetSkyMsg own = told.get(level.dimension().location());
        if (own != null) return own;
        VoyagePayloads.Ride r = RideClient.now();
        return r == null || r.is(VoyagePayloads.Ride.SPACE) ? null : told.get(r.dim());
    }

    /** Where the camera stands north to south, for how the ring lies: in a ship's rooms, where the ship is. */
    static double standingZ(ClientLevel level, double cameraZ) {
        if (told.containsKey(level.dimension().location())) return cameraZ;
        VoyagePayloads.Ride r = RideClient.now();
        return r == null ? cameraZ : r.z();
    }

    private static void keepTime() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        PlanetSkyMsg m = told.get(level.dimension().location());
        if (m != null && !level.dimensionType().hasFixedTime()) level.setDayTime(m.dayTime(level.getGameTime()));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        keepTime();
    }

    /** The server's time arrives between ticks: put the planet's back before anything is drawn. */
    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre e) {
        keepTime();
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        told.clear();
    }
}

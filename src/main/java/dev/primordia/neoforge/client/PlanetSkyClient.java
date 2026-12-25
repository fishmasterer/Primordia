package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.PlanetHeavens;
import dev.primordia.core.galaxy.SkyPixels;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Planet;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import dev.primordia.neoforge.worldgen.PlanetSkyMsg;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    /**
     * What to draw in a planet's sky.
     *
     * @param sun  its sun or suns, for the light they give the fog and the sunrise
     * @param suns the same as pictures
     * @param told what the server said of it, or null for a story planet, whose moon is the game's own
     */
    record Shown(PlanetHeavens.Sun sun, List<SkyPixels.SunAt> suns, @Nullable PlanetSkyMsg told) {}

    @Nullable
    private static Object shownOf;
    @Nullable
    private static Shown shown;

    /** The sky to draw in a world, or null where the game's own will do. */
    @Nullable
    static Shown shown(ClientLevel level) {
        PlanetSkyMsg m = forLevel(level);
        Object of = m != null ? m : story(level);
        if (of == null) return null;
        if (!of.equals(shownOf)) {
            shownOf = of;
            shown = m != null ? new Shown(m.sun(), SkyPixels.suns(m.starKind(), m.heavens().secondSun(), m.pair()), m)
                    : new Shown(PlanetHeavens.sun((Star.Kind) of, false), SkyPixels.suns((Star.Kind) of, false, Optional.empty()), null);
        }
        return shown;
    }

    /** What the star of a story planet is: of the one this world is, or the one the ship round these rooms is over. */
    @Nullable
    private static Star.Kind story(ClientLevel level) {
        Star.Kind own = story(level.dimension().location());
        if (own != null) return own;
        VoyagePayloads.Ride r = RideClient.now();
        return r == null || r.is(VoyagePayloads.Ride.SPACE) ? null : story(r.dim());
    }

    @Nullable
    private static Star.Kind story(ResourceLocation dimension) {
        if (!dimension.getNamespace().equals(Primordia.MODID)) return null; // the End is on the map too, and keeps its own sky
        String dim = dimension.toString();
        for (Planet p : Planets.all().values()) if (p.dimension().equals(dim)) return p.starRole().kind();
        return null;
    }

    /** Where the camera stands on the planet, for how the ring lies and where the giant is: in a ship's rooms, where the ship is. */
    static Vec3 standing(ClientLevel level, Vec3 camera) {
        if (told.containsKey(level.dimension().location())) return camera;
        VoyagePayloads.Ride r = RideClient.now();
        return r == null ? camera : new Vec3(r.x(), r.y(), r.z());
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
        shownOf = null;
        shown = null;
    }
}

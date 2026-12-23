package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.WaterRules;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.worldgen.PlanetLevel;
import dev.primordia.neoforge.worldgen.PlanetWeathers;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * Rain on the story planets ({@link WaterRules#raining}): often on a wet one, never on a dry one, and the world's own
 * weather between. A generated planet has its own storms, which follow its water too ({@link PlanetWeathers}).
 */
public final class PlanetRain {
    private PlanetRain() {}

    /** What a planet's gauges make of the weather, looked at once a second. */
    private record Looked(long at, boolean world, boolean rain) {}

    private static final ServerScoped<Map<ResourceKey<Level>, Looked>> looked = ServerScoped.of(HashMap::new); // memory-only: worked out again

    /** @param world whether it rains by the world's own weather */
    public static boolean raining(ServerLevel level, boolean world) {
        // Weather that an operator holds still is held still everywhere.
        if (level instanceof PlanetLevel) return world;
        return level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE) ? own(level, world) : world;
    }

    private static boolean own(ServerLevel level, boolean world) {
        long now = level.getGameTime();
        Looked l = looked.get().get(level.dimension());
        if (l == null || l.world != world || now < l.at || now - l.at >= 20) {
            var planet = Planets.entryAt(level);
            boolean rain = planet.isPresent() ? on(level.getServer(), planet.get().getKey(), world, now) : world;
            l = new Looked(now, world, rain);
            looked.get().put(level.dimension(), l);
        }
        return l.rain;
    }

    private static boolean on(MinecraftServer server, String planetId, boolean world, long now) {
        return WaterRules.raining(Climates.peek(server, planetId), world, Climates.seed(server, planetId), now);
    }

    /** Whether it would rain on a planet by the story planets' rule: game test servers have none of those open. */
    public static boolean forTestsRains(MinecraftServer server, String planetId, boolean world, long now) {
        return on(server, planetId, world, now);
    }
}

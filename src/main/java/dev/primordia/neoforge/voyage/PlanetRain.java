package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.WaterRules;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/** Rain on the planets ({@link WaterRules#raining}): often on a wet one, never on a dry one, and the world's own weather between. */
public final class PlanetRain {
    private PlanetRain() {}

    /** What a planet's gauges make of the weather, looked at once a second. */
    private record Looked(long at, boolean world, boolean rain) {}

    private static final ServerScoped<Map<ResourceKey<Level>, Looked>> looked = ServerScoped.of(HashMap::new); // memory-only: worked out again

    /** @param world whether it rains by the world's own weather */
    public static boolean raining(ServerLevel level, boolean world) {
        // Weather that an operator holds still is held still everywhere.
        return level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE) ? own(level, world) : world;
    }

    private static boolean own(ServerLevel level, boolean world) {
        long now = level.getGameTime();
        Looked l = looked.get().get(level.dimension());
        if (l == null || l.world != world || now < l.at || now - l.at >= 20) {
            var planet = Planets.entryAt(level);
            boolean rain = world;
            if (planet.isPresent()) {
                String id = planet.get().getKey();
                Climate c = Climates.peek(level.getServer(), id);
                rain = WaterRules.raining(c, world, Climates.seed(level.getServer(), id), now);
            }
            l = new Looked(now, world, rain);
            looked.get().put(level.dimension(), l);
        }
        return l.rain;
    }

    /** What the rule makes of a planet now, for a test to hold the world against. */
    public static boolean forTestsRule(ServerLevel level, boolean world) {
        String id = Planets.entryAt(level).orElseThrow().getKey();
        return WaterRules.raining(Climates.peek(level.getServer(), id), world, Climates.seed(level.getServer(), id), level.getGameTime());
    }

    /** A planet's own weather, looked at again now. */
    public static boolean forTestsRains(ServerLevel level, boolean world) {
        looked.get().clear();
        return own(level, world);
    }
}

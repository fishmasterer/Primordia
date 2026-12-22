package dev.primordia.neoforge.voyage.space;

import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/**
 * Where a ship diving at a generated planet gets its ground from. The planets round other stars are only stubs until
 * something makes them, which {@link dev.primordia.neoforge.voyage.Landings} does. Without it a planet that was
 * already made can be landed on and any other says it can't.
 */
public interface Grounds {
    /**
     * @param level   the planet's level, open; null if this landing is refused
     * @param refusal why, as a {@link dev.primordia.neoforge.util.Notify} key, or "" for {@code voyage.deep.no_landing}
     */
    record Opened(@Nullable ServerLevel level, String refusal) {}

    /** A pilot is diving at this planet: open its level, making it if need be. */
    Opened open(ServerPlayer pilot, int star, int index);

    /** Someone is on the way to this star: a good time to make its planets ready. */
    default void prepare(MinecraftServer server, int star) {}

    /** Only planets that were made already ({@code /primordia space planet}). */
    Grounds KEPT = (pilot, star, index) -> new Opened(RuntimePlanets.open(pilot.server, new PlanetId(Integer.toString(star), index)), "");

    /** The one in use. Set once, while the mod loads. */
    final class Hook {
        private Hook() {}

        static Grounds current = KEPT;

        public static void set(Grounds g) {
            current = g;
        }
    }
}

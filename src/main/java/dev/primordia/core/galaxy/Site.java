package dev.primordia.core.galaxy;

import java.util.Locale;
import java.util.Optional;

/**
 * Something somebody or something left on a generated planet, for a player to come upon (docs/generated-planets.md,
 * "Sites"). Kept in the planet's recipe; {@link SiteShapes} builds it.
 *
 * @param x    its middle
 * @param turn quarter turns, 0 to 3
 * @param seed how it has weathered, and which line it tells
 */
public record Site(Kind kind, int x, int z, int turn, long seed) {
    public Site {
        turn = Math.floorMod(turn, 4);
    }

    /** What it is. {@code radius} holds all of it, and {@code level} is how uneven the ground it stands on may be. */
    public enum Kind {
        /** A ring of standing stones about an altar. */
        STONES(14, 5),
        /** A roofless hall with its columns still up. */
        HALL(12, 4),
        /** The ship somebody came in. */
        WRECK(20, 9),
        /** A stair down to a sealed room. */
        VAULT(19, 4),
        /** The bones of something far bigger than anything living here now. */
        BONES(22, 7),
        /** A broken tower with its light still burning: you can see it from a long way off. */
        TOWER(6, 6);

        public final int radius, level;

        Kind(int radius, int level) {
            this.radius = radius;
            this.level = level;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }
}

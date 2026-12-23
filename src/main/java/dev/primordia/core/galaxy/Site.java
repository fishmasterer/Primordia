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

    /**
     * Whether a spot lies on it, or within {@code more} blocks of it. Most kinds are round; a long one (the causeway)
     * is a strip along its length, so the trees beside it are not cleared for a circle it does not fill.
     */
    public boolean covers(double px, double pz, double more) {
        double dx = px - x, dz = pz - z;
        if (kind.wide == 0) return Math.hypot(dx, dz) <= kind.radius + more;
        boolean alongX = turn % 2 == 0;
        double along = Math.abs(alongX ? dx : dz), across = Math.abs(alongX ? dz : dx);
        return along <= kind.radius + more && across <= kind.wide + more;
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
        TOWER(6, 6),
        // ---- P3: twelve more, and six of them do something ({@link dev.primordia.core.voyage.FindRules}) ----
        /** A cracked dome with a brass ring: its sight glass charts a star. */
        OBSERVATORY(12, 4),
        /** A shaft twenty deep with a stair round it, and water or magma at its foot. */
        WELL(7, 3),
        /** A walled garden gone wild, growing one plant found nowhere else on the planet. */
        GARDEN(12, 3),
        /** A head four storeys tall, half sunk. */
        IDOL(9, 6),
        /** 120 blocks of broken road on arches, ending in the air. Its radius is half its length; it is 3 wide. */
        CAUSEWAY(62, 12, 4),
        /** A pillar with a cold lamp at its foot: lit, it shows the planet's other finds. */
        BEACON(6, 4),
        /** An adit, props and a short gallery, with a little of the planet's own ore. */
        MINE(13, 7),
        /** A sunk fighting ring with seats: stepping in wakes its guardian. */
        RING(14, 3),
        /** A creature of a species that no longer lives here, in clear ice or amber. */
        ICE_TOMB(8, 4),
        /** Rows of stone tablets, most broken: one still reads. */
        ARCHIVE(11, 4),
        /** A quay on a shore, and a hull sunk beside it. */
        DOCK(15, 6),
        /** A small lander of somebody's, still ticking. */
        PROBE(5, 4),
        // ---- under a sea, and dealt nowhere else ({@link PlanetSites#sea}) ----
        /** A glass dome on legs with air in it still, and a way in through its floor. */
        DOME(9, 5),
        /** A shell as big as a house, a little open. */
        SHELL(8, 5),
        /** Black chimneys round a warm vent, with bubbles all the way up. */
        VENTS(10, 6);

        public final int radius, level;
        /** For a long kind, half its width; 0 for a round one. */
        public final int wide;

        Kind(int radius, int level) {
            this(radius, level, 0);
        }

        Kind(int radius, int level, int wide) {
            this.radius = radius;
            this.level = level;
            this.wide = wide;
        }

        /** The six that were all there were before P3, in the order old recipes rolled them. */
        public static final java.util.List<Kind> FIRST_SIX = java.util.List.of(STONES, HALL, WRECK, VAULT, BONES, TOWER);

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether it lies on a sea's floor. */
        public boolean sunk() {
            return this == DOME || this == SHELL || this == VENTS;
        }

        public static Optional<Kind> byId(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return Optional.of(k);
            return Optional.empty();
        }
    }
}

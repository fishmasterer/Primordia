package dev.primordia.core.galaxy;

import java.util.List;

/**
 * One star of a {@link Galaxy}. Worked out from the world seed and never saved: only its address is.
 *
 * @param address its number in the galaxy, the same for the same seed and size; saves and commands name a star by it
 * @param x       where it is on the map, from the centre, in map units ({@link DriveRange} uses the same)
 * @param y       as x
 * @param name    made up from syllables, one of a kind in its galaxy
 * @param kind    its colour or what it is
 * @param role    its part in the story, or {@link Role#NONE}
 * @param link    the other end of a black hole's pair, or -1
 * @param planets stubs for the planets later releases will build here; the story planets are not among them
 * @param turn    how many planets the stars nearer home have, counting the stars with planets out from the home
 *                star; -1 for a star with none. What a planet is dealt ({@link PlanetCharacters}) goes round by it, so
 *                the planets a pilot meets one after another differ
 * @param living  the same, counting only the planets with life ({@link PlanetLives#alive}); -1 for a star with none
 */
public record Star(int address, double x, double y, String name, Kind kind, Role role, int link, List<Stub> planets, int turn, int living) {
    public Star {
        planets = List.copyOf(planets);
    }

    /** A star with no place in the deal. */
    public Star(int address, double x, double y, String name, Kind kind, Role role, int link, List<Stub> planets) {
        this(address, x, y, name, kind, role, link, planets, -1, -1);
    }

    public enum Kind {
        RED("red"), YELLOW("yellow"), BLUE("blue"), BINARY("binary"), BLACK_HOLE("black_hole"), YOUNG("young"), CENTRE("centre");

        public final String id;

        Kind(String id) {
            this.id = id;
        }

        public static Kind byId(String id) {
            for (Kind k : values()) if (k.id.equals(id)) return k;
            return YELLOW;
        }
    }

    /** The stars with a part in the story. The Home Cluster is {@link #HOME}, {@link #NEAR} and {@link #FAR}. */
    public enum Role {
        NONE("", -1),
        /** The Kiln's star. */
        CENTRE("centre", 0),
        /** Your own world's star. */
        HOME("home", 1),
        /** The home star's nearest neighbour. */
        NEAR("near", 2),
        /** The next nearest. */
        FAR("far", 3);

        /** What a planet file's {@code star} field calls it. */
        public final String id;
        /** Which planets go there when their file doesn't say: the old chart's ring. */
        public final int ring;

        Role(String id, int ring) {
            this.id = id;
            this.ring = ring;
        }

        /** What a story star is, the same in every galaxy. */
        public Kind kind() {
            return switch (this) {
                case CENTRE -> Kind.CENTRE;
                case NEAR -> Kind.RED;
                case FAR -> Kind.BLUE;
                case HOME, NONE -> Kind.YELLOW;
            };
        }

        public boolean cluster() {
            return this == HOME || this == NEAR || this == FAR;
        }

        /** The star a planet file names, or the one its ring belongs to when it names none (or one that isn't there). */
        public static Role of(String star, int ring) {
            for (Role r : values()) if (r != NONE && r.id.equals(star)) return r;
            for (Role r : values()) if (r != NONE && r.ring == ring) return r;
            return FAR;
        }
    }

    /** A planet with no world yet: which it is counting out from its star, how far out it circles, and its own seed. */
    public record Stub(int index, int orbit, long seed) {}

    public double distance(Star o) {
        return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y));
    }
}

package dev.primordia.core.voyage.ship;

/** How a room's lamps are set. Whoever is aboard changes it by using a lamp; the lamps are the ship's own and are always there. */
public enum Lamps {
    /** In the colours of its sort of room ({@link Zone.Look}), as every ship's are at first. */
    ROOM(0, 0, 15),
    WARM(0xFFB55E, 0xFFE2BC, 15), WHITE(0xF4F8FF, 0xF6FAFF, 15),
    /** Only a little light, for a room to rest in. Still enough for crops to grow under. */
    LOW(0xD98A48, 0xFFDDB6, 11);

    private final int glow, tint;
    /** How much light one gives, of 15. */
    public final int light;

    Lamps(int glow, int tint, int light) {
        this.glow = glow;
        this.tint = tint;
        this.light = light;
    }

    /** What the strips and lamps of such a room shine in, {@code 0xRRGGBB}. */
    public int glow(Zone room) {
        return this == ROOM ? room.look.glow : glow;
    }

    /** What its walls, floor and ceiling are multiplied by. */
    public int tint(Zone room) {
        return this == ROOM ? room.look.tint : tint;
    }

    public Lamps next() {
        return values()[(ordinal() + 1) % values().length];
    }

    /** Where in the ceiling of its cell a lamp is, from the cell's corner. */
    public static final int X = 3, Z = 2;

    /**
     * How far from the middle of its block a lamp is drawn, with all that hangs round it: a room is four blocks wide, so its middle is
     * where four blocks meet.
     */
    public static final double OFF_X = (Rooms.ACROSS + 1) / 2.0 - (X + 0.5), OFF_Z = (Rooms.ACROSS + 1) / 2.0 - (Z + 0.5);

    /** Whether a place in a ceiling is one of the four blocks a lamp is drawn on. */
    public static boolean lit(int x, int z) {
        int cx = Math.floorMod(x, Rooms.ACROSS), cz = Math.floorMod(z, Rooms.ACROSS);
        return (cx == 2 || cx == 3) && (cz == 2 || cz == 3);
    }

    /** The lamp over the cell a place on a floor is in; {@code floor} is how high that floor is. */
    public static Rooms.Spot over(int x, int floor, int z) {
        return new Rooms.Spot(Math.floorDiv(x, Rooms.ACROSS) * Rooms.ACROSS + X, floor + Rooms.UP, Math.floorDiv(z, Rooms.ACROSS) * Rooms.ACROSS + Z);
    }

    /** How dark the lamps are turned at the ship's night, 0 by day to 1, by the time of day. They go down and come up over a minute. */
    public static float night(long time) {
        long t = Math.floorMod(time, 24000L);
        return t < 12800 ? 0 : t < 14000 ? (t - 12800) / 1200f : t < 22500 ? 1 : t < 23700 ? (23700 - t) / 1200f : 0;
    }
}

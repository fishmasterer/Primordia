package dev.primordia.core.field;

/** How much of a battlefield is fought on, by how many fight. The ground is the same; only its edge moves. */
public enum FieldSize {
    SMALL(192, 110), MEDIUM(256, 150), LARGE(320, 190);

    /** Blocks from edge to edge, and between the fronts of the two deployment zones. */
    public final int across, between;

    /** Half a zone's width along its edge, and how deep it goes. Within the glade every plan keeps clear. */
    public static final int ZONE_HALF = 32, ZONE_DEEP = 28;
    /** How much further forward the side that was caught, or stood its ground, deploys. */
    public static final int FORWARD = 40;

    FieldSize(int across, int between) {
        this.across = across;
        this.between = between;
    }

    public static FieldSize of(int fighters) {
        return fighters < 40 ? SMALL : fighters <= 80 ? MEDIUM : LARGE;
    }

    public int half() {
        return across / 2;
    }

    /** Whether a spot, from the field's middle, is on the ground that is fought on. */
    public boolean holds(double x, double z) {
        return Math.abs(x) <= half() && Math.abs(z) <= half();
    }
}

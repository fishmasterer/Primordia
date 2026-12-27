package dev.primordia.core.civ;

import java.util.Arrays;
import java.util.List;

/**
 * The plans a big rival city can be laid on (docs/big-cities.md): its outline, gates, keep, streets and open places.
 * Everything is relative to the bell stone at 0, 0, with the one gate a siege attacks on the south side; whoever places a
 * city turns the finished plan by quarters. The sizes and proportions follow what many towns of the same kind of game
 * have in common; no town of any game is copied.
 *
 * <p>The outline is a union of {@link Rect}s, and {@link #outside} is the only thing to ask how far off a city a spot
 * is: no city here is a square, so never work from a half-width.
 */
public enum CityShape {
    /** A small, deep town with its keep high in the far corner, over ground that falls away. */
    HILL(rects(-90, -60, 88, 70, -60, 70, 76, 118, -45, 118, 45, 130, -70, -110, 109, -60, 0, -143, 109, -110),
            0, 130, 76, -114, 20,
            rects(0, 34, 0, 130, 0, -52, 0, -34, 0, -52, 76, -52, 76, -72, 76, -52, -90, 0, -34, 0, 34, 0, 88, 0),
            List.of(new SideGate(true, 86, 0), new SideGate(false, -88, 0)),
            List.of(new Spot(Place.MARKET, -80, 26), new Spot(Place.TEMPLE, -60, -102), new Spot(Place.GREEN, 44, -43), new Spot(Place.PARADE, 8, -98),
                    arena(5, 37, 1)),
            Edge.DROP, rects(-20, -400, 400, -144, 110, -400, 400, -59)),

    /** The smallest: a fort town whose keep stands at the water, halfway in. */
    HARBOUR_FORT(rects(-120, -70, 153, 60, -80, 60, 120, 85, -50, 85, 90, 100, -90, -100, 110, -70),
            10, 100, -92, -8, 10,
            rects(10, 45, 10, 100, -92, 45, 10, 45, -92, 27, -92, 45, 0, 34, 0, 45, 0, -92, 0, -34, 34, 0, 153, 0),
            List.of(new SideGate(true, 151, 0)),
            List.of(new Spot(Place.MARKET, 50, 40), new Spot(Place.TEMPLE, -40, 50), new Spot(Place.GREEN, 100, 8), new Spot(Place.PARADE, -62, -88),
                    arena(37, -64, 0)),
            Edge.QUAY, rects(-400, -400, -121, 400)),

    /** One whole side open to the water, with the market on the quay. */
    RIVER(rects(-130, -60, 150, 60, -130, 60, 110, 88, -60, 88, 90, 112, -130, -112, 72, -60),
            15, 112, 34, -82, 12,
            rects(15, 45, 15, 112, 0, 45, 15, 45, 0, 34, 0, 45, 0, -42, 0, -34, 0, -42, 34, -42, 34, -47, 34, -42, -124, 0, -34, 0, 34, 0, 150, 0),
            List.of(new SideGate(true, 148, 0)),
            List.of(new Spot(Place.MARKET, -118, 12), new Spot(Place.TEMPLE, -80, -78), new Spot(Place.GREEN, 100, 10), new Spot(Place.PARADE, 72, -48),
                    arena(37, 5, 2)),
            Edge.QUAY, rects(-400, -400, -131, 400)),

    /** The usual town: wide, walled all round, on two streets that cross. */
    CROSSROADS(rects(-150, -40, 172, 50, -172, -20, -150, 38, -110, 50, 130, 90, -50, 90, 80, 112, -120, -84, 140, -40, -60, -112, 70, -84),
            0, 112, 0, -86, 12,
            rects(0, 34, 0, 112, 0, -52, 0, -34, -172, 0, -34, 0, 34, 0, 172, 0, -60, 5, -60, 80, 110, -76, 110, 84),
            List.of(new SideGate(true, 170, 0), new SideGate(false, -170, 0)),
            List.of(new Spot(Place.MARKET, 60, 42), new Spot(Place.TEMPLE, 60, -78), new Spot(Place.GREEN, -140, 8), new Spot(Place.PARADE, -52, 42),
                    arena(-108, -64, 0)),
            Edge.WALL, List.of()),

    /** Twice as deep as wide: one bent street from the gate to a far keep. */
    LONG(rects(-95, -70, 80, 60, -70, 60, 95, 120, -45, 120, 60, 150, -80, -150, 95, -70, -95, -215, 70, -150, -50, -250, 40, -215),
            8, 150, -5, -222, 12,
            rects(8, 90, 8, 150, 0, 90, 8, 90, 0, 34, 0, 90, 0, -114, 0, -34, 0, -114, 30, -114, 30, -165, 30, -114, -5, -165, 30, -165, -5, -188, -5, -165,
                    -95, 0, -34, 0, 34, 0, 80, 0),
            List.of(new SideGate(true, 78, 0), new SideGate(false, -93, 0)),
            List.of(new Spot(Place.MARKET, 40, 74), new Spot(Place.TEMPLE, -70, -132), new Spot(Place.GREEN, 35, -147), new Spot(Place.PARADE, -82, -204),
                    arena(5, -109, 1)),
            Edge.WALL, List.of()),

    /** The largest, with two of most things. A world has one at most. */
    GREAT(rects(-200, -60, 227, 50, -170, 50, 190, 96, -70, 96, 110, 124, -180, -120, 200, -60, -90, -150, 90, -120),
            20, 124, -20, -122, 16,
            rects(20, 60, 20, 124, 0, 60, 20, 60, 0, 34, 0, 60, 0, -62, 0, -34, -20, -62, 0, -62, -20, -83, -20, -62, -200, 0, -34, 0, 34, 0, 227, 0,
                    -110, -110, -110, 88, 120, -110, 120, 88),
            List.of(new SideGate(true, 225, 0), new SideGate(false, -198, 0)),
            List.of(new Spot(Place.MARKET, 60, 48), new Spot(Place.TEMPLE, 140, -62), new Spot(Place.GREEN, -160, 14), new Spot(Place.PARADE, -92, -112),
                    new Spot(Place.MARKET, -72, 46), new Spot(Place.GREEN, 160, 14), new Spot(Place.TEMPLE, -160, -62), arena(41, -64, 0)),
            Edge.WALL, List.of());

    /** The ground between these corners, both of them in it. */
    public record Rect(int x0, int z0, int x1, int z1) {
        public boolean has(int x, int z) {
            return x >= x0 && x <= x1 && z >= z0 && z <= z1;
        }

        Rect grown(int n) {
            return new Rect(x0 - n, z0 - n, x1 + n, z1 + n);
        }

        boolean near(Rect r, int gap) {
            return r.x0 - gap <= x1 && r.x1 + gap >= x0 && r.z0 - gap <= z1 && r.z1 + gap >= z0;
        }

        public int outside(int x, int z) {
            return Math.max(0, Math.max(Math.max(x0 - x, x - x1), Math.max(z0 - z, z - z1)));
        }
    }

    /** What stands at an edge of the city. */
    public enum Edge { WALL, QUAY, DROP }

    public enum Place { MARKET, TEMPLE, GREEN, PARADE, ARENA }

    /**
     * An open place, by its north-west corner.
     *
     * @param front the side its street runs along: 0 south, 1 west, 2 north, 3 east
     */
    public record Spot(Place kind, int x0, int z0, int width, int depth, int front) {
        Spot(Place kind, int x0, int z0) {
            this(kind, x0, z0, PLACE, PLACE, 0);
        }

        public Rect ground() {
            return new Rect(x0, z0, x0 + width - 1, z0 + depth - 1);
        }
    }

    /** Room for the colosseum, its long side east to west if its front is south, and else north to south. */
    private static Spot arena(int x0, int z0, int front) {
        boolean turned = front != 0;
        return new Spot(Place.ARENA, x0, z0, turned ? ARENA_DEPTH : ARENA_WIDTH, turned ? ARENA_WIDTH : ARENA_DEPTH, front);
    }

    /** A gate for roads and traders, shut in a siege: the middle of its passage, in the east wall or the west one. */
    public record SideGate(boolean east, int x, int z) {}

    public static final int PLACE = 34;
    /** The colosseum's ground, stands and stairs and all. */
    public static final int ARENA_WIDTH = 72, ARENA_DEPTH = 60;
    /** Today's city inside its wall street, which every big city has for its old town: 34 out from the bell each way. */
    public static final int OLD_TOWN = CityGrid.WALL_STREET - 1;
    /** The keep's half-width inside its bank. */
    public static final int KEEP = 22;

    private final List<Rect> outline, streets, openGround;
    private final List<SideGate> sideGates;
    private final List<Spot> places;
    private final Edge open;
    /** The gate's middle on the outline, the keep's middle, and how high the keep stands. */
    public final int gateX, gateZ, keepX, keepZ, keepRise;
    private final Rect bounds;

    CityShape(List<Rect> outline, int gateX, int gateZ, int keepX, int keepZ, int keepRise, List<Rect> streets, List<SideGate> sideGates,
              List<Spot> places, Edge open, List<Rect> openGround) {
        this.outline = outline;
        this.gateX = gateX;
        this.gateZ = gateZ;
        this.keepX = keepX;
        this.keepZ = keepZ;
        this.keepRise = keepRise;
        this.streets = streets;
        this.sideGates = sideGates;
        this.places = places;
        this.open = open;
        this.openGround = openGround;
        this.bounds = new Rect(outline.stream().mapToInt(Rect::x0).min().orElseThrow(), outline.stream().mapToInt(Rect::z0).min().orElseThrow(),
                outline.stream().mapToInt(Rect::x1).max().orElseThrow(), outline.stream().mapToInt(Rect::z1).max().orElseThrow());
    }

    private static List<Rect> rects(int... v) {
        Rect[] out = new Rect[v.length / 4];
        for (int i = 0; i < out.length; i++) out[i] = new Rect(v[i * 4], v[i * 4 + 1], v[i * 4 + 2], v[i * 4 + 3]);
        return List.copyOf(Arrays.asList(out));
    }

    /** The smallest rectangle round the outline. */
    public Rect bounds() { return bounds; }

    public List<Rect> outline() { return outline; }

    /** The streets' middle lines, five wide in all. */
    public List<Rect> streets() { return streets; }

    public List<SideGate> sideGates() { return sideGates; }

    public List<Spot> places() { return places; }

    /** The edge this plan has instead of a wall somewhere, or WALL if it is walled all round. */
    public Edge open() { return open; }

    /** What the edge is towards a spot outside the city. */
    public Edge edgeTowards(int x, int z) {
        for (Rect r : openGround) if (r.has(x, z)) return open;
        return Edge.WALL;
    }

    public boolean has(int x, int z) {
        for (Rect r : outline) if (r.has(x, z)) return true;
        return false;
    }

    /** How far outside the city a spot is, 0 inside it. */
    public int outside(int x, int z) {
        int least = Integer.MAX_VALUE;
        for (Rect r : outline) least = Math.min(least, r.outside(x, z));
        return least;
    }

    /** The keep's whole rise with its bank and the stair at its foot. */
    public Rect keepGround() {
        return new Rect(keepX - KEEP - 3, keepZ - KEEP, keepX + KEEP + 3, keepZ + KEEP + keepRise + 3);
    }
}

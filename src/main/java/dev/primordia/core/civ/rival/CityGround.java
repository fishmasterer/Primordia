package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CityShape.Rect;
import dev.primordia.core.civ.CitySize;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The ground one rival city stands on, saved with it (docs/big-cities.md): which plan it is laid on, and how that is
 * turned. It is chosen once, when the city is founded, and never again: a city that stands keeps its ground for good.
 * Ask this how far a city reaches, never {@link RivalCityLayout}, whose numbers are only the {@link #SQUARE} city's.
 *
 * <p>Offsets are from the bell stone, in the world's directions. What a city has built so far is saved beside it
 * ({@code RivalCityData.shown}).
 *
 * @param shape its plan, or empty for the square city of 81 that every city was before there were plans
 * @param turn  quarter turns clockwise from above, as a {@code CityBuilder.Frame} turns: 0 has the great gate south, 1 west
 * @param open  what became of the edge a plan leaves open, once the ground there was seen
 */
public record CityGround(Optional<CityShape> shape, int turn, Open open) {
    /** What a plan's quay or drop turned out to be. {@link #UNSEEN} until its ground has loaded, and then never asked again. */
    public enum Open { UNSEEN, KEPT, WALLED }

    /** The square city: 43 across as a village, 81 from a town on. */
    public static final CityGround SQUARE = new CityGround(Optional.empty(), 0, Open.UNSEEN);

    /** Half-widths of a planned city as a village and as a town, squares that every plan has room for; as a city it covers its whole plan. */
    public static final int VILLAGE = 40, TOWN = 70;

    /** By plan, turn and size: these are asked for every tick. */
    @SuppressWarnings("unchecked")
    private static final List<Rect>[][][] PLANNED = new List[CityShape.values().length][4][CitySize.values().length];
    private static final List<Rect> SQUARE_VILLAGE = square(CitySize.VILLAGE), SQUARE_CITY = square(CitySize.CITY), CASTLE = dev.primordia.core.civ.CastlePlan.covers();

    static {
        for (CityShape s : CityShape.values())
            for (int t = 0; t < 4; t++)
                for (CitySize size : CitySize.values()) PLANNED[s.ordinal()][t][size.ordinal()] = planned(s, t, size);
    }

    public CityGround {
        turn = Math.floorMod(turn, 4);
    }

    /** A city newly founded on a plan. */
    public static CityGround on(CityShape shape, int turn) {
        return new CityGround(Optional.of(shape), turn, Open.UNSEEN);
    }

    public CityGround seen(boolean open) {
        return new CityGround(shape, turn, open ? Open.KEPT : Open.WALLED);
    }

    public boolean planned() {
        return shape.isPresent();
    }

    private static List<Rect> square(CitySize size) {
        int half = RivalCityLayout.footprint(size);
        return List.of(new Rect(-half, -half, half, half));
    }

    private static List<Rect> planned(CityShape s, int turn, CitySize size) {
        int half = size == CitySize.VILLAGE ? VILLAGE : size == CitySize.TOWN ? TOWN : Integer.MAX_VALUE / 4;
        List<Rect> out = new ArrayList<>();
        for (Rect r : s.outline()) {
            Rect in = new Rect(Math.max(r.x0(), -half), Math.max(r.z0(), -half), Math.min(r.x1(), half), Math.min(r.z1(), half));
            if (in.x0() <= in.x1() && in.z0() <= in.z1()) out.add(turned(in, turn));
        }
        return List.copyOf(out);
    }

    /** A plan's offset, in the world's directions. */
    public static int[] turned(int x, int z, int turn) {
        return switch (Math.floorMod(turn, 4)) {
            case 0 -> new int[] {x, z};
            case 1 -> new int[] {-z, x};
            case 2 -> new int[] {-x, -z};
            default -> new int[] {z, -x};
        };
    }

    public static Rect turned(Rect r, int turn) {
        int[] a = turned(r.x0(), r.z0(), turn), b = turned(r.x1(), r.z1(), turn);
        return new Rect(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1]));
    }

    /** What the city covers at a size: all the ground in any of these. */
    public List<Rect> covers(CitySize size) {
        if (size == CitySize.CASTLE) return CASTLE; // every castle stands on the one plan
        if (shape.isEmpty()) return size == CitySize.VILLAGE ? SQUARE_VILLAGE : SQUARE_CITY;
        return PLANNED[shape.get().ordinal()][turn][size.ordinal()];
    }

    /** All the ground it can ever cover, which it claims when it is founded. */
    public List<Rect> most() {
        return covers(CitySize.CITY);
    }

    /** How far past the city's edge an offset is, along the nearer axis; negative inside it. */
    public double beyond(double dx, double dz, CitySize size) {
        double least = Double.MAX_VALUE;
        for (Rect r : covers(size)) least = Math.min(least, Math.max(Math.max(r.x0() - dx, dx - r.x1()), Math.max(r.z0() - dz, dz - r.z1())));
        return least;
    }

    /** How far a spot lies outside all of it as the crow flies, 0 inside. */
    public double away(double dx, double dz, CitySize size) {
        double least = Double.MAX_VALUE;
        for (Rect r : covers(size)) least = Math.min(least, Math.hypot(Math.max(0, Math.max(r.x0() - dx, dx - r.x1())), Math.max(0, Math.max(r.z0() - dz, dz - r.z1()))));
        return least;
    }

    /** The box round all it covers. */
    public Rect bounds(CitySize size) {
        int x0 = 0, z0 = 0, x1 = 0, z1 = 0;
        for (Rect r : covers(size)) {
            x0 = Math.min(x0, r.x0());
            z0 = Math.min(z0, r.z0());
            x1 = Math.max(x1, r.x1());
            z1 = Math.max(z1, r.z1());
        }
        return new Rect(x0, z0, x1, z1);
    }

    /** The farthest it reaches along an axis from its bell stone. */
    public int reach(CitySize size) {
        Rect b = bounds(size);
        return Math.max(Math.max(-b.x0(), b.x1()), Math.max(-b.z0(), b.z1()));
    }

    /**
     * How far from the bell stone someone who goes this way leaves the city for good. The square city's edge has always
     * been reckoned as a ring, its corners cut off.
     */
    public double wayOut(double dx, double dz, CitySize size) {
        double far = Math.hypot(dx, dz);
        if (shape.isEmpty() && size != CitySize.CASTLE || far < 1e-6) return reach(size);
        double out = 0;
        for (Rect r : covers(size)) {
            double[] x = crossing(dx / far, r.x0(), r.x1()), z = crossing(dz / far, r.z0(), r.z1());
            double in = Math.max(0, Math.max(x[0], z[0])), last = Math.min(x[1], z[1]);
            if (in <= last) out = Math.max(out, last);
        }
        return out;
    }

    /** From where to where along a ray one coordinate is between two values. */
    private static double[] crossing(double step, int from, int to) {
        if (Math.abs(step) < 1e-9) return from <= 0 && to >= 0 ? new double[] {0, Double.MAX_VALUE} : new double[] {1, 0};
        double a = from / step, b = to / step;
        return new double[] {Math.min(a, b), Math.max(a, b)};
    }

    /** A gate roads lead to: its offset, and the way out of it. */
    public record Gate(int dx, int dz, int outX, int outZ) {}

    /** The great gate first. A planned city has no wall gates before it is a city: its roads end at its edge below them. */
    public List<Gate> gates(CitySize size) {
        if (size == CitySize.CASTLE) return List.of(new Gate(0, dev.primordia.core.civ.CastlePlan.RING, 0, 1));
        List<Gate> out = new ArrayList<>();
        if (shape.isEmpty()) {
            int r = size == CitySize.VILLAGE ? CityBuilder.VILLAGE_HALF : CityGrid.WALL;
            for (int[] d : new int[][] {{0, 1}, {-1, 0}, {0, -1}, {1, 0}}) out.add(new Gate(d[0] * r, d[1] * r, d[0], d[1]));
            return out;
        }
        CityShape s = shape.get();
        if (!size.atLeast(CitySize.CITY)) {
            for (int[] d : new int[][] {{0, 1}, {-1, 0}, {0, -1}, {1, 0}}) {
                int[] t = turned(d[0], d[1], turn);
                int far = (int) wayOut(t[0], t[1], size);
                out.add(new Gate(t[0] * far, t[1] * far, t[0], t[1]));
            }
            return out;
        }
        out.add(gate(s.gateX, s.gateZ, 0, 1));
        for (CityShape.SideGate g : s.sideGates()) {
            int way = g.east() ? 1 : -1, x = g.x(); // the plan has it in the middle of the wall
            while (s.has(x + way, g.z())) x += way;
            out.add(gate(x, g.z(), way, 0));
        }
        return out;
    }

    private Gate gate(int x, int z, int outX, int outZ) {
        int[] at = turned(x, z, turn), way = turned(outX, outZ, turn);
        return new Gate(at[0], at[1], way[0], way[1]);
    }

    /** The gate nearest to where a road goes, by its offset from the bell stone. */
    public Gate gateTowards(double dx, double dz, CitySize size) {
        Gate best = null;
        double least = Double.MAX_VALUE;
        for (Gate g : gates(size)) {
            double d = Math.hypot(g.dx() - dx, g.dz() - dz);
            if (d < least) {
                least = d;
                best = g;
            }
        }
        return best;
    }
}

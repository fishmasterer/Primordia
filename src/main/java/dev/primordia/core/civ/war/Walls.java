package dev.primordia.core.civ.war;

import dev.primordia.core.civ.BigCityBuilder;
import dev.primordia.core.civ.CastlePlan;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.vehicle.SiegeHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The wall of one rival place as a siege sees it: its gates, how far outside it a spot is, where it can be climbed and broken,
 * and where the last stand is made. Three kinds: the square with a gate on each side, a castle, and a big city on its plan
 * (docs/big-cities.md), which like a castle is stormed at one gate. Offsets are from the bell stone, in the world's directions.
 *
 * <p>A gate's {@link SiegeRules.Gate#face} and its like reckon from the middle of a square wall. {@link #shift} says how far aside
 * that middle lies for this wall's gate, so that every gate is a gate of some square.
 */
public abstract sealed class Walls {
    public final CitySize size;
    /** How far out along its own axis a gate stands. */
    public final int ring;

    private Walls(CitySize size, int ring) {
        this.size = size;
        this.ring = ring;
    }

    private static final Walls CASTLE = new Castle();
    private static final Walls[] SQUARES = new Walls[CitySize.values().length], STAGES = new Walls[CitySize.values().length];
    private static final Walls[][] PLANS = new Walls[CityShape.values().length][8]; // by turn, and by whether its open edge is there

    static {
        for (CitySize s : CitySize.values()) {
            SQUARES[s.ordinal()] = new Square(s, RivalCityLayout.wallRing(s));
            STAGES[s.ordinal()] = new Square(s, s == CitySize.VILLAGE ? BigCityBuilder.FENCE : BigCityBuilder.PALISADE);
        }
    }

    public static Walls of(CityGround ground, CitySize size) {
        if (size == CitySize.CASTLE) return CASTLE;
        if (!ground.planned()) return SQUARES[size.ordinal()];
        if (!size.atLeast(CitySize.CITY)) return STAGES[size.ordinal()];
        Walls[] of = PLANS[ground.shape().orElseThrow().ordinal()];
        int i = ground.turn() * 2 + (ground.open() == CityGround.Open.WALLED ? 0 : 1);
        if (of[i] == null) of[i] = new Planned(ground);
        return of[i];
    }

    /** The wall of a place on no plan. */
    public static Walls of(CitySize size) {
        return of(CityGround.SQUARE, size);
    }

    /** Whether it is stormed on one side, at one gate with a second one behind it. A breach or a ladder goes round that second gate. */
    public boolean oneGate() {
        return false;
    }

    public List<SiegeRules.Gate> gates() {
        return oneGate() ? List.of(front()) : List.of(SiegeRules.Gate.values());
    }

    /** The side that is stormed where there is only one. */
    SiegeRules.Gate front() {
        return SiegeRules.Gate.SOUTH;
    }

    /** The gate there is for a side: its own, or the only one. */
    public SiegeRules.Gate door(SiegeRules.Gate side) {
        return oneGate() ? front() : side;
    }

    /** How far aside its gate stands from the bell stone's own axis. */
    public int[] shift() {
        return new int[] {0, 0};
    }

    /** How far outside the wall's inner face a spot is: less than 0 inside. */
    public abstract double out(double dx, double dz);

    /** The way out across the wall where it is nearest to a spot. */
    public abstract SiegeRules.Gate toward(double dx, double dz);

    /** How far out along a gate's axis a spot is, and how far to the side of that gate. */
    public double along(SiegeRules.Gate g, double dx, double dz) {
        return dx * g.dx + dz * g.dz;
    }

    public double aside(SiegeRules.Gate g, double dx, double dz) {
        int[] s = shift();
        return g.dx == 0 ? dx - s[0] : dz - s[1];
    }

    /** Where the second gates stand: a Builder's old wall round the square, or behind the only gate. */
    public int innerRing() {
        return CityBuilder.INNER_RING;
    }

    private int[] shifted(int[] o) {
        int[] s = shift(), out = o.clone();
        out[0] += s[0];
        out[1] += s[1];
        return out;
    }

    /** The middle of a gateway, {@code out} blocks outside it. */
    public int[] face(SiegeRules.Gate g, int out) {
        return shifted(door(g).face(ring, out));
    }

    public int[] innerFace(SiegeRules.Gate g, int out) {
        return shifted(door(g).face(innerRing(), out));
    }

    /** A gate's winch and its lever, at its first gate or its second one: {@code r} is {@link #ring} or {@link #innerRing()}. */
    public int[] winch(SiegeRules.Gate g, int r) {
        return shifted(door(g).winch(r));
    }

    public int[] lever(SiegeRules.Gate g, int r) {
        return shifted(door(g).lever(r));
    }

    /** A place on the wall to stand and shoot from: a tower's top or a gatehouse's roof. */
    public record Post(int dx, int dz, boolean gatehouse) {}

    /** Where watchers stand, those that matter most first where one side is stormed. */
    public abstract List<Post> posts();

    /** The towers whose engines cover the gates. */
    abstract List<Post> corners();

    /** How high above the city's ground a post is. */
    public int perch(CityKit kit, boolean gatehouse) {
        return CityBuilder.perch(kit, size, gatehouse);
    }

    /** The middle of a breach beside a gate, on one side of it (-1) or the other (1). */
    public int[] breach(SiegeRules.Gate gate, int side) {
        return AssaultRules.breach(gate, ring, side);
    }

    public Optional<AssaultRules.NoLadder> ladderAt(int dx, int dz, boolean stone) {
        return AssaultRules.ladderAt(dx, dz, ring, stone);
    }

    /** The side of the wall a siege tower here is docked against. */
    public abstract Optional<SiegeRules.Gate> towerDocks(double dx, double dz);

    /** Where the last stand is made: offsets, and how high its floor is above the city's ground. */
    public int[] stand() {
        return new int[] {0, 0, 0};
    }

    /** Whether the last stand is made in a keep of its own, away from the square. */
    public boolean keep() {
        return false;
    }

    /** Whether somebody comes in or goes out here where there is no wall but a quay or a drop: a siege has that barred. */
    public boolean barred(double dx, double dz) {
        return false;
    }

    /** From the only gate to where the last stand is made. */
    public int way() {
        int[] f = face(front(), 0), s = stand();
        return (int) Math.round(Math.hypot(f[0] - s[0], f[1] - s[1]));
    }

    // ---- the square ------------------------------------------------------------------------------------------------

    private static final class Square extends Walls {
        Square(CitySize size, int ring) {
            super(size, ring);
        }

        @Override
        public double out(double dx, double dz) {
            return Math.max(Math.abs(dx), Math.abs(dz)) - ring;
        }

        @Override
        public SiegeRules.Gate toward(double dx, double dz) {
            return SiegeRules.gateToward((int) Math.round(dx), (int) Math.round(dz));
        }

        @Override
        public List<Post> posts() {
            return SiegeHooks.wallPosts(size, ring).stream().map(p -> new Post(p[0], p[1], SiegeHooks.gatePost(p))).toList();
        }

        @Override
        List<Post> corners() {
            return posts().stream().filter(p -> Math.abs(p.dx) == ring && Math.abs(p.dz) == ring).toList();
        }

        @Override
        public Optional<SiegeRules.Gate> towerDocks(double dx, double dz) {
            double out = out(dx, dz);
            return RivalCityLayout.Wall.of(size) == RivalCityLayout.Wall.NONE || out < 0 || out > SiegeHooks.TOWER_REACH ? Optional.empty() : Optional.of(toward(dx, dz));
        }
    }

    // ---- one gate --------------------------------------------------------------------------------------------------

    private static final class Castle extends Walls {
        Castle() {
            super(CitySize.CASTLE, CastlePlan.RING);
        }

        @Override
        public boolean oneGate() {
            return true;
        }

        @Override
        public double out(double dx, double dz) {
            return CastlePlan.out(dx, dz);
        }

        @Override
        public SiegeRules.Gate toward(double dx, double dz) {
            return CastlePlan.facing(dx, dz);
        }

        @Override
        public int innerRing() {
            return CastlePlan.RING - CastlePlan.INNER_GATE;
        }

        @Override
        public List<Post> posts() {
            return SiegeHooks.wallPosts(size).stream().map(p -> new Post(p[0], p[1], SiegeHooks.gatePost(p)))
                    .sorted(java.util.Comparator.comparingInt(p -> (ring - p.dz) * 2 + Math.abs(p.dx))).toList();
        }

        @Override
        List<Post> corners() {
            return posts().stream().filter(p -> p.dz == ring && p.dx != 0).toList();
        }

        @Override
        public int[] breach(SiegeRules.Gate gate, int side) {
            return AssaultRules.breach(size, gate, ring, side);
        }

        @Override
        public Optional<AssaultRules.NoLadder> ladderAt(int dx, int dz, boolean stone) {
            return AssaultRules.ladderAt(size, dx, dz, ring, stone);
        }

        @Override
        public Optional<SiegeRules.Gate> towerDocks(double dx, double dz) {
            return SiegeHooks.towerDocks(size, dx, dz);
        }
    }

    /** A big city: its whole plan inside a stone wall, its great gate anywhere along one side, its side gates and its quay shut. */
    private static final class Planned extends Walls {
        /** The wall's inner face is this many blocks in from the plan's edge. */
        private static final int IN = 2;
        /** Behind the attacked wall no post is further back than this, and none nearer to open water than a bow reaches. */
        private static final int BACK = 30, BOW = 32;

        private final CityShape shape;
        private final int turn;
        private final SiegeRules.Gate front;
        private final int[] shift, stand;
        private final List<Post> posts, corners;
        /** The attacked stretch of wall, either way from its gate. */
        private final int from, to;
        private final boolean open;
        /** How far in from the edge each spot of the plan is, 1 at the edge, 0 outside it. */
        private final int[][] depth;

        Planned(CityGround ground) {
            super(CitySize.CITY, ground.shape().orElseThrow().gateZ - IN);
            shape = ground.shape().orElseThrow();
            turn = ground.turn();
            open = ground.open() != CityGround.Open.WALLED;
            int[] way = CityGround.turned(0, 1, turn);
            front = java.util.Arrays.stream(SiegeRules.Gate.values()).filter(g -> g.dx == way[0] && g.dz == way[1]).findFirst().orElseThrow();
            shift = CityGround.turned(shape.gateX, 0, turn);
            int[] at = GreatHall.place(ground, CitySize.CITY, RivalCityLayout.BIG_PLAN_VERSION).orElseThrow().of(GreatHall.STAND);
            stand = new int[] {at[0], at[2], shape.keepRise};
            depth = BigCityBuilder.depths(shape);
            int a = 0, b = 0;
            while (shape.has(shape.gateX - a - 1, shape.gateZ)) a++;
            while (shape.has(shape.gateX + b + 1, shape.gateZ)) b++;
            from = a;
            to = b;
            List<Post> all = new ArrayList<>(List.of(turned(shape.gateX, ring, true))), towers = new ArrayList<>();
            BigCityBuilder.towers(shape, open).stream().filter(t -> t[1] >= ring - BACK && !water(t[0], t[1]))
                    .sorted(java.util.Comparator.comparingInt(t -> (ring - t[1]) * 2 + Math.abs(t[0] - shape.gateX)))
                    .forEach(t -> {
                        all.add(turned(t[0], t[1], false));
                        if (t[1] >= ring - IN) towers.add(turned(t[0], t[1], false));
                    });
            posts = List.copyOf(all);
            corners = List.copyOf(towers);
        }

        private boolean water(int x, int z) {
            if (!open || shape.open() != CityShape.Edge.QUAY) return false;
            for (int d = 1; d <= BOW; d++) for (int[] o : new int[][] {{d, 0}, {-d, 0}, {0, d}, {0, -d}})
                if (!shape.has(x + o[0], z + o[1]) && shape.edgeTowards(x + o[0], z + o[1]) == CityShape.Edge.QUAY) return true;
            return false;
        }

        private Post turned(int x, int z, boolean gatehouse) {
            int[] at = CityGround.turned(x, z, turn);
            return new Post(at[0], at[1], gatehouse);
        }

        /** The plan's own offset of one in the world, on whole blocks. */
        private int[] plan(double dx, double dz) {
            return CityGround.turned((int) Math.round(dx), (int) Math.round(dz), -turn);
        }

        @Override
        public boolean oneGate() {
            return true;
        }

        @Override
        SiegeRules.Gate front() {
            return front;
        }

        @Override
        public int[] shift() {
            return shift.clone();
        }

        @Override
        public double out(double dx, double dz) {
            int[] p = plan(dx, dz);
            CityShape.Rect b = shape.bounds();
            int d = b.has(p[0], p[1]) ? depth[p[0] - b.x0()][p[1] - b.z0()] : 0;
            return d > 0 ? IN + 1 - d : IN + shape.outside(p[0], p[1]);
        }

        @Override
        public SiegeRules.Gate toward(double dx, double dz) {
            // Which way out is shortest from a little way in, as a castle's is told.
            SiegeRules.Gate best = SiegeRules.gateToward((int) Math.round(dx), (int) Math.round(dz));
            double least = out(dx - 6 * best.dx, dz - 6 * best.dz);
            for (SiegeRules.Gate g : SiegeRules.Gate.values()) {
                double in = out(dx - 6 * g.dx, dz - 6 * g.dz);
                if (in < least) {
                    least = in;
                    best = g;
                }
            }
            return best;
        }

        @Override
        public int innerRing() {
            return ring - BigCityBuilder.SECOND_GATE;
        }

        @Override
        public List<Post> posts() {
            return posts;
        }

        @Override
        List<Post> corners() {
            return corners;
        }

        @Override
        public int perch(CityKit kit, boolean gatehouse) {
            return BigCityBuilder.WALL_HEIGHT + 7;
        }

        @Override
        public int[] breach(SiegeRules.Gate gate, int side) {
            int[] o = face(gate, 0);
            int by = side * (BigCityBuilder.WEAK_FROM + BigCityBuilder.WEAK_TO) / 2;
            return new int[] {o[0] + (front.dx == 0 ? by : 0), o[1] + (front.dz == 0 ? by : 0)};
        }

        /** Whether a spot is before the stretch of wall that is stormed. */
        private boolean before(int[] p, double out) {
            return p[1] >= ring && out >= 0 && p[0] >= shape.gateX - from && p[0] <= shape.gateX + to;
        }

        @Override
        public Optional<AssaultRules.NoLadder> ladderAt(int dx, int dz, boolean stone) {
            int[] p = plan(dx, dz);
            double out = out(dx, dz);
            if (out < 1 || out > AssaultRules.LADDER_OUT) return Optional.of(AssaultRules.NoLadder.NOT_THE_WALL);
            if (!before(p, out)) return Optional.of(AssaultRules.NoLadder.OTHER_SIDE);
            if (Math.abs(p[0] - shape.gateX) <= AssaultRules.GATEHOUSE) return Optional.of(AssaultRules.NoLadder.GATE);
            for (int[] t : BigCityBuilder.towers(shape, open))
                if (t[1] >= ring - IN && Math.abs(p[0] - t[0]) <= AssaultRules.TOWER) return Optional.of(AssaultRules.NoLadder.TOWER);
            return Optional.empty();
        }

        @Override
        public Optional<SiegeRules.Gate> towerDocks(double dx, double dz) {
            int[] p = plan(dx, dz);
            double out = p[1] - ring;
            return before(p, out) && out <= SiegeHooks.TOWER_REACH + IN - 1 ? Optional.of(front) : Optional.empty();
        }

        @Override
        public int[] stand() {
            return stand.clone();
        }

        @Override
        public boolean keep() {
            return true;
        }

        @Override
        public boolean barred(double dx, double dz) {
            if (!open || shape.open() == CityShape.Edge.WALL) return false;
            int[] p = plan(dx, dz);
            for (int d = 0; d <= 2 * IN + 2; d++) for (int[] o : new int[][] {{d, 0}, {-d, 0}, {0, d}, {0, -d}})
                if (!shape.has(p[0] + o[0], p[1] + o[1]) && shape.edgeTowards(p[0] + o[0], p[1] + o[1]) != CityShape.Edge.WALL) return true;
            return false;
        }
    }
}

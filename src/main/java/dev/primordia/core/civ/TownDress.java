package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What makes your own town look like a city, besides its streets and wall: the Hall on the ground kept north of the
 * square, a storey for each size; the paved square with its stall and corner lamps; and kerbs, lamps and trees along
 * the avenues. The same pieces a rival city stands in ({@link CityBuilder}), in the town's own palette. Its citizens put
 * them up a little at a time ({@code TownDressLayer}), free, and never over a player's blocks.
 *
 * <p>Offsets are from the Hall block. The Hall's heights are from the ground the Hall block stands on (y 0); an
 * {@link Ornament}'s are from the ground under it, so it follows the hills as the streets do.
 */
public final class TownDress {
    private TownDress() {}

    /** Blocks of the Hall and of paving put down in a pass (every 5 seconds). */
    public static final int HALL_PER_PASS = 24, PAVING_PER_PASS = 6;
    /** The most the ground may stand over or under the Hall's floor: a rise is cut, a dip gets a stone base. */
    public static final int MAX_RISE = 10, MAX_DIP = 12;
    /** The most a lamp, tree or stall may stand over or under the Hall's floor. */
    public static final int ORNAMENT_REACH = 8;

    /** The town levels at which the Hall gets its end towers, and its clock tower. */
    public static final int TOWERS_LEVEL = 4, CLOCK_LEVEL = 5;
    /** The Halls there are, smallest first: one to four storeys, then the end towers, then the clock tower. */
    public static final int STAGES = 6;
    private static final int TALLEST = 4;

    /** The Hall a town of this size and level has: a storey for each size or level, whichever gives more, and its towers from the higher levels. */
    public static int stage(CitySize size, int level) {
        if (level >= CLOCK_LEVEL) return STAGES;
        return level >= TOWERS_LEVEL ? TALLEST + 1 : Math.min(TALLEST, Math.max(CitySize.TOWNS.indexOf(size) + 1, level));
    }

    /** Whether a column is the Hall's ground. */
    public static boolean onHall(int x, int z) {
        return x >= CityGrid.HALL_X0 && x <= CityGrid.HALL_X1 && z >= CityGrid.HALL_Z0 && z <= CityGrid.HALL_Z1;
    }

    /** Whether a column is in the passage through the Hall, where the north avenue runs. */
    public static boolean inPassage(int x, int z) {
        return onHall(x, z) && Math.abs(x) <= CityGrid.AVENUE;
    }

    /** The Hall of a stage. The avenue runs through it on a street of {@code tier}, the town's own, so the two never undo each other. */
    public static CityBuilder.Plan hall(CityKit k, int stage, int tier) {
        CityBuilder.Plan p = new CityBuilder.Plan(CityGrid.INNER_STREET);
        CityBuilder.hall(p, k, Math.min(TALLEST, stage), 0);
        if (stage > TALLEST) towers(p, k, stage >= STAGES);
        String street = TownStreets.block(tier).substring("minecraft:".length());
        for (int x = -CityGrid.AVENUE; x <= CityGrid.AVENUE; x++)
            for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++) p.set(x, 0, z, street);
        LandShapes.cover(p, k);
        return p;
    }

    /** The Hall's two end towers standing out of its roof, and with a {@code clock} a taller one between them. */
    private static void towers(CityBuilder.Plan p, CityKit k, boolean clock) {
        int top = TALLEST * CityBuilder.STOREY, cz = (CityGrid.HALL_Z0 + CityGrid.HALL_Z1) / 2;
        for (int side : new int[] {-1, 1}) tower(p, k, side * 8, cz, 2, top, top + (clock ? 12 : 7), 2);
        if (!clock) return;
        int up = top + 18, face = up - 4;
        tower(p, k, 0, cz, 3, top, up, 3);
        for (int side : new int[] {-1, 1})
            for (int x = -1; x <= 1; x++)
                for (int y = face - 1; y <= face + 1; y++) p.set(x, y, cz + side * 3, x == 0 && y == face ? "sea_lantern" : "smooth_quartz");
        for (int x : new int[] {-5, -3, 3, 5}) p.set(x, top - 2, CityGrid.HALL_Z1 + 1, k.hi() + "_wall_banner[facing=south]");
    }

    /** A square tower of half-width {@code r} with posts at its corners, a band at each storey, windows between, and a spire. */
    private static void tower(CityBuilder.Plan p, CityKit k, int cx, int cz, int r, int from, int top, int steep) {
        for (int y = from; y <= top; y++)
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++) {
                    if (Math.abs(x) != r && Math.abs(z) != r) continue;
                    boolean corner = Math.abs(x) == r && Math.abs(z) == r, window = (x == 0 || z == 0) && y % CityBuilder.STOREY >= 2 && y % CityBuilder.STOREY <= 3;
                    String stone = k.stone().at(cx + x, y, cz + z), band = k.timber() ? k.post() + "[axis=" + (corner ? "y" : Math.abs(z) == r ? "x" : "z") + "]" : stone;
                    p.set(cx + x, y, cz + z, window ? "glass_pane" : corner || y % CityBuilder.STOREY == 0 ? band : stone);
                }
        GrandForms.spire(p, k, cx, cz, r + 1, top + 1, steep);
    }

    /** The Hall's blocks in the order they go up: from the ground, the middle first. */
    public static List<TownWall.Spot> hallSpots(CityBuilder.Plan plan) {
        List<TownWall.Spot> out = new ArrayList<>();
        plan.forEach((x, y, z, b) -> out.add(new TownWall.Spot(x, y, z, b)));
        out.sort(Comparator.comparingInt(TownWall.Spot::y).thenComparingInt(s -> Math.abs(s.x())).thenComparingInt(TownWall.Spot::x)
                .thenComparingInt(TownWall.Spot::z));
        return List.copyOf(out);
    }

    private static final List<int[]> SQUARE = square();

    private static List<int[]> square() {
        List<int[]> out = new ArrayList<>();
        for (int x = -CityGrid.SQUARE; x <= CityGrid.SQUARE; x++)
            for (int z = -CityGrid.SQUARE; z <= CityGrid.SQUARE; z++) if ((x != 0 || z != 0) && !onHall(x, z)) out.add(new int[] {x, z});
        out.sort(Comparator.comparingInt(c -> Math.max(Math.abs(c[0]), Math.abs(c[1]))));
        return List.copyOf(out);
    }

    /** The square's columns, nearest the Hall block first, without its own and the Hall's ground. */
    public static List<int[]> squareCells() {
        return SQUARE;
    }

    /** The avenue columns a city, or a town of level 3, lays a kerb on: both edges, but not where another street crosses. */
    public static List<int[]> kerbCells(CitySize size, int level) {
        List<int[]> out = new ArrayList<>();
        if (!size.atLeast(CitySize.CITY) && level < KERB_LEVEL) return out;
        for (int[] c : TownStreets.cells(size.rings)) {
            int far = Math.max(Math.abs(c[0]), Math.abs(c[1])), near = Math.min(Math.abs(c[0]), Math.abs(c[1]));
            boolean crossing = far >= CityGrid.INNER_STREET && CityPlan.band(far).isEmpty();
            if (near == CityGrid.AVENUE && !crossing && !onHall(c[0], c[1])) out.add(c);
        }
        return out;
    }

    /** One thing standing on the square or a verge: where it stands, and its blocks above the ground there (y 1 up). */
    public record Ornament(int x, int z, List<TownWall.Spot> spots) {
        /** Whether a block only fills in round it: a tree's leaves go where there is room. */
        public static boolean leaf(TownWall.Spot s) {
            return s.block().contains("_leaves");
        }
    }

    /** The town levels at which the square gets two more stalls, the avenues their kerbs, the square its fountains and the avenues banners. */
    public static final int STALLS_LEVEL = 2, KERB_LEVEL = 3, FOUNTAINS_LEVEL = 4;
    /** Where banners stand along the avenues, and where the outer ones get another tree: clear of every lamp and door. */
    private static final int[] BANNERS = {21, 29, 43, 60, 77}, OUTER_VERGES = {46, 63, 80};

    /** What a town of a size and level has beside its lamps and trees: stalls, fountains, braziers before the Hall, banners. */
    private static void grander(Map<Long, Ornament> out, CityKit k, CitySize size, int level, List<int[]> doors) {
        int half = CityPlan.edge(size.rings) + 3;
        if (level >= STALLS_LEVEL) for (int x : new int[] {-9, -5}) {
            CityBuilder.Plan p = new CityBuilder.Plan(half);
            CityWards.Box.of(p, k, 0, 0, 1, 0).stall(x, 1, 8, x == -9 ? "white" : "red", x == -9 ? "barrel[facing=up]" : "melon");
            add(out, x + 1, 8, p);
        }
        if (level >= FOUNTAINS_LEVEL) {
            for (int x : new int[] {-6, 6}) {
                CityBuilder.Plan p = new CityBuilder.Plan(half);
                fountain(p, k, x, -5);
                add(out, x, -5, p);
            }
            for (int[] at : CityBuilder.onAvenues(BANNERS)) {
                if (Math.max(Math.abs(at[0]), Math.abs(at[1])) >= CityPlan.edge(size.rings) || atDoor(doors, at)) continue;
                CityBuilder.Plan p = new CityBuilder.Plan(half);
                for (int y = 1; y <= 3; y++) p.set(at[0], y, at[1], k.fence());
                p.set(at[0], 4, at[1], k.banner());
                add(out, at[0], at[1], p);
            }
            for (int[] at : CityBuilder.onAvenues(OUTER_VERGES)) {
                if (Math.max(Math.abs(at[0]), Math.abs(at[1])) >= CityPlan.edge(size.rings)) continue;
                CityBuilder.Plan p = new CityBuilder.Plan(half);
                CityBuilder.verge(p, k, at[0], at[1], 0);
                add(out, at[0], at[1], p);
            }
        }
        if (level >= CLOCK_LEVEL) for (int x : new int[] {-9, -6, 6, 9}) {
            CityBuilder.Plan p = new CityBuilder.Plan(half);
            p.set(x, 1, CityGrid.HALL_Z1 + 2, k.stone().at(x, 1, CityGrid.HALL_Z1 + 2));
            p.set(x, 2, CityGrid.HALL_Z1 + 2, "lantern");
            add(out, x, CityGrid.HALL_Z1 + 2, p);
        }
    }

    private static boolean atDoor(List<int[]> doors, int[] at) {
        return doors.stream().anyMatch(d -> Math.abs(d[0] - at[0]) <= 1 && Math.abs(d[1] - at[1]) <= 1);
    }

    /** A round of stone a block high with water in it, and a lit pillar in the middle. Frozen where the land is. */
    private static void fountain(CityBuilder.Plan p, CityKit k, int cx, int cz) {
        String water = k.land() != null && k.land().growth() == Land.Growth.FIRS ? "packed_ice" : "water";
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) p.set(cx + x, 1, cz + z, Math.max(Math.abs(x), Math.abs(z)) == 2 ? k.stone().at(cx + x, 1, cz + z) : water);
        for (int y = 1; y <= 2; y++) p.set(cx, y, cz, k.stone().at(cx, y, cz));
        p.set(cx, 3, cz, "sea_lantern");
    }

    /** Every ornament of a size and level, nearest the Hall block first: the stalls, the lamps, and what a look puts between them. */
    public static List<Ornament> ornaments(CityKit k, CitySize size, int level) {
        Map<Long, Ornament> out = new LinkedHashMap<>();
        CityBuilder.Plan stall = new CityBuilder.Plan(CityGrid.HALF);
        CityBuilder.stall(stall, k);
        add(out, CityBuilder.STALL_X + 1, 9, stall);
        List<int[]> doors = CityBuilder.doors(CityKit.Look.HEARTH, CitySize.CITY); // whatever is built on a plot, its doorstep stays clear
        List<int[]> lamps = new ArrayList<>(CityGrid.lamps());
        if (size != CitySize.VILLAGE) lamps.addAll(CityBuilder.innerLamps());
        lamps.addAll(outerLamps(size.rings));
        for (int[] l : lamps) {
            if (size == CitySize.VILLAGE && Math.max(Math.abs(l[0]), Math.abs(l[1])) > CityBuilder.VILLAGE_HALF - 2) continue;
            CityBuilder.Plan p = new CityBuilder.Plan(CityPlan.edge(size.rings) + 3);
            CityBuilder.lamp(p, k, l[0], l[1], doors);
            add(out, l[0], l[1], p);
        }
        List<int[]> verges = new ArrayList<>(size == CitySize.VILLAGE ? List.of() : CityBuilder.verges());
        for (int[] v : verges) {
            CityBuilder.Plan p = new CityBuilder.Plan(CityPlan.edge(size.rings) + 3);
            CityBuilder.verge(p, k, v[0], v[1], 0);
            add(out, v[0], v[1], p);
        }
        if (size != CitySize.VILLAGE) for (LandShapes.Cloth c : LandShapes.cloths(k, CityPlan.edge(size.rings) + 3)) add(out, c.x(), c.z(), c.plan());
        grander(out, k, size, level, doors);
        List<Ornament> list = new ArrayList<>(out.values());
        list.sort(Comparator.comparingInt(o -> Math.max(Math.abs(o.x()), Math.abs(o.z()))));
        return List.copyOf(list);
    }

    /** Where the outer wards have their lamps along each avenue: at both ends, clear of every door between them. */
    private static final int[] OUTER_AVENUE_LAMPS = {39, 50, 56, 67, 73, 84};
    /** Where the streets out there have theirs, from the avenue on. */
    private static final int[] OUTER_STREET_LAMPS = {10, 22, 39, 56, 73};

    /**
     * The lamps of a Great City or a Capital beyond a city's: along the avenues between the outer wards, and in the middle of its outer
     * streets and the ends of the inner one, each beside a gap between two plots so none stands before a door.
     */
    static List<int[]> outerLamps(int rings) {
        List<int[]> out = new ArrayList<>();
        if (rings <= CitySize.CITY.rings) return out;
        int edge = CityPlan.edge(rings), inner = CityGrid.INNER_STREET + 1;
        out.addAll(CityBuilder.onAvenues(OUTER_AVENUE_LAMPS));
        for (int street = inner; street < edge; street += CityPlan.GREAT_OUT)
            for (int far : OUTER_STREET_LAMPS) {
                if (street == inner && far < CityGrid.WALL) continue; // a city has its own there
                for (int s : new int[] {-1, 1})
                    for (int d : new int[] {-far, far}) {
                        out.add(new int[] {d, s * street});
                        out.add(new int[] {s * street, d});
                    }
            }
        out.removeIf(l -> Math.max(Math.abs(l[0]), Math.abs(l[1])) >= edge || CityPlan.partAt(l[0], l[1], rings) == CityPlan.Part.PLACE);
        return out;
    }

    private static void add(Map<Long, Ornament> out, int x, int z, CityBuilder.Plan p) {
        List<TownWall.Spot> spots = new ArrayList<>();
        p.forEach((sx, sy, sz, b) -> { if (!TownWall.isAir(b)) spots.add(new TownWall.Spot(sx, sy, sz, b)); });
        if (spots.isEmpty()) return;
        spots.sort(Comparator.comparingInt(TownWall.Spot::y));
        out.putIfAbsent(TownWall.key(x, z), new Ornament(x, z, List.copyOf(spots)));
    }

    // ---- choosing a palette --------------------------------------------------------------------------------------

    /** A look, a colour, and whether the town builds in its land's style ({@link Land}), as the Hall's screen sends them. */
    public record Choice(CityKit.Look look, String colour, boolean land) {
        public static final Choice USUAL = new Choice(CityKit.Look.HEARTH, CityKit.Look.HEARTH.defaultColour);

        public Choice(CityKit.Look look, String colour) {
            this(look, colour, false);
        }

        public Choice withLook(CityKit.Look l, String c) {
            return new Choice(l, c, land);
        }

        public Choice withLand(boolean on) {
            return new Choice(look, colour, on);
        }

        public String write() {
            return look.name().toLowerCase(java.util.Locale.ROOT) + ":" + colour + (land ? ":land" : "");
        }

        /** Reads what {@link #write} wrote; empty for a look or colour there is none of. */
        public static Optional<Choice> read(String text) {
            String[] p = text == null ? new String[0] : text.split(":", -1);
            boolean land = p.length == 3 && p[2].equals("land");
            if (p.length != 2 && !land || !TownForms.COLOURS.contains(p[1])) return Optional.empty();
            return TownForms.lookNamed(p[0]).map(l -> new Choice(l, p[1], land));
        }

        /** What changing to {@code to} costs the town in money: nothing for no change or for the land's style alone, little for a colour. */
        public int cost(Choice to) {
            if (look == to.look && colour.equals(to.colour)) return 0;
            return CivTuning.money(look == to.look ? LookTuning.now().changeColour() : LookTuning.now().changeLook());
        }
    }
}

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

    /** Storeys of a town's Hall: one for each size. */
    public static int storeys(CitySize size) {
        return size.ordinal() + 1;
    }

    /** Whether a column is the Hall's ground. */
    public static boolean onHall(int x, int z) {
        return x >= CityGrid.HALL_X0 && x <= CityGrid.HALL_X1 && z >= CityGrid.HALL_Z0 && z <= CityGrid.HALL_Z1;
    }

    /** Whether a column is in the passage through the Hall, where the north avenue runs. */
    public static boolean inPassage(int x, int z) {
        return onHall(x, z) && Math.abs(x) <= CityGrid.AVENUE;
    }

    /** The Hall of a size. The avenue runs through it on the street its size has, so the two never undo each other. */
    public static CityBuilder.Plan hall(CityKit k, CitySize size) {
        CityBuilder.Plan p = new CityBuilder.Plan(CityGrid.INNER_STREET);
        CityBuilder.hall(p, k, storeys(size), 0);
        String street = TownStreets.block(TownStreets.tier(size)).substring("minecraft:".length());
        for (int x = -CityGrid.AVENUE; x <= CityGrid.AVENUE; x++)
            for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++) p.set(x, 0, z, street);
        LandShapes.cover(p, k);
        return p;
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

    /** The avenue columns a city or a Great City lays a kerb on: both edges, but not where another street crosses. */
    public static List<int[]> kerbCells(CitySize size) {
        List<int[]> out = new ArrayList<>();
        if (!size.atLeast(CitySize.CITY)) return out;
        for (int[] c : TownStreets.cells(size.rings)) {
            int far = Math.max(Math.abs(c[0]), Math.abs(c[1])), near = Math.min(Math.abs(c[0]), Math.abs(c[1]));
            boolean crossing = far >= CityGrid.INNER_STREET && far < CityGrid.WARDS_OUT || far >= CityGrid.WALL_STREET && far < CityGrid.WALL
                    || far >= CityGrid.WALL_STREET + CityPlan.GREAT_OUT;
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

    /** Every ornament of a size, nearest the Hall block first: the stall, the lamps, and what a look puts between them. */
    public static List<Ornament> ornaments(CityKit k, CitySize size) {
        Map<Long, Ornament> out = new LinkedHashMap<>();
        CityBuilder.Plan stall = new CityBuilder.Plan(CityGrid.HALF);
        CityBuilder.stall(stall, k);
        add(out, CityBuilder.STALL_X + 1, 9, stall);
        List<int[]> doors = CityBuilder.doors(CityKit.Look.HEARTH, CitySize.CITY); // whatever is built on a plot, its doorstep stays clear
        List<int[]> lamps = new ArrayList<>(CityGrid.lamps());
        if (size != CitySize.VILLAGE) lamps.addAll(CityBuilder.innerLamps());
        if (size == CitySize.GREAT_CITY) lamps.addAll(outerLamps());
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
        List<Ornament> list = new ArrayList<>(out.values());
        list.sort(Comparator.comparingInt(o -> Math.max(Math.abs(o.x()), Math.abs(o.z()))));
        return List.copyOf(list);
    }

    /** Where a Great City's outer wards have their lamps along each avenue: at both ends, clear of every door between them. */
    private static final int[] OUTER_AVENUE_LAMPS = {39, 50};

    /**
     * A Great City's lamps beyond a city's: along the avenues between the outer wards, and in the middle of its two outer
     * streets and the ends of the inner one, each beside a gap between two plots so none stands before a door.
     */
    static List<int[]> outerLamps() {
        List<int[]> out = new ArrayList<>(CityBuilder.onAvenues(OUTER_AVENUE_LAMPS));
        int inner = CityGrid.INNER_STREET + 1, middle = CityGrid.WALL_STREET + 1, outer = middle + CityPlan.GREAT_OUT;
        for (int[] street : new int[][] {{inner, 39}, {middle, 10, 22, 39}, {outer, 10, 22, 39}})
            for (int i = 1; i < street.length; i++)
                for (int s : new int[] {-1, 1})
                    for (int d : new int[] {-street[i], street[i]}) {
                        out.add(new int[] {d, s * street[0]});
                        out.add(new int[] {s * street[0], d});
                    }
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

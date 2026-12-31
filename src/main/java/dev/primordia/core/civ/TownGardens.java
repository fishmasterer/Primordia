package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Crop fields in your town's empty wards (city-design spec step 5, part 4): until you build in a ward, its citizens
 * plant it, so a grown town looks lived in out to its wall. Open fields, not the rivals' fenced gardens: two water
 * channels and rows of wheat, carrots, potatoes and beetroot inside a grass rim, nothing a building can't clear
 * ({@code primordia:hut_clearable} takes crops and farmland). A ward with any building on it is left as it is.
 *
 * <p>From town level {@link #LOOKS_LEVEL} half the wards are gardens, orchards and market yards instead ({@link #look}), laid
 * only from blocks any building clears by itself: plants, trees, paths and the camp's own things. The other half stay fields
 * until the citizens build homes there ({@link WardPlan#choose}).
 *
 * <p>Offsets are from the Hall.
 */
public final class TownGardens {
    private TownGardens() {}

    /** Cells planted per pass (every 5 seconds). */
    public static final int CELLS_PER_PASS = 32;
    /** The local rows (north to south, 0 to 13) of a field's two water channels: every crop is within 4 of one. */
    public static final int[] CHANNELS = {4, 9};

    static final String[] CROPS = {"wheat", "carrots", "potatoes", "beetroots"};

    /** One cell of a field: its offset, and either a crop or water. */
    public record Cell(int x, int z, String crop) {
        public boolean water() {
            return crop == null;
        }
    }

    /** Every ward of a grid (four plots each, the anchor first). */
    public static List<List<CityPlan.Plot>> wards(int rings) {
        Map<CityPlan.Plot, List<CityPlan.Plot>> out = new LinkedHashMap<>();
        for (CityPlan.Plot p : CityPlan.plots(rings))
            p.ward().ifPresent(w -> {
                if (w.stream().allMatch(CityPlan.Plot::real)) out.putIfAbsent(w.get(0), w);
            });
        return new ArrayList<>(out.values());
    }

    /** Whether a ward has no building on any of its plots. */
    public static boolean empty(List<CityPlan.Plot> ward, Collection<CityPlan.Plot> taken) {
        for (CityPlan.Plot p : ward) if (taken.contains(p)) return false;
        return true;
    }

    /** Whether any of a ward's plots has ground in this box, both ends counted, as offsets from the Hall. */
    public static boolean touches(List<CityPlan.Plot> ward, int minX, int minZ, int maxX, int maxZ) {
        for (CityPlan.Plot p : ward)
            if (p.minX() <= maxX && p.minX() + CityPlan.PLOT > minX && p.minZ() <= maxZ && p.minZ() + CityPlan.PLOT > minZ) return true;
        return false;
    }

    /** A ward's field: a grass rim left alone, two channels across, and a crop to each quarter of the field. */
    public static List<Cell> field(List<CityPlan.Plot> ward) {
        int[] m = ward.get(0).wardMin();
        int n = CityGrid.WARD;
        int seed = Math.floorMod(m[0] * 31 + m[1], CROPS.length);
        List<Cell> out = new ArrayList<>();
        for (int lz = 1; lz < n - 1; lz++)
            for (int lx = 1; lx < n - 1; lx++) {
                boolean channel = lz == CHANNELS[0] || lz == CHANNELS[1];
                int quarter = (lx < n / 2 ? 0 : 1) + (lz < n / 2 ? 0 : 2);
                out.add(new Cell(m[0] + lx, m[1] + lz, channel ? null : CROPS[(seed + quarter) % CROPS.length]));
            }
        return out;
    }

    /** The cells to plant in a town: every empty ward's field. */
    public static List<Cell> cells(int rings, Collection<CityPlan.Plot> taken) {
        List<Cell> out = new ArrayList<>();
        for (List<CityPlan.Plot> w : wards(rings)) if (empty(w, taken)) out.addAll(field(w));
        return out;
    }

    // ---- gardens, orchards and yards --------------------------------------------------------------------------------

    /** The town level from which empty wards become more than fields. */
    public static final int LOOKS_LEVEL = 3;

    /** What the citizens make of an empty ward. */
    public enum Look { FIELD, FLOWERS, ORCHARD, YARD }

    /** Block {@code block} at {@code dx, dy, dz} from a piece's own cell; y 0 is the ground itself. */
    public record Spot(int dx, int dy, int dz, String block) {
        public boolean leaf() {
            return block.contains("persistent=false");
        }
    }

    /** One thing in a garden that is laid whole: a cell of ground with what grows on it, or a tree. Its cell is an offset from the Hall. */
    public record Piece(int x, int z, List<Spot> spots) {}

    /** The wards of a grid by their first plots, the ones nearest the Hall first. The order of the inner ones stays as a town grows. */
    public static List<CityPlan.Plot> nearest(int rings) {
        return wards(rings).stream().map(w -> w.get(0)).sorted(WardPlan.NEAREST).toList();
    }

    private static final List<CityPlan.Plot> ORDER = nearest(CityPlan.MAX_RINGS);
    private static final Look[] TURNS = {Look.FLOWERS, Look.YARD, Look.ORCHARD};

    /** Whether the citizens keep an empty ward for homes: every other one. */
    public static boolean homes(CityPlan.Plot key) {
        return ORDER.indexOf(key) % 2 == 0;
    }

    /** What an empty ward with this first plot looks like in a town of this level. */
    public static Look look(CityPlan.Plot key, int level) {
        return level < LOOKS_LEVEL || homes(key) ? Look.FIELD : TURNS[ORDER.indexOf(key) / 2 % TURNS.length];
    }

    private static final String PATH = "minecraft:dirt_path", GRASS = "minecraft:grass_block";
    private static final String[] FLOWERS = {"red_tulip", "oxeye_daisy", "allium", "cornflower", "orange_tulip", "azure_bluet", "pink_tulip", "dandelion"};

    /** The pieces of a ward's garden, orchard or yard; none for a field. */
    public static List<Piece> pieces(List<CityPlan.Plot> ward, Look look) {
        Bed b = new Bed(ward.get(0).wardMin());
        switch (look) {
            case FIELD -> {}
            case FLOWERS -> flowers(b);
            case ORCHARD -> orchard(b);
            case YARD -> yard(b);
        }
        return b.out;
    }

    /** Pieces by the ward's own cells, 0 to 13 each way. */
    private static final class Bed {
        final int[] min;
        final int seed;
        final List<Piece> out = new ArrayList<>();

        Bed(int[] min) {
            this.min = min;
            seed = Math.floorMod(min[0] * 31 + min[1], 97);
        }

        void cell(int x, int z, String ground, String over) {
            List<Spot> s = new ArrayList<>();
            s.add(new Spot(0, 0, 0, ground));
            if (over != null) s.add(new Spot(0, 1, 0, over));
            out.add(new Piece(min[0] + x, min[1] + z, s));
        }

        /** A trunk of {@code tall} with a round crown of leaves {@code wide} blocks out. */
        void tree(int x, int z, String log, String leaves, int tall, int wide) {
            List<Spot> s = new ArrayList<>();
            s.add(new Spot(0, 0, 0, "minecraft:dirt")); // grass dies under a trunk
            for (int y = 1; y <= tall; y++) s.add(new Spot(0, y, 0, log));
            for (int y = tall - 1; y <= tall + 1; y++) {
                int r = y > tall ? wide - 1 : wide;
                for (int dx = -r; dx <= r; dx++)
                    for (int dz = -r; dz <= r; dz++) {
                        int out = Math.abs(dx) + Math.abs(dz);
                        if (y <= tall && out == 0 || out == 2 * r && r > 0) continue;
                        s.add(new Spot(dx, y, dz, leaves + "[distance=" + (out + Math.max(0, y - tall)) + ",persistent=false]"));
                    }
            }
            this.out.add(new Piece(min[0] + x, min[1] + z, s));
        }
    }

    /** Four beds of flowers round a pond, a cherry tree in each, inside a hedge. */
    private static void flowers(Bed b) {
        for (int z = 1; z <= 12; z++)
            for (int x = 1; x <= 12; x++) {
                boolean lane = x == 6 || x == 7 || z == 6 || z == 7;
                int ox = x <= 6 ? 6 - x : x - 7, oz = z <= 6 ? 6 - z : z - 7;
                if ((ox == 3 && oz == 3)) b.tree(x, z, "minecraft:cherry_log", "minecraft:cherry_leaves", 4, 2);
                else if (ox == 0 && oz == 0) b.cell(x, z, "minecraft:water", null);
                else if (ox <= 1 && oz <= 1) b.cell(x, z, PATH, ox + oz < 2 ? null : (x < 7) == (z < 7) ? "primordia:camp_torch" : "primordia:log_seat[facing=" + (z < 7 ? "south" : "north") + "]");
                else if (lane) b.cell(x, z, PATH, null);
                else if (ox == 5 || oz == 5) b.cell(x, z, GRASS, ((x + z) % 3 == 0 ? "minecraft:flowering_azalea_leaves" : "minecraft:azalea_leaves") + "[persistent=true]");
                else {
                    int bed = (x < 7 ? 0 : 1) + (z < 7 ? 0 : 2), row = Math.max(ox, oz) % 2;
                    b.cell(x, z, GRASS, "minecraft:" + FLOWERS[(b.seed + bed * 2 + row) % FLOWERS.length]);
                }
            }
    }

    /** Two rows of fruit trees along a lane, inside a stake fence, with what was picked standing by. */
    private static void orchard(Bed b) {
        for (int z = 1; z <= 12; z++)
            for (int x = 1; x <= 12; x++) {
                boolean lane = z == 6 || z == 7;
                if ((z == 3 || z == 10) && (x == 2 || x == 5 || x == 8 || x == 11)) b.tree(x, z, "minecraft:oak_log", (x + z) % 2 == 0 ? "minecraft:flowering_azalea_leaves" : "minecraft:oak_leaves", 3, 1);
                else if (lane) b.cell(x, z, PATH, null);
                else if (z == 1 || z == 12 || x == 1 || x == 12) b.cell(x, z, GRASS, "primordia:stake_fence[facing=" + (z == 1 ? "north" : z == 12 ? "south" : x == 1 ? "west" : "east") + "]");
                else if (z == 5 && x % 4 == 0 || z == 8 && x % 4 == 2) b.cell(x, z, GRASS, "primordia:food_basket[facing=" + (z == 5 ? "south" : "north") + "]");
                else if (z == 5 && x == 10 || z == 8 && x == 3) b.cell(x, z, GRASS, "primordia:wood_pile[facing=" + (z == 5 ? "south" : "north") + "]");
                else b.cell(x, z, GRASS, (x * 7 + z * 3 + b.seed) % 5 == 0 ? "minecraft:dandelion" : (x * 5 + z + b.seed) % 3 == 0 ? "minecraft:short_grass" : null);
            }
    }

    /** A trodden yard round an old oak with seats, where the citizens lay out what they have to sell. */
    private static void yard(Bed b) {
        for (int z = 1; z <= 12; z++)
            for (int x = 1; x <= 12; x++) {
                int ox = x <= 6 ? 6 - x : x - 7, oz = z <= 6 ? 6 - z : z - 7;
                String side = z < 7 ? "south" : "north";
                if (x == 6 && z == 6) b.tree(x, z, "minecraft:oak_log", "minecraft:oak_leaves", 5, 3);
                else if (ox == 5 || oz == 5) b.cell(x, z, GRASS, ox == 5 && oz == 5 ? "primordia:camp_torch" : ox <= 1 || oz <= 1 ? null : "minecraft:" + FLOWERS[(b.seed + x + z) % 2 + 1]);
                else if (oz == 4 && ox >= 2) b.cell(x, z, PATH, ox == 3 ? "primordia:hide_rack[facing=" + side + "]" : "primordia:food_rack[facing=" + side + "]");
                else if (oz == 3 && (ox == 2 || ox == 4)) b.cell(x, z, PATH, "primordia:food_basket[facing=" + side + "]");
                else if (ox == 4 && oz == 1) b.cell(x, z, PATH, "primordia:wood_pile[facing=" + (x < 7 ? "east" : "west") + "]");
                else if (ox == 1 && oz == 1) b.cell(x, z, PATH, "primordia:log_seat[facing=" + side + "]");
                else b.cell(x, z, PATH, null);
            }
    }

    /** Whether ground can be tilled for a field: grass or plain dirt. */
    public static boolean tills(String block) {
        return switch (block) {
            case "minecraft:grass_block", "minecraft:dirt", "minecraft:coarse_dirt", "minecraft:rooted_dirt" -> true;
            default -> false;
        };
    }
}
